/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.*;
import net.minecraft.entity.Entity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.*;

/** One sound for many machines: it comes from their middle and gets louder with their number. */
public final class SoundScapes {
    private SoundScapes() {}
    private static final int RANGE = 16, EVERY = 5;
    /** 0 = silence */
    public static float loudest = .1f;
    private static int now;
    private static boolean installed;
    private static final Map<String, Scape> ON = new HashMap<>();

    /** what a kind of machine sounds like */
    public static final class Kind {
        private final String name;
        private final List<Part> parts = new ArrayList<>();
        public Kind(String name) { this.name = name; }
        public Kind loop(SoundEvent s, float volume, float pitch) { parts.add(new Part(s, volume, pitch, 0)); return this; }
        /** again and again, every so many ticks */
        public Kind tap(SoundEvent s, float volume, float pitch, int every) { parts.add(new Part(s, volume, pitch, every)); return this; }
    }
    private static final class Part { final SoundEvent s; final float volume, pitch; final int every; Part(SoundEvent s, float v, float p, int e) { this.s = s; volume = v; pitch = p; every = e; } }
    private static final class Loop extends MovingSound {
        final Scape of; final float part;
        Loop(Part p, Scape o) { super(p.s, SoundCategory.AMBIENT); of = o; part = p.volume; repeat = true; repeatDelay = 0; pitch = p.pitch * o.pitch; attenuationType = ISound.AttenuationType.LINEAR; update(); }
        @Override public void update() { xPosF = (float) of.middle.x; yPosF = (float) of.middle.y; zPosF = (float) of.middle.z; volume = Math.max(1e-4f, of.volume() * part); if (of.gone) donePlaying = true; }
    }
    private static final class Scape {
        final Kind kind; final float pitch;
        final Set<BlockPos> next = new HashSet<>();
        int count; Vec3d middle; boolean gone;
        Scape(Kind k, float p, BlockPos b) { kind = k; pitch = p; middle = new Vec3d(b).add(.5, .5, .5); count = 1; next.add(b); }
        void begin() { for (Part p : kind.parts) if (p.every == 0) Minecraft.getMinecraft().getSoundHandler().playSound(new Loop(p, this)); }
        float volume() { Entity e = Minecraft.getMinecraft().getRenderViewEntity(); return e == null ? 0 : MathHelper.clamp(count / 150f, .025f, Math.max(.025f, loudest)) * (float) Math.max(0, 2 - 2 * e.getPositionVector().distanceTo(middle) / RANGE); }
        void tick() { for (Part p : kind.parts) if (p.every > 0 && now % p.every == 0) Minecraft.getMinecraft().world.playSound(middle.x, middle.y, middle.z, p.s, SoundCategory.AMBIENT, volume() * p.volume, pitch * p.pitch, true); }
    }

    /** machines need to tell of themselves in one of several ticks only */
    public static boolean listens() { return now % EVERY == 1; }
    /** 0 to 256 rpm to a pitch */
    public static float pitch(float rpm) { return MathHelper.clamp(Math.abs(rpm) / 256 + .45f, .85f, 1); }
    public static void play(Kind k, BlockPos p, float pitch) {
        Entity e = Minecraft.getMinecraft().getRenderViewEntity();
        if (loudest <= 0 || e == null || e.getDistanceSqToCenter(p) > RANGE * RANGE) return;
        if (!installed) { installed = true; MinecraftForge.EVENT_BUS.register(SoundScapes.class); }
        String key = k.name + (pitch < .7 ? 0 : pitch < .9 ? 1 : pitch < 1.1 ? 2 : pitch < 1.3 ? 3 : 4);
        Scape s = ON.get(key);
        if (s != null) { s.next.add(p.toImmutable()); return; }
        ON.put(key, s = new Scape(k, pitch, p.toImmutable()));
        s.begin();
    }
    /** @return whether machines are asked now; call it once per tick */
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null) { for (Scape s : ON.values()) s.gone = true; ON.clear(); return; }
        if (mc.isGamePaused()) return;
        now++;
        for (Scape s : ON.values()) s.tick();
        if (now % EVERY != 0) return;
        for (Iterator<Scape> i = ON.values().iterator(); i.hasNext(); ) {
            Scape s = i.next();
            s.count = s.next.size();
            if (s.count == 0) { s.gone = true; i.remove(); continue; }
            Vec3d m = Vec3d.ZERO;
            for (BlockPos p : s.next) m = m.add(p.getX() + .5, p.getY() + .5, p.getZ() + .5);
            s.middle = m.scale(1d / s.count);
            s.next.clear();
        }
    }
    static { MinecraftForge.EVENT_BUS.register(SoundScapes.class); installed = true; }
}
