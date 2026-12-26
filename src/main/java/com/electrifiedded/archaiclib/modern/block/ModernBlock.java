package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.*;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.logging.log4j.LogManager;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Function;

/**
 * The MCreator 1.20 block in one class: any properties (facing, axis, the "blockstate" IntegerProperty that picks a
 * model, booleans...), given to the constructor; meta = index of the state among all combinations (at most 16, the
 * rest is lost: mark computed props with {@link #derived}). Facing/axis are set on placement like the original
 * (6-way facing: {@link Placement}), shapes per state in 1.20 pixel boxes, spec from {@link ModernSpec}.
 * Port classes extend it and override the 1.12 hooks (updateTick, onBlockActivated, ...) for procedures.
 * <pre>new ModernBlock(ModernSpec.stone().noOcclusion(), ModernProps.FACING6, ModernProps.blockstate(1)).shape(s -> ModernBlock.box(1,0,1,15,15,15))</pre>
 */
public class ModernBlock extends Block {
    public enum Placement { LOOK_OPPOSITE, LOOK, CLICKED_FACE, HORIZONTAL_OPPOSITE, HORIZONTAL }

    private static final ThreadLocal<IProperty<?>[]> PENDING = new ThreadLocal<>();
    private static final ThreadLocal<ModernSpec> PENDING_SPEC = new ThreadLocal<>();

    private final ModernSpec specField;
    /** valid during the super constructor too (Block() calls isOpaqueCube) */
    protected ModernSpec spec() { return specField != null ? specField : PENDING_SPEC.get(); }
    private IProperty<?>[] props;
    private final Set<IProperty<?>> derived = new HashSet<>();
    private List<IBlockState> metaStates;
    private Function<IBlockState, AxisAlignedBB> shape = s -> FULL_BLOCK_AABB;
    private Function<IBlockState, AxisAlignedBB> collision;
    private Placement placement;

    public ModernBlock(ModernSpec s, IProperty<?>... properties) {
        super(stash(s, properties), s.color);
        specField = s;
        props = properties;
        PENDING.remove();
        PENDING_SPEC.remove();
        setSoundType(s.sound);
        setHardness(s.hardness);
        setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        setTickRandomly(s.randomTicks);
        if (s.transparent) setLightOpacity(0);
        s.applyPublic(this);
        IBlockState d = blockState.getBaseState();
        for (IProperty<?> p : properties) {
            if (p instanceof PropertyDirection && p.getAllowedValues().contains(EnumFacing.NORTH)) d = d.withProperty((PropertyDirection) p, EnumFacing.NORTH);
            // 1.12 PropertyBool defaults to true (first of {true,false}); 1.20 BooleanProperty blocks default false
            if (p instanceof net.minecraft.block.properties.PropertyBool) d = d.withProperty((net.minecraft.block.properties.PropertyBool) p, false);
        }
        setDefaultState(d);
        PropertyDirection f = facing();
        placement = f == null ? null : f.getAllowedValues().contains(EnumFacing.UP) ? Placement.LOOK_OPPOSITE : Placement.HORIZONTAL_OPPOSITE;
    }

    private static net.minecraft.block.material.Material stash(ModernSpec s, IProperty<?>[] p) {
        PENDING.set(p);
        PENDING_SPEC.set(s);
        return s.material;
    }

    @Override
    protected BlockStateContainer createBlockState() {
        IProperty<?>[] p = PENDING.get();
        return new BlockStateContainer(this, p != null ? p : new IProperty<?>[0]);
    }

    /** 1.20 Block.box in pixels */
    public static AxisAlignedBB box(double x0, double y0, double z0, double x1, double y1, double z1) {
        return new AxisAlignedBB(x0 / 16, y0 / 16, z0 / 16, x1 / 16, y1 / 16, z1 / 16);
    }

    public ModernBlock shape(Function<IBlockState, AxisAlignedBB> fn) { shape = fn; return this; }
    /** several boxes: things collide with each, the outline is around all */
    public ModernBlock boxes(Function<IBlockState, AxisAlignedBB[]> fn) { boxes = fn; shape = s -> ModernShapes.union(java.util.Arrays.asList(fn.apply(s))); return this; }
    @Nullable private Function<IBlockState, AxisAlignedBB[]> boxes;
    @Override
    public void addCollisionBoxToList(IBlockState s, World w, BlockPos p, AxisAlignedBB in, java.util.List<AxisAlignedBB> l, @Nullable net.minecraft.entity.Entity e, boolean actual) {
        if (boxes == null || s.getCollisionBoundingBox(w, p) == NULL_AABB) { super.addCollisionBoxToList(s, w, p, in, l, e, actual); return; }
        for (AxisAlignedBB b : boxes.apply(actual ? s : s.getActualState(w, p))) addCollisionBoxToList(p, in, l, b);
    }
    public ModernBlock shape(AxisAlignedBB box) { shape = s -> box; return this; }
    /** collision box differing from the outline; null box = no collision */
    public ModernBlock collision(Function<IBlockState, AxisAlignedBB> fn) { collision = fn; return this; }
    public ModernBlock placement(Placement p) { placement = p; return this; }
    /** Properties not saved in meta (computed in getActualState by the subclass). */
    public ModernBlock derived(IProperty<?>... p) { derived.addAll(Arrays.asList(p)); metaStates = null; return this; }

    private boolean looksAround;
    /** the model gets a {@link PlacedState} */
    public ModernBlock looksAround() { looksAround = true; return this; }
    @Override public IBlockState getExtendedState(IBlockState s, IBlockAccess w, BlockPos pos) { return looksAround ? new PlacedState(s, w, pos) : s; }

    public boolean hasProp(IProperty<?> p) { for (IProperty<?> q : props) if (q == p) return true; return false; }

    @Nullable
    public PropertyDirection facing() {
        for (IProperty<?> p : props) if (p instanceof PropertyDirection) return (PropertyDirection) p;
        return null;
    }

    @Nullable
    @SuppressWarnings("unchecked")
    public IProperty<EnumFacing.Axis> axis() {
        for (IProperty<?> p : props) if (p.getName().equals("axis") && p.getValueClass() == EnumFacing.Axis.class) return (IProperty<EnumFacing.Axis>) p;
        return null;
    }

    // ---- meta ----

    private List<IBlockState> metaStates() {
        if (metaStates != null) return metaStates;
        List<IBlockState> l = new ArrayList<>();
        l.add(getDefaultState());
        for (IProperty<?> p : props) {
            if (derived.contains(p)) continue;
            List<IBlockState> n = new ArrayList<>();
            for (IBlockState s : l) for (Comparable<?> v : p.getAllowedValues()) n.add(with(s, p, v));
            l = n;
        }
        // still in the constructor: computed props are not marked yet
        if (getRegistryName() == null) return l.size() > 16 ? new ArrayList<>(l.subList(0, 16)) : l;
        if (l.size() > 16) {
            LogManager.getLogger("ArchaicLib/ModernBlock").warn("{}: {} states do not fit in meta, keeping 16", getRegistryName(), l.size());
            l = new ArrayList<>(l.subList(0, 16));
        }
        return metaStates = l;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static IBlockState with(IBlockState s, IProperty p, Comparable v) { return s.withProperty(p, v); }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private IBlockState strip(IBlockState s) {
        IBlockState d = s;
        for (IProperty p : derived) d = d.withProperty(p, getDefaultState().getValue(p));
        return d;
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        List<IBlockState> l = metaStates();
        return meta >= 0 && meta < l.size() ? l.get(meta) : getDefaultState();
    }

    @Override
    public int getMetaFromState(IBlockState s) {
        int i = metaStates().indexOf(strip(s));
        return Math.max(i, 0);
    }

    // ---- placement / rotation ----

    @Override
    public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, int meta, EntityLivingBase placer) {
        IBlockState s = getDefaultState();
        PropertyDirection f = facing();
        if (f != null && placement != null) {
            EnumFacing d;
            switch (placement) {
                case LOOK: d = EnumFacing.getDirectionFromEntityLiving(pos, placer).getOpposite(); break;
                case LOOK_OPPOSITE: d = EnumFacing.getDirectionFromEntityLiving(pos, placer); break;
                case CLICKED_FACE: d = side; break;
                case HORIZONTAL: d = placer.getHorizontalFacing(); break;
                default: d = placer.getHorizontalFacing().getOpposite();
            }
            if (f.getAllowedValues().contains(d)) s = s.withProperty(f, d);
        }
        IProperty<EnumFacing.Axis> a = axis();
        if (a != null) s = s.withProperty(a, side.getAxis());
        if (hasProp(ModernProps.FACE)) {
            // FaceAttachedHorizontalDirectionalBlock: clicked face -> face + facing
            ModernProps.AttachFace af = side == EnumFacing.UP ? ModernProps.AttachFace.FLOOR : side == EnumFacing.DOWN ? ModernProps.AttachFace.CEILING : ModernProps.AttachFace.WALL;
            s = s.withProperty(ModernProps.FACE, af);
            if (f != null) s = s.withProperty(f, af == ModernProps.AttachFace.WALL ? side : placer.getHorizontalFacing());
        }
        return s;
    }

    /** all six directions, the one the player looks along first */
    public static EnumFacing[] lookOrder(EntityLivingBase p) {
        net.minecraft.util.math.Vec3d v = p.getLookVec();
        EnumFacing[] l = EnumFacing.VALUES.clone();
        Arrays.sort(l, Comparator.comparingDouble(f -> -(v.x * f.getXOffset() + v.y * f.getYOffset() + v.z * f.getZOffset())));
        return l;
    }

    @Override
    public IBlockState withRotation(IBlockState s, Rotation r) {
        PropertyDirection f = facing();
        if (f != null) { EnumFacing d = r.rotate(s.getValue(f)); if (f.getAllowedValues().contains(d)) return s.withProperty(f, d); }
        IProperty<EnumFacing.Axis> a = axis();
        if (a != null && (r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90)) {
            EnumFacing.Axis x = s.getValue(a);
            if (x != EnumFacing.Axis.Y) return s.withProperty(a, x == EnumFacing.Axis.X ? EnumFacing.Axis.Z : EnumFacing.Axis.X);
        }
        return s;
    }

    @Override
    public IBlockState withMirror(IBlockState s, Mirror m) {
        PropertyDirection f = facing();
        return f != null ? s.withRotation(m.toRotation(s.getValue(f))) : s;
    }

    // ---- shape / rendering ----

    @Override public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos pos) { return shape.apply(s.getActualState(w, pos)); }

    @Nullable
    @Override
    public AxisAlignedBB getCollisionBoundingBox(IBlockState s, IBlockAccess w, BlockPos pos) {
        if (spec().noCollision) return NULL_AABB;
        if (collision != null) return collision.apply(s);
        return super.getCollisionBoundingBox(s, w, pos);
    }

    @Override public boolean isOpaqueCube(IBlockState s) { return !spec().transparent; }
    @Override public boolean isFullCube(IBlockState s) { return !spec().transparent; }
    @Override public boolean isPassable(IBlockAccess w, BlockPos pos) { return spec().noCollision; }
    @Override public boolean isReplaceable(IBlockAccess w, BlockPos pos) { return spec().replaceable; }

    /** Forge asks only for full cubes here; a block may be solid on some sides */
    @Override
    public boolean isSideSolid(IBlockState s, IBlockAccess w, BlockPos p, EnumFacing f) { return super.isSideSolid(s, w, p, f) || spec().transparent && s.getBlockFaceShape(w, p, f) == BlockFaceShape.SOLID; }

    @Override
    public BlockFaceShape getBlockFaceShape(IBlockAccess w, IBlockState s, BlockPos p, EnumFacing f) {
        return spec().transparent ? BlockFaceShape.UNDEFINED : BlockFaceShape.SOLID;
    }

    @SideOnly(Side.CLIENT) @Override public BlockRenderLayer getRenderLayer() { return spec().layer; }

    @SideOnly(Side.CLIENT)
    @Override
    public boolean shouldSideBeRendered(IBlockState s, IBlockAccess w, BlockPos pos, EnumFacing side) {
        if (spec().layer == BlockRenderLayer.TRANSLUCENT && w.getBlockState(pos.offset(side)).getBlock() == this) return false;
        return super.shouldSideBeRendered(s, w, pos, side);
    }

    @Override public int damageDropped(IBlockState s) { return 0; }

    // ---- procedures (ModernBehavior) ----
    protected final ModernBehavior behavior = new ModernBehavior();
    /** wire MCreator procedures: {@code block.behavior().onTick(...).onUse(...)} */
    public ModernBehavior behavior() { return behavior; }
    @Override public void onBlockAdded(net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.block.state.IBlockState s) { super.onBlockAdded(w, pos, s); behavior.added(this, w, pos, s); }
    @Override public void updateTick(net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.block.state.IBlockState s, java.util.Random r) { super.updateTick(w, pos, s, r); if (w.getBlockState(pos) == s) behavior.tick(this, w, pos, s, r); }
    @Override public void onEntityCollision(net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.block.state.IBlockState s, net.minecraft.entity.Entity e) { super.onEntityCollision(w, pos, s, e); if (behavior.collide != null) behavior.collide.run(w, pos, s, e); }
    @Override public void neighborChanged(net.minecraft.block.state.IBlockState s, net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.block.Block b, net.minecraft.util.math.BlockPos from) { super.neighborChanged(s, w, pos, b, from); if (behavior.neighbor != null && !w.isRemote && w.getBlockState(pos).getBlock() == this) behavior.neighbor.run(w, pos, w.getBlockState(pos)); }
    @Override public boolean onBlockActivated(net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.block.state.IBlockState s, net.minecraft.entity.player.EntityPlayer p, net.minecraft.util.EnumHand hand, net.minecraft.util.EnumFacing f, float hx, float hy, float hz) { return behavior.use != null && behavior.use.run(w, pos, s, p, hand, f); }
    @Override public boolean removedByPlayer(net.minecraft.block.state.IBlockState s, net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.entity.player.EntityPlayer p, boolean harvest) { boolean r = super.removedByPlayer(s, w, pos, p, harvest); if (r && behavior.broken != null && !w.isRemote) behavior.broken.run(w, pos, s, p); return r; }
    @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT) @Override public void randomDisplayTick(net.minecraft.block.state.IBlockState s, net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, java.util.Random r) { super.randomDisplayTick(s, w, pos, r); if (behavior.display != null) behavior.display.run(w, pos, s, r); }
    @Override public boolean canProvidePower(net.minecraft.block.state.IBlockState s) { return behavior.power != null || super.canProvidePower(s); }
    @Override public int getWeakPower(net.minecraft.block.state.IBlockState s, net.minecraft.world.IBlockAccess w, net.minecraft.util.math.BlockPos pos, net.minecraft.util.EnumFacing side) { return behavior.power != null ? behavior.power.get(s) : super.getWeakPower(s, w, pos, side); }
}
