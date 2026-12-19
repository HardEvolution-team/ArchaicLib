package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.entity.EntityLiving;
import net.minecraft.pathfinding.PathNavigateGround;
import net.minecraft.pathfinding.PathNodeType;
import net.minecraft.world.World;

/**
 * Navigator for horror hunters: ground navigation that plans through water instead of around it. Not the
 * vanilla climber navigator any more (2.18.64): that one kept walking straight at a stale target after every
 * failed/cleared path, into walls; the gated direct approach and climbing live in {@link HunterMobility}.
 */
public class HunterNavigate extends PathNavigateGround {
    public HunterNavigate(EntityLiving e, World w) {
        super(e, w);
        setCanSwim(true);
        e.setPathPriority(PathNodeType.WATER, 0f);
    }

    @Override
    protected boolean canNavigate() {
        return super.canNavigate() || entity.isInWater() || entity.isInLava() || entity.isOnLadder();
    }
}
