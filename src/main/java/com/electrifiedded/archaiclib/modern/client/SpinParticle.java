/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleSimpleAnimated;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.*;
import net.minecraft.world.World;

/** Flies around an axis and shows which way and how fast something turns. */
public final class SpinParticle extends ParticleSimpleAnimated {
    private final Vec3d middle;
    private final Axis axis;
    private final float to, speed;
    private float radius;

    private SpinParticle(World w, Vec3d m, Axis a, int color, float from, float to, float speed) {
        super(w, m.x, m.y, m.z, 160, 8, 0);
        middle = m; axis = a; radius = from; this.to = to; this.speed = speed;
        motionX = motionY = motionZ = 0;
        particleScale *= .75f;
        particleMaxAge = 10 + rand.nextInt(32);
        setColor(color); setColorFade(color);
        move(0, 0, 0);
        prevPosX = posX; prevPosY = posY; prevPosZ = posZ;
    }
    public static void ring(World w, BlockPos p, Axis a, int color, float from, float to, float speed) {
        for (int i = 0; i < 20; i++) com.electrifiedded.archaiclib.modern.world.IRelayWorld.addParticle(w, new SpinParticle(w, new Vec3d(p).add(.5, .5, .5), a, color, from, to, speed));
    }
    @Override public void onUpdate() { super.onUpdate(); radius += (to - radius) * .1f; }
    @Override
    public void move(double x, double y, double z) {
        if (axis == null) return;
        double t = Math.toRadians(world.getTotalWorldTime() * speed % 360 - speed / 2 * particleAge * particleAge / particleMaxAge), c = Math.cos(t) * radius, s = Math.sin(t) * radius;
        setPosition(middle.x + (axis == Axis.X ? 0 : axis == Axis.Y ? c : -s), middle.y + (axis == Axis.X ? c : axis == Axis.Y ? 0 : c), middle.z + (axis == Axis.X ? s : axis == Axis.Y ? -s : 0));
    }
}
