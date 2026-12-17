package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.ExampleMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Loads client resources ahead of time, a few per tick once a world is open, so the first jumpscare / blood
 * overlay / attack animation does not decode a full-screen PNG or parse a geo file in the middle of a frame
 * (the "freeze when a horror mob hits me" of the MCreator originals). Textures stay loaded through F3+T: the
 * TextureManager reloads every texture it already holds.
 */
@SideOnly(Side.CLIENT)
public final class ClientWarmup {
    private static final Set<ResourceLocation> TEXTURES = new LinkedHashSet<>();
    private static final ArrayDeque<Object> QUEUE = new ArrayDeque<>();
    private static boolean hooked;

    private ClientWarmup() {}

    /** textures bound later by overlays / renderers (full-screen jumpscares, screen frames) */
    public static synchronized void textures(ResourceLocation... locs) {
        for (ResourceLocation l : locs) if (l != null && TEXTURES.add(l)) QUEUE.add(l);
        hook();
    }

    /** any other warmup (geo model parse, display-list compile); runs on the client thread with a GL context */
    public static synchronized void task(Runnable r) {
        QUEUE.add(r);
        hook();
    }

    private static void hook() {
        if (!hooked) { hooked = true; MinecraftForge.EVENT_BUS.register(new Hook()); }
    }

    public static final class Hook {
        @SubscribeEvent
        public void tick(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.world == null) return;
            long until = System.nanoTime() + 4_000_000L; // at most ~4 ms of warmup per tick
            synchronized (ClientWarmup.class) {
                while (!QUEUE.isEmpty() && System.nanoTime() < until) run(mc, QUEUE.poll());
            }
        }
    }

    private static void run(Minecraft mc, Object o) {
        try {
            if (o instanceof ResourceLocation) {
                ResourceLocation l = (ResourceLocation) o;
                TextureManager tm = mc.getTextureManager();
                if (tm.getTexture(l) == null) tm.loadTexture(l, new SimpleTexture(l));
            } else if (o instanceof Runnable) {
                ((Runnable) o).run();
            }
        } catch (RuntimeException ex) {
            ExampleMod.LOGGER.warn("ClientWarmup: {} failed ({})", o, ex.toString());
        }
    }
}
