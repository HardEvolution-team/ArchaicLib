package com.electrifiedded.archaiclib.v1710.client;

import com.electrifiedded.archaiclib.v1710.api.block.IArchaicRenderBlock;
import com.electrifiedded.archaiclib.v1710.api.client.ArchaicMinecraftForgeClient;
import com.electrifiedded.archaiclib.v1710.api.item.ArchaicItem;
import com.electrifiedded.archaiclib.v1710.client.renderer.ArchaicBakedModel;
import com.electrifiedded.archaiclib.v1710.client.renderer.ArchaicDummyBakedModel;
import com.google.common.collect.ImmutableMap;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.model.ICustomModelLoader;
import net.minecraftforge.client.model.IModel;
import net.minecraftforge.client.model.ModelLoaderRegistry;
import net.minecraftforge.common.model.IModelState;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.function.Function;

@SideOnly(Side.CLIENT)
public class ArchaicModelLoader implements ICustomModelLoader {

    private static final ResourceLocation ITEM_GENERATED = new ResourceLocation("item/generated");
    private static final ResourceLocation ITEM_HANDHELD = new ResourceLocation("item/handheld");
    private static final String ITEM_PREFIX = "models/item/";

    @Override
    public boolean accepts(ResourceLocation modelLocation) {
        ResourceLocation itemName = itemName(modelLocation);
        if (itemName != null) {
            return ArchaicItem.TEXTURES.containsKey(itemName)
                    || ArchaicMinecraftForgeClient.hasCustomRenderer(itemName)
                    || Block.REGISTRY.getObject(itemName) instanceof IArchaicRenderBlock;
        }
        return blockFor(modelLocation) != null;
    }

    @Override
    public IModel loadModel(ResourceLocation modelLocation) throws Exception {
        ResourceLocation itemName = itemName(modelLocation);
        if (itemName != null) {
            if (ArchaicMinecraftForgeClient.hasCustomRenderer(itemName)) {
                return (_, _, _) -> ArchaicDummyBakedModel.INSTANCE;
            }
            if (Block.REGISTRY.getObject(itemName) instanceof IArchaicRenderBlock block) {
                return new ArchaicBlockModel(block);
            }
            ResourceLocation texture = ArchaicItem.TEXTURES.get(itemName);
            if (texture != null) {
                java.util.List<ResourceLocation> extra = ArchaicItem.EXTRA_LAYERS.get(itemName);
                java.util.List<ArchaicItem.UseFrame> frames = ArchaicItem.USE_FRAMES.get(itemName);
                if (frames != null && extra == null) {
                    return new UseFramesModel(texture, frames);
                }
                ResourceLocation parent = parentFor(itemName);
                if (extra == null) {
                    return ModelLoaderRegistry.getModel(parent)
                            .retexture(ImmutableMap.of("layer0", texture.toString()));
                }
                ImmutableMap.Builder<String, String> layers = ImmutableMap.builder();
                layers.put("layer0", texture.toString());
                for (int i = 0; i < extra.size(); i++) layers.put("layer" + (i + 1), extra.get(i).toString());
                return ModelLoaderRegistry.getModel(parent).retexture(layers.build());
            }
        }
        IArchaicRenderBlock block = blockFor(modelLocation);
        if (block == null) {
            throw new IllegalStateException("ArchaicModelLoader can't load " + modelLocation);
        }
        return new ArchaicBlockModel(block);
    }

    @Override
    public void onResourceManagerReload(IResourceManager resourceManager) {
    }

    /** 1.7 isFull3D() items (swords, tools, setFull3D weapons) were held like tools: 1.12 needs item/handheld. */
    private static ResourceLocation parentFor(ResourceLocation itemName) {
        // ArchaicItem.registerMetaTexture names models "<item>/meta_<n>": strip that to find the item
        String p = itemName.getPath();
        int slash = p.lastIndexOf("/meta_");
        if (slash > 0) itemName = new ResourceLocation(itemName.getNamespace(), p.substring(0, slash));
        net.minecraft.item.Item item = net.minecraft.item.Item.REGISTRY.getObject(itemName);
        try {
            if (item != null && item.isFull3D()) return ITEM_HANDHELD;
        } catch (Throwable ignored) {
        }
        return ITEM_GENERATED;
    }

    private static ResourceLocation itemName(ResourceLocation loc) {
        if (loc instanceof ModelResourceLocation mrl) {
            return "inventory".equals(mrl.getVariant())
                    ? new ResourceLocation(mrl.getNamespace(), mrl.getPath())
                    : null;
        }
        String path = loc.getPath();
        return path.startsWith(ITEM_PREFIX)
                ? new ResourceLocation(loc.getNamespace(), path.substring(ITEM_PREFIX.length()))
                : null;
    }

    private static IArchaicRenderBlock blockFor(ResourceLocation loc) {
        if (!(loc instanceof ModelResourceLocation)) return null;
        Block block = Block.REGISTRY.getObject(new ResourceLocation(loc.getNamespace(), loc.getPath()));
        return block instanceof IArchaicRenderBlock archaic ? archaic : null;
    }

    /** item/generated model that switches texture by use ticks of the holding entity (1.7 bow pull icons). */
    private record UseFramesModel(ResourceLocation base, java.util.List<ArchaicItem.UseFrame> frames) implements IModel {
        private static IModel gen(ResourceLocation tex) {
            return ModelLoaderRegistry.getModelOrMissing(ITEM_GENERATED).retexture(ImmutableMap.of("layer0", tex.toString()));
        }

        @Override
        public java.util.Collection<ResourceLocation> getDependencies() {
            return java.util.Collections.singletonList(ITEM_GENERATED);
        }

        @Override
        public java.util.Collection<ResourceLocation> getTextures() {
            java.util.Set<ResourceLocation> t = new java.util.LinkedHashSet<>();
            t.add(base);
            for (ArchaicItem.UseFrame f : frames) t.add(f.texture());
            return t;
        }

        @Override
        public IBakedModel bake(IModelState state, VertexFormat format, Function<ResourceLocation, TextureAtlasSprite> getter) {
            IBakedModel baseModel = gen(base).bake(state, format, getter);
            int n = frames.size();
            int[] min = new int[n];
            IBakedModel[] baked = new IBakedModel[n];
            for (int i = 0; i < n; i++) {
                min[i] = frames.get(i).minTicks();
                baked[i] = gen(frames.get(i).texture()).bake(state, format, getter);
            }
            net.minecraft.client.renderer.block.model.ItemOverrideList overrides =
                    new net.minecraft.client.renderer.block.model.ItemOverrideList(java.util.Collections.emptyList()) {
                @Override
                public IBakedModel handleItemState(IBakedModel model, net.minecraft.item.ItemStack stack,
                                                   net.minecraft.world.World world, net.minecraft.entity.EntityLivingBase entity) {
                    if (entity == null || !entity.isHandActive() || entity.getActiveItemStack().getItem() != stack.getItem()) return baseModel;
                    int ticks = stack.getMaxItemUseDuration() - entity.getItemInUseCount();
                    IBakedModel pick = baseModel;
                    for (int i = 0; i < n; i++) if (ticks >= min[i]) pick = baked[i];
                    return pick;
                }
            };
            return new net.minecraftforge.client.model.BakedModelWrapper<IBakedModel>(baseModel) {
                @Override
                public net.minecraft.client.renderer.block.model.ItemOverrideList getOverrides() {
                    return overrides;
                }

                @Override
                public org.apache.commons.lang3.tuple.Pair<? extends IBakedModel, javax.vecmath.Matrix4f> handlePerspective(
                        net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType type) {
                    return baseModel.handlePerspective(type);
                }
            };
        }
    }

    public static final java.util.Map<IArchaicRenderBlock, IBakedModel> BAKED = new java.util.concurrent.ConcurrentHashMap<>();

    private record ArchaicBlockModel(IArchaicRenderBlock block) implements IModel {
        @Override
        public IBakedModel bake(
                IModelState state,
                VertexFormat format,
                Function<ResourceLocation, TextureAtlasSprite> bakedTextureGetter) {
            return BAKED.computeIfAbsent(block, b -> new ArchaicBakedModel(b, format, bakedTextureGetter));
        }
    }
}
