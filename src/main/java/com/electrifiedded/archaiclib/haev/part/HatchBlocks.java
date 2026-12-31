package com.electrifiedded.archaiclib.haev.part;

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

import java.util.ArrayList;
import java.util.List;

/**
 * Registers all hatch blocks, their item forms, tile-entities, and models. Self-contained,
 * mirroring the mod's {@code @Mod.EventBusSubscriber} registration style so it needs no edits
 * to existing registries.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class HatchBlocks {

    public static Block energyInputHatch;
    public static Block energyOutputHatch;
    public static Block itemHatch;
    public static Block fluidHatch;
    public static Block maintenanceHatch;

    private static final List<Block> ALL = new ArrayList<>();

    private HatchBlocks() {}

    @SubscribeEvent
    public static void onRegisterBlocks(RegistryEvent.Register<Block> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.HATCHES) return;
        if (com.electrifiedded.archaiclib.haev.HaevTab.ic2()) registerEnergyHatches();
        itemHatch         = reg(new BlockMultiblockHatch("item_hatch",          TileItemHatch::new),         TileItemHatch.class,         "item_hatch");
        fluidHatch        = reg(new BlockMultiblockHatch("fluid_hatch",         TileFluidHatch::new),        TileFluidHatch.class,        "fluid_hatch");
        maintenanceHatch  = reg(new BlockMultiblockHatch("maintenance_hatch",   TileMaintenanceHatch::new),  TileMaintenanceHatch.class,  "maintenance_hatch");
        for (Block b : ALL) event.getRegistry().register(b);
    }

    /** Separate method: the energy hatch classes implement IC2 interfaces and must not load without IC2. */
    private static void registerEnergyHatches() {
        energyInputHatch  = reg(new BlockMultiblockHatch("energy_input_hatch",  TileEnergyInputHatch::new),  TileEnergyInputHatch.class,  "energy_input_hatch");
        energyOutputHatch = reg(new BlockMultiblockHatch("energy_output_hatch", TileEnergyOutputHatch::new), TileEnergyOutputHatch.class, "energy_output_hatch");
    }

    private static Block reg(Block block, Class<? extends net.minecraft.tileentity.TileEntity> te, String id) {
        block.setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        ALL.add(block);
        GameRegistry.registerTileEntity(te, new ResourceLocation(Tags.MOD_ID, id));
        return block;
    }

    @SubscribeEvent
    public static void onRegisterItems(RegistryEvent.Register<Item> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.HATCHES) return;
        for (Block b : ALL) {
            event.getRegistry().register(new ItemBlock(b).setRegistryName(b.getRegistryName()));
        }
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public static void onRegisterModels(ModelRegistryEvent event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.HATCHES) return;
        for (Block b : ALL) {
            Item item = Item.getItemFromBlock(b);
            ModelLoader.setCustomModelResourceLocation(item, 0,
                    new ModelResourceLocation(b.getRegistryName(), "normal"));
        }
    }
}
