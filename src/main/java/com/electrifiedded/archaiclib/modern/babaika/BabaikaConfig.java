package com.electrifiedded.archaiclib.modern.babaika;

import net.minecraftforge.common.config.Configuration;

import java.io.File;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * The Cave Dweller ServerConfig, one instance per babaika mod (config/&lt;modid&gt;.cfg, category "general").
 * Same keys as the 1.20 originals. Times in seconds. Defaults come from the {@link BabaikaSpec}.
 */
public final class BabaikaConfig {
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.FIELD) @interface C { String value(); }
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.FIELD) @interface RangeI { int min(); int max(); }
    @Retention(RetentionPolicy.RUNTIME) @Target(ElementType.FIELD) @interface RangeD { double min(); double max(); }

    @C("Minimum time between spawns in seconds") @RangeI(min = 0, max = 86400)
    public int can_spawn_min;
    @C("Maximum time between spawns in seconds") @RangeI(min = 0, max = 86400)
    public int can_spawn_max;
    @C("Spawn cooldown length in seconds") @RangeI(min = 0, max = 86400)
    public int can_spawn_cooldown;
    @C("Chance for a spawn cooldown to occur") @RangeD(min = 0, max = 1)
    public double can_spawn_cooldown_chance;
    @C("Minimum time between noise occurrences in seconds") @RangeI(min = 0, max = 86400)
    public int reset_noise_min;
    @C("Maximum time between noise occurrences in seconds") @RangeI(min = 0, max = 86400)
    public int reset_noise_max;
    @C("Time (in seconds) it takes for the creature to leave") @RangeI(min = 1, max = 6000)
    public int time_until_leave;
    @C("Time (in seconds) it takes for the creature to leave once a chase begins") @RangeI(min = 1, max = 600)
    public int time_until_leave_chase;
    @C("Multiplier of the timers on the surface (0.3 turns a 300 s timer into 90 s)") @RangeD(min = 0, max = 5)
    public double surface_timer_multiplier;
    @C("The spawn chance per tick (once the spawn timer is finished)") @RangeD(min = 0, max = 1)
    public double spawn_chance_per_tick;
    @C("Players above this Y are ignored (1.12 worlds start at 0, the original default 40 is kept)")
    public int spawn_height;
    @C("Whether the creature can spawn on the surface or not")
    public boolean allow_surface_spawn;
    @C("The maximum sky light level it can spawn at") @RangeI(min = 0, max = 15)
    public int sky_light_level;
    @C("The maximum block light level it can spawn at") @RangeI(min = 0, max = 15)
    public int block_light_level;
    @C("The maximum amount which can exist at the same time (per dimension)") @RangeI(min = 0, max = 100)
    public int maximum_amount;
    @C("How close to players it is allowed to spawn (in blocks)") @RangeI(min = 0, max = 64)
    public int spawn_distance;
    @C("Only spawn where a path to the player exists")
    public boolean check_path_to_spawn;
    @C("Dimension ids where it can spawn (whitelist)")
    public int[] dimension_whitelist;
    @C("Surface biomes: entries are biome ids (minecraft:plains) or BiomeDictionary types prefixed with # (#SPOOKY; the original's tag was #forge:is_spooky)")
    public String[] surface_biomes;
    @C("Use the surface biome list either as white- or blacklist")
    public boolean surface_biomes_is_whitelist;
    @C("The distance in blocks at which it can detect whether a player is looking at it") @RangeI(min = 0, max = 128)
    public int spotting_range;
    @C("Whether it can disable shields or not")
    public boolean can_disable_shields;
    @C("Whether it can climb or not")
    public boolean can_climb;
    @C("Whether it can break down doors or not")
    public boolean can_break_door;
    @C("Time (in seconds) it takes to break down a door") @RangeI(min = 1, max = 60)
    public int break_door_time;
    @C("Allow it to follow vanilla riding logic (e.g. boats)")
    public boolean allow_riding;
    @C("Whether invisible players can be targets or not")
    public boolean target_invisible;
    @C("Only play the ambient cave noises to the current spawn target")
    public boolean only_play_noise_to_target;
    @RangeD(min = 0, max = 30)
    public double maximum_armor;
    @RangeD(min = 1, max = 100000)
    public double maximum_health;
    @RangeD(min = 0, max = 1000)
    public double attack_damage;
    @RangeD(min = 0, max = 10)
    public double attack_speed;
    @RangeD(min = 0, max = 5)
    public double movement_speed;
    @C("Depth Strider (movement speed in water) bonus") @RangeD(min = 0, max = 3)
    public double depth_strider_bonus;

    @C("Encounter AI: stalks unseen, shows itself, plays the staring game, hunts by sight and searches when it loses you. false = the original mod's behaviour")
    public boolean smart_ai;
    @C("While stalking unseen it puts out torches near the player (needs mobGriefing)")
    public boolean douse_lights;
    @C("smart_ai: top chase speed in blocks per second (a sprinting player runs 5.6), 0 = only movement_speed counts") @RangeD(min = 0, max = 40)
    public double chase_speed_limit;
    @C("How far it hears mining, fighting, doors and sprinting (blocks, scaled by noise loudness)") @RangeI(min = 0, max = 128)
    public int hearing_range;

    @C("Use the port's new creature design (files with the _new suffix, if it ships any); false = the original look")
    public boolean new_design;

    private Configuration file;

    BabaikaConfig(BabaikaSpec s) {
        can_spawn_min = s.SPAWN_MIN;
        can_spawn_max = s.SPAWN_MAX;
        can_spawn_cooldown = s.SPAWN_COOLDOWN;
        can_spawn_cooldown_chance = s.COOLDOWN_CHANCE;
        reset_noise_min = s.NOISE_MIN;
        reset_noise_max = s.NOISE_MAX;
        time_until_leave = s.LEAVE;
        time_until_leave_chase = s.LEAVE_CHASE;
        surface_timer_multiplier = 1.0;
        spawn_chance_per_tick = s.SPAWN_CHANCE;
        spawn_height = s.SPAWN_HEIGHT;
        allow_surface_spawn = s.SURFACE_SPAWN;
        sky_light_level = s.SKY_LIGHT;
        block_light_level = 15;
        maximum_amount = s.MAX_AMOUNT;
        spawn_distance = s.SPAWN_DISTANCE;
        check_path_to_spawn = s.CHECK_PATH;
        dimension_whitelist = new int[]{0};
        surface_biomes = s.ALL_SURFACE_BIOMES ? new String[0] : new String[]{"#SPOOKY"};
        surface_biomes_is_whitelist = !s.ALL_SURFACE_BIOMES;
        spotting_range = s.SPOTTING_RANGE;
        can_disable_shields = s.DISABLE_SHIELDS;
        can_climb = true;
        can_break_door = true;
        break_door_time = 3;
        allow_riding = false;
        target_invisible = true;
        only_play_noise_to_target = false;
        maximum_armor = s.ARMOR;
        maximum_health = s.HEALTH;
        attack_damage = s.DAMAGE;
        attack_speed = 0.35;
        movement_speed = s.SPEED;
        depth_strider_bonus = 1.5;
        smart_ai = true;
        new_design = true;
        douse_lights = true;
        chase_speed_limit = 7.5;
        hearing_range = 40;
    }

    public boolean isValidDimension(int dim) {
        for (int d : dimension_whitelist) if (d == dim) return true;
        return false;
    }

    /** reads (and writes back, with comments) every public field */
    public void load(File f) {
        file = new Configuration(f);
        file.load();
        try {
            for (Field fd : BabaikaConfig.class.getDeclaredFields()) {
                if (!Modifier.isPublic(fd.getModifiers()) || Modifier.isStatic(fd.getModifiers())) continue;
                C c = fd.getAnnotation(C.class);
                String cm = c == null ? fd.getName().replace('_', ' ') : c.value();
                RangeI ri = fd.getAnnotation(RangeI.class);
                RangeD rd = fd.getAnnotation(RangeD.class);
                Class<?> t = fd.getType();
                String n = fd.getName();
                if (t == int.class) fd.setInt(this, file.getInt(n, "general", fd.getInt(this), ri == null ? Integer.MIN_VALUE : ri.min(), ri == null ? Integer.MAX_VALUE : ri.max(), cm));
                else if (t == double.class) fd.setDouble(this, file.get("general", n, fd.getDouble(this), cm, rd == null ? -Double.MAX_VALUE : rd.min(), rd == null ? Double.MAX_VALUE : rd.max()).getDouble());
                else if (t == boolean.class) fd.setBoolean(this, file.getBoolean(n, "general", fd.getBoolean(this), cm));
                else if (t == String[].class) fd.set(this, file.getStringList(n, "general", (String[]) fd.get(this), cm));
                else if (t == int[].class) fd.set(this, file.get("general", n, (int[]) fd.get(this), cm).getIntList());
            }
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
        if (file.hasChanged()) file.save();
    }
}
