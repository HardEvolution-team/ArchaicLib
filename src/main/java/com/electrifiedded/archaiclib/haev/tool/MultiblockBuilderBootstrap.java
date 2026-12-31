package com.electrifiedded.archaiclib.haev.tool;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Self-contained registration for the {@link ItemMultiblockBuilder}, mirroring
 * {@code MultiblockToolBootstrap}. No manual wiring required.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class MultiblockBuilderBootstrap {

    @GameRegistry.ObjectHolder(Tags.MOD_ID + ":multiblock_builder")
    public static ItemMultiblockBuilder builder;

    private MultiblockBuilderBootstrap() {}

    @SubscribeEvent
    public static void onRegisterItems(RegistryEvent.Register<Item> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.STRUCTURE_TOOLS) return;
        event.getRegistry().register(new ItemMultiblockBuilder());
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public static void onRegisterModels(ModelRegistryEvent event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.STRUCTURE_TOOLS) return;
        ModelLoader.setCustomModelResourceLocation(builder, 0,
                new ModelResourceLocation(builder.getRegistryName(), "inventory"));
    }
}
