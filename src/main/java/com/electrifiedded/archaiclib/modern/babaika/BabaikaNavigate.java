package com.electrifiedded.archaiclib.modern.babaika;

import net.minecraft.entity.Entity;
import net.minecraft.pathfinding.Path;
import com.electrifiedded.archaiclib.modern.entity.HunterNavigate;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * WallClimberNavigation + the original's two mixins: paths are computed with the crawling (0.5 high) box so
 * the creature plans through 1-block gaps, and it may re-path mid-air while crawling or before it has spawned.
 */
public class BabaikaNavigate extends HunterNavigate {
    private final EntityBabaika cd;

    public BabaikaNavigate(EntityBabaika e, World w) {
        super(e, w);
        cd = e;
    }

    private Path crawling(java.util.function.Supplier<Path> f) {
        boolean was = cd.isCrawling();
        float h = cd.height;
        cd.setCrawling(true);
        try {
            return f.get();
        } finally {
            cd.setCrawling(was);
            if (cd.height != h) cd.refreshDimensions();
        }
    }

    @Override
    public Path getPathToPos(BlockPos pos) { return crawling(() -> super.getPathToPos(pos)); }

    @Override
    public Path getPathToEntityLiving(Entity e) { return crawling(() -> super.getPathToEntityLiving(e)); }

    @Override
    protected boolean canNavigate() {
        return super.canNavigate() || !cd.hasSpawned || cd.isCrawling();
    }
}
