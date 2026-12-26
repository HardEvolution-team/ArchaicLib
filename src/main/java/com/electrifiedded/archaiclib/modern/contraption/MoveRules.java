/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import com.electrifiedded.archaiclib.modern.block.*;
import com.electrifiedded.archaiclib.modern.multi.MultiBlocks;
import net.minecraft.block.*;
import net.minecraft.block.material.EnumPushReaction;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** Which blocks move, which hang on others, and what they do on the way. Mods add theirs in preInit. */
public final class MoveRules {
    private MoveRules() {}

    /** null = the next rule decides */
    public interface Here { @Nullable Boolean at(IBlockState s, World w, BlockPos p); }
    public interface Towards { @Nullable Boolean at(IBlockState s, World w, BlockPos p, EnumFacing f); }
    public interface Side { @Nullable Boolean at(IBlockState s, EnumFacing f); }
    /** adds blocks that come along */
    public interface Drag { void drag(Contraption c, World w, BlockPos p, IBlockState s, @Nullable EnumFacing forced, Contraption.Search q) throws AssemblyException; }
    /** changes what is saved of a block when it is taken; before it leaves the world */
    public interface Capture { MovedBlock captured(MovedBlock b, @Nullable TileEntity t, World w, BlockPos p); }

    private static final List<Here> NEEDED = new ArrayList<>(), ALLOWED = new ArrayList<>();
    private static final List<Function<IBlockState, Boolean>> BRITTLE = new ArrayList<>();
    private static final List<Towards> ATTACHED = new ArrayList<>();
    private static final List<Side> LOOSE = new ArrayList<>();
    private static final Map<Block, List<Drag>> DRAGS = new HashMap<>();
    private static final List<Capture> CAPTURES = new ArrayList<>();
    private static final Map<Block, MovingPart> PARTS = new HashMap<>();
    private static final Map<Block, MovingUse> USES = new HashMap<>();
    private static final Map<Class<?>, Function<TileEntity, Object>> STORES = new LinkedHashMap<>();
    private static final Map<Block, BiConsumer<TileEntity, Placing>> PLACED = new HashMap<>();

    public static void needed(Here h) { NEEDED.add(0, h); }
    public static void allowed(Here h) { ALLOWED.add(0, h); }
    public static void brittle(Function<IBlockState, Boolean> f) { BRITTLE.add(0, f); }
    public static void attached(Towards t) { ATTACHED.add(0, t); }
    /** gives no hold on this side */
    public static void loose(Side s) { LOOSE.add(0, s); }
    public static void drag(Block b, Drag d) { DRAGS.computeIfAbsent(b, x -> new ArrayList<>()).add(d); }
    public static void capture(Capture c) { CAPTURES.add(c); }
    public static void part(Block b, MovingPart p) { PARTS.put(b, p); }
    public static void use(Block b, MovingUse u) { USES.put(b, u); }
    /** tiles whose contents stay reachable on the way: gives an IItemHandler, IFluidHandler or IInventory */
    public static void store(Class<? extends TileEntity> k, Function<TileEntity, Object> f) { STORES.put(k, f); }
    /** a tile that keeps directions or places */
    public interface Turned { void turnedBy(Placing p); }
    /** called with the tile after it was put down turned; not needed for a {@link Turned} */
    public static void placed(Block b, BiConsumer<TileEntity, Placing> f) { PLACED.put(b, f); }

    @Nullable public static MovingPart partOf(IBlockState s) { return PARTS.get(s.getBlock()); }
    @Nullable public static MovingUse useOf(IBlockState s) { return USES.get(s.getBlock()); }
    static List<Drag> dragsOf(Block b) { return DRAGS.getOrDefault(b, Collections.emptyList()); }
    static MovedBlock captured(MovedBlock b, @Nullable TileEntity t, World w, BlockPos p) { for (Capture c : CAPTURES) b = c.captured(b, t, w, p); return b; }
    public static void placed(TileEntity t, Placing p) { BiConsumer<TileEntity, Placing> f = PLACED.get(t.getBlockType()); if (f != null) f.accept(t, p); if (t instanceof Turned) ((Turned) t).turnedBy(p); }
    @Nullable
    static Object contents(TileEntity t) {
        for (Class<?> k = t.getClass(); k != null && k != Object.class; k = k.getSuperclass()) { Function<TileEntity, Object> f = STORES.get(k); if (f != null) return f.apply(t); }
        return null;
    }

    static {
        store(net.minecraft.tileentity.TileEntityChest.class, t -> t);
        store(net.minecraft.tileentity.TileEntityDispenser.class, t -> t);
        store(net.minecraft.tileentity.TileEntityShulkerBox.class, t -> t);
        capture(MoveRules::plain);
        MovingUse door = (p, h, l, f, e) -> swing(p, l, e);
        for (Block b : new Block[]{Blocks.OAK_FENCE_GATE, Blocks.SPRUCE_FENCE_GATE, Blocks.BIRCH_FENCE_GATE, Blocks.JUNGLE_FENCE_GATE, Blocks.DARK_OAK_FENCE_GATE, Blocks.ACACIA_FENCE_GATE,
                Blocks.OAK_DOOR, Blocks.SPRUCE_DOOR, Blocks.BIRCH_DOOR, Blocks.JUNGLE_DOOR, Blocks.ACACIA_DOOR, Blocks.DARK_OAK_DOOR, Blocks.TRAPDOOR}) use(b, door);
        use(Blocks.LEVER, (p, h, l, f, e) -> {
            MovedBlock b = e.contraption.blocks.get(l);
            if (!e.world.isRemote) { e.change(l, b.state.cycleProperty(BlockLever.POWERED)); e.world.playSound(null, p.getPosition(), net.minecraft.init.SoundEvents.BLOCK_LEVER_CLICK, net.minecraft.util.SoundCategory.BLOCKS, .3f, b.state.getValue(BlockLever.POWERED) ? .5f : .6f); }
            return true;
        });
    }

    /** opens or closes a door, trapdoor or gate, both halves */
    public static boolean swing(net.minecraft.entity.player.EntityPlayer p, BlockPos l, EntityContraption e) {
        MovedBlock b = e.contraption.blocks.get(l);
        if (e.world.isRemote) return true;
        IBlockState s = b.state;
        BlockPos other = null;
        if (s.getBlock() instanceof BlockDoor) {
            other = s.getValue(BlockDoor.HALF) == BlockDoor.EnumDoorHalf.LOWER ? l.up() : l.down();
        }
        IBlockState now = open(s);
        e.change(l, now);
        MovedBlock o = other == null ? null : e.contraption.blocks.get(other);
        if (o != null && o.state.getBlock() == s.getBlock()) e.change(other, open(o.state));
        e.world.playSound(null, p.getPosition(), isOpen(now) ? net.minecraft.init.SoundEvents.BLOCK_WOODEN_DOOR_OPEN : net.minecraft.init.SoundEvents.BLOCK_WOODEN_DOOR_CLOSE, net.minecraft.util.SoundCategory.BLOCKS, .75f, 1);
        return true;
    }
    private static IProperty<Boolean> openOf(IBlockState s) { for (IProperty<?> p : s.getPropertyKeys()) if (p.getName().equals("open") && p.getValueClass() == Boolean.class) { @SuppressWarnings("unchecked") IProperty<Boolean> b = (IProperty<Boolean>) p; return b; } return null; }
    private static IBlockState open(IBlockState s) { IProperty<Boolean> p = openOf(s); return p == null ? s : s.cycleProperty(p); }
    private static boolean isOpen(IBlockState s) { IProperty<Boolean> p = openOf(s); return p != null && s.getValue(p); }

    /** things that hold for every block */
    private static MovedBlock plain(MovedBlock b, @Nullable TileEntity t, World w, BlockPos p) {
        IBlockState s = b.state;
        if (s.getBlock() instanceof BlockButton && s.getValue(BlockButton.POWERED)) s = s.withProperty(BlockButton.POWERED, false);
        if (s.getBlock() instanceof BlockPressurePlate && s.getValue(BlockPressurePlate.POWERED)) s = s.withProperty(BlockPressurePlate.POWERED, false);
        if (b.nbt != null && t instanceof com.electrifiedded.archaiclib.modern.kinetics.TileKinetic) {
            b.nbt.removeTag("Source");
            b.nbt.removeTag("Network");
            b.nbt.setFloat("Speed", 0);
            b.nbt.setBoolean("NeedsSpeedUpdate", true);
        }
        return new MovedBlock(b.pos, s, b.nbt);
    }

    // ---- questions ----

    private static boolean soft(IBlockState s, World w, BlockPos p) { return s.getCollisionBoundingBox(w, p) == Block.NULL_AABB; }

    public static boolean isNeeded(IBlockState s, World w, BlockPos p) {
        if (s.getBlock().isAir(s, w, p)) return false;
        for (Here h : NEEDED) { Boolean b = h.at(s, w, p); if (b != null) return b; }
        if (isBrittle(s)) return true;
        if (s.getMaterial().isLiquid() || s.getBlock() instanceof net.minecraftforge.fluids.IFluidBlock) return false;
        return !soft(s, w, p) && !s.getBlock().isReplaceable(w, p);
    }

    public static boolean isAllowed(IBlockState s, World w, BlockPos p) {
        for (Here h : ALLOWED) { Boolean b = h.at(s, w, p); if (b != null) return b; }
        Block b = s.getBlock();
        if (s.getBlockHardness(w, p) < 0) return false;
        if (b == Blocks.PORTAL || b == Blocks.END_PORTAL || b == Blocks.END_PORTAL_FRAME || b == Blocks.PISTON_EXTENSION || b == Blocks.MOB_SPAWNER) return false;
        if (b instanceof BlockPistonBase) return !s.getValue(BlockPistonBase.EXTENDED);
        // 1.12 pistons do not move tiles, and say so for obsidian too; both move here
        return b == Blocks.OBSIDIAN || b.hasTileEntity(s) || s.getPushReaction() != EnumPushReaction.BLOCK;
    }

    public static boolean isBrittle(IBlockState s) {
        for (Function<IBlockState, Boolean> f : BRITTLE) { Boolean b = f.apply(s); if (b != null) return b; }
        Block b = s.getBlock();
        return b instanceof BlockLadder || b instanceof BlockTorch || b instanceof BlockSign || b instanceof BlockBasePressurePlate || b instanceof BlockLever || b instanceof BlockButton
                || b instanceof BlockRailBase || b instanceof BlockRedstoneDiode || b instanceof BlockRedstoneWire || b instanceof BlockCarpet || b instanceof BlockTripWireHook || b instanceof BlockBanner
                || b instanceof ModernBlock && ((ModernBlock) b).hasProp(ModernProps.FACE);
    }

    private static EnumFacing facing(IBlockState s) { for (IProperty<?> p : s.getPropertyKeys()) if (p.getName().equals("facing") && p.getValueClass() == EnumFacing.class) return (EnumFacing) s.getValue(p); return EnumFacing.UP; }

    /** hangs on the block on this side */
    public static boolean isAttached(IBlockState s, World w, BlockPos p, EnumFacing f) {
        for (Towards t : ATTACHED) { Boolean b = t.at(s, w, p, f); if (b != null) return b; }
        Block b = s.getBlock();
        if (b instanceof BlockLadder || b instanceof BlockWallSign || b instanceof BlockTripWireHook || b instanceof BlockTorch || b instanceof BlockButton || b instanceof BlockBanner.BlockBannerHanging) return facing(s) == f.getOpposite();
        if (b instanceof BlockLever) return s.getValue(BlockLever.FACING).getFacing() == f.getOpposite();
        if (b instanceof BlockDoor) return f == (s.getValue(BlockDoor.HALF) == BlockDoor.EnumDoorHalf.LOWER ? EnumFacing.UP : EnumFacing.DOWN) || f == EnumFacing.DOWN;
        if (b instanceof BlockBed) { EnumFacing d = s.getValue(BlockHorizontal.FACING); return f == (s.getValue(BlockBed.PART) == BlockBed.EnumPartType.HEAD ? d.getOpposite() : d); }
        if (b instanceof ModernBlock && ((ModernBlock) b).hasProp(ModernProps.FACE)) {
            ModernProps.AttachFace a = s.getValue(ModernProps.FACE);
            return f == (a == ModernProps.AttachFace.FLOOR ? EnumFacing.DOWN : a == ModernProps.AttachFace.CEILING ? EnumFacing.UP : facing(s).getOpposite());
        }
        if (w.getTileEntity(p) instanceof com.electrifiedded.archaiclib.modern.multi.IMultiTile) return MultiBlocks.joined(w, p, p.offset(f));
        if (b instanceof BlockStandingSign || b instanceof BlockBasePressurePlate || b instanceof BlockFlowerPot || b instanceof BlockRedstoneDiode || b instanceof BlockRedstoneWire || b instanceof BlockCarpet || b instanceof BlockRailBase || b instanceof BlockBanner.BlockBannerStanding) return f == EnumFacing.DOWN;
        return false;
    }

    public static boolean isLoose(IBlockState s, EnumFacing f) {
        for (Side l : LOOSE) { Boolean b = l.at(s, f); if (b != null) return b; }
        if (s.getBlock() instanceof BlockCarpet) return f == EnumFacing.UP;
        return isBrittle(s);
    }

    /** slime: holds what is beside it */
    public static boolean isSticky(IBlockState s) { return s.getBlock().isStickyBlock(s); }
    private static final Map<Block, Block> STAND_IN = new HashMap<>();
    /** {@code moved} is kept instead of {@code there} */
    public static void standIn(Block there, Block moved) { STAND_IN.put(there, moved); }
    /** the block that has to be in the world where {@code moved} was taken from */
    static Block expected(Block moved, Block there) { return STAND_IN.get(there) == moved ? there : moved; }
    public static NBTTagCompound nbtOf(TileEntity t) { NBTTagCompound n = t.writeToNBT(new NBTTagCompound()); n.removeTag("x"); n.removeTag("y"); n.removeTag("z"); return n; }
}
