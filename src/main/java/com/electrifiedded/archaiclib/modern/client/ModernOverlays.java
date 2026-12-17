package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.data.PlayerVars;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;

/**
 * MCreator "overlay" elements (RenderGuiEvent.Pre at HIGHEST): a texture stretched over the whole screen while a
 * condition holds, drawn under the HUD with blending, no depth. Alpha may follow a function (fades).
 * <pre>ModernOverlays.fullscreen(new ResourceLocation("antlers", "textures/screens/blood.png"), p -&gt; p.isPotionActive(SCARRED));</pre>
 * Also: frame-sequence jumpscares driven by a synced timer ({@link #frames}), the 1.17 frozen screen
 * ({@link #frost}) and MCreator overlays bound to the inventory screen ({@link #inventory}).
 */
@SideOnly(Side.CLIENT)
public final class ModernOverlays {
    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static final List<ScreenDrawer> INVENTORY = new ArrayList<>();
    private static boolean hooked;

    private ModernOverlays() {}

    /** draws with the screen size known; called with blending set up */
    public interface Drawer { void draw(Minecraft mc, EntityPlayerSP p, int w, int h); }
    public interface ScreenDrawer { void draw(Minecraft mc, EntityPlayerSP p, GuiScreen screen, int w, int h); }

    public static void fullscreen(ResourceLocation tex, Predicate<EntityPlayerSP> when) { fullscreen(tex, when, p -> 1); }

    public static synchronized void fullscreen(ResourceLocation tex, Predicate<EntityPlayerSP> when, ToDoubleFunction<EntityPlayerSP> alpha) {
        ClientWarmup.textures(tex);
        custom((mc, p, w, h) -> {
            if (!when.test(p)) return;
            float a = (float) Math.max(0, Math.min(1, alpha.applyAsDouble(p)));
            if (a <= 0) return;
            GlStateManager.color(1, 1, 1, a);
            mc.getTextureManager().bindTexture(tex);
            Gui.drawModalRectWithCustomSizedTexture(0, 0, 0, 0, w, h, w, h);
        });
    }

    /**
     * a full-screen frame sequence: {@code index} gives the frame to show (outside 0..frames-1 = nothing). For timer
     * driven MCreator jumpscares ("show frame 1 while timer == 19, frame 2 while 18 ...") index = start - timer.
     */
    public static void frames(ResourceLocation[] frames, ToIntFunction<EntityPlayerSP> index) {
        ClientWarmup.textures(frames);
        custom((mc, p, w, h) -> {
            int i = index.applyAsInt(p);
            if (i < 0 || i >= frames.length) return;
            GlStateManager.color(1, 1, 1, 1);
            mc.getTextureManager().bindTexture(frames[i]);
            Gui.drawModalRectWithCustomSizedTexture(0, 0, 0, 0, w, h, w, h);
        });
    }

    /** "ns:textures/screens/name%d.png" with %d = first..last */
    public static ResourceLocation[] seq(String ns, String pathFormat, int first, int last) {
        ResourceLocation[] r = new ResourceLocation[last - first + 1];
        for (int i = first; i <= last; i++) r[i - first] = new ResourceLocation(ns, String.format(pathFormat, i));
        return r;
    }

    private static boolean frostHooked;

    /** 1.17 frozen screen for {@code ModernFreeze}: a frosty edge that grows with the frozen fraction */
    public static synchronized void frost() {
        if (frostHooked) return;
        frostHooked = true;
        ResourceLocation vignette = new ResourceLocation("textures/misc/vignette.png");
        custom((mc, p, w, h) -> {
            float f = (float) PlayerVars.of(p, "archaiclib").get("frozen");
            if (f <= 0) return;
            GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR, GlStateManager.DestFactor.ONE,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            GlStateManager.color(0.55f * f, 0.75f * f, f, 1);
            mc.getTextureManager().bindTexture(vignette);
            Gui.drawModalRectWithCustomSizedTexture(0, 0, 0, 0, w, h, w, h);
            GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            Gui.drawRect(0, 0, w, h, ((int) (0x40 * f) << 24) | 0xC8E6FF);
            GlStateManager.enableTexture2D();
            GlStateManager.enableBlend();
        });
    }

    public static synchronized void custom(Drawer d) {
        ENTRIES.add(new Entry(d));
        hook();
    }

    /** MCreator overlays bound to InventoryScreen (ScreenEvent.Render.Post): drawn over the inventory GUI */
    public static synchronized void inventory(ScreenDrawer d) {
        INVENTORY.add(d);
        hook();
    }

    private static void hook() {
        if (!hooked) { hooked = true; MinecraftForge.EVENT_BUS.register(new ModernOverlays.Hook()); }
    }

    /** textures a custom drawer binds itself (jumpscare pictures): loaded once a world is open, not on first use */
    public static void preload(ResourceLocation... tex) { ClientWarmup.textures(tex); }

    /** draws a texture of size tw x th at x, y (MCreator guiGraphics.blit(tex, x, y, 0, 0, w, h, w, h)) */
    public static void blit(Minecraft mc, ResourceLocation tex, int x, int y, int w, int h) {
        mc.getTextureManager().bindTexture(tex);
        Gui.drawModalRectWithCustomSizedTexture(x, y, 0, 0, w, h, w, h);
    }

    private static final class Entry {
        final Drawer d;
        Entry(Drawer d) { this.d = d; }
    }

    private static void begin() {
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        GlStateManager.color(1, 1, 1, 1);
    }

    private static void end() {
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.enableAlpha();
        GlStateManager.color(1, 1, 1, 1);
    }

    public static final class Hook {
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void pre(RenderGameOverlayEvent.Pre e) {
            if (e.getType() != RenderGameOverlayEvent.ElementType.ALL || ENTRIES.isEmpty()) return;
            Minecraft mc = Minecraft.getMinecraft();
            EntityPlayerSP p = mc.player;
            if (p == null) return;
            ScaledResolution res = e.getResolution();
            begin();
            for (Entry en : ENTRIES) en.d.draw(mc, p, res.getScaledWidth(), res.getScaledHeight());
            end();
        }

        @SubscribeEvent
        public void screen(GuiScreenEvent.DrawScreenEvent.Post e) {
            if (INVENTORY.isEmpty() || !(e.getGui() instanceof GuiInventory)) return;
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.player == null) return;
            GuiScreen g = e.getGui();
            begin();
            for (ScreenDrawer d : INVENTORY) d.draw(mc, mc.player, g, g.width, g.height);
            end();
        }
    }
}
