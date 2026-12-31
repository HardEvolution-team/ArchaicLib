package com.electrifiedded.archaiclib.haev.client.shader;

import com.electrifiedded.archaiclib.compat.ExterminatusCompat;
import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.client.config.WorldShaders;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.init.MobEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.lwjgl.util.vector.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import static org.lwjgl.opengl.GL11.*;

/**
 * Realistic horror lighting. While the world is drawn the light map is replaced by a flat half-bright one, so the
 * frame holds bare textures (anything brighter than one half glows by itself: eyes, lava, fire). At the end of the
 * world pass all light is computed anew in HDR from {@link LightVolume}: voxel-traced soft shadows of the sun and
 * of every lamp, coloured by glass and by the lamp itself ({@link BlockPaint}), light bounced off blocks, ambient occlusion, lit fog, volumetric clouds, materials, water and wet reflections, then bloom, eye adaptation and a
 * filmic tone curve. The hand is drawn afterwards with a toned vanilla light map.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID, value = Side.CLIENT)
public final class HorrorPass {
    private static final ShaderProgram distance = program("depth"), gi = program("gi"), blur = program("blur"), fog = program("fog"),
            clouds = program("clouds"), light = program("light"), composite = program("composite"),
            down = program("down"), up = program("up"), exposure = program("exposure"),
            grade = program("final"), lens = program("lens"), settle = program("settle"), gloss = program("gloss"),
            settleFog = program("haze"), softClouds = soften(1), softGloss = soften(2);
    private static final ShaderProgram[] ALL = {distance, gi, blur, fog, clouds, light, composite, down, up, exposure, grade, lens, settle, gloss, settleFog, softClouds, softGloss};
    private static final int BLOOM = 6, UNITS = 22, LIGHTS = 4;

    /** Units that hold 3D textures and arrays, the others hold flat ones. */
    private static final int VOLUMES = 1 << 2 | 1 << 3 | 1 << 7 | 1 << 8 | 1 << 9 | 1 << 13 | 1 << 14, ARRAYS = 1 << 15 | 1 << 20;

    private static int shape(int unit) {
        return (VOLUMES >> unit & 1) != 0 ? GL12.GL_TEXTURE_3D : (ARRAYS >> unit & 1) != 0 ? GL30.GL_TEXTURE_2D_ARRAY : GL_TEXTURE_2D;
    }

    private static int bound(int unit) {
        int s = shape(unit);
        return glGetInteger(s == GL_TEXTURE_2D ? GL_TEXTURE_BINDING_2D : s == GL12.GL_TEXTURE_3D ? GL12.GL_TEXTURE_BINDING_3D : GL30.GL_TEXTURE_BINDING_2D_ARRAY);
    }

    private static final IntBuffer viewport = BufferUtils.createIntBuffer(16);
    private static final FloatBuffer floats = BufferUtils.createFloatBuffer(16);
    private static final ByteBuffer lightPixels = BufferUtils.createByteBuffer(256 * 4);
    private static final LightVolume volume = new LightVolume();
    private static final ReliefTextures reliefs = new ReliefTextures();

    private static boolean registered, loaded, valid, inWorld, fresh = true;
    private static int lightMap;
    private static int[] lightColors;
    private static int fbo, color, depth, noise, width, height, frame, lastDimension, fogScale;
    private static float modFog, wetness, lampLevel;
    private static long lastTime;
    private static double camX, camY, camZ;
    private static float[] prevProj, prevView;

    /** A texture that can be drawn into. */
    private static final class Target {
        final int id, w, h;
        Target(int w, int h, int format) { this(w, h, format, GL_LINEAR); }
        Target(int w, int h, int format, int filtering) {
            this.w = Math.max(w, 1);
            this.h = Math.max(h, 1);
            id = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, id);
            glTexImage2D(GL_TEXTURE_2D, 0, format, this.w, this.h, 0, GL_RGBA, GL_FLOAT, (ByteBuffer) null);
            filter(filtering);
        }
    }

    private static Target lit, hdr, ldr, linear, fogTrace, fogPlace, cloudTrace, glossTrace;
    private static float lastMedium;
    private static final Target[] fogMap = new Target[2], cloudMap = new Target[2], glossMap = new Target[2], giTrace = new Target[LIGHTS],
            eye = new Target[2], giSoft = new Target[LIGHTS], giTemp = new Target[LIGHTS], chain = new Target[BLOOM], chainUp = new Target[BLOOM];

    /** Two frames of: occlusion and distance, sunlight, lamp light, direction of lamp light. */
    private static final Target[][] giMap = new Target[2][LIGHTS];
    private static final IntBuffer oneBuffer = BufferUtils.createIntBuffer(1), allBuffers = BufferUtils.createIntBuffer(LIGHTS), twoBuffers = BufferUtils.createIntBuffer(2);
    static {
        oneBuffer.put(GL30.GL_COLOR_ATTACHMENT0).flip();
        for (int i = 0; i < LIGHTS; i++) allBuffers.put(GL30.GL_COLOR_ATTACHMENT0 + i);
        allBuffers.flip();
        twoBuffers.put(GL30.GL_COLOR_ATTACHMENT0).put(GL30.GL_COLOR_ATTACHMENT0 + 1).flip();
    }

    private HorrorPass() {}

    private static ShaderProgram program(String name) {
        return new ShaderProgram("horror/" + name, "horror/screen", "horror/" + name, "");
    }

    private static ShaderProgram soften(int kind) {
        return new ShaderProgram("horror/soften" + kind, "horror/screen", "horror/soften", "#define KIND " + kind);
    }

    private static boolean ready() {
        WorldShaders.Horror cfg = WorldShaders.horror;
        if (!com.electrifiedded.archaiclib.config.Modules.horrorShader || !OpenGlHelper.shadersSupported || !OpenGlHelper.isFramebufferEnabled()
                || Minecraft.getMinecraft().world == null || ExterminatusCompat.shadersActive()) {
            if (loaded) release();
            return false;
        }
        if (!registered) {
            ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager()).registerReloadListener(m -> release());
            registered = true;
        }
        if (!loaded) {
            loaded = valid = true;
            for (ShaderProgram p : ALL) {
                p.load();
                valid &= p.valid();
            }
        }
        return valid;
    }

    /** True while the world is being drawn for this pipeline. */
    public static boolean drawing() { return inWorld; }

    /** Our own sky and clouds replace the vanilla ones. */
    public static boolean ownSky() {
        return inWorld && Minecraft.getMinecraft().world.provider.getDimension() == 0;
    }

    /** Head of renderWorldPass. {@code colors} is vanilla's light map, left untouched. */
    public static void beginWorld(int texture, int[] colors) {
        inWorld = ready();
        if (!inWorld) {
            Upscale.stop();
            return;
        }
        Upscale.begin();
        if (used[ring] > 0) used[ring] = 0;
        clock("world");
        modFog = 0;
        lightMap = texture;
        lightColors = colors;
        lightPixels.clear();
        for (int sky = 0; sky < 16; sky++) for (int block = 0; block < 16; block++) {
            int v = block == 15 ? 255 : block == 14 ? 210 : 128;
            lightPixels.put((byte) v).put((byte) v).put((byte) v).put((byte) 255);
        }
        uploadLight();
    }

    /** Return of renderWorldPass: menus and items use vanilla light again. */
    public static void endWorld() {
        int whole = Upscale.finish();
        if (whole != 0 && lens.valid()) develop(whole);
        if (lightMap == 0) return;
        inWorld = false;
        vanillaLight(1, 1, 1, 0);
        lightMap = 0;
        lightColors = null;
    }

    /** The last pass on the upscaled frame: grain has to stay sharp, and edges are smooth already. */
    private static void develop(int texture) {
        int program = glGetInteger(GL20.GL_CURRENT_PROGRAM), active = glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D), sampler = glGetInteger(GL33.GL_SAMPLER_BINDING);
        glPushAttrib(GL_ENABLE_BIT | GL_DEPTH_BUFFER_BIT | GL_COLOR_BUFFER_BIT | GL_CURRENT_BIT);
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);
        glDisable(GL_ALPHA_TEST);
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        glDisable(GL_SCISSOR_TEST);
        glColorMask(true, true, true, true);
        GL33.glBindSampler(0, 0);
        Minecraft mc = Minecraft.getMinecraft();
        lens(texture, mc.getFramebuffer().framebufferWidth, mc.getFramebuffer().framebufferHeight, WorldShaders.horror.grain, 0, false);
        glPopAttrib();
        glBindTexture(GL_TEXTURE_2D, bound);
        GL33.glBindSampler(0, sampler);
        GL13.glActiveTexture(active);
        OpenGlHelper.glUseProgram(program);
    }

    private static void lens(int texture, int w, int h, float grain, float sharpness, boolean smooth) {
        lens.bind();
        input(lens, "source", 0, texture);
        lens.set2f("pixel", 1f / w, 1f / h);
        lens.set1f("grain", grain);
        lens.set1f("sharpness", sharpness);
        lens.set1f("smoothing", smooth ? 1 : 0);
        lens.set1f("frame", frame % 1024);
        quad();
    }

    private static void vanillaLight(float r, float g, float b, float dull) {
        lightPixels.clear();
        float own = dull > 0 ? lampLevel * lampLevel * 225 : 0;        // a lamp in the hand lights the hand and itself
        for (int i = 0; i < 256; i++) {
            int c = lightColors[i];
            if (dull > 0 && i % 16 >= 14) { // a held torch glows
                lightPixels.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) 255);
                continue;
            }
            float cr = c >> 16 & 255, cg = c >> 8 & 255, cb = c & 255, l = cr * .3f + cg * .59f + cb * .11f;
            lightPixels.put((byte) (int) Math.max((cr + (l - cr) * dull) * r, own)).put((byte) (int) Math.max((cg + (l - cg) * dull) * g, own * .90f))
                    .put((byte) (int) Math.max((cb + (l - cb) * dull) * b, own * .78f)).put((byte) 255);
        }
        uploadLight();
    }

    // Raw GL with everything put back, so Minecraft's state cache stays right.
    private static void uploadLight() {
        lightPixels.flip();
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D), pbo = glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        if (pbo != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        glBindTexture(GL_TEXTURE_2D, lightMap);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 16, 16, GL_RGBA, GL_UNSIGNED_BYTE, lightPixels);
        glBindTexture(GL_TEXTURE_2D, bound);
        if (pbo != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, pbo);
    }

    /** End of setupFog: remembers fog that other mods made thicker, then keeps it out of the bare frame. */
    public static void takeFog(float farPlane) {
        if (!inWorld) return;
        if (glGetInteger(GL_FOG_MODE) == GL_LINEAR) {
            float end = glGetFloat(GL_FOG_END);
            modFog = end < farPlane * .7f ? 2.2f / Math.max(end, 2) : 0;
        } else modFog = Math.min(glGetFloat(GL_FOG_DENSITY), 1);
        GlStateManager.setFog(GlStateManager.FogMode.LINEAR);
        GlStateManager.setFogStart(1.0e6f);
        GlStateManager.setFogEnd(2.0e6f);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderWorldLastEvent event) {
        if (!inWorld) return;
        cpuFrom = System.nanoTime();
        clock("capture");
        Minecraft mc = Minecraft.getMinecraft();
        glGetInteger(GL_VIEWPORT, viewport);
        int w = viewport.get(2), h = viewport.get(3);
        int program = glGetInteger(GL20.GL_CURRENT_PROGRAM), target = glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int pbo = glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING), active = glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        int[] samplers = new int[UNITS], textures = new int[UNITS];
        glPushAttrib(GL_TEXTURE_BIT | GL_ENABLE_BIT | GL_DEPTH_BUFFER_BIT | GL_VIEWPORT_BIT | GL_COLOR_BUFFER_BIT | GL_CURRENT_BIT);
        try {
            for (int i = 0; i < UNITS; i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
                samplers[i] = glGetInteger(GL33.GL_SAMPLER_BINDING);
                // Every question to the driver makes it wait: only what this pipeline changes is asked for.
                textures[i] = bound(i);
                if (samplers[i] != 0) GL33.glBindSampler(i, 0);
            }
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            glDisable(GL_DEPTH_TEST);
            glDepthMask(false);
            glDisable(GL_ALPHA_TEST);
            glDisable(GL_BLEND);
            glDisable(GL_CULL_FACE);
            glDisable(GL_SCISSOR_TEST);
            glColorMask(true, true, true, true);
            glColor4f(1, 1, 1, 1);
            if (w != width || h != height || fbo == 0 || fogScale != (WorldShaders.horror.quality > 1 ? 4 : 5)) allocate(w, h);
            capture(target);
            draw(mc, event.getPartialTicks(), target);
        } finally {
            ShaderProgram.unbind();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, target);
            glPopAttrib();
            for (int i = 0; i < UNITS; i++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
                glBindTexture(shape(i), textures[i]);
                if (samplers[i] != 0 || i < 2) GL33.glBindSampler(i, samplers[i]);
            }
            GL13.glActiveTexture(active);
            if (pbo != 0) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, pbo);
            if (program != 0) OpenGlHelper.glUseProgram(program);
        }
        vanillaLight(.86f, .86f, .84f, .45f);
        cpuTime += System.nanoTime() - cpuFrom;
    }

    private static boolean unlocked;

    /** The first screen: by now every mod has registered its settings. */
    @SubscribeEvent
    public static void unlock(net.minecraftforge.client.event.GuiOpenEvent event) {
        if (unlocked) return;
        unlocked = true;
        Upscale.unlockSettings();
    }

    private static float haze;

    /**
     * How much coarser than usual far terrain may be: a cube of {@code span} blocks at this place. Detail that the haze
     * and the film look swallow costs millions of polygons, so it falls as fast as the contrast does. 1 without the
     * Horror shader.
     */
    public static float farCoarseness(double x, double y, double z, int span) {
        float strength = WorldShaders.horror.farDetail;
        if (strength <= 0 || !com.electrifiedded.archaiclib.config.Modules.horrorShader || !loaded || !valid || haze == 0) return 1;
        double dx = Math.max(0, Math.max(x - camX, camX - x - span)), dy = Math.max(0, Math.max(y - camY, camY - y - span)),
                dz = Math.max(0, Math.max(z - camZ, camZ - z - span));
        // The same thinning with height as in fog.fsh.
        double h0 = Math.max(camY - 70, 0) / 40, h1 = (Math.max(70, Math.min(140, y + span * .5)) - 70) / 40, dh = h1 - h0;
        double air = Math.abs(dh) > .01 ? (Math.exp(-h0) - Math.exp(-h1)) / dh : Math.exp(-h0);
        double left = Math.exp(-haze * air * Math.max(0, Math.sqrt(dx * dx + dy * dy + dz * dz) - 84));
        return 1 + strength * (1.5f * (float) Math.min(3, Math.pow(Math.max(left, 1.0e-4), -.6)) - 1);
    }

    /** Everything the passes share, worked out once per frame. */
    private static final class Frame {
        float[] proj, projInv, view, viewInv, sun = new float[3], sunColor, ambient, zenith, horizon, dusk, dimension, lamp;
        float ex, ey, ez, mx, my, mz, rain, night, bolt, medium, eyeSky, time, flicker, delta, range, sky, farRange;
    }

    private static float[] matrix(int name, boolean rotationOnly) {
        floats.clear();
        glGetFloat(name, floats);
        float[] m = new float[16];
        floats.get(m, 0, 16);
        if (rotationOnly) m[12] = m[13] = m[14] = 0;
        return m;
    }

    private static float[] inverse(float[] m) {
        FloatBuffer b = BufferUtils.createFloatBuffer(16);
        b.put(m).flip();
        Matrix4f x = new Matrix4f();
        x.load(b);
        x.invert();
        b.clear();
        x.store(b);
        b.flip();
        float[] out = new float[16];
        b.get(out);
        return out;
    }

    private static float smooth(float a, float b, float x) {
        float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private static float[] mix(float[] a, float[] b, float t) {
        return new float[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t};
    }

    private static float[] scale(float[] a, float s) { return new float[]{a[0] * s, a[1] * s, a[2] * s}; }

    private static float[] rgb(double r, double g, double b) { return new float[]{(float) r, (float) g, (float) b}; }

    private static Frame prepare(Minecraft mc, float partial) {
        World world = mc.world;
        Entity e = mc.getRenderViewEntity();
        Frame f = new Frame();
        f.proj = matrix(GL_PROJECTION_MATRIX, false);
        f.projInv = inverse(f.proj);
        float[] whole = matrix(GL_MODELVIEW_MATRIX, false), offset = inverse(whole);
        f.view = matrix(GL_MODELVIEW_MATRIX, true);
        f.viewInv = inverse(f.view);
        double x = e.lastTickPosX + (e.posX - e.lastTickPosX) * partial + offset[12];
        double y = e.lastTickPosY + (e.posY - e.lastTickPosY) * partial + offset[13];
        double z = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * partial + offset[14];
        Upscale.camera(f.proj, f.projInv, whole, offset, x - offset[12], y - offset[13], z - offset[14], e.dimension);
        f.mx = (float) (x - camX);
        f.my = (float) (y - camY);
        f.mz = (float) (z - camZ);
        if (prevProj == null || lastDimension != e.dimension || Math.abs(f.mx) + Math.abs(f.my) + Math.abs(f.mz) > 12) {
            fresh = true;
            prevProj = f.proj;
            prevView = f.view;
            f.mx = f.my = f.mz = 0;
        }
        camX = x;
        camY = y;
        camZ = z;
        lastDimension = e.dimension;
        f.ex = (float) (x - Math.floor(x / 4096) * 4096);
        f.ey = (float) y;
        f.ez = (float) (z - Math.floor(z / 4096) * 4096);

        long now = System.nanoTime();
        f.delta = Math.min((now - lastTime) / 1.0e9f, .25f);
        lastTime = now;
        f.time = (world.getTotalWorldTime() % 720000 + partial) / 20f;
        f.flicker = .93f + .05f * (float) Math.sin(f.time * 9.7) + .04f * (float) Math.sin(f.time * 23.3 + Math.sin(f.time * 5.1) * 2);
        f.range = mc.gameSettings.renderDistanceChunks * 16;
        f.sky = world.provider.hasSkyLight() ? 1 : 0;
        f.rain = f.sky * world.getRainStrength(partial);
        f.bolt = world.getLastLightningBolt() > 0 ? 1 : 0;
        wetness += (f.rain - wetness) * Math.min(1, f.delta * (f.rain > wetness ? .25f : .02f));

        // The path of the sun is tilted, so noon has shadows too. The moon is always opposite.
        double angle = world.getCelestialAngle(partial) * Math.PI * 2;
        float high = (float) Math.cos(angle), side = high < 0 ? -1 : 1;
        f.sun[0] = (float) -Math.sin(angle) * side;
        f.sun[1] = high * side * .84f;
        f.sun[2] = high * side * .5426f;
        float day = smooth(-.12f, .28f, high);
        f.night = 1 - day;
        float low = (1 - smooth(.05f, .50f, Math.abs(high))) * smooth(-.24f, -.02f, high);
        float rising = smooth(.02f, .16f, Math.abs(high)), clear = 1 - .86f * f.rain;
        float moon = .45f + .55f * world.getCurrentMoonPhaseFactor();
        float[] sunlight = mix(rgb(2.5, 2.26, 1.9), rgb(2.3, .92, .34), low);
        f.sunColor = scale(high > 0 ? sunlight : scale(rgb(.105, .150, .215), moon), rising * clear);
        f.ambient = scale(mix(rgb(.0135, .0200, .0310), rgb(.50, .60, .68), day), 1 - .35f * f.rain);
        f.zenith = scale(mix(rgb(.0016, .0030, .0062), rgb(.115, .170, .235), day), 1 - .45f * f.rain);
        f.horizon = scale(mix(rgb(.0062, .0098, .0150), rgb(.330, .385, .400), day), 1 - .40f * f.rain);
        f.dusk = scale(rgb(.62, .175, .050), low * clear);
        f.dimension = f.sky > 0 ? rgb(0, 0, 0) : world.provider.isNether() ? rgb(.120, .036, .016)
                : world.provider.getDimension() == 1 ? rgb(.075, .062, .098) : rgb(.030, .034, .040);

        IBlockState in = ActiveRenderInfo.getBlockStateAtEntityViewpoint(world, e, partial);
        EntityLivingBase living = e instanceof EntityLivingBase l ? l : null;
        f.medium = in.getMaterial() == Material.WATER ? 1 : in.getMaterial() == Material.LAVA ? 2 : 0;
        if (living != null) {
            if (living.isPotionActive(MobEffects.BLINDNESS)) f.medium = 3;
            PotionEffect sight = living.getActivePotionEffect(MobEffects.NIGHT_VISION);
            if (sight != null) f.dimension = mix(f.dimension, rgb(.42, .50, .44), Math.min(1, sight.getDuration() / 200f));
        }
        f.eyeSky = world.getLightFor(EnumSkyBlock.SKY, new BlockPos(x, y, z)) / 15f;

        float level = 0;
        float[] tint = rgb(1, .52, .20);
        if (living != null && WorldShaders.horror.heldLight) for (EnumHand hand : EnumHand.values()) {
            ItemStack stack = living.getHeldItem(hand);
            float l = heldLight(stack);
            if (l > level) {
                level = l;
                Block b = Block.getBlockFromItem(stack.getItem());
                tint = b == Blocks.AIR ? rgb(1, .30, .055) : volume.paint().lampColor(b.getStateFromMeta(stack.getMetadata() & 15));
            }
        }
        lampLevel += (level - lampLevel) * Math.min(1, f.delta * 9);
        f.lamp = new float[]{tint[0], tint[1], tint[2], lampLevel * lampLevel * f.flicker};
        return f;
    }

    private static final float[] movers = new float[LampGrid.MOVERS * LampGrid.STRIDE];
    private static final double[] moverDistance = new double[LampGrid.MOVERS];
    private static int moverCount;

    /** The nearest dropped items that glow, in the shape of lamps. */
    private static int findMovers(World world, float partial) {
        int n = 0;
        for (Entity e : world.loadedEntityList) {
            if (!(e instanceof net.minecraft.entity.item.EntityItem item) || e.isDead) continue;
            double x = e.lastTickPosX + (e.posX - e.lastTickPosX) * partial, y = e.lastTickPosY + (e.posY - e.lastTickPosY) * partial,
                    z = e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * partial;
            double d = (x - camX) * (x - camX) + (y - camY) * (y - camY) + (z - camZ) * (z - camZ);
            if (d > 72 * 72) continue;
            ItemStack stack = item.getItem();
            float level = heldLight(stack);
            if (level <= 0) continue;
            int at = n;
            if (n == LampGrid.MOVERS) {
                at = 0;
                for (int i = 1; i < n; i++) if (moverDistance[i] > moverDistance[at]) at = i;
                if (moverDistance[at] <= d) continue;
            } else n++;
            moverDistance[at] = d;
            Block b = Block.getBlockFromItem(stack.getItem());
            BlockPaint.Paint p = volume.paint().of(b == Blocks.AIR ? Blocks.LAVA.getDefaultState() : b.getDefaultState());
            // Fades out where the search ends.
            float power = 7.5f * level * level * (1 - smooth(56, 72, (float) Math.sqrt(d)))
                    / (float) Math.sqrt(.25f + .75f * (.30f * p.r + .59f * p.g + .11f * p.b));
            int k = at * LampGrid.STRIDE;
            movers[k] = (float) (x - Math.floor(x / 4096) * 4096);
            movers[k + 1] = (float) y + .3f;
            movers[k + 2] = (float) (z - Math.floor(z / 4096) * 4096);
            movers[k + 3] = .3f;
            movers[k + 4] = p.r * power;
            movers[k + 5] = p.g * power;
            movers[k + 6] = p.b * power;
            movers[k + 7] = level * 15 + 2;
        }
        return n;
    }

    private static float heldLight(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        if (stack.getItem() == Items.LAVA_BUCKET) return 1;
        Block b = Block.getBlockFromItem(stack.getItem());
        return b == Blocks.AIR ? 0 : b.getDefaultState().getLightValue() / 15f;
    }

    /**
     * Development: {@code -Darchaiclib.shaderTimings=true} logs milliseconds of the GPU per pass about once a second.
     * Timestamps are read a few frames later, so measuring does not slow the game down.
     */
    private static final boolean TIMED = Boolean.getBoolean("archaiclib.shaderTimings");
    private static final int RING = 6, MARKS = 48;
    private static final int[][] queries = new int[RING][MARKS];
    private static final String[][] marks = new String[RING][MARKS];
    private static final int[] used = new int[RING];
    private static final java.util.Map<String, Long> times = new java.util.LinkedHashMap<>();
    private static int ring, timedFrames;
    private static long cpuFrom, cpuTime, logged;

    private static void clock(String next) {
        if (!TIMED || used[ring] >= MARKS) return;
        int i = used[ring]++;
        if (queries[ring][i] == 0) queries[ring][i] = GL15.glGenQueries();
        marks[ring][i] = next;
        GL33.glQueryCounter(queries[ring][i], GL33.GL_TIMESTAMP);
        if (next == null) nextTimings();
    }

    private static void nextTimings() {
        ring = (ring + 1) % RING;
        for (int i = 0; i + 1 < used[ring]; i++) {
            long t = GL33.glGetQueryObjectui64(queries[ring][i + 1], GL15.GL_QUERY_RESULT) - GL33.glGetQueryObjectui64(queries[ring][i], GL15.GL_QUERY_RESULT);
            times.merge(marks[ring][i], t, Long::sum);
        }
        used[ring] = 0;
        timedFrames++;
        long now = System.nanoTime();
        if (now - logged < 1_000_000_000L) return;
        logged = now;
        StringBuilder b = new StringBuilder("[Shaders] ms:");
        times.forEach((k, v) -> b.append(' ').append(k).append('=').append(String.format(java.util.Locale.ROOT, "%.2f", v / 1.0e6 / timedFrames)));
        b.append(String.format(java.util.Locale.ROOT, " cpu=%.2f", cpuTime / 1.0e6 / timedFrames));
        com.electrifiedded.archaiclib.haev.HaevModule.LOGGER.info(b);
        times.clear();
        cpuTime = timedFrames = 0;
    }

    /** Frame for which a program got the common values. */
    private static final java.util.Map<ShaderProgram, Integer> shared = new java.util.IdentityHashMap<>();

    private static void use(ShaderProgram p, Frame f, Target... all) {
        clock(p.name());
        Upscale.pace();
        for (int i = 0; i < all.length; i++)
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D, all[i].id, 0);
        Target to = all[0];
        glViewport(0, 0, to.w, to.h);
        p.bind();
        if (p == down || p == up || p == exposure || p == grade) return;    // nothing in common with the others
        Integer last = shared.put(p, frame);
        if (last != null && last == frame) return;
        WorldShaders.Horror cfg = WorldShaders.horror;
        p.set1i("scene", 0);
        p.set1i("depthMap", 1);
        p.set1i("volume", 2);
        p.set1i("noise3", 3);
        p.set1i("tints", 7);
        p.set1i("lampData", 8);
        p.set1i("lampCells", 9);
        p.set1i("skips", 13);
        int turn = frame & 3;
        p.set2f("part", turn == 1 || turn == 2 ? 1 : 0, turn & 1);
        p.set1f("pace", Math.max(.05f, Math.min(4, f.delta * 60)));
        p.set1f("lampCount", volume.lampCount());
        p.set1f("movers", moverCount);
        p.set1f("farRange", f.farRange);
        p.setMatrix4("proj", f.proj);
        p.setMatrix4("projInv", f.projInv);
        p.setMatrix4("view", f.view);
        p.setMatrix4("viewInv", f.viewInv);
        p.setMatrix4("prevProj", prevProj);
        p.setMatrix4("prevView", prevView);
        p.set3f("eye", f.ex, f.ey, f.ez);
        p.set3f("moved", f.mx, f.my, f.mz);
        p.set3f("sun", f.sun);
        p.set3f("sunColor", f.sunColor);
        p.set3f("skyAmbient", f.ambient);
        p.set3f("zenith", f.zenith);
        p.set3f("horizon", f.horizon);
        p.set3f("duskColor", f.dusk);
        p.set3f("dimension", f.dimension);
        p.set4f("weather", f.rain, wetness, f.bolt * f.sky, f.night);
        p.set4f("lamp", f.lamp[0], f.lamp[1], f.lamp[2], f.lamp[3]);
        p.set4f("medium", f.medium, f.eyeSky, cfg.fog, f.medium == 0 ? modFog : 0);
        p.set2f("pixel", 1f / width, 1f / height);
        p.set1f("time", f.time);
        p.set1f("frame", frame % 1024);
        p.set1f("hasSky", f.sky);
        p.set1f("flicker", f.flicker);
        p.set1f("quality", cfg.quality);
        p.set1f("rangeBlocks", f.range);
        p.set1f("hasWater", volume.hasWater() ? 1 : 0);
    }

    private static void input(ShaderProgram p, String name, int unit, int texture) {
        p.set1i(name, unit);
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        glBindTexture(GL_TEXTURE_2D, texture);
    }

    private static final int[] INPUTS = {4, 10, 11, 12}, HISTORY = {16, 17, 18, 19};

    /** name, name1, name2, name3. */
    private static void inputs(ShaderProgram p, String name, Target[] from) {
        for (int i = 0; i < LIGHTS; i++) input(p, i == 0 ? name : name + i, INPUTS[i], from[i].id);
    }

    private static void size(ShaderProgram p, Target whole) { p.set2f("full", whole.w, whole.h); }

    /** Puts {@code to} together from its traced quarter and its previous frame. */
    private static void soften(ShaderProgram p, Frame f, Target part, Target to, Target old, Target surfaces, boolean settled) {
        use(p, f, to);
        input(p, "source", 4, part.id);
        input(p, "history", 5, old.id);
        input(p, "surfaces", 10, surfaces.id);
        p.set1f("settled", settled ? 1 : 0);
        quad();
    }

    private static void detach() {
        for (int i = 1; i < LIGHTS; i++)
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0 + i, GL_TEXTURE_2D, 0, 0);
    }

    private static void quad() {
        glBegin(GL_TRIANGLES);
        glVertex2f(-1, -1);
        glVertex2f(3, -1);
        glVertex2f(-1, 3);
        glEnd();
    }

    private static void draw(Minecraft mc, float partial, int output) {
        WorldShaders.Horror cfg = WorldShaders.horror;
        Frame f = prepare(mc, partial);
        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        if (noise == 0) noise = HorrorNoise.create();
        glBindTexture(GL12.GL_TEXTURE_3D, noise);
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        clock("volume");
        volume.update(mc.world, camX, camY, camZ);
        volume.bindColors(GL13.GL_TEXTURE7, GL13.GL_TEXTURE8, GL13.GL_TEXTURE9);
        volume.movers(GL13.GL_TEXTURE8, movers, moverCount = cfg.heldLight ? findMovers(mc.world, partial) : 0);
        volume.bindSkips(GL13.GL_TEXTURE13);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GL20.glDrawBuffers(oneBuffer);
        int now = ++frame & 1, old = 1 - now;
        if (fresh) clearHistory();

        // Far terrain has a depth buffer of its own: both become one map of distances.
        int far = ExterminatusCompat.farDepthTexture();
        float[] planes = far == 0 ? new float[]{16, 1000} : ExterminatusCompat.farPlanes();
        f.farRange = far == 0 ? f.range : planes[1];
        haze = f.sky > 0 ? (.0052f + .0060f * f.rain + .0022f * f.night) * cfg.fog * (1 - .80f * smooth(300, 1500, f.farRange)) : .009f * cfg.fog;
        haze = Math.max(haze, 1.0e-6f);
        use(distance, f, linear);
        input(distance, "near", 1, sceneDepth);
        GL33.glBindSampler(1, exactSampler);
        input(distance, "far", 4, far);
        distance.set3f("planes", planes[0], planes[1], far == 0 ? 0 : 1);
        quad();
        GL33.glBindSampler(1, 0);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, linear.id);

        detach();
        GL20.glDrawBuffers(allBuffers);
        use(gi, f, giTrace);
        size(gi, giMap[now][0]);
        quad();
        // Smoothed while it is small: steps of 1 and 2 traced pixels.
        Target[] from4 = giTrace, to4 = giTemp;
        for (int i = 0; i < 2; i++) {
            use(blur, f, to4);
            inputs(blur, "source", from4);
            blur.set2f("texel", 1f / to4[0].w, 1f / to4[0].h);
            blur.set1f("spread", 1 << i);
            quad();
            from4 = to4;
            to4 = giSoft;
        }
        use(settle, f, giMap[now]);
        inputs(settle, "source", from4);
        for (int i = 0; i < LIGHTS; i++) input(settle, i == 0 ? "history" : "history" + i, HISTORY[i], giMap[old][i].id);
        quad();
        GL20.glDrawBuffers(oneBuffer);
        detach();

        GL20.glDrawBuffers(twoBuffers);
        use(fog, f, fogTrace, fogPlace);
        quad();
        GL20.glDrawBuffers(oneBuffer);
        detach();
        use(settleFog, f, fogMap[now]);
        input(settleFog, "source", 4, fogTrace.id);
        input(settleFog, "places", 11, fogPlace.id);
        input(settleFog, "history", 5, fogMap[old].id);
        input(settleFog, "surfaces", 10, giMap[old][0].id);
        settleFog.set1f("settled", !fresh && lastMedium == f.medium ? 1 : 0);
        quad();
        lastMedium = f.medium;
        use(clouds, f, cloudTrace);
        size(clouds, cloudMap[now]);
        quad();
        soften(softClouds, f, cloudTrace, cloudMap[now], cloudMap[old], giMap[old][0], !fresh);

        use(light, f, lit);
        inputs(light, "gi", giMap[now]);
        input(light, "clouds", 5, cloudMap[now].id);
        light.set4f("look", cfg.detail, cfg.blood, cfg.dirt, cfg.damp);
        relief(mc);
        quad();
        if (cfg.reflections > .01f) {
            use(gloss, f, glossTrace);
            input(gloss, "lit", 4, lit.id);
            gloss.set1f("reflections", cfg.reflections);
            size(gloss, glossMap[now]);
            quad();
            soften(softGloss, f, glossTrace, glossMap[now], glossMap[old], giMap[old][0], !fresh);
        }
        use(composite, f, hdr);
        input(composite, "gloss", 10, glossMap[now].id);
        input(composite, "lit", 4, lit.id);
        input(composite, "fogMap", 5, fogMap[now].id);
        composite.set1f("reflections", cfg.reflections);
        composite.set1i("stuff", 14);                                   // still bound from relief()
        composite.set1i("paints", 15);
        composite.set1i("reliefs", 20);
        composite.set1i("kinds", 21);
        composite.set1f("windows", churchWindows ? 1 : 0);
        composite.set3f("eyeBlock", (float) (Math.floor(camX) - Math.floor(Math.floor(camX) / 4096) * 4096), (float) Math.floor(camY), (float) (Math.floor(camZ) - Math.floor(Math.floor(camZ) / 4096) * 4096));
        composite.set3f("eyeIn", (float) (camX - Math.floor(camX)), (float) (camY - Math.floor(camY)), (float) (camZ - Math.floor(camZ)));
        input(composite, "mask", 0, giMap[now][0].id);
        quad();

        Target from = hdr;
        for (int i = 0; i < BLOOM; i++) {
            use(down, f, chain[i]);
            input(down, "source", 4, from.id);
            down.set2f("texel", 1f / from.w, 1f / from.h);
            down.set1f("first", i == 0 ? 1 : 0);
            quad();
            from = chain[i];
        }
        for (int i = BLOOM - 2; i >= 0; i--) {
            use(up, f, chainUp[i]);
            input(up, "source", 4, from.id);
            input(up, "sharp", 5, chain[i].id);
            up.set2f("texel", 1f / from.w, 1f / from.h);
            quad();
            from = chainUp[i];
        }

        use(exposure, f, eye[now]);
        input(exposure, "source", 4, chain[2].id);
        input(exposure, "history", 5, eye[old].id);
        exposure.set1f("delta", f.delta);
        exposure.set1f("reset", fresh ? 1 : 0);
        quad();

        use(grade, f, ldr);
        input(grade, "source", 0, hdr.id);
        input(grade, "bloom", 4, from.id);
        input(grade, "exposureMap", 5, eye[now].id);
        grade.set4f("grade", cfg.brightness, cfg.bloom, cfg.desaturation, cfg.contrast);
        grade.set4f("lens", cfg.vignette, cfg.aberration, f.night, cfg.blood);
        quad();

        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, output);
        glViewport(viewport.get(0), viewport.get(1), width, height);
        clock("lens");
        boolean small = Upscale.running();                              // then the film look follows after upscaling
        lens(ldr.id, width, height, small ? 0 : cfg.grain, small ? 0 : cfg.sharpness, !small);
        clock(null);

        prevProj = f.proj;
        prevView = f.view;
        fresh = false;
    }

    private static java.lang.reflect.Field damaged;
    private static final float[] meadow = new float[3];
    private static boolean churchWindows;

    /** The Gothic texture pack: see relief.glsl. */
    private static void relief(Minecraft mc) {
        var pack = com.electrifiedded.archaiclib.haev.client.config.TexturePacks.gothic;
        boolean on = reliefs.bind(GL13.GL_TEXTURE15, GL13.GL_TEXTURE20, GL13.GL_TEXTURE21);
        light.set1i("stuff", 14);
        light.set1i("paints", 15);
        light.set1i("reliefs", 20);
        light.set1i("kinds", 21);
        churchWindows = on;
        light.set3f("carved", on ? 1 : 0, pack.relief, pack.shadows ? 1 : 0);
        if (!on) return;
        volume.bindStuff(GL13.GL_TEXTURE14);
        int grass = net.minecraft.world.biome.BiomeColorHelper.getGrassColorAtPos(mc.world, new BlockPos(camX, camY, camZ));
        for (int i = 0; i < 3; i++) {                                   // slowly, so that borders of biomes do not flash
            float c = (float) Math.pow((grass >> 16 - i * 8 & 255) / 255f, 2.2);
            meadow[i] += (c - meadow[i]) * (meadow[i] == 0 ? 1 : .03f);
        }
        light.set3f("meadow", meadow[0], meadow[1], meadow[2]);
        double x = Math.floor(camX), y = Math.floor(camY), z = Math.floor(camZ);
        light.set3f("eyeBlock", (float) (x - Math.floor(x / 4096) * 4096), (float) y, (float) (z - Math.floor(z / 4096) * 4096));
        light.set3f("eyeIn", (float) (camX - x), (float) (camY - y), (float) (camZ - z));
        int n = 0;
        try {
            if (damaged == null) damaged = net.minecraftforge.fml.common.ObfuscationReflectionHelper.findField(net.minecraft.client.renderer.RenderGlobal.class, "field_72738_E");
            for (Object o : ((java.util.Map<?, ?>) damaged.get(mc.renderGlobal)).values()) {
                BlockPos p = ((net.minecraft.client.renderer.DestroyBlockProgress) o).getPosition();
                if (n < 4) light.set3f("cracked[" + n++ + "]", (float) (p.getX() - x), (float) (p.getY() - y), (float) (p.getZ() - z));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            n = 0;                                                      // no cracks on these blocks then
        }
        while (n < 4) light.set3f("cracked[" + n++ + "]", 1.0e6f, 0, 0);
    }

    private static void clearHistory() {
        glClearColor(0, 0, 0, 1);
        for (Target[] pair : new Target[][]{giMap[0], giMap[1], fogMap, cloudMap, glossMap}) for (Target t : pair) {
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t.id, 0);
            glClear(GL_COLOR_BUFFER_BIT);
        }
    }

    private static void filter(int mode) {
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, mode);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, mode);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    private static int sceneColor, sceneDepth, smoothSampler, exactSampler;

    /** The texture behind an attachment of the bound framebuffer, 0 when it cannot be read as it is. */
    private static int attached(int point) {
        if (GL30.glGetFramebufferAttachmentParameteri(GL30.GL_FRAMEBUFFER, point, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL_TEXTURE) return 0;
        int id = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_FRAMEBUFFER, point, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, id);
        return glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH) == width && glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT) == height ? id : 0;
    }

    private static int sampler(int filter) {
        int s = GL33.glGenSamplers();
        GL33.glSamplerParameteri(s, GL_TEXTURE_MIN_FILTER, filter);
        GL33.glSamplerParameteri(s, GL_TEXTURE_MAG_FILTER, filter);
        GL33.glSamplerParameteri(s, GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL33.glSamplerParameteri(s, GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        return s;
    }

    /** The frame drawn so far is read where it is when possible (nothing writes to it before the last pass), else copied. */
    private static void capture(int target) {
        if (smoothSampler == 0) {
            smoothSampler = sampler(GL_LINEAR);
            exactSampler = sampler(GL_NEAREST);
        }
        sceneColor = sceneDepth = 0;
        if (target != 0 && viewport.get(0) == 0 && viewport.get(1) == 0 && glGetInteger(GL13.GL_SAMPLES) == 0) {
            sceneColor = attached(GL30.GL_COLOR_ATTACHMENT0);
            sceneDepth = attached(GL30.GL_DEPTH_ATTACHMENT);
        }
        copy();
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, sceneColor);
        GL33.glBindSampler(0, smoothSampler);
    }

    private static void copy() {
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        if (sceneColor == 0) {
            glBindTexture(GL_TEXTURE_2D, sceneColor = color);
            glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, viewport.get(0), viewport.get(1), width, height);
        }
        if (sceneDepth != 0) return;
        sceneDepth = depth;
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, depth);
        glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, viewport.get(0), viewport.get(1), width, height);
    }

    private static void allocate(int w, int h) {
        deleteTargets();
        width = w;
        height = h;
        fogScale = WorldShaders.horror.quality > 1 ? 4 : 5;
        fbo = GL30.glGenFramebuffers();
        color = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, color);
        glCopyTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, viewport.get(0), viewport.get(1), w, h, 0);
        filter(GL_LINEAR);
        depth = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, depth);
        glCopyTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT, viewport.get(0), viewport.get(1), w, h, 0);
        filter(GL_NEAREST);
        int half = GL30.GL_RGBA16F;
        lit = new Target(w, h, half);
        hdr = new Target(w, h, half);
        ldr = new Target(w, h, GL_RGBA8);
        linear = new Target(w, h, GL30.GL_RG32F, GL_NEAREST);
        for (int i = 0; i < LIGHTS; i++) {
            giMap[0][i] = new Target(w / 2, h / 2, half);
            giMap[1][i] = new Target(w / 2, h / 2, half);
            giTrace[i] = quarter(giMap[0][0]);
            giSoft[i] = quarter(giMap[0][0]);
            giTemp[i] = quarter(giMap[0][0]);
        }
        for (int i = 0; i < 2; i++) {
            fogMap[i] = new Target(w / fogScale, h / fogScale, half);
            cloudMap[i] = new Target(w / 2, h / 2, half);
            glossMap[i] = new Target(w / 2, h / 2, half);
            eye[i] = new Target(1, 1, half);
        }
        fogTrace = new Target(w / fogScale, h / fogScale, half);
        fogPlace = new Target(w / fogScale, h / fogScale, GL30.GL_R16F);
        cloudTrace = quarter(cloudMap[0]);
        glossTrace = quarter(glossMap[0]);
        for (int i = 0; i < BLOOM; i++) {
            chain[i] = new Target(w >> i + 1, h >> i + 1, GL30.GL_R11F_G11F_B10F);
            chainUp[i] = new Target(w >> i + 1, h >> i + 1, GL30.GL_R11F_G11F_B10F);
        }
        fresh = true;
    }

    private static Target quarter(Target t) { return new Target((t.w + 1) / 2, (t.h + 1) / 2, GL30.GL_RGBA16F); }

    private static void delete(Target... targets) {
        for (int i = 0; i < targets.length; i++) if (targets[i] != null) {
            glDeleteTextures(targets[i].id);
            targets[i] = null;
        }
    }

    private static void deleteTargets() {
        if (fbo == 0) return;
        GL30.glDeleteFramebuffers(fbo);
        glDeleteTextures(color);
        glDeleteTextures(depth);
        fbo = color = depth = width = height = 0;
        delete(lit, hdr, ldr);
        delete(linear, fogTrace, fogPlace, cloudTrace, glossTrace);
        delete(giTrace);
        delete(glossMap);
        fogTrace = fogPlace = cloudTrace = glossTrace = linear = lit = hdr = ldr = null;
        delete(giSoft);
        delete(giTemp);
        delete(giMap[0]);
        delete(giMap[1]);
        delete(fogMap);
        delete(cloudMap);
        delete(eye);
        delete(chain);
        delete(chainUp);
    }

    private static void release() {
        for (ShaderProgram p : ALL) p.delete();
        loaded = valid = inWorld = false;
        deleteTargets();
        volume.delete();
        reliefs.delete();
        if (noise != 0) glDeleteTextures(noise);
        noise = 0;
        prevProj = prevView = null;
    }
}
