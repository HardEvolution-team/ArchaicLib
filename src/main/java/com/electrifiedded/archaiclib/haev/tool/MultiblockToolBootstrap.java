package com.electrifiedded.archaiclib.haev.tool;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * One-stop registration for the Structure Tool, mirroring the mod's existing
 * {@code @Mod.EventBusSubscriber} pattern. Handles the wand item, its model, the client
 * selection overlay, and the {@code /structuretool} command.
 *
 * <p>The only manual wiring needed is one line in the main mod's {@code FMLServerStartingEvent}
 * handler:  {@code MultiblockToolBootstrap.registerCommands(event);}
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class MultiblockToolBootstrap {

    @GameRegistry.ObjectHolder(Tags.MOD_ID + ":structure_wand")
    public static ItemStructureWand structureWand;

    private MultiblockToolBootstrap() {}

    @SubscribeEvent
    public static void onRegisterItems(RegistryEvent.Register<Item> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.STRUCTURE_TOOLS) return;
        event.getRegistry().register(new ItemStructureWand());
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public static void onRegisterModels(ModelRegistryEvent event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.STRUCTURE_TOOLS) return;
        ModelLoader.setCustomModelResourceLocation(structureWand, 0,
                new ModelResourceLocation(structureWand.getRegistryName(), "inventory"));
        MinecraftForge.EVENT_BUS.register(new SelectionRenderer());
    }

    /** Call from the main mod's {@code FMLServerStartingEvent} handler. */
    public static void registerCommands(FMLServerStartingEvent event) {
        event.registerServerCommand(new StructureToolCommand());
    }
}
