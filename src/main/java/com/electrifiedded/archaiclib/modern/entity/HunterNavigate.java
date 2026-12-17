package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.entity.EntityLiving;
import net.minecraft.pathfinding.PathNavigateClimber;
import net.minecraft.pathfinding.PathNodeType;
import net.minecraft.world.World;

/**
 * Navigator for horror hunters (2.17.64): climber navigation (direct approach when no path, walls are climbed
 * by {@link HunterMobility}) that plans through water instead of around it.
 */
public class HunterNavigate extends PathNavigateClimber {
    public HunterNavigate(EntityLiving e, World w) {
        super(e, w);
        setCanSwim(true);
        e.setPathPriority(PathNodeType.WATER, 0f);
    }

    @Override
    protected boolean canNavigate() {
        return super.canNavigate() || entity.isInWater() || entity.isInLava();
    }
}
