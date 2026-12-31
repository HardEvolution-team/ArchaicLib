package com.electrifiedded.archaiclib.haev;

import com.electrifiedded.archaiclib.haev.api.energy.EnergyCapability;
import com.electrifiedded.archaiclib.haev.api.energy.network.EnergyNetworkManager;
import com.electrifiedded.archaiclib.haev.api.transport.FluidTransportManager;
import com.electrifiedded.archaiclib.haev.api.transport.ItemTransportManager;
import com.electrifiedded.archaiclib.haev.api.ree.network.ReeNetworkManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.tool.MultiblockToolBootstrap;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * HaEv UtilAPI — a thread-safe multiblock framework, a constructor-style GUI framework, and the
 * HellYeah arbitrary-precision energy system for Cleanroom (MC 1.12.2), plus example machines (a
 * Test Assembler multiblock and a GUI debug block).
 *
 * <p>The framework's content (hatches, the test assembler, the GUI debug block, the structure
 * wand, the auto-builder item) all self-register via their own {@code @Mod.EventBusSubscriber}
 * bootstrap classes, so this mod class does only the two things that need a single owner: it
 * registers the shared {@link CommonGuiHandler} (so {@code IGuiHost} tiles and the test assembler
 * can open their GUIs), registers the HellYeah energy capability and its network manager, registers
 * the item/fluid transport-pipe managers, and wires the structure-tool {@code /structuretool}
 * command on server start.
 */
public class HaevModule {

    public static final Logger LOGGER = LogManager.getLogger(Tags.MOD_NAME);

    public static final HaevModule INSTANCE = new HaevModule();

    /** The {@code @Mod} object GUIs are opened through. */
    public static Object host() {
        return com.electrifiedded.archaiclib.ExampleMod.INSTANCE;
    }

    public void preInit(FMLPreInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("{} v{} initializing", Tags.MOD_NAME, Tags.VERSION);
        // GUIs: ArchaicLib has one handler per mod; ModernMenus.Handler forwards our ids to CommonGuiHandler
        com.electrifiedded.archaiclib.modern.gui.ModernGuis.init();
        com.electrifiedded.archaiclib.modern.gui.ModernMenus.init();
        if (com.electrifiedded.archaiclib.config.Modules.AtStart.EXPLOSIONS) {
            MinecraftForge.EVENT_BUS.register(com.electrifiedded.archaiclib.haev.api.explosion.ExplosionEngine.INSTANCE);
            com.electrifiedded.archaiclib.haev.api.explosion.ExplosionFxNetwork.register();
        }
        // GUI key bindings (KeyBindElement): client-side store + in-game press polling
        if (event.getSide().isClient()) {
            if (com.electrifiedded.archaiclib.config.Modules.AtStart.EXPLOSIONS) com.electrifiedded.archaiclib.haev.client.explosion.ExplosionFx.init();
            com.electrifiedded.archaiclib.haev.api.gui.client.GuiKeyBinds.init(event.getModConfigurationDirectory().toPath());
        }
        // HellYeah energy: register the capability, then put the network manager on the server bus
        // so it discovers grids and distributes energy each tick.
        EnergyCapability.register();
        MinecraftForge.EVENT_BUS.register(EnergyNetworkManager.INSTANCE);
        // Item and fluid transport pipes: each manager owns its grids and ticks them centrally.
        MinecraftForge.EVENT_BUS.register(ItemTransportManager.INSTANCE);
        MinecraftForge.EVENT_BUS.register(FluidTransportManager.INSTANCE);
        if (com.electrifiedded.archaiclib.config.Modules.AtStart.REALISTIC_ENERGY) initRealisticEnergy(event);
        // Item temperature system: register the capability (attached to every stack via
        // TemperatureItemProvider) and put the simulation on the server tick bus.
        com.electrifiedded.archaiclib.haev.api.thermal.TemperatureCapability.register();
        MinecraftForge.EVENT_BUS.register(com.electrifiedded.archaiclib.haev.thermal.TemperatureManager.INSTANCE);
        // Climate / body temperature: one switch (config enabled=false => no handlers, no packets).
        com.electrifiedded.archaiclib.haev.climate.ClimateSystem.preInit(event.getSide().isClient());
    }

    private static void initRealisticEnergy(FMLPreInitializationEvent event) {
        // Realistic Energy Engine: the network manager assembles and solves each wire grid's circuit.
        MinecraftForge.EVENT_BUS.register(ReeNetworkManager.INSTANCE);
        // REE network channel (router reset + free-wire client sync).
        com.electrifiedded.archaiclib.haev.example.ree.net.ReeNetwork.register();
        com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.register();
        MinecraftForge.EVENT_BUS.register(com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.EVENTS);
        // Free-wire data hub: edits trigger a network rebuild and a client resync.
        ReeNetworkManager.INSTANCE.installWireRebuildSink();
        // Device sockets live on tiles, not in the free-wire store: expose them to targeting/joints.
        ReeWireManager.INSTANCE.setTileVoxelSource(ReeNetworkManager.INSTANCE::tileVoxelsAt);
        // Magnetics: iron cores/coils solved by the network reach the world (heat/melt/attraction) here.
        ReeNetworkManager.INSTANCE.installMagneticEffectsSink(
                new com.electrifiedded.archaiclib.haev.ree.MagneticWorldEffects());
        // Resistive wire heat: per-segment I²R reaches the world (staged effects, burnout melting).
        ReeNetworkManager.INSTANCE.installWireHeatSink(
                new com.electrifiedded.archaiclib.haev.ree.WireWorldEffects());
        ReeNetworkManager.INSTANCE.installDischargeSink(
                new com.electrifiedded.archaiclib.haev.ree.DischargeWorldEffects());
        // The air around apparatus: ozone, ions and hot plumes (lower breakdown, ozone on the lungs).
        MinecraftForge.EVENT_BUS.register(com.electrifiedded.archaiclib.haev.ree.AirWorldEffects.INSTANCE);
        com.electrifiedded.archaiclib.haev.example.ree.net.WireSyncHandler wireSync =
                new com.electrifiedded.archaiclib.haev.example.ree.net.WireSyncHandler();
        wireSync.install();
        MinecraftForge.EVENT_BUS.register(wireSync);
        // Pixel parts (resistors, LEDs, batteries…): their own world-data object type. Register the
        // catalogue, hook them into the wire store (pin/body reservations) and the network (device
        // provider), and wire up client sync, effects and interaction.
        com.electrifiedded.archaiclib.haev.example.ree.part.ReeParts.all();
        // JSON schematic modules: config/archaiclib/schematics/*.json (examples installed on first run).
        com.electrifiedded.archaiclib.haev.example.ree.part.SchematicLoader.init(event.getModConfigurationDirectory().toPath());
        com.electrifiedded.archaiclib.haev.api.ree.part.ReePartManager.INSTANCE.install();
        MinecraftForge.EVENT_BUS.register(com.electrifiedded.archaiclib.haev.api.ree.part.ReePartManager.INSTANCE);
        com.electrifiedded.archaiclib.haev.example.ree.part.PartSync partSync = new com.electrifiedded.archaiclib.haev.example.ree.part.PartSync();
        partSync.install();
        MinecraftForge.EVENT_BUS.register(partSync);
        MinecraftForge.EVENT_BUS.register(new com.electrifiedded.archaiclib.haev.example.ree.part.PartInteraction());
    }

    /**
     * Applies edits from the mods-list config screen ({@code HaevGuiFactory}): copies them into the
     * {@code @Config} fields and saves {@code config/archaiclib/*.cfg}. Registered on the bus in preInit.
     */
    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
    public void onConfigChanged(net.minecraftforge.fml.client.event.ConfigChangedEvent.OnConfigChangedEvent e) {
        if (!Tags.MOD_ID.equals(e.getModID())) return;
        net.minecraftforge.common.config.ConfigManager.sync(Tags.MOD_ID, net.minecraftforge.common.config.Config.Type.INSTANCE);
    }

    public void serverStarting(FMLServerStartingEvent event) {
        if (com.electrifiedded.archaiclib.config.Modules.AtStart.STRUCTURE_TOOLS) MultiblockToolBootstrap.registerCommands(event);
        if (com.electrifiedded.archaiclib.config.Modules.AtStart.EXPLOSIONS) event.registerServerCommand(new com.electrifiedded.archaiclib.haev.api.explosion.HaevBoomCommand());
        if (com.electrifiedded.archaiclib.config.Modules.AtStart.REALISTIC_ENERGY) {
            event.registerServerCommand(new com.electrifiedded.archaiclib.haev.example.ree.ReeDemo.Command());
            event.registerServerCommand(new com.electrifiedded.archaiclib.haev.example.ree.part.SchematicCommand());
        }
        event.registerServerCommand(new com.electrifiedded.archaiclib.haev.climate.ClimateCommand());
    }

    public void serverStopped(net.minecraftforge.fml.common.event.FMLServerStoppedEvent event) {
        com.electrifiedded.archaiclib.haev.climate.ClimateSystem.serverStopped();
    }
}
