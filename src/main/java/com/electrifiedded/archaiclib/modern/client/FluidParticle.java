/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleDigging;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;

/** A drop with the picture and the colour of any fluid. Client. */
public final class FluidParticle extends ParticleDigging {
    private FluidParticle(World w, FluidStack f, double x, double y, double z, double mx, double my, double mz) {
        super(w, x, y, z, mx, my, mz, Blocks.STONE.getDefaultState());
        setBlockPos(new BlockPos(x, y, z));
        motionX = mx; motionY = my; motionZ = mz;
        setParticleTexture(Minecraft.getMinecraft().getTextureMapBlocks().getAtlasSprite(f.getFluid().getStill(f).toString()));
        int c = f.getFluid().getColor(f);
        setRBGColorF((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f);
    }

    public static void spawn(World w, FluidStack f, double x, double y, double z, double mx, double my, double mz) {
        if (f != null) com.electrifiedded.archaiclib.modern.world.IRelayWorld.addParticle(w, new FluidParticle(w, f, x, y, z, mx, my, mz));
    }
}
