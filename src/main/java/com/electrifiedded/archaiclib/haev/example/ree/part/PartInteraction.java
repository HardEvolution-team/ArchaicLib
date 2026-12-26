package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartPicker;
import com.electrifiedded.archaiclib.haev.api.ree.part.ReePartManager;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Server half of part interaction. The client decides what the crosshair is on and sends an
 * {@link PartMessages.Action}; this validates it (the part exists, is within reach) and performs it:
 * open the part's GUI, flip a switch, or break the part (returning its item with its tuned values).
 *
 * <p>It also vetoes the VANILLA interaction server-side whenever a part body is in front of the block
 * the player clicked — the client cancels its own event but Forge still forwards the click, and we
 * must not let the item behind the part (or the block) act on it.
 */
public final class PartInteraction {

    public static final int GUI_ID = 0x2000;
    private static final double REACH = 6.0;

    public static void handle(EntityPlayerMP player, int partId, byte action) {
        PartInstance p = ReePartManager.INSTANCE.get(player.world, partId);
        if (p == null) return;
        double[] c = p.worldCentre();
        if (player.getDistanceSq(c[0], c[1], c[2]) > (REACH + 1) * (REACH + 1)) return;

        if (action == PartMessages.Action.BREAK) {
            PartInstance removed = ReePartManager.INSTANCE.remove(player.world, partId);
            if (removed == null) return;
            if (removed.burned()) {
                player.sendStatusMessage(new TextComponentString(removed.def().displayName()
                        + " was " + removed.def().failureDescription(removed) + " — discarded"), true);
            } else if (!player.capabilities.isCreativeMode) {
                ItemStack stack = ItemPart.stackOf(removed);
                if (!player.inventory.addItemStackToInventory(stack)) {
                    player.world.spawnEntity(new EntityItem(player.world, c[0], c[1], c[2], stack));
                }
            }
            return;
        }

        if (p.def().toggleOnUse() && !player.isSneaking()) {
            ReePartManager.INSTANCE.toggle(player.world, partId);
            return;
        }
        player.openGui(HaevModule.host(), GUI_ID, player.world, partId, 0, 0);
    }

    // ------------------------------------------------------------------
    // Server-side veto of vanilla interaction through a part
    // ------------------------------------------------------------------

    private static boolean partInFront(EntityPlayer player, Vec3d blockHit) {
        if (player.world.isRemote) return false;
        Vec3d eye = player.getPositionEyes(1.0F);
        PartPicker.Hit<PartInstance> hit = PartPicker.pick(ReePartManager.INSTANCE.parts(player.world),
                eye, player.getLookVec(), REACH);
        if (hit == null) return false;
        return blockHit == null || hit.distanceSq() < blockHit.squareDistanceTo(eye) + 1e-6;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (partInFront(event.getEntityPlayer(), event.getHitVec())) {
            event.setCanceled(true);
            event.setCancellationResult(EnumActionResult.SUCCESS);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (partInFront(event.getEntityPlayer(), event.getHitVec())) event.setCanceled(true);
    }
}
