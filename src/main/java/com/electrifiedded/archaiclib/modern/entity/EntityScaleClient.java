package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** The model of a scaled creature, and how far a big player reaches for creatures. */
public final class EntityScaleClient {
    private EntityScaleClient() {}

    static void init() { MinecraftForge.EVENT_BUS.register(EntityScaleClient.class); }

    static void receive(int id, float scale) {
        Minecraft mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            Entity e = mc.world == null ? null : mc.world.getEntityByID(id);
            if (e instanceof EntityLivingBase) EntityScale.store((EntityLivingBase) e, scale);
        });
    }

    /** whether the matrix was pushed, one entry per nested render */
    private static final java.util.ArrayDeque<Boolean> pushed = new java.util.ArrayDeque<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void before(RenderLivingEvent.Pre<EntityLivingBase> ev) {
        float s = EntityScale.get(ev.getEntity());
        // the picture in the inventory keeps its size; it is told apart by its partial tick of exactly 1
        boolean on = s != 1 && !(ev.getPartialRenderTick() == 1 && ev.getX() == 0 && ev.getY() == 0 && ev.getZ() == 0);
        pushed.push(on);
        if (!on) return;
        GlStateManager.pushMatrix();
        GlStateManager.translate(ev.getX(), ev.getY(), ev.getZ());
        GlStateManager.scale(s, s, s);
        GlStateManager.translate(-ev.getX(), -ev.getY(), -ev.getZ());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void after(RenderLivingEvent.Post<EntityLivingBase> ev) {
        Boolean on = pushed.poll();
        if (on != null && on) GlStateManager.popMatrix();
    }

    /** after getMouseOver: a creature between 3 blocks and the longer arm */
    public static void reach(float partial) {
        Minecraft mc = Minecraft.getMinecraft();
        Entity v = mc.getRenderViewEntity();
        if (!(v instanceof EntityPlayer) || mc.world == null) return;
        float s = EntityScale.get(v);
        if (s <= 1 || mc.objectMouseOver != null && mc.objectMouseOver.typeOfHit == RayTraceResult.Type.ENTITY) return;
        double far = 3 * s;
        Vec3d eye = v.getPositionEyes(partial), look = v.getLook(partial), end = eye.add(look.x * far, look.y * far, look.z * far);
        double best = mc.objectMouseOver != null && mc.objectMouseOver.typeOfHit == RayTraceResult.Type.BLOCK ? mc.objectMouseOver.hitVec.distanceTo(eye) : far;
        Entity hit = null;
        Vec3d at = null;
        for (Entity e : mc.world.getEntitiesWithinAABBExcludingEntity(v, v.getEntityBoundingBox().expand(look.x * far, look.y * far, look.z * far).grow(1))) {
            if (!e.canBeCollidedWith() || e.getLowestRidingEntity() == v.getLowestRidingEntity()) continue;
            RayTraceResult r = e.getEntityBoundingBox().grow(e.getCollisionBorderSize()).calculateIntercept(eye, end);
            if (r == null || r.hitVec.distanceTo(eye) >= best) continue;
            best = r.hitVec.distanceTo(eye);
            hit = e;
            at = r.hitVec;
        }
        if (hit == null) return;
        mc.objectMouseOver = new RayTraceResult(hit, at);
        if (hit instanceof EntityLivingBase) mc.pointedEntity = hit;
    }
}
