package com.electrifiedded.archaiclib.modern.kinetics.client;

import com.electrifiedded.archaiclib.modern.client.Pose;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import org.apache.commons.lang3.tuple.Pair;

import javax.vecmath.Matrix4f;
import java.util.*;

/**
 * Items for {@link RotorBatch}. Left to the usual way: glint, renderers of their own, half transparent pictures, quads
 * that shine, and items whose model is a new one each time.
 */
final class BatchedItems {
    private BatchedItems() {}
    private static final class Entry {
        boolean fits;
        List<BakedQuad> quads;
        int[] tints;
        RotorBatch.Mesh plain;
        final Map<List<Integer>, RotorBatch.Mesh> tinted = new HashMap<>();
        Item item;
        int used, times;
    }
    private static final Map<IBakedModel, Entry> ENTRIES = new IdentityHashMap<>();
    /** models thrown away after next to no use */
    private static final Map<Item, Integer> WASTED = new IdentityHashMap<>();
    /** new meshes in one tick; the rest waits and is drawn in the usual way */
    private static final int NEW = 32, KEEP = 600, MOST_TINTS = 64;
    private static int now, made, sweep;

    static void frame() {
        if (now == KineticClock.count) return;
        now = KineticClock.count;
        made = 0;
        if (now - sweep < 200 && now >= sweep) return;
        sweep = now;
        for (Iterator<Entry> i = ENTRIES.values().iterator(); i.hasNext(); ) {
            Entry e = i.next();
            if (now - e.used < KEEP) continue;
            if (e.times < 3) WASTED.merge(e.item, 1, Integer::sum);
            free(e);
            i.remove();
        }
    }
    private static void free(Entry e) {
        if (e.plain != null) RotorBatch.delete(e.plain);
        e.tinted.values().forEach(RotorBatch::delete);
    }
    static void clear() {
        ENTRIES.values().forEach(BatchedItems::free);
        ENTRIES.clear();
        WASTED.clear();
    }

    static boolean add(ItemStack s, TransformType t) {
        if (s.hasEffect()) return false;
        Integer bad = WASTED.isEmpty() ? null : WASTED.get(s.getItem());
        if (bad != null && bad > 16) return false;
        IBakedModel m = Minecraft.getMinecraft().getRenderItem().getItemModelWithOverrides(s, null, null);
        if (m.isBuiltInRenderer()) return false;
        Pair<? extends IBakedModel, Matrix4f> way = m.handlePerspective(t);
        m = way.getLeft();
        if (m.isBuiltInRenderer()) return false;
        Entry e = ENTRIES.get(m);
        if (e == null) {
            if (made >= NEW) return false;
            made++;
            ENTRIES.put(m, e = entry(m, s));
        }
        e.used = now;
        e.times++;
        if (!e.fits) return false;
        RotorBatch.Mesh mesh = e.tints.length == 0 ? e.plain : tinted(e, s);
        if (mesh == null) return false;
        Pose.pushMatrix();
        Matrix4f x = way.getRight();
        if (x != null) Pose.multiply(x);
        Pose.translate(-.5, -.5, -.5);
        RotorBatch.add(mesh);
        Pose.popMatrix();
        return true;
    }

    private static RotorBatch.Mesh tinted(Entry e, ItemStack s) {
        List<Integer> key = new ArrayList<>(e.tints.length);
        for (int i : e.tints) key.add(Minecraft.getMinecraft().getItemColors().colorMultiplier(s, i) | 0xFF000000);
        RotorBatch.Mesh m = e.tinted.get(key);
        if (m != null) return m;
        // a colour that changes all the time
        if (made >= NEW || e.tinted.size() >= MOST_TINTS) return null;
        made++;
        Map<Integer, Integer> colors = new HashMap<>();
        for (int i = 0; i < e.tints.length; i++) colors.put(e.tints[i], key.get(i));
        e.tinted.put(key, m = RotorBatch.upload(RotorMesh.corners(e.quads, colors)));
        return m;
    }

    private static Entry entry(IBakedModel m, ItemStack s) {
        Entry e = new Entry();
        e.item = s.getItem();
        List<BakedQuad> l = new ArrayList<>();
        for (EnumFacing f : EnumFacing.VALUES) l.addAll(m.getQuads(null, f, 0));
        l.addAll(m.getQuads(null, null, 0));
        Block b = Block.getBlockFromItem(s.getItem());
        if (b.getRenderLayer() == BlockRenderLayer.TRANSLUCENT) return e;
        Set<Integer> tints = new TreeSet<>();
        Set<TextureAtlasSprite> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BakedQuad q : l) {
            if (!q.shouldApplyDiffuseLighting() || q.getFormat() != DefaultVertexFormats.ITEM && q.getFormat().hasUvOffset(1)) return e;
            if (q.getSprite() != null && seen.add(q.getSprite()) && clear(q.getSprite())) return e;
            if (q.hasTintIndex()) tints.add(q.getTintIndex());
        }
        e.tints = tints.stream().mapToInt(Integer::intValue).toArray();
        if (e.tints.length == 0) e.plain = RotorBatch.upload(RotorMesh.corners(l, Collections.emptyMap()));
        else e.quads = l;
        e.fits = true;
        return e;
    }

    /** whether something shows through: such items need blending and an order */
    private static boolean clear(TextureAtlasSprite t) {
        for (int f = 0; f < t.getFrameCount(); f++) {
            int[][] d = t.getFrameTextureData(f);
            if (d == null || d.length == 0 || d[0] == null) continue;
            for (int c : d[0]) { int a = c >>> 24; if (a > 25 && a < 250) return true; }
        }
        return false;
    }
}
