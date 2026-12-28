/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import com.electrifiedded.archaiclib.modern.world.ModernItems;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;

import javax.annotation.Nullable;
import java.util.function.*;

/** Tells a scene what happens, one thing after the other. Mods extend its parts with things of their own. */
public class SceneBuilder {
    protected final PonderScene scene;
    private final OverlayInstructions overlay = new OverlayInstructions();
    private final WorldInstructions world = new WorldInstructions();
    private final EffectInstructions effects = new EffectInstructions();
    private final SpecialInstructions special = new SpecialInstructions();

    public SceneBuilder(PonderScene s) { scene = s; }
    public OverlayInstructions overlay() { return overlay; }
    public WorldInstructions world() { return world; }
    public EffectInstructions effects() { return effects; }
    public SpecialInstructions special() { return special; }
    public PonderScene getScene() { return scene; }

    public void title(String id, String english) { scene.id = id; }
    public void configureBasePlate(int x, int z, int size) { scene.plateX = x; scene.plateZ = z; scene.plateSize = size; }
    public void scaleSceneView(float f) { scene.scale = f; }
    public void removeShadow() { scene.noShadow = true; }
    public void setSceneOffsetY(float y) { scene.offsetY = y; }
    public void showBasePlate() { world().showSection(scene.util().select().cuboid(new BlockPos(scene.plateX, 0, scene.plateZ), new Vec3i(scene.plateSize - 1, 0, scene.plateSize - 1)), EnumFacing.UP); }
    public void addInstruction(PonderInstruction i) { scene.schedule.add(i); }
    public void addInstruction(Consumer<PonderScene> fn) { addInstruction(PonderInstruction.simple(fn)); }
    public void idle(int ticks) { addInstruction(new PonderInstruction.Ticking(true, ticks)); }
    public void idleSeconds(int s) { idle(s * 20); }
    public void markAsFinished() { addInstruction(new PonderInstruction.Finished()); }
    public void setNextUpEnabled(boolean on) { addInstruction(s -> s.nextUp = on); }
    public void rotateCameraY(float degrees) { addInstruction(s -> s.turn(0, degrees)); }
    public void addKeyframe() { addInstruction(new PonderInstruction.Keyframe(0)); }
    public void addLazyKeyframe() { addInstruction(new PonderInstruction.Keyframe(6)); }

    public interface ParticleEmitter { void create(PonderWorld w, double x, double y, double z); }

    public class EffectInstructions {
        public void emitParticles(Vec3d at, ParticleEmitter e, float amount, int ticks) {
            addInstruction(PonderInstruction.each(ticks, s -> {
                int n = (int) amount;
                if (s.world.client.rand.nextFloat() < amount - n) n++;
                for (int i = 0; i < n; i++) e.create(s.world, at.x, at.y, at.z);
            }));
        }
        public ParticleEmitter simpleParticleEmitter(EnumParticleTypes t, Vec3d m, int... data) { return (w, x, y, z) -> w.particles.spawnEffectParticle(t.getParticleID(), x, y, z, m.x, m.y, m.z, data); }
        public ParticleEmitter particleEmitterWithinBlockSpace(EnumParticleTypes t, Vec3d m, int... data) {
            return (w, x, y, z) -> w.particles.spawnEffectParticle(t.getParticleID(), Math.floor(x) + w.client.rand.nextFloat(), Math.floor(y) + w.client.rand.nextFloat(), Math.floor(z) + w.client.rand.nextFloat(), m.x, m.y, m.z, data);
        }
        public void indicateRedstone(BlockPos p) { createRedstoneParticles(p, 0xff0000, 10); }
        public void indicateSuccess(BlockPos p) { createRedstoneParticles(p, 0x80ffaa, 10); }
        public void createRedstoneParticles(BlockPos p, int color, int amount) {
            // red dust of vanilla takes its speed as colour, 0 as full red
            emitParticles(scene.util().vector().centerOf(p), particleEmitterWithinBlockSpace(EnumParticleTypes.REDSTONE, new Vec3d(Math.max(.001, (color >> 16 & 255) / 255.), (color >> 8 & 255) / 255., (color & 255) / 255.)), amount, 2);
        }
    }

    public class OverlayInstructions {
        public TextWindowElement showText(int ticks) { TextWindowElement t = new TextWindowElement(scene); addInstruction(new PonderInstruction.Window(t, ticks, null)); return t; }
        public TextWindowElement showOutlineWithText(Selection s, int ticks) { TextWindowElement t = new TextWindowElement(scene); addInstruction(new PonderInstruction.Window(t, ticks, s)); return t.pointAt(s.getCenter()); }
        public InputWindowElement showControls(Vec3d at, Pointing d, int ticks) { InputWindowElement e = new InputWindowElement(at, d); addInstruction(new PonderInstruction.Window(e, ticks, null)); return e; }
        public void chaseBoundingBoxOutline(PonderPalette c, Object slot, AxisAlignedBB b, int ticks) { addInstruction(PonderInstruction.each(ticks, s -> s.outliner.box(slot, b, c.color, 1 / 16f))); }
        public void showCenteredScrollInput(BlockPos p, EnumFacing f, int ticks) { showScrollInput(scene.util().vector().blockSurface(p, f), f, ticks); }
        public void showScrollInput(Vec3d at, EnumFacing f, int ticks) { value(at, flat(f, 1 / 4., 1 / 16.), ticks); }
        public void showRepeaterScrollInput(BlockPos p, int ticks) { value(scene.util().vector().blockSurface(p, EnumFacing.DOWN).add(0, 3 / 16., 0), new Vec3d(1 / 6., 1 / 16., 1 / 6.), ticks); }
        public void showFilterSlotInput(Vec3d at, int ticks) { value(at, new Vec3d(.1, .1, .1), ticks); }
        public void showFilterSlotInput(Vec3d at, EnumFacing f, int ticks) { value(at.add(new Vec3d(f.getDirectionVec()).scale(-3 / 128.)), flat(f, 11 / 128., 0), ticks); }
        private Vec3d flat(EnumFacing f, double wide, double deep) { return new Vec3d(f.getAxis() == EnumFacing.Axis.X ? deep : wide, f.getAxis() == EnumFacing.Axis.Y ? deep : wide, f.getAxis() == EnumFacing.Axis.Z ? deep : wide); }
        private void value(Vec3d at, Vec3d half, int ticks) {
            Object slot = new Object();
            addInstruction(new PonderInstruction.Ticking(false, ticks) {
                @Override
                public void tick(PonderScene s) {
                    super.tick(s);
                    AxisAlignedBB point = new AxisAlignedBB(at, at);
                    s.outliner.box(slot, left + 1 >= total ? point : point.grow(half.x, half.y, half.z), PonderPalette.WHITE.color, 1 / 15f);
                }
            });
        }
        public void showLine(PonderPalette c, Vec3d a, Vec3d b, int ticks) { addInstruction(PonderInstruction.each(ticks, s -> s.outliner.line(a, a, b, c.color, 1 / 16f))); }
        public void showBigLine(PonderPalette c, Vec3d a, Vec3d b, int ticks) { addInstruction(PonderInstruction.each(ticks, s -> s.outliner.line(a, a, b, c.color, 1 / 8f))); }
        public void showOutline(PonderPalette c, Object slot, Selection sel, int ticks) { addInstruction(PonderInstruction.each(ticks, s -> sel.outline(s.outliner, slot, c.color))); }
    }

    public class SpecialInstructions {
        public ElementLink<ParrotElement> createBirb(Vec3d at, Supplier<? extends ParrotPose> pose) {
            PonderInstruction.FadeIn<ParrotElement> i = new PonderInstruction.FadeIn<>(10, EnumFacing.DOWN, new ParrotElement(at, pose));
            i.link = new ElementLink<>(ParrotElement.class);
            addInstruction(i);
            return i.link;
        }
        public void changeBirbPose(ElementLink<ParrotElement> l, Supplier<? extends ParrotPose> pose) { with(l, b -> b.setPose(pose.get())); }
        public void movePointOfInterest(Vec3d v) { addInstruction(s -> s.setPointOfInterest(v)); }
        public void movePointOfInterest(BlockPos p) { movePointOfInterest(scene.util().vector().centerOf(p)); }
        public void rotateParrot(ElementLink<ParrotElement> l, double x, double y, double z, int ticks) { addInstruction(new PonderInstruction.Animate<>(l, new Vec3d(x, y, z), ticks, (e, v) -> e.setRotation(v, ticks == 0), ParrotElement::getRotation)); }
        public void moveParrot(ElementLink<ParrotElement> l, Vec3d by, int ticks) { addInstruction(new PonderInstruction.Animate<>(l, by, ticks, (e, v) -> e.setPositionOffset(v, ticks == 0), ParrotElement::getPositionOffset)); }
        public ElementLink<MinecartElement> createCart(Vec3d at, float angle, MinecartElement.MinecartConstructor c) {
            PonderInstruction.FadeIn<MinecartElement> i = new PonderInstruction.FadeIn<>(10, EnumFacing.DOWN, new MinecartElement(at, angle, c));
            i.link = new ElementLink<>(MinecartElement.class);
            addInstruction(i);
            return i.link;
        }
        public void rotateCart(ElementLink<MinecartElement> l, float y, int ticks) { addInstruction(new PonderInstruction.Animate<>(l, new Vec3d(0, y, 0), ticks, (e, v) -> e.setRotation((float) v.y, ticks == 0), MinecartElement::getRotation)); }
        public void moveCart(ElementLink<MinecartElement> l, Vec3d by, int ticks) { addInstruction(new PonderInstruction.Animate<>(l, by, ticks, (e, v) -> e.setPositionOffset(v, ticks == 0), MinecartElement::getPositionOffset)); }
        public <T extends PonderElement.InScene> void hideElement(ElementLink<T> l, @Nullable EnumFacing to) { addInstruction(new PonderInstruction.FadeOut<>(15, to, l)); }
    }

    protected final <T extends PonderElement> void with(ElementLink<T> l, Consumer<T> fn) { addInstruction(s -> { T e = s.resolve(l); if (e != null) fn.accept(e); }); }

    public class WorldInstructions {
        public void incrementBlockBreakingProgress(BlockPos p) {
            addInstruction(s -> {
                int n = s.world.breaking.getOrDefault(p, -1) + 1;
                if (n < 9) { s.world.breaking.put(p, n + 1); return; }
                s.world.crumbs(p);
                s.world.set(p, PonderBlock.AIR);
                s.world.breaking.remove(p);
                s.redraw();
            });
        }

        // ---- parts of the scene ----

        public void showSection(Selection s, EnumFacing from) { addInstruction(new PonderInstruction.ShowSection(15, from, s, scene::getBaseWorldSection)); }
        public void showSectionAndMerge(Selection s, EnumFacing from, ElementLink<WorldSectionElement> l) { addInstruction(new PonderInstruction.ShowSection(15, from, s, () -> scene.resolve(l))); }
        public void glueBlockOnto(BlockPos p, EnumFacing from, ElementLink<WorldSectionElement> l) { showSectionAndMerge(scene.util().select().position(p), from, l); }
        public ElementLink<WorldSectionElement> showIndependentSection(Selection s, EnumFacing from) { return independent(s, from, 15); }
        public ElementLink<WorldSectionElement> showIndependentSectionImmediately(Selection s) { return independent(s, EnumFacing.DOWN, 0); }
        private ElementLink<WorldSectionElement> independent(Selection s, EnumFacing from, int ticks) {
            PonderInstruction.ShowSection i = new PonderInstruction.ShowSection(ticks, from, s, null);
            i.link = new ElementLink<>(WorldSectionElement.class);
            addInstruction(i);
            return i.link;
        }
        public void hideSection(Selection s, EnumFacing to) { hideIndependentSection(cutOut(s), to); }
        public void hideIndependentSection(ElementLink<WorldSectionElement> l, @Nullable EnumFacing to) { addInstruction(new PonderInstruction.FadeOut<>(15, to, l)); }
        public ElementLink<WorldSectionElement> makeSectionIndependent(Selection s) { return cutOut(s); }
        private ElementLink<WorldSectionElement> cutOut(Selection sel) {
            ElementLink<WorldSectionElement> l = new ElementLink<>(WorldSectionElement.class);
            Selection all = sel.copy();
            addInstruction(s -> {
                s.getBaseWorldSection().erase(all);
                WorldSectionElement e = new WorldSectionElement(all);
                e.forceApplyFade(1);
                s.linkElement(e, l);
                s.addElement(e);
            });
            return l;
        }
        public void rotateSection(ElementLink<WorldSectionElement> l, double x, double y, double z, int ticks) { addInstruction(new PonderInstruction.Animate<>(l, new Vec3d(x, y, z), ticks, (e, v) -> e.setAnimatedRotation(v, ticks == 0), WorldSectionElement::getAnimatedRotation)); }
        public void moveSection(ElementLink<WorldSectionElement> l, Vec3d by, int ticks) { addInstruction(new PonderInstruction.Animate<>(l, by, ticks, (e, v) -> e.setAnimatedOffset(v, ticks == 0), WorldSectionElement::getAnimatedOffset)); }
        public void configureCenterOfRotation(ElementLink<WorldSectionElement> l, Vec3d v) { with(l, e -> e.setCenterOfRotation(v)); }
        public void configureStabilization(ElementLink<WorldSectionElement> l, Vec3d v) { with(l, e -> e.stabilizeRotation(v)); }

        // ---- blocks ----

        public void restoreBlocks(Selection sel) { addInstruction(s -> s.world.restore(sel)); }
        public void setBlocks(Selection sel, PonderBlock b, boolean particles) { change(sel, x -> b, true, particles); }
        public void setBlock(BlockPos p, PonderBlock b, boolean particles) { setBlocks(scene.util().select().position(p), b, particles); }
        public void destroyBlock(BlockPos p) { setBlock(p, PonderBlock.AIR, true); }
        public void replaceBlocks(Selection sel, PonderBlock b, boolean particles) { modifyBlocks(sel, x -> b, particles); }
        public void modifyBlock(BlockPos p, UnaryOperator<PonderBlock> fn, boolean particles) { modifyBlocks(scene.util().select().position(p), fn, particles); }
        public void modifyBlocks(Selection sel, UnaryOperator<PonderBlock> fn, boolean particles) { change(sel, fn, false, particles); }
        private void change(Selection sel, UnaryOperator<PonderBlock> fn, boolean air, boolean particles) {
            addInstruction(s -> {
                for (BlockPos p : sel) {
                    if (!s.world.inside(p)) continue;
                    PonderBlock was = s.world.block(p);
                    if (!air && was.isAir()) continue;
                    if (particles) s.world.crumbs(p);
                    PonderBlock now = fn.apply(was);
                    if (!now.equals(was)) s.world.set(p, now);
                }
                s.redraw();
            });
        }
        public void cycleBlockProperty(BlockPos p, Prop<?> x) { modifyBlock(p, b -> b.hasProperty(x) ? b.cycle(x) : b, false); }
        public void toggleRedstonePower(Selection sel) {
            modifyBlocks(sel, b -> {
                String power = b.props.get("power");
                if (power != null) b = b.with("power", power.equals("0") ? "15" : "0");
                for (String k : new String[]{"powered", "lit"}) if (b.props.containsKey(k)) b = b.with(k, String.valueOf(!b.props.get(k).equals("true")));
                return b;
            }, false);
        }

        // ---- things and beings ----

        public <T extends Entity> void modifyEntities(Class<T> k, Consumer<T> fn) { addInstruction(s -> { for (Entity e : s.world.entities) if (k.isInstance(e)) fn.accept(k.cast(e)); }); }
        public <T extends Entity> void modifyEntitiesInside(Class<T> k, Selection in, Consumer<T> fn) { addInstruction(s -> { for (Entity e : s.world.entities) if (k.isInstance(e) && in.test(new BlockPos(e))) fn.accept(k.cast(e)); }); }
        public void modifyEntity(ElementLink<EntityElement> l, Consumer<Entity> fn) { with(l, e -> e.ifPresent(fn)); }
        public ElementLink<EntityElement> createEntity(Function<net.minecraft.world.World, Entity> make) {
            ElementLink<EntityElement> l = new ElementLink<>(EntityElement.class);
            addInstruction(s -> {
                Entity e = make.apply(s.world.client);
                EntityElement h = new EntityElement(e);
                s.addElement(h);
                s.linkElement(h, l);
                s.world.add(e);
            });
            return l;
        }
        public ElementLink<EntityElement> createItemEntity(Vec3d at, Vec3d motion, ItemStack i) { return createEntity(w -> scene.world.item(at, motion, i)); }

        // ---- data ----

        public void modifyBlockEntityNBT(Selection sel, TileKind k, Consumer<NBTTagCompound> fn) { modifyBlockEntityNBT(sel, k, fn, false); }
        public void modifyBlockEntityNBT(Selection sel, TileKind k, Consumer<NBTTagCompound> fn, boolean redraw) {
            addInstruction(s -> {
                for (BlockPos p : sel) if (s.world.inside(p) && k.is(s.world, p)) s.world.edit(p, fn);
                if (redraw) s.redraw();
            });
        }
        /** the working tile, or the drawn one if none works here */
        public <T extends TileEntity> void modifyBlockEntity(BlockPos p, Class<T> k, Consumer<T> fn) { addInstruction(s -> { TileEntity t = s.world.tile(p); if (k.isInstance(t)) fn.accept(k.cast(t)); }); }
        /** the tiles of both sides */
        public <T extends TileEntity> void modifyBlockEntities(BlockPos p, Class<T> k, Consumer<T> fn) { addInstruction(s -> s.world.eachTile(p, t -> { if (k.isInstance(t)) fn.accept(k.cast(t)); })); }
    }

    /** by the name of a newer version */
    public static ItemStack item(String id) { return ModernItems.stack(id); }
    static Minecraft mc() { return Minecraft.getMinecraft(); }
}
