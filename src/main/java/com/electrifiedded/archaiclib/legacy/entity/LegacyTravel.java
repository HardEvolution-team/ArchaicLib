package com.electrifiedded.archaiclib.legacy.entity;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ITeleporter;

/**
 * 1.7 {@code entity.travelToDimension(dim)} followed by {@code setPositionAndUpdate(x, y, z)}: moves an entity to another
 * dimension straight to the given spot, without the vanilla nether-portal search/creation (which 1.7 mods with their own
 * "click a block to travel" portals did not want either). Server side only; returns the entity in the new world (players
 * keep their instance, other entities are re-created by 1.12).
 */
public final class LegacyTravel {
    private LegacyTravel() {}

    /** Teleporter that only places the entity at a fixed position. */
    public static ITeleporter at(double x, double y, double z) {
        return new ITeleporter() {
            @Override
            public void placeEntity(World world, Entity entity, float yaw) {
                entity.motionX = entity.motionY = entity.motionZ = 0;
                entity.fallDistance = 0;
                entity.setLocationAndAngles(x, y, z, entity.rotationYaw, entity.rotationPitch);
            }
        };
    }

    public static Entity travelToDimension(Entity entity, int dim, double x, double y, double z) {
        if (entity.world.isRemote) return entity;
        if (entity.dimension == dim) {
            if (entity instanceof EntityPlayerMP p) p.connection.setPlayerLocation(x, y, z, p.rotationYaw, p.rotationPitch);
            else entity.setPositionAndUpdate(x, y, z);
            entity.fallDistance = 0;
            return entity;
        }
        Entity moved = entity.changeDimension(dim, at(x, y, z));
        if (moved instanceof EntityPlayerMP p) {
            p.connection.setPlayerLocation(x, y, z, p.rotationYaw, p.rotationPitch);
            p.fallDistance = 0;
        }
        return moved != null ? moved : entity;
    }
}
