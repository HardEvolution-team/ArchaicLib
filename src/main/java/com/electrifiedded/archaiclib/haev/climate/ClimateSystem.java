package com.electrifiedded.archaiclib.haev.climate;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.config.Config;
import net.minecraftforge.common.config.ConfigManager;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.event.world.WorldEvent;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The single on/off point of the climate system.
 *
 * <p>With {@link ClimateConfig#enabled} false nothing of the system is live: no world/tick/player
 * handler is on the event bus, no listener is attached to any world, nothing is sent to clients. The
 * only permanent pieces are the network channel registration (needed for the handshake) and a config
 * listener, so the system can be switched on at runtime. Switching off never deletes player data.
 *
 * <p>Feature handlers (body, world effects…) join through {@link #addHandler} at init and are
 * registered/unregistered together with the core handler.
 */
public final class ClimateSystem {

    private static volatile boolean active;
    private static final List<Object> handlers = new CopyOnWriteArrayList<>();
    private static final WorldHandler WORLD = new WorldHandler();

    private ClimateSystem() {}

    public static boolean isActive() { return active; }

    /** Declare a server handler that should be on the bus only while the system is enabled. */
    public static void addHandler(Object handler) {
        handlers.add(handler);
        if (active) MinecraftForge.EVENT_BUS.register(handler);
    }

    /** Pre-init: channel + config listener, then switch on if configured. */
    public static void preInit(boolean client) {
        ClimateNetwork.register();
        handlers.add(BodyHandler.INSTANCE);
        handlers.add(WorldEffects.INSTANCE);
        if (client) com.electrifiedded.archaiclib.haev.climate.client.ClimateClient.addHandler(
                new com.electrifiedded.archaiclib.haev.climate.client.ClimateHud());
        MinecraftForge.EVENT_BUS.register(ConfigListener.INSTANCE);
        ClimateConfig.enabled = com.electrifiedded.archaiclib.config.Modules.climate;
        if (ClimateConfig.enabled) enable();
    }

    public static synchronized void enable() {
        if (active) return;
        active = true;
        MinecraftForge.EVENT_BUS.register(WORLD);
        for (Object h : handlers) MinecraftForge.EVENT_BUS.register(h);
        com.electrifiedded.archaiclib.haev.api.ree.network.WireThermal.setAmbient((w, p) ->
                w.isRemote ? com.electrifiedded.archaiclib.haev.api.ree.network.WireThermal.AMBIENT_C
                        : ClimateService.INSTANCE.airTemperature(w, net.minecraft.util.math.BlockPos.fromLong(p)));
        HaevModule.LOGGER.info("Climate system enabled");
    }

    public static synchronized void disable() {
        if (!active) return;
        active = false;
        MinecraftForge.EVENT_BUS.unregister(WORLD);
        for (Object h : handlers) MinecraftForge.EVENT_BUS.unregister(h);
        RoomTracker.INSTANCE.clear();
        ClimateService.INSTANCE.clear();
        BodyHandler.INSTANCE.clear();
        com.electrifiedded.archaiclib.haev.api.ree.network.WireThermal.setAmbient(null);
        HaevModule.LOGGER.info("Climate system disabled");
    }

    /** Re-read the config into the live system: tables, caches, on/off, clients. */
    public static void refresh() {
        boolean wasActive = active;
        ClimateTables.reload();
        ClimateService.INSTANCE.clear();
        ClimateConfig.enabled = com.electrifiedded.archaiclib.config.Modules.climate;
        if (ClimateConfig.enabled) enable(); else disable();
        // Tell clients — including the final "now off" when switching off.
        if ((active || wasActive) && FMLCommonHandler.instance().getMinecraftServerInstance() != null) {
            ClimateNetwork.sendConfigToAll();
        }
    }

    /** Server stopped: drop transient state (rooms, caches); handlers stay as configured. */
    public static void serverStopped() {
        BodyHandler.INSTANCE.clear();
        RoomTracker.INSTANCE.clear();
        ClimateService.INSTANCE.clear();
    }

    /** Core server handler: world lifecycle, room ticking, config push on login. */
    public static final class WorldHandler {
        @SubscribeEvent
        public void onWorldLoad(WorldEvent.Load e) {
            if (!e.getWorld().isRemote) RoomTracker.INSTANCE.attach(e.getWorld());
        }

        @SubscribeEvent
        public void onWorldUnload(WorldEvent.Unload e) {
            if (e.getWorld().isRemote) return;
            RoomTracker.INSTANCE.detach(e.getWorld());
            ClimateService.INSTANCE.clear(e.getWorld());
        }

        @SubscribeEvent
        public void onWorldTick(TickEvent.WorldTickEvent e) {
            if (e.phase == TickEvent.Phase.END && e.side.isServer()) RoomTracker.INSTANCE.tick(e.world);
        }

        @SubscribeEvent
        public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
            if (e.player instanceof EntityPlayerMP mp) ClimateNetwork.sendConfig(mp);
        }
    }

    /** Always registered: applies in-game config edits. */
    public static final class ConfigListener {
        static final ConfigListener INSTANCE = new ConfigListener();

        @SubscribeEvent
        public void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent e) {
            if (!Tags.MOD_ID.equals(e.getModID())) return;
            ConfigManager.sync(Tags.MOD_ID, Config.Type.INSTANCE);
            refresh();
        }
    }
}
