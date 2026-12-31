package com.electrifiedded.archaiclib.haev.example.machine;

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

/**
 * Self-contained registration for the test assembler (block + item + tile-entity + model),
 * mirroring {@code MultiblockDemoBootstrap}. Also touches {@link TileTestAssembler#RECIPES} in a
 * static initializer so the recipe map is inserted into {@link MultiblockRecipeMap#REGISTRY}
 * before JEI's plugin runs, even if no assembler TE has been constructed yet.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class TestAssemblerBootstrap {

    static {
        // Force class-init of TileTestAssembler so RECIPES self-registers early.
        //noinspection ResultOfMethodCallIgnored
        if (com.electrifiedded.archaiclib.config.Modules.AtStart.TEST_MACHINES) TileTestAssembler.RECIPES.getId();
    }

    @GameRegistry.ObjectHolder(Tags.MOD_ID + ":test_assembler")
    public static BlockTestAssembler block;

    private TestAssemblerBootstrap() {}

    @SubscribeEvent
    public static void onRegisterBlocks(RegistryEvent.Register<Block> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.TEST_MACHINES) return;
        BlockTestAssembler b = new BlockTestAssembler();
        b.setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(b);
        GameRegistry.registerTileEntity(TileTestAssembler.class,
                new ResourceLocation(Tags.MOD_ID, "test_assembler"));
    }

    @SubscribeEvent
    public static void onRegisterItems(RegistryEvent.Register<Item> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.TEST_MACHINES) return;
        event.getRegistry().register(new ItemBlock(block).setRegistryName(block.getRegistryName()));

        // 3D structure preview page for the assembler.
        com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockShapeInfo shape =
                com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockShapeInfo.fromAisles(
                        java.util.Arrays.asList(TileTestAssembler.AISLES),
                        TileTestAssembler::blockInfo, TileTestAssembler.CONTROLLER);
        com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockPreviewRegistry.register(
                "test_assembler", new net.minecraft.item.ItemStack(block), shape, shape.toParts());
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public static void onRegisterModels(ModelRegistryEvent event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.TEST_MACHINES) return;
        Item item = Item.getItemFromBlock(block);
        ModelLoader.setCustomModelResourceLocation(item, 0,
                new ModelResourceLocation(block.getRegistryName(), "formed=false,facing=north"));
    }
}
