package com.electrifiedded.archaiclib.haev.tool;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;

/**
 * The Structure Wand (requirement §2). In-world interactions:
 * <ul>
 *   <li>Right-click a block - set corner A, then corner B, then A again (WorldEdit-style box).</li>
 *   <li>Sneak + right-click a block inside the box - mark it the controller origin.</li>
 * </ul>
 * Everything else (port marking with a role, capture/export, test/preview, undo/redo, clear)
 * is driven by {@code /structuretool ...} so no GUI is required. Selection lives in the item's
 * NBT ({@link WandData}) and thus renders client-side for free (see {@code SelectionRenderer}).
 */
public class ItemStructureWand extends Item {

    public ItemStructureWand() {
        setRegistryName(Tags.MOD_ID, "structure_wand");
        setTranslationKey(Tags.MOD_ID + ".structure_wand");
        setMaxStackSize(1);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                      EnumFacing facing, float hx, float hy, float hz) {
        ItemStack stack = player.getHeldItem(hand);
        if (world.isRemote) return EnumActionResult.SUCCESS;

        if (player.isSneaking()) {
            WandData.setController(stack, pos);
            msg(player, "Controller origin set to " + fmt(pos));
            return EnumActionResult.SUCCESS;
        }

        // Toggle A/B: set A if A is unset or the box is already complete; else set B.
        if (WandData.getA(stack) == null || WandData.hasBox(stack)) {
            if (WandData.hasBox(stack)) WandData.clear(stack);
            WandData.setA(stack, pos);
            msg(player, "Point A = " + fmt(pos));
        } else {
            WandData.setB(stack, pos);
            msg(player, "Point B = " + fmt(pos) + "  (box ready - /structuretool export)");
        }
        return EnumActionResult.SUCCESS;
    }

    private static void msg(EntityPlayer p, String s) {
        p.sendStatusMessage(new TextComponentString("[Wand] " + s), true);
    }

    private static String fmt(BlockPos p) {
        return "(" + p.getX() + ", " + p.getY() + ", " + p.getZ() + ")";
    }
}
