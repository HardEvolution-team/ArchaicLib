/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption.client;

import com.electrifiedded.archaiclib.modern.contraption.*;
import com.electrifiedded.archaiclib.modern.kinetics.client.RotorBatch;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.nio.FloatBuffer;
import java.util.*;

/** Blocks as display lists, made anew when a block or the light changed; tiles on top, their parts by instancing. */
public class RenderContraption extends Render<EntityContraption> {
    /** a cube of 8 x 8 x 8 blocks */
    private static final class Section { final int[] lists = {-1, -1}; final List<MovedBlock> blocks = new ArrayList<>(); boolean old = true; }
    private static final class Mesh {
        final Map<Long, Section> sections = new LinkedHashMap<>();
        final List<MovedBlock> tiles = new ArrayList<>();
        int[] lights = {};
        int version = -1, light, checked, lit = -1;
        void delete() { for (Section s : sections.values()) for (int l : s.lists) if (l != -1) GLAllocation.deleteDisplayLists(l); }
    }
    /** a contraption that moves through light and shadow is drawn anew bit by bit, this long in each frame */
    private static final long SLICE = 1_000_000;
    private static final Map<EntityContraption, Mesh> MESHES = new HashMap<>();
    private static final FloatBuffer MATRIX = GLAllocation.createDirectFloatBuffer(16);

    public RenderContraption(RenderManager m) { super(m); shadowSize = 0; }
    @Nullable @Override protected ResourceLocation getEntityTexture(EntityContraption e) { return TextureMap.LOCATION_BLOCKS_TEXTURE; }

    /** call once per client tick */
    static void sweep() {
        for (Iterator<Map.Entry<EntityContraption, Mesh>> i = MESHES.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<EntityContraption, Mesh> e = i.next();
            if (!e.getKey().isDead && e.getKey().world == Minecraft.getMinecraft().world) continue;
            e.getValue().delete();
            i.remove();
        }
    }

    private static int light(EntityContraption e) {
        AxisAlignedBB b = e.contraption.bounds;
        int h = 1;
        for (int i = 0; i < 9; i++) {
            Vec3d v = i == 8 ? b.getCenter() : new Vec3d((i & 1) == 0 ? b.minX : b.maxX, (i & 2) == 0 ? b.minY : b.maxY, (i & 4) == 0 ? b.minZ : b.maxZ);
            h = h * 31 + e.world.getCombinedLight(new BlockPos(e.toWorld(v, 1)), 0);
        }
        return h;
    }

    private static Mesh mesh(EntityContraption e) {
        Mesh m = MESHES.computeIfAbsent(e, k -> new Mesh());
        boolean fresh = m.version != e.contraption.version;
        if (fresh) {
            m.version = e.contraption.version;
            m.light = light(e);
            m.checked = e.ticksExisted;
            for (Section s : m.sections.values()) { s.blocks.clear(); s.old = true; }
            m.tiles.clear();
            for (MovedBlock b : e.contraption.blocks.values()) {
                m.sections.computeIfAbsent(new BlockPos(b.pos.getX() >> 3, b.pos.getY() >> 3, b.pos.getZ() >> 3).toLong(), k -> new Section()).blocks.add(b);
                if (b.state.getBlock().hasTileEntity(b.state)) m.tiles.add(b);
            }
            m.lights = new int[m.tiles.size()];
            m.lit = -1;
        } else if (e.ticksExisted - m.checked >= 10) {
            m.checked = e.ticksExisted;
            int l = light(e);
            if (l != m.light) { m.light = l; for (Section s : m.sections.values()) s.old = true; }
        }
        long start = 0;
        for (Section s : m.sections.values()) {
            if (!s.old) continue;
            if (!fresh) { long now = System.nanoTime(); if (start == 0) start = now; else if (now - start > SLICE) break; }
            compile(s.lists, e.contraption.world(), s.blocks);
            s.old = false;
        }
        return m;
    }
    /** solid blocks into the first list, translucent ones into the second; lists that are -1 are made */
    public static void compile(int[] lists, ContraptionWorld w, Collection<MovedBlock> blocks) {
        BlockRendererDispatcher d = Minecraft.getMinecraft().getBlockRendererDispatcher();
        BlockRenderLayer was = MinecraftForgeClient.getRenderLayer();
        for (int pass = 0; pass < 2; pass++) {
            if (lists[pass] == -1) lists[pass] = GLAllocation.generateDisplayLists(1);
            BufferBuilder b = Tessellator.getInstance().getBuffer();
            b.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
            for (BlockRenderLayer l : BlockRenderLayer.values()) {
                if (l == BlockRenderLayer.TRANSLUCENT != (pass == 1)) continue;
                ForgeHooksClient.setRenderLayer(l);
                for (MovedBlock k : blocks) {
                    IBlockState s = w.visible(k);
                    if (s == null) continue;
                    if (s.getRenderType() != EnumBlockRenderType.INVISIBLE && s.getBlock().canRenderInLayer(s, l)) d.renderBlock(s, k.pos, w, b);
                }
            }
            GlStateManager.glNewList(lists[pass], GL11.GL_COMPILE);
            Tessellator.getInstance().draw();
            GlStateManager.glEndList();
        }
        ForgeHooksClient.setRenderLayer(was);
    }

    @Override
    public void doRender(EntityContraption e, double x, double y, double z, float yaw, float partial) {
        if (e.contraption == null) return;
        Mesh m = mesh(e);
        int pass = MinecraftForgeClient.getRenderPass() == 1 ? 1 : 0;
        Vec3d a = e.anchor(partial);
        GlStateManager.pushMatrix();
        GlStateManager.translate(a.x + .5 - renderManager.viewerPosX, a.y + .5 - renderManager.viewerPosY, a.z + .5 - renderManager.viewerPosZ);
        e.rot(partial).write(MATRIX);
        GlStateManager.multMatrix(MATRIX);
        GlStateManager.translate(-.5, -.5, -.5);
        bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        RenderHelper.disableStandardItemLighting();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        GlStateManager.color(1, 1, 1, 1);
        if (pass == 1) { GlStateManager.enableBlend(); GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0); GlStateManager.depthMask(false); }
        for (Section k : m.sections.values()) GlStateManager.callList(k.lists[pass]);
        // the list left its own colour and light behind
        GlStateManager.resetColor();
        GlStateManager.color(1, 1, 1, 1);
        if (pass == 1) { GlStateManager.depthMask(true); GlStateManager.disableBlend(); }
        GlStateManager.shadeModel(GL11.GL_FLAT);
        RenderHelper.enableStandardItemLighting();
        tiles(e, m, pass, partial);
        GlStateManager.popMatrix();
        int l = e.getBrightnessForRender();
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, l & 0xffff, l >> 16);
    }

    private static void tiles(EntityContraption e, Mesh m, int pass, float partial) {
        if (m.tiles.isEmpty()) return;
        ContraptionWorld w = e.contraption.world();
        if (m.lit != e.ticksExisted) {
            m.lit = e.ticksExisted;
            for (int i = 0; i < m.lights.length; i++) m.lights[i] = w.getCombinedLight(m.tiles.get(i).pos, 0);
        }
        TileEntityRendererDispatcher d = TileEntityRendererDispatcher.instance;
        RotorBatch.begin();
        try {
            for (int i = 0; i < m.lights.length; i++) {
                MovedBlock b = m.tiles.get(i);
                if (e.contraption.visible(b) != b.state || !e.drawsTile(b.pos)) continue;
                TileEntity t = w.getTileEntity(b.pos);
                if (t == null || !t.shouldRenderInPass(pass) || d.getRenderer(t) == null) continue;
                MovingContext c = e.contraption.parts.get(b.pos);
                if (c != null) MoveRules.partOf(b.state).show(c, t, partial);
                RotorBatch.draw(d, t, b.pos.getX(), b.pos.getY(), b.pos.getZ(), m.lights[i], partial);
            }
        } finally { RotorBatch.flush(); }
    }
}
