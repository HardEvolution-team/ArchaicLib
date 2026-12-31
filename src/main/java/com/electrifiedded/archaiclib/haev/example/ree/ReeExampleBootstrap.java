package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.example.ree.client.WireTileRenderer;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;

/**
 * Self-contained registration for the Realistic Energy Engine example content: the pixel-wire
 * conduit, a configurable current generator, a diode-bridge rectifier, a resistive load, and an
 * incandescent lamp (a consumer that lights up with the power it draws). Mirrors
 * {@link com.electrifiedded.archaiclib.haev.example.energy.EnergyExampleBootstrap} — registers blocks/items/models
 * — and additionally binds the {@link WireTileRenderer} TESR (the mod's first). The
 * {@code ReeNetworkManager} itself is put on the Forge bus centrally in {@code HaevModule}.
 *
 * <p>Drop a generator and a load next to each other, then lay pixel-wires between their red (+) and
 * black (−) sockets: right-click to place a + pixel, right-click with an off-hand item held to place
 * a − pixel, sneak-right-click to remove. The network solves the circuit each few ticks and each
 * device exposes its live voltage/current/power via getters.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class ReeExampleBootstrap {

    public static Block generator;
    public static Block diodeBridge;
    public static Block load;
    public static Block lamp;
    public static Block magnetometer;
    public static Item pixelWire;
    public static Item wireRouter;
    public static Item ironVoxel;
    public static Item coilWinder;
    public static Item wireSpool;
    public static Item wireReel;
    public static Item bareWireSpool;
    public static Item spanSpool;
    public static Block candle;
    public static Item meter;
    public static Item airAnalyzer;

    private static final List<Block> BLOCKS = new ArrayList<>();

    private ReeExampleBootstrap() {}

    @SubscribeEvent
    public static void onRegisterBlocks(RegistryEvent.Register<Block> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.REALISTIC_ENERGY) return;
        generator = reg(new BlockReeDevice("ree_generator", TileReeGenerator::new),
                TileReeGenerator.class, "ree_generator");
        diodeBridge = reg(new BlockReeDevice("ree_diode_bridge", TileReeDiodeBridge::new),
                TileReeDiodeBridge.class, "ree_diode_bridge");
        load = reg(new BlockReeDevice("ree_load", TileReeLoad::new),
                TileReeLoad.class, "ree_load");
        lamp = reg(new BlockReeLamp(), TileReeLamp.class, "ree_lamp");
        magnetometer = reg(new BlockReeDevice("ree_magnetometer", TileReeMagnetometer::new),
                TileReeMagnetometer.class, "ree_magnetometer");
        for (Block b : BLOCKS) event.getRegistry().register(b);
        // The candle has a lit/unlit blockstate, so it keeps its own item model (not "normal").
        candle = new BlockReeCandle();
        candle.setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(candle);
    }

    private static Block reg(Block block, Class<? extends TileEntity> te, String id) {
        block.setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        BLOCKS.add(block);
        GameRegistry.registerTileEntity(te, new ResourceLocation(Tags.MOD_ID, id));
        return block;
    }

    @SubscribeEvent
    public static void onRegisterItems(RegistryEvent.Register<Item> event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.REALISTIC_ENERGY) return;
        for (Block b : BLOCKS) {
            event.getRegistry().register(new ItemBlock(b).setRegistryName(b.getRegistryName()));
        }
        // Pixel wire + router are plain items — wire is data, not a block.
        pixelWire = new ItemPixelWire().setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(pixelWire);
        wireRouter = new ItemWireRouter().setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(wireRouter);
        // Iron voxel — a magnetic core pixel (not a conductor); coiling wire around it self-forms magnets.
        ironVoxel = new ItemIronVoxel().setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(ironVoxel);
        coilWinder = new ItemCoilWinder().setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(coilWinder);
        // Wire spool (10 m) and wire reel (500 m) — finite-length insulated strand layers.
        wireSpool = new ItemWireSpool("wire_spool", ItemWireSpool.SPOOL_METERS).setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(wireSpool);
        wireReel = new ItemWireSpool("wire_reel", ItemWireSpool.REEL_METERS).setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(wireReel);
        bareWireSpool = new ItemWireSpool("bare_wire_spool", ItemWireSpool.SPOOL_METERS).bare()
                .setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(bareWireSpool);
        spanSpool = new ItemSpanSpool().setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(spanSpool);
        event.getRegistry().register(new ItemBlock(candle).setRegistryName(candle.getRegistryName()));
        airAnalyzer = new ItemAirAnalyzer().setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(airAnalyzer);
        meter = new ItemReeMeter().setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        event.getRegistry().register(meter);
        // JSON schematic modules share one item (the stack names the schematic).
        event.getRegistry().register(new com.electrifiedded.archaiclib.haev.example.ree.part.ItemSchematicPart()
                .setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB));
        // Pixel parts: one item per part definition.
        for (com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition def
                : com.electrifiedded.archaiclib.haev.example.ree.part.ReeParts.all()) {
            Item item = com.electrifiedded.archaiclib.haev.example.ree.part.ReePartItems.create(def)
                    .setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
            event.getRegistry().register(item);
        }
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public static void onRegisterModels(ModelRegistryEvent event) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.REALISTIC_ENERGY) return;
        for (Block b : BLOCKS) {
            Item item = Item.getItemFromBlock(b);
            ModelLoader.setCustomModelResourceLocation(item, 0,
                    new ModelResourceLocation(b.getRegistryName(), "normal"));
        }
        ModelLoader.setCustomModelResourceLocation(pixelWire, 0,
                new ModelResourceLocation(pixelWire.getRegistryName(), "inventory"));
        ModelLoader.setCustomModelResourceLocation(wireRouter, 0,
                new ModelResourceLocation(wireRouter.getRegistryName(), "inventory"));
        ModelLoader.setCustomModelResourceLocation(ironVoxel, 0,
                new ModelResourceLocation(ironVoxel.getRegistryName(), "inventory"));
        ModelLoader.setCustomModelResourceLocation(coilWinder, 0,
                new ModelResourceLocation(coilWinder.getRegistryName(), "inventory"));
        ModelLoader.setCustomModelResourceLocation(wireSpool, 0,
                new ModelResourceLocation(wireSpool.getRegistryName(), "inventory"));
        ModelLoader.setCustomModelResourceLocation(wireReel, 0,
                new ModelResourceLocation(wireReel.getRegistryName(), "inventory"));
        ModelLoader.setCustomModelResourceLocation(bareWireSpool, 0,
                new ModelResourceLocation(bareWireSpool.getRegistryName(), "inventory"));
        ModelLoader.setCustomModelResourceLocation(Item.getItemFromBlock(candle), 0,
                new ModelResourceLocation(candle.getRegistryName(), "inventory"));
        ModelLoader.setCustomModelResourceLocation(airAnalyzer, 0,
                new ModelResourceLocation(airAnalyzer.getRegistryName(), "inventory"));
        ModelLoader.setCustomModelResourceLocation(meter, 0,
                new ModelResourceLocation(meter.getRegistryName(), "inventory"));
        for (int m = 0; m < com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial.ALL.length * 2; m++) {
            ModelLoader.setCustomModelResourceLocation(spanSpool, m,
                    new ModelResourceLocation(spanSpool.getRegistryName(), "inventory"));
        }
        ModelLoader.setCustomModelResourceLocation(com.electrifiedded.archaiclib.haev.example.ree.part.ItemSchematicPart.INSTANCE, 0,
                new ModelResourceLocation(com.electrifiedded.archaiclib.haev.example.ree.part.ItemSchematicPart.INSTANCE.getRegistryName(), "inventory"));
        for (Item item : com.electrifiedded.archaiclib.haev.example.ree.part.ReePartItems.all()) {
            ModelLoader.setCustomModelResourceLocation(item, 0,
                    new ModelResourceLocation(item.getRegistryName(), "inventory"));
        }
        // Client handler for the router's Ctrl+right-click reset, the world-space wire renderer,
        // and the wire-targeting outline (wire voxels highlight like blocks — tangibility).
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.electrifiedded.archaiclib.haev.example.ree.client.RouterInputHandler());
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.electrifiedded.archaiclib.haev.example.ree.client.WireWorldRenderer());
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.electrifiedded.archaiclib.haev.example.ree.client.ReeFxRenderer());
        com.electrifiedded.archaiclib.haev.example.ree.client.ReeShaders.init();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.electrifiedded.archaiclib.haev.example.ree.client.SpanAimClient());
        ItemSpanSpool.clientUse = com.electrifiedded.archaiclib.haev.example.ree.client.SpanAimClient::use;
        com.electrifiedded.archaiclib.haev.example.ree.client.ReeShowcase.initIfRequested();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.electrifiedded.archaiclib.haev.example.ree.client.WireOutlineHandler());
        // Pixel parts: world renderer + crosshair picking/outline/click handling.
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.electrifiedded.archaiclib.haev.example.ree.part.client.PartRenderer());
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                new com.electrifiedded.archaiclib.haev.example.ree.part.client.PartInputHandler());
        // Bind the shared socket TESR to device tiles (their +/− sockets still render via TESR).
        ClientRegistry.bindTileEntitySpecialRenderer(TileReeGenerator.class, new WireTileRenderer());
        ClientRegistry.bindTileEntitySpecialRenderer(TileReeDiodeBridge.class, new WireTileRenderer());
        ClientRegistry.bindTileEntitySpecialRenderer(TileReeLoad.class, new WireTileRenderer());
        ClientRegistry.bindTileEntitySpecialRenderer(TileReeLamp.class, new WireTileRenderer());
        ClientRegistry.bindTileEntitySpecialRenderer(TileReeMagnetometer.class, new WireTileRenderer());
    }
}
