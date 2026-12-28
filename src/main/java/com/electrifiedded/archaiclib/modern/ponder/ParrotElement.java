/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.EntityParrot;
import net.minecraft.util.math.*;

import java.util.function.Supplier;

public class ParrotElement extends PonderElement.InScene {
    protected final Vec3d location;
    protected EntityParrot entity;
    private final Supplier<? extends ParrotPose> first;
    private ParrotPose pose;
    /** drawn on top of its head, turned as the bird is; for hats */
    @javax.annotation.Nullable public Runnable hat;

    public ParrotElement(Vec3d at, Supplier<? extends ParrotPose> p) { location = at; first = p; pose = p.get(); }

    private void make(PonderScene s) { if (entity == null) { entity = pose.create(s.world); entity.rotationYaw = entity.prevRotationYaw = 180; } }
    @Override
    protected void reset(PonderScene s) {
        pose = first.get();
        entity = null;
        hat = null;
    }
    @Override
    protected void tick(PonderScene s) {
        make(s);
        entity.ticksExisted++;
        entity.prevRotationYawHead = entity.rotationYawHead;
        entity.oFlapSpeed = entity.flapSpeed;
        entity.oFlap = entity.flap;
        entity.onGround = true;
        entity.prevPosX = entity.posX; entity.prevPosY = entity.posY; entity.prevPosZ = entity.posZ;
        entity.prevRotationYaw = entity.rotationYaw; entity.prevRotationPitch = entity.rotationPitch;
        pose.tick(s, entity, location);
        entity.lastTickPosX = entity.posX; entity.lastTickPosY = entity.posY; entity.lastTickPosZ = entity.posZ;
    }
    public void setPose(ParrotPose p) { pose = p; }
    public void setPositionOffset(Vec3d v, boolean now) {
        if (entity == null) return;
        entity.setPosition(v.x, v.y, v.z);
        if (now) { entity.prevPosX = v.x; entity.prevPosY = v.y; entity.prevPosZ = v.z; }
    }
    public void setRotation(Vec3d v, boolean now) {
        if (entity == null) return;
        entity.rotationPitch = (float) v.x;
        entity.rotationYaw = (float) v.y;
        if (now) { entity.prevRotationPitch = entity.rotationPitch; entity.prevRotationYaw = entity.rotationYaw; }
    }
    public Vec3d getPositionOffset() { return entity == null ? Vec3d.ZERO : entity.getPositionVector(); }
    public Vec3d getRotation() { return entity == null ? Vec3d.ZERO : new Vec3d(entity.rotationPitch, entity.rotationYaw, 0); }

    @Override
    protected void draw(PonderScene s, int step, float partial) {
        if (step != LAST) return;
        make(s);
        GlStateManager.translate(location.x, location.y, location.z);
        place(entity, partial);
        GlStateManager.rotate(entity.prevRotationYaw + MathHelper.wrapDegrees(entity.rotationYaw - entity.prevRotationYaw) * partial, 0, 1, 0);
        // the matrix turns it already
        float yaw = entity.rotationYaw, before = entity.prevRotationYaw;
        entity.rotationYaw = entity.prevRotationYaw = entity.renderYawOffset = entity.prevRenderYawOffset = entity.rotationYawHead = entity.prevRotationYawHead = 0;
        show(entity, partial);
        entity.rotationYaw = yaw;
        entity.prevRotationYaw = before;
        if (hat != null) { GlStateManager.pushMatrix(); hat.run(); GlStateManager.popMatrix(); }
    }
    static void place(Entity e, float p) { GlStateManager.translate(e.prevPosX + (e.posX - e.prevPosX) * p, e.prevPosY + (e.posY - e.prevPosY) * p, e.prevPosZ + (e.posZ - e.prevPosZ) * p); }
    static void show(Entity e, float partial) {
        RenderManager m = Minecraft.getMinecraft().getRenderManager();
        boolean shadow = m.isRenderShadow();
        m.setRenderShadow(false);
        GlStateManager.pushMatrix();
        GlStateManager.color(1, 1, 1, 1);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
        try { m.renderEntity(e, 0, 0, 0, 0, partial, false); }
        finally { GlStateManager.popMatrix(); m.setRenderShadow(shadow); }
        GlStateManager.enableRescaleNormal();
        PonderScene.lightOn();
    }
}
