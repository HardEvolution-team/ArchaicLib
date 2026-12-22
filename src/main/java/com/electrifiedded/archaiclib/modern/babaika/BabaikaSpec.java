package com.electrifiedded.archaiclib.modern.babaika;

import net.minecraft.world.World;

import java.util.function.Function;

/**
 * Everything that makes one Cave Dweller-style stalker ("babaika") different from another: ids, sounds,
 * render, stats, config defaults and behaviour switches. Defaults = Goatman (Cave Dweller fork by Cadentem, MIT).
 * A port sets the fields it changes, then calls {@link BabaikaFactory#register}. Assets are read from the
 * port's own domain: geo/NAME.geo.json, animations/NAME.animation.json (animation.NAME.*),
 * textures/entity/NAME_texture.png and NAME_eyes_texture.png, sounds.json with the names below.
 * Fields are upper case to read like the constants they are; do not change them after register.
 */
public class BabaikaSpec {
    public final String modid;
    // ---- identity / render ----
    /** entity/registry name, also the asset base name (geo/NAME.geo.json, textures/entity/NAME_texture.png) */
    public String NAME;
    public String ORIGINAL = "";
    public float RENDER_SCALE = 1.3f, SHADOW = 0.3f;
    public float WIDTH = 0.5f, HEIGHT = 2.7f;
    public int EGG_BG = 12895428, EGG_FG = 790333;
    public String HEAD_BONE = "head";

    // ---- sounds (an empty array = the fork has none) ----
    public String[] CAVE_NOISE = {"cavenoise_1", "cavenoise_2", "cavenoise_3", "cavenoise_4"};
    public String[] CHASE = {"chase_1", "chase_2", "chase_3", "chase_4"};
    public String[] STEP = {"chase_step_1", "chase_step_2", "chase_step_3", "chase_step_4"};
    public String[] HURT = {"dweller_hurt_1", "dweller_hurt_2", "dweller_hurt_3", "dweller_hurt_4"};
    public String[] FLEE = {"flee_1", "flee_2"};
    /** played every AMBIENT_INTERVAL ticks on average (Pale Hound's wolf noises) */
    public String[] AMBIENT = {};
    public int AMBIENT_INTERVAL = 400;
    public String DEATH = "dweller_death", DISAPPEAR = "disappear", SPOTTED = "spotted";

    // ---- behaviour switches ----
    /** upstream Cave Dweller 1.6 additions present in every fork but Goatman: CustomHurtByTargetGoal,
     *  any living entity can be a target, noises positioned at the creature (32 blocks), shorter stare */
    public boolean UPSTREAM_16 = false;
    public int STARE_MIN = 8, STARE_MAX = 15;
    /** Pale Hound: smashes glass/fences/doors it walks into instead of the door goal */
    public boolean BREAK_BLOCKS = false;
    /** Pale Hound: swims, hunts other mobs, flees with Darkness at half health or burning, retaliates while staring */
    public boolean WILD = false;
    /** Hydra: strolls towards the nearest player, teleports to a ring around the target, spawns close even without a path */
    public boolean STALKER = false;
    public float FLEE_SECONDS = 20, TOO_CLOSE = 12;
    public double FLEE_SPEED = 1.0;
    /** 1.20 "spotted" animation loop type: hold (most) or loop (Pale Hound, which also idles in it while chasing) */
    public boolean SPOTTED_LOOPS = false;

    // ---- smart_ai temperament ----
    /** appearances before it attacks */
    public int ACTS_MIN = 1, ACTS_MAX = 3;
    /** weights of what it does once seen: slip out of sight, the staring game, charge */
    public double REACT_SLIP = 0.45, REACT_STARE = 0.35, REACT_CHARGE = 0.2;
    /** chance that an act is walking up behind the player instead of showing itself */
    public double CREEP_CHANCE = 0.3;
    /** chance that it breaks off once when the victim is nearly dead, to come back later */
    public double TOY_CHANCE = 0.6;

    // ---- config defaults (the original ServerConfig values) ----
    public int SPAWN_MIN = 300, SPAWN_MAX = 600, SPAWN_COOLDOWN = 1200;
    public double COOLDOWN_CHANCE = 0.4;
    public int NOISE_MIN = 240, NOISE_MAX = 360, LEAVE = 300, LEAVE_CHASE = 30;
    public double SPAWN_CHANCE = 0.005;
    public int SPAWN_HEIGHT = 40;
    public boolean SURFACE_SPAWN = false;
    public int SKY_LIGHT = 8, MAX_AMOUNT = 5, SPAWN_DISTANCE = 16, SPOTTING_RANGE = 60;
    public boolean CHECK_PATH = true;
    /** true = surface biomes default to "everywhere" (original override_biome_datapack_config + empty blacklist) */
    public boolean ALL_SURFACE_BIOMES = false;
    public boolean DISABLE_SHIELDS = false;
    public double HEALTH = 60, DAMAGE = 6, SPEED = 0.5, ARMOR = 0;


    // ---- filled by BabaikaFactory.register ----
    public BabaikaConfig cfg;
    public BabaikaSpawner spawner;
    Function<World, ? extends EntityBabaika> factory;

    public BabaikaSpec(String modid, String name) {
        this.modid = modid;
        this.NAME = name;
    }

    public String anim(String n) { return "animation." + NAME + "." + n; }

    public EntityBabaika create(World w) { return factory.apply(w); }
}
