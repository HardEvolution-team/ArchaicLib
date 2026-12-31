package com.electrifiedded.archaiclib.haev.example.gui;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Self-contained registration for the GUI-API debug block (block + item + tile + model). */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class GuiDebugBootstrap {

    @GameRegistry.ObjectHolder(Tags.MOD_ID + ":gui_debug")
    public static BlockGuiDebug block;

    private GuiDebugBootstrap() {}

    @SubscribeEvent
    public static void onRegisterBlocks(RegistryEvent.Register<Block> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.TEST_MACHINES) return;
        BlockGuiDebug b = new BlockGuiDebug();
        b.setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(b);
        GameRegistry.registerTileEntity(TileGuiDebug.class, new ResourceLocation(Tags.MOD_ID, "gui_debug"));
    }

    @SubscribeEvent
    public static void onRegisterItems(RegistryEvent.Register<Item> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.TEST_MACHINES) return;
        event.getRegistry().register(new ItemBlock(block).setRegistryName(block.getRegistryName()));
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public static void onRegisterModels(ModelRegistryEvent event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.TEST_MACHINES) return;
        Item item = Item.getItemFromBlock(block);
        ModelLoader.setCustomModelResourceLocation(item, 0, new ModelResourceLocation(block.getRegistryName(), "normal"));
    }
}
