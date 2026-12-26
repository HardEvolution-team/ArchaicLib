package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.example.ree.ItemWireRouter;
import com.electrifiedded.archaiclib.haev.example.ree.net.ReeNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Client-side handler for the wire router's <b>Ctrl + right-click</b> reset. Ctrl is a client-only
 * modifier, so when the player Ctrl+right-clicks while holding the router we cancel the interaction
 * here (so no GUI opens / nothing is placed) and fire {@link ReeNetwork.ResetRouterMessage} to have
 * the server clear the pending point A. Registered on the client Forge bus from the REE bootstrap.
 */
@SideOnly(Side.CLIENT)
public final class RouterInputHandler {

    /** Cancel the right-click when it's a Ctrl+click with the router held — before a GUI can open. */
    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!isCtrlRouterClick(event.getEntityPlayer())) return;
        event.setCanceled(true);
        fireResetOnce();
    }

    @SubscribeEvent
    public void onRightClickAir(PlayerInteractEvent.RightClickItem event) {
        if (!isCtrlRouterClick(event.getEntityPlayer())) return;
        event.setCanceled(true);
        fireResetOnce();
    }

    private static boolean isCtrlRouterClick(EntityPlayer player) {
        if (player == null || !GuiScreen.isCtrlKeyDown()) return false;
        return player.getHeldItemMainhand().getItem() instanceof ItemWireRouter
                || player.getHeldItemOffhand().getItem() instanceof ItemWireRouter;
    }

    // The block+air interact events can both fire for one physical click; debounce to one packet.
    private long lastResetMs;

    private void fireResetOnce() {
        long now = Minecraft.getSystemTime();
        if (now - lastResetMs < 200) return;
        lastResetMs = now;
        ReeNetwork.CHANNEL.sendToServer(new ReeNetwork.ResetRouterMessage());
    }
}
