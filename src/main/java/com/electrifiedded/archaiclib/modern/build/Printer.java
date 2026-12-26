/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.build;

import com.electrifiedded.archaiclib.modern.contraption.*;
import net.minecraft.block.*;
import net.minecraft.block.properties.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.*;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Predicate;

/** Goes through a schematic block by block, in an order that can be built: what needs a hold comes later, entities last. */
public final class Printer {
    /** Blocks that are not simply set. */
    public interface Rule {
        /** null = nothing is placed here */
        @Nullable MovedBlock prepared(Schematic s, MovedBlock b);
        void place(World w, BlockPos p, MovedBlock b);
    }
    public static final Map<Block, Rule> RULES = new HashMap<>();
    /** more blocks that come after the others */
    public static final List<Predicate<IBlockState>> LATER = new ArrayList<>();
    /** told of each tile that was printed */
    public static final List<java.util.function.Consumer<TileEntity>> PLACED = new ArrayList<>();
    /** parts of the data of tiles that are settings, not contents */
    public static final Set<String> SETTINGS = new HashSet<>(Arrays.asList("Text1", "Text2", "Text3", "Text4", "Base", "Patterns", "color", "note", "SkullType", "Rot", "OutputSignal"));
    /** the same for one kind of tile */
    public static final Map<Class<? extends TileEntity>, Set<String>> SETTINGS_OF = new HashMap<>();
    static { SETTINGS_OF.put(net.minecraft.tileentity.TileEntityFlowerPot.class, new HashSet<>(Arrays.asList("Item", "Data"))); }

    public interface Test { boolean place(BlockPos p, IBlockState s, IBlockState there, @Nullable IBlockState second, boolean cube); }

    private static final int BLOCKS = 0, SECOND = 1, ENTITIES = 2;
    public final Schematic of;
    public final BlockPos anchor;
    private final World world;
    private final BlockPos min, max;
    private final Deque<BlockPos> later = new ArrayDeque<>();
    private int stage, index = -1;
    private BlockPos at;

    /** @param of as it will stand */
    public Printer(World w, Schematic of, BlockPos anchor) {
        this.of = of;
        this.anchor = anchor;
        world = of.world(w);
        BlockPos[] c = of.corners();
        min = c[0];
        max = c[1];
        at = min.west();
    }
    /** @return false at the end */
    public boolean advance() {
        while (stage == BLOCKS) {
            if (at.getX() < max.getX()) at = at.east();
            else if (at.getZ() < max.getZ()) at = new BlockPos(min.getX(), at.getY(), at.getZ() + 1);
            else if (at.getY() < max.getY()) at = new BlockPos(min.getX(), at.getY() + 1, min.getZ());
            else { stage = SECOND; break; }
            MovedBlock b = of.blocks.get(at);
            if (b == null || !later(b.state)) return true;
            later.add(at);
        }
        if (stage == SECOND) { if (!later.isEmpty()) { at = later.poll(); return true; } stage = ENTITIES; }
        if (index + 1 >= of.entities.size()) return false;
        index++;
        at = new BlockPos(Schematic.vec(of.entities.get(index).getTagList("pos", 6), 0));
        return true;
    }
    /** goes to one block; false if it is outside or empty */
    public boolean seek(BlockPos p) { at = p.subtract(anchor); return of.blocks.containsKey(at); }
    private static boolean later(IBlockState s) { for (Predicate<IBlockState> p : LATER) if (p.test(s)) return true; return MoveRules.isBrittle(s); }
    public BlockPos target() { return anchor.add(at); }
    public boolean onEntity() { return stage == ENTITIES && index >= 0; }
    public NBTTagCompound entity() { return of.entities.get(index); }
    /** null = air */
    @Nullable public MovedBlock block() { return of.blocks.get(at); }

    /** null = it cannot be placed */
    @Nullable public List<ItemCost.Need> needs() { return onEntity() ? ItemCost.ofEntity(entity().getCompoundTag("nbt")) : needs(block()); }
    @Nullable
    public List<ItemCost.Need> needs(@Nullable MovedBlock b) {
        if (b == null) return Collections.emptyList();
        TileEntity t = b.nbt == null ? null : world.getTileEntity(b.pos);
        return ItemCost.needs(world, b.pos, b.state, t == null ? null : settings(t, b.nbt));
    }
    public boolean fits(World w, Test test) { return onEntity() || fits(w, at, test); }
    public boolean fits(World w, BlockPos local, Test test) {
        BlockPos p = anchor.add(local);
        if (!w.isBlockLoaded(p) || w.isOutsideBuildHeight(p) || !w.getWorldBorder().contains(p)) return false;
        MovedBlock b = of.blocks.get(local);
        IBlockState s = b == null ? Blocks.AIR.getDefaultState() : fresh(b.state), there = w.getBlockState(p), second = null;
        BlockPos half = ItemCost.secondHalf(s);
        if (half != null) second = w.getBlockState(p.add(half));
        if (there == s || there.getBlockHardness(w, p) < 0 || second != null && second.getBlockHardness(w, p.add(half)) < 0) return false;
        return test.place(p, s, there, second, s.isNormalCube());
    }
    /** how it grows, burns and moves is not copied */
    private static IBlockState fresh(IBlockState s) {
        for (IProperty<?> k : s.getPropertyKeys()) {
            String n = k.getName();
            if (k instanceof PropertyInteger && (n.equals("age") || n.equals("moisture") || n.equals("level") && s.getBlock() instanceof BlockCauldron) && ((PropertyInteger) k).getAllowedValues().contains(0)) s = s.withProperty((PropertyInteger) k, 0);
            if (k instanceof PropertyBool && (n.equals("extended") || n.equals("has_record"))) s = s.withProperty((PropertyBool) k, false);
        }
        return s;
    }
    /** @return null if there is nothing left of it */
    @Nullable
    public static NBTTagCompound settings(TileEntity t, NBTTagCompound all) {
        NBTTagCompound r = new NBTTagCompound();
        Set<String> own = null;
        for (Class<?> c = t.getClass(); c != null && own == null; c = c.getSuperclass()) own = SETTINGS_OF.get(c);
        for (String k : all.getKeySet()) if (SETTINGS.contains(k) || own != null && own.contains(k)) r.setTag(k, all.getTag(k).copy());
        // a sign may run commands
        for (int i = 1; i < 5; i++) if (r.getString("Text" + i).contains("clickEvent")) r.removeTag("Text" + i);
        return r.isEmpty() ? null : r;
    }

    /** the block as it can be placed: a whole door, only settings. Null = nothing here */
    @Nullable
    public MovedBlock prepared() {
        MovedBlock b = block();
        if (b == null) return new MovedBlock(at, Blocks.AIR.getDefaultState(), null);
        Rule r = RULES.get(b.state.getBlock());
        if (r != null) return r.prepared(of, b);
        if (ItemCost.isSecondHalf(b.state) || b.state.getBlock() instanceof BlockPistonExtension || b.state.getBlock() instanceof BlockPistonMoving) return null;
        TileEntity t = b.nbt == null ? null : world.getTileEntity(b.pos);
        NBTTagCompound n = t == null ? null : settings(t, b.nbt);
        BlockPos half = ItemCost.secondHalf(b.state);
        MovedBlock second = half == null ? null : of.blocks.get(b.pos.add(half));
        if (second != null && second.state.getBlock() == b.state.getBlock()) { if (n == null) n = new NBTTagCompound(); n.setTag("SecondHalf", NBTUtil.writeBlockState(new NBTTagCompound(), second.state)); }
        return new MovedBlock(b.pos, fresh(b.state), n);
    }

    public static void place(World w, BlockPos p, MovedBlock b, Rotation turn) {
        Rule r = RULES.get(b.state.getBlock());
        if (r != null) { r.place(w, p, b); return; }
        IBlockState s = b.state;
        BlockPos half = b.nbt != null && b.nbt.hasKey("SecondHalf") ? ItemCost.secondHalf(s) : null;
        IBlockState two = half == null ? null : NBTUtil.readBlockState(b.nbt.getCompoundTag("SecondHalf"));
        if (half != null) { w.setBlockState(p, s, 18); w.setBlockState(p.add(half), two, 18); w.notifyNeighborsRespectDebug(p, s.getBlock(), false); w.notifyNeighborsRespectDebug(p.add(half), s.getBlock(), false); }
        else {
            w.setBlockState(p, s, 3);
            // rails and stairs look around when they are placed
            if (w.getBlockState(p) != s && w.getBlockState(p).getBlock() == s.getBlock()) w.setBlockState(p, s, 18);
        }
        if (b.nbt == null) return;
        for (int i = 0; i < (half == null ? 1 : 2); i++) {
            TileEntity t = w.getTileEntity(i == 0 ? p : p.add(half));
            if (t == null) continue;
            NBTTagCompound n = t.writeToNBT(new NBTTagCompound());
            n.merge(b.nbt);
            n.removeTag("SecondHalf");
            t.readFromNBT(n);
            if (turn != Rotation.NONE) MoveRules.placed(t, Schematic.placing(turn));
            for (java.util.function.Consumer<TileEntity> k : PLACED) k.accept(t);
            t.markDirty();
            IBlockState now = w.getBlockState(t.getPos());
            w.notifyBlockUpdate(t.getPos(), now, now, 3);
        }
    }
    public static void placeEntity(World w, BlockPos anchor, NBTTagCompound t, Mirror m, Rotation r) {
        NBTTagCompound n = t.getCompoundTag("nbt").copy();
        Vec3d at = Schematic.vec(t.getTagList("pos", 6), 0).add(new Vec3d(anchor));
        if (n.getString("id").equals(Schematic.GLUE)) {
            NBTTagList l = n.getTagList("Box", 6);
            w.spawnEntity(new EntityGlue(w, new AxisAlignedBB(l.getDoubleAt(0), l.getDoubleAt(1), l.getDoubleAt(2), l.getDoubleAt(3), l.getDoubleAt(4), l.getDoubleAt(5)).offset(anchor)));
            return;
        }
        for (String k : new String[]{"UUIDMost", "UUIDLeast", "Passengers", "Motion"}) n.removeTag(k);
        NBTTagList l = new NBTTagList();
        l.appendTag(new NBTTagDouble(at.x)); l.appendTag(new NBTTagDouble(at.y)); l.appendTag(new NBTTagDouble(at.z));
        n.setTag("Pos", l);
        Entity e = EntityList.createEntityFromNBT(n, w);
        if (e == null) return;
        float yaw = e.getMirroredYaw(m) + e.rotationYaw - e.getRotatedYaw(r);
        e.setLocationAndAngles(at.x, at.y, at.z, yaw, e.rotationPitch);
        if (e instanceof EntityHanging && !((EntityHanging) e).onValidSurface()) return;
        w.spawnEntity(e);
    }
}
