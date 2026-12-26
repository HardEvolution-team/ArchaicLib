package com.electrifiedded.archaiclib.haev.client.explosion;

import com.electrifiedded.archaiclib.haev.api.explosion.ExplosionFxNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.SoundCategory;
import net.minecraft.world.World;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.FOVUpdateEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.Random;

/** Client-only explosion lifetime, acoustic arrival and bounded particle simulation. Units are metres/seconds. */
@SideOnly(Side.CLIENT)
public final class ExplosionFx {
    static final int CAPACITY = 60_000, MAX_BURSTS = 16;
    static final int SMOKE = 0, FIRE = 1, SPARK = 2, CAP = 3, STEM = 4, DUST = 5, WILSON = 6, DEBRIS = 7, SHOCK_DUST = 8, EJECTA = 9;
    static final int LOBES = 18;
    static final float FRONT_SPEED = 343;
    static final float STEP = 1f / 20f;
    static final Burst[] BURSTS = new Burst[MAX_BURSTS];
    static final Particle[] PARTICLES = new Particle[CAPACITY];
    private static final ExplosionFx EVENTS = new ExplosionFx();
    private static final ExplosionRenderer RENDERER = new ExplosionRenderer();
    private static final int[] FREE = new int[CAPACITY];
    private static int freeCount = CAPACITY;
    static final int[][] activeIds = new int[2][CAPACITY];
    static final int[] activeCounts = new int[2];
    private static boolean initialized;
    private static World world;
    private static float kick, kickVelocity, previousKick, punch, punchVelocity, previousPunch;

    static {
        for (int i = 0; i < MAX_BURSTS; i++) BURSTS[i] = new Burst();
        for (int i = 0; i < CAPACITY; i++) { PARTICLES[i] = new Particle(); FREE[i] = i; }
    }

    private ExplosionFx() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        ExplosionFxNetwork.clientHook = ExplosionFx::spawn;
        MinecraftForge.EVENT_BUS.register(EVENTS);
    }

    /** Called on the client thread by the network hook. Seed affects geometry, wind and spark velocities. */
    public static void spawn(double x, double y, double z, float yieldTons, float radius, long seed) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Float.isFinite(yieldTons) || !Float.isFinite(radius) || yieldTons <= 0 || radius <= 0) return;
        if (world != mc.world) clear(mc.world);
        int slot = 0;
        for (int i = 0; i < MAX_BURSTS; i++) {
            if (!BURSTS[i].active) { slot = i; break; }
            if (BURSTS[i].age > BURSTS[slot].age) slot = i;
        }
        for (int m = 0; m < activeIds.length; m++)
            for (int k = activeCounts[m] - 1; k >= 0; k--)
                if (PARTICLES[activeIds[m][k]].owner == slot) release(m, k);
        Burst b = BURSTS[slot];
        b.active = true; b.x = x; b.y = y; b.z = z; b.radius = yieldTons >= 50 ? radius * 2.5f : radius;
        b.nuclear = yieldTons >= 50; b.age = 0; b.sounded = false; b.arrived = false;
        b.arrival = -1; b.pressure = 0;
        b.plumeX = b.previousPlumeX = x; b.plumeY = b.previousPlumeY = y;
        b.plumeZ = b.previousPlumeZ = z; b.plumeVelocity = 0; b.heat = 1;
        b.plumeRadius = Math.max(.5f, b.radius * .025f);
        b.terrain.reset(x, y, z, b.radius);
        b.terrain.refresh(mc.world, 256);
        b.groundY = Math.min((float) y, b.terrain.height(x, z));
        // Burst height decides the shape: on the ground a crater, jets and a mushroom; in free air a sphere.
        float height = (float) y - b.groundY;
        b.contact = 1 - smooth((height - radius * .12f) / (radius * .35f));
        float nearGround = 1 - smooth((height - radius * .5f) / radius);
        b.water = mc.world.getBlockState(new net.minecraft.util.math.BlockPos(x, y, z)).getMaterial()
                == net.minecraft.block.material.Material.WATER;
        // Froude scaling: buoyant rise time ~ sqrt(L / g), so every yield looks the same, only larger and slower.
        b.riseTime = 2.2f * (float) Math.sqrt(b.radius / 9.81f) + 2;
        b.roll = 0;
        b.scale = (float) Math.sqrt(b.radius / 8);
        b.duration = b.nuclear ? Math.min(120, 60 + (float) Math.log10(yieldTons / 50 + 1) * 16) : Math.min(32, 11 * b.scale);
        Random random = new Random(seed);
        b.windX = (random.nextFloat() - .5f) * Math.min(12, 1 + .018f * b.radius);
        b.windZ = (random.nextFloat() - .5f) * Math.min(12, 1 + .018f * b.radius);
        for (int i = 0; i < LOBES; i++) {
            // Stratified in azimuth: a fireball bursts out in a few unequal lobes, dirt in a few unequal jets.
            float a = (i * .618034f + random.nextFloat() * .25f) * (float) (Math.PI * 2);
            float roll = random.nextFloat();
            float up = (-1 + 2 * roll) * (1 - b.contact) + (-.05f + roll) * b.contact, flat = (float) Math.sqrt(1 - up * up);
            b.lobeX[i] = (float) Math.cos(a) * flat; b.lobeY[i] = up; b.lobeZ[i] = (float) Math.sin(a) * flat;
            b.lobeLength[i] = .68f + .55f * random.nextFloat();
            float elevation = .65f + .8f * random.nextFloat();
            b.jetX[i] = (float) (Math.cos(a) * Math.cos(elevation)); b.jetY[i] = (float) Math.sin(elevation);
            b.jetZ[i] = (float) (Math.sin(a) * Math.cos(elevation));
        }
        updateCloud(b);
        double distance = mc.player == null ? 0 : mc.player.getDistance(x, y, z);
        // More detail close up; keep a readable silhouette at the packet's maximum viewing range.
        float lod = (float) Math.max(.18, Math.min(1, radius * 3 / Math.max(1, distance)));
        lod *= switch (mc.gameSettings.particleSetting) { case 2 -> .20f; case 1 -> .55f; default -> 1f; };
        // Reserve room for every layer even when several bursts overlap.
        lod = Math.min(lod, freeCount / (b.nuclear ? 13900f : 2200f));
        emit(slot, b.nuclear ? CAP : SMOKE, (int) ((b.nuclear ? 5200 : 560) * lod), random);
        float dry = b.water ? 0 : 1;
        emit(slot, FIRE, (int) ((b.nuclear ? 900 : 240) * lod * dry), random);
        emit(slot, SPARK, (int) ((b.nuclear ? 900 : 260) * lod * dry), random);
        emit(slot, DEBRIS, (int) ((b.nuclear ? 400 : 140) * lod * b.contact), random);
        emit(slot, DUST, (int) ((b.nuclear ? 2600 : 340) * lod * b.contact * dry), random);
        emit(slot, SHOCK_DUST, (int) ((b.nuclear ? 900 : 200) * lod * nearGround * dry), random);
        // Under water the thrown column is spray even without touching the bottom.
        emit(slot, b.nuclear ? STEM : EJECTA, (int) ((b.nuclear ? 2200 : 420) * lod * (b.water ? 1 : b.contact)), random);
        if (b.nuclear) emit(slot, WILSON, (int) (700 * lod), random);
    }

    private static void emit(int owner, int kind, int count, Random random) {
        Burst b = BURSTS[owner];
        for (int i = 0; i < count && freeCount > 0; i++) {
            int id = FREE[--freeCount];
            // Smoke and flame share one depth-sorted batch, so soot can hide the fire behind it.
            int material = kind == SPARK ? 1 : 0;
            activeIds[material][activeCounts[material]++] = id;
            Particle p = PARTICLES[id];
            p.live = true; p.owner = owner; p.kind = kind;
            p.a = random.nextFloat() * (float) (Math.PI * 2);
            p.b = random.nextFloat() * (float) (Math.PI * 2);
            p.c = random.nextFloat(); p.d = random.nextFloat();
            p.noise = random.nextFloat() * 100;
            p.lobe = random.nextInt(LOBES);
            p.delay = kind == WILSON ? .35f + p.d * .3f : 0;
            p.life = switch (kind) {
                case FIRE -> b.nuclear ? b.riseTime * (.5f + p.c * .7f) : b.scale * (.35f + p.c * .75f);
                case SPARK -> 1 + p.c * (b.nuclear ? 7 : 2);
                case DEBRIS -> 15 + p.c * 15;
                case DUST -> b.nuclear ? 25 + p.c * 30 : b.scale * (4 + p.d * 5);
                case WILSON -> 2.5f + p.c * 2.5f;
                case EJECTA -> b.scale * (1.3f + p.d * 1.7f);
                case CAP, STEM -> b.duration * (.72f + .28f * p.d);
                default -> b.duration * (.6f + .4f * p.d);
            };
            p.baseSize = b.radius * switch (kind) {
                case SPARK -> b.nuclear ? .0007f + p.d * .0014f : .0015f + p.d * .003f;
                case DEBRIS -> b.nuclear ? .002f + p.d * .004f : .004f + p.d * .009f;
                case FIRE -> b.nuclear ? .026f + p.d * .034f : .085f + p.d * .085f;
                case STEM -> .025f + p.d * .045f;
                case EJECTA -> .032f + (1 - p.c) * .055f;
                case WILSON -> .03f + p.d * .03f;
                case CAP -> .024f + p.d * .042f;
                case SMOKE -> .085f + p.d * .10f;
                default -> b.nuclear ? .035f + p.d * .05f : .10f + p.d * .12f;
            };
            initialize(p, b);
            p.fade = 1; p.phase = -1; p.phase0 = 0; p.nx = p.nz = 0; p.ny = .3f;
            if (!ballistic(p)) place(p, b);
            p.px = p.x; p.py = p.y; p.pz = p.z;
        }
    }

    // Reverse iteration means the swapped-in particle has already been processed.
    private static void release(int m, int k) {
        int id = activeIds[m][k];
        activeIds[m][k] = activeIds[m][--activeCounts[m]];
        PARTICLES[id].live = false;
        FREE[freeCount++] = id;
    }

    private static void clear(World next) {
        world = next; freeCount = CAPACITY;
        java.util.Arrays.fill(activeCounts, 0);
        kick = kickVelocity = previousKick = punch = punchVelocity = previousPunch = 0;
        for (int i = 0; i < CAPACITY; i++) { PARTICLES[i].live = false; FREE[i] = i; }
        for (Burst b : BURSTS) b.active = false;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world != world) clear(mc.world);
        if (mc.world == null || mc.isGamePaused()) return;
        previousKick = kick; previousPunch = punch;
        // Critically damped view recoil; only camera angles/FOV are affected, never entity motion.
        for (int j = 0; j < 4; j++) {
            float dt = STEP / 4;
            kickVelocity += (-64 * kick - 16 * kickVelocity) * dt;
            punchVelocity += (-100 * punch - 20 * punchVelocity) * dt;
            kick += kickVelocity * dt; punch += punchVelocity * dt;
        }
        for (Burst b : BURSTS) if (b.active) {
            b.terrain.refresh(mc.world, 256);
            b.age += STEP;
            b.previousPlumeX = b.plumeX; b.previousPlumeY = b.plumeY; b.previousPlumeZ = b.plumeZ;
            // Roll rate decays as the vortex ring loses its heat: about half a turn over the cloud's life.
            if (b.nuclear) b.roll += 1.4f / b.riseTime * (float) Math.exp(-b.age / (2 * b.riseTime)) * STEP;
            updateCloud(b);
            if (mc.player != null) {
                double distance = mc.player.getDistance(b.x, b.y, b.z);
                if (!b.sounded && b.age >= distance / FRONT_SPEED) {
                    b.sounded = true;
                    // Attenuation is explicit: vanilla's 16-block rolloff silences distant large blasts.
                    float gain = (float) Math.min(1, b.radius * 2 / Math.max(1, distance));
                    mc.getSoundHandler().playSound(new PositionedSoundRecord(SoundEvents.ENTITY_GENERIC_EXPLODE.getSoundName(),
                            SoundCategory.BLOCKS, gain, b.nuclear ? .5f : .85f, false, 0,
                            net.minecraft.client.audio.ISound.AttenuationType.NONE, (float) b.x, (float) b.y, (float) b.z));
                }
                if (!b.arrived && b.age * FRONT_SPEED >= distance) {
                    b.arrived = true;
                    b.arrival = b.age;
                    b.pressure = (float) Math.min(3.5, b.radius / Math.max(b.radius * .25, distance));
                    kickVelocity -= b.pressure * 18;
                    punchVelocity += b.pressure * .55f;
                }
            }
            if (b.age > Math.max(b.duration + 5, b.radius * 4 / FRONT_SPEED + 3)) b.active = false;
        }
        for (int m = 0; m < activeIds.length; m++) for (int k = activeCounts[m] - 1; k >= 0; k--) {
            Particle p = PARTICLES[activeIds[m][k]];
            Burst b = BURSTS[p.owner];
            if (!b.active || b.age - p.delay >= p.life) { release(m, k); continue; }
            p.px = p.x; p.py = p.y; p.pz = p.z;
            if (b.age < p.delay) continue;
            if (ballistic(p)) integrate(p, b); else place(p, b);
        }
    }

    /** Cloud geometry for the burst's current age. All lengths scale with the visual radius, times with its buoyant time. */
    private static void updateCloud(Burst b) {
        float t = b.age, tau = b.riseTime, rv = b.radius;
        if (!b.nuclear) {
            float q = b.scale;
            float slow = 1 - (float) Math.exp(-t / (4 * q));
            b.plumeX = b.x + b.windX * t * .25f; b.plumeZ = b.z + b.windZ * t * .25f;
            b.fireRadius = rv * .46f * (1 - (float) Math.exp(-t / (.085f * q)));
            b.rise = rv * 1.7f * (1 - (float) Math.exp(-t / (3.4f * q))) * (.15f + .85f * b.contact);
            b.widen = slow;
            b.plumeRadius = Math.max(.5f, b.fireRadius * (1 + .8f * slow));
            b.plumeY = b.y + b.fireRadius * .35f + b.rise * .7f;
            b.heat = (float) Math.exp(-t / (.45f * q));
            return;
        }
        float rise = 1 - (float) Math.exp(-t / tau);
        float height = rv * 1.05f * (.3f + .7f * b.contact);
        b.plumeX = b.x + b.windX * t * .35f;
        b.plumeZ = b.z + b.windZ * t * .35f;
        b.plumeY = b.y + height * rise;
        b.plumeVelocity = height / tau * (1 - rise);
        b.fireRadius = rv * .16f * (1 - (float) Math.exp(-t / Math.max(.15f, tau * .035f)));
        b.ringRadius = rv * .46f * (.22f + .78f * (1 - (float) Math.exp(-t / (tau * .8f))));
        b.tube = b.ringRadius * (.62f - .12f * rise);
        b.morph = smooth((t - tau * .1f) / (tau * .6f));
        b.stemGrow = smooth(t / (tau * .5f));
        b.heat = (float) Math.exp(-t / (tau * .6f));
        b.plumeRadius = b.ringRadius + b.tube;
    }

    /** Only solid fragments are integrated; all gas follows analytic paths. */
    private static boolean ballistic(Particle p) { return p.kind == SPARK || p.kind == DEBRIS; }

    /**
     * Positions a cloud particle analytically. A force-driven vortex ring is unstable at large scale (particles get flung
     * through the core and spin); here each particle sits at fixed torus coordinates that rotate slowly in the poloidal
     * plane, so the silhouette is a mushroom at any yield. nx/ny/nz is the outward normal of the whole cloud at the particle
     * (length 0 in the core .. 1 at the surface): the shader lights the cloud as one body with it.
     */
    private static void place(Particle p, Burst b) {
        float t = Math.max(0, b.age - p.delay), tau = b.riseTime;
        float cos = (float) Math.cos(p.a), sin = (float) Math.sin(p.a);
        double ox, oy, oz;
        if (p.kind == DUST || p.kind == SHOCK_DUST) { placeDust(p, b, t, cos, sin); return; }
        if (!b.nuclear) { placeBlast(p, b, t, cos, sin); return; }
        switch (p.kind) {
            case STEM -> {
                // Slow updraft along the column; a particle that wraps to the base is not interpolated across.
                p.phase0 += .22f / tau * (float) Math.exp(-t / (3 * tau)) * STEP;
                float h = (p.c + p.phase0) % 1f;
                if (h < p.phase) p.px = Double.NaN;
                p.phase = h;
                double top = b.plumeY - b.tube * .55f;
                double length = Math.max(0, top - b.groundY) * b.stemGrow;
                float s = (float) Math.sqrt(p.d);
                // Narrow column with a dusty flare at the base and a collar flaring into the cap.
                float collar = Math.max(0, (h - .78f) / .22f);
                float r = b.ringRadius * (.13f + .5f * (float) Math.exp(-h * 9) + .35f * collar * collar) * s;
                float angle = p.a + t * .02f;
                double axisX = (b.plumeX - b.x) * h, axisZ = (b.plumeZ - b.z) * h;
                ox = axisX + Math.cos(angle) * r;
                oz = axisZ + Math.sin(angle) * r;
                oy = b.groundY + h * length - b.y;
                p.fade = smooth(h / .05f) * (1 - smooth((h - .9f) / .1f)) * Math.min(1, (float) length / Math.max(1, b.tube));
                p.temperature = .45f * b.heat * h * h;
                p.nx = (float) Math.cos(angle) * s; p.nz = (float) Math.sin(angle) * s; p.ny = -.25f * collar;
            }
            case WILSON -> {
                // Condensation dome in the rarefaction behind the front: a thin, short-lived shell.
                float u = Math.min(1, t / p.life);
                float elevation = .15f + 1.2f * p.d;
                float r = b.radius * (.38f + .22f * u) * (.94f + .12f * p.c);
                ox = cos * Math.cos(elevation) * r;
                oz = sin * Math.cos(elevation) * r;
                oy = Math.sin(elevation) * r * .7f + b.radius * .05f;
                p.fade = (float) Math.sin(Math.PI * u);
                p.temperature = 0;
                p.nx = cos * .6f; p.ny = .6f; p.nz = sin * .6f;
            }
            default -> {
                boolean fire = p.kind == FIRE;
                float s = (float) Math.sqrt(p.c) * (fire ? .55f : 1);
                // Core turns faster than the rim, as in a real vortex ring (top moves outwards).
                float theta = p.b - b.roll * (1.25f - .5f * s);
                float rho = b.ringRadius + b.tube * s * (float) Math.cos(theta);
                float up = (float) Math.sin(theta), out = rho / (b.ringRadius + b.tube);
                // Domed, lumpy crown over a flatter underside.
                float lump = 1 + .16f * (float) (Math.sin(p.a * 5 + b.windX * 9) * Math.sin(theta * 2 + p.a * 3)
                        + .7 * Math.sin(p.a * 9 + theta * 3 + b.windZ * 7));
                float h = b.tube * (s * lump * up * (up > 0 ? .85f : .6f) + .42f * (1 - out * out));
                float v = 2 * p.d - 1, horizontal = (float) Math.sqrt(1 - v * v), rs = b.fireRadius * (float) Math.cbrt(p.c)
                        * (1 + .14f * (float) (Math.sin(p.a * 4 + b.windX * 5 + v * 4) + Math.sin(p.a * 7 - v * 6 + b.windZ * 5)));
                // No ground, no inflow from below: the cloud never rolls into a torus and just swells as a ball.
                float m = b.morph * b.contact;
                rs += (b.ringRadius * (float) Math.cbrt(p.c) - rs) * b.morph * (1 - b.contact);
                ox = b.plumeX - b.x + cos * (horizontal * rs * (1 - m) + rho * m);
                oz = b.plumeZ - b.z + sin * (horizontal * rs * (1 - m) + rho * m);
                oy = b.plumeY - b.y + v * rs * (1 - m) + h * m;
                // Billowing: smooth per-particle drift, a fraction of the tube, slow compared with the cloud scale.
                float amp = b.tube * .16f * m, w = .9f / tau;
                ox += amp * Math.sin(p.noise + t * w);
                oy += amp * .7f * Math.sin(p.noise * 1.7f + t * w * 1.3f);
                oz += amp * Math.cos(p.noise * 1.3f + t * w * .8f);
                p.temperature = fire ? (float) Math.exp(-t / (tau * .35f))
                        : 2.3f * (float) Math.exp(-t / (tau * .30f)) * (1 - .5f * s);
                p.fade = 1;
                float ring = (float) Math.cos(theta);
                p.nx = cos * (horizontal * (1 - m) + ring * m) * s; p.nz = sin * (horizontal * (1 - m) + ring * m) * s;
                p.ny = (v * (1 - m) + up * m) * s;
            }
        }
        p.x = b.x + ox; p.y = b.y + oy; p.z = b.z + oz;
        if (Double.isNaN(p.px)) { p.px = p.x; p.py = p.y; p.pz = p.z; }
    }

    /** Terrain-hugging dust: the base surge / skirt that rolls outwards, and dust kicked up in place by the front. */
    private static void placeDust(Particle p, Burst b, float t, float cos, float sin) {
        float r, lift, q = b.nuclear ? b.riseTime * .5f : b.scale;
        if (p.kind == SHOCK_DUST) {
            float spread = 1 - (float) Math.exp(-t / q);
            r = p.delay * FRONT_SPEED + b.radius * .06f * spread;
            lift = b.radius * .03f * p.d * spread;
        } else {
            float grow = 1 - (float) Math.exp(-t / (b.nuclear ? b.riseTime * .8f : .4f * q));
            r = b.radius * (b.nuclear ? .08f + .62f * (float) Math.sqrt(p.c) * grow : .10f + (.35f + .95f * p.c) * grow);
            // The leading edge curls up higher than the thin sheet behind it.
            lift = b.radius * (b.nuclear ? .085f : .16f) * p.d * grow * (.35f + .65f * p.c);
        }
        // Fingers instead of a compass-drawn disc: the front runs further in some directions, and its rim is thin.
        float finger = 1 + .16f * (float) (Math.sin(p.a * 3 + b.windX * 11) + .8 * Math.sin(p.a * 7 + b.windZ * 13)
                + .6 * Math.sin(p.a * 13 + b.windX * 17));
        if (p.kind == DUST) { r *= finger; lift *= finger * finger; p.fade = 1 - .8f * smooth((p.c - .35f) / .65f); }
        double drift = t * (p.kind == DUST ? .15 : .08);
        p.x = b.x + cos * r + b.windX * drift; p.z = b.z + sin * r + b.windZ * drift;
        // Follow the ground softly: it drops under the dust while the crater is being cut.
        p.support += (b.terrain.height(p.x, p.z) - p.support) * .25f;
        p.y = p.support + p.baseSize * .25f + lift;
        p.nx = cos * .45f; p.nz = sin * .45f; p.ny = .35f + .45f * p.d;
        p.temperature = 0;
    }

    /** Conventional charge: lobed fireball turning into a leaning soot column, and jets of thrown dirt. */
    private static void placeBlast(Particle p, Burst b, float t, float cos, float sin) {
        float q = b.scale;
        if (p.kind == EJECTA) {
            // Dirt jets: drag-limited throw, then the fines settle at a few metres per second.
            float td = .42f * q, e = 1 - (float) Math.exp(-t / td);
            float reach = b.radius * (.30f + 1.45f * p.c) * b.lobeLength[p.lobe] * e, jitter = .015f + .06f * p.d;
            float fall = 4.2f * q * (t - td * e);
            p.x = b.x + (b.jetX[p.lobe] + cos * jitter) * reach + b.windX * t * .1f;
            p.z = b.z + (b.jetZ[p.lobe] + sin * jitter) * reach + b.windZ * t * .1f;
            p.y = b.y + b.jetY[p.lobe] * reach - fall;
            float ground = b.terrain.height(p.x, p.z);
            p.fade = smooth((float) (p.y - ground) / (b.radius * .06f) + .6f);
            p.y = Math.max(p.y, ground);
            p.temperature = .55f * (float) Math.exp(-t / (.12f * q)) * (1 - p.c);
            // Direction of flight; its length is how far the puff is drawn out along the jet.
            float speed = reach / Math.max(.05f, e) * (1 - e) / td;
            float vx = b.jetX[p.lobe] * speed, vy = b.jetY[p.lobe] * speed - 4.2f * q * e, vz = b.jetZ[p.lobe] * speed;
            float stretch = (1 + 2.4f * (float) Math.exp(-t / (.9f * q))) / (float) Math.sqrt(vx * vx + vy * vy + vz * vz + 1e-4f);
            p.nx = vx * stretch; p.ny = vy * stretch; p.nz = vz * stretch;
            return;
        }
        boolean fire = p.kind == FIRE;
        float v = 2 * p.d - 1, horizontal = (float) Math.sqrt(1 - v * v);
        // Ground bursts break out in unequal lobes; a free-air burst is an even sphere of the parcel's own direction.
        float k = b.contact, free = 1.25f * (1 - k);
        float dx = (b.lobeX[p.lobe] + cos * horizontal * .55f) * k + cos * horizontal * free;
        float dy = (b.lobeY[p.lobe] + v * .55f) * k + v * free;
        float dz = (b.lobeZ[p.lobe] + sin * horizontal * .55f) * k + sin * horizontal * free;
        float length = 1 + (b.lobeLength[p.lobe] - 1) * k;
        float f = (float) Math.cbrt(p.c) * (fire ? .92f : 1);
        float radius = b.fireRadius * length * f;
        // How far a parcel is carried by the thermal: the hottest form the head, the rest trail behind as a column.
        float carried = fire ? .45f + .4f * p.b / 6.2832f : .06f + .94f * (float) Math.pow(p.b / 6.2832f, .6);
        carried = .5f + (carried - .5f) * k;
        float wide = 1 + b.widen * (1.0f * carried * carried - .45f * (1 - carried)) * k;
        float amp = b.radius * .075f * (1 - (float) Math.exp(-t / q)), w = 1.1f / q;
        p.x = b.x + dx * radius * wide + b.windX * t * (.10f + .22f * carried) + amp * Math.sin(p.noise + t * w);
        p.z = b.z + dz * radius * wide + b.windZ * t * (.10f + .22f * carried) + amp * Math.cos(p.noise * 1.3f + t * w * .8f);
        p.y = b.y + dy * radius * (1 + .35f * b.widen * k) + b.rise * carried + amp * .8f * Math.sin(p.noise * 1.7f + t * w * 1.3f);
        p.y = Math.max(p.y, b.groundY + p.baseSize * .3f);
        p.temperature = (float) Math.exp(-t / (q * (fire ? .34f + .3f * p.c : .16f + .22f * (1 - f))));
        p.nx = dx * f * .8f; p.ny = dy * f * .8f; p.nz = dz * f * .8f;
        // Lone parcels at the very tips would read as balls: let them dissolve first.
        float tip = f * length * (.6f + .4f * carried);
        p.fade = 1 - .85f * smooth((tip - .62f) / .4f) * (fire ? .5f : 1);
    }

    private static float smooth(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private static void initialize(Particle p, Burst b) {
        float cos = (float) Math.cos(p.a), sin = (float) Math.sin(p.a);
        float vertical = 2 * p.d - 1, horizontal = (float) Math.sqrt(1 - vertical * vertical);
        float spread = b.radius * .025f * (float) Math.cbrt(p.c);
        p.x = b.x + cos * horizontal * spread;
        p.z = b.z + sin * horizontal * spread;
        p.y = Math.max(b.y + vertical * spread, b.terrain.height(p.x, p.z) + .12);
        float speed = b.nuclear ? Math.min(280, b.radius * (.12f + p.c * .32f)) : (float) Math.sqrt(b.radius) * (2 + p.c * 8);
        p.vx = cos * horizontal * speed; p.vz = sin * horizontal * speed;
        p.vy = vertical * speed;
        p.temperature = p.kind == FIRE || p.kind == CAP || p.kind == SMOKE ? 1 : p.kind == STEM ? .12f : 0;
        p.resting = false;
        if (p.kind == DEBRIS || p.kind == SPARK) {
            p.vy = Math.abs(p.vy) + speed * .2f;
        }
        // Material is lifted locally by the pressure front, not dragged at Mach 1.
        if (p.kind == SHOCK_DUST) {
            p.delay = b.radius * (.15f + (float) Math.sqrt(p.c) * (b.nuclear ? 1.5f : 1.7f)) / FRONT_SPEED;
            p.life = b.nuclear ? 8 + p.d * 14 : b.scale * (1.5f + p.d * 3);
        }
        p.support = b.terrain.height(p.x, p.z);
    }

    private static void integrate(Particle p, Burst b) {
        float support = b.terrain.height(p.x, p.z);
        // Reconcile a newly sampled column without treating an arriving cache value as a wall teleport.
        if (support > p.support + .5f && p.y < p.support + .65) {
            p.y = support + .12; p.py = p.y;
        }
        p.support = support;
        if (p.resting) {
            // Destruction packets can remove the supporting surface after a fragment settles.
            if (p.y <= b.terrain.height(p.x, p.z) + .18) return;
            p.resting = false;
        }
        b.terrain.prefetch(p.x + p.vx * STEP * 3, p.z + p.vz * STEP * 3);
        float cell = b.terrain.cellSize(p.x, p.z);
        float speed = (float) Math.sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz);
        int steps = Math.min(32, Math.max(2, (int) Math.ceil(speed * STEP / Math.min(.45f, cell * .4f))));
        float dt = STEP / steps;
        for (int j = 0; j < steps; j++) {
            p.temperature *= 1 / (1 + dt / (b.nuclear ? 13 : 1.7f));
            double dx = p.x - b.plumeX, dz = p.z - b.plumeZ;
            float dy = (float) (p.y - b.plumeY), airX = b.windX, airY = 0, airZ = b.windZ;
            // Analytic curl of a smooth three-component sinusoidal vector potential.
            // Spatial derivatives give a divergence-free field, without finite-difference objects/noise arrays.
            float scale = 1 / Math.max(2, b.plumeRadius * .12f);
            float nx = (float) dx * scale, ny = dy * scale, nz = (float) dz * scale;
            float time = b.age * .65f + b.windX * .13f;
            float turbulence = Math.min(4, (float) Math.sqrt(b.radius) * .12f) * (.1f + b.heat);
            airX += turbulence * (float) (Math.cos(ny + time) - Math.sin(nz * 1.3f - time) * 1.3);
            airY += turbulence * (float) (Math.cos(nz + time * .7) - Math.sin(nx * 1.1f + time) * 1.1);
            airZ += turbulence * (float) (Math.cos(nx - time) - Math.sin(ny * 1.2f + time * .5) * 1.2);
            float rx = p.vx - airX, ry = p.vy - airY, rz = p.vz - airZ;
            float relative = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
            float drag = .006f * relative;
            // Implicit quadratic drag stays dissipative even for a very large initial yield.
            float damping = 1 / (1 + drag * dt);
            p.vx = airX + rx * damping; p.vz = airZ + rz * damping;
            p.vy = airY + ry * damping;
            p.vy += (p.temperature * 2 - 9.81f) * dt;
            collide(p, b, dt);
        }
    }

    private static void collide(Particle p, Burst b, float dt) {
        ExplosionTerrain terrain = b.terrain;
        float ground = terrain.height(p.x, p.z), cell = terrain.cellSize(p.x, p.z);
        double nx = p.x + p.vx * dt, nz = p.z + p.vz * dt;
        double ny = p.y + p.vy * dt;
        float top = terrain.obstacle(nx, nz);
        float nextGround = terrain.height(nx, nz);
        if (ny > Math.max(nextGround, top) + .12) {
            p.x = nx; p.y = ny; p.z = nz;
            return;
        }
        float sx = (terrain.height(p.x + cell, p.z) - terrain.height(p.x - cell, p.z)) / (2 * cell);
        float sz = (terrain.height(p.x, p.z + cell) - terrain.height(p.x, p.z - cell)) / (2 * cell);
        if (top > p.y + .45 && top > ground + .65f && ny < top) {
            // Reject the blocked normal component, retain tangential flow to spill around walls.
            float hx = terrain.obstacle(nx, p.z), hz = terrain.obstacle(p.x, nz);
            if (hx > p.y + .45) { nx = p.x; p.vx *= -.32f; }
            if (hz > p.y + .45) { nz = p.z; p.vz *= -.32f; }
            if (nx != p.x && nz != p.z) {
                if (Math.abs(p.vx) > Math.abs(p.vz)) { nx = p.x; p.vx *= -.15f; }
                else { nz = p.z; p.vz *= -.15f; }
            }
        }
        nextGround = terrain.height(nx, nz);
        if (ny < nextGround + .12 && nextGround <= p.y + .65) {
            ny = nextGround + .12;
            float inverse = 1 / (float) Math.sqrt(1 + sx * sx + sz * sz);
            float normalX = -sx * inverse, normalY = inverse, normalZ = -sz * inverse;
            float impact = p.vx * normalX + p.vy * normalY + p.vz * normalZ;
            if (impact < 0) {
                float restitution = .34f;
                p.vx -= (1 + restitution) * impact * normalX;
                p.vy -= (1 + restitution) * impact * normalY;
                p.vz -= (1 + restitution) * impact * normalZ;
            }
            float friction = 1 / (1 + 4.5f * dt);
            p.vx *= friction; p.vz *= friction;
            if (Math.abs(p.vy) < .65 && p.vx * p.vx + p.vz * p.vz < .18 && sx * sx + sz * sz < .16) {
                p.resting = true; p.vx = p.vy = p.vz = 0;
            }
        }
        p.x = nx; p.y = ny; p.z = nz;
    }

    /** Mixin hook: snapshot scene depth before vanilla clouds are drawn. */
    public static void beforeClouds() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world != world || world == null) return;
        // Below y=128 vanilla draws clouds before terrain: the depth buffer is still empty there,
        // so that call must not be snapshotted (render() copies the full depth at RenderWorldLast).
        Entity view = mc.getRenderViewEntity();
        if (view == null || view.posY + view.getEyeHeight() < 128.0D) return;
        RENDERER.captureDepth();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void render(RenderWorldLastEvent event) {
        if (Minecraft.getMinecraft().world == world && world != null) RENDERER.render(event.getPartialTicks());
    }

    @SubscribeEvent
    public void camera(EntityViewRenderEvent.CameraSetup event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.world != world) return;
        float partial = mc.isGamePaused() ? 1 : (float) event.getRenderPartialTicks();
        float pitch = previousKick + (kick - previousKick) * partial, yaw = 0, roll = 0;
        for (Burst b : BURSTS) if (b.active && b.arrived) {
            float t = Math.max(0, b.age - STEP + partial * STEP - b.arrival);
            float decay = b.pressure * (float) Math.exp(-t / (b.nuclear ? 2.8f : .7f));
            float rumble = b.nuclear ? (float) Math.sin(t * 12) * .65f : 0;
            float noise = (float) (Math.sin(t * 71 + b.windX) * .25 + Math.sin(t * 107 + b.windZ) * .12);
            pitch += decay * ((float) Math.sin(t * 39) * .45f + rumble + noise);
            yaw += decay * (float) Math.sin(t * 47) * .25f;
            roll += decay * ((float) Math.sin(t * 31) * .4f + rumble * .35f);
            double dx = mc.player.posX - b.x, dz = mc.player.posZ - b.z;
            double distance = Math.sqrt(dx * dx + dz * dz + 1);
            double heading = Math.toRadians(event.getYaw());
            float blastWind = b.pressure * (float) (t * Math.exp(-t / .65)) * 2;
            yaw += blastWind * (float) ((dx * Math.cos(heading) + dz * Math.sin(heading)) / distance);
            pitch += blastWind * .35f;
        }
        event.setPitch(event.getPitch() + pitch);
        event.setYaw(event.getYaw() + yaw);
        event.setRoll(event.getRoll() + roll);
    }

    @SubscribeEvent
    public void fov(FOVUpdateEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.getEntity() != mc.player || mc.world != world) return;
        float partial = mc.isGamePaused() ? 1 : mc.getRenderPartialTicks();
        float amount = previousPunch + (punch - previousPunch) * partial;
        event.setNewfov(event.getNewfov() * (1 + Math.min(.075f, Math.max(0, amount))));
    }

    static final class Burst {
        boolean active, nuclear, sounded, arrived, water;
        /** 1 = charge touching the ground, 0 = free-air burst. */
        float contact;
        double x, y, z;
        float radius, age, duration, windX, windZ, heat, plumeVelocity, plumeRadius, arrival, pressure;
        float riseTime, ringRadius, tube, fireRadius, morph, roll, stemGrow, groundY, scale, rise, widen;
        final float[] lobeX = new float[LOBES], lobeY = new float[LOBES], lobeZ = new float[LOBES], lobeLength = new float[LOBES];
        final float[] jetX = new float[LOBES], jetY = new float[LOBES], jetZ = new float[LOBES];
        double plumeX, plumeY, plumeZ, previousPlumeX, previousPlumeY, previousPlumeZ;
        final ExplosionTerrain terrain = new ExplosionTerrain();
    }

    static final class Particle {
        boolean live, resting;
        int owner, kind, lobe;
        double x, y, z, px, py, pz;
        float a, b, c, d, noise, baseSize, delay, life, vx, vy, vz, temperature, support;
        /** Kinematic cloud: stem flow phase (last wrapped value, accumulated offset) and an alpha multiplier. */
        float phase, phase0, fade = 1, nx, ny, nz;
    }
}
