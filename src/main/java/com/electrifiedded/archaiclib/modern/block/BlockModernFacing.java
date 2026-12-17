package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockHorizontal;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.Item;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Mirror;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.EnumMap;
import java.util.Random;

/**
 * The MCreator "custom model, rotatable" block (HorizontalDirectionalBlock FACING, noOcclusion, per-facing
 * getShape switch with Block.box pixel values, fixed drop). 1.20 blockstate files with facing=... variants load as is.
 * <pre>new BlockModernFacing(Material.CLOTH, SoundType.SLIME).shape(EnumFacing.NORTH, 0,0,0, 12,9,15).defaultShape(4,0,1,16,9,16).drops(Items.ROTTEN_FLESH, 3)</pre>
 */
public class BlockModernFacing extends Block {
    public static final PropertyDirection FACING = BlockHorizontal.FACING;
    private final EnumMap<EnumFacing, AxisAlignedBB> shapes = new EnumMap<>(EnumFacing.class);
    private AxisAlignedBB defShape = FULL_BLOCK_AABB;
    private Item drop;
    private int dropCount = 1;
    private BlockRenderLayer layer = BlockRenderLayer.CUTOUT;

    public BlockModernFacing(Material m, SoundType sound) {
        super(m);
        setSoundType(sound);
        setDefaultState(blockState.getBaseState().withProperty(FACING, EnumFacing.NORTH));
    }

    /** 1.20 Block.box in pixels */
    public static AxisAlignedBB box(double x0, double y0, double z0, double x1, double y1, double z1) {
        return new AxisAlignedBB(x0 / 16, y0 / 16, z0 / 16, x1 / 16, y1 / 16, z1 / 16);
    }

    public BlockModernFacing shape(EnumFacing f, double x0, double y0, double z0, double x1, double y1, double z1) { shapes.put(f, box(x0, y0, z0, x1, y1, z1)); return this; }
    public BlockModernFacing defaultShape(double x0, double y0, double z0, double x1, double y1, double z1) { defShape = box(x0, y0, z0, x1, y1, z1); return this; }
    public BlockModernFacing drops(Item item, int count) { drop = item; dropCount = count; return this; }
    /** 1.20 model render_type: translucent / cutout / solid */
    public BlockModernFacing layer(BlockRenderLayer l) { layer = l; return this; }

    @Override protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, FACING); }
    @Override public IBlockState getStateFromMeta(int meta) { return getDefaultState().withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3)); }
    @Override public int getMetaFromState(IBlockState s) { return s.getValue(FACING).getHorizontalIndex(); }
    @Override public IBlockState withRotation(IBlockState s, Rotation r) { return s.withProperty(FACING, r.rotate(s.getValue(FACING))); }
    @Override public IBlockState withMirror(IBlockState s, Mirror m) { return s.withRotation(m.toRotation(s.getValue(FACING))); }

    @Override
    public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, int meta, EntityLivingBase placer) {
        return getDefaultState().withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }

    @Override public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos pos) { return shapes.getOrDefault(s.getValue(FACING), defShape); }
    @Override public boolean isOpaqueCube(IBlockState s) { return false; }
    @Override public boolean isFullCube(IBlockState s) { return false; }
    @Override public BlockFaceShape getBlockFaceShape(IBlockAccess w, IBlockState s, BlockPos p, EnumFacing f) { return BlockFaceShape.UNDEFINED; }
    @Override public int getLightOpacity(IBlockState s, IBlockAccess w, BlockPos p) { return 0; }
    @SideOnly(Side.CLIENT) @Override public BlockRenderLayer getRenderLayer() { return layer; }
    @Override public Item getItemDropped(IBlockState s, Random r, int fortune) { return drop != null ? drop : super.getItemDropped(s, r, fortune); }
    @Override public int quantityDropped(Random r) { return drop != null ? dropCount : 1; }
}
