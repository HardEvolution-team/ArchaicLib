/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.kinetics.client.PartialModel;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.*;
import org.apache.commons.lang3.tuple.Pair;

import javax.annotation.Nullable;
import javax.vecmath.Matrix4f;
import java.util.*;
import java.util.function.Supplier;

/** Item models of 1.13+ mods that are put together in code: another model for one view (goggles on the head), an added part. */
public final class ItemModelParts {
    private ItemModelParts() {}
    private static final Map<ResourceLocation, PartialModel> HEAD = new LinkedHashMap<>(), HAND = new LinkedHashMap<>();
    private static final Map<ResourceLocation, List<Supplier<IBakedModel>>> EXTRA = new LinkedHashMap<>();

    private static void track() { if (HEAD.isEmpty() && HAND.isEmpty() && EXTRA.isEmpty()) MinecraftForge.EVENT_BUS.register(ItemModelParts.class); }
    /** the item looks like {@code m} on a head; preInit */
    public static synchronized void onHead(ResourceLocation item, PartialModel m) { track(); HEAD.put(item, m); }
    /** {@code m} is always drawn with the item; preInit */
    public static synchronized void add(ResourceLocation item, PartialModel m) { add(item, m::model); }
    /** the same with a model that is there once all are baked, such as one of {@link PartialModel#turned}; may be called again */
    public static synchronized void add(ResourceLocation item, Supplier<IBakedModel> m) { track(); EXTRA.computeIfAbsent(item, k -> new ArrayList<>()).add(m); }
    /** the item looks like {@code m} everywhere but in a slot, held as its own model says; preInit */
    public static synchronized void inHand(ResourceLocation item, PartialModel m) { track(); HAND.put(item, m); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void bake(ModelBakeEvent e) {
        Set<ResourceLocation> all = new LinkedHashSet<>(HEAD.keySet());
        all.addAll(EXTRA.keySet());
        all.addAll(HAND.keySet());
        for (ResourceLocation id : all) {
            ModelResourceLocation k = new ModelResourceLocation(id, "inventory");
            IBakedModel base = e.getModelRegistry().getObject(k);
            if (base != null) e.getModelRegistry().putObject(k, new Wrapped(base, HEAD.get(id), HAND.get(id), EXTRA.getOrDefault(id, Collections.emptyList())));
        }
    }

    private static final class Wrapped implements IBakedModel {
        private final IBakedModel base;
        @Nullable private final PartialModel head, hand;
        private final List<Supplier<IBakedModel>> extra;
        private List<BakedQuad> quads;

        Wrapped(IBakedModel base, @Nullable PartialModel head, @Nullable PartialModel hand, List<Supplier<IBakedModel>> extra) { this.base = base; this.head = head; this.hand = hand; this.extra = extra; }

        @Override
        public List<BakedQuad> getQuads(@Nullable IBlockState s, @Nullable EnumFacing side, long rand) {
            if (extra.isEmpty() || side != null) return base.getQuads(s, side, rand);
            if (quads == null) {
                quads = new ArrayList<>(base.getQuads(s, null, rand));
                for (Supplier<IBakedModel> x : extra) {
                    IBakedModel m = x.get();
                    if (m == null) continue;
                    quads.addAll(m.getQuads(null, null, 0));
                    for (EnumFacing f : EnumFacing.VALUES) quads.addAll(m.getQuads(null, f, 0));
                }
            }
            return quads;
        }

        @Override
        public Pair<? extends IBakedModel, Matrix4f> handlePerspective(TransformType t) {
            if (head != null && t == TransformType.HEAD && head.model() != null) return head.model().handlePerspective(t);
            if (hand != null && t != TransformType.GUI && hand.model() != null) return Pair.of(hand.model(), base.handlePerspective(t).getRight());
            return Pair.of(this, base.handlePerspective(t).getRight());
        }

        @Override public boolean isAmbientOcclusion() { return base.isAmbientOcclusion(); }
        @Override public boolean isGui3d() { return base.isGui3d(); }
        @Override public boolean isBuiltInRenderer() { return base.isBuiltInRenderer(); }
        @Override public TextureAtlasSprite getParticleTexture() { return base.getParticleTexture(); }
        @Override public ItemOverrideList getOverrides() { return ItemOverrideList.NONE; }
    }
}
