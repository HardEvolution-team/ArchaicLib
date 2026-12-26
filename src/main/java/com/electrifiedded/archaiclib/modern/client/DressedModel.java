/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.block.*;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.block.statemap.StateMapperBase;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.*;

/** Draws a {@link BlockDressed}: the faces of the full block it wears, cut to its own box. */
public final class DressedModel implements IBakedModel {
    private static final Map<BlockDressed, ModelResourceLocation> ALL = new LinkedHashMap<>();

    /** in preInit; needs no blockstate file */
    public static synchronized void add(BlockDressed b) {
        if (ALL.isEmpty()) MinecraftForge.EVENT_BUS.register(Events.class);
        ALL.put(b, new ModelResourceLocation(b.getRegistryName(), "dressed"));
    }

    public static final class Events {
        @SubscribeEvent
        public static void mappers(ModelRegistryEvent e) {
            // no state is given to the loader: there is no file to read
            ALL.forEach((b, l) -> ModelLoader.setCustomStateMapper(b, x -> Collections.emptyMap()));
        }
        @SubscribeEvent
        public static void bake(ModelBakeEvent e) {
            ALL.forEach((b, l) -> {
                e.getModelRegistry().putObject(l, new DressedModel());
                e.getModelManager().getBlockModelShapes().registerBlockWithStateMapper(b, new StateMapperBase() { @Override protected ModelResourceLocation getModelResourceLocation(IBlockState s) { return l; } });
            });
        }
        /** the colours of grass and leaves */
        @SubscribeEvent
        public static void colors(ColorHandlerEvent.Block e) {
            for (BlockDressed b : ALL.keySet()) e.getBlockColors().registerBlockColorHandler((s, w, p, i) -> w == null || p == null ? -1 : e.getBlockColors().colorMultiplier(b.dress(w, p), w, p, i), b);
        }
    }

    @Override
    public List<BakedQuad> getQuads(IBlockState st, EnumFacing side, long rand) {
        if (!(st instanceof PlacedState)) return Collections.emptyList();
        PlacedState s = (PlacedState) st;
        IBlockState d = ((BlockDressed) s.getBlock()).dress(s.world, s.pos);
        BlockRenderLayer l = MinecraftForgeClient.getRenderLayer();
        if (l != null && !d.getBlock().canRenderInLayer(d, l)) return Collections.emptyList();
        IBlockState whole = ((BlockDressed) s.getBlock()).whole(s.plain, d);
        if (whole != null) {
            net.minecraft.client.renderer.BlockModelShapes shapes = Minecraft.getMinecraft().getBlockRendererDispatcher().getBlockModelShapes();
            List<BakedQuad> l0 = shapes.getModelForState(whole).getQuads(whole, side, rand);
            if (whole.getBlock() == d.getBlock()) return l0;
            TextureAtlasSprite t = shapes.getTexture(d);
            List<BakedQuad> l1 = new ArrayList<>();
            for (BakedQuad q : l0) l1.add(new net.minecraft.client.renderer.block.model.BakedQuadRetextured(q, t));
            return l1;
        }
        AxisAlignedBB box = s.plain.getBoundingBox(s.world, s.pos);
        IBakedModel m = Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(d);
        List<BakedQuad> out = new ArrayList<>();
        for (EnumFacing f : EnumFacing.VALUES) {
            // only a face at the border of the block may be hidden by its neighbour
            if ((edge(box, f) ? f : null) != side) continue;
            for (BakedQuad q : m.getQuads(d, f, rand)) cut(q, f, box, out);
        }
        if (side == null) for (BakedQuad q : m.getQuads(d, null, rand)) cut(q, q.getFace(), box, out);
        return out;
    }
    private static double end(AxisAlignedBB b, EnumFacing f) { switch (f) { case DOWN: return b.minY; case UP: return b.maxY; case NORTH: return b.minZ; case SOUTH: return b.maxZ; case WEST: return b.minX; default: return b.maxX; } }
    private static boolean edge(AxisAlignedBB b, EnumFacing f) { return Math.abs(end(b, f) - (f.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE ? 1 : 0)) < 1e-4; }

    /** a flat face of a cube, moved to the box and cut to it; the picture stays where it is */
    private static void cut(BakedQuad q, EnumFacing f, AxisAlignedBB box, List<BakedQuad> out) {
        int n = f.getAxis().ordinal(), a = (n + 1) % 3, b = (n + 2) % 3, stride = q.getFormat().getIntegerSize(), uv = q.getFormat().getUvOffsetById(0) / 4;
        int[] d = q.getVertexData().clone();
        float[] lo = {(float) box.minX, (float) box.minY, (float) box.minZ}, hi = {(float) box.maxX, (float) box.maxY, (float) box.maxZ};
        float[][] v = new float[4][5];
        for (int i = 0; i < 4; i++) for (int k = 0; k < 5; k++) v[i][k] = Float.intBitsToFloat(d[i * stride + (k < 3 ? k : uv + k - 3)]);
        // picture = p0 + along the two edges of the face
        float ax = v[1][a] - v[0][a], ay = v[1][b] - v[0][b], bx = v[3][a] - v[0][a], by = v[3][b] - v[0][b], det = ax * by - ay * bx;
        if (Math.abs(det) < 1e-6) return;
        float a0 = 9, a1 = -9, b0 = 9, b1 = -9;
        for (int i = 0; i < 4; i++) {
            float x = MathHelper.clamp(v[i][a], lo[a], hi[a]), y = MathHelper.clamp(v[i][b], lo[b], hi[b]), dx = x - v[0][a], dy = y - v[0][b];
            float s = (dx * by - dy * bx) / det, t = (ax * dy - ay * dx) / det;
            a0 = Math.min(a0, x); a1 = Math.max(a1, x); b0 = Math.min(b0, y); b1 = Math.max(b1, y);
            float z = MathHelper.clamp(v[i][n], lo[n], hi[n]);
            d[i * stride + a] = Float.floatToRawIntBits(x);
            d[i * stride + b] = Float.floatToRawIntBits(y);
            d[i * stride + n] = Float.floatToRawIntBits(z);
            for (int k = 0; k < 2; k++) d[i * stride + uv + k] = Float.floatToRawIntBits(v[0][3 + k] + s * (v[1][3 + k] - v[0][3 + k]) + t * (v[3][3 + k] - v[0][3 + k]));
        }
        if (a1 - a0 < 1e-4 || b1 - b0 < 1e-4) return;
        out.add(new BakedQuad(d, q.getTintIndex(), f, q.getSprite(), q.shouldApplyDiffuseLighting(), q.getFormat()));
    }

    @Override public boolean isAmbientOcclusion() { return true; }
    @Override public boolean isGui3d() { return true; }
    @Override public boolean isBuiltInRenderer() { return false; }
    @Override public TextureAtlasSprite getParticleTexture() { return Minecraft.getMinecraft().getTextureMapBlocks().getMissingSprite(); }
    @Override public ItemOverrideList getOverrides() { return ItemOverrideList.NONE; }
}
