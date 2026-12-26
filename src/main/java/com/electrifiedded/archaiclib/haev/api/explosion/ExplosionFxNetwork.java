package com.electrifiedded.archaiclib.haev.api.explosion;

import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

/** One server-to-client charge notification; the client installs its renderer through the hook. */
public final class ExplosionFxNetwork {
    public static final SimpleNetworkWrapper CHANNEL = new SimpleNetworkWrapper("haevutilapi_fx");
    public static volatile FxHook clientHook;
    private static boolean registered;

    @FunctionalInterface
    public interface FxHook { void spawn(double x, double y, double z, float yieldTons, float radius, long seed); }

    private ExplosionFxNetwork() {}
    public static synchronized void register() {
        if (registered) return;
        CHANNEL.registerMessage(ExplosionFxMessage.Handler.class, ExplosionFxMessage.class, 0, Side.CLIENT);
        registered = true;
    }

    public static void send(WorldServer world, ExplosionFxMessage message) {
        CHANNEL.sendToAllAround(message, new NetworkRegistry.TargetPoint(world.provider.getDimension(),
                message.x, message.y, message.z, Math.max(256, message.radius * 4.0)));
    }
}
