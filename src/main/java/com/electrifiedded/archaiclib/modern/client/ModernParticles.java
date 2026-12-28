package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 1.14+ sprite-set particles (particles/&lt;id&gt;.json + textures/particle/*.png) for 1.12: the frames are stitched
 * into the block atlas, so the particle renders in the normal particle pass (FX layer 1) with no extra texture binds.
 * <pre>
 * static final ModernParticles.Type FLIES = ModernParticles.type("antlers", "flies", "flies_1", "flies_2", "flies_3", "flies_4")
 *         .size(0.1f * 2.7f).lifetime(14).frameTicks(4);           // client init
 * FLIES.spawn(world, x, y, z, vx, vy, vz);                        // client, e.g. randomDisplayTick
 * </pre>
 */
@SideOnly(Side.CLIENT)
public final class ModernParticles {
    private static final Map<String, Type> TYPES = new LinkedHashMap<>();
    private static boolean hooked;

    private ModernParticles() {}

    /** frames are texture names under assets/&lt;ns&gt;/textures/particle/ */
    public static synchronized Type type(String ns, String id, String... frames) {
        Type t = new Type(ns, frames);
        TYPES.put(ns + ":" + id, t);
        if (!hooked) { hooked = true; MinecraftForge.EVENT_BUS.register(new ModernParticles.Hook()); }
        return t;
    }

    public static Type get(String id) { return TYPES.get(id); }

    /**
     * 1.20 level.addParticle for any id: a registered mod type ("ns:id") or a 1.20 vanilla id, mapped to the
     * nearest 1.12 particle (campfire smokes and poof have no 1.12 counterpart).
     */
    public static void spawnAny(World w, String id, double x, double y, double z, double vx, double vy, double vz) {
        Type t = TYPES.get(id);
        if (t != null) { t.spawn(w, x, y, z, vx, vy, vz); return; }
        String n = id.startsWith("minecraft:") ? id.substring(10) : id;
        net.minecraft.util.EnumParticleTypes v;
        switch (n) {
            case "campfire_cosy_smoke": case "campfire_signal_smoke": case "large_smoke": v = net.minecraft.util.EnumParticleTypes.SMOKE_LARGE; break;
            case "smoke": v = net.minecraft.util.EnumParticleTypes.SMOKE_NORMAL; break;
            case "poof": case "cloud": v = n.equals("poof") ? net.minecraft.util.EnumParticleTypes.EXPLOSION_NORMAL : net.minecraft.util.EnumParticleTypes.CLOUD; break;
            case "soul_fire_flame": case "flame": v = net.minecraft.util.EnumParticleTypes.FLAME; break;
            case "dripping_water": v = net.minecraft.util.EnumParticleTypes.DRIP_WATER; break;
            case "dripping_lava": v = net.minecraft.util.EnumParticleTypes.DRIP_LAVA; break;
            case "white_ash": case "ash": case "mycelium": v = net.minecraft.util.EnumParticleTypes.TOWN_AURA; break;
            case "sculk_soul": case "soul": v = net.minecraft.util.EnumParticleTypes.SPELL_MOB; break;
            default:
                v = null;
                for (net.minecraft.util.EnumParticleTypes e : net.minecraft.util.EnumParticleTypes.values())
                    if (e.getParticleName().equalsIgnoreCase(n) || e.name().equalsIgnoreCase(n)) { v = e; break; }
        }
        if (v != null) w.spawnParticle(v, x, y, z, vx, vy, vz);
    }

    public static final class Type {
        final ResourceLocation[] frames;
        final TextureAtlasSprite[] sprites;
        float size = 0.2f, gravity, alpha = 1;
        int lifetime = 20, frameTicks = 0;
        boolean physics = false, cycle = true;

        Type(String ns, String[] names) {
            frames = new ResourceLocation[names.length];
            for (int i = 0; i < names.length; i++) frames[i] = new ResourceLocation(ns, "particle/" + names[i]);
            sprites = new TextureAtlasSprite[names.length];
        }

        /** 1.20 quadSize (half-size of the quad in blocks; 1.12 particleScale = quadSize * 10) */
        public Type size(float quadSize) { size = quadSize; return this; }
        public Type lifetime(int t) { lifetime = t; return this; }
        public Type gravity(float g) { gravity = g; return this; }
        public Type physics(boolean p) { physics = p; return this; }
        public Type alpha(float a) { alpha = a; return this; }
        /** frame index = age / ticks % frames (cycling); 0 = setSpriteFromAge (stretched over the lifetime) */
        public Type frameTicks(int t) { frameTicks = t; return this; }

        public void spawn(World w, double x, double y, double z, double vx, double vy, double vz) {
            if (sprites[0] == null) return;
            com.electrifiedded.archaiclib.modern.world.IRelayWorld.addParticle(w, new Sheet(this, w, x, y, z, vx, vy, vz));
        }
    }

    static final class Sheet extends Particle {
        final Type t;

        Sheet(Type t, World w, double x, double y, double z, double vx, double vy, double vz) {
            super(w, x, y, z);
            this.t = t;
            motionX = vx; motionY = vy; motionZ = vz;
            particleScale = t.size * 10f;
            particleMaxAge = t.lifetime;
            particleGravity = t.gravity;
            canCollide = t.physics;
            particleAlpha = t.alpha;
            setSize(0.1f, 0.1f);
            frame();
        }

        void frame() {
            int n = t.sprites.length, i = t.frameTicks > 0 ? particleAge / t.frameTicks % n : Math.min(n - 1, particleAge * n / Math.max(1, particleMaxAge));
            if (t.sprites[i] != null) setParticleTexture(t.sprites[i]);
        }

        @Override public int getFXLayer() { return 1; }

        @Override
        public void onUpdate() {
            prevPosX = posX; prevPosY = posY; prevPosZ = posZ;
            if (particleAge++ >= particleMaxAge) { setExpired(); return; }
            motionY -= 0.04 * particleGravity;
            move(motionX, motionY, motionZ);
            motionX *= 0.98; motionY *= 0.98; motionZ *= 0.98;
            if (onGround && t.physics) { motionX *= 0.7; motionZ *= 0.7; }
            frame();
        }
    }

    public static final class Hook {
        @SubscribeEvent
        public void stitch(TextureStitchEvent.Pre e) {
            if (!"textures".equals(e.getMap().getBasePath())) return;
            for (Type t : TYPES.values())
                for (int i = 0; i < t.frames.length; i++) t.sprites[i] = e.getMap().registerSprite(t.frames[i]);
        }
    }
}
