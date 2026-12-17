package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.Block;
import net.minecraft.block.properties.PropertyEnum;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.Random;

/** 1.20 SlabBlock: one block with type=bottom|top|double (the 1.20 json loads as is); item: ModernSlabItem. */
public class ModernSlab extends Block {
    public static final PropertyEnum<ModernProps.SlabType> TYPE = PropertyEnum.create("type", ModernProps.SlabType.class);
    private static final AxisAlignedBB BOTTOM = new AxisAlignedBB(0, 0, 0, 1, 0.5, 1), TOP = new AxisAlignedBB(0, 0.5, 0, 1, 1, 1);
    private final ModernSpec spec;

    public ModernSlab(ModernSpec s) {
        super(s.material, s.color);
        spec = s;
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
        setDefaultState(blockState.getBaseState().withProperty(TYPE, ModernProps.SlabType.BOTTOM));
        useNeighborBrightness = true;
        setLightOpacity(0);
    }

    @Override protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, TYPE); }
    @Override public IBlockState getStateFromMeta(int m) { return getDefaultState().withProperty(TYPE, ModernProps.SlabType.values()[Math.min(m, 2)]); }
    @Override public int getMetaFromState(IBlockState s) { return s.getValue(TYPE).ordinal(); }
    public static boolean isDouble(IBlockState s) { return s.getValue(TYPE) == ModernProps.SlabType.DOUBLE; }

    @Override
    public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, int meta, EntityLivingBase placer) {
        boolean top = side == EnumFacing.DOWN || (side != EnumFacing.UP && hy > 0.5);
        return getDefaultState().withProperty(TYPE, top ? ModernProps.SlabType.TOP : ModernProps.SlabType.BOTTOM);
    }

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos p) {
        switch (s.getValue(TYPE)) { case BOTTOM: return BOTTOM; case TOP: return TOP; default: return FULL_BLOCK_AABB; }
    }

    @Override public boolean isOpaqueCube(IBlockState s) { return isDouble(s) && spec.layer == BlockRenderLayer.SOLID; }
    @Override public boolean isFullCube(IBlockState s) { return isDouble(s); }
    @Override public boolean isTopSolid(IBlockState s) { return s.getValue(TYPE) != ModernProps.SlabType.BOTTOM; }

    @Override
    public BlockFaceShape getBlockFaceShape(IBlockAccess w, IBlockState s, BlockPos p, EnumFacing f) {
        ModernProps.SlabType t = s.getValue(TYPE);
        if (t == ModernProps.SlabType.DOUBLE) return BlockFaceShape.SOLID;
        if (f == EnumFacing.UP && t == ModernProps.SlabType.TOP) return BlockFaceShape.SOLID;
        return f == EnumFacing.DOWN && t == ModernProps.SlabType.BOTTOM ? BlockFaceShape.SOLID : BlockFaceShape.UNDEFINED;
    }

    @Override
    public boolean doesSideBlockRendering(IBlockState s, IBlockAccess w, BlockPos p, EnumFacing f) {
        ModernProps.SlabType t = s.getValue(TYPE);
        if (t == ModernProps.SlabType.DOUBLE) return spec.layer == BlockRenderLayer.SOLID;
        return (f == EnumFacing.UP && t == ModernProps.SlabType.TOP) || (f == EnumFacing.DOWN && t == ModernProps.SlabType.BOTTOM);
    }

    @Override public int quantityDropped(IBlockState s, int fortune, Random r) { return isDouble(s) ? 2 : 1; }
    @Override public int damageDropped(IBlockState s) { return 0; }
    @SideOnly(Side.CLIENT) @Override public BlockRenderLayer getRenderLayer() { return spec.layer; }
}
