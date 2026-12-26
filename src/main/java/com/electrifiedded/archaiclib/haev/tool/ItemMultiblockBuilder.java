package com.electrifiedded.archaiclib.haev.tool;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.multiblock.BlockInfo;
import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockControllerBase;
import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockShapeInfo;
import com.electrifiedded.archaiclib.haev.api.multiblock.Pattern;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;

import java.util.Map;

/**
 * Multiblock Auto-Builder: right-click ANY placed multiblock controller to construct its full
 * structure around it, read from the controller's own {@link MultiblockControllerBase#getShapeInfo()}
 * and oriented to the controller's facing. Creative v1 — no inventory cost, only fills
 * air/replaceable cells, never overwrites the controller.
 */
public class ItemMultiblockBuilder extends Item {

    public ItemMultiblockBuilder() {
        setRegistryName(Tags.MOD_ID, "multiblock_builder");
        setTranslationKey(Tags.MOD_ID + ".multiblock_builder");
        setMaxStackSize(1);
        setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                      EnumFacing facing, float hx, float hy, float hz) {
        TileEntity te = world.getTileEntity(pos);
        if (!(te instanceof MultiblockControllerBase)) {
            if (!world.isRemote) {
                player.sendStatusMessage(
                        new TextComponentString("Right-click a multiblock controller to auto-build."), true);
            }
            return EnumActionResult.PASS;
        }
        if (world.isRemote) return EnumActionResult.SUCCESS;

        MultiblockControllerBase ctrl = (MultiblockControllerBase) te;
        MultiblockShapeInfo shape = ctrl.getShapeInfo();
        if (shape == null || shape.getControllerCell() == null) {
            player.sendStatusMessage(
                    new TextComponentString("This controller has no buildable shape."), true);
            return EnumActionResult.SUCCESS;
        }

        int placed = build(world, pos, ctrl.getFacing(), shape);
        ctrl.requestFullScan();
        player.sendStatusMessage(new TextComponentString("Structure built (" + placed + " blocks)"), true);
        return EnumActionResult.SUCCESS;
    }

    /** Place every non-controller cell of {@code shape}, rotated onto {@code facing}. */
    private static int build(World world, BlockPos ctrlPos, EnumFacing facing, MultiblockShapeInfo shape) {
        BlockPos ctrlCell = shape.getControllerCell();
        int[] out = new int[2];
        int placed = 0;
        for (Map.Entry<BlockPos, BlockInfo> e : shape.getBlocks().entrySet()) {
            BlockPos cell = e.getKey();
            // Canonical offset from the controller cell, then rotate by facing.
            int cx = cell.getX() - ctrlCell.getX();
            int cy = cell.getY() - ctrlCell.getY();
            int cz = cell.getZ() - ctrlCell.getZ();
            Pattern.rotate(cx, cz, facing, out);
            BlockPos worldPos = ctrlPos.add(out[0], cy, out[1]);
            if (worldPos.equals(ctrlPos)) continue; // never overwrite the controller

            IBlockState existing = world.getBlockState(worldPos);
            if (!(existing.getBlock().isReplaceable(world, worldPos) || existing.getMaterial().isReplaceable())) {
                continue;
            }
            world.setBlockState(worldPos, orient(e.getValue().getBlockState(), facing));
            placed++;
        }
        return placed;
    }

    /**
     * Rotate a placed block's horizontal FACING by the controller's facing, so a hatch whose
     * canonical (facing-NORTH) front points a given way ends up pointing outward correctly after
     * the whole structure is rotated. Blocks without a hatch FACING are returned unchanged.
     */
    @SuppressWarnings("unchecked")
    private static IBlockState orient(IBlockState state, EnumFacing controllerFacing) {
        // any block with a horizontal "facing" property (library hatches and mod hatches alike)
        for (net.minecraft.block.properties.IProperty<?> prop : state.getPropertyKeys()) {
            if (!"facing".equals(prop.getName()) || prop.getValueClass() != EnumFacing.class) continue;
            net.minecraft.block.properties.IProperty<EnumFacing> fp = (net.minecraft.block.properties.IProperty<EnumFacing>) prop;
            EnumFacing rotated = rotateFacing(state.getValue(fp), controllerFacing);
            return fp.getAllowedValues().contains(rotated) ? state.withProperty(fp, rotated) : state;
        }
        return state;
    }

    /** Apply the same NORTH→facing horizontal rotation used by {@link Pattern#rotate} to a facing. */
    private static EnumFacing rotateFacing(EnumFacing canonical, EnumFacing controllerFacing) {
        if (canonical.getAxis() == EnumFacing.Axis.Y) return canonical;
        int[] out = new int[2];
        Pattern.rotate(canonical.getXOffset(), canonical.getZOffset(), controllerFacing, out);
        EnumFacing r = EnumFacing.getFacingFromVector(out[0], 0, out[1]);
        return r.getAxis() == EnumFacing.Axis.Y ? canonical : r;
    }
}
