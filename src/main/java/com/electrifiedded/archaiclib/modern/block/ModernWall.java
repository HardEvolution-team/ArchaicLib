package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.properties.PropertyEnum;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.List;

/** 1.20 WallBlock: up + north/east/south/west none|low|tall (tall when something is above), all computed. */
public class ModernWall extends Block {
    public static final PropertyBool UP = PropertyBool.create("up");
    public static final PropertyEnum<ModernProps.WallSide> NORTH = PropertyEnum.create("north", ModernProps.WallSide.class),
            EAST = PropertyEnum.create("east", ModernProps.WallSide.class), SOUTH = PropertyEnum.create("south", ModernProps.WallSide.class),
            WEST = PropertyEnum.create("west", ModernProps.WallSide.class);
    private static final AxisAlignedBB POST = new AxisAlignedBB(0.25, 0, 0.25, 0.75, 1, 0.75);

    public ModernWall(ModernSpec s) {
        super(s.material, s.color);
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
        setDefaultState(blockState.getBaseState().withProperty(UP, true).withProperty(NORTH, ModernProps.WallSide.NONE)
                .withProperty(EAST, ModernProps.WallSide.NONE).withProperty(SOUTH, ModernProps.WallSide.NONE).withProperty(WEST, ModernProps.WallSide.NONE));
        useNeighborBrightness = true;
    }

    @Override protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, UP, NORTH, EAST, SOUTH, WEST); }
    @Override public IBlockState getStateFromMeta(int m) { return getDefaultState(); }
    @Override public int getMetaFromState(IBlockState s) { return 0; }

    protected boolean connects(IBlockAccess w, BlockPos pos, EnumFacing f) {
        BlockPos o = pos.offset(f);
        IBlockState s = w.getBlockState(o);
        Block b = s.getBlock();
        if (b instanceof ModernWall || b instanceof net.minecraft.block.BlockWall) return true;
        if (b instanceof BlockFenceGate) return s.getValue(BlockFenceGate.FACING).getAxis() != f.getAxis();
        return s.getBlockFaceShape(w, o, f.getOpposite()) == BlockFaceShape.SOLID && !isExceptBlockForAttachWithPiston(b);
    }

    private ModernProps.WallSide side(IBlockAccess w, BlockPos pos, EnumFacing f, boolean tallAbove) {
        if (!connects(w, pos, f)) return ModernProps.WallSide.NONE;
        return tallAbove ? ModernProps.WallSide.TALL : ModernProps.WallSide.LOW;
    }

    @Override
    public IBlockState getActualState(IBlockState s, IBlockAccess w, BlockPos pos) {
        IBlockState above = w.getBlockState(pos.up());
        boolean tall = above.getBlockFaceShape(w, pos.up(), EnumFacing.DOWN) != BlockFaceShape.UNDEFINED || above.getBlock() instanceof ModernWall;
        ModernProps.WallSide n = side(w, pos, EnumFacing.NORTH, tall), e = side(w, pos, EnumFacing.EAST, tall),
                so = side(w, pos, EnumFacing.SOUTH, tall), we = side(w, pos, EnumFacing.WEST, tall);
        boolean ns = n != ModernProps.WallSide.NONE && so != ModernProps.WallSide.NONE && e == ModernProps.WallSide.NONE && we == ModernProps.WallSide.NONE;
        boolean ew = e != ModernProps.WallSide.NONE && we != ModernProps.WallSide.NONE && n == ModernProps.WallSide.NONE && so == ModernProps.WallSide.NONE;
        boolean up = !(ns || ew) || (above.getBlock() instanceof ModernWall && above.getActualState(w, pos.up()).getValue(UP))
                || above.getBlock() instanceof net.minecraft.block.BlockTorch;
        return s.withProperty(UP, up).withProperty(NORTH, n).withProperty(EAST, e).withProperty(SOUTH, so).withProperty(WEST, we);
    }

    private static AxisAlignedBB bounds(IBlockState s, double h) {
        double x0 = s.getValue(WEST) != ModernProps.WallSide.NONE ? 0 : 0.25, x1 = s.getValue(EAST) != ModernProps.WallSide.NONE ? 1 : 0.75;
        double z0 = s.getValue(NORTH) != ModernProps.WallSide.NONE ? 0 : 0.25, z1 = s.getValue(SOUTH) != ModernProps.WallSide.NONE ? 1 : 0.75;
        return new AxisAlignedBB(x0, 0, z0, x1, h, z1);
    }

    @Override public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos p) { return bounds(s.getActualState(w, p), 1); }
    @Nullable @Override public AxisAlignedBB getCollisionBoundingBox(IBlockState s, IBlockAccess w, BlockPos p) { return bounds(s.getActualState(w, p), 1.5); }

    @Override
    public void addCollisionBoxToList(IBlockState s, World w, BlockPos p, AxisAlignedBB box, List<AxisAlignedBB> out, @Nullable Entity e, boolean actual) {
        IBlockState a = s.getActualState(w, p);
        addCollisionBoxToList(p, box, out, POST.setMaxY(1.5));
        if (a.getValue(NORTH) != ModernProps.WallSide.NONE) addCollisionBoxToList(p, box, out, new AxisAlignedBB(0.3125, 0, 0, 0.6875, 1.5, 0.5));
        if (a.getValue(SOUTH) != ModernProps.WallSide.NONE) addCollisionBoxToList(p, box, out, new AxisAlignedBB(0.3125, 0, 0.5, 0.6875, 1.5, 1));
        if (a.getValue(WEST) != ModernProps.WallSide.NONE) addCollisionBoxToList(p, box, out, new AxisAlignedBB(0, 0, 0.3125, 0.5, 1.5, 0.6875));
        if (a.getValue(EAST) != ModernProps.WallSide.NONE) addCollisionBoxToList(p, box, out, new AxisAlignedBB(0.5, 0, 0.3125, 1, 1.5, 0.6875));
    }

    @Override public boolean isOpaqueCube(IBlockState s) { return false; }
    @Override public boolean isFullCube(IBlockState s) { return false; }
    @Override public boolean isPassable(IBlockAccess w, BlockPos p) { return false; }
    @Override public boolean canPlaceTorchOnTop(IBlockState s, IBlockAccess w, BlockPos p) { return true; }

    @Override
    public BlockFaceShape getBlockFaceShape(IBlockAccess w, IBlockState s, BlockPos p, EnumFacing f) {
        return f != EnumFacing.UP && f != EnumFacing.DOWN ? BlockFaceShape.MIDDLE_POLE_THICK : BlockFaceShape.CENTER_BIG;
    }

    @Override public boolean canBeConnectedTo(IBlockAccess w, BlockPos p, EnumFacing f) { return true; }
}
