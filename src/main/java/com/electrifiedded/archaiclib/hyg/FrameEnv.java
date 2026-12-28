package com.electrifiedded.archaiclib.hyg;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;

/**
 * Per-frame environment shared by every vegetation renderer: camera, sun/moon light,
 * sky, weather, wind and fog. Captured once per render pass.
 */
public final class FrameEnv {

    private static final FloatBuffer MAT = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer FOG_COLOR = BufferUtils.createFloatBuffer(16);

    /** Wraps world coordinates for noise so float precision never degrades far from spawn. */
    public static final int WORLD_WRAP = 4096;

    // Camera: the view entity's interpolated feet position (what vanilla terrain is relative to)
    public static double camX, camY, camZ;
    // Eye and player positions relative to camX/Y/Z
    public static float eyeX, eyeY, eyeZ;
    public static float playerX, playerY, playerZ;

    public static float time;
    public static float pixelScale;

    public static float lightDirX, lightDirY, lightDirZ;
    public static float lightR, lightG, lightB;
    public static float skyR, skyG, skyB;
    public static float wetness;

    public static float windDirX, windDirZ, windStrength, gustSpeed;

    public static int fogMode;
    public static float fogStart, fogEnd, fogDensity;
    public static float fogR, fogG, fogB;

    private static long lastNanos = -1;
    private static double animTime;

    private FrameEnv() {}

    public static void capture(Minecraft mc, Entity view, float pt) {
        World world = mc.world;

        camX = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        camY = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        camZ = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;

        advanceTime(mc);

        // Eye position = inverse of the current modelview (rotation + bobbing + 3rd person offset)
        MAT.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MAT);
        float tx = MAT.get(12), ty = MAT.get(13), tz = MAT.get(14);
        eyeX = -(MAT.get(0) * tx + MAT.get(1) * ty + MAT.get(2) * tz);
        eyeY = -(MAT.get(4) * tx + MAT.get(5) * ty + MAT.get(6) * tz);
        eyeZ = -(MAT.get(8) * tx + MAT.get(9) * ty + MAT.get(10) * tz);

        MAT.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, MAT);
        float m11 = Math.max(MAT.get(5), 1e-3f);
        pixelScale = 2.0f / (m11 * Math.max(com.electrifiedded.archaiclib.haev.client.shader.Upscale.scaled(mc.displayHeight), 1));

        Entity player = mc.player != null ? mc.player : view;
        playerX = (float) (player.lastTickPosX + (player.posX - player.lastTickPosX) * pt - camX);
        playerY = (float) (player.lastTickPosY + (player.posY - player.lastTickPosY) * pt - camY);
        playerZ = (float) (player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * pt - camZ);

        captureLight(world, view, pt);
        captureWind(world, pt);
        captureFog();
    }

    private static void advanceTime(Minecraft mc) {
        long now = System.nanoTime();
        if (lastNanos >= 0 && !mc.isGamePaused()) {
            double dt = (now - lastNanos) / 1.0e9;
            animTime += Math.min(dt, 0.1);
            if (animTime > 28800.0) animTime -= 28800.0;
        }
        lastNanos = now;
        time = (float) animTime;
    }

    private static void captureLight(World world, Entity view, float pt) {
        // Vanilla sky: rotate(-90, Y) then rotate(angle*360, X) applied to (0,1,0)
        // → the sun travels east (+X) → overhead → west (-X).
        float ang = world.getCelestialAngle(pt) * 6.2831853f;
        float sx = -MathHelper.sin(ang);
        float sy = MathHelper.cos(ang);

        float rain = world.getRainStrength(pt);
        float thunder = world.getThunderStrength(pt);
        float weather = clamp01(1.0f - rain * 0.7f - thunder * 0.2f);

        float dayI = smoothstep(-0.04f, 0.14f, sy) * weather;
        float warm = 1.0f - smoothstep(0.02f, 0.5f, sy);
        float sunR = 1.0f, sunG = lerp(0.96f, 0.55f, warm), sunB = lerp(0.90f, 0.28f, warm);

        float moonI = smoothstep(-0.04f, 0.14f, -sy) * weather
                * (0.35f + 0.65f * world.getCurrentMoonPhaseFactor()) * 0.3f;

        boolean hasSky = world.provider.hasSkyLight();
        if (!hasSky) { dayI = 0f; moonI = 0f; }

        if (dayI >= moonI) {
            lightDirX = sx; lightDirY = sy; lightDirZ = 0f;
            lightR = sunR * dayI; lightG = sunG * dayI; lightB = sunB * dayI;
        } else {
            lightDirX = -sx; lightDirY = -sy; lightDirZ = 0f;
            lightR = 0.55f * moonI; lightG = 0.65f * moonI; lightB = 0.95f * moonI;
        }
        // Tilt the light slightly off the X-Y plane so blades facing north/south still get shading
        float len = (float) Math.sqrt(lightDirX * lightDirX + lightDirY * lightDirY + 0.04f);
        lightDirZ = 0.2f / len;
        lightDirX /= len;
        lightDirY /= len;

        Vec3d sky = world.getSkyColor(view, pt);
        skyR = (float) sky.x; skyG = (float) sky.y; skyB = (float) sky.z;

        wetness = hasSky ? rain : 0f;
    }

    private static void captureWind(World world, float pt) {
        GrassConfig.WindSettings cfg = GrassConfig.wind;
        float t = time;
        float angle = 0.6f + 0.45f * MathHelper.sin(t * 0.011f) + 0.2f * MathHelper.sin(t * 0.037f + 1.3f);
        windDirX = MathHelper.cos(angle);
        windDirZ = MathHelper.sin(angle);

        float s = cfg.strength * (0.85f + 0.15f * MathHelper.sin(t * 0.05f));
        if (cfg.weatherAffectsWind) {
            s *= 1.0f + world.getRainStrength(pt) * 0.7f + world.getThunderStrength(pt) * 0.9f;
        }
        windStrength = s;
        gustSpeed = cfg.gustSpeed * (1.0f + world.getThunderStrength(pt) * 0.8f);
    }

    private static void captureFog() {
        int mode = GL11.glGetInteger(GL11.GL_FOG_MODE);
        fogMode = mode == GL11.GL_EXP ? 1 : mode == GL11.GL_EXP2 ? 2 : 0;
        fogStart = GL11.glGetFloat(GL11.GL_FOG_START);
        fogEnd = GL11.glGetFloat(GL11.GL_FOG_END);
        fogDensity = GL11.glGetFloat(GL11.GL_FOG_DENSITY);
        FOG_COLOR.clear();
        GL11.glGetFloat(GL11.GL_FOG_COLOR, FOG_COLOR);
        fogR = FOG_COLOR.get(0); fogG = FOG_COLOR.get(1); fogB = FOG_COLOR.get(2);
    }

    /** Chunk block origin wrapped into [0, WORLD_WRAP). */
    public static float wrap(int blockCoord) {
        return Math.floorMod(blockCoord, WORLD_WRAP);
    }

    static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }
    static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    static float smoothstep(float e0, float e1, float x) {
        float t = clamp01((x - e0) / (e1 - e0));
        return t * t * (3f - 2f * t);
    }
}
