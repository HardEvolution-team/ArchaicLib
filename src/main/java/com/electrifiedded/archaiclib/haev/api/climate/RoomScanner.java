package com.electrifiedded.archaiclib.haev.api.climate;

import java.util.BitSet;

/**
 * Finds the enclosed air volume around a point in an immutable {@link Snapshot} of the blocks — a
 * bounded flood fill — and turns its boundary into a {@link RoomModel.Thermal}.
 *
 * <p>Designed for the "snapshot on the main thread → pure computation anywhere → apply on the main
 * thread" pattern: the snapshot is plain arrays, so the fill can run on a worker thread without ever
 * touching the World.
 *
 * <p>Rules: the fill walks through {@link Kind#PASSABLE} cells. Reaching a sky-exposed cell, the
 * snapshot border, or more than {@code maxVolume} cells means "not a room" (outdoors / a cave
 * system). Every face from an air cell onto a {@link Kind#WALL} adds that wall's conductance; onto an
 * {@link Kind#OPENING} (open door, fence, gap) adds air-exchange conductance. Heaters in air cells
 * and in walls (a lit furnace set into the wall, a lava pool) add their power.
 */
public final class RoomScanner {

    private RoomScanner() {}

    public enum Kind { PASSABLE, WALL, OPENING }

    /** A block-box snapshot, indexed {@code (x * sy + y) * sz + z} relative to its origin. */
    public static final class Snapshot {
        public final int ox, oy, oz, sx, sy, sz;
        public final byte[] kind;
        /** W/K of one face of this cell (walls) — already including films. */
        public final float[] faceConductance;
        /** W of heat released in/at this cell. */
        public final float[] heaterWatts;
        public final BitSet skyExposed;

        public Snapshot(int ox, int oy, int oz, int sx, int sy, int sz) {
            this.ox = ox; this.oy = oy; this.oz = oz;
            this.sx = sx; this.sy = sy; this.sz = sz;
            int n = sx * sy * sz;
            this.kind = new byte[n];
            this.faceConductance = new float[n];
            this.heaterWatts = new float[n];
            this.skyExposed = new BitSet(n);
        }

        public int index(int x, int y, int z) { return (x * sy + y) * sz + z; }

        public boolean inside(int x, int y, int z) {
            return x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz;
        }

        public void set(int x, int y, int z, Kind k, double conductance, double heater, boolean sky) {
            int i = index(x, y, z);
            kind[i] = (byte) k.ordinal();
            faceConductance[i] = (float) conductance;
            heaterWatts[i] = (float) heater;
            if (sky) skyExposed.set(i);
        }
    }

    /** Result of a fill. {@code cells} is in snapshot-local indices. */
    public record Result(boolean enclosed, String reason, BitSet cells, int volume, int anchorIndex,
                         RoomModel.Thermal thermal, Snapshot snapshot) {

        /** Whether absolute block {@code (x,y,z)} is inside this room. */
        public boolean contains(int x, int y, int z) {
            if (!enclosed) return false;
            int lx = x - snapshot.ox, ly = y - snapshot.oy, lz = z - snapshot.oz;
            return snapshot.inside(lx, ly, lz) && cells.get(snapshot.index(lx, ly, lz));
        }

        /** Absolute anchor coordinates {x,y,z} (smallest index cell) — the room's identity. */
        public int[] anchor() {
            int i = anchorIndex;
            int z = i % snapshot.sz;
            int y = (i / snapshot.sz) % snapshot.sy;
            int x = i / (snapshot.sz * snapshot.sy);
            return new int[]{x + snapshot.ox, y + snapshot.oy, z + snapshot.oz};
        }
    }

    private static final int[][] DIRS = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};

    /**
     * Flood-fill from absolute {@code (x,y,z)}.
     *
     * @param openingConductance W/K added per open face (door, gap)
     * @param wallSkinCapacity   J/K of inner wall skin per wall face
     * @param occupantWatts      body heat of the people inside
     */
    public static Result scan(Snapshot s, int x, int y, int z, int maxVolume,
                              double openingConductance, double wallSkinCapacity, double occupantWatts) {
        int lx = x - s.ox, ly = y - s.oy, lz = z - s.oz;
        BitSet seen = new BitSet(s.kind.length);
        if (!s.inside(lx, ly, lz)) return fail("outside snapshot", seen, s);
        int start = s.index(lx, ly, lz);
        if (s.kind[start] != Kind.PASSABLE.ordinal()) return fail("start not air", seen, s);

        int[] queue = new int[Math.min(s.kind.length, maxVolume + 1)];
        int head = 0, tail = 0;
        queue[tail++] = start;
        seen.set(start);
        int volume = 0, wallFaces = 0, openFaces = 0, anchor = start;
        double ua = 0, heat = occupantWatts;
        java.util.HashSet<Integer> countedHeaterWalls = new java.util.HashSet<>();

        while (head < tail) {
            int i = queue[head++];
            volume++;
            if (s.skyExposed.get(i)) return fail("sky exposed", seen, s);
            if (i < anchor) anchor = i;
            heat += s.heaterWatts[i];
            int cz = i % s.sz, cy = (i / s.sz) % s.sy, cx = i / (s.sz * s.sy);
            for (int[] d : DIRS) {
                int nx = cx + d[0], ny = cy + d[1], nz = cz + d[2];
                if (!s.inside(nx, ny, nz)) return fail("reached snapshot border", seen, s);
                int j = s.index(nx, ny, nz);
                byte k = s.kind[j];
                if (k == Kind.PASSABLE.ordinal()) {
                    if (!seen.get(j)) {
                        if (tail >= queue.length) return fail("too large", seen, s);
                        seen.set(j);
                        queue[tail++] = j;
                    }
                } else if (k == Kind.WALL.ordinal()) {
                    wallFaces++;
                    ua += s.faceConductance[j];
                    if (s.heaterWatts[j] > 0 && countedHeaterWalls.add(j)) heat += s.heaterWatts[j];
                } else {
                    openFaces++;
                    ua += openingConductance + s.faceConductance[j];
                    if (s.heaterWatts[j] > 0 && countedHeaterWalls.add(j)) heat += s.heaterWatts[j];
                }
            }
            if (volume > maxVolume) return fail("too large", seen, s);
        }
        double cap = RoomModel.heatCapacity(volume, wallFaces, wallSkinCapacity);
        RoomModel.Thermal thermal = new RoomModel.Thermal(volume, wallFaces, openFaces, ua, cap, heat);
        return new Result(true, "enclosed", seen, volume, anchor, thermal, s);
    }

    private static Result fail(String why, BitSet seen, Snapshot s) {
        return new Result(false, why, seen, 0, -1, null, s);
    }
}
