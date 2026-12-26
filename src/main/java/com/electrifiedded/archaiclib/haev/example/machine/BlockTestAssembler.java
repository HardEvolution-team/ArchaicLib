package com.electrifiedded.archaiclib.haev.example.machine;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/**
 * Controller block for {@link TileTestAssembler}. Mirrors {@code BlockMultiblockDemo}: a
 * {@code FACING} property set from placement (feeds pattern autorotation) and a {@code FORMED}
 * property that drives the blockstate model. Right-click runs a full structure scan and reports
 * the formed status / failure reason to the player.
 */
public class BlockTestAssembler extends Block {

    public static final PropertyDirection FACING = PropertyDirection.create("facing", EnumFacing.Plane.HORIZONTAL);
    public static final PropertyBool FORMED = PropertyBool.create("formed");

    /** Set once registered, so the pattern can reference the controller block. */
    public static BlockTestAssembler INSTANCE;

    public BlockTestAssembler() {
        super(Material.IRON);
        INSTANCE = this;
        setRegistryName(Tags.MOD_ID, "test_assembler");
        setTranslationKey(Tags.MOD_ID + ".test_assembler");
        setDefaultState(blockState.getBaseState()
                .withProperty(FACING, EnumFacing.NORTH)
                .withProperty(FORMED, false));
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING, FORMED);
    }

    // Meta packing: bits 0-1 = horizontal facing, bit 2 = formed.
    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(FACING).getHorizontalIndex() | (state.getValue(FORMED) ? 4 : 0);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState()
                .withProperty(FACING, EnumFacing.byHorizontalIndex(meta & 3))
                .withProperty(FORMED, (meta & 4) != 0);
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return true;
    }

    @Nullable
    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return new TileTestAssembler();
    }

    // --- facing from placement, mirrored into the TE ---

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing, float hx, float hy, float hz,
                                            int meta, EntityLivingBase placer, EnumHand hand) {
        return getDefaultState().withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }

    @Override
    public void onBlockPlacedBy(World world, BlockPos pos, IBlockState state, EntityLivingBase placer, ItemStack stack) {
        TileEntity te = world.getTileEntity(pos);
        if (te instanceof TileTestAssembler) {
            ((TileTestAssembler) te).setFacing(state.getValue(FACING));
        }
    }

    // --- triggers: click = full scan, neighbour change = coalesced check ---

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
        TileEntity te = world.getTileEntity(pos);
        if (te instanceof TileTestAssembler) {
            TileTestAssembler ctrl = (TileTestAssembler) te;
            if (!world.isRemote) {
                if (player.isSneaking()) {
                    // Sneak = force a structure re-scan and report the result in chat.
                    ctrl.requestFullScan();
                    String status;
                    if (ctrl.isFormed()) {
                        status = ctrl.isWorking()
                                ? "Formed (OK) - running (" + ctrl.getProgressScaled(100) + "%)"
                                : "Formed (OK) - idle (insert inputs + energy)";
                    } else if (ctrl.getLastFailureReason() != null) {
                        status = "Not formed: " + ctrl.getLastFailureReason();
                    } else {
                        status = "Checking... sneak-click again to see the result";
                    }
                    player.sendStatusMessage(new TextComponentString(status), false);
                } else {
                    // Plain click = open the controller GUI (progress + EU + status).
                    player.openGui(com.electrifiedded.archaiclib.haev.HaevModule.host(), 0, world, pos.getX(), pos.getY(), pos.getZ());
                }
            }
            return true;
        }
        return false;
    }

    @Override
    public void neighborChanged(IBlockState state, World world, BlockPos pos, Block block, BlockPos fromPos) {
        TileEntity te = world.getTileEntity(pos);
        if (te instanceof TileTestAssembler) {
            ((TileTestAssembler) te).onNeighborChange(fromPos);
        }
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return true;
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return true;
    }

    @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT)
    @Override
    public net.minecraft.util.BlockRenderLayer getRenderLayer() {
        // Front screen overlay has transparency - render on CUTOUT so it isn't opaque white.
        return net.minecraft.util.BlockRenderLayer.CUTOUT_MIPPED;
    }
}
