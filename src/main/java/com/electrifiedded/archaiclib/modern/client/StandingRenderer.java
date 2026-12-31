package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.block.TileStanding;
import net.minecraft.block.state.IBlockState;

/** Draws the things of a {@link TileStanding}: each on its place, turned with the block, rocking when it was just put down. */
public abstract class StandingRenderer<T extends TileStanding> extends PartRenderer<T> {
    /** ticks and degrees of the rocking */
    private static final float ROCKS = 12, SWING = 11;

    /** x and z (0..1) of the slot in the unturned block */
    protected abstract float[] place(T t, int slot);
    /** draw the thing; its model stands in the middle of the block */
    protected abstract void thing(T t, int slot, IBlockState s);
    /** degrees clockwise (seen from above) the arrangement is turned, the same number as for {@link TileStanding#nearest} */
    protected float yaw(IBlockState s) { return 0; }

    @Override
    protected void parts(T t, IBlockState s, float partial) {
        for (int i = 0; i < t.size(); i++) {
            if (t.get(i).isEmpty()) continue;
            float[] c = place(t, i);
            float age = t.age(i, partial), yaw = yaw(s);
            Pose.pushMatrix();
            if (yaw != 0) turn(-yaw, 0);
            Pose.translate(c[0] - .5f, .003f, c[1] - .5f);
            if (age >= 0 && age < ROCKS) {
                Pose.translate(.5f, 0, .5f);
                Pose.rotate((float) Math.sin(age * 1.1f) * (1 - age / ROCKS) * SWING, 0, 0, 1);
                Pose.translate(-.5f, 0, -.5f);
            }
            thing(t, i, s);
            Pose.popMatrix();
        }
    }
}
