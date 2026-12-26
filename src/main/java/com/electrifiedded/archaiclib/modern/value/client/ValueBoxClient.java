/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.value.client;

import com.electrifiedded.archaiclib.modern.value.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.I18n;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.*;
import net.minecraftforge.client.event.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.opengl.GL11;

/** Client half of {@link ValueBoxes}: the field in the world, the hint above the hotbar, "hold to edit". */
public final class ValueBoxClient {
    private ValueBoxClient() {}
    /** textures and texts of the mod in use; the layout is the one of Create's value_settings.png and icons.png */
    public static ResourceLocation sheet = new ResourceLocation("create:textures/gui/value_settings.png"),
            icons = new ResourceLocation("create:textures/gui/icons.png");
    public static String holdKey = "create.gui.value_settings.hold_to_edit", releaseKey = "create.gui.value_settings.release_to_confirm";

    private static BlockPos held;
    private static EnumFacing heldSide;
    private static net.minecraft.util.EnumHand heldHand;
    private static int heldNumber, heldTicks, tipTicks, tipWarmup;
    private static String tip, tipHint;

    public static void install() { MinecraftForge.EVENT_BUS.register(ValueBoxClient.class); }

    public static void press(BlockPos pos, EnumFacing side, int number, net.minecraft.util.EnumHand hand) { if (!pos.equals(held)) { heldSide = side; heldNumber = number; held = pos.toImmutable(); heldTicks = 0; heldHand = hand; } }

    /** the field under the crosshair; null if there is none */
    public static IValueBox target() {
        Minecraft mc = Minecraft.getMinecraft();
        RayTraceResult r = mc.objectMouseOver;
        if (mc.world == null || r == null || r.typeOfHit != RayTraceResult.Type.BLOCK || !ValueBoxes.mayUse(mc.player)) return null;
        TileEntity t = mc.world.getTileEntity(r.getBlockPos());
        BlockPos o = r.getBlockPos();
        int n = ValueBoxes.hit(t, r.sideHit, r.hitVec.subtract(o.getX(), o.getY(), o.getZ()));
        return n < 0 ? null : ((IValueHost) t).valuesOn(r.sideHit)[n];
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (tipWarmup > 0) tipWarmup--;
        if (tipTicks > 0) tipTicks--;
        IValueBox v = target();
        if (v != null && mc.currentScreen == null) {
            if (tipWarmup < 6) tipWarmup += 2;
            else { tipWarmup++; tipTicks = tipTicks == 0 ? 11 : Math.max(tipTicks, 6); tip = v.valueTitle(); tipHint = v.valueHint(); }
        }
        if (held == null) return;
        if (v == null || mc.currentScreen != null || !mc.objectMouseOver.getBlockPos().equals(held) || mc.objectMouseOver.sideHit != heldSide) { held = null; return; }
        if (!mc.gameSettings.keyBindUseItem.isKeyDown()) { ValueBoxes.sendTap(held, heldSide, heldNumber, heldHand); held = null; return; }
        if (heldTicks++ < 5 || !v.valueSlides()) return;
        TileEntity t = mc.world.getTileEntity(held);
        held = null;
        mc.displayGuiScreen(new GuiValueBox(t, v, heldSide, heldNumber));
    }

    @SubscribeEvent
    public static void hud(RenderGameOverlayEvent.Post e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e.getType() != RenderGameOverlayEvent.ElementType.ALL || tipTicks == 0 || tip == null || mc.gameSettings.hideGUI) return;
        ScaledResolution r = e.getResolution();
        int alpha = (int) (255 * (tipTicks > 5 ? (11 - tipTicks) / 5f : Math.min(1, tipTicks / 5f)));
        // the font renderer takes an alpha below 4 for "opaque"
        if (alpha < 8) return;
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        int y = r.getScaledHeight() - 75 - 24;
        String a = I18n.format(tip), b = I18n.format(tipHint == null ? holdKey : tipHint);
        mc.fontRenderer.drawStringWithShadow(a, r.getScaledWidth() / 2f - mc.fontRenderer.getStringWidth(a) / 2f, y, alpha << 24 | 0xFBDC7D);
        mc.fontRenderer.drawStringWithShadow(b, r.getScaledWidth() / 2f - mc.fontRenderer.getStringWidth(b) / 2f, y + 12, alpha << 24 | 0xFFFFFF);
        GlStateManager.color(1, 1, 1, 1);
    }

    @SubscribeEvent
    public static void world(RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        RayTraceResult r = mc.objectMouseOver;
        if (mc.world == null || mc.gameSettings.hideGUI || r == null || r.typeOfHit != RayTraceResult.Type.BLOCK) return;
        TileEntity t = mc.world.getTileEntity(r.getBlockPos());
        if (t instanceof IValueHost) for (IValueBox b : ((IValueHost) t).valuesOn(r.sideHit)) field(mc, r, t, b);
    }

    private static void field(Minecraft mc, RayTraceResult r, TileEntity t, IValueBox box) {
        Vec3d s = box.valueSpot(r.sideHit);
        if (s == null) return;
        BlockPos p = t.getPos();
        GlStateManager.pushMatrix();
        GlStateManager.translate(p.getX() - mc.getRenderManager().viewerPosX + s.x, p.getY() - mc.getRenderManager().viewerPosY + s.y, p.getZ() - mc.getRenderManager().viewerPosZ + s.z);
        // now +z leaves the face, +x is right, +y is up
        EnumFacing f = r.sideHit;
        if (f == EnumFacing.UP) {
            // the text on top stands upright for the player
            GlStateManager.rotate(180 - mc.player.getHorizontalFacing().getHorizontalAngle(), 0, 1, 0);
            GlStateManager.rotate(-90, 1, 0, 0);
        } else if (f == EnumFacing.DOWN) GlStateManager.rotate(90, 1, 0, 0);
        else GlStateManager.rotate(-f.getHorizontalAngle(), 0, 1, 0);
        GlStateManager.rotate(-box.valueTilt(f), 1, 0, 0);
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1, 1, 1, 1);
        float lx = OpenGlHelper.lastBrightnessX, ly = OpenGlHelper.lastBrightnessY;
        mc.entityRenderer.disableLightmap();
        if (target() == box) {
            mc.getTextureManager().bindTexture(icons);
            quad(32, 128, 16, .5, .02);
        }
        int icon = box.valueIcon();
        if (icon >= 0) {
            mc.getTextureManager().bindTexture(icons);
            quad(icon % 16 * 16, icon / 16 * 16, 16, 3.5 / 16, .03);
        } else if (box.valueItem().isEmpty()) text(mc.fontRenderer, box.valueShort());
        else count(mc.fontRenderer, box.valueShort());
        GlStateManager.enableCull();
        GlStateManager.disableBlend();
        GlStateManager.enableDepth();
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lx, ly);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.popMatrix();
    }

    private static void quad(int px, int py, int size, double half, double z) {
        float u = px / 256f, v = py / 256f, d = size / 256f;
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        b.pos(-half, -half, z).tex(u, v + d).endVertex();
        b.pos(half, -half, z).tex(u + d, v + d).endVertex();
        b.pos(half, half, z).tex(u + d, v).endVertex();
        b.pos(-half, half, z).tex(u, v).endVertex();
        Tessellator.getInstance().draw();
    }

    /** beside the item, lower right */
    private static void count(FontRenderer font, String s) {
        if (s.isEmpty()) return;
        GlStateManager.translate(.14 - font.getStringWidth(s) / 160f / 2, -.1, .14);
        GlStateManager.scale(1 / 160f, -1 / 160f, 1 / 160f);
        font.drawString(s, 1, 1, 0xFF333333, false);
        GlStateManager.translate(0, 0, .5);
        font.drawString(s, 0, 0, 0xFFEDEDED, false);
    }

    /** the items in the fields of a tile; from its renderer, with the offset it got */
    public static void drawItems(TileEntity t, double x, double y, double z) {
        if (!(t instanceof IValueHost) || x * x + y * y + z * z > 48 * 48) return;
        for (EnumFacing f : EnumFacing.VALUES) for (IValueBox b : ((IValueHost) t).valuesOn(f)) {
            Vec3d s = b.valueItem().isEmpty() ? null : b.valueSpot(f);
            if (s == null) continue;
            GlStateManager.pushMatrix();
            GlStateManager.translate(x + s.x, y + s.y, z + s.z);
            if (f.getAxis() == EnumFacing.Axis.Y) GlStateManager.rotate(f == EnumFacing.UP ? -90 : 90, 1, 0, 0);
            else GlStateManager.rotate(-f.getHorizontalAngle(), 0, 1, 0);
            GlStateManager.rotate(-b.valueTilt(f), 1, 0, 0);
            net.minecraft.client.renderer.RenderItem r = Minecraft.getMinecraft().getRenderItem();
            boolean solid = r.shouldRenderItemIn3D(b.valueItem());
            float k = solid ? .5f : .25f;
            GlStateManager.translate(0, 0, solid ? 0 : .0375);
            GlStateManager.scale(k, k, k);
            // "fixed" shows the back of an item, as in a frame
            GlStateManager.rotate(180, 0, 1, 0);
            net.minecraft.client.renderer.RenderHelper.enableStandardItemLighting();
            GlStateManager.enableRescaleNormal();
            GlStateManager.color(1, 1, 1, 1);
            r.renderItem(b.valueItem(), net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType.FIXED);
            GlStateManager.disableRescaleNormal();
            GlStateManager.popMatrix();
        }
    }

    private static void text(FontRenderer font, String s) {
        int w = Math.max(1, font.getStringWidth(s));
        float k = 3 / 128f * font.FONT_HEIGHT / w * (w < 10 ? .5f : 1);
        GlStateManager.translate(0, 0, .04);
        GlStateManager.scale(k, -k, k);
        GlStateManager.translate(-w / 2f + .5f, -font.FONT_HEIGHT / 2f + .5f, 0);
        GlStateManager.depthMask(false);
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) if (x != 0 || y != 0) font.drawString(s, x, y, 0xFF333333, false);
        GlStateManager.depthMask(true);
        GlStateManager.translate(0, 0, .02 / k * .25);
        font.drawString(s, 0, 0, 0xFFEDEDED);
    }
}
