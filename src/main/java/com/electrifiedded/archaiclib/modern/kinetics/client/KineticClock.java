/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics.client;

import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/** Client ticks that stand still in the pause menu; world time would jump whenever the server corrects it. */
public final class KineticClock {
    private static int ticks;
    /** all client ticks, also in the pause menu */
    static int count;
    private static boolean on;

    static synchronized void install() { if (!on) { on = true; MinecraftForge.EVENT_BUS.register(new KineticClock()); } }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent e) {
        if (e.phase == TickEvent.Phase.END) count++;
        // 1728000 is a multiple of a full turn for every whole rpm
        if (e.phase == TickEvent.Phase.END && !Minecraft.getMinecraft().isGamePaused()) ticks = (ticks + 1) % 1728000;
    }

    /** time of a scene on the screen while that is drawn; -1 = the usual one */
    public static int scene = -1;

    public static double time(float partial) { return (scene >= 0 ? scene : ticks) + (double) partial; }
}
