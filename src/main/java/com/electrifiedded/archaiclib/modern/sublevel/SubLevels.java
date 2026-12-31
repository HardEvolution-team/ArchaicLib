package com.electrifiedded.archaiclib.modern.sublevel;

import com.electrifiedded.archaiclib.modern.contraption.RawBlocks;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import javax.annotation.Nullable;
import java.util.*;

/**
 * The sub-levels of one server world and their physics. Entry points: {@link #get}, {@link #assemble},
 * {@link #gather}, {@link #remove}. Server thread only.
 */
public final class SubLevels {
    public static final double GRAVITY = -11, DRAG = .09;
    private static final int SUBSTEPS = 2, SECTION_KEPT = 100, VOID = -256;
    /** solver, PGS and stabilisation iterations, contact frequency and damping */
    private static final double[] CONFIG = {18, 2, 2, 40, 5};

    private static final Map<World, SubLevels> WORLDS = new IdentityHashMap<>();

    private static final class Section {
        /** what was given to the physics, by block */
        final Map<BlockPos, double[]> solids = new HashMap<>();
        long used;
    }

    private final WorldServer world;
    private final SubLevelData data;
    private final Map<Integer, SubLevel> byPlot = new LinkedHashMap<>();
    private final Map<Long, Section> terrain = new HashMap<>();
    private final double[] state = new double[14];
    private long scene, ticks;
    private int nextBody;

    private SubLevels(WorldServer world) {
        this.world = world;
        data = SubLevelData.of(world);
        scene = NativePhysics.create(0, GRAVITY, 0, DRAG, CONFIG);
    }

    /** null where the physics library cannot be loaded */
    @Nullable
    public static SubLevels get(WorldServer world) {
        SubLevels s = WORLDS.get(world);
        if (s == null && NativePhysics.available()) {
            WORLDS.put(world, s = new SubLevels(world));
            s.data.restore(s);
        }
        return s;
    }

    /** whether this chunk of a plot belongs to a living sub-level and so must stay loaded */
    public static boolean keeps(World world, int x, int z) {
        SubLevels s = WORLDS.get(world);
        return s != null && s.byPlot.containsKey(PlotGrid.plotOfChunk(x, z));
    }

    public Collection<SubLevel> all() { return Collections.unmodifiableCollection(byPlot.values()); }

    @Nullable
    public SubLevel containing(BlockPos pos) { return PlotGrid.isPlot(pos) ? byPlot.get(PlotGrid.plotOfChunk(pos.getX() >> 4, pos.getZ() >> 4)) : null; }

    /** Blocks connected to {@code from} by faces or edges; null when there are more than {@code limit}. */
    @Nullable
    public static Set<BlockPos> gather(World world, BlockPos from, int limit) {
        Set<BlockPos> found = new LinkedHashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>();
        if (!world.isAirBlock(from)) { found.add(from.toImmutable()); open.add(from); }
        while (!open.isEmpty()) {
            BlockPos at = open.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                int steps = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                if (steps == 0 || steps == 3) continue;
                BlockPos next = at.add(dx, dy, dz);
                if (found.contains(next) || world.isOutsideBuildHeight(next) || world.isAirBlock(next)) continue;
                if (found.size() >= limit) return null;
                found.add(next);
                open.add(next);
            }
        }
        return found;
    }

    /** Takes the blocks out of the world (or out of another sub-level) and makes them move as one. Null: nothing heavy enough. */
    @Nullable
    public SubLevel assemble(Collection<BlockPos> positions) {
        if (positions.isEmpty()) return null;
        double weight = 0;
        for (BlockPos p : positions) {
            IBlockState s = world.getBlockState(p);
            if (Shapes.of(world, p, s) != null) weight += BlockPhysics.of(s)[0];
        }
        if (weight < 1e-6) return null;
        int plot = 0;
        while (byPlot.containsKey(plot)) plot++;
        if (plot >= PlotGrid.SIDE * PlotGrid.SIDE) return null;

        BlockPos anchor = positions.iterator().next();
        SubLevel from = containing(anchor);
        SubLevel made = new SubLevel(UUID.randomUUID(), plot, nextBody++);
        BlockPos shift = PlotGrid.centre(plot).subtract(anchor);
        byPlot.put(plot, made);
        loadAround(positions, shift);

        RawBlocks raw = new RawBlocks(world);
        Map<BlockPos, net.minecraft.nbt.NBTTagCompound> tiles = new HashMap<>();
        Map<BlockPos, IBlockState> states = new LinkedHashMap<>();
        for (BlockPos p : positions) {
            states.put(p, world.getBlockState(p));
            TileEntity t = world.getTileEntity(p);
            if (t != null) tiles.put(p, t.writeToNBT(new net.minecraft.nbt.NBTTagCompound()));
        }
        states.forEach((p, s) -> raw.set(p.add(shift), s));
        tiles.forEach((p, tag) -> {
            BlockPos to = p.add(shift);
            tag.setInteger("x", to.getX());
            tag.setInteger("y", to.getY());
            tag.setInteger("z", to.getZ());
            TileEntity t = world.getTileEntity(to);
            if (t != null) t.readFromNBT(tag);
        });
        states.keySet().forEach(p -> raw.set(p, Blocks.AIR.getDefaultState()));
        raw.finish();
        for (BlockPos p : states.keySet()) {
            if (from != null) forget(from, p);
            put(made, p.add(shift), world.getBlockState(p.add(shift)));
        }

        // the blocks stay where they were seen
        double[] c = made.mass.centre();
        made.cx = c[0]; made.cy = c[1]; made.cz = c[2];
        Vec3d seen = new Vec3d(c[0] - shift.getX(), c[1] - shift.getY(), c[2] - shift.getZ());
        if (from != null) {
            made.qx = from.qx; made.qy = from.qy; made.qz = from.qz; made.qw = from.qw;
            Vec3d at = from.toWorld(seen), arm = at.subtract(from.x, from.y, from.z);
            Vec3d spin = from.angularVelocity(), v = from.velocity().add(spin.crossProduct(arm));
            made.x = at.x; made.y = at.y; made.z = at.z;
            made.vx = v.x; made.vy = v.y; made.vz = v.z;
            made.wx = spin.x; made.wy = spin.y; made.wz = spin.z;
        } else {
            made.x = seen.x; made.y = seen.y; made.z = seen.z;
        }
        enterPhysics(made);
        data.markDirty();
        return made;
    }

    /** A sub-level read from the save: its blocks already lie in its plot. */
    void restored(SubLevel s, Collection<BlockPos> positions) {
        byPlot.put(s.plot, s);
        nextBody = Math.max(nextBody, s.body + 1);
        loadAround(positions, BlockPos.ORIGIN);
        double cx = s.cx, cy = s.cy, cz = s.cz;
        for (BlockPos p : positions) put(s, p, world.getBlockState(p));
        if (s.mass.empty()) {
            byPlot.remove(s.plot);
            return;
        }
        s.cx = cx; s.cy = cy; s.cz = cz;
        enterPhysics(s);
    }

    int nextBody() { return nextBody++; }

    private void loadAround(Collection<BlockPos> positions, BlockPos shift) {
        Set<Long> chunks = new HashSet<>();
        for (BlockPos p : positions) {
            int x = p.getX() + shift.getX() >> 4, z = p.getZ() + shift.getZ() >> 4;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                if (chunks.add(net.minecraft.util.math.ChunkPos.asLong(x + dx, z + dz))) world.getChunkProvider().provideChunk(x + dx, z + dz);
        }
    }

    private void put(SubLevel s, BlockPos p, IBlockState state) {
        forget(s, p);
        if (state.getBlock() == Blocks.AIR) return;
        SubLevel.Block b = new SubLevel.Block();
        b.state = state;
        b.shape = Shapes.of(world, p, state);
        double[] physics = BlockPhysics.of(state);
        b.mass = b.shape == null ? 0 : physics[0];
        b.friction = physics[1];
        b.restitution = physics[2];
        double[] middle = Shapes.middle(b.shape);
        b.mx = middle[0]; b.my = middle[1]; b.mz = middle[2];
        s.blocks.put(p.toImmutable(), b);
        if (b.mass != 0) s.mass.add(b.mass, p.getX() + b.mx, p.getY() + b.my, p.getZ() + b.mz);
        s.shapesDirty = true;
    }

    private void forget(SubLevel s, BlockPos p) {
        SubLevel.Block b = s.blocks.remove(p);
        if (b == null) return;
        if (b.mass != 0) s.mass.add(-b.mass, p.getX() + b.mx, p.getY() + b.my, p.getZ() + b.mz);
        s.shapesDirty = true;
    }

    /** Called for every block the game changes on the server. */
    public static void blockChanged(World world, BlockPos pos, IBlockState now) {
        SubLevels all = WORLDS.get(world);
        if (all == null || all.byPlot.isEmpty() && all.terrain.isEmpty()) return;
        SubLevel s = all.containing(pos);
        if (s != null) {
            boolean removed = now.getBlock() == Blocks.AIR && s.blocks.containsKey(pos);
            all.put(s, pos, now);
            s.checkSplit |= removed;
            all.data.markDirty();
            return;
        }
        Section section = all.terrain.get(sectionKey(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4));
        if (section == null) return;
        all.takeFromPhysics(section, pos);
        all.giveToPhysics(section, pos, now);
        for (SubLevel o : all.byPlot.values())
            if (o.inPhysics && o.position().squareDistanceTo(new Vec3d(pos)) < 4096) NativePhysics.wakeUp(all.scene, o.body);
    }

    private void enterPhysics(SubLevel s) {
        NativePhysics.addBody(scene, s.body, s.pose());
        s.inPhysics = true;
        refresh(s);
        NativePhysics.addVelocity(scene, s.body, s.vx, s.vy, s.vz, s.wx, s.wy, s.wz);
    }

    /** gives the body the blocks as they are now; the blocks do not move when the centre of mass does */
    private void refresh(SubLevel s) {
        double[] c = s.mass.centre();
        Vec3d moved = s.rotate(new Vec3d(c[0] - s.cx, c[1] - s.cy, c[2] - s.cz));
        s.cx = c[0]; s.cy = c[1]; s.cz = c[2];
        if (moved.lengthSquared() > 1e-18) {
            s.x += moved.x; s.y += moved.y; s.z += moved.z;
            NativePhysics.teleport(scene, s.body, s.pose());
            Vec3d extra = s.angularVelocity().crossProduct(moved);
            NativePhysics.addVelocity(scene, s.body, extra.x, extra.y, extra.z, 0, 0, 0);
        }
        NativePhysics.clearShapes(scene, s.body);
        NativePhysics.setMass(scene, s.body, s.mass.mass(), s.mass.inertia());

        BlockPos origin = PlotGrid.centre(s.plot);
        Map<List<Double>, List<Integer>> voxels = new LinkedHashMap<>();
        Map<List<Double>, List<Double>> boxes = new LinkedHashMap<>();
        s.blocks.forEach((p, b) -> {
            if (b.shape == null) return;
            List<Double> surface = Arrays.asList(b.friction, b.restitution);
            if (b.shape == Shapes.CUBE) {
                Collections.addAll(voxels.computeIfAbsent(surface, k -> new ArrayList<>()),
                        p.getX() - origin.getX(), p.getY() - origin.getY(), p.getZ() - origin.getZ());
            } else {
                List<Double> into = boxes.computeIfAbsent(surface, k -> new ArrayList<>());
                double[] at = {p.getX() - s.cx, p.getY() - s.cy, p.getZ() - s.cz};
                for (int i = 0; i < b.shape.length; i++) into.add(b.shape[i] + at[i % 3]);
            }
        });
        voxels.forEach((surface, list) -> NativePhysics.addVoxels(scene, s.body, list.stream().mapToInt(Integer::intValue).toArray(),
                origin.getX() - s.cx, origin.getY() - s.cy, origin.getZ() - s.cz, surface.get(0), surface.get(1)));
        boxes.forEach((surface, list) -> NativePhysics.addBoxes(scene, s.body, list.stream().mapToDouble(Double::doubleValue).toArray(), surface.get(0), surface.get(1)));
        s.shapesDirty = false;
    }

    /** Takes the sub-level away together with its blocks. */
    public void remove(SubLevel s) {
        if (byPlot.get(s.plot) != s) return;
        RawBlocks raw = new RawBlocks(world);
        s.blocks.keySet().forEach(p -> raw.set(p, Blocks.AIR.getDefaultState()));
        raw.finish();
        drop(s);
    }

    private void drop(SubLevel s) {
        byPlot.remove(s.plot);
        if (s.inPhysics) NativePhysics.removeBody(scene, s.body);
        s.inPhysics = false;
        data.markDirty();
    }

    /** @param at where on the sub-level, in plot coordinates; the impulse is in world axes */
    public void applyImpulse(SubLevel s, Vec3d at, Vec3d impulse) {
        Vec3d arm = s.rotate(at.subtract(s.cx, s.cy, s.cz));
        NativePhysics.impulse(scene, s.body, arm.x, arm.y, arm.z, impulse.x, impulse.y, impulse.z);
    }

    public void addVelocity(SubLevel s, Vec3d linear, Vec3d angular) {
        NativePhysics.addVelocity(scene, s.body, linear.x, linear.y, linear.z, angular.x, angular.y, angular.z);
    }

    private void tick() {
        ticks++;
        for (SubLevel s : new ArrayList<>(byPlot.values())) {
            if (s.checkSplit) split(s);
            if (s.mass.empty()) remove(s);
            else if (s.shapesDirty) refresh(s);
        }
        if (byPlot.isEmpty() && terrain.isEmpty()) return;
        for (SubLevel s : byPlot.values()) if (!s.sleeping) terrainAround(s);
        dropOldTerrain();
        for (int i = 0; i < SUBSTEPS; i++) NativePhysics.step(scene, 1.0 / 20 / SUBSTEPS);
        for (SubLevel s : new ArrayList<>(byPlot.values())) {
            NativePhysics.read(scene, s.body, state);
            s.x = state[0]; s.y = state[1]; s.z = state[2];
            s.qx = state[3]; s.qy = state[4]; s.qz = state[5]; s.qw = state[6];
            s.vx = state[7]; s.vy = state[8]; s.vz = state[9];
            s.wx = state[10]; s.wy = state[11]; s.wz = state[12];
            s.sleeping = state[13] != 0;
            if (s.y < VOID) remove(s);
        }
        data.markDirty();
    }

    /** parts that no longer touch become sub-levels of their own; the largest stays */
    private void split(SubLevel s) {
        s.checkSplit = false;
        Set<BlockPos> left = new LinkedHashSet<>(s.blocks.keySet());
        List<List<BlockPos>> parts = new ArrayList<>();
        while (!left.isEmpty()) {
            List<BlockPos> part = new ArrayList<>();
            BlockPos first = left.iterator().next();
            left.remove(first);
            part.add(first);
            for (int n = 0; n < part.size(); n++) {
                BlockPos at = part.get(n);
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                    if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 3) continue;
                    BlockPos next = at.add(dx, dy, dz);
                    if (left.remove(next)) part.add(next);
                }
            }
            parts.add(part);
        }
        if (parts.size() < 2) return;
        parts.sort((a, b) -> b.size() - a.size());
        if (!s.mass.empty() && s.shapesDirty) refresh(s);
        for (List<BlockPos> part : parts.subList(1, parts.size())) assemble(part);
    }

    private static long sectionKey(int x, int y, int z) { return (x & 0x3FFFFFFL) << 38 | (z & 0x3FFFFFFL) << 12 | y & 0xFFFL; }

    /** gives the physics the ground the sub-level can reach before the next tick */
    private void terrainAround(SubLevel s) {
        double[] b = s.bounds();
        double[] w = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int corner = 0; corner < 8; corner++) {
            Vec3d at = s.toWorld(new Vec3d(b[(corner & 1) == 0 ? 0 : 3], b[(corner & 2) == 0 ? 1 : 4], b[(corner & 4) == 0 ? 2 : 5]));
            double[] p = {at.x, at.y, at.z};
            for (int i = 0; i < 3; i++) { w[i] = Math.min(w[i], p[i]); w[i + 3] = Math.max(w[i + 3], p[i]); }
        }
        double reach = 2 + s.velocity().length() / 20;
        int minY = Math.max(0, (int) Math.floor(w[1] - reach) >> 4), maxY = Math.min(15, (int) Math.floor(w[4] + reach) >> 4);
        for (int x = (int) Math.floor(w[0] - reach) >> 4; x <= (int) Math.floor(w[3] + reach) >> 4; x++)
            for (int z = (int) Math.floor(w[2] - reach) >> 4; z <= (int) Math.floor(w[5] + reach) >> 4; z++)
                for (int y = minY; y <= maxY; y++) section(x, y, z);
    }

    private void section(int x, int y, int z) {
        if (PlotGrid.isPlotChunk(x, z)) return;
        long key = sectionKey(x, y, z);
        Section section = terrain.get(key);
        if (section == null) {
            terrain.put(key, section = new Section());
            Chunk chunk = world.getChunkProvider().provideChunk(x, z);
            ExtendedBlockStorage storage = chunk.getBlockStorageArray()[y];
            if (storage != Chunk.NULL_BLOCK_STORAGE && !storage.isEmpty()) {
                BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
                for (int dx = 0; dx < 16; dx++) for (int dy = 0; dy < 16; dy++) for (int dz = 0; dz < 16; dz++)
                    giveToPhysics(section, at.setPos(x * 16 + dx, y * 16 + dy, z * 16 + dz), storage.get(dx, dy, dz));
            }
        }
        section.used = ticks;
    }

    private void giveToPhysics(Section section, BlockPos pos, IBlockState state) {
        double[] shape = Shapes.of(world, pos, state);
        if (shape == null) return;
        double[] physics = BlockPhysics.of(state);
        boolean cube = shape == Shapes.CUBE;
        section.solids.put(pos.toImmutable(), new double[]{cube ? 1 : 0, physics[1], physics[2]});
        if (cube) {
            NativePhysics.setTerrainVoxel(scene, pos.getX(), pos.getY(), pos.getZ(), true, physics[1], physics[2]);
        } else {
            double[] at = shape.clone();
            double[] base = {pos.getX(), pos.getY(), pos.getZ()};
            for (int i = 0; i < at.length; i++) at[i] += base[i % 3];
            NativePhysics.setTerrainBoxes(scene, pos.getX(), pos.getY(), pos.getZ(), at, physics[1], physics[2]);
        }
    }

    private void takeFromPhysics(Section section, BlockPos pos) {
        double[] given = section.solids.remove(pos);
        if (given == null) return;
        if (given[0] == 1) NativePhysics.setTerrainVoxel(scene, pos.getX(), pos.getY(), pos.getZ(), false, given[1], given[2]);
        else NativePhysics.setTerrainBoxes(scene, pos.getX(), pos.getY(), pos.getZ(), new double[0], given[1], given[2]);
    }

    private void dropOldTerrain() {
        if (ticks % 20 != 0) return;
        for (SubLevel s : byPlot.values()) if (s.sleeping) terrainAround(s);
        for (Iterator<Section> it = terrain.values().iterator(); it.hasNext(); ) {
            Section section = it.next();
            if (ticks - section.used < SECTION_KEPT) continue;
            for (BlockPos p : new ArrayList<>(section.solids.keySet())) takeFromPhysics(section, p);
            it.remove();
        }
    }

    /** Registered once on the Forge bus. */
    public static final class Events {
        @SubscribeEvent
        public void load(WorldEvent.Load e) {
            if (!e.getWorld().isRemote && e.getWorld() instanceof WorldServer && SubLevelData.has((WorldServer) e.getWorld())) get((WorldServer) e.getWorld());
        }

        @SubscribeEvent
        public void unload(WorldEvent.Unload e) {
            SubLevels s = WORLDS.remove(e.getWorld());
            if (s != null) NativePhysics.destroy(s.scene);
        }

        @SubscribeEvent
        public void save(WorldEvent.Save e) {
            SubLevels s = WORLDS.get(e.getWorld());
            if (s != null) s.data.remember(s);
        }

        @SubscribeEvent
        public void tick(TickEvent.WorldTickEvent e) {
            SubLevels s = e.phase == TickEvent.Phase.END ? WORLDS.get(e.world) : null;
            if (s != null) {
                s.tick();
                s.data.remember(s);
            }
        }
    }
}
