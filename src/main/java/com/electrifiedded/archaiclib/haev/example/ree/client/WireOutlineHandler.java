package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.example.ree.WireTargeting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraftforge.client.event.DrawBlockHighlightEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/**
 * The tangibility feedback: when the crosshair is over a wire voxel, IT gets the selection outline
 * — exactly like a block would — and the vanilla block outline is suppressed. Without this, wire
 * was invisible to targeting and tools felt like they ignored it; with it, every tool "sees" the
 * strand the player is pointing at.
 */
@SideOnly(Side.CLIENT)
public final class WireOutlineHandler {

    private static final double PX = 1.0 / 16.0;

    @SubscribeEvent
    public void onDrawBlockHighlight(DrawBlockHighlightEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.player;
        if (player == null || mc.world == null) return;

        WireTargeting.Hit hit = WireTargeting.pick(mc.world, player, 6.0);
        if (hit == null) return;

        // A solid block closer than the wire keeps the vanilla outline.
        if (event.getTarget() != null
                && event.getTarget().typeOfHit == net.minecraft.util.math.RayTraceResult.Type.BLOCK) {
            double blockDistSq = event.getTarget().hitVec.squareDistanceTo(player.getPositionEyes(1.0F));
            if (blockDistSq < WireTargeting.distanceSqFrom(player, hit)) return;
        }

        float t = event.getPartialTicks();
        double px = player.lastTickPosX + (player.posX - player.lastTickPosX) * t;
        double py = player.lastTickPosY + (player.posY - player.lastTickPosY) * t;
        double pz = player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * t;

        AxisAlignedBB box = new AxisAlignedBB(
                hit.pos().getX() + hit.x() * PX, hit.pos().getY() + hit.y() * PX,
                hit.pos().getZ() + hit.z() * PX,
                hit.pos().getX() + (hit.x() + 1) * PX, hit.pos().getY() + (hit.y() + 1) * PX,
                hit.pos().getZ() + (hit.z() + 1) * PX).grow(0.002);

        GlStateManager.pushMatrix();
        GlStateManager.translate(-px, -py, -pz);
        GlStateManager.glLineWidth(2.0F);
        GlStateManager.disableTexture2D();
        GlStateManager.depthMask(false);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ZERO);

        drawBox(box, 0, 0, 0, 0.45f);

        GlStateManager.depthMask(true);
        GlStateManager.disableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.popMatrix();

        event.setCanceled(true);
    }

    /** Vanilla-style 12-edge selection box. */
    private static void drawBox(AxisAlignedBB box, int r, int g, int b, float a) {
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_LINE_STRIP, DefaultVertexFormats.POSITION_COLOR);
        double x1 = box.minX, y1 = box.minY, z1 = box.minZ;
        double x2 = box.maxX, y2 = box.maxY, z2 = box.maxZ;

        // Bottom rectangle
        line(buf, x1, y1, z1, x2, y1, z1, r, g, b, a);
        line(buf, x2, y1, z1, x2, y1, z2, r, g, b, a);
        line(buf, x2, y1, z2, x1, y1, z2, r, g, b, a);
        line(buf, x1, y1, z2, x1, y1, z1, r, g, b, a);
        // Top rectangle
        line(buf, x1, y2, z1, x2, y2, z1, r, g, b, a);
        line(buf, x2, y2, z1, x2, y2, z2, r, g, b, a);
        line(buf, x2, y2, z2, x1, y2, z2, r, g, b, a);
        line(buf, x1, y2, z2, x1, y2, z1, r, g, b, a);
        // Verticals
        line(buf, x1, y1, z1, x1, y2, z1, r, g, b, a);
        line(buf, x2, y1, z1, x2, y2, z1, r, g, b, a);
        line(buf, x2, y1, z2, x2, y2, z2, r, g, b, a);
        line(buf, x1, y1, z2, x1, y2, z2, r, g, b, a);

        tess.draw();
    }

    private static void line(BufferBuilder buf, double ax, double ay, double az,
                             double bx, double by, double bz, int r, int g, int bl, float a) {
        buf.pos(ax, ay, az).color(r, g, bl, (int) (a * 255)).endVertex();
        buf.pos(bx, by, bz).color(r, g, bl, (int) (a * 255)).endVertex();
    }
}
