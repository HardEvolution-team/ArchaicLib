package com.electrifiedded.archaiclib.haev.integration.jei;

import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockPreviewRegistry;
import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockShapeInfo;
import com.electrifiedded.archaiclib.haev.api.multiblock.client.scene.ImmediateWorldSceneRenderer;
import com.electrifiedded.archaiclib.haev.api.multiblock.client.scene.ScenePostEffect;
import com.electrifiedded.archaiclib.haev.api.multiblock.client.scene.TrackedDummyWorld;
import com.electrifiedded.archaiclib.haev.api.multiblock.client.scene.WorldSceneRenderer;
import mezz.jei.api.gui.IRecipeLayout;
import mezz.jei.api.ingredients.IIngredients;
import mezz.jei.api.ingredients.VanillaTypes;
import mezz.jei.api.recipe.IRecipeWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Mouse;

import javax.vecmath.Vector3f;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Drives the rotating 3D preview for ONE multiblock. Built from a {@link MultiblockShapeInfo}
 * and a catalyst item (the controller). Rendered each frame with mouse-drag rotation and
 * scroll zoom; layer slicing is done with real JEI buttons.
 *
 * <p>Layer slicing uses {@link TrackedDummyWorld#setRenderFilter}: hidden layers report as air,
 * so the exposed cross-section faces render solid (a real "cut") instead of the block faces
 * being culled against still-present neighbours (which looked see-through).
 *
 * <p>No idle auto-spin — the structure only rotates when the user drags it.
 *
 * <p>Entries with several {@link MultiblockPreviewRegistry.Variant}s get a cycle button (top left,
 * right-click goes back); each variant's dummy world is built the first time it is shown. Block
 * geometry is compiled once into display lists ({@link WorldSceneRenderer#setCacheGeometry}) and
 * only rebuilt on a layer/variant change — re-tessellating a 30k-block structure every frame is
 * not viable.
 */
public class MultiblockPreviewWrapper implements IRecipeWrapper {

    /** Lazily built scene of one variant. */
    private static final class Scene {
        final TrackedDummyWorld world;
        final WorldSceneRenderer renderer;
        final Vector3f center;
        final int minY;
        final int height;
        final float autoZoom;

        Scene(MultiblockShapeInfo shape, ScenePostEffect effect) {
            world = new TrackedDummyWorld();
            world.addBlocks(shape.getBlocks());
            renderer = new ImmediateWorldSceneRenderer(world);
            renderer.setClearColor(0xFF1E1E28);
            renderer.setOnLookingAt(ray -> {}); // enable ray-trace bookkeeping
            renderer.setCacheGeometry(true);
            Vector3f size = world.getSize();
            Vector3f min = world.getMinPos();
            minY = (int) min.getY();
            height = (int) size.getY();
            center = new Vector3f(min.x + size.x / 2f, min.y + size.y / 2f, min.z + size.z / 2f);
            float max = Math.max(Math.max(size.x, size.y), Math.max(size.z, 1f));
            autoZoom = (float) (3.5 * Math.sqrt(max));
            if (effect != null) {
                renderer.setAfterWorldRender(r -> {
                    try {
                        effect.apply(r);
                    } catch (Throwable t) {
                        // a broken shader must never take the preview down
                    }
                });
            }
        }
    }

    private final List<MultiblockPreviewRegistry.Variant> variants;
    private final Scene[] scenes;
    private final ScenePostEffect effect;
    private final ItemStack catalyst;
    private final List<ItemStack> allParts;
    private int variant;
    private IRecipeLayout layout;

    private float rotationYaw = 25f;
    private float rotationPitch = 40f;
    private float zoom;
    private int layerIndex = -1; // -1 = all layers
    private int lastMouseX, lastMouseY;

    private final net.minecraft.client.gui.GuiButton layerPrev =
            new net.minecraft.client.gui.GuiButton(0, MultiblockPreviewCategory.WIDTH - 40, 2, 18, 14, "<");
    private final net.minecraft.client.gui.GuiButton layerNext =
            new net.minecraft.client.gui.GuiButton(1, MultiblockPreviewCategory.WIDTH - 20, 2, 18, 14, ">");
    private final net.minecraft.client.gui.GuiButton variantBtn =
            new net.minecraft.client.gui.GuiButton(2, 2, 2, 44, 14, "");

    public MultiblockPreviewWrapper(MultiblockShapeInfo shape, ItemStack catalyst, List<ItemStack> parts) {
        this(shape, catalyst, parts, null);
    }

    public MultiblockPreviewWrapper(MultiblockShapeInfo shape, ItemStack catalyst, List<ItemStack> parts,
                                    ScenePostEffect effect) {
        this(new MultiblockPreviewRegistry.Entry("", catalyst, shape, parts), effect);
    }

    public MultiblockPreviewWrapper(MultiblockPreviewRegistry.Entry entry, ScenePostEffect effect) {
        this.catalyst = entry.catalyst;
        this.variants = entry.variants;
        this.scenes = new Scene[variants.size()];
        this.effect = effect;
        this.variantBtn.visible = variants.size() > 1;

        // Ingredients: parts of every variant (one each), so a lookup on any tier's part finds the page.
        Map<String, ItemStack> union = new LinkedHashMap<>();
        for (MultiblockPreviewRegistry.Variant v : variants) {
            for (ItemStack s : v.parts) {
                if (s == null || s.isEmpty()) continue;
                String key = s.getItem().getRegistryName() + "@" + s.getMetadata();
                if (!union.containsKey(key)) {
                    ItemStack c = s.copy();
                    c.setCount(1);
                    union.put(key, c);
                }
            }
        }
        this.allParts = new ArrayList<>(union.values());

        this.zoom = entry.zoom;
        if (!Float.isNaN(entry.pitch)) this.rotationPitch = entry.pitch;
        if (!Float.isNaN(entry.yaw)) this.rotationYaw = entry.yaw;
        // The scene (dummy world) is built on first draw, not at JEI load.
        this.layerIndex = Integer.MIN_VALUE;
        updateVariantLabel();
    }

    /** Parts of the currently shown variant. */
    public List<ItemStack> getParts() { return variants.get(variant).parts; }

    /** Largest parts list over all variants (slot count of the page). */
    int maxParts() {
        int n = 0;
        for (MultiblockPreviewRegistry.Variant v : variants) n = Math.max(n, v.parts.size());
        return n;
    }

    /** The category hands the layout over so the parts row can follow the selected variant. */
    void attachLayout(IRecipeLayout layout) {
        this.layout = layout;
    }

    private Scene scene() {
        Scene s = scenes[variant];
        if (s == null) {
            s = scenes[variant] = new Scene(variants.get(variant).shape, effect);
            if (Float.isNaN(zoom)) zoom = s.autoZoom;
            if (layerIndex == Integer.MIN_VALUE) {
                int start = effect != null ? effect.initialLayer(s.height) : -1;
                setLayer(start >= s.height ? -1 : start);
            } else {
                setLayer(layerIndex >= s.height ? -1 : layerIndex);
            }
        }
        return s;
    }

    @Override
    public void getIngredients(IIngredients ingredients) {
        ingredients.setInputs(VanillaTypes.ITEM, allParts);
        if (catalyst != null && !catalyst.isEmpty()) {
            ingredients.setOutput(VanillaTypes.ITEM, catalyst);
        }
    }

    @Override
    public void drawInfo(Minecraft mc, int recipeWidth, int recipeHeight, int mouseX, int mouseY) {
        Scene sc = scene();
        int sceneW = MultiblockPreviewCategory.WIDTH;
        int sceneH = MultiblockPreviewCategory.HEIGHT - 24;
        boolean inside = mouseX >= 0 && mouseY >= 0 && mouseX < sceneW && mouseY < sceneH;
        boolean overButton = layerPrev.isMouseOver() || layerNext.isMouseOver()
                || (variantBtn.visible && variantBtn.isMouseOver());

        // Rotate only while dragging (no auto-spin). Scroll = zoom.
        if (inside && !overButton) {
            if (Mouse.isButtonDown(0)) {
                rotationPitch = (rotationPitch + (mouseX - lastMouseX) + 360) % 360;
                rotationYaw = clamp(rotationYaw + (mouseY - lastMouseY), -89.9f, 89.9f);
            }
            int wheel = Mouse.getDWheel();
            if (wheel != 0) {
                float step = Math.max(0.6f, zoom * 0.08f); // proportional, so huge structures zoom usefully
                zoom = clamp(zoom + (wheel < 0 ? step : -step), 2f, 999f);
            }
        }

        sc.renderer.setCameraLookAt(sc.center, zoom, Math.toRadians(rotationPitch), Math.toRadians(rotationYaw));

        // Recover the absolute GUI origin from the GL modelview translation JEI applied.
        int originX = 0, originY = 0;
        try {
            java.nio.FloatBuffer m = org.lwjgl.BufferUtils.createFloatBuffer(16);
            org.lwjgl.opengl.GL11.glGetFloat(org.lwjgl.opengl.GL11.GL_MODELVIEW_MATRIX, m);
            originX = Math.round(m.get(12));
            originY = Math.round(m.get(13));
        } catch (Throwable ignored) {}

        try {
            sc.renderer.render(originX, originY, sceneW, sceneH, originX + mouseX, originY + mouseY);
        } catch (Throwable t) {
            mc.fontRenderer.drawString("preview unavailable", 4, 4, 0xFFFF5555);
        }
        net.minecraft.client.renderer.GlStateManager.color(1F, 1F, 1F, 1F);

        layerPrev.drawButton(mc, mouseX, mouseY, 0f);
        layerNext.drawButton(mc, mouseX, mouseY, 0f);
        if (variantBtn.visible) variantBtn.drawButton(mc, mouseX, mouseY, 0f);
        mc.fontRenderer.drawString("Layer: " + (layerIndex == -1 ? "All" : (layerIndex + 1)),
                4, sceneH + 3, 0xFFC0C0C0);

        lastMouseX = mouseX;
        lastMouseY = mouseY;
    }

    @Override
    public boolean handleClick(Minecraft mc, int mouseX, int mouseY, int mouseButton) {
        if (variantBtn.visible && variantBtn.mousePressed(mc, mouseX, mouseY)) {
            variantBtn.playPressSound(mc.getSoundHandler());
            selectVariant((variant + (mouseButton == 1 ? variants.size() - 1 : 1)) % variants.size());
            return true;
        }
        if (layerPrev.mousePressed(mc, mouseX, mouseY)) {
            layerPrev.playPressSound(mc.getSoundHandler());
            step(-1);
            return true;
        }
        if (layerNext.mousePressed(mc, mouseX, mouseY)) {
            layerNext.playPressSound(mc.getSoundHandler());
            step(1);
            return true;
        }
        return false;
    }

    /** Switch to variant {@code v}: build its scene if needed, keep camera and layer, refresh the parts row. */
    private void selectVariant(int v) {
        if (v == variant) return;
        variant = v;
        Scene sc = scenes[variant];
        if (sc == null) scene(); // builds and applies the current layer
        else setLayer(layerIndex >= sc.height ? -1 : layerIndex);
        updateVariantLabel();
        if (layout != null) {
            try {
                List<ItemStack> parts = getParts();
                int n = maxParts();
                for (int i = 0; i < n; i++) {
                    layout.getItemStacks().set(i, i < parts.size() ? parts.get(i) : null);
                }
            } catch (Throwable ignored) {
                // parts row is a convenience
            }
        }
    }

    private void updateVariantLabel() {
        String label = variants.get(variant).label;
        variantBtn.displayString = label != null ? label : String.valueOf(variant + 1);
    }

    private void step(int dir) {
        int height = scene().height;
        layerIndex += dir;
        if (layerIndex > height - 1) layerIndex = -1;
        else if (layerIndex < -1) layerIndex = height - 1;
        setLayer(layerIndex);
    }

    /**
     * Show all layers, or slice to layer {@code layer}. The render filter makes the world report
     * non-shown layers as air, so cut faces render solid; the rendered-block set is limited to
     * the shown layer too (perf + correct ray-trace). Compiled geometry is invalidated.
     */
    private void setLayer(int layer) {
        Scene sc = scenes[variant];
        this.layerIndex = layer;
        if (sc == null) return;
        int minY = sc.minY;
        if (layer == -1) {
            sc.world.setRenderFilter(null);
        } else {
            sc.world.setRenderFilter(pos -> pos.getY() - minY == layer);
        }
        sc.renderer.renderedBlocks.clear();
        if (layer == -1) {
            sc.renderer.addRenderedBlocks(sc.world.renderedBlocks);
        } else {
            sc.renderer.addRenderedBlocks(sc.world.renderedBlocks.stream()
                    .filter(pos -> pos.getY() - minY == layer)
                    .collect(java.util.stream.Collectors.toSet()));
        }
        sc.renderer.invalidateCache();
    }

    private static float clamp(float v, float min, float max) {
        return v < min ? min : (v > max ? max : v);
    }
}
