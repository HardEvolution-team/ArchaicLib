package com.electrifiedded.archaiclib.modern.geo.client;

import com.electrifiedded.archaiclib.modern.geo.GeoAnimator;
import com.electrifiedded.archaiclib.modern.geo.GeoModel;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.HashMap;
import java.util.Map;

/**
 * Armour drawn from a geo model: each root bone named after a part of the body (Head, Body, RightArm, LeftArm, RightLeg,
 * LeftLeg) is moved with that part. The angles come from the armour model the game would have used, so zombies, armour
 * stands and players all fit. Used through {@code ModernTools.Armor.geo(...)}.
 */
@SideOnly(Side.CLIENT)
public final class GeoArmorModel extends ModelBiped {
    private static final Map<ResourceLocation, GeoArmorModel> CACHE = new HashMap<>();
    private final ResourceLocation loc;
    private final GeoAnimator.Pose pose = new GeoAnimator.Pose();
    private ModelBiped base;

    private GeoArmorModel(ResourceLocation loc) { super(0f); this.loc = loc; }

    public static GeoArmorModel of(ResourceLocation model, ModelBiped base) {
        GeoArmorModel m = CACHE.computeIfAbsent(model, GeoArmorModel::new);
        m.base = base;
        return m;
    }

    @Override
    public void setLivingAnimations(EntityLivingBase e, float swing, float amount, float pt) {
        super.setLivingAnimations(e, swing, amount, pt);
        if (base != null) base.setLivingAnimations(e, swing, amount, pt);
    }

    @Override
    public void render(Entity e, float swing, float amount, float age, float yaw, float pitch, float scale) {
        GeoModel m = GeoResources.model(loc);
        if (m == null) return;
        ModelBiped b = base == null ? this : base;
        if (b != this) {
            b.setModelAttributes(this);
            b.isSneak = isSneak;
            b.leftArmPose = leftArmPose;
            b.rightArmPose = rightArmPose;
        }
        b.setVisible(true); // postRender ignores hidden parts, and the flags are left over from another slot
        b.setRotationAngles(swing, amount, age, yaw, pitch, scale, e);
        for (int root : m.roots) {
            String name = m.bones[root].name;
            ModelRenderer part = part(b, name);
            if (part == null) continue;
            pose.reset(m);
            for (int o : m.roots) if (o != root) pose.drop(o);
            GlStateManager.pushMatrix();
            if (isChild) {
                if (part == b.bipedHead) { GlStateManager.scale(0.75f, 0.75f, 0.75f); GlStateManager.translate(0f, 16f * scale, 0f); }
                else { GlStateManager.scale(0.5f, 0.5f, 0.5f); GlStateManager.translate(0f, 24f * scale, 0f); }
            } else if (e.isSneaking()) GlStateManager.translate(0f, 0.2f, 0f);
            part.postRender(scale);
            // the bone hangs at its own pivot in the file, the part has just moved the origin there
            GeoModel.Bone bone = m.bones[root];
            GlStateManager.translate(bone.pivotX * scale, (bone.pivotY - 24f) * scale, -bone.pivotZ * scale);
            GeoRenderer.renderInModelSpace(m, pose);
            GlStateManager.popMatrix();
        }
    }

    private static ModelRenderer part(ModelBiped b, String bone) {
        switch (bone.toLowerCase(java.util.Locale.ROOT).replace("_", "")) {
            case "head": return b.bipedHead;
            case "body": return b.bipedBody;
            case "rightarm": return b.bipedRightArm;
            case "leftarm": return b.bipedLeftArm;
            case "rightleg": return b.bipedRightLeg;
            case "leftleg": return b.bipedLeftLeg;
            default: return null;
        }
    }
}
