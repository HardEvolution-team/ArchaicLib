package com.electrifiedded.archaiclib.haev.example.ree.part.client;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartGeometry;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/**
 * Draws every part in the client mirror from its definition's {@link PartModel}, each box rotated
 * into the part's placement frame. Parts are small — pixel-scale, the same scale as the wire they
 * connect to. Shaded boxes are lit like blocks (world light at the part + Minecraft's directional
 * face shading); glow boxes (a lit LED) are full-bright.
 */
@SideOnly(Side.CLIENT)
public final class PartRenderer {

    private static final double PX = 1.0 / 16.0;
    private static final double RENDER_DIST_SQ = 96 * 96;
    /** -Y, +Y, N, S, W, E — Minecraft's directional shading. */
    private static final float[] SHADE = {0.5f, 1.0f, 0.8f, 0.8f, 0.6f, 0.6f};

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        if (ClientPartStore.all().isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.player;
        if (player == null || mc.world == null) return;

        float t = event.getPartialTicks();
        double px = player.lastTickPosX + (player.posX - player.lastTickPosX) * t;
        double py = player.lastTickPosY + (player.posY - player.lastTickPosY) * t;
        double pz = player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * t;

        GlStateManager.pushMatrix();
        GlStateManager.translate(-px, -py, -pz);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240f, 240f);

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        for (ClientPart p : ClientPartStore.all()) {
            double cx = p.ogx * PX, cy = p.ogy * PX, cz = p.ogz * PX;
            double dx = cx - px, dy = cy - py, dz = cz - pz;
            if (dx * dx + dy * dy + dz * dz > RENDER_DIST_SQ) continue;
            float light = worldLight(mc, p);
            PartModel model = p.def.model(p);
            for (PartModel.Box b : model.boxes()) drawBox(buf, p, b, light);
        }
        tess.draw();

        GlStateManager.enableLighting();
        GlStateManager.enableTexture2D();
        GlStateManager.popMatrix();
    }

    /** Brightness 0.2..1 from block + sky light at the part (daylight, torches, darkness). */
    private static float worldLight(Minecraft mc, ClientPart p) {
        BlockPos bp = new BlockPos(Math.floorDiv(p.ogx, 16), Math.floorDiv(p.ogy, 16), Math.floorDiv(p.ogz, 16));
        int packed = mc.world.getCombinedLight(bp, 0);
        int block = (packed >> 4) & 0xF, sky = (packed >> 20) & 0xF;
        float skyF = sky * mc.world.getSunBrightness(1.0F);
        float l = Math.max(block, skyF) / 15f;
        return 0.2f + 0.8f * l;
    }

    private static void drawBox(BufferBuilder buf, ClientPart p, PartModel.Box b, float light) {
        double[] a = PartGeometry.point(p.right, p.outward, p.ogx, p.ogy, p.ogz, b.x0(), b.y0(), b.z0());
        double[] c = PartGeometry.point(p.right, p.outward, p.ogx, p.ogy, p.ogz, b.x1(), b.y1(), b.z1());
        double x0 = Math.min(a[0], c[0]) * PX, x1 = Math.max(a[0], c[0]) * PX;
        double y0 = Math.min(a[1], c[1]) * PX, y1 = Math.max(a[1], c[1]) * PX;
        double z0 = Math.min(a[2], c[2]) * PX, z1 = Math.max(a[2], c[2]) * PX;
        int r = (b.rgb() >> 16) & 0xFF, g = (b.rgb() >> 8) & 0xFF, bl = b.rgb() & 0xFF;
        float k = b.glow() ? 1f : light;
        // -Y
        face(buf, r, g, bl, b.glow() ? 1f : k * SHADE[0],
                x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        // +Y
        face(buf, r, g, bl, b.glow() ? 1f : k * SHADE[1],
                x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        // -Z
        face(buf, r, g, bl, b.glow() ? 1f : k * SHADE[2],
                x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        // +Z
        face(buf, r, g, bl, b.glow() ? 1f : k * SHADE[3],
                x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        // -X
        face(buf, r, g, bl, b.glow() ? 1f : k * SHADE[4],
                x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        // +X
        face(buf, r, g, bl, b.glow() ? 1f : k * SHADE[5],
                x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    private static void face(BufferBuilder buf, int r, int g, int b, float k,
                             double ax, double ay, double az, double bx, double by, double bz,
                             double cx, double cy, double cz, double dx, double dy, double dz) {
        int rr = Math.min(255, (int) (r * k)), gg = Math.min(255, (int) (g * k)), bb = Math.min(255, (int) (b * k));
        buf.pos(ax, ay, az).color(rr, gg, bb, 255).endVertex();
        buf.pos(bx, by, bz).color(rr, gg, bb, 255).endVertex();
        buf.pos(cx, cy, cz).color(rr, gg, bb, 255).endVertex();
        buf.pos(dx, dy, dz).color(rr, gg, bb, 255).endVertex();
    }
}
