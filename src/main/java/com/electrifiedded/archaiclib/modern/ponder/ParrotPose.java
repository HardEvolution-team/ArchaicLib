/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.entity.passive.EntityParrot;
import net.minecraft.util.math.*;

public abstract class ParrotPose {
    // blue ones are hard to see
    private static final int[] COLOURS = {0, 2, 3, 4};
    public abstract void tick(PonderScene s, EntityParrot e, Vec3d location);
    public EntityParrot create(PonderWorld w) {
        EntityParrot e = new EntityParrot(w.client);
        e.setVariant(COLOURS[w.client.rand.nextInt(COLOURS.length)]);
        return e;
    }

    public static class DancePose extends ParrotPose {
        @Override public EntityParrot create(PonderWorld w) { EntityParrot e = super.create(w); e.setPartying(BlockPos.ORIGIN, true); return e; }
        @Override public void tick(PonderScene s, EntityParrot e, Vec3d at) { e.prevRotationYaw = e.rotationYaw; e.rotationYaw -= 2; }
    }
    public static class FlappyPose extends ParrotPose {
        @Override
        public void tick(PonderScene s, EntityParrot e, Vec3d at) {
            double way = e.getPositionVector().subtract(e.lastTickPosX, e.lastTickPosY, e.lastTickPosZ).length();
            e.onGround = false;
            e.flapSpeed = way == 0 ? 0 : MathHelper.sin((float) (s.world.time % 100 * Math.min(way * 15, 8))) + 1;
        }
    }
    public abstract static class FaceVecPose extends ParrotPose {
        @Override
        public void tick(PonderScene s, EntityParrot e, Vec3d at) {
            Vec3d to = getFacedVec(s), d = to.subtract(at.add(e.posX, e.posY + e.getEyeHeight(), e.posZ));
            float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z))), yaw = (float) -Math.toDegrees(Math.atan2(d.z, d.x)) + 90;
            e.rotationPitch += MathHelper.wrapDegrees(pitch - e.rotationPitch) * .4f;
            e.rotationYaw += MathHelper.wrapDegrees(yaw - e.rotationYaw) * .4f;
        }
        protected abstract Vec3d getFacedVec(PonderScene s);
    }
    public static class FacePointOfInterestPose extends FaceVecPose { @Override protected Vec3d getFacedVec(PonderScene s) { return s.pointOfInterest(); } }
    public static class FaceCursorPose extends FaceVecPose { @Override protected Vec3d getFacedVec(PonderScene s) { return s.toScene(GuiPonder.cursorX(), GuiPonder.cursorY(), 300, 0); } }
}
