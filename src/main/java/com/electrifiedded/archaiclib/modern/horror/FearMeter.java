package com.electrifiedded.archaiclib.modern.horror;

import com.electrifiedded.archaiclib.modern.data.PlayerVars;
import com.electrifiedded.archaiclib.modern.entity.ModernPlayers;
import com.electrifiedded.archaiclib.modern.world.ModernWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.ItemFishedEvent;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * The "fear meter" of MCreator horror mods (Hybrid VX FearSystem / FearEventsHandler, Midnight Lurker): a per-player
 * number that creeps up with time, faster at night or in darkness, falls in daylight, after sleep and when eating,
 * and splits into tiers. While at least in the first tier a 12000-tick event cycle runs; at fixed points of the cycle
 * each event rolls its tier's chance (MCreator {@code Math.random() > p}) and runs. A panic attack is a timer the
 * events (or the port) start; it stops when a {@link Spec#source} mob is close. The values live in
 * {@link PlayerVars} under the port's namespace and are synced to the client for the HUD.
 * <pre>
 * FearMeter.Spec FEAR = FearMeter.spec("hybrid_vx").source(EntityAmalgam.class, 30)
 *     .on(new int[]{2400, 4800, 7200, 9600}, new double[]{0.8, 0.7, 0.6, 0.5}, (p, tier) -&gt; FearMeter.panic(p, 301))
 *     .register();
 * </pre>
 */
public final class FearMeter {
    /** variable names (the original MCreator names, so ports keep their save keys) */
    public static final String FEAR = "FearMeter", CYCLE = "FearEventsTimer", PANIC = "PanicAttackTimer",
            NATURAL = "FearMeterNaturalTimer", NIGHT = "FearMeterPlusNighttimeCooldown", DAY = "FearMeterReduceDaytimeCooldown",
            WAKE = "PlayerWakesUpTimer";
    private static final Random RND = new Random();

    private FearMeter() {}

    public static Spec spec(String ns) { return new Spec(ns); }

    public interface Action { void run(EntityPlayerMP p, int tier); }

    static final class Event {
        final int[] ticks; final double[] rolls; final Action action;
        Event(int[] t, double[] r, Action a) { ticks = t; rolls = r; action = a; }
    }

    public static final class Spec {
        final String ns;
        double max = 12000;
        double[] tiers = {2400, 4800, 7200, 9600};
        int naturalEvery = 160, darkEvery = 5, dayEvery = 50, cycle = 12000, wakeDelay = 15;
        double wakeRelief = 1000, fishRelief = 200;
        Predicate<EntityPlayer> events = p -> p.world.provider.getDimension() == 0 && ModernPlayers.isSurvivalLike(p);
        Predicate<ItemStack> lightItem = s -> false;
        ToDoubleFunction<ItemStack> food = s -> 0;
        Class<? extends Entity> source;
        double sourceSize = 30;
        BiConsumer<EntityPlayer, Double> panicTick;
        final List<Event> list = new ArrayList<>();

        Spec(String ns) { this.ns = ns; }

        public String ns() { return ns; }
        public Spec max(double m) { max = m; return this; }
        /** tier thresholds, ascending (tier 1 starts at tiers[0]) */
        public Spec tiers(double... t) { tiers = t; return this; }
        /** ticks per +1 of the natural rise, of the night/darkness rise and of the daylight fall */
        public Spec rates(int natural, int dark, int day) { naturalEvery = natural; darkEvery = dark; dayEvery = day; return this; }
        public Spec cycle(int ticks) { cycle = ticks; return this; }
        /** after waking: wait, then remove relief if it is day */
        public Spec sleep(int delay, double relief) { wakeDelay = delay; wakeRelief = relief; return this; }
        public Spec fishing(double relief) { fishRelief = relief; return this; }
        /** held light sources stop the darkness rise (MCreator item tag lightitems) */
        public Spec lightItems(Predicate<ItemStack> p) { lightItem = p; return this; }
        /** relief for an item when its use starts (eating); 0 = none */
        public Spec food(ToDoubleFunction<ItemStack> f) { food = f; return this; }
        /** this mob nearby (MCreator box size) raises fear by 1 a tick and ends panic attacks */
        public Spec source(Class<? extends Entity> c, double size) { source = c; sourceSize = size; return this; }
        /** who gets cycle events (default: overworld, survival/adventure) */
        public Spec eventsWhen(Predicate<EntityPlayer> p) { events = p; return this; }
        /** server side, each tick of a panic attack (sounds, particles); the value is the fear */
        public Spec onPanic(BiConsumer<EntityPlayer, Double> c) { panicTick = c; return this; }
        /** at these cycle ticks roll {@code Math.random() > rolls[tier - 1]} (NaN or 1 = never in that tier) */
        public Spec on(int[] cycleTicks, double[] rolls, Action a) { list.add(new Event(cycleTicks, rolls, a)); return this; }

        public Spec register() { PlayerVars.init(); MinecraftForge.EVENT_BUS.register(new Handler(this)); return this; }

        public double get(EntityPlayer p) { return PlayerVars.of(p, ns).get(FEAR); }
        public void set(EntityPlayer p, double v) { PlayerVars.of(p, ns).set(FEAR, v); }
        public void add(EntityPlayer p, double v) { PlayerVars.of(p, ns).add(FEAR, v); }
        /** 0 below the first threshold, else 1..tiers.length */
        public int tier(EntityPlayer p) {
            double f = get(p); int t = 0;
            for (double th : tiers) if (f >= th) t++;
            return t;
        }
        public void panic(EntityPlayer p, int ticks) { PlayerVars.of(p, ns).set(PANIC, ticks); }
        public boolean panicking(EntityPlayer p) { return PlayerVars.of(p, ns).get(PANIC) > 0; }
        /** fraction 0..1 for bars */
        public double fraction(EntityPlayer p) { return Math.max(0, Math.min(1, get(p) / max)); }
    }

    static final class Handler {
        final Spec s;
        Handler(Spec s) { this.s = s; }

        @SubscribeEvent
        public void tick(TickEvent.PlayerTickEvent e) {
            if (e.phase != TickEvent.Phase.END || e.player.world.isRemote) return;
            EntityPlayer p = e.player;
            World w = p.world;
            PlayerVars.Vars v = PlayerVars.of(p, s.ns);
            double fear = v.get(FEAR);
            // cycle events (AmalgamCanSpawn tail): start the cycle at tier 1, run the events, count down
            if (fear >= s.tiers[0]) {
                if (v.get(CYCLE) <= 0) v.set(CYCLE, s.cycle);
                if (s.events.test(p) && p instanceof EntityPlayerMP) {
                    int t = (int) v.get(CYCLE), tier = s.tier(p);
                    for (Event ev : s.list)
                        for (int at : ev.ticks)
                            if (at == t && tier > 0 && tier <= ev.rolls.length && RND.nextDouble() > ev.rolls[tier - 1]) ev.action.run((EntityPlayerMP) p, tier);
                }
                v.add(CYCLE, -1);
            }
            boolean sourceNear = s.source != null && ModernWorld.any(w, s.source, p.posX, p.posY, p.posZ, s.sourceSize);
            // panic attack
            if (v.get(PANIC) > 0) {
                if (s.panicTick != null) s.panicTick.accept(p, fear);
                v.add(PANIC, -1);
            }
            if (v.get(PANIC) < 0 || v.get(PANIC) != 0 && sourceNear) v.set(PANIC, 0);
            if (fear < s.max && sourceNear) v.add(FEAR, 1);
            fear = v.get(FEAR);
            if (fear > s.max) v.add(FEAR, -1);
            else if (fear < 0) v.add(FEAR, 1);
            // natural rise
            if (v.get(FEAR) < s.max) {
                if (v.get(NATURAL) < s.naturalEvery) v.add(NATURAL, 1);
                else { v.set(NATURAL, 0); v.add(FEAR, 1); }
            }
            // waking up in daylight
            if (v.get(WAKE) > 1) v.add(WAKE, -1);
            else if (v.get(WAKE) == 1) {
                v.set(WAKE, 0);
                if (ModernWorld.isDay(w) && v.get(FEAR) > s.wakeRelief) v.add(FEAR, -s.wakeRelief);
            }
            // night / darkness rise, daylight fall
            BlockPos pos = new BlockPos(p);
            boolean day = ModernWorld.isDay(w), sky = w.canSeeSky(pos);
            int light = w.getLightFromNeighbors(pos);
            if ((!day || !sky) && light < 15) {
                boolean held = s.lightItem.test(p.getHeldItemMainhand()) || s.lightItem.test(p.getHeldItemOffhand());
                if (!day && sky || light == 0 && !held) {
                    if (v.get(NIGHT) < s.darkEvery) v.add(NIGHT, 1);
                    if (v.get(FEAR) < s.max && v.get(NIGHT) >= s.darkEvery) { v.set(NIGHT, 0); v.add(FEAR, 1); }
                }
            } else {
                if (v.get(DAY) < s.dayEvery) v.add(DAY, 1);
                if (v.get(FEAR) > 0 && v.get(DAY) >= s.dayEvery) { v.set(DAY, 0); v.add(FEAR, -1); }
            }
        }

        @SubscribeEvent
        public void eat(LivingEntityUseItemEvent.Start e) {
            if (!(e.getEntityLiving() instanceof EntityPlayer) || e.getEntityLiving().world.isRemote) return;
            double r = s.food.applyAsDouble(e.getItem());
            EntityPlayer p = (EntityPlayer) e.getEntityLiving();
            if (r > 0 && s.get(p) > r) s.add(p, -r);
        }

        @SubscribeEvent
        public void fish(ItemFishedEvent e) {
            EntityPlayer p = e.getEntityPlayer();
            if (!p.world.isRemote && s.fishRelief > 0 && s.get(p) > s.fishRelief) s.add(p, -s.fishRelief);
        }

        @SubscribeEvent
        public void wake(PlayerWakeUpEvent e) {
            if (!e.getEntityPlayer().world.isRemote) PlayerVars.of(e.getEntityPlayer(), s.ns).set(WAKE, s.wakeDelay);
        }
    }
}
