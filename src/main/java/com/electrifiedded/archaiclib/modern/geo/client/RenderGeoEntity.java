package com.electrifiedded.archaiclib.modern.geo.client;

import com.electrifiedded.archaiclib.modern.geo.GeoAnimation;
import com.electrifiedded.archaiclib.modern.geo.GeoAnimator;
import com.electrifiedded.archaiclib.modern.geo.GeoModel;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.Map;
import java.util.function.Function;

/**
 * 1.12 renderer for GeckoLib (1.16-1.21) entities: geo model + animation file + {@link GeoAnimator}.
 * Extends RenderLivingBase so hurt flash, death tilt, name tags, invisibility and layers all stay vanilla;
 * the geo model is drawn through a ModelBase adapter. GeckoLib's default is no backface culling - same here.
 * <pre>
 * new RenderGeoEntity&lt;&gt;(rm, new ResourceLocation("man", "geo/x.geo.json"), new ResourceLocation("man", "animations/x.animation.json"),
 *         ANIMATOR, e -&gt; TEXTURE, 0.5f).translucent().glow(new ResourceLocation("man", "textures/entities/x_glow.png"));
 * </pre>
 */
@SideOnly(Side.CLIENT)
public class RenderGeoEntity<T extends EntityLivingBase> extends RenderLivingBase<T> {
    protected final ResourceLocation modelLoc, animLoc;
    protected final GeoAnimator<T> animator;
    protected final Function<T, ResourceLocation> texture;
    protected boolean translucent;
    protected float scale = 1;
    private Alpha<T> alpha;
    private final GeoAnimator.Pose pose = new GeoAnimator.Pose();
    private GeoModel frameModel;
    private java.util.function.Supplier<String> design;

    public RenderGeoEntity(RenderManager rm, ResourceLocation model, ResourceLocation anim, GeoAnimator<T> animator,
                           Function<T, ResourceLocation> texture, float shadow) {
        super(rm, null, shadow);
        this.modelLoc = model; this.animLoc = anim; this.animator = animator; this.texture = texture;
        this.mainModel = new Adapter();
        // parse geo + animations and compile display lists before the mob first shows up / attacks
        com.electrifiedded.archaiclib.modern.client.ClientWarmup.task(() -> {
            GeoModel m = model();
            if (m != null) GeoRenderer.warm(m);
            GeoResources.animations(design(animLoc));
        });
    }

    /** blended like 1.20 RenderType.entityTranslucent */
    public RenderGeoEntity<T> translucent() { translucent = true; return this; }

    /** emissive overlay drawn like RenderType.eyes (additive, fullbright, Exterminatus eyes stage) */
    public RenderGeoEntity<T> glow(ResourceLocation tex) { addLayer(new LayerGeoGlow<>(this, e -> tex)); return this; }

    public RenderGeoEntity<T> glow(Function<T, ResourceLocation> tex) { addLayer(new LayerGeoGlow<>(this, tex)); return this; }

    /** glow whose strength (0..1) changes, e.g. eyes that open */
    public RenderGeoEntity<T> glow(Function<T, ResourceLocation> tex, Alpha<T> strength) { addLayer(new LayerGeoGlow<>(this, tex, strength)); return this; }

    /** opacity 0..1 of an entity */
    public interface Alpha<T> { float get(T entity); }

    /** opacity of the whole body (implies {@link #translucent}); at 0 the body is not drawn */
    public RenderGeoEntity<T> alpha(Alpha<T> a) { translucent = true; alpha = a; return this; }

    /** one more texture drawn over the same model (1.20 RenderLayer with entityCutout / entityTranslucent); null = nothing now */
    public RenderGeoEntity<T> overlay(Function<T, ResourceLocation> tex) {
        addLayer(new net.minecraft.client.renderer.entity.layers.LayerRenderer<T>() {
            @Override
            public void doRenderLayer(T e, float ls, float la, float pt, float age, float hy, float hp, float sc) {
                ResourceLocation t = tex.apply(e);
                if (t == null || e.isInvisible()) return;
                bindTexture(design(t));
                // the body has already written its depth: pull the overlay forward so equal surfaces do not flicker
                GlStateManager.enableBlend();
                GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                GlStateManager.enablePolygonOffset();
                GlStateManager.doPolygonOffset(-1f, -1f);
                GlStateManager.color(1f, 1f, 1f, 1f);
                renderGeo();
                GlStateManager.doPolygonOffset(0f, 0f);
                GlStateManager.disablePolygonOffset();
                GlStateManager.disableBlend();
            }

            @Override
            public boolean shouldCombineTextures() { return true; }
        });
        return this;
    }

    public RenderGeoEntity<T> scale(float s) { scale = s; return this; }

    /** switchable designs by file suffix ("" = original), asked every frame; see {@link GeoDesigns} */
    public RenderGeoEntity<T> designs(java.util.function.Supplier<String> suffix) { design = suffix; return this; }

    /** the file of the current design for a model / animation / texture location */
    public ResourceLocation design(ResourceLocation base) { return design == null ? base : GeoDesigns.variant(base, design.get()); }

    public GeoModel model() { return GeoResources.model(design(modelLoc)); }

    @Override
    protected ResourceLocation getEntityTexture(T entity) { return design(texture.apply(entity)); }

    @Override
    public void doRender(T entity, double x, double y, double z, float yaw, float partialTicks) {
        GeoModel m = model();
        if (m == null) return;
        frameModel = m;
        if (animator != null) {
            Map<String, GeoAnimation> anims = GeoResources.animations(design(animLoc));
            animator.animate(entity, m, anims, (entity.ticksExisted + partialTicks) / 20.0, partialTicks, pose);
        } else {
            pose.v = new float[0];
        }
        super.doRender(entity, x, y, z, yaw, partialTicks);
        frameModel = null;
    }

    /** RenderLiving rule: only custom names (when pointed at) or always-render tags; players keep vanilla */
    @Override
    protected boolean canRenderName(T e) {
        if (!(e instanceof net.minecraft.entity.EntityLiving)) return super.canRenderName(e);
        return super.canRenderName(e) && (e.getAlwaysRenderNameTagForRender() || e.hasCustomName() && e == renderManager.pointedEntity);
    }

    @Override
    protected void preRenderCallback(T entity, float partialTicks) {
        if (scale != 1) GlStateManager.scale(scale, scale, scale);
    }

    /** Draws the model with this frame's pose; call inside the RenderLivingBase model matrix (layers). */
    public void renderGeo() {
        GeoModel m = frameModel;
        if (m == null) return;
        GlStateManager.pushMatrix();
        // undo RenderLivingBase.prepareScale: scale(-1,-1,1) ... translate(0,-1.501,0)
        GlStateManager.translate(0, 1.501f, 0);
        GlStateManager.scale(-1, -1, 1);
        GlStateManager.disableCull();
        GeoRenderer.render(m, pose.v.length == 0 ? null : pose);
        GlStateManager.enableCull();
        GlStateManager.popMatrix();
    }

    private final class Adapter extends ModelBase {
        @Override
        public void render(Entity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch, float scale) {
            if (translucent) {
                GlStateManager.enableBlend();
                GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            }
            @SuppressWarnings("unchecked") float a = alpha == null ? 1f : Math.min(1f, alpha.get((T) entity));
            if (a > 0) {
                if (a < 1) GlStateManager.color(1f, 1f, 1f, a);
                if (a < 0.11f) GlStateManager.alphaFunc(516, 0.004f);
                renderGeo();
                if (a < 0.11f) GlStateManager.alphaFunc(516, 0.1f);
                if (a < 1) GlStateManager.color(1f, 1f, 1f, 1f);
            }
            if (translucent) GlStateManager.disableBlend();
        }
    }
}
