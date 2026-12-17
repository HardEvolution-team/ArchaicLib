package com.electrifiedded.archaiclib.modern.net;

import com.electrifiedded.archaiclib.modern.client.ModernParticles;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.Random;

@SideOnly(Side.CLIENT)
final class ModernNetClient {
    private static final Random RND = new Random();

    private ModernNetClient() {}

    /** client half of 1.20 ServerLevel.sendParticles (ClientPacketListener.handleParticleEvent) */
    static void particles(World w, String id, double x, double y, double z, int count, float dx, float dy, float dz, float speed) {
        if (count == 0) {
            ModernParticles.spawnAny(w, id, x, y, z, dx * speed, dy * speed, dz * speed);
            return;
        }
        for (int i = 0; i < count; i++)
            ModernParticles.spawnAny(w, id, x + RND.nextGaussian() * dx, y + RND.nextGaussian() * dy, z + RND.nextGaussian() * dz,
                    RND.nextGaussian() * speed, RND.nextGaussian() * speed, RND.nextGaussian() * speed);
    }
}
