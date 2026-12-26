/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.placement.client;

import com.electrifiedded.archaiclib.modern.placement.PlacementHelpers;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.*;
import net.minecraft.util.math.RayTraceResult;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.client.model.pipeline.LightUtil;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.lwjgl.opengl.GL11;

/** Pale preview of the block that {@link PlacementHelpers} would place. */
public final class PlacementGhost {
    private PlacementGhost() {}

    public static void install() { MinecraftForge.EVENT_BUS.register(PlacementGhost.class); }

    @SubscribeEvent
    public static void render(RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        RayTraceResult r = mc.objectMouseOver;
        if (mc.player == null || mc.gameSettings.hideGUI || r == null || r.typeOfHit != RayTraceResult.Type.BLOCK) return;
        PlacementHelpers.Spot s = null;
        for (EnumHand h : EnumHand.values()) if (s == null) s = PlacementHelpers.find(mc.player, mc.player.getHeldItem(h), r.getBlockPos(), r.sideHit, r.hitVec);
        if (s == null) return;
        IBakedModel m = mc.getBlockRendererDispatcher().getModelForState(s.state);
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.translate(s.pos.getX() - mc.getRenderManager().viewerPosX, s.pos.getY() - mc.getRenderManager().viewerPosY, s.pos.getZ() - mc.getRenderManager().viewerPosZ);
        GlStateManager.translate(.5, .5, .5);
        GlStateManager.scale(.99, .99, .99);
        GlStateManager.translate(-.5, -.5, -.5);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableLighting();
        GlStateManager.color(1, 1, 1, 1);
        mc.entityRenderer.disableLightmap();
        // depth first, so that the inside does not shine through
        GlStateManager.colorMask(false, false, false, false);
        draw(m, s.state);
        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.depthFunc(GL11.GL_EQUAL);
        draw(m, s.state);
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GlStateManager.disableBlend();
        GlStateManager.popMatrix();
    }

    private static void draw(IBakedModel m, IBlockState s) {
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.ITEM);
        for (BakedQuad q : m.getQuads(s, null, 0)) LightUtil.renderQuadColor(b, q, 0xA0FFFFFF);
        for (EnumFacing f : EnumFacing.VALUES) for (BakedQuad q : m.getQuads(s, f, 0)) LightUtil.renderQuadColor(b, q, 0xA0FFFFFF);
        Tessellator.getInstance().draw();
    }
}
