package com.electrifiedded.archaiclib.haev.example.energy;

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
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Self-contained registration for the HellYeah energy example content — a generator, a consumer, a
 * cell (battery block) and a cable, plus a battery item — mirroring the mod's other
 * {@code @Mod.EventBusSubscriber} bootstraps ({@code HatchBlocks}, {@code GuiDebugBootstrap}). Drop
 * these in a world next to each other (or link them with cables) to watch the network discover a
 * grid and distribute energy each tick.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class EnergyExampleBootstrap {

    public static Block generator;
    public static Block consumer;
    public static Block cell;
    public static Block cable;
    public static Item battery;

    private static final List<Block> BLOCKS = new ArrayList<>();

    private EnergyExampleBootstrap() {}

    @SubscribeEvent
    public static void onRegisterBlocks(RegistryEvent.Register<Block> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.ENERGY_DEVICES) return;
        generator = reg(new BlockEnergyDevice("energy_generator", TileEnergyGenerator::new),
                TileEnergyGenerator.class, "energy_generator");
        consumer = reg(new BlockEnergyDevice("energy_consumer", TileEnergyConsumer::new),
                TileEnergyConsumer.class, "energy_consumer");
        cell = reg(new BlockEnergyDevice("energy_cell", TileEnergyCell::new),
                TileEnergyCell.class, "energy_cell");
        cable = reg(new BlockEnergyCable(), TileEnergyCable.class, "energy_cable");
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
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.ENERGY_DEVICES) return;
        for (Block b : BLOCKS) {
            event.getRegistry().register(new ItemBlock(b).setRegistryName(b.getRegistryName()));
        }
        battery = new ItemEnergyBattery().setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(battery);
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public static void onRegisterModels(ModelRegistryEvent event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.ENERGY_DEVICES) return;
        for (Block b : BLOCKS) {
            Item item = Item.getItemFromBlock(b);
            ModelLoader.setCustomModelResourceLocation(item, 0,
                    new ModelResourceLocation(b.getRegistryName(), "normal"));
        }
        ModelLoader.setCustomModelResourceLocation(battery, 0,
                new ModelResourceLocation(battery.getRegistryName(), "inventory"));
    }
}
