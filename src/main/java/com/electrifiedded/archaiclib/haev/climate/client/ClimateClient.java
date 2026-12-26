package com.electrifiedded.archaiclib.haev.climate.client;

import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import com.electrifiedded.archaiclib.haev.api.climate.ConfigSnapshot;
import com.electrifiedded.archaiclib.haev.climate.ClimateTables;
import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Client half of the climate system. Off until the server says otherwise: only a received
 * {@code ConfigMessage} turns it on, and only then are client handlers (HUD, F3 lines) registered.
 * The client's own config values are saved before the server's are applied and restored on
 * disconnect, so joining a server never rewrites the local file.
 *
 * <p>On an integrated server the client and server share {@link ClimateConfig}; applying the
 * snapshot is then a no-op.
 */
@SideOnly(Side.CLIENT)
public final class ClimateClient {

    private static volatile boolean serverEnabled;
    private static Map<String, String> localBackup;
    private static boolean disconnectHooked;
    /** Client handlers registered while the server has climate on (HUD etc. add themselves). */
    private static final List<Object> handlers = new CopyOnWriteArrayList<>();
    private static final List<Object> activeHandlers = new CopyOnWriteArrayList<>();

    private ClimateClient() {}

    /** Whether the connected server runs the climate system. */
    public static boolean serverEnabled() { return serverEnabled; }

    /** Declare a client handler to be registered only while the server has climate on. */
    public static void addHandler(Object handler) { handlers.add(handler); }

    /** Last body state from the server (null until the first update). */
    public static volatile com.electrifiedded.archaiclib.haev.climate.ClimateNetwork.BodyMessage body;

    public static void receiveBody(com.electrifiedded.archaiclib.haev.climate.ClimateNetwork.BodyMessage m) { body = m; }

    /** Network thread → schedule onto the client thread. */
    public static void receiveConfig(Map<String, String> values) {
        Minecraft.getMinecraft().addScheduledTask(() -> apply(values));
    }

    private static void apply(Map<String, String> values) {
        if (localBackup == null) localBackup = ConfigSnapshot.capture(ClimateConfig.class);
        ConfigSnapshot.apply(ClimateConfig.class, values);
        ClimateTables.reload();
        if (!disconnectHooked) {
            MinecraftForge.EVENT_BUS.register(Disconnect.INSTANCE);
            disconnectHooked = true;
        }
        setActive(ClimateConfig.enabled);
    }

    private static void setActive(boolean on) {
        if (on == serverEnabled) return;
        serverEnabled = on;
        if (on) {
            for (Object h : handlers) { MinecraftForge.EVENT_BUS.register(h); activeHandlers.add(h); }
        } else {
            for (Object h : activeHandlers) MinecraftForge.EVENT_BUS.unregister(h);
            activeHandlers.clear();
        }
    }

    /** Restore the local config and switch everything off. */
    static void reset() {
        setActive(false);
        body = null;
        if (localBackup != null) {
            ConfigSnapshot.apply(ClimateConfig.class, localBackup);
            localBackup = null;
            ClimateTables.reload();
        }
        if (disconnectHooked) {
            MinecraftForge.EVENT_BUS.unregister(Disconnect.INSTANCE);
            disconnectHooked = false;
        }
    }

    public static final class Disconnect {
        static final Disconnect INSTANCE = new Disconnect();

        @SubscribeEvent
        public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent e) {
            // Fired on the network thread.
            Minecraft.getMinecraft().addScheduledTask(ClimateClient::reset);
        }
    }
}
