package com.electrifiedded.archaiclib.modern.util;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.List;

/** MCreator's queueServerWork(ticks, runnable): runs on the server thread after N server ticks. */
public final class ServerWork {
    private static final List<Object[]> QUEUE = new ArrayList<>();
    private static boolean registered;

    private ServerWork() {}

    public static synchronized void later(int ticks, Runnable r) {
        if (!registered) { MinecraftForge.EVENT_BUS.register(new ServerWork()); registered = true; }
        QUEUE.add(new Object[]{r, Math.max(1, ticks)});
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        List<Runnable> run = new ArrayList<>();
        synchronized (ServerWork.class) {
            for (int i = 0; i < QUEUE.size(); i++) {
                Object[] w = QUEUE.get(i);
                int left = (Integer) w[1] - 1;
                if (left <= 0) { run.add((Runnable) w[0]); QUEUE.remove(i--); } else w[1] = left;
            }
        }
        for (Runnable r : run) {
            try { r.run(); } catch (RuntimeException ex) { com.electrifiedded.archaiclib.ExampleMod.LOGGER.error("ServerWork task failed", ex); }
        }
    }
}
