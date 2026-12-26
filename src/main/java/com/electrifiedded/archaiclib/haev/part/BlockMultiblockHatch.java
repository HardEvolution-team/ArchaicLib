package com.electrifiedded.archaiclib.haev.part;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * A single block class for all hatch types — each instance carries a tile-entity factory.
 * Keeps registration to one class instead of five near-identical blocks. The pattern decides a
 * hatch's role via {@code PortRole}; the block only supplies the TE.
 *
 * <p>Hatches whose tile-entity has a GUI (item/fluid) open it on right-click via the mod's
 * shared {@code CommonGuiHandler}.
 */
public class BlockMultiblockHatch extends Block {

    /** Horizontal facing = the FRONT (overlay) face; energy flows only through this side. */
    public static final PropertyDirection FACING = PropertyDirection.create("facing", EnumFacing.Plane.HORIZONTAL);

    private final Supplier<TileEntity> teFactory;

    public BlockMultiblockHatch(String name, Supplier<TileEntity> teFactory) {
        super(Material.IRON);
        this.teFactory = teFactory;
        setRegistryName(Tags.MOD_ID, name);
        setTranslationKey(Tags.MOD_ID + "." + name);
        setDefaultState(blockState.getBaseState().withProperty(FACING, EnumFacing.NORTH));
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING);
    }

    // Meta packing: bits 0-1 = horizontal facing index.
    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(FACING).getHorizontalIndex();
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState().withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3));
    }

    // Front faces outward from the placer (like the demo controller).
    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing, float hx, float hy, float hz,
                                            int meta, EntityLivingBase placer, EnumHand hand) {
        return getDefaultState().withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return true;
    }

    @Nullable
    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return teFactory.get();
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
        TileEntity te = world.getTileEntity(pos);
        // Fluid hatch: try bucket/fluid-container interaction first, then open the GUI.
        if (te instanceof TileFluidHatch) {
            if (!player.getHeldItem(hand).isEmpty()
                    && net.minecraftforge.fluids.FluidUtil.interactWithFluidHandler(
                            player, hand, ((TileFluidHatch) te).getTank())) {
                return true;
            }
            if (!world.isRemote) {
                player.openGui(com.electrifiedded.archaiclib.haev.HaevModule.host(), 0, world, pos.getX(), pos.getY(), pos.getZ());
            }
            return true;
        }
        if (te instanceof TileItemHatch) {
            if (!world.isRemote) {
                player.openGui(com.electrifiedded.archaiclib.haev.HaevModule.host(), 0, world, pos.getX(), pos.getY(), pos.getZ());
            }
            return true;
        }
        if (te instanceof TileEnergyHatch) {
            if (!world.isRemote) {
                player.openGui(com.electrifiedded.archaiclib.haev.HaevModule.host(), 0, world, pos.getX(), pos.getY(), pos.getZ());
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return true;
    }

    @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT)
    @Override
    public net.minecraft.util.BlockRenderLayer getRenderLayer() {
        // The front overlay texture has transparency; render on CUTOUT so transparent pixels are
        // discarded (revealing the casing behind) instead of drawing opaque white on the SOLID layer.
        return net.minecraft.util.BlockRenderLayer.CUTOUT_MIPPED;
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return true;
    }
}
