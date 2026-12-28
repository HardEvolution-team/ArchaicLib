/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraftforge.client.ForgeHooksClient;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.util.*;

/** Blocks that are in the scene now and move together. */
public final class WorldSectionElement extends PonderElement.InScene {
    @Nullable Selection section;
    private boolean redraw = true;
    private Vec3d offsetBefore = Vec3d.ZERO, offset = Vec3d.ZERO, turnBefore = Vec3d.ZERO, turn = Vec3d.ZERO, middle = Vec3d.ZERO;
    @Nullable private Vec3d steady;
    @Nullable private BlockPos selected;
    private final int[] lists = {-1, -1};

    public WorldSectionElement() {}
    public WorldSectionElement(Selection s) { section = s.copy(); middle = s.getCenter(); }

    public void mergeOnto(WorldSectionElement o) { setVisible(false); if (o.isEmpty()) o.set(section); else o.add(section); }
    public void set(Selection s) { section = s.copy(); queueRedraw(); }
    public void add(Selection s) { section = section == null ? s.copy() : section.add(s); queueRedraw(); }
    public void erase(Selection s) { if (section != null) section = section.substract(s); queueRedraw(); }
    public void setEmpty() { section = null; }
    public boolean isEmpty() { return section == null; }
    public void queueRedraw() { redraw = true; }
    @Override public boolean isVisible() { return super.isVisible() && section != null; }

    public void setCenterOfRotation(Vec3d v) { middle = v; }
    public void stabilizeRotation(Vec3d v) { steady = v; }
    public void setAnimatedRotation(Vec3d v, boolean force) { turn = v; if (force) turnBefore = v; }
    public Vec3d getAnimatedRotation() { return turn; }
    public void setAnimatedOffset(Vec3d v, boolean force) { offset = v; if (force) offsetBefore = v; }
    public Vec3d getAnimatedOffset() { return offset; }
    void resetTransform() { offsetBefore = offset = turnBefore = turn = Vec3d.ZERO; }
    void select(@Nullable BlockPos p) { selected = p; }

    @Override protected void reset(PonderScene s) { resetTransform(); selected = null; }
    @Override protected void tick(PonderScene s) { offsetBefore = offset; turnBefore = turn; }

    // ---- looking for a block ----

    @Nullable
    RayTraceResult trace(PonderWorld w, Vec3d from, Vec3d to, float partial) {
        w.setMask(section);
        try { return w.client.rayTraceBlocks(unmove(from, partial), unmove(to, partial), false, false, false); }
        finally { w.setMask(null); }
    }
    Vec3d unmove(Vec3d v, float partial) {
        v = v.subtract(PonderScene.mix(offsetBefore, offset, partial));
        Vec3d r = PonderScene.mix(turnBefore, turn, partial);
        if (r.equals(Vec3d.ZERO)) return v;
        // the outer turn is taken back first
        v = PonderScene.unturn(v.subtract(middle), r).add(middle);
        return steady == null ? v : PonderScene.unturn(v.subtract(steady), r.scale(-1)).add(steady);
    }

    // ---- drawing ----

    private static void around(Vec3d m, Vec3d r, float sign) {
        GlStateManager.translate(m.x, m.y, m.z);
        GlStateManager.rotate((float) r.x * sign, 1, 0, 0);
        GlStateManager.rotate((float) r.y * sign, 0, 1, 0);
        GlStateManager.rotate((float) r.z * sign, 0, 0, 1);
        GlStateManager.translate(-m.x, -m.y, -m.z);
    }

    @Override
    protected void draw(PonderScene s, int step, float partial) {
        Vec3d o = PonderScene.mix(offsetBefore, offset, partial), r = PonderScene.mix(turnBefore, turn, partial);
        GlStateManager.translate(o.x, o.y, o.z);
        if (!r.equals(Vec3d.ZERO)) {
            around(middle, r, 1);
            if (steady != null) around(steady, r, -1);
        }
        if (step == TILES) { tiles(s.world, 0, partial); cracks(s.world); return; }
        if (step == LAST) { choice(s.world); return; }
        if (redraw) { redraw = false; compile(s.world); }
        Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        GlStateManager.color(1, 1, 1, 1);
        if (step == CLEAR) { GlStateManager.enableBlend(); GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0); }
        GlStateManager.callList(lists[step - 1]);
        // the list left its own colour and light behind
        GlStateManager.resetColor();
        GlStateManager.color(1, 1, 1, 1);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
        if (step == CLEAR) GlStateManager.disableBlend();
        GlStateManager.shadeModel(GL11.GL_FLAT);
        PonderScene.lightOn();
        if (step == CLEAR) tiles(s.world, 1, partial);
    }

    private void tiles(PonderWorld w, int pass, float partial) {
        ForgeHooksClient.setRenderPass(pass);
        for (BlockPos p : section) {
            TileEntity t = w.client.getTileEntity(p);
            if (t == null || w.undrawn.contains(p) || !t.shouldRenderInPass(pass) || TileEntityRendererDispatcher.instance.getRenderer(t) == null) continue;
            PonderScene.lightOn();
            GlStateManager.pushMatrix();
            GlStateManager.color(1, 1, 1, 1);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
            try { TileEntityRendererDispatcher.instance.render(t, p.getX(), p.getY(), p.getZ(), partial); }
            catch (RuntimeException | LinkageError e) { w.undrawn.add(p); PonderWorld.LOG.warn("{} cannot be drawn in a scene", w.block(p), e); }
            GlStateManager.popMatrix();
        }
        ForgeHooksClient.setRenderPass(-1);
    }

    private void compile(PonderWorld w) {
        BlockRendererDispatcher d = Minecraft.getMinecraft().getBlockRendererDispatcher();
        w.setMask(section);
        for (int pass = 0; pass < 2; pass++) {
            if (lists[pass] == -1) lists[pass] = GLAllocation.generateDisplayLists(1);
            BufferBuilder b = Tessellator.getInstance().getBuffer();
            b.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
            for (BlockRenderLayer l : BlockRenderLayer.values()) {
                if (l == BlockRenderLayer.TRANSLUCENT != (pass == 1)) continue;
                ForgeHooksClient.setRenderLayer(l);
                for (BlockPos p : section) {
                    IBlockState s = w.client.getBlockState(p);
                    if (s.getRenderType() == EnumBlockRenderType.INVISIBLE || !s.getBlock().canRenderInLayer(s, l)) continue;
                    try { d.renderBlock(s, p, w.client, b); }
                    catch (RuntimeException | StackOverflowError e) { PonderWorld.LOG.warn("{} has no look in a scene", s, e); }
                }
            }
            GlStateManager.glNewList(lists[pass], GL11.GL_COMPILE);
            Tessellator.getInstance().draw();
            GlStateManager.glEndList();
        }
        ForgeHooksClient.setRenderLayer(null);
        w.setMask(null);
    }
    void delete() { for (int i = 0; i < 2; i++) if (lists[i] != -1) { GLAllocation.deleteDisplayLists(lists[i]); lists[i] = -1; } redraw = true; }

    private void cracks(PonderWorld w) {
        if (w.breaking.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(774, 768, 1, 0);
        GlStateManager.doPolygonOffset(-3, -3);
        GlStateManager.enablePolygonOffset();
        w.breaking.forEach((p, n) -> {
            IBlockState s = w.client.getBlockState(p);
            if (!section.test(p) || s.getBlock() == Blocks.AIR) return;
            BufferBuilder b = Tessellator.getInstance().getBuffer();
            b.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
            b.noColor();
            mc.getBlockRendererDispatcher().renderBlockDamage(s, p, mc.getTextureMapBlocks().getAtlasSprite("minecraft:blocks/destroy_stage_" + MathHelper.clamp(n, 0, 9)), w.client);
            Tessellator.getInstance().draw();
        });
        GlStateManager.doPolygonOffset(0, 0);
        GlStateManager.disablePolygonOffset();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableBlend();
        PonderScene.lightOn();
    }

    private void choice(PonderWorld w) {
        if (selected == null) return;
        IBlockState s = w.client.getBlockState(selected);
        if (s.getBlock() == Blocks.AIR) return;
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.glLineWidth(2);
        RenderGlobal.drawSelectionBoundingBox(s.getSelectedBoundingBox(w.client, selected).grow(.002), .94f, .94f, .94f, 1);
        GlStateManager.enableTexture2D();
        GlStateManager.enableLighting();
    }
}
