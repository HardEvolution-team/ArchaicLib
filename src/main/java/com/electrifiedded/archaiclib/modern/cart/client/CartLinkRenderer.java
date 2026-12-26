/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.cart.client;

import com.electrifiedded.archaiclib.modern.cart.CartLinks;
import com.electrifiedded.archaiclib.modern.kinetics.client.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityMinecart;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.*;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.*;

/** Draws the rods of {@link CartLinks}: a holder on each cart, a ring on it, a rod of one block that is stretched. */
public final class CartLinkRenderer {
    private final PartialModel holder, ring, rod;
    private CartLinkRenderer(PartialModel holder, PartialModel ring, PartialModel rod) { this.holder = holder; this.ring = ring; this.rod = rod; }
    /** preInit, client */
    public static void install(PartialModel holder, PartialModel ring, PartialModel rod) { MinecraftForge.EVENT_BUS.register(new CartLinkRenderer(holder, ring, rod)); }

    @SubscribeEvent
    public void draw(RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || CartLinks.LINKS.isEmpty() || mc.getRenderViewEntity() == null) return;
        long now = mc.world.getTotalWorldTime();
        CartLinks.LINKS.values().removeIf(t -> Math.abs(now - t) > 30);
        float f = e.getPartialTicks();
        Entity v = mc.getRenderViewEntity();
        GlStateManager.pushMatrix();
        GlStateManager.translate(-(v.lastTickPosX + (v.posX - v.lastTickPosX) * f), -(v.lastTickPosY + (v.posY - v.lastTickPosY) * f), -(v.lastTickPosZ + (v.posZ - v.lastTickPosZ) * f));
        mc.entityRenderer.enableLightmap();
        RenderHelper.enableStandardItemLighting();
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        GlStateManager.color(1, 1, 1, 1);
        for (long k : CartLinks.LINKS.keySet()) {
            Entity a = mc.world.getEntityByID((int) (k >> 32)), b = mc.world.getEntityByID((int) k);
            if (a instanceof EntityMinecart && b instanceof EntityMinecart) pair((EntityMinecart) a, (EntityMinecart) b, f);
        }
        RenderHelper.disableStandardItemLighting();
        mc.entityRenderer.disableLightmap();
        GlStateManager.popMatrix();
    }

    private static final class End {
        Vec3d at, tip;
        float yaw, pitch;
        double off;
    }
    private static Vec3d between(Entity e, float f) { return new Vec3d(e.lastTickPosX + (e.posX - e.lastTickPosX) * f, e.lastTickPosY + (e.posY - e.lastTickPosY) * f, e.lastTickPosZ + (e.posZ - e.lastTickPosZ) * f); }
    private static Vec3d yaw(Vec3d v, double deg) { double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r); return new Vec3d(v.x * c + v.z * s, v.y, v.z * c - v.x * s); }
    private static Vec3d pitch(Vec3d v, double deg) { double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r); return new Vec3d(v.x * c - v.y * s, v.x * s + v.y * c, v.z); }

    /** the same turns as the cart itself gets */
    private static End end(EntityMinecart c, Vec3d middle, float f) {
        End o = new End();
        Vec3d p = between(c, f), rail = c.getPos(p.x, p.y, p.z);
        o.yaw = c.prevRotationYaw + MathHelper.wrapDegrees(c.rotationYaw - c.prevRotationYaw) * f;
        o.pitch = c.prevRotationPitch + (c.rotationPitch - c.prevRotationPitch) * f;
        Vec3d front = p.add(yaw(new Vec3d(.5, 0, 0), 180 - o.yaw)), back = p.add(yaw(new Vec3d(-.5, 0, 0), 180 - o.yaw));
        double y = p.y;
        if (rail != null) {
            Vec3d a = c.getPosOffset(p.x, p.y, p.z, .3), b = c.getPosOffset(p.x, p.y, p.z, -.3);
            front = a == null ? rail : a;
            back = b == null ? rail : b;
            p = rail;
            y = (front.y + back.y) / 2;
            Vec3d d = back.subtract(front);
            if (d.length() != 0) { d = d.normalize(); o.yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)); o.pitch = (float) (Math.atan(d.y) * 73); }
        }
        o.at = new Vec3d(p.x, y + .5, p.z);
        o.off = front.squareDistanceTo(middle) > back.squareDistanceTo(middle) ? -13 / 16d : 13 / 16d;
        o.yaw = 180 - o.yaw;
        o.pitch = -o.pitch;
        o.tip = yaw(pitch(new Vec3d(o.off, 0, 0), o.pitch), o.yaw).add(o.at);
        return o;
    }

    private void pair(EntityMinecart a, EntityMinecart b, float f) {
        Vec3d middle = between(a, f).add(between(b, f)).scale(.5);
        End x = end(a, middle, f), y = end(b, middle, f);
        Vec3d d = y.tip.subtract(x.tip);
        float yaw = (float) -Math.toDegrees(Math.atan2(d.z, d.x)), pitch = (float) Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        for (End o : new End[]{x, y}) {
            light(o.at);
            GlStateManager.pushMatrix();
            GlStateManager.translate(o.at.x, o.at.y, o.at.z);
            GlStateManager.rotate(o.yaw, 0, 1, 0);
            GlStateManager.rotate(o.pitch, 0, 0, 1);
            GlStateManager.translate(o.off, 0, 0);
            float turn = o.off < 0 ? 180 : 0;
            GlStateManager.rotate(turn, 0, 1, 0);
            part(holder);
            GlStateManager.rotate(yaw - o.yaw, 0, 1, 0);
            part(ring);
            GlStateManager.popMatrix();
        }
        light(middle);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x.tip.x, x.tip.y, x.tip.z);
        GlStateManager.rotate(yaw, 0, 1, 0);
        GlStateManager.rotate(pitch, 0, 0, 1);
        GlStateManager.scale(d.length(), 1, 1);
        part(rod);
        GlStateManager.popMatrix();
    }
    private static void part(PartialModel m) { if (m.model() != null) RotorMesh.draw(m.model(), Blocks.AIR.getDefaultState()); }
    private static void light(Vec3d v) { int l = Minecraft.getMinecraft().world.getCombinedLight(new BlockPos(v.x, v.y, v.z), 0); OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, l & 65535, l >> 16); }
}
