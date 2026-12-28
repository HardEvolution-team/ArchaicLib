/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.air.client;

import com.electrifiedded.archaiclib.modern.air.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.*;

/** A puff that goes along with a stream of air and takes the colour of what the air has come through. */
@SideOnly(Side.CLIENT)
public final class AirParticle extends Particle {
    /** puffs per tick and stream */
    public static float density = .5f;

    public static void blow(AirCurrent a, World w, BlockPos p) {
        if (w.rand.nextFloat() >= density) return;
        double d = a.pushes() ? .5 : a.reach() + .5;
        EnumFacing f = a.side();
        com.electrifiedded.archaiclib.modern.world.IRelayWorld.addParticle(w, new AirParticle(a, w, p.getX() + .5 + f.getXOffset() * d, p.getY() + .5 + f.getYOffset() * d, p.getZ() + .5 + f.getZOffset() * d));
    }

    private final AirCurrent air;

    private AirParticle(AirCurrent a, World w, double x, double y, double z) {
        super(w, x, y, z);
        air = a;
        particleScale *= .75f;
        particleMaxAge = 40;
        canCollide = false;
        motionX = motionY = motionZ = 0;
        setPosition(x + (rand.nextFloat() - .5) * .5, y + (rand.nextFloat() - .5) * .5, z + (rand.nextFloat() - .5) * .5);
        prevPosX = posX; prevPosY = posY; prevPosZ = posZ;
        colour(0xEEEEEE, 0xEEEEEE, .25f);
        setParticleTextureIndex(7);
    }

    private void colour(int a, int b, float alpha) {
        float t = rand.nextFloat();
        setRBGColorF(mix(a >> 16, b >> 16, t), mix(a >> 8, b >> 8, t), mix(a, b, t));
        setAlphaF(alpha);
    }
    private static float mix(int a, int b, float t) { a &= 255; b &= 255; return (a + (b - a) * t) / 255; }

    @Override
    public void onUpdate() {
        prevPosX = posX; prevPosY = posY; prevPosZ = posZ;
        AxisAlignedBB b = air.gone() ? null : air.bounds();
        if (particleAge++ >= particleMaxAge || b == null || !b.grow(.25).contains(new Vec3d(posX, posY, posZ))) { setExpired(); return; }
        double d = air.distance(posX, posY, posZ) + .5;
        if (d > air.reach() + 1 || d < -.25) { setExpired(); return; }
        double v = (air.pushes() ? 1 : -1) / 8d * (air.reach() - (d - 1)) * .5;
        EnumFacing f = air.side();
        motionX = f.getXOffset() * v;
        motionY = f.getYOffset() * v;
        motionZ = f.getZOffset() * v;
        AirProcess p = air.processAt(d - .5);
        if (p == null) {
            colour(0xEEEEEE, 0xEEEEEE, .25f);
            setParticleTextureIndex(7 - MathHelper.clamp((int) (d / Math.max(air.reach(), 1) * 8) + rand.nextInt(4), 0, 7));
        } else {
            colour(p.colour1(), p.colour2(), p.opacity());
            setParticleTextureIndex(7 - rand.nextInt(3));
            EnumParticleTypes e = p.extra(rand);
            if (e != null) world.spawnParticle(e, posX, posY, posZ, motionX * .125, motionY * .125, motionZ * .125);
        }
        move(motionX, motionY, motionZ);
    }
}
