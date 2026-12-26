package com.electrifiedded.archaiclib.haev.api.ree.part;

import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;

/**
 * Ray-picks parts by their BODY cells (pins are wire: wire tools target those). Runs identically on
 * the client (for feedback and interception) and the server (to veto vanilla block interaction when a
 * part is in front of the block the player clicked).
 */
public final class PartPicker {

    private static final double PX = 1.0 / 16.0;

    private PartPicker() {}

    public record Hit<T extends PartShapeView>(T part, Vec3d hitVec, double distanceSq, AxisAlignedBB box) {}

    public static <T extends PartShapeView> Hit<T> pick(Iterable<T> parts, Vec3d eye, Vec3d look, double reach) {
        Vec3d end = eye.add(look.scale(reach));
        double reachSq = reach * reach;
        Hit<T> best = null;
        for (T p : parts) {
            // Cheap reject: origin far outside reach.
            double ox = p.originX() * PX, oy = p.originY() * PX, oz = p.originZ() * PX;
            double dx = ox - eye.x, dy = oy - eye.y, dz = oz - eye.z;
            if (dx * dx + dy * dy + dz * dz > (reach + 1) * (reach + 1)) continue;
            for (int[] local : p.def().bodyCells()) {
                int[] g = p.globalCell(local);
                AxisAlignedBB box = new AxisAlignedBB(g[0] * PX, g[1] * PX, g[2] * PX,
                        (g[0] + 1) * PX, (g[1] + 1) * PX, (g[2] + 1) * PX).grow(PX * 0.15);
                RayTraceResult rt = box.calculateIntercept(eye, end);
                if (rt == null) continue;
                double d = rt.hitVec.squareDistanceTo(eye);
                if (d > reachSq) continue;
                if (best == null || d < best.distanceSq()) best = new Hit<>(p, rt.hitVec, d, box);
            }
        }
        return best;
    }

    /** Union of a part's body cell boxes (selection outline). */
    public static AxisAlignedBB bounds(PartShapeView p) {
        AxisAlignedBB out = null;
        for (int[] local : p.def().bodyCells()) {
            int[] g = p.globalCell(local);
            AxisAlignedBB b = new AxisAlignedBB(g[0] * PX, g[1] * PX, g[2] * PX,
                    (g[0] + 1) * PX, (g[1] + 1) * PX, (g[2] + 1) * PX);
            out = out == null ? b : out.union(b);
        }
        return out;
    }
}
