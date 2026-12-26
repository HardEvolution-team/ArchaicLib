package com.electrifiedded.archaiclib.compat;

import net.minecraftforge.fml.common.Loader;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Soft hooks into Exterminatus' shader pipeline (com.exterminatus.api.ShaderPipeline). With a shader pack
 * (Illuminatus) active, geometry drawn between beginStage/endStage is routed to that stage's program, so
 * modern "eyes"/emissive layers (1.20 RenderType.eyes) glow like enderman/spider eyes in the pack.
 * Without Exterminatus every call is a no-op.
 */
public final class ExterminatusCompat {
    public static final int STAGE_ENTITIES = 13;
    public static final int STAGE_BLOCK_ENTITIES = 14;
    public static final int STAGE_EYES = 22;
    public static final int STAGE_ENTITIES_GLOWING = 24;

    private static boolean init;
    private static MethodHandle begin, end, active, farTexture, farNear, farFar;

    private ExterminatusCompat() {}

    private static void init() {
        if (init) return;
        init = true;
        if (!Loader.isModLoaded("exterminatus")) return;
        try {
            Class<?> c = Class.forName("com.exterminatus.api.ShaderPipeline");
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            begin = l.findStatic(c, "beginStage", MethodType.methodType(void.class, int.class));
            end = l.findStatic(c, "endStage", MethodType.methodType(void.class, int.class));
            active = l.findStatic(c, "active", MethodType.methodType(boolean.class));
        } catch (Throwable t) {
            com.electrifiedded.archaiclib.ExampleMod.LOGGER.warn("ExterminatusCompat: ShaderPipeline API not found ({})", t.toString());
            begin = end = active = null;
        }
        try {
            Class<?> c = Class.forName("com.exterminatus.api.FarDepth");
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            farNear = l.findStatic(c, "near", MethodType.methodType(float.class));
            farFar = l.findStatic(c, "far", MethodType.methodType(float.class));
            farTexture = l.findStatic(c, "texture", MethodType.methodType(int.class));
        } catch (Throwable t) { // an Exterminatus without far terrain
            farTexture = null;
        }
    }

    public static boolean present() { init(); return begin != null; }

    /** a shader pack is currently driving the pipeline */
    public static boolean shadersActive() {
        init();
        if (active == null) return false;
        try { return (boolean) active.invokeExact(); } catch (Throwable t) { return false; }
    }

    /** Depth texture of the far terrain drawn this frame (Hydra Dominatus LODs), 0 if there is none. */
    public static int farDepthTexture() {
        init();
        if (farTexture == null) return 0;
        try { return (int) farTexture.invokeExact(); } catch (Throwable t) { return 0; }
    }

    /** Near and far plane of {@link #farDepthTexture()}. */
    public static float[] farPlanes() {
        try { return new float[]{(float) farNear.invokeExact(), (float) farFar.invokeExact()}; }
        catch (Throwable t) { return new float[]{16, 1000}; }
    }

    public static void beginStage(int stage) {
        init();
        if (begin == null) return;
        try { begin.invokeExact(stage); } catch (Throwable ignored) {}
    }

    public static void endStage(int stage) {
        init();
        if (end == null) return;
        try { end.invokeExact(stage); } catch (Throwable ignored) {}
    }
}
