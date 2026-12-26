/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.entity.*;
import net.minecraft.entity.player.*;
import net.minecraft.util.math.*;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

import java.util.*;

/**
 * Keeps entities out of moving blocks and carries those who stand on them. Boxes are compared in the coordinates of the
 * contraption, where its blocks are straight and the entity is the turned one. Players are moved by their own client.
 */
public final class ContraptionCollider {
    /** AxisAlignedBB.getCenter exists only on the client */
    private static Vec3d mid(AxisAlignedBB b) { return new Vec3d((b.minX + b.maxX) / 2, (b.minY + b.maxY) / 2, (b.minZ + b.maxZ) / 2); }
    private ContraptionCollider() {}
    private static final Map<Entity, EntityContraption> STANDS = new WeakHashMap<>();
    private static java.lang.reflect.Field floating;

    static void collide(EntityContraption c) {
        AxisAlignedBB area = c.getEntityBoundingBox().grow(2);
        for (Entity e : c.world.getEntitiesWithinAABB(Entity.class, area, e -> touches(c, e))) {
            if (e instanceof EntityPlayer && !((EntityPlayer) e).isUser()) { if (!c.world.isRemote) serverPlayer(c, e); continue; }
            if (c.world.isRemote && !(e instanceof EntityPlayer)) continue;
            resolve(c, e);
        }
    }

    private static boolean touches(EntityContraption c, Entity e) {
        return !e.isDead && !e.noClip && e != c && e != c.getRidingEntity() && !(e instanceof EntityContraption) && !(e instanceof EntityGlue) && !(e instanceof EntityHanging) && !e.isRiding()
                && !(e instanceof EntityPlayer && ((EntityPlayer) e).isSpectator()) && e.getPushReaction() == net.minecraft.block.material.EnumPushReaction.NORMAL;
    }

    /** the client moved it already; the server only must not take it for a flying or falling one */
    private static void serverPlayer(EntityContraption c, Entity e) {
        if (deepest(c, e.getEntityBoundingBox().expand(0, -.3, 0)) == null) return;
        onGround(e);
    }
    /** server: this one neither falls nor flies */
    public static void onGround(Entity e) {
        e.fallDistance = 0;
        if (!(e instanceof EntityPlayerMP) || ((EntityPlayerMP) e).connection == null) return;
        try {
            if (floating == null) floating = ReflectionHelper.findField(net.minecraft.network.NetHandlerPlayServer.class, "floatingTickCount", "field_147365_f");
            floating.setInt(((EntityPlayerMP) e).connection, 0);
        } catch (IllegalAccessException | RuntimeException x) { /* only matters where flying is forbidden */ }
    }

    private static void resolve(EntityContraption c, Entity e) {
        boolean stood = STANDS.get(e) == c, stands = false;
        float fall = e.fallDistance;
        boolean ground = e.onGround;
        if (stood) {
            Vec3d m = c.motionAt(new Vec3d(e.posX, e.posY, e.posZ));
            if (m.lengthSquared() > 1e-9 && m.lengthSquared() < 16) shift(e, m);
        }
        for (int i = 0; i < 6; i++) {
            Hit h = deepest(c, e.getEntityBoundingBox());
            if (h == null) break;
            Vec3d push = h.push;
            double up = h.top - e.getEntityBoundingBox().minY;
            boolean level = Math.abs(push.y) < .3 * push.length();
            // edges between blocks and low steps
            if (level && c.rot(1).upright() && up > 0 && up <= Math.max(e.stepHeight, .1) && (stood || stands || ground)) push = new Vec3d(0, up + 1e-4, 0);
            Vec3d n = push.normalize();
            shift(e, push.add(n.scale(1e-4)));
            Vec3d wall = c.motionAt(new Vec3d(e.posX, e.posY, e.posZ));
            double in = new Vec3d(e.motionX, e.motionY, e.motionZ).subtract(wall).dotProduct(n);
            if (n.y > .7) { stands = true; if (e.motionY < 0) e.motionY = 0; }
            else if (in < 0) { e.motionX -= n.x * in; e.motionY -= n.y * in; e.motionZ -= n.z * in; }
        }
        if (stands) { STANDS.put(e, c); e.onGround = true; e.fallDistance = 0; }
        else { if (stood) STANDS.remove(e); e.onGround = ground; e.fallDistance = fall; }
    }

    /** the world's own blocks still stop it */
    private static void shift(Entity e, Vec3d v) { e.move(MoverType.SHULKER, v.x, v.y, v.z); }

    /** is a box of the world inside one of its blocks? */
    public static boolean meets(EntityContraption c, AxisAlignedBB b) { return c.contraption != null && deepest(c, b) != null; }

    private static final class Hit { Vec3d push; double depth, top; }

    private static Hit deepest(EntityContraption c, AxisAlignedBB b) {
        Rot r = c.rot(1);
        Vec3d mid = c.toLocal(mid(b), 1);
        double hx = (b.maxX - b.minX) / 2, hy = (b.maxY - b.minY) / 2, hz = (b.maxZ - b.minZ) / 2;
        Vec3d[] own = {r.back(new Vec3d(1, 0, 0)), r.back(new Vec3d(0, 1, 0)), r.back(new Vec3d(0, 0, 1))};
        double ex = extent(own, hx, hy, hz, 0), ey = extent(own, hx, hy, hz, 1), ez = extent(own, hx, hy, hz, 2);
        Hit best = null;
        // one more below: fences are higher than their block
        for (BlockPos p : BlockPos.getAllInBox(new BlockPos(mid.x - ex, mid.y - ey - 1, mid.z - ez), new BlockPos(mid.x + ex, mid.y + ey, mid.z + ez)))
            for (AxisAlignedBB a : c.contraption.boxesAt(p)) {
                if (a.minX >= mid.x + ex || a.maxX <= mid.x - ex || a.minY >= mid.y + ey || a.maxY <= mid.y - ey || a.minZ >= mid.z + ez || a.maxZ <= mid.z - ez) continue;
                Vec3d v = separate(a, mid, own, hx, hy, hz, r == Rot.NONE);
                if (v == null || best != null && v.length() <= best.depth) continue;
                best = new Hit();
                best.depth = v.length();
                best.push = r.turn(v);
                best.top = c.toWorld(new Vec3d(a.minX, a.maxY, a.minZ), 1).y;
            }
        return best;
    }
    private static double get(Vec3d v, int i) { return i == 0 ? v.x : i == 1 ? v.y : v.z; }
    private static double extent(Vec3d[] o, double x, double y, double z, int i) { return Math.abs(get(o[0], i)) * x + Math.abs(get(o[1], i)) * y + Math.abs(get(o[2], i)) * z; }
    private static final Vec3d[] UNIT = {new Vec3d(1, 0, 0), new Vec3d(0, 1, 0), new Vec3d(0, 0, 1)};

    /** shortest way out of the box, null if they do not touch (separating axes) */
    private static Vec3d separate(AxisAlignedBB a, Vec3d mid, Vec3d[] own, double hx, double hy, double hz, boolean straight) {
        Vec3d d = mid.subtract(mid(a));
        double bx = (a.maxX - a.minX) / 2, by = (a.maxY - a.minY) / 2, bz = (a.maxZ - a.minZ) / 2, least = Double.MAX_VALUE;
        Vec3d way = null;
        for (int i = 0; i < (straight ? 3 : 15); i++) {
            Vec3d l = i < 3 ? UNIT[i] : i < 6 ? own[i - 3] : UNIT[(i - 6) / 3].crossProduct(own[(i - 6) % 3]);
            double n = l.length();
            if (n < 1e-4) continue;
            l = l.scale(1 / n);
            double off = d.dotProduct(l), depth = hx * Math.abs(own[0].dotProduct(l)) + hy * Math.abs(own[1].dotProduct(l)) + hz * Math.abs(own[2].dotProduct(l))
                    + bx * Math.abs(l.x) + by * Math.abs(l.y) + bz * Math.abs(l.z) - Math.abs(off);
            if (depth <= 1e-6) return null;
            // an edge only if it is clearly shorter than a side
            if (depth * (i < 6 ? 1 : 1.05) < least) { least = depth; way = l.scale(off < 0 ? -depth : depth); }
        }
        return way;
    }
}
