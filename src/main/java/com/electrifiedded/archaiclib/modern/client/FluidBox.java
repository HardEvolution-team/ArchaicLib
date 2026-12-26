package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraftforge.fluids.FluidStack;
import org.lwjgl.opengl.GL11;

/** A box of fluid inside a block (coordinates 0..1): top and sides with the still texture. For tile renderers. */
public final class FluidBox {
    private FluidBox() {}

    public static void draw(FluidStack f, double x0, double y0, double z0, double x1, double y1, double z1) { draw(f, x0, y0, z0, x1, y1, z1, false, false); }

    /** any size; {@code flowing} = with the picture of the moving fluid */
    public static void draw(FluidStack f, double x0, double y0, double z0, double x1, double y1, double z1, boolean bottom, boolean flowing) {
        TextureAtlasSprite t = Minecraft.getMinecraft().getTextureMapBlocks().getAtlasSprite((flowing ? f.getFluid().getFlowing(f) : f.getFluid().getStill(f)).toString());
        int c = f.getFluid().getColor(f);
        float lx = OpenGlHelper.lastBrightnessX, ly = OpenGlHelper.lastBrightnessY;
        int glow = f.getFluid().getLuminosity(f) * 16;
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, Math.max(lx, glow), ly);
        Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.disableCull();
        BufferBuilder q = Tessellator.getInstance().getBuffer();
        q.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        double k = flowing ? 8 : 16;
        for (double y : bottom ? new double[]{y1, y0} : new double[]{y1})
            tiles(x0, x1, z0, z1, (a0, a1, b0, b1, u0, u1, v0, v1) -> quad(q, t, a0, y, b0, a0, y, b1, a1, y, b1, a1, y, b0, u0 * k, u1 * k, v0 * k, v1 * k, c, y == y1 ? 1 : .5f));
        for (double z : new double[]{z0, z1})
            tiles(x0, x1, y0, y1, (a0, a1, b0, b1, u0, u1, v0, v1) -> quad(q, t, a0, b1, z, a0, b0, z, a1, b0, z, a1, b1, z, u0 * k, u1 * k, k - v1 * k, k - v0 * k, c, .8f));
        for (double x : new double[]{x0, x1})
            tiles(z0, z1, y0, y1, (a0, a1, b0, b1, u0, u1, v0, v1) -> quad(q, t, x, b1, a0, x, b0, a0, x, b0, a1, x, b1, a1, u0 * k, u1 * k, k - v1 * k, k - v0 * k, c, .6f));
        Tessellator.getInstance().draw();
        GlStateManager.enableCull();
        GlStateManager.disableBlend();
        GlStateManager.enableLighting();
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lx, ly);
    }

    private interface Tile { void put(double a0, double a1, double b0, double b1, double u0, double u1, double v0, double v1); }
    /** the picture starts again at each block */
    private static void tiles(double a0, double a1, double b0, double b1, Tile t) {
        for (double a = a0; a < a1 - 1e-6; ) {
            double fa = Math.floor(a + 1e-6), na = Math.min(a1, fa + 1);
            for (double b = b0; b < b1 - 1e-6; ) {
                double fb = Math.floor(b + 1e-6), nb = Math.min(b1, fb + 1);
                t.put(a, na, b, nb, Math.max(0, a - fa), na - fa, Math.max(0, b - fb), nb - fb);
                b = nb;
            }
            a = na;
        }
    }

    private static void quad(BufferBuilder q, TextureAtlasSprite t, double ax, double ay, double az, double bx, double by, double bz, double cx, double cy, double cz, double dx, double dy, double dz,
                             double u0, double u1, double v0, double v1, int c, float shade) {
        int a = c >>> 24, r = (int) ((c >> 16 & 255) * shade), g = (int) ((c >> 8 & 255) * shade), b = (int) ((c & 255) * shade);
        if (a == 0) a = 255;
        float us = t.getInterpolatedU(u0), ue = t.getInterpolatedU(u1), vs = t.getInterpolatedV(v0), ve = t.getInterpolatedV(v1);
        q.pos(ax, ay, az).tex(us, vs).color(r, g, b, a).endVertex();
        q.pos(bx, by, bz).tex(us, ve).color(r, g, b, a).endVertex();
        q.pos(cx, cy, cz).tex(ue, ve).color(r, g, b, a).endVertex();
        q.pos(dx, dy, dz).tex(ue, vs).color(r, g, b, a).endVertex();
    }
}
