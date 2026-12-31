package com.electrifiedded.archaiclib.haev.client.shader;

import com.electrifiedded.archaiclib.ExampleMod;
import com.electrifiedded.archaiclib.compat.ExterminatusCompat;
import com.electrifiedded.archaiclib.haev.client.config.WorldShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import net.minecraftforge.fml.common.Loader;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL43;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

import static org.lwjgl.opengl.GL11.*;

/**
 * Lets the upscalers and the frame generation of Illuminatus work with {@link HorrorPass}. Illuminatus offers them only
 * with a shader pack of its own; what they need is just colour, depth and the camera of a jittered, smaller frame. So
 * while Horror is on and an upscaler is chosen, the world is drawn into a small target of ours, which Exterminatus takes
 * for the main one (see ExterminatusPipelineMixin), and Illuminatus brings the lit result to the size of the screen.
 * Settings stay where they are, on the Illuminatus page, and stay locked while no shaders are on.
 */
public final class Upscale {
    private static final float HAND = .125f;                            // part of the depth range the hand is squeezed into, as in Illuminatus
    private static final int DEPTH = GL30.GL_DEPTH24_STENCIL8;
    private static final Set<String> SETTINGS = Set.of("illuminatus_upscaler", "illuminatus_upscale_quality", "illuminatus_upscale_sharpness");

    private static boolean searched, found, running, seen, copied, dirty;
    private static MethodHandle on, scale, frameStart, frameEnd, resolve, set, reset, mips, mark, real, sceneDone, multiplier, hand, extra;
    private static Field generation;
    private static Object uniforms;

    private static int small, color, depth, before, large, result, width, height, displayWidth, displayHeight;
    private static double[] lastProj, lastView, lastEye;
    private static int lastDimension;

    private Upscale() {}

    private static boolean find() {
        if (searched) return found;
        searched = true;
        if (!Loader.isModLoaded("illuminatus") || !Loader.isModLoaded("exterminatus")) return false;
        try {
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            String up = "com.illuminatus.upscale.";
            Class<?> upscaler = Class.forName(up + "Upscaler"), gen = Class.forName(up + "dlss.FrameGen"), values = Class.forName("com.illuminatus.render.Uniforms");
            MethodType none = MethodType.methodType(void.class);
            on = l.findStatic(upscaler, "active", MethodType.methodType(boolean.class));
            scale = l.findStatic(upscaler, "scale", MethodType.methodType(float.class));
            frameStart = l.findStatic(upscaler, "frameStart", MethodType.methodType(void.class, int.class, int.class, int.class, int.class));
            frameEnd = l.findStatic(upscaler, "frameEnd", none);
            uniforms = values.getConstructor().newInstance();
            resolve = l.findStatic(upscaler, "resolve", MethodType.methodType(boolean.class, int.class, int.class, int.class, int.class, values, float.class, int.class, int.class, int.class))
                    .asType(MethodType.methodType(boolean.class, int.class, int.class, int.class, int.class, Object.class, float.class, int.class, int.class, int.class));
            set = l.findVirtual(values, "set", MethodType.methodType(void.class, String.class, double[].class)).bindTo(uniforms);
            reset = l.findStatic(Class.forName(up + "SettingFsr"), "requestReset", none);
            mips = l.findStatic(Class.forName(up + "MipBias"), "update", MethodType.methodType(void.class, boolean.class));
            mark = l.findStatic(gen, "mark", none);
            real = l.findStatic(gen, "real", none);
            sceneDone = l.findStatic(gen, "sceneDone", none);
            multiplier = l.findStatic(gen, "multiplier", MethodType.methodType(int.class));
            generation = gen.getField("status");
            hand = l.findStatic(Class.forName(up + "ObjectMotion"), "hand", MethodType.methodType(void.class, int.class));
            extra = l.findStatic(Class.forName("com.exterminatus.api.WorldPasses"), "extraPass", MethodType.methodType(boolean.class));
            // Drawing straight into the window leaves nothing to scale or to generate frames from.
            Class.forName("com.exterminatus.client.render.frame.DirectFrame").getMethod("veto", BooleanSupplier.class).invoke(null, (BooleanSupplier) Upscale::wanted);
            found = true;
        } catch (Throwable t) {
            ExampleMod.LOGGER.warn("Upscalers of this Illuminatus version cannot be used with the Horror shader: {}", t.toString());
        }
        return found;
    }

    private static void failed(Throwable t) {
        ExampleMod.LOGGER.error("Upscaling of the Horror shader is off until the game is restarted", t);
        found = running = false;
    }

    /** Opens the upscaler settings of Illuminatus for our shaders: they are blocked without a shader pack. */
    public static void unlockSettings() {
        if (!find()) return;
        try {
            Class<?> pages = Class.forName("com.exterminatus.api.SettingsPages"), condition = Class.forName(pages.getName() + "$Condition");
            MethodHandle blocked = MethodHandles.publicLookup().findVirtual(condition, "blocked", MethodType.methodType(String.class));
            Field id = null, block = null;
            for (Object page : (List<?>) pages.getMethod("pages").invoke(null)) {
                for (Object entry : (List<?>) page.getClass().getMethod("entries").invoke(page)) {
                    if (id == null) {
                        id = entry.getClass().getField("id");
                        block = entry.getClass().getField("condition");
                    }
                    Object old = block.get(entry);
                    if (old == null || !SETTINGS.contains((String) id.get(entry))) continue;
                    MethodHandle original = blocked.bindTo(old);
                    block.set(entry, Proxy.newProxyInstance(condition.getClassLoader(), new Class<?>[]{condition}, (self, method, args) -> switch (method.getName()) {
                        case "blocked" -> com.electrifiedded.archaiclib.config.Modules.horrorShader ? null : original.invoke();
                        case "equals" -> self == args[0];
                        case "hashCode" -> System.identityHashCode(self);
                        default -> "ArchaicLib shaders or a shader pack";
                    }));
                }
            }
        } catch (Throwable t) {
            ExampleMod.LOGGER.warn("The upscaler settings of Illuminatus stay locked for the Horror shader: {}", t.toString());
        }
    }

    private static boolean wanted() {
        if (!com.electrifiedded.archaiclib.config.Modules.horrorShader || !find()) return false;
        Minecraft mc = Minecraft.getMinecraft();
        try {
            return (boolean) on.invokeExact() && mc.world != null && !mc.gameSettings.anaglyph && OpenGlHelper.isFramebufferEnabled()
                    && !ExterminatusCompat.shadersActive();
        } catch (Throwable t) {
            failed(t);
            return false;
        }
    }

    /** The world is being drawn small right now. */
    public static boolean running() { return running; }

    /** What to bind instead of the main framebuffer, 0 for no change. */
    public static int redirect() { return running ? small : 0; }

    public static int scaled(int size) {
        if (!running) return size;
        try {
            return Math.max(1, Math.round(size * (float) scale.invokeExact()));
        } catch (Throwable t) { return size; }
    }

    public static float lineScale() { return running ? (float) width / displayWidth : 1; }

    public static float handDepth() { return HAND; }

    private static boolean nested() throws Throwable { return (boolean) extra.invokeExact(); }

    /** Head of renderWorldPass, with the Horror shader ready to draw. */
    static void begin() {
        if (!wanted()) {
            stop();
            return;
        }
        try {
            if (nested()) return;
            Framebuffer main = Minecraft.getMinecraft().getFramebuffer();
            running = true;
            int w = scaled(main.framebufferWidth), h = scaled(main.framebufferHeight);
            if (small == 0 || w != width || h != height || main.framebufferWidth != displayWidth || main.framebufferHeight != displayHeight)
                allocate(w, h, main.framebufferWidth, main.framebufferHeight);
            frameStart.invokeExact(w, h, displayWidth, displayHeight);
            dirty = true;
            seen = copied = false;
            OpenGlHelper.glBindFramebuffer(GL30.GL_FRAMEBUFFER, small);
            GlStateManager.viewport(0, 0, w, h);
        } catch (Throwable t) {
            failed(t);
            Minecraft.getMinecraft().getFramebuffer().bindFramebuffer(true);
        }
    }

    /** The game sets the size of the window at the start of the world. */
    public static void viewport() {
        if (!running) return;
        try {
            if (!nested()) GlStateManager.viewport(0, 0, width, height);
        } catch (Throwable t) { failed(t); }
    }

    /** Depth without entities: what is in front of it moves by itself. */
    public static void beforeEntities() {
        if (!running || copied) return;
        try {
            if (nested()) return;
        } catch (Throwable t) { return; }
        copied = true;
        GL43.glCopyImageSubData(depth, GL_TEXTURE_2D, 0, 0, 0, 0, before, GL_TEXTURE_2D, 0, 0, 0, 0, width, height, 1);
    }

    private static double[] wide(float[] m) {
        double[] d = new double[m.length];
        for (int i = 0; i < d.length; i++) d[i] = m[i];
        return d;
    }

    /** The camera of this frame: matrices as they are in GL, {@code x y z} what the world is drawn relative to. */
    static void camera(float[] proj, float[] projInv, float[] view, float[] viewInv, double x, double y, double z, int dimension) {
        if (!running) return;
        try {
            if (nested()) return;
            double[] p = wide(proj), v = wide(view), eye = {x, y, z};
            if (lastProj == null || lastDimension != dimension || Math.abs(x - lastEye[0]) + Math.abs(y - lastEye[1]) + Math.abs(z - lastEye[2]) > 12) {
                lastProj = p;
                lastView = v;
                lastEye = eye;
                reset.invokeExact();
            }
            set.invokeExact("gbufferProjection", p);
            set.invokeExact("gbufferProjectionInverse", wide(projInv));
            set.invokeExact("gbufferModelViewInverse", wide(viewInv));
            set.invokeExact("gbufferPreviousProjection", lastProj);
            set.invokeExact("gbufferPreviousModelView", lastView);
            set.invokeExact("cameraPosition", eye);
            set.invokeExact("previousCameraPosition", lastEye);
            lastProj = p;
            lastView = v;
            lastEye = eye;
            lastDimension = dimension;
            seen = true;
        } catch (Throwable t) { failed(t); }
    }

    /** Return of renderWorldPass: a texture of the size of the screen with the finished world, 0 when this was not our frame. */
    static int finish() {
        if (!running) return 0;
        try {
            if (nested()) return 0;
            running = false;                                            // from here on the main framebuffer is itself again
            real.invokeExact();
            boolean done = seen && (boolean) resolve.invokeExact(color, depth, 0, copied ? before : 0, uniforms, HAND, large, displayWidth, displayHeight);
            if (!done) {                                                // the first frames of DLSS, or its files are missing
                OpenGlHelper.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, small);
                OpenGlHelper.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, large);
                GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, displayWidth, displayHeight, GL_COLOR_BUFFER_BIT, GL_LINEAR);
            }
            frameEnd.invokeExact();
        } catch (Throwable t) { failed(t); }
        Minecraft.getMinecraft().getFramebuffer().bindFramebuffer(true);
        return result;
    }

    /** A point where a generated frame may be shown: spreads them evenly over the work of the graphics card. */
    public static void pace() {
        if (!running) return;
        try { mark.invokeExact(); } catch (Throwable t) { failed(t); }
    }

    /** The world is done and the interface is about to be drawn over it. */
    public static void beforeInterface() {
        if (!wanted()) return;
        try { sceneDone.invokeExact(); } catch (Throwable t) { failed(t); }
    }

    public static void handMatrix(int side) {
        if (!running) return;
        try { hand.invokeExact(side); } catch (Throwable t) { failed(t); }
    }

    /** Frames shown for each one drawn, 0 when that is not ours to tell. */
    public static int generating() {
        if (!wanted()) return 0;
        try {
            return ((String) generation.get(null)).startsWith("DLSS-G") ? (int) multiplier.invokeExact() : 1;
        } catch (Throwable t) { return 1; }
    }

    /** Horror or the upscaler was switched off: the game's own jitter and texture detail are put back. */
    static void stop() {
        if (!dirty) return;
        dirty = running = false;
        lastProj = null;
        release();
        try {
            if (ExterminatusCompat.shadersActive()) return;             // a shader pack took over and sets them itself
            frameEnd.invokeExact();
            mips.invokeExact(false);
        } catch (Throwable t) { failed(t); }
    }

    private static int texture(int format, int layout, int type, int w, int h, int filter) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, id);
        glTexImage2D(GL_TEXTURE_2D, 0, format, w, h, 0, layout, type, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        return id;
    }

    private static int target(int texture, int depth) {
        int id = GL30.glGenFramebuffers();
        OpenGlHelper.glBindFramebuffer(GL30.GL_FRAMEBUFFER, id);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
        if (depth != 0) GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL_TEXTURE_2D, depth, 0);
        int state = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        if (state != GL30.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("framebuffer " + state);
        return id;
    }

    private static void allocate(int w, int h, int fullW, int fullH) {
        release();
        width = w;
        height = h;
        displayWidth = fullW;
        displayHeight = fullH;
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
        color = texture(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, w, h, GL_LINEAR);
        depth = texture(DEPTH, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, w, h, GL_NEAREST);
        before = texture(DEPTH, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, w, h, GL_NEAREST);
        result = texture(GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, fullW, fullH, GL_LINEAR);
        glBindTexture(GL_TEXTURE_2D, bound);
        small = target(color, depth);
        large = target(result, 0);
    }

    private static void release() {
        if (small != 0) GL30.glDeleteFramebuffers(small);
        if (large != 0) GL30.glDeleteFramebuffers(large);
        for (int t : new int[]{color, depth, before, result}) if (t != 0) glDeleteTextures(t);
        small = large = color = depth = before = result = 0;
    }
}
