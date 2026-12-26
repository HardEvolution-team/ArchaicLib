/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption.client;

import com.electrifiedded.archaiclib.modern.contraption.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.tileentity.TileEntity;
import org.lwjgl.opengl.GL11;

/** Draws the blocks of a contraption that is no entity, such as the preview of a building. Call {@link #delete} at the end. */
public final class StillBlocks {
    private final Contraption c;
    private final ContraptionWorld w;
    private final int[] lists = {-1, -1};
    private int version = -1;
    public StillBlocks(Contraption c) { this.c = c; w = c.world(Minecraft.getMinecraft().world); }

    /** at the origin of the current matrix */
    public void draw(float partial) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        if (version != c.version) { version = c.version; RenderContraption.compile(lists, w, c.blocks.values()); }
        RenderHelper.disableStandardItemLighting();
        GlStateManager.enableTexture2D();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        GlStateManager.color(1, 1, 1, 1);
        mc.entityRenderer.enableLightmap();
        GlStateManager.enableAlpha();
        GlStateManager.callList(lists[0]);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.depthMask(false);
        GlStateManager.callList(lists[1]);
        GlStateManager.depthMask(true);
        GlStateManager.disableBlend();
        GlStateManager.resetColor();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.shadeModel(GL11.GL_FLAT);
        RenderHelper.enableStandardItemLighting();
        for (MovedBlock b : c.blocks.values()) {
            if (!b.state.getBlock().hasTileEntity(b.state)) continue;
            TileEntity t = w.getTileEntity(b.pos);
            if (t == null || TileEntityRendererDispatcher.instance.getRenderer(t) == null) continue;
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
            GlStateManager.color(1, 1, 1, 1);
            try { TileEntityRendererDispatcher.instance.render(t, b.pos.getX(), b.pos.getY(), b.pos.getZ(), partial); } catch (RuntimeException e) { /* some need a real world */ }
        }
        RenderHelper.disableStandardItemLighting();
        mc.entityRenderer.disableLightmap();
    }
    public void delete() { for (int i = 0; i < 2; i++) if (lists[i] != -1) { GLAllocation.deleteDisplayLists(lists[i]); lists[i] = -1; } }
}
