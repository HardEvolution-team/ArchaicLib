/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics.client;

import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.client.model.IModel;
import net.minecraftforge.client.model.ModelLoaderRegistry;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.apache.logging.log4j.LogManager;

import java.util.LinkedHashMap;
import java.util.Map;

/** A model that belongs to no block state (shaft end, crank handle, cogwheel without shaft). Create it in preInit. */
public final class PartialModel {
    private static final Map<ResourceLocation, PartialModel> ALL = new LinkedHashMap<>();
    public final ResourceLocation path;
    private IModel raw;
    private IBakedModel baked;

    private PartialModel(ResourceLocation path) { this.path = path; }

    /** @param path below models/, e.g. "create:block/shaft_half" */
    public static synchronized PartialModel of(String path) {
        if (ALL.isEmpty()) MinecraftForge.EVENT_BUS.register(Events.class);
        return ALL.computeIfAbsent(new ResourceLocation(path), PartialModel::new);
    }

    /** null until the models are baked */
    public IBakedModel model() { return baked; }

    private final Map<Object, IBakedModel> variants = new java.util.HashMap<>();
    /** this model with other sprites (null = stays), made once for each key and again after a resource reload */
    public IBakedModel variant(Object key, java.util.function.Supplier<java.util.function.UnaryOperator<TextureAtlasSprite>> to) {
        if (baked == null) return null;
        IBakedModel m = variants.get(key);
        if (m == null) variants.put(key, m = com.electrifiedded.archaiclib.modern.client.ModelSprites.swap(baked, to.get()));
        return m;
    }

    private final Map<Object, javax.vecmath.Matrix4f> turns = new LinkedHashMap<>();
    private final Map<Object, IBakedModel> turned = new java.util.HashMap<>();
    /** the same model moved by a matrix (of corner coordinates 0..1); in preInit. Get it with {@link #turned(Object)} */
    public PartialModel turn(Object key, javax.vecmath.Matrix4f m) { turns.put(key, m); return this; }
    public IBakedModel turned(Object key) { return turned.get(key); }

    public static final class Events {
        @SubscribeEvent
        public static void textures(TextureStitchEvent.Pre e) {
            for (PartialModel p : ALL.values()) {
                try {
                    p.raw = ModelLoaderRegistry.getModel(p.path);
                    for (ResourceLocation t : p.raw.getTextures()) e.getMap().registerSprite(t);
                } catch (Exception x) {
                    p.raw = ModelLoaderRegistry.getMissingModel();
                    LogManager.getLogger("ArchaicLib/Kinetics").warn("Cannot load part model {}: {}", p.path, x.toString());
                }
            }
        }

        @SubscribeEvent(priority = EventPriority.LOW)
        public static void bake(ModelBakeEvent e) {
            RotorMesh.clear();
            java.util.function.Function<ResourceLocation, TextureAtlasSprite> sprites = l -> net.minecraft.client.Minecraft.getMinecraft().getTextureMapBlocks().getAtlasSprite(l.toString());
            for (PartialModel p : ALL.values()) p.variants.clear();
            for (PartialModel p : ALL.values())
                if (p.raw != null) p.baked = p.raw.bake(p.raw.getDefaultState(), DefaultVertexFormats.ITEM, sprites);
            for (PartialModel p : ALL.values()) if (p.raw != null) p.turns.forEach((k, m) -> p.turned.put(k, p.raw.bake(new net.minecraftforge.common.model.TRSRTransformation(m), DefaultVertexFormats.ITEM, sprites)));
        }
    }
}
