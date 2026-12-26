/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption.client;

import com.electrifiedded.archaiclib.modern.contraption.*;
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

/** Blocks as display lists, made anew when a block or the light changed; tiles on top. */
public class RenderContraption extends Render<EntityContraption> {
    private static final class Mesh { final int[] lists = {-1, -1}; int version = -1, light, checked; }
    private static final Map<EntityContraption, Mesh> MESHES = new HashMap<>();
    private static final FloatBuffer MATRIX = GLAllocation.createDirectFloatBuffer(16);

    public RenderContraption(RenderManager m) { super(m); shadowSize = 0; }
    @Nullable @Override protected ResourceLocation getEntityTexture(EntityContraption e) { return TextureMap.LOCATION_BLOCKS_TEXTURE; }

    /** call once per client tick */
    static void sweep() {
        for (Iterator<Map.Entry<EntityContraption, Mesh>> i = MESHES.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<EntityContraption, Mesh> e = i.next();
            if (!e.getKey().isDead && e.getKey().world == Minecraft.getMinecraft().world) continue;
            for (int l : e.getValue().lists) if (l != -1) GLAllocation.deleteDisplayLists(l);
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
        if (!fresh && e.ticksExisted - m.checked >= 10) { m.checked = e.ticksExisted; fresh = light(e) != m.light; }
        if (!fresh) return m;
        m.version = e.contraption.version;
        m.light = light(e);
        m.checked = e.ticksExisted;
        compile(m.lists, e.contraption.world(), e.contraption.blocks.values());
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
        GlStateManager.callList(m.lists[pass]);
        // the list left its own colour and light behind
        GlStateManager.resetColor();
        GlStateManager.color(1, 1, 1, 1);
        if (pass == 1) { GlStateManager.depthMask(true); GlStateManager.disableBlend(); }
        GlStateManager.shadeModel(GL11.GL_FLAT);
        RenderHelper.enableStandardItemLighting();
        tiles(e, pass, partial);
        GlStateManager.popMatrix();
        int l = e.getBrightnessForRender();
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, l & 0xffff, l >> 16);
    }

    @SuppressWarnings("unchecked")
    private static void tiles(EntityContraption e, int pass, float partial) {
        ContraptionWorld w = e.contraption.world();
        for (MovedBlock b : e.contraption.blocks.values()) {
            if (!b.state.getBlock().hasTileEntity(b.state) || e.contraption.visible(b) != b.state || !e.drawsTile(b.pos)) continue;
            TileEntity t = w.getTileEntity(b.pos);
            if (t == null || !t.shouldRenderInPass(pass) || TileEntityRendererDispatcher.instance.getRenderer(t) == null) continue;
            MovingContext c = e.contraption.parts.get(b.pos);
            if (c != null) MoveRules.partOf(b.state).show(c, t, partial);
            int l = w.getCombinedLight(b.pos, 0);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, l & 0xffff, l >> 16);
            GlStateManager.color(1, 1, 1, 1);
            TileEntityRendererDispatcher.instance.render(t, b.pos.getX(), b.pos.getY(), b.pos.getZ(), partial);
        }
    }
}
