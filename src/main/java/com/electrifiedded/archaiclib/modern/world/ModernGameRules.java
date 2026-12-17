package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Mod game rules (1.14+ GameRules.register) for 1.12: the rule is added to every world's GameRules when the world
 * loads, unless the save already has it, so {@code /gamerule <name> true} works and the value is saved with the world.
 * <pre>
 * static final ModernGameRules.Bool WENDIGO_SPAWNS = ModernGameRules.bool("wendigoSpawns", false);
 * ... if (WENDIGO_SPAWNS.get(world)) ...
 * </pre>
 */
public final class ModernGameRules {
    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();
    private static boolean hooked;

    private ModernGameRules() {}

    public static Bool bool(String name, boolean def) {
        add(name, Boolean.toString(def), GameRules.ValueType.BOOLEAN_VALUE);
        return new Bool(name);
    }

    public static Int integer(String name, int def) {
        add(name, Integer.toString(def), GameRules.ValueType.NUMERICAL_VALUE);
        return new Int(name);
    }

    private static synchronized void add(String name, String def, GameRules.ValueType type) {
        DEFAULTS.put(name, def + "\u0000" + type.name());
        if (!hooked) { hooked = true; MinecraftForge.EVENT_BUS.register(new ModernGameRules.Hook()); }
    }

    static void ensure(GameRules rules) {
        for (Map.Entry<String, String> e : DEFAULTS.entrySet()) {
            if (rules.hasRule(e.getKey())) continue;
            String[] v = e.getValue().split("\u0000");
            rules.addGameRule(e.getKey(), v[0], GameRules.ValueType.valueOf(v[1]));
        }
    }

    public static final class Bool {
        public final String name;
        Bool(String n) { name = n; }
        public boolean get(World w) {
            GameRules r = w.getGameRules();
            if (!r.hasRule(name)) ensure(r);
            return r.getBoolean(name);
        }
    }

    public static final class Int {
        public final String name;
        Int(String n) { name = n; }
        public int get(World w) {
            GameRules r = w.getGameRules();
            if (!r.hasRule(name)) ensure(r);
            return r.getInt(name);
        }
    }

    public static final class Hook {
        @SubscribeEvent
        public void load(WorldEvent.Load e) { ensure(e.getWorld().getGameRules()); }
    }
}
