package com.electrifiedded.archaiclib.haev.client.explosion;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.client.shader.ShaderProgram;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.entity.Entity;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import static com.electrifiedded.archaiclib.haev.client.explosion.ExplosionFx.*;

/**
 * Streamed instances: one front-to-back sorted HDR batch of smoke, flame and debris (off-screen, half resolution when it covers
 * many pixels), resolved over the scene with bloom, then additive sparks.
 */
final class ExplosionRenderer {
    private static final int STRIDE = 16;
    private final FloatBuffer instances = BufferUtils.createFloatBuffer(CAPACITY * STRIDE);
    private final FloatBuffer modelView = BufferUtils.createFloatBuffer(16);
    private final FloatBuffer projection = BufferUtils.createFloatBuffer(16);
    private final IntBuffer viewport = BufferUtils.createIntBuffer(16);
    private final int[] order = new int[CAPACITY];
    private final float[] distances = new float[CAPACITY];
    private final float[] data = new float[CAPACITY * STRIDE];
    private final Program smoke = new Program("smoke", "particle");
    private final Program spark = new Program("spark", "particle");
    private final Program shock = new Program("shockwave", "screen");
    private final Program flash = new Program("flash", "screen");
    private final Program bake = new Program("bake", "screen");
    private final Program mask = new Program("opaque", "screen");
    private final Program resolve = new Program("resolve", "screen");
    private int accumulation, layers, maskFbo, coverageDepth, layerWidth, layerHeight;
    /** 1 = full, 2 = half resolution; switched with hysteresis on the estimated overdraw of the previous frame. */
    private int divisor = 1;
    private float overdraw;
    /** Baked tileable noise volume (see bake.fsh); replaces ~150 ALU hashes per fragment with a few filtered fetches. */
    private static final int NOISE_SIZE = 128;
    private int vao, vbo, color, depth, width, height;
    private final int[] volumes = new int[3];
    private final int[] previousVolumes = new int[3];
    private boolean listening, dirty = true, unsupported, baked;
    private double cameraX, cameraY, cameraZ;
    private float sunX, sunY, sunR, sunG, sunB, ambientR, ambientG, ambientB, fogDistance;

    private boolean depthCaptured;

    /** Called before vanilla clouds: they write depth with a larger far plane, which would occlude every particle. */
    void captureDepth() {
        if (unsupported || vao == 0) return;
        boolean active = false;
        for (Burst b : BURSTS) if (b.active) { active = true; break; }
        if (!active) return;
        viewport.clear();
        GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
        if (viewport.get(2) != width || viewport.get(3) != height) return;
        int oldActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int texture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        copy(depth);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture0);
        GL13.glActiveTexture(oldActive);
        depthCaptured = true;
    }

    void render(float partial) {
        boolean active = false;
        for (Burst b : BURSTS) if (b.active) { active = true; break; }
        // Compile and bake on world entry / resource reload, before the first burst.
        if ((!active && !dirty) || unsupported) return;
        Minecraft mc = Minecraft.getMinecraft();
        Entity camera = mc.getRenderViewEntity();
        if (camera == null) return;
        if (!GL.getCapabilities().OpenGL33) {
            unsupported = true;
            HaevModule.LOGGER.warn("[ExplosionFx] OpenGL 3.3 is required for instanced explosion effects");
            return;
        }
        if (!listening && mc.getResourceManager() instanceof IReloadableResourceManager manager) {
            listening = true;
            manager.registerReloadListener(resources -> dirty = true);
        }
        cameraX = camera.lastTickPosX + (camera.posX - camera.lastTickPosX) * partial;
        cameraY = camera.lastTickPosY + (camera.posY - camera.lastTickPosY) * partial;
        cameraZ = camera.lastTickPosZ + (camera.posZ - camera.lastTickPosZ) * partial;
        environment(mc, camera, partial);
        // Raw GL changes are scoped by the attribute stack; Minecraft's cached state stays untouched.
        int oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldVbo = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int oldActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int texture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        int texture1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        for (int i = 0; i < volumes.length; i++) {
            GL13.glActiveTexture(GL13.GL_TEXTURE2 + i);
            previousVolumes[i] = GL11.glGetInteger(GL12.GL_TEXTURE_BINDING_3D);
        }
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            if (dirty) {
                mask.load(); resolve.load();
                smoke.load(); spark.load(); shock.load(); flash.load(); bake.load(); dirty = false; baked = false;
            }
            if (!smoke.valid() || !spark.valid() || !shock.valid() || !flash.valid() || !bake.valid()
                    || !mask.valid() || !resolve.valid()) return;
            modelView.clear(); projection.clear(); viewport.clear();
            GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, modelView);
            GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, projection);
            GL11.glGetInteger(GL11.GL_VIEWPORT, viewport);
            ensure(viewport.get(2), viewport.get(3));
            if (!baked) bakeNoise();
            if (!active) return;
            for (int i = 0; i < volumes.length; i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE2 + i);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, volumes[i]);
            }
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            if (!depthCaptured) copy(depth);
            depthCaptured = false;
            GL11.glDisable(GL11.GL_ALPHA_TEST); GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_LIGHTING); GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDepthMask(false);
            GL14.glBlendEquation(GL14.GL_FUNC_ADD);
            GL13.glActiveTexture(GL13.GL_TEXTURE1); GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
            GL11.glDisable(GL11.GL_BLEND);
            // Refraction, fireball light and cloud shadow act on the scene behind the cloud, so they run first.
            // Each shell samples a fresh snapshot, never the texture currently being rendered into.
            for (Burst b : BURSTS) if (b.active) {
                float age = Math.max(0, b.age - STEP + partial * STEP);
                float heat = (float) Math.exp(-age / (b.nuclear ? 9 : .7f));
                float shade = shade(b, age);
                if (age < b.radius * 4 / FRONT_SPEED + .2f || heat > .02f || shade > .01f) {
                    GL13.glActiveTexture(GL13.GL_TEXTURE0); copy(color);
                    shock.bind(); common(shock);
                    shock.set1i("scene", 0);
                    shock.set3f("center", (float) (b.x - cameraX), (float) (b.y - cameraY), (float) (b.z - cameraZ));
                    shock.set1f("waveRadius", Math.max(.01f, age * FRONT_SPEED));
                    shock.set1f("strength", .018f * (float) Math.exp(-age * FRONT_SPEED / (b.radius * 2)));
                    shock.set3f("lightPosition", (float) (b.previousPlumeX + (b.plumeX - b.previousPlumeX) * partial - cameraX),
                            (float) (b.previousPlumeY + (b.plumeY - b.previousPlumeY) * partial - cameraY),
                            (float) (b.previousPlumeZ + (b.plumeZ - b.previousPlumeZ) * partial - cameraZ));
                    shock.set1f("lightRadius", b.plumeRadius);
                    shock.set1f("heatStrength", heat * .004f);
                    shock.set1f("age", age);
                    shock.set1f("glow", glow(b, age));
                    double top = b.nuclear ? 0 : b.rise * .15;
                    shock.set3f("cloudCenter", (float) (b.plumeX - cameraX), (float) (b.plumeY + top - cameraY), (float) (b.plumeZ - cameraZ));
                    shock.set3f("cloudShape", Math.max(1, b.plumeRadius), Math.max(1, b.nuclear ? b.tube * .8f : b.plumeRadius), shade);
                    shock.set3f("sunDirection", sunX, sunY, 0);
                    shock.set3f("ambientColor", ambientR + sunR * .4f, ambientG + sunG * .4f, ambientB + sunB * .4f);
                    GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 3, 1);
                }
            }
            GL11.glEnable(GL11.GL_BLEND);
            if (activeCounts[0] > 0 && !drawCloud(partial)) return;
            int sparks = gather(1);
            if (sparks > 0) {
                upload(spark, sparks, 1, partial);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
                GL31.glDrawArraysInstanced(GL11.GL_TRIANGLE_STRIP, 0, 4, sparks);
            }
            float exposure = 0, glow = 0;
            Burst brightest = null;
            for (Burst b : BURSTS) if (b.active) {
                float age = Math.max(0, b.age - STEP + partial * STEP);
                float duration = b.nuclear ? 2.8f : .22f;
                double dx = b.x - cameraX, dy = b.y - cameraY, dz = b.z - cameraZ;
                double distanceSq = Math.max(1, dx * dx + dy * dy + dz * dz);
                float attenuation = (float) Math.min(1, b.radius * b.radius * (b.nuclear ? 20 : 2) / distanceSq);
                exposure = Math.max(exposure, (float) Math.exp(-age / (duration * .28f)) * attenuation * (b.nuclear ? 1 : .45f));
                float g = glow(b, age) * (float) Math.min(1, b.radius * b.radius * 40 / distanceSq);
                if (g > glow) { glow = g; brightest = b; }
            }
            if (exposure > .001f || glow > .001f) {
                flash.bind(); common(flash);
                flash.set1f("exposure", exposure);
                flash.set1f("glow", Math.min(1.5f, glow));
                if (brightest != null) {
                    flash.set3f("center", (float) (brightest.previousPlumeX + (brightest.plumeX - brightest.previousPlumeX) * partial - cameraX),
                            (float) (brightest.previousPlumeY + (brightest.plumeY - brightest.previousPlumeY) * partial - cameraY),
                            (float) (brightest.previousPlumeZ + (brightest.plumeZ - brightest.previousPlumeZ) * partial - cameraZ));
                    flash.set1f("lightRadius", Math.max(1, brightest.nuclear ? brightest.fireRadius : brightest.plumeRadius));
                }
                GL13.glActiveTexture(GL13.GL_TEXTURE1); GL11.glBindTexture(GL11.GL_TEXTURE_2D, depth);
                GL11.glEnable(GL11.GL_BLEND); GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
                GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 3, 1);
            }
        } finally {
            OpenGlHelper.glUseProgram(oldProgram);
            GL30.glBindVertexArray(oldVao); GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, oldVbo);
            GL11.glPopAttrib();
            for (int i = 0; i < volumes.length; i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE2 + i);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousVolumes[i]);
            }
            GL13.glActiveTexture(GL13.GL_TEXTURE1); GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture1);
            GL13.glActiveTexture(GL13.GL_TEXTURE0); GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture0);
            GL13.glActiveTexture(oldActive);
        }
    }

    /** Fireball luminance that drives terrain lighting and the lens glow; it outlives the white veil. */
    private static float glow(Burst b, float age) {
        return b.nuclear ? b.heat * b.heat * b.heat * 1.2f + (float) Math.exp(-age / .6f) : (float) Math.exp(-age / .45f) * 1.1f;
    }

    /** Darkness of the cloud's shadow on the ground; none at night or once the smoke has thinned out. */
    private float shade(Burst b, float age) {
        float life = Math.min(1, age / b.duration), day = Math.min(1, sunG) * smoothstep(.05f, .25f, sunY);
        return .42f * day * smoothstep(0, .12f, life) * (1 - smoothstep(.45f, .95f, life));
    }

    /** Sun direction/colour and sky ambient from the world, so the cloud matches time of day and weather. */
    private void environment(Minecraft mc, Entity camera, float partial) {
        double angle = mc.world.getCelestialAngle(partial) * Math.PI * 2;
        sunX = (float) -Math.sin(angle); sunY = (float) Math.cos(angle);
        float elevation = Math.max(0, sunY);
        float day = smoothstep(-.08f, .18f, sunY) * (1 - mc.world.getRainStrength(partial) * .65f)
                * (1 - mc.world.getThunderStrength(partial) * .3f);
        float golden = 1 - smoothstep(.02f, .4f, elevation);
        sunR = day * 1.25f; sunG = day * (1.12f - .45f * golden); sunB = day * (1.0f - .7f * golden);
        net.minecraft.util.math.Vec3d sky = mc.world.getSkyColor(camera, partial);
        float night = .06f;
        // Sky light also bounces off the ground and the cloud itself: pull the pure sky blue half-way to grey.
        float grey = (float) (sky.x + sky.y + sky.z) / 3;
        ambientR = night + ((float) sky.x + grey) * .36f; ambientG = night + ((float) sky.y + grey) * .36f;
        ambientB = night * 1.4f + ((float) sky.z + grey) * .36f;
        fogDistance = mc.gameSettings.renderDistanceChunks * 16 * 1.6f;
    }

    private static float smoothstep(float a, float b, float x) {
        x = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return x * x * (3 - 2 * x);
    }

    private void common(Program p) {
        GL20.glUniformMatrix4(p.uniform("view"), false, modelView);
        GL20.glUniformMatrix4(p.uniform("projection"), false, projection);
        p.set1i("sceneDepth", 1);
        p.set1i("noiseVolume", 2);
        p.set1i("billowVolume", 3);
        p.set1i("detailVolume", 4);
        p.set4f("viewport", viewport.get(0), viewport.get(1), width, height);
    }

    // Both targets share a private depth buffer. Never sample the current draw attachment.
    private boolean prepareLayers() {
        int w = Math.max(1, (width + divisor - 1) / divisor), h = Math.max(1, (height + divisor - 1) / divisor);
        if (layerWidth == w && layerHeight == h) return true;
        int old = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int oldRb = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
        try {
            if (layers == 0) {
                layers = GL30.glGenFramebuffers(); maskFbo = GL30.glGenFramebuffers();
                accumulation = GL11.glGenTextures(); coverageDepth = GL30.glGenRenderbuffers();
            }
            allocate(accumulation, w, h, GL30.GL_RGBA16F, GL11.GL_RGBA, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 7);
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, coverageDepth);
            GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL14.GL_DEPTH_COMPONENT24, w, h);
            int target = GL30.GL_DRAW_FRAMEBUFFER;
            GL30.glBindFramebuffer(target, layers);
            GL30.glFramebufferTexture2D(target, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, accumulation, 0);
            GL30.glFramebufferRenderbuffer(target, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, coverageDepth);
            if (GL30.glCheckFramebufferStatus(target) != GL30.GL_FRAMEBUFFER_COMPLETE) return false;
            GL30.glBindFramebuffer(target, maskFbo);
            GL11.glDrawBuffer(GL11.GL_NONE);
            GL30.glFramebufferRenderbuffer(target, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, coverageDepth);
            if (GL30.glCheckFramebufferStatus(target) != GL30.GL_FRAMEBUFFER_COMPLETE) return false;
            layerWidth = w; layerHeight = h;
            return true;
        } finally {
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, oldRb);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, old);
        }
    }

    // RGB holds premultiplied radiance. Alpha holds remaining transmission.
    private boolean drawCloud(float partial) {
        int count = gather(0);
        if (count == 0) return true;
        // overdraw = full-resolution layers averaged over the screen. A close or huge cloud is smooth: half resolution is enough.
        divisor = overdraw > (divisor == 2 ? 3 : 5) ? 2 : 1;
        if (!prepareLayers()) {
            unsupported = true;
            HaevModule.LOGGER.warn("[ExplosionFx] Half-float framebuffer is unavailable, explosion effects are off");
            return false;
        }
        sort(count);
        int old = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        float hottest = 0;
        for (Burst b : BURSTS) if (b.active) hottest = Math.max(hottest, b.heat);
        boolean bloom = hottest > .01f;
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, accumulation);
        try {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, layers);
            GL11.glViewport(0, 0, layerWidth, layerHeight);
            GL11.glColorMask(true, true, true, true);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glEnable(GL11.GL_DEPTH_TEST); GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(true); GL11.glClearDepth(1);
            GL11.glClearColor(0, 0, 0, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            GL11.glDepthMask(false);
            upload(smoke, count, 0, partial);
            smoke.set4f("viewport", 0, 0, layerWidth, layerHeight);
            GL14.glBlendFuncSeparate(GL11.GL_DST_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE_MINUS_SRC_ALPHA);
            for (int first = 0; first < count; first += BATCH) {
                if (first > 0) { sealOpaquePixels(); smoke.bind(); }
                offsetInstances(first);
                GL31.glDrawArraysInstanced(GL11.GL_TRIANGLE_STRIP, 0, 4, Math.min(BATCH, count - first));
            }
            // Reading a texture attached to the bound draw buffer is only defined after switching away.
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, old);
            if (bloom) GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, old);
            GL11.glViewport(viewport.get(0), viewport.get(1), width, height);
            GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDepthMask(false);
            offsetInstances(0);
        }
        resolve.bind(); common(resolve); resolve.set1i("scene", 0);
        resolve.set1f("glow", bloom ? Math.min(1, hottest * 4) : 0);
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_SRC_ALPHA);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        return true;
    }

    private static final int BATCH = 400;

    private void sealOpaquePixels() {
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, maskFbo);
        mask.bind(); mask.set1i("scene", 0);
        GL11.glDepthMask(true);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        GL11.glDepthMask(false);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, layers);
    }

    private void offsetInstances(int first) {
        for (int i = 0; i < 4; i++) GL20.glVertexAttribPointer(i, 4, GL11.GL_FLOAT, false,
                STRIDE * Float.BYTES, ((long) first * STRIDE + i * 4) * Float.BYTES);
    }

    /** Visible particles of a material into order/distances; returns their number. */
    private int gather(int material) {
        int count = 0;
        double area = 0;
        float mx = modelView.get(2), my = modelView.get(6), mz = modelView.get(10), mw = modelView.get(14);
        for (int j = 0; j < activeCounts[material]; j++) {
            int i = activeIds[material][j];
            Particle p = PARTICLES[i];
            Burst b = BURSTS[p.owner];
            float age = b.age - p.delay;
            if (age < 0 || age > p.life || p.fade <= 0) continue;
            double dx = p.x - cameraX, dy = p.y - cameraY, dz = p.z - cameraZ;
            double distance = dx * dx + dy * dy + dz * dz;
            // Stable subsampling avoids temporal fizzing when the camera moves; larger survivors preserve opacity.
            int lod = distance > b.radius * b.radius * 36.0 ? 4 : distance > b.radius * b.radius * 9.0 ? 2 : 1;
            if ((i % lod) != 0) continue;
            double pixels = p.baseSize * height;
            if (pixels * pixels < distance * (material == 1 ? .0064 : .0625)) continue;
            if (mx * dx + my * dy + mz * dz + mw > p.baseSize * 4) continue;
            // Rough screen share of the puff (growth ~2x, fov 70), capped at the full screen.
            area += Math.min(1, 4 * pixels * pixels / Math.max(distance, 1e-3) / ((double) width * height));
            distances[i] = (float) distance; order[count++] = i;
        }
        if (material == 0) overdraw = (float) area;
        return count;
    }

    private void upload(Program shader, int count, int material, float partial) {
        instances.clear();
        for (int n = 0; n < count; n++) {
            Particle p = PARTICLES[order[n]];
            Burst b = BURSTS[p.owner];
            float age = Math.max(0, b.age - STEP + partial * STEP - p.delay), life = age / p.life;
            float heat = p.temperature;
            float red = .36f, green = .34f, blue = .32f;
            if (p.kind == DUST || p.kind == SHOCK_DUST) { red = .44f; green = .38f; blue = .30f; }
            else if (p.kind == EJECTA && b.water) { red = .82f; green = .88f; blue = .95f; }
            else if (p.kind == EJECTA) { red = .27f; green = .215f; blue = .16f; }
            else if (p.kind == DEBRIS) { red = .16f; green = .14f; blue = .11f; }
            else if (p.kind == WILSON) { red = .95f; green = .98f; blue = 1; }
            else if (b.nuclear && p.kind == STEM) { red = .50f; green = .44f; blue = .37f; }
            else if (b.nuclear && p.kind == CAP) {
                // Nitrogen oxides tint the young cloud reddish-brown; condensation whitens it as it cools and rises.
                float u = Math.min(1, age / (b.riseTime * 2.2f));
                red = .52f + .30f * u; green = .30f + .48f * u; blue = .20f + .55f * u;
            } else {
                // Fresh detonation products are nearly black with soot and grey out as they mix with air.
                float mixed = Math.min(1, age / (b.scale * 5));
                red *= .42f + .85f * mixed; green *= .40f + .87f * mixed; blue *= .39f + .90f * mixed;
            }
            float remaining = Math.max(0, 1 - life);
            float alpha = Math.min(1, age * (p.kind == WILSON ? 5 : 20)) * (.46f * remaining + .54f * (float) Math.sqrt(remaining)) * p.fade;
            alpha *= switch (p.kind) {
                case FIRE -> Math.min(1, heat * 3.2f) * .85f;
                case SPARK, DEBRIS -> 1;
                case WILSON -> .22f;
                case CAP -> .55f;
                case SMOKE -> .62f;
                case STEM -> .45f;
                case EJECTA -> .75f - .35f * p.c;
                case DUST -> b.nuclear ? .30f : .26f;
                default -> .20f;
            };
            // Gas puffs grow with the cloud itself (scale-free), not with absolute seconds.
            float growth = switch (p.kind) {
                case SPARK, DEBRIS -> 1;
                case DUST, SHOCK_DUST -> b.nuclear ? 1 + (float) Math.sqrt(age) * .15f : .5f + 1.1f * (float) Math.sqrt(age / b.scale);
                case FIRE, SMOKE, STEM, CAP, EJECTA -> b.nuclear ? 1 + .45f * (float) Math.sqrt(Math.min(4, age / b.riseTime))
                        : .45f + .55f * Math.min(1, age / (.12f * b.scale)) + (p.kind == FIRE ? .3f : .5f) * (float) Math.sqrt(age / b.scale);
                default -> 1 + .45f * (float) Math.sqrt(Math.min(4, age / b.riseTime));
            };
            float distance = distances[order[n]];
            int lod = distance > b.radius * b.radius * 36.0 ? 4 : distance > b.radius * b.radius * 9.0 ? 2 : 1;
            float size = p.baseSize * growth * (float) Math.sqrt(lod);
            if (material == 0 && p.kind != DEBRIS) {
                // A puff wrapping the camera is a full-screen quad with no shape: thin it out as the camera enters it.
                float near = (float) Math.sqrt(distance) / size;
                alpha *= smoothstep(.25f, 1.6f, near);
            }
            int o = n * STRIDE;
            data[o] = (float) (p.px + (p.x - p.px) * partial - cameraX);
            data[o + 1] = (float) (p.py + (p.y - p.py) * partial - cameraY);
            data[o + 2] = (float) (p.pz + (p.z - p.pz) * partial - cameraZ);
            data[o + 3] = size;
            data[o + 4] = red; data[o + 5] = green; data[o + 6] = blue; data[o + 7] = alpha;
            data[o + 8] = heat; data[o + 9] = p.noise; data[o + 10] = p.a; data[o + 11] = age;
            boolean moving = material == 1 && age > 0;
            data[o + 12] = material == 0 ? p.nx : moving ? (float) ((p.x - p.px) / STEP) : 0;
            data[o + 13] = material == 0 ? p.ny : moving ? (float) ((p.y - p.py) / STEP) : 0;
            data[o + 14] = material == 0 ? p.nz : moving ? (float) ((p.z - p.pz) / STEP) : 0;
            data[o + 15] = p.kind;
        }
        instances.put(data, 0, count * STRIDE);
        instances.flip();
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, instances, GL15.GL_STREAM_DRAW);
        shader.bind(); common(shader);
        if (material == 1) return;
        shader.set3f("sunDirection", sunX, sunY, 0);
        shader.set3f("sunColor", sunR, sunG, sunB);
        shader.set3f("ambientColor", ambientR, ambientG, ambientB);
        shader.set1f("fogDistance", fogDistance);
        Burst light = null;
        double best = Double.MAX_VALUE;
        for (Burst b : BURSTS) if (b.active && (b.nuclear ? b.heat > .01f : b.age < 25)) {
            double dx = b.plumeX - cameraX, dz = b.plumeZ - cameraZ;
            double score = (dx * dx + dz * dz + 1) / (b.radius * b.radius)
                    / (b.nuclear ? Math.max(1e-3, b.heat) : Math.exp(-b.age / .7));
            if (score < best) { best = score; light = b; }
        }
        shader.set3f("lightColor", 0, 0, 0);
        if (light != null) {
            shader.set3f("lightPosition", (float) (light.previousPlumeX + (light.plumeX - light.previousPlumeX) * partial - cameraX),
                    (float) (light.previousPlumeY + (light.plumeY - light.previousPlumeY) * partial - cameraY),
                    (float) (light.previousPlumeZ + (light.plumeZ - light.previousPlumeZ) * partial - cameraZ));
            float power = light.nuclear ? light.heat : (float) Math.exp(-light.age / .5);
            shader.set3f("lightColor", power * 2.0f, power * .85f, power * .26f);
            shader.set1f("lightRadius", light.plumeRadius * 2);
        }
    }

    private final int[] scratch = new int[CAPACITY], bins = new int[2 * 2048];

    /** Nearest first. Bits of a nonnegative float keep its order; the top 22 give 0.01 % precision in two radix passes. */
    private void sort(int count) {
        java.util.Arrays.fill(bins, 0);
        for (int i = 0; i < count; i++) {
            int key = Float.floatToRawIntBits(distances[order[i]]) >>> 9;
            bins[key & 2047]++; bins[2048 + (key >>> 11)]++;
        }
        for (int i = 0, low = 0, high = 0; i < 2048; i++) {
            int a = bins[i], b = bins[2048 + i];
            bins[i] = low; bins[2048 + i] = high; low += a; high += b;
        }
        for (int i = 0; i < count; i++)
            scratch[bins[(Float.floatToRawIntBits(distances[order[i]]) >>> 9) & 2047]++] = order[i];
        for (int i = 0; i < count; i++)
            order[bins[2048 + (Float.floatToRawIntBits(distances[scratch[i]]) >>> 20)]++] = scratch[i];
    }

    private void ensure(int w, int h) {
        if (vao == 0) {
            vao = GL30.glGenVertexArrays(); vbo = GL15.glGenBuffers();
            GL30.glBindVertexArray(vao); GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            // Storage exists before any draw, so full-screen passes never source an unallocated buffer.
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, (long) CAPACITY * STRIDE * Float.BYTES, GL15.GL_STREAM_DRAW);
            for (int i = 0; i < 4; i++) {
                GL20.glEnableVertexAttribArray(i);
                GL20.glVertexAttribPointer(i, 4, GL11.GL_FLOAT, false, STRIDE * Float.BYTES, (long) i * 4 * Float.BYTES);
                GL33.glVertexAttribDivisor(i, 1);
            }
            color = GL11.glGenTextures(); depth = GL11.glGenTextures();
        }
        if (width == w && height == h) return;
        width = w; height = h;
        allocate(color, w, h, GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_LINEAR);
        allocate(depth, w, h, GL14.GL_DEPTH_COMPONENT24, GL11.GL_DEPTH_COMPONENT, GL11.GL_NEAREST);
    }

    /** Same 16-bit channels, grouped by access pattern to reduce 3D filtering bandwidth. */
    private void bakeNoise() {
        int oldDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int oldRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        for (int i = 0; i < volumes.length; i++) {
            if (volumes[i] != 0) continue;
            volumes[i] = GL11.glGenTextures();
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, volumes[i]);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL11.GL_REPEAT);
            GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, i == 0 ? GL30.GL_RG16 : GL30.GL_R16,
                    NOISE_SIZE, NOISE_SIZE, NOISE_SIZE, 0, i == 0 ? GL30.GL_RG : GL11.GL_RED,
                    GL11.GL_UNSIGNED_SHORT, (ByteBuffer) null);
        }
        int fbo = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GL20.glDrawBuffers(org.lwjgl.BufferUtils.createIntBuffer(3).put(GL30.GL_COLOR_ATTACHMENT0)
                .put(GL30.GL_COLOR_ATTACHMENT1).put(GL30.GL_COLOR_ATTACHMENT2).flip());
        GL11.glDisable(GL11.GL_BLEND); GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_ALPHA_TEST); GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glColorMask(true, true, true, true);
        GL11.glViewport(0, 0, NOISE_SIZE, NOISE_SIZE);
        GL30.glBindVertexArray(vao);
        bake.bind();
        bake.set4f("viewport", 0, 0, NOISE_SIZE, NOISE_SIZE);
        for (int z = 0; z < NOISE_SIZE; z++) {
            for (int i = 0; i < volumes.length; i++)
                GL30.glFramebufferTextureLayer(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + i, volumes[i], 0, z);
            bake.set1f("layer", z);
            GL31.glDrawArraysInstanced(GL11.GL_TRIANGLES, 0, 3, 1);
        }
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, oldDraw);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
        GL30.glDeleteFramebuffers(fbo);
        // Mipmaps keep distant, small puffs from shimmering; trilinear filtering is effectively free.
        for (int volume : volumes) {
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, volume);
            GL30.glGenerateMipmap(GL12.GL_TEXTURE_3D);
        }
        GL11.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
        GL11.glDepthMask(true);
        baked = true;
    }

    private void allocate(int texture, int w, int h, int internal, int format, int filter) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internal, w, h, 0, format,
                format == GL11.GL_DEPTH_COMPONENT ? GL11.GL_FLOAT : GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
    }

    private void copy(int texture) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, viewport.get(0), viewport.get(1), width, height);
    }

    /** Keep primitive locations locally: ShaderProgram's capturing cache lambda is avoided in the frame path. */
    private static final class Program {
        private static final String[] NAMES = {"view", "projection", "sceneDepth", "viewport", "lightPosition",
                "lightColor", "lightRadius", "cloudCenter", "cloudShape", "scene", "center", "waveRadius", "strength", "exposure", "heatStrength", "age",
                "glow", "sunDirection", "sunColor", "ambientColor", "fogDistance", "noiseVolume", "billowVolume", "detailVolume", "layer"};
        private final ShaderProgram shader;
        private final int[] locations = new int[NAMES.length];

        Program(String fragment, String vertex) {
            shader = new ShaderProgram("explosion/" + fragment, "explosion/" + vertex, "explosion/" + fragment, "");
        }

        void load() {
            shader.load();
            if (shader.valid()) for (int i = 0; i < NAMES.length; i++) locations[i] = shader.uniform(NAMES[i]);
        }

        boolean valid() { return shader.valid(); }
        void bind() { shader.bind(); }
        int uniform(String name) {
            for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(name)) return locations[i];
            throw new IllegalArgumentException(name);
        }
        void set1i(String name, int value) { GL20.glUniform1i(uniform(name), value); }
        void set1f(String name, float value) { GL20.glUniform1f(uniform(name), value); }
        void set3f(String name, float x, float y, float z) { GL20.glUniform3f(uniform(name), x, y, z); }
        void set4f(String name, float x, float y, float z, float w) { GL20.glUniform4f(uniform(name), x, y, z, w); }
    }
}
