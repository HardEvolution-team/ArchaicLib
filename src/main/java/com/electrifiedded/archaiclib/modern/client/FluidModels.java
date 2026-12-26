package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.renderer.block.statemap.StateMapperBase;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelFluid;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.model.TRSRTransformation;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.IFluidBlock;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;

/** Models of fluid blocks without any file. */
public final class FluidModels {
    private FluidModels() {}
    private static final Map<ModelResourceLocation, Fluid> ALL = new HashMap<>();
    private static final Map<Block, ModelResourceLocation> BLOCKS = new HashMap<>();

    /** in preInit */
    public static synchronized void add(Block b) {
        if (ALL.isEmpty()) MinecraftForge.EVENT_BUS.register(FluidModels.class);
        // the variant of an ordinary block without states, so that a file of a newer version is found as well
        ModelResourceLocation l = new ModelResourceLocation(b.getRegistryName(), "normal");
        ALL.put(l, ((IFluidBlock) b).getFluid());
        BLOCKS.put(b, l);
        // draws any registered fluid
        ModelSprites.stitch(((IFluidBlock) b).getFluid().getStill().toString());
    }

    /** a state mapper given before the blocks are registered is lost */
    @SubscribeEvent
    public static void mappers(ModelRegistryEvent e) {
        BLOCKS.forEach((b, l) -> ModelLoader.setCustomStateMapper(b, new StateMapperBase() {
            @Override protected ModelResourceLocation getModelResourceLocation(IBlockState s) { return l; }
        }));
    }

    @SubscribeEvent
    public static void bake(ModelBakeEvent e) {
        ALL.forEach((l, f) -> e.getModelRegistry().putObject(l, new ModelFluid(f).bake(TRSRTransformation.identity(), DefaultVertexFormats.ITEM, ModelLoader.defaultTextureGetter())));
    }
}
