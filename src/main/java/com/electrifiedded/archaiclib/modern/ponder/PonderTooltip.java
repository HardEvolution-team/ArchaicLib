/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;

import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.*;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

import javax.annotation.Nullable;

/** "Hold W to ponder" under the names of things that have scenes, and a button in the menu of the game. */
public final class PonderTooltip {
    private PonderTooltip() {}
    private static final int BUTTON = 0x506f6e64;
    private static boolean on;
    public static final KeyBinding KEY = new KeyBinding("key.archaiclib.ponder", KeyConflictContext.GUI, Keyboard.KEY_W, "key.categories.archaiclib.ponder");
    private static final Lerped held = new Lerped(0);
    @Nullable private static ResourceLocation tracked;
    private static boolean seen;

    static void install() {
        if (on) return;
        on = true;
        ClientRegistry.registerKeyBinding(KEY);
        MinecraftForge.EVENT_BUS.register(new PonderTooltip());
        net.minecraftforge.client.ClientCommandHandler.instance.registerCommand(new PonderCommand());
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void tooltip(ItemTooltipEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        // some mods collect texts in the background
        if (mc.currentScreen == null || mc.world == null || e.getEntityPlayer() == null || !mc.isCallingFromMinecraftThread()) return;
        ResourceLocation s = PonderIndex.subjectOf(e.getItemStack());
        if (s == null) return;
        String l;
        if (mc.currentScreen instanceof GuiPonder && ((GuiPonder) mc.currentScreen).subject.equals(s)) l = TextFormatting.GREEN + PonderScreen.tr("subject");
        else {
            if (!s.equals(tracked)) held.start(0);
            tracked = s;
            seen = true;
            l = TextFormatting.DARK_GRAY + PonderScreen.tr("hold_to_ponder", TextFormatting.GRAY + KEY.getDisplayName() + TextFormatting.DARK_GRAY);
            float p = Math.min(1, held.get(mc.getRenderPartialTicks()) * 8 / 7);
            if (p > 0) {
                int all = mc.fontRenderer.getStringWidth(l) / mc.fontRenderer.getStringWidth("|"), now = (int) (p * all);
                l = TextFormatting.GRAY + com.google.common.base.Strings.repeat("|", now) + TextFormatting.DARK_GRAY + com.google.common.base.Strings.repeat("|", all - now);
            }
        }
        e.getToolTip().add(Math.min(1, e.getToolTip().size()), l);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!seen || mc.currentScreen == null || tracked == null) { tracked = null; held.start(0); return; }
        seen = false;
        int k = KEY.getKeyCode();
        if (k <= 0 || !Keyboard.isKeyDown(k)) { held.set(Math.max(0, held.get() - .05f)); return; }
        if (held.get() < 1) { held.set(Math.min(1, held.get() + Math.max(.25f, held.get()) * .25f)); return; }
        held.start(0);
        GuiScreen s = mc.currentScreen;
        // a container is closed by the server's rules, there is no way back into it
        GuiPonder g = GuiPonder.of(tracked, s instanceof PonderScreen ? s : null);
        if (g == null) return;
        if (s instanceof net.minecraft.client.gui.inventory.GuiContainer) mc.player.closeScreen();
        mc.displayGuiScreen(g);
    }

    @SubscribeEvent
    public void menu(GuiScreenEvent.InitGuiEvent.Post e) {
        if (!(e.getGui() instanceof GuiIngameMenu)) return;
        int x = e.getGui().width / 2 - 124, y = e.getGui().height / 4 + 72 - 16;
        for (GuiButton b : e.getButtonList()) if (x < b.x + b.width && x + 20 > b.x && y < b.y + b.height && y + 20 > b.y) x = b.x - 24;
        e.getButtonList().add(new GuiButton(BUTTON, x, y, 20, 20, "") {
            @Override
            public void drawButton(Minecraft mc, int mx, int my, float p) {
                super.drawButton(mc, mx, my, p);
                if (!visible) return;
                mc.getTextureManager().bindTexture(PonderDraw.LOGO);
                net.minecraft.client.renderer.GlStateManager.enableBlend();
                drawScaledCustomSizeModalRect(x + 2, y + 2, 0, 0, 32, 32, 16, 16, 32, 32);
            }
        });
    }
    @SubscribeEvent
    public void press(GuiScreenEvent.ActionPerformedEvent.Post e) { if (e.getButton().id == BUTTON && e.getGui() instanceof GuiIngameMenu) Minecraft.getMinecraft().displayGuiScreen(new PonderScreen.Index(e.getGui())); }
}
