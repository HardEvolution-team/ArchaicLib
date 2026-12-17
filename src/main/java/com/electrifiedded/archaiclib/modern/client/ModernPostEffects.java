package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.EntityRenderer;
import com.electrifiedded.archaiclib.ExampleMod;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.ShaderGroup;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * MCreator client camera tricks: GameRenderer.loadEffect / shutdownEffect of a post shader while a condition holds
 * ({@link #shaderWhile}; 1.12 ships the same post shaders: deconverge, phosphor, blobs, wobble ...), and the
 * ComputeFov "setFOV" override ({@link #fovWhile}). A shader the player chose (spectator mob view) is not replaced.
 */
@SideOnly(Side.CLIENT)
public final class ModernPostEffects {
    private static final List<Shader> SHADERS = new ArrayList<>();
    private static final List<Fov> FOVS = new ArrayList<>();
    private static final Random RND = new Random();
    private static boolean hooked;
    private static Shader active;
    /** built once per shader and swapped in and out: loadShader on every scare recompiled it (a frame hitch each time) */
    private static final java.util.Map<ResourceLocation, ShaderGroup> CACHE = new java.util.HashMap<>();
    private static final java.util.Map<ShaderGroup, long[]> SIZE = new java.util.IdentityHashMap<>();
    private static ShaderGroup attached;
    private static java.lang.reflect.Field fGroup, fUse;

    private ModernPostEffects() {}

    /** "minecraft:shaders/post/deconverge.json" style id */
    public static synchronized void shaderWhile(ResourceLocation shader, Predicate<EntityPlayerSP> when) {
        SHADERS.add(new Shader(shader, when));
        hook();
    }

    /** replaces the field of view (degrees) while the condition holds */
    public static synchronized void fovWhile(Predicate<EntityPlayerSP> when, ToDoubleFunction<EntityPlayerSP> fov) {
        FOVS.add(new Fov(when, fov));
        hook();
    }

    /** MCreator Mth.nextDouble(a, b) for fov jitters */
    public static double jitter(double a, double b) { return a + RND.nextDouble() * (b - a); }

    private static void hook() { if (!hooked) { hooked = true; MinecraftForge.EVENT_BUS.register(new ModernPostEffects.Hook()); } }

    private static final class Shader {
        final ResourceLocation id; final Predicate<EntityPlayerSP> when;
        Shader(ResourceLocation i, Predicate<EntityPlayerSP> w) { id = i; when = w; }
    }

    private static final class Fov {
        final Predicate<EntityPlayerSP> when; final ToDoubleFunction<EntityPlayerSP> fov;
        Fov(Predicate<EntityPlayerSP> w, ToDoubleFunction<EntityPlayerSP> f) { when = w; fov = f; }
    }

    private static boolean reflect() {
        if (fGroup != null) return true;
        try {
            fGroup = ObfuscationReflectionHelper.findField(EntityRenderer.class, "field_147707_d");
            fUse = ObfuscationReflectionHelper.findField(EntityRenderer.class, "field_175083_ad");
            return true;
        } catch (RuntimeException ex) { return false; }
    }

    private static void set(EntityRenderer r, ShaderGroup g) {
        try { fGroup.set(r, g); if (g != null) fUse.setBoolean(r, true); } catch (IllegalAccessException ignored) {}
    }

    private static void attach(Minecraft mc, EntityRenderer r, ResourceLocation id) {
        if (!OpenGlHelper.shadersSupported) return;
        if (!reflect()) { r.loadShader(id); return; }
        ShaderGroup g = CACHE.get(id);
        if (g == null) {
            try { g = new ShaderGroup(mc.getTextureManager(), mc.getResourceManager(), mc.getFramebuffer(), id); }
            catch (Exception ex) { ExampleMod.LOGGER.warn("ModernPostEffects: cannot load {} ({})", id, ex.toString()); return; }
            CACHE.put(id, g);
        }
        fitSize(mc, g);
        set(r, g);
        attached = g;
    }

    /** takes our group out without deleting it (stopUseShader would free it) */
    private static void detach(EntityRenderer r) {
        if (attached == null) return;
        if (r != null && r.getShaderGroup() == attached) set(r, null);
        attached = null;
    }

    private static void fitSize(Minecraft mc, ShaderGroup g) {
        long[] sz = SIZE.computeIfAbsent(g, k -> new long[]{-1, -1});
        if (sz[0] != mc.displayWidth || sz[1] != mc.displayHeight) {
            g.createBindFramebuffers(mc.displayWidth, mc.displayHeight);
            sz[0] = mc.displayWidth; sz[1] = mc.displayHeight;
        }
    }

    public static final class Hook {
        @SubscribeEvent
        public void tick(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getMinecraft();
            EntityRenderer r = mc.entityRenderer;
            EntityPlayerSP p = mc.player;
            if (p == null || r == null) { detach(r); active = null; return; }
            // vanilla replaced or deleted our group (F4, spectator view, resource reload): it is gone, forget it
            if (attached != null && r.getShaderGroup() != attached) { CACHE.values().remove(attached); SIZE.remove(attached); attached = null; }
            Shader want = null;
            for (Shader s : SHADERS) if (s.when.test(p)) { want = s; break; }
            if (want == null) { detach(r); active = null; return; }
            active = want;
            if (attached != null && attached == CACHE.get(want.id)) { fitSize(mc, attached); return; }
            if (attached == null && r.getShaderGroup() != null) return; // the player's own shader stays
            detach(r);
            attach(mc, r, want.id);
        }

        @SubscribeEvent
        public void fov(EntityViewRenderEvent.FOVModifier e) {
            EntityPlayerSP p = Minecraft.getMinecraft().player;
            if (p == null) return;
            for (Fov f : FOVS) if (f.when.test(p)) { e.setFOV((float) f.fov.applyAsDouble(p)); return; }
        }
    }
}
