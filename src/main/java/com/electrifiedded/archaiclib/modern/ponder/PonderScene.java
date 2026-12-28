/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import com.electrifiedded.archaiclib.modern.kinetics.client.KineticClock;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import org.lwjgl.opengl.*;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** A story that plays in its own world. */
public final class PonderScene {
    public final PonderWorld world;
    final String namespace;
    public final ResourceLocation subject;
    final Set<ResourceLocation> tags;
    String id = "missing_title";
    final List<PonderInstruction> schedule = new ArrayList<>();
    private final List<PonderInstruction> active = new ArrayList<>();
    private final Map<ElementLink<?>, PonderElement> links = new HashMap<>();
    private final Set<PonderElement> elements = new LinkedHashSet<>();
    final Outliner outliner = new Outliner();
    private final WorldSectionElement base = new WorldSectionElement();
    private final List<Integer> keyframes = new ArrayList<>();
    private Vec3d interest = new Vec3d(0, 4, 0), nextInterest = interest;
    int plateX, plateZ, plateSize;
    float scale = 1, offsetY;
    boolean noShadow, finished, nextUp = true;
    private boolean stoppedCounting;
    private int totalTime, currentTime, texts = 1;
    // the view
    private Lerped xTurn = new Lerped(-35), yTurn = new Lerped(145);
    private int width, height;
    private double slide;
    private final Entity eye;

    PonderScene(PonderWorld w, String namespace, ResourceLocation subject, Set<ResourceLocation> tags) {
        world = w;
        w.scene = this;
        this.namespace = namespace;
        this.subject = subject;
        this.tags = tags;
        plateSize = w.size.getX();
        eye = new EntityArmorStand(w.client);
    }

    public SceneBuilder builder() { return new SceneBuilder(this); }
    public SceneBuildingUtil util() { return new SceneBuildingUtil(world.size); }
    public String id() { return id; }
    public String title() { return I18n.format(namespace + ".ponder." + id + ".header"); }
    Supplier<String> registerText(Object... params) { String k = "text_" + texts++; return () -> I18n.format(namespace + ".ponder." + id + "." + k, params); }

    // ---- time ----

    public int getCurrentTime() { return currentTime; }
    private void reset() { currentTime = 0; active.clear(); for (PonderInstruction i : schedule) i.reset(this); }
    void begin() {
        reset();
        forEach(e -> e.reset(this));
        world.restore();
        delete();
        elements.clear();
        links.clear();
        keyframes.clear();
        outliner.clear();
        xTurn = new Lerped(-35);
        yTurn = new Lerped(145);
        finished = false;
        interest = nextInterest = new Vec3d(0, 4, 0);
        base.setEmpty();
        base.resetTransform();
        base.setVisible(true);
        base.setFadeVec(null);
        base.forceApplyFade(1);
        elements.add(base);
        totalTime = 0;
        stoppedCounting = false;
        active.addAll(schedule);
        for (PonderInstruction i : schedule) i.onScheduled(this);
    }
    void fadeOut() { reset(); active.add(new PonderInstruction.HideAll(10)); }
    /** gives its display lists back */
    void delete() { forEach(WorldSectionElement.class, WorldSectionElement::delete); base.delete(); }

    void tick() {
        interest = mix(interest, nextInterest, .25f);
        outliner.tick();
        Set<BlockPos> shown = new HashSet<>();
        forEach(WorldSectionElement.class, w -> { if (w.isVisible()) for (BlockPos p : w.section) shown.add(p); });
        world.tick(shown::contains);
        xTurn.tick();
        yTurn.tick();
        for (PonderElement e : new ArrayList<>(elements)) e.tick(this);
        if (currentTime < totalTime) currentTime++;
        for (Iterator<PonderInstruction> i = active.iterator(); i.hasNext(); ) {
            PonderInstruction n = i.next();
            try { n.tick(this); }
            catch (RuntimeException | LinkageError e) { failures++; PonderWorld.LOG.warn("A step of the scene {} went wrong", id, e); if (!n.isComplete()) { i.remove(); continue; } }
            if (n.isComplete()) i.remove();
            if (n.isBlocking()) break;
        }
        if (active.isEmpty()) finished = true;
    }
    int failures;
    void seekToTime(int t) {
        while (currentTime < t && !finished) { forEach(e -> e.whileSkipping(this)); tick(); }
        redraw();
    }
    void redraw() { forEach(WorldSectionElement.class, WorldSectionElement::queueRedraw); }

    void addToSceneTime(int t) { if (!stoppedCounting) totalTime += t; }
    void stopCounting() { stoppedCounting = true; }
    void markKeyframe(int late) { if (!stoppedCounting) keyframes.add(totalTime + late); }
    List<Integer> keyframes() { return keyframes; }
    int totalTime() { return totalTime; }
    int currentTime() { return currentTime; }
    float progress() { return totalTime == 0 ? 0 : currentTime / (float) totalTime; }

    // ---- what is in it ----

    public WorldSectionElement getBaseWorldSection() { return base; }
    public void addElement(PonderElement e) { elements.add(e); }
    public <E extends PonderElement> void linkElement(E e, ElementLink<E> l) { links.put(l, e); }
    @Nullable public <E extends PonderElement> E resolve(ElementLink<E> l) { PonderElement e = links.get(l); return l.type.isInstance(e) ? l.type.cast(e) : null; }
    public void forEach(Consumer<PonderElement> fn) { new ArrayList<>(elements).forEach(fn); }
    public <T extends PonderElement> void forEach(Class<T> k, Consumer<T> fn) { for (PonderElement e : new ArrayList<>(elements)) if (k.isInstance(e)) fn.accept(k.cast(e)); }
    public Vec3d pointOfInterest() { return interest; }
    public void setPointOfInterest(Vec3d v) { nextInterest = v; }
    void turn(float x, float y) { xTurn.chase(xTurn.target() + x, .1f); yTurn.chase(yTurn.target() + y, .1f); }

    // ---- points ----

    static Vec3d mix(Vec3d a, Vec3d b, float p) { return a == b ? a : a.add(b.subtract(a).scale(p)); }
    static Vec3d turnX(Vec3d v, double a) { double r = Math.toRadians(a), c = Math.cos(r), s = Math.sin(r); return new Vec3d(v.x, v.y * c - v.z * s, v.y * s + v.z * c); }
    static Vec3d turnY(Vec3d v, double a) { double r = Math.toRadians(a), c = Math.cos(r), s = Math.sin(r); return new Vec3d(v.x * c + v.z * s, v.y, v.z * c - v.x * s); }
    static Vec3d turnZ(Vec3d v, double a) { double r = Math.toRadians(a), c = Math.cos(r), s = Math.sin(r); return new Vec3d(v.x * c - v.y * s, v.x * s + v.y * c, v.z); }
    /** takes back a turn around x, y and z */
    static Vec3d unturn(Vec3d v, Vec3d r) { return turnZ(turnY(turnX(v, -r.x), -r.y), -r.z); }

    boolean settled() { return xTurn.settled() && yTurn.settled(); }
    void onScreen(int w, int h, double slide) { width = w; height = h; this.slide = slide; }
    public double[] toScreen(Vec3d v, float partial) {
        double f = 30 * scale;
        v = v.add(plateSize / -2. - plateX, offsetY - 1, plateSize / -2. - plateZ);
        v = turnX(turnY(new Vec3d(v.x * f, -v.y * f, v.z * f), yTurn.get(partial)), xTurn.get(partial));
        v = turnX(turnY(turnY(turnX(v, 35), -55).add(slide, 0, 0), 55), -35);
        return new double[]{v.x + width / 2, v.y + height / 2};
    }
    Vec3d toScene(double x, double y, int depth, float partial) {
        Vec3d v = turnX(turnY(turnY(turnX(new Vec3d(x - width / 2, y - height / 2, depth - 200 - slide), 35), -55).subtract(slide, 0, 0), 55), -35);
        v = turnY(turnX(v, -xTurn.get(partial)), -yTurn.get(partial));
        double f = 30 * scale;
        return new Vec3d(v.x / f + plateSize / 2. + plateX, -v.y / f + 1 - offsetY, v.z / f + plateSize / 2. + plateZ);
    }

    /** the block under the cursor; the item is empty for the plate */
    @Nullable
    ItemStack identify(double x, double y) {
        Vec3d from = toScene(x, y, 1000, 0), to = toScene(x, y, -100, 0);
        WorldSectionElement in = null;
        RayTraceResult hit = null;
        double best = 0;
        for (PonderElement e : elements) {
            if (!(e instanceof WorldSectionElement)) continue;
            WorldSectionElement w = (WorldSectionElement) e;
            w.select(null);
            if (!w.isVisible()) continue;
            RayTraceResult r = w.trace(world, from, to, 1);
            if (r == null || r.typeOfHit != RayTraceResult.Type.BLOCK) continue;
            double d = w.unmove(from, 1).distanceTo(r.hitVec);
            if (hit != null && d >= best) continue;
            hit = r; in = w; best = d;
        }
        if (hit == null) return null;
        BlockPos p = hit.getBlockPos();
        if (p.getY() == 0 && p.getX() >= plateX && p.getZ() >= plateZ && p.getX() < plateX + plateSize && p.getZ() < plateZ + plateSize) return null;
        in.select(p);
        IBlockState s = world.client.getBlockState(p);
        try { return s.getBlock().getPickBlock(s, hit, world.client, p, Minecraft.getMinecraft().player); }
        catch (RuntimeException e) { return new ItemStack(s.getBlock()); }
    }
    void deselect() { forEach(WorldSectionElement.class, w -> w.select(null)); }

    // ---- drawing ----

    static void lightOn() {
        // the scene is enlarged, and drawing an item turns this off
        GlStateManager.enableRescaleNormal();
        GlStateManager.enableLighting();
        GlStateManager.enableLight(0);
        GlStateManager.enableLight(1);
        GlStateManager.enableColorMaterial();
        GlStateManager.colorMaterial(1032, 5634);
    }

    /** into a matrix of the screen */
    void draw(float partial) {
        Minecraft mc = Minecraft.getMinecraft();
        GlStateManager.translate(width / 2, height / 2, 200 + slide);
        GlStateManager.rotate(-35, 1, 0, 0);
        GlStateManager.rotate(55, 0, 1, 0);
        GlStateManager.translate(slide, 0, 0);
        GlStateManager.rotate(-55, 0, 1, 0);
        GlStateManager.rotate(35, 1, 0, 0);
        float x = xTurn.get(partial), y = yTurn.get(partial), f = 30 * scale;
        GlStateManager.rotate(x, 1, 0, 0);
        GlStateManager.rotate(y, 0, 1, 0);
        GlStateManager.scale(f, -f, f);
        GlStateManager.translate(plateSize / -2f - plateX, -1 + offsetY, plateSize / -2f - plateZ);

        TileEntityRendererDispatcher tiles = TileEntityRendererDispatcher.instance;
        RenderManager m = mc.getRenderManager();
        World was = tiles.world, entities = m.world;
        double px = TileEntityRendererDispatcher.staticPlayerX, py = TileEntityRendererDispatcher.staticPlayerY, pz = TileEntityRendererDispatcher.staticPlayerZ;
        float vx = m.playerViewX, vy = m.playerViewY;
        int clock = KineticClock.scene;
        KineticClock.scene = world.time;
        TileEntityRendererDispatcher.staticPlayerX = TileEntityRendererDispatcher.staticPlayerY = TileEntityRendererDispatcher.staticPlayerZ = 0;
        try {
            tiles.setWorld(world.client);
            m.world = world.client;
            m.playerViewX = -x;
            m.playerViewY = y + 180;
            m.setRenderPosition(0, 0, 0);
            eye.rotationPitch = eye.prevRotationPitch = -x;
            eye.rotationYaw = eye.prevRotationYaw = y + 180;
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.enableAlpha();
            GlStateManager.alphaFunc(516, .1f);
            GlStateManager.enableRescaleNormal();
            GlStateManager.enableNormalize();
            GlStateManager.enableCull();
            RenderHelper.enableStandardItemLighting();
            for (int step = 0; step < 4; step++) for (PonderElement e : new ArrayList<>(elements)) {
                if (!(e instanceof PonderElement.InScene) || !e.isVisible()) continue;
                GlStateManager.pushMatrix();
                float fade = ((PonderElement.InScene) e).fadeIn(partial);
                boolean dark = fade < 1 && step != PonderElement.InScene.CLEAR;
                if (dark) {
                    float l = (5 + 10 * Math.max(0, fade)) / 15, b = l / (4 - 3 * l);
                    GL14.glBlendColor(b, b, b, 1);
                    GlStateManager.enableBlend();
                    GlStateManager.tryBlendFuncSeparate(GL11.GL_CONSTANT_COLOR, GL11.GL_ZERO, 1, 0);
                }
                if (fade > 1 / 64f) ((PonderElement.InScene) e).draw(this, step, partial);
                if (dark) { GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0); GlStateManager.disableBlend(); }
                GlStateManager.popMatrix();
            }
            for (Entity e : world.entities) {
                GlStateManager.pushMatrix();
                ParrotElement.place(e, partial);
                try { ParrotElement.show(e, partial); }
                catch (RuntimeException z) { e.setDead(); PonderWorld.LOG.warn("{} cannot be drawn in a scene", e, z); }
                GlStateManager.popMatrix();
            }
            RenderHelper.disableStandardItemLighting();
            ActiveRenderInfo.updateRenderInfo(eye, false);
            world.particles.renderLitParticles(eye, partial);
            RenderHelper.disableStandardItemLighting();
            GlStateManager.color(1, 1, 1, 1);
            world.particles.renderParticles(eye, partial);
            GlStateManager.depthMask(true);
            outliner.draw(partial);
        } finally {
            KineticClock.scene = clock;
            tiles.setWorld(was);
            m.world = entities;
            m.playerViewX = vx;
            m.playerViewY = vy;
            TileEntityRendererDispatcher.staticPlayerX = px;
            TileEntityRendererDispatcher.staticPlayerY = py;
            TileEntityRendererDispatcher.staticPlayerZ = pz;
            m.setRenderPosition(px, py, pz);
            RenderHelper.disableStandardItemLighting();
            mc.entityRenderer.disableLightmap();
            GlStateManager.disableNormalize();
            GlStateManager.disableRescaleNormal();
            GlStateManager.color(1, 1, 1, 1);
        }
    }
    void overlay(GuiPonder g, float partial) { for (PonderElement e : new ArrayList<>(elements)) if (e instanceof PonderElement.Overlay && e.isVisible()) ((PonderElement.Overlay) e).draw(this, g, partial, ((PonderElement.Overlay) e).fade.get(partial)); }
}
