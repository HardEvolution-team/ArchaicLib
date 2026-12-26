package com.electrifiedded.archaiclib.haev.tool;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import org.lwjgl.opengl.GL11;

import java.util.List;

/**
 * Client-side overlay for the Structure Wand (requirement §2.3): outlines the A–B box,
 * highlights the controller origin, and boxes each marked port — all read from the held
 * wand's NBT, so it needs no packets and never touches the server tick. Registered on the
 * client Forge bus.
 */
@SideOnly(Side.CLIENT)
public final class SelectionRenderer {

    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.player;
        if (player == null) return;

        ItemStack held = findWand(player);
        if (held == null) return;

        BlockPos a = WandData.getA(held);
        BlockPos b = WandData.getB(held);
        BlockPos ctrl = WandData.getController(held);
        if (a == null && b == null && ctrl == null) return;

        double px = player.lastTickPosX + (player.posX - player.lastTickPosX) * event.getPartialTicks();
        double py = player.lastTickPosY + (player.posY - player.lastTickPosY) * event.getPartialTicks();
        double pz = player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * event.getPartialTicks();

        GlStateManager.pushMatrix();
        GlStateManager.translate(-px, -py, -pz);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.glLineWidth(2.5F);

        // Selection box (A..B).
        if (a != null && b != null) {
            drawBox(box(a, b), 0.2F, 0.8F, 1.0F);
        } else if (a != null) {
            drawBox(single(a), 0.2F, 1.0F, 0.4F);
        }
        // Controller origin.
        if (ctrl != null) drawBox(single(ctrl), 1.0F, 0.85F, 0.1F);
        // Ports.
        for (WandData.Port port : WandData.getPorts(held)) {
            drawBox(single(port.pos), 1.0F, 0.3F, 0.9F);
        }
        // Test/preview mismatches (red).
        for (BlockPos bad : WandData.getTestMismatches(held)) {
            drawBox(single(bad), 1.0F, 0.1F, 0.1F);
        }

        GlStateManager.enableDepth();
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
        GlStateManager.popMatrix();
    }

    private static ItemStack findWand(EntityPlayer player) {
        ItemStack main = player.getHeldItemMainhand();
        if (main.getItem() instanceof ItemStructureWand) return main;
        ItemStack off = player.getHeldItemOffhand();
        if (off.getItem() instanceof ItemStructureWand) return off;
        return null;
    }

    private static AxisAlignedBB single(BlockPos p) {
        return new AxisAlignedBB(p.getX(), p.getY(), p.getZ(),
                p.getX() + 1, p.getY() + 1, p.getZ() + 1).grow(0.002);
    }

    private static AxisAlignedBB box(BlockPos a, BlockPos b) {
        return new AxisAlignedBB(
                Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1
        ).grow(0.002);
    }

    /** Static helper so the "test" preview can reuse box drawing (see below). */
    public static void drawBox(AxisAlignedBB bb, float r, float g, float b) {
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
        addEdges(buf, bb, r, g, b, 1.0F);
        tess.draw();
    }

    private static void addEdges(BufferBuilder buf, AxisAlignedBB bb, float r, float g, float b, float a) {
        double x0 = bb.minX, y0 = bb.minY, z0 = bb.minZ, x1 = bb.maxX, y1 = bb.maxY, z1 = bb.maxZ;
        // 12 edges of the cuboid.
        line(buf, x0,y0,z0, x1,y0,z0, r,g,b,a); line(buf, x1,y0,z0, x1,y0,z1, r,g,b,a);
        line(buf, x1,y0,z1, x0,y0,z1, r,g,b,a); line(buf, x0,y0,z1, x0,y0,z0, r,g,b,a);
        line(buf, x0,y1,z0, x1,y1,z0, r,g,b,a); line(buf, x1,y1,z0, x1,y1,z1, r,g,b,a);
        line(buf, x1,y1,z1, x0,y1,z1, r,g,b,a); line(buf, x0,y1,z1, x0,y1,z0, r,g,b,a);
        line(buf, x0,y0,z0, x0,y1,z0, r,g,b,a); line(buf, x1,y0,z0, x1,y1,z0, r,g,b,a);
        line(buf, x1,y0,z1, x1,y1,z1, r,g,b,a); line(buf, x0,y0,z1, x0,y1,z1, r,g,b,a);
    }

    private static void line(BufferBuilder buf, double x0,double y0,double z0,
                             double x1,double y1,double z1, float r,float g,float b,float a) {
        buf.pos(x0,y0,z0).color(r,g,b,a).endVertex();
        buf.pos(x1,y1,z1).color(r,g,b,a).endVertex();
    }
}
