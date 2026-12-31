/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe.client;

import com.electrifiedded.archaiclib.modern.client.FluidBox;
import com.electrifiedded.archaiclib.modern.client.FluidParticle;
import com.electrifiedded.archaiclib.modern.fluid.pipe.PipeFlow;
import com.electrifiedded.archaiclib.modern.fluid.pipe.PipeSide;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;

/** Drops and streams of pipes. */
public final class PipeFx {
    private PipeFx() {}
    private static final double RIM = 1 / 4d + 1 / 64d;

    /** fluids (by name) that steam above a pipe with air over it */
    public static final java.util.Set<String> STEAMING = new java.util.HashSet<>();

    public static void tick(World w, BlockPos pos, EnumFacing side, PipeSide.Flow flow, boolean open, boolean splash) {
        Entity v = Minecraft.getMinecraft().getRenderViewEntity();
        if (v == null || v.getDistanceSqToCenter(pos) > 20 * 20) return;
        if (!STEAMING.isEmpty() && w.rand.nextInt(128) == 0 && STEAMING.contains(flow.fluid.getFluid().getName()) && w.isAirBlock(pos.up()) && v.getDistanceSqToCenter(pos) < 24 * 24)
            w.spawnParticle(net.minecraft.util.EnumParticleTypes.CLOUD, pos.getX() + .4 + w.rand.nextDouble() * .2, pos.getY() + .78, pos.getZ() + .4 + w.rand.nextDouble() * .2, 0, .023, 0);
        if (open) { pour(w, pos, side, flow.fluid, flow.inbound); if (splash) pour(w, pos, side, flow.fluid, flow.inbound); }
        else if (splash || w.rand.nextFloat() < 1 / 1000f) drip(w, pos, side, flow.fluid);
    }

    private static double r(World w) { return (w.rand.nextDouble() - .5) * 2 * RIM * .75; }

    private static void pour(World w, BlockPos pos, EnumFacing d, FluidStack f, boolean in) {
        double out = .5 + w.rand.nextDouble() / 4;
        double x = d.getAxis() == EnumFacing.Axis.X ? d.getXOffset() * out : r(w), y = d.getAxis() == EnumFacing.Axis.Y ? d.getYOffset() * out : r(w), z = d.getAxis() == EnumFacing.Axis.Z ? d.getZOffset() * out : r(w);
        double mx = x / 16, my = y / 16, mz = z / 16;
        if (in) {
            x += mx; y += my; z += mz;
            mx = (d.getXOffset() * .5 - x) / 16; my = (d.getYOffset() * .5 - y) / 16; mz = (d.getZOffset() * .5 - z) / 16;
        }
        FluidParticle.spawn(w, f, pos.getX() + .5 + x, pos.getY() + .5 + y, pos.getZ() + .5 + z, mx, my, mz);
    }

    private static void drip(World w, BlockPos pos, EnumFacing d, FluidStack f) {
        double a = w.rand.nextDouble() * Math.PI * 2, u = Math.cos(a) * RIM, v = Math.sin(a) * RIM;
        double x = d.getXOffset() * .45, y = d.getYOffset() * .45, z = d.getZOffset() * .45;
        switch (d.getAxis()) { case X: y += u; z += v; break; case Y: x += u; z += v; break; default: x += u; y += v; }
        FluidParticle.spawn(w, f, pos.getX() + .5 + x, pos.getY() + .5 + y, pos.getZ() + .5 + z, 0, 0, 0);
    }

    /** what runs through a pipe with a window; the matrix stands at its block */
    public static void streams(PipeFlow p, double radius, float partial) {
        for (EnumFacing d : EnumFacing.VALUES) {
            PipeSide.Flow f = p.flow(d);
            if (f == null) continue;
            double n = f.progress(partial) / 2;
            if (n <= 0) continue;
            // inwards it starts at the end of the pipe, outwards in the middle
            double from = f.inbound ? .5 - n : 0, to = f.inbound ? .5 : n;
            double[] a = {.5 - radius, .5 - radius, .5 - radius}, b = {.5 + radius, .5 + radius, .5 + radius};
            int i = d.getAxis().ordinal();
            boolean plus = d.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
            a[i] = plus ? .5 + from : .5 - to;
            b[i] = plus ? .5 + to : .5 - from;
            FluidBox.draw(f.fluid, a[0], a[1], a[2], b[0], b[1], b[2], true, true);
        }
    }
}
