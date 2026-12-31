package com.electrifiedded.archaiclib.haev.example.transport;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;

/**
 * Self-contained registration for the transport pipe example content — an item pipe and a fluid
 * pipe — mirroring the mod's other {@code @Mod.EventBusSubscriber} bootstraps ({@code HatchBlocks},
 * {@code EnergyExampleBootstrap}). Lay a run of pipe between two inventories (or two tanks) to see
 * the network discover a grid and shuttle contents across it.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class TransportExampleBootstrap {

    public static Block itemPipe;
    public static Block fluidPipe;

    private static final List<Block> BLOCKS = new ArrayList<>();

    private TransportExampleBootstrap() {}

    @SubscribeEvent
    public static void onRegisterBlocks(RegistryEvent.Register<Block> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.PIPES) return;
        itemPipe = reg(new BlockPipe("item_pipe", TileItemPipe::new,
                CapabilityItemHandler.ITEM_HANDLER_CAPABILITY), TileItemPipe.class, "item_pipe");
        fluidPipe = reg(new BlockPipe("fluid_pipe", TileFluidPipe::new,
                CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY), TileFluidPipe.class, "fluid_pipe");
        for (Block b : BLOCKS) event.getRegistry().register(b);
    }

    private static Block reg(Block block, Class<? extends TileEntity> te, String id) {
        block.setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        BLOCKS.add(block);
        GameRegistry.registerTileEntity(te, new ResourceLocation(Tags.MOD_ID, id));
        return block;
    }

    @SubscribeEvent
    public static void onRegisterItems(RegistryEvent.Register<Item> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.PIPES) return;
        for (Block b : BLOCKS) {
            event.getRegistry().register(new ItemBlock(b).setRegistryName(b.getRegistryName()));
        }
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public static void onRegisterModels(ModelRegistryEvent event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.PIPES) return;
        for (Block b : BLOCKS) {
            Item item = Item.getItemFromBlock(b);
            ModelLoader.setCustomModelResourceLocation(item, 0,
                    new ModelResourceLocation(b.getRegistryName(), "inventory"));
        }
    }
}
