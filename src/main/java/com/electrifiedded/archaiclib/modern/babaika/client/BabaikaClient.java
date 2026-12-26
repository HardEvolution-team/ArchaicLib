package com.electrifiedded.archaiclib.modern.babaika.client;

import com.electrifiedded.archaiclib.modern.babaika.BabaikaSpec;
import com.electrifiedded.archaiclib.modern.babaika.EntityBabaika;
import com.electrifiedded.archaiclib.modern.geo.GeoAnimator;
import com.electrifiedded.archaiclib.modern.geo.GeoAnimator.Request;
import com.electrifiedded.archaiclib.modern.geo.client.RenderGeoEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.fml.client.registry.RenderingRegistry;

/** CaveDwellerRenderer/Model/EyesLayer for any babaika: geo + animation controller + head look + eyes glow. */
public final class BabaikaClient {
    private BabaikaClient() {}

    /** GeckoLib AnimationState.isMoving() */
    static boolean moving(EntityBabaika e) { return e.limbSwingAmount > 0.15f || e.limbSwingAmount < -0.15f; }

    /** CaveDwellerEntity.predicate (pleaseStopMoving is server-only in the original, so it is always false here too) */
    static GeoAnimator<EntityBabaika> animator(BabaikaSpec s) {
        return new GeoAnimator<EntityBabaika>()
                .controller("controller", 3, (e, c) -> {
                    BlockPos p = new BlockPos(e);
                    boolean mv = moving(e);
                    if (e.cfg.smart_ai ? e.isCrawling() : e.solid(p.up()) || e.isCrawling() && e.solid(p)) return Request.loop(s.anim("crawl"));
                    if (e.cfg.smart_ai ? e.isCrouchingCD() : e.solid(p.up(2))) return Request.loop(s.anim(mv ? "crouch_run_new" : "crouch_idle"));
                    if (e.isAggressive()) return mv ? Request.loop(s.anim("new_run")) : spotted(s, true);
                    if (e.isFleeingSynced()) return Request.loop(s.anim(mv ? "flee" : "run_idle"));
                    if (!e.isSpotted() || mv) return Request.loop(s.anim(mv ? "calm_move" : "calm_idle"));
                    return spotted(s, false);
                })
                // CaveDwellerModel.setCustomAnimations: head follows the look direction
                .hook((e, model, pose, pt) -> {
                    int head = model.boneIndex(s.HEAD_BONE);
                    if (head < 0 || pose.v.length == 0) return;
                    float yawHead = e.prevRotationYawHead + (e.rotationYawHead - e.prevRotationYawHead) * pt;
                    float yawBody = e.prevRenderYawOffset + (e.renderYawOffset - e.prevRenderYawOffset) * pt;
                    float yaw = MathHelper.wrapDegrees(yawHead - yawBody);
                    float pitch = e.prevRotationPitch + (e.rotationPitch - e.prevRotationPitch) * pt;
                    pose.v[head * 9] = pitch * (float) (Math.PI / 180);
                    pose.v[head * 9 + 1] = yaw * (float) (Math.PI / 180);
                });
    }

    /** aggressive + standing: run_idle, except Pale Hound which idles in its looping "spotted" */
    private static Request spotted(BabaikaSpec s, boolean chaseIdle) {
        if (chaseIdle && !s.SPOTTED_LOOPS) return Request.loop(s.anim("run_idle"));
        return s.SPOTTED_LOOPS ? Request.loop(s.anim("spotted")) : Request.hold(s.anim("spotted"));
    }

    public static void register(BabaikaSpec s, Class<? extends EntityBabaika> cls) {
        String m = s.modid, n = s.NAME;
        ResourceLocation geo = new ResourceLocation(m, "geo/" + n + ".geo.json");
        ResourceLocation anim = new ResourceLocation(m, "animations/" + n + ".animation.json");
        ResourceLocation tex = new ResourceLocation(m, "textures/entity/" + n + "_texture.png");
        ResourceLocation eyes = new ResourceLocation(m, "textures/entity/" + n + "_eyes_texture.png");
        GeoAnimator<EntityBabaika> a = animator(s);
        RenderingRegistry.registerEntityRenderingHandler(cls, rm ->
                new RenderGeoEntity<EntityBabaika>(rm, geo, anim, a, e -> tex, s.SHADOW)
                        .designs(() -> s.cfg.new_design ? "_new" : "").scale(s.RENDER_SCALE).glow(eyes));
    }
}
