/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.build;

import com.electrifiedded.archaiclib.modern.contraption.*;
import com.electrifiedded.archaiclib.modern.multi.IMultiTile;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.UnaryOperator;

/** Blocks and entities cut out of a world, in the file format of structure blocks. The lowest corner is at 0, 0, 0 until it is turned. */
public final class Schematic extends Contraption {
    public static final String GLUE = "archaiclib:glue";
    public BlockPos size = BlockPos.ORIGIN;
    /** {pos: 3 doubles, nbt}; glue has only its box in there */
    public final List<NBTTagCompound> entities = new ArrayList<>();
    /** how it was turned */
    public Mirror mirror = Mirror.NONE;
    public Rotation rotation = Rotation.NONE;

    /** saved data that point somewhere: called for every block that is seen in a mirror. What turns is up to {@link MoveRules#placed} */
    public static final List<java.util.function.BiConsumer<NBTTagCompound, Mirror>> MIRRORS = new ArrayList<>();
    /** data of blocks of newer versions, by id: (properties, data; may be empty) -> data for 1.12.2 or null */
    public static final Map<String, java.util.function.BiFunction<Map<String, String>, NBTTagCompound, NBTTagCompound>> NEWER = new HashMap<>();
    /** the last version of the format in which blocks had numbers */
    private static final int FLAT = 1343;

    @Override public String kindId() { return "schematic"; }
    /** nothing in it works */
    @Override protected void add(MovedBlock b) { if (blocks.putIfAbsent(b.pos, b) == null) bounds = blocks.size() == 1 ? new AxisAlignedBB(b.pos) : bounds.union(new AxisAlignedBB(b.pos)); }

    /** the box between two corners, both inside */
    public static Schematic capture(World w, BlockPos a, BlockPos b) {
        Schematic s = new Schematic();
        BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())), max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        s.size = max.subtract(min).add(1, 1, 1);
        for (BlockPos p : BlockPos.getAllInBox(min, max)) {
            IBlockState i = w.getBlockState(p);
            if (i.getBlock() == Blocks.AIR || i.getBlock() == Blocks.STRUCTURE_VOID) continue;
            TileEntity t = w.getTileEntity(p);
            NBTTagCompound n = t == null ? null : MoveRules.nbtOf(t);
            if (t instanceof IMultiTile) n.setLong("MovedOrigin", ((IMultiTile) t).multiOrigin().subtract(min).toLong());
            s.add(new MovedBlock(p.subtract(min), i, n));
        }
        AxisAlignedBB box = new AxisAlignedBB(min, max.add(1, 1, 1));
        for (EntityGlue g : EntityGlue.all(w)) {
            if (g.isDead || !g.area().intersects(box)) continue;
            AxisAlignedBB q = g.area().intersect(box).offset(-min.getX(), -min.getY(), -min.getZ());
            NBTTagCompound n = new NBTTagCompound();
            n.setString("id", GLUE);
            n.setTag("Box", doubles(q.minX, q.minY, q.minZ, q.maxX, q.maxY, q.maxZ));
            s.entity(com.electrifiedded.archaiclib.modern.rail.RailMath.center(q), n);
        }
        for (Entity e : w.getEntitiesWithinAABB(Entity.class, box, e -> !(e instanceof EntityPlayer) && !(e instanceof EntityGlue) && !(e instanceof EntityContraption) && !e.isRiding())) {
            NBTTagCompound n = new NBTTagCompound();
            if (!e.writeToNBTOptional(n)) continue;
            BlockPos at = e instanceof net.minecraft.entity.EntityHanging ? ((net.minecraft.entity.EntityHanging) e).getHangingPosition() : null;
            s.entity(at != null ? new Vec3d(at).subtract(new Vec3d(min)) : e.getPositionVector().subtract(new Vec3d(min)), n);
        }
        return s;
    }
    private void entity(Vec3d at, NBTTagCompound n) { NBTTagCompound t = new NBTTagCompound(); t.setTag("pos", doubles(at.x, at.y, at.z)); t.setTag("blockPos", ints(new BlockPos(at))); t.setTag("nbt", n); entities.add(t); }
    private static NBTTagList doubles(double... d) { NBTTagList l = new NBTTagList(); for (double x : d) l.appendTag(new NBTTagDouble(x)); return l; }
    private static NBTTagList ints(BlockPos p) { NBTTagList l = new NBTTagList(); l.appendTag(new NBTTagInt(p.getX())); l.appendTag(new NBTTagInt(p.getY())); l.appendTag(new NBTTagInt(p.getZ())); return l; }
    private static BlockPos ints(NBTTagList l) { return new BlockPos(l.getIntAt(0), l.getIntAt(1), l.getIntAt(2)); }
    static Vec3d vec(NBTTagList l, int i) { return new Vec3d(l.getDoubleAt(i), l.getDoubleAt(i + 1), l.getDoubleAt(i + 2)); }

    public NBTTagCompound save() {
        NBTTagCompound t = new NBTTagCompound();
        NBTTagList palette = new NBTTagList(), l = new NBTTagList(), e = new NBTTagList();
        Map<IBlockState, Integer> ids = new HashMap<>();
        for (BlockPos p : BlockPos.getAllInBox(BlockPos.ORIGIN, size.add(-1, -1, -1))) {
            MovedBlock b = blocks.get(p);
            IBlockState s = b == null ? Blocks.AIR.getDefaultState() : b.state;
            Integer id = ids.get(s);
            if (id == null) { ids.put(s, id = palette.tagCount()); palette.appendTag(NBTUtil.writeBlockState(new NBTTagCompound(), s)); }
            NBTTagCompound n = new NBTTagCompound();
            n.setTag("pos", ints(p));
            n.setInteger("state", id);
            if (b != null && b.nbt != null) n.setTag("nbt", b.nbt);
            l.appendTag(n);
        }
        for (NBTTagCompound n : entities) e.appendTag(n);
        t.setTag("palette", palette);
        t.setTag("blocks", l);
        t.setTag("entities", e);
        t.setTag("size", ints(size));
        t.setInteger("DataVersion", 1343);
        return t;
    }
    public static Schematic load(NBTTagCompound t) {
        Schematic s = new Schematic();
        s.size = ints(t.getTagList("size", 3));
        NBTTagList palette = t.getTagList("palette", 10);
        List<IBlockState> states = new ArrayList<>();
        boolean newer = t.getInteger("DataVersion") > FLAT;
        List<com.electrifiedded.archaiclib.modern.world.ModernBlockStates.Resolved> from = new ArrayList<>();
        for (NBTBase b : palette) {
            NBTTagCompound n = (NBTTagCompound) b;
            com.electrifiedded.archaiclib.modern.world.ModernBlockStates.Resolved r = newer ? com.electrifiedded.archaiclib.modern.world.ModernBlockStates.resolve(n.getString("Name"), properties(n)) : null;
            from.add(r);
            states.add(!newer ? NBTUtil.readBlockState(n) : r == null || r.state == null ? Blocks.AIR.getDefaultState() : r.state);
        }
        for (NBTBase b : t.getTagList("blocks", 10)) {
            NBTTagCompound n = (NBTTagCompound) b;
            int id = n.getInteger("state");
            BlockPos p = ints(n.getTagList("pos", 3));
            if (id < 0 || id >= states.size() || states.get(id).getBlock() == Blocks.AIR || p.getX() < 0 || p.getY() < 0 || p.getZ() < 0 || p.getX() >= s.size.getX() || p.getY() >= s.size.getY() || p.getZ() >= s.size.getZ()) continue;
            NBTTagCompound data = n.hasKey("nbt") ? n.getCompoundTag("nbt") : null;
            if (newer) data = older(palette.getCompoundTagAt(id), from.get(id), data);
            s.add(new MovedBlock(p, states.get(id), data));
        }
        for (NBTBase b : t.getTagList("entities", 10)) {
            NBTTagCompound e = (NBTTagCompound) b;
            // most beings of newer versions are saved in another way
            if (!newer || e.getCompoundTag("nbt").getString("id").equals(GLUE)) s.entities.add(e);
        }
        return s;
    }
    private static Map<String, String> properties(NBTTagCompound n) { Map<String, String> m = new TreeMap<>(); NBTTagCompound c = n.getCompoundTag("Properties"); for (String k : c.getKeySet()) m.put(k, c.getString(k)); return m; }
    @Nullable
    private static NBTTagCompound older(NBTTagCompound state, @Nullable com.electrifiedded.archaiclib.modern.world.ModernBlockStates.Resolved r, @Nullable NBTTagCompound data) {
        java.util.function.BiFunction<Map<String, String>, NBTTagCompound, NBTTagCompound> f = NEWER.get(state.getString("Name"));
        if (r == null || r.state == null || f == null && r.tileInit == null || !r.state.getBlock().hasTileEntity(r.state)) return null;
        try {
            NBTTagCompound n = f == null ? null : f.apply(properties(state), data == null ? new NBTTagCompound() : data);
            if (f != null && (n == null || n.isEmpty())) return null;
            TileEntity t = r.state.getBlock().createTileEntity(null, r.state);
            if (t == null) return null;
            if (n != null) { n.setString("id", String.valueOf(TileEntity.getKey(t.getClass()))); return n; }
            // the colour of a bed and the like
            r.tileInit.accept(t);
            return t.writeToNBT(new NBTTagCompound());
        } catch (RuntimeException e) { return null; }
    }

    // ---- turning ----

    public static BlockPos turn(BlockPos p, Mirror m, Rotation r) {
        int x = m == Mirror.FRONT_BACK ? -p.getX() : p.getX(), z = m == Mirror.LEFT_RIGHT ? -p.getZ() : p.getZ();
        switch (r) {
            case COUNTERCLOCKWISE_90: return new BlockPos(z, p.getY(), -x);
            case CLOCKWISE_90: return new BlockPos(-z, p.getY(), x);
            case CLOCKWISE_180: return new BlockPos(-x, p.getY(), -z);
            default: return new BlockPos(x, p.getY(), z);
        }
    }
    /** of points: blocks turn around the middle of the one at 0, 0, 0 */
    public static Vec3d turn(Vec3d p, Mirror m, Rotation r) {
        double x = m == Mirror.FRONT_BACK ? 1 - p.x : p.x, z = m == Mirror.LEFT_RIGHT ? 1 - p.z : p.z;
        switch (r) {
            case COUNTERCLOCKWISE_90: return new Vec3d(z, p.y, 1 - x);
            case CLOCKWISE_90: return new Vec3d(1 - z, p.y, x);
            case CLOCKWISE_180: return new Vec3d(1 - x, p.y, 1 - z);
            default: return new Vec3d(x, p.y, z);
        }
    }
    public static Placing placing(Rotation r) { return new Placing(BlockPos.ORIGIN, EnumFacing.Axis.Y, r == Rotation.COUNTERCLOCKWISE_90 ? 90 : r == Rotation.CLOCKWISE_180 ? 180 : r == Rotation.CLOCKWISE_90 ? 270 : 0); }

    /** the mirror first, both around the block at 0, 0, 0 */
    public Schematic turned(Mirror m, Rotation r) {
        Schematic s = new Schematic();
        s.mirror = m;
        s.rotation = r;
        s.size = size;
        UnaryOperator<BlockPos> to = p -> turn(p, m, r);
        Placing q = placing(r);
        // what consists of many blocks has its contents in the lowest corner, wherever that is now
        Map<BlockPos, BlockPos> first = new HashMap<>();
        for (MovedBlock b : blocks.values()) if (b.nbt != null && b.nbt.hasKey("MovedOrigin")) {
            BlockPos p = to.apply(b.pos), o = BlockPos.fromLong(b.nbt.getLong("MovedOrigin"));
            first.merge(o, p, (x, y) -> new BlockPos(Math.min(x.getX(), y.getX()), Math.min(x.getY(), y.getY()), Math.min(x.getZ(), y.getZ())));
        }
        for (MovedBlock b : blocks.values()) {
            BlockPos p = to.apply(b.pos);
            NBTTagCompound n = b.nbt == null ? null : b.nbt.copy();
            if (n != null && n.hasKey("MovedOrigin")) {
                BlockPos o = BlockPos.fromLong(n.getLong("MovedOrigin")), f = first.get(o);
                MovedBlock main = blocks.get(o);
                if (main != null && main.nbt != null) {
                    n = main.nbt.copy();
                    if (!p.equals(f)) n.setLong("Controller", f.toLong());
                }
                n.setLong("MovedOrigin", f.toLong());
            }
            if (n != null && m != Mirror.NONE) for (java.util.function.BiConsumer<NBTTagCompound, Mirror> k : MIRRORS) k.accept(n, m);
            IBlockState i = b.state;
            try { i = q.apply(m == Mirror.NONE ? i : i.withMirror(m)); } catch (RuntimeException e) { /* stays as it was */ }
            s.add(new MovedBlock(p, i, n));
        }
        for (NBTTagCompound e : entities) {
            NBTTagCompound t = e.copy(), n = t.getCompoundTag("nbt");
            Vec3d v = vec(t.getTagList("pos", 6), 0);
            boolean block = n.hasKey("TileX");
            Vec3d p = block ? new Vec3d(turn(new BlockPos(v), m, r)) : turn(v, m, r);
            t.setTag("pos", doubles(p.x, p.y, p.z));
            t.setTag("blockPos", ints(new BlockPos(p)));
            if (n.hasKey("Box")) {
                Vec3d a = turn(vec(n.getTagList("Box", 6), 0), m, r), b = turn(vec(n.getTagList("Box", 6), 3), m, r);
                n.setTag("Box", doubles(Math.min(a.x, b.x), a.y, Math.min(a.z, b.z), Math.max(a.x, b.x), b.y, Math.max(a.z, b.z)));
            }
            s.entities.add(t);
        }
        return s;
    }
    /** corners of the turned box, both inside */
    public BlockPos[] corners() {
        BlockPos a = turn(BlockPos.ORIGIN, mirror, rotation), b = turn(size.add(-1, -1, -1), mirror, rotation);
        return new BlockPos[]{new BlockPos(Math.min(a.getX(), b.getX()), 0, Math.min(a.getZ(), b.getZ())), new BlockPos(Math.max(a.getX(), b.getX()), b.getY(), Math.max(a.getZ(), b.getZ()))};
    }
}
