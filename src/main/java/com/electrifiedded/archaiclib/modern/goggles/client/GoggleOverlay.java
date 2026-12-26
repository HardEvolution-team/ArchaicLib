/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.goggles.client;

import com.electrifiedded.archaiclib.modern.goggles.*;
import com.electrifiedded.archaiclib.modern.value.client.ValueBoxClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.config.GuiUtils;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.List;

public final class GoggleOverlay {
    private GoggleOverlay() {}
    public static int offsetX = 20, offsetY = 0;
    private static int hover;
    private static BlockPos last;

    public static void install() { MinecraftForge.EVENT_BUS.register(GoggleOverlay.class); }

    private static TileEntity looked() {
        Minecraft mc = Minecraft.getMinecraft();
        RayTraceResult r = mc.objectMouseOver;
        return mc.world == null || r == null || r.typeOfHit != RayTraceResult.Type.BLOCK ? null : mc.world.getTileEntity(source(mc.world, r.getBlockPos()));
    }

    private static BlockPos source(net.minecraft.world.World w, BlockPos p) {
        net.minecraft.block.state.IBlockState s = w.getBlockState(p);
        return s.getBlock() instanceof IGoggleProxy ? ((IGoggleProxy) s.getBlock()).infoSource(w, p, s) : p;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        TileEntity t = looked();
        BlockPos p = t instanceof IGoggleInfo ? t.getPos() : null;
        if (p == null || last == null) hover = 0;
        else hover++;
        last = p;
    }

    @SubscribeEvent
    public static void hud(RenderGameOverlayEvent.Post e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e.getType() != RenderGameOverlayEvent.ElementType.ALL || mc.gameSettings.hideGUI || mc.player == null || mc.player.isSpectator() || mc.currentScreen != null) return;
        TileEntity t = looked();
        if (!(t instanceof IGoggleInfo) || ValueBoxClient.target() != null) return;
        IGoggleInfo g = (IGoggleInfo) t;
        List<String> lines = new ArrayList<>(), more = new ArrayList<>();
        boolean sneak = mc.player.isSneaking();
        if (Goggles.isWearing(mc.player) && !g.addGoggleLines(lines, sneak)) lines.clear();
        if (g.addHoverLines(more, sneak)) { if (!lines.isEmpty()) lines.add(""); lines.addAll(more); }
        if (lines.isEmpty()) return;

        ScaledResolution r = e.getResolution();
        int w = r.getScaledWidth(), h = r.getScaledHeight(), tw = 0, th = 8 + (lines.size() > 1 ? 2 + (lines.size() - 1) * 10 : 0);
        for (String s : lines) tw = Math.max(tw, mc.fontRenderer.getStringWidth(s));
        int x = Math.min(w / 2 + offsetX, w - tw - 20), y = Math.min(h / 2 + offsetY, h - th - 20);
        float fade = Math.min(1, (hover + e.getPartialTicks()) / 24f);
        GlStateManager.pushMatrix();
        GlStateManager.translate(Math.pow(1 - fade, 3) * Math.signum(offsetX + .5f) * 8, 0, 0);
        GuiUtils.drawHoveringText(ItemStack.EMPTY, lines, x, y, w, h, -1, mc.fontRenderer);
        GlStateManager.enableRescaleNormal();
        RenderHelper.enableGUIStandardItemLighting();
        GlStateManager.enableDepth();
        // above the tooltip, which is drawn at z 300
        mc.getRenderItem().zLevel = 300;
        mc.getRenderItem().renderItemAndEffectIntoGUI(Goggles.icon, x + 10, y - 16);
        mc.getRenderItem().zLevel = 0;
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
    }
}
