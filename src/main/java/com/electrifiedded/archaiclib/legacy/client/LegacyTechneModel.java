package com.electrifiedded.archaiclib.legacy.client;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.entity.Entity;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Data-driven replacement for the countless 1.2-1.7 Techne-exported models ("ModelFoo extends ModelBase" with one
 * ModelRenderer field per box, addBox/setRotationPoint/setRotation in the constructor and every box rendered flat).
 * Boxes are given as rows {@code u, v, x, y, z, w, h, d, px, py, pz, rx, ry, rz} (optionally a 15th value: mirror
 * 0/1, default 1 as Techne exports). Each frame the rotations are reset to the exported pose, then the optional
 * {@link Animator} (the old setRotationAngles body) may change them.
 */
@SideOnly(Side.CLIENT)
public class LegacyTechneModel extends ModelBase {

    /** the 1.x setRotationAngles body: (model, limbSwing, limbAmount, age, headYaw, headPitch, scale, entity) */
    @FunctionalInterface
    public interface Animator {
        void animate(LegacyTechneModel m, float limbSwing, float limbAmount, float age, float headYaw, float headPitch, float scale, Entity entity);
    }

    private final Map<String, ModelRenderer> parts = new LinkedHashMap<>();
    private final Map<String, float[]> pose = new LinkedHashMap<>();
    private Animator animator;

    /**
     * @param names part names (used by {@link #part}); same length as {@code boxes}
     * @param boxes rows as described in the class comment
     */
    public LegacyTechneModel(int texWidth, int texHeight, String[] names, float[][] boxes) {
        this.textureWidth = texWidth;
        this.textureHeight = texHeight;
        for (int i = 0; i < boxes.length; i++) {
            float[] b = boxes[i];
            ModelRenderer r = new ModelRenderer(this, (int) b[0], (int) b[1]);
            r.mirror = b.length < 15 || b[14] != 0F;
            r.addBox(b[2], b[3], b[4], (int) b[5], (int) b[6], (int) b[7]);
            r.setRotationPoint(b[8], b[9], b[10]);
            r.setTextureSize(texWidth, texHeight);
            String n = names != null && i < names.length ? names[i] : "box" + i;
            parts.put(n, r);
            pose.put(n, new float[]{b[11], b[12], b[13]});
        }
        resetPose();
    }

    public LegacyTechneModel animate(Animator a) {
        this.animator = a;
        return this;
    }

    /** @return the box of that name (null if unknown) */
    public ModelRenderer part(String name) {
        return parts.get(name);
    }

    private void resetPose() {
        for (Map.Entry<String, ModelRenderer> e : parts.entrySet()) {
            float[] p = pose.get(e.getKey());
            e.getValue().rotateAngleX = p[0];
            e.getValue().rotateAngleY = p[1];
            e.getValue().rotateAngleZ = p[2];
        }
    }

    @Override
    public void render(Entity entity, float limbSwing, float limbAmount, float age, float headYaw, float headPitch, float scale) {
        setRotationAngles(limbSwing, limbAmount, age, headYaw, headPitch, scale, entity);
        for (ModelRenderer r : parts.values()) r.render(scale);
    }

    @Override
    public void setRotationAngles(float limbSwing, float limbAmount, float age, float headYaw, float headPitch, float scale, Entity entity) {
        resetPose();
        if (animator != null) animator.animate(this, limbSwing, limbAmount, age, headYaw, headPitch, scale, entity);
    }
}
