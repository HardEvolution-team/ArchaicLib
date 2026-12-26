package com.electrifiedded.archaiclib.modern.crawl;

import com.electrifiedded.archaiclib.modern.world.VoxelQuery;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;

/**
 * Server side movement of a crawler: a small sphere (the core of the body) that follows {@link CrawlNav} paths over
 * any surface, keeps its back away from it, leaps and falls. No gravity while it holds on to something; the limbs
 * are the client's business ({@code client.CrawlVisual}).
 */
public final class CrawlBody {
    public static final double RADIUS = 0.36;

    public final VoxelQuery q;
    public final CrawlNav nav;
    public final Vector3d pos = new Vector3d(), up = new Vector3d(0, 1, 0), fwd = new Vector3d(0, 0, 1), vel = new Vector3d();
    /** in the air: leaping or falling */
    public boolean air;
    public int airTicks;
    /** share of a turn made per tick: heading and tilt. Lower for something big. */
    public double turn = 0.3, tilt = 0.24;
    /** half width kept free when it cuts straight over open floor */
    public double girth = 0.35;
    /** blocks per tick it tries to move at */
    public double speed = 0.1;
    /** when set and not moving, the body turns to face this point */
    public Vector3d face;
    /** dead or stunned: lets go of walls */
    public boolean limp;

    public List<CrawlNav.Node> path;
    private int at;
    private Vector3d goal;
    private double arrive;
    private int repath, stuck, blockedFor;
    private final Vector3d last = new Vector3d();

    public CrawlBody(VoxelQuery q) { this.q = q; this.nav = new CrawlNav(q); }

    public boolean moving() { return path != null; }
    public int stuckTicks() { return stuck; }
    public Vector3d goal() { return goal; }
    /** ticks since a path last led all the way to the goal */
    public int unreachableTicks() { return blockedFor; }

    /** keep heading to a point; cheap to call every tick, the path is renewed when the point moves or it gets old */
    public void go(Vector3d to, double arrive, double speed) {
        this.speed = speed; this.arrive = arrive;
        double drift = goal == null ? 1e9 : goal.distance(to);
        if (goal == null || drift > 1 && drift > pos.distance(to) * 0.12) {
            goal = new Vector3d(to);
            if (path == null || repath <= 0) plan();
        }
    }

    public void stop() { goal = null; path = null; blockedFor = 0; }

    private void plan() {
        repath = 12 + (int) Math.min(30, pos.distance(goal) / 2);
        if (air) return;
        List<CrawlNav.Node> p = nav.find(pos, goal, arrive);
        path = p == null || p.size() < 2 ? null : p;
        at = 0;
        // do not walk back to the middle of the cell it already left
        if (path != null && p.get(1).pos.distance(pos) < p.get(0).pos.distance(p.get(1).pos) + 0.1) at = 1;
        if (nav.reached) blockedFor = 0; else blockedFor++;
    }

    /** throws itself at a point: the arc that arrives after {@code ticks} */
    public void leap(Vector3d to, int ticks) {
        double g = 0.08;
        vel.set(to).sub(pos).div(ticks);
        vel.y += g * ticks / 2;
        air = true; airTicks = 0; path = null;
    }

    public void push(double x, double y, double z) {
        if (air) vel.add(x, y, z);
        else { pos.add(x * 0.5, 0, z * 0.5); collide(); }
    }

    public void place(double x, double y, double z) {
        pos.set(x, y, z); vel.zero(); path = null; air = false; last.set(pos);
    }

    public void tick() {
        if (repath > 0) repath--;
        if (limp && !air && up.y < 0.6) { air = true; airTicks = 0; vel.set(up).mul(0.06); path = null; }
        if (air) { fall(); return; }
        if (goal != null && repath <= 0) {
            if (pos.distance(goal) > arrive + 0.2) plan(); else path = null;
        }
        Vector3d wantUp = null, dir = null;
        double v = 0;
        boolean wet = q.waterAt(pos);
        if (path != null && !limp) {
            while (at < path.size() && pos.distance(path.get(at).pos) < (at == path.size() - 1 ? 0.12 : 0.42)) at++;
            if (at >= path.size()) { path = null; if (pos.distance(goal) <= arrive + 1.5) goal = null; }
            else {
                CrawlNav.Node n = path.get(at);
                if (n.pos.distance(pos) > 2.6 && !straight(at)) { path = null; repath = 0; } // thrown off the path
                if (path != null && !wet) for (int i = Math.min(path.size() - 1, at + 9); i > at; i--) if (straight(i)) { at = i; n = path.get(i); break; }
                if (path != null) for (int i = at; i < Math.min(path.size(), at + 2); i++) if (path.get(i).door) openDoor(path.get(i));
                dir = new Vector3d(n.pos).sub(pos);
                double d = dir.length();
                if (path != null && d > 1e-4) {
                    dir.div(d);
                    v = Math.min(d + 0.05, speed * (wet ? 0.6 : 1));
                    // the turn onto another surface starts before the corner
                    wantUp = new Vector3d(n.up);
                    if (at + 1 < path.size()) wantUp.lerp(path.get(at + 1).up, 0.35).normalize();
                }
            }
        }
        Vector3d want = dir == null || path == null ? new Vector3d() : new Vector3d(dir).mul(v);
        vel.lerp(want, want.lengthSquared() > vel.lengthSquared() ? 0.3 : 0.45);
        if (vel.lengthSquared() > 1e-6) { pos.add(vel); collide(); }

        if (wantUp == null) wantUp = hold(wet);
        if (air) return;
        turnUp(wantUp, tilt);
        Vector3d f = null;
        if (vel.length() > 0.02) f = new Vector3d(vel);
        else if (face != null) f = new Vector3d(face).sub(pos);
        if (f != null) turnTo(f, vel.length() > 0.02 ? turn : turn * 0.5);

        if (path != null && pos.distance(last) < speed * 0.15) stuck++;
        else { stuck = Math.max(0, stuck - 2); }
        last.set(pos);
        if (stuck > 15) { path = null; repath = 0; }
        if (stuck > 60) { // jammed against something odd: back to the middle of the nearest free cell
            BlockPos c = nav.snap(pos, 1);
            if (c != null) pos.set(c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5);
            stuck = 0;
        }
    }

    /** open level floor all the way to a later point of the path: no need to follow the cells */
    private boolean straight(int to) {
        CrawlNav.Node n = path.get(to);
        if (up.y < 0.95 || n.up.y < 0.99 || Math.abs(n.pos.y - pos.y) > 0.12) return false;
        for (int i = at; i <= to; i++) { CrawlNav.Node m = path.get(i); if (!m.floor || m.door || m.water || Math.abs(m.pos.y - n.pos.y) > 0.05) return false; }
        double dx = n.pos.x - pos.x, dz = n.pos.z - pos.z, l = Math.sqrt(dx * dx + dz * dz);
        if (l < 0.1) return true;
        dx /= l; dz /= l;
        for (double t = 0; t <= l; t += 0.4) for (int s = -1; s <= 1; s++) {
            int x = VoxelQuery.fl(pos.x + dx * t - dz * s * girth), y = VoxelQuery.fl(n.pos.y), z = VoxelQuery.fl(pos.z + dz * t + dx * s * girth);
            if (!nav.open(x, y, z) || !q.solid(x, y - 1, z)) return false;
        }
        return true;
    }

    /** standing still: find what it holds on to, keep the distance to it, fall when it is gone */
    private Vector3d hold(boolean wet) {
        if (wet) { pos.y += q.waterAt(new Vector3d(pos).add(0, 0.5, 0)) ? 0.03 : 0; return new Vector3d(0, 1, 0); }
        VoxelQuery.Hit h = q.raycast(pos, new Vector3d(up).negate(), 1.35);
        Vector3d n = up;
        if (h == null) {
            h = q.raycast(pos, new Vector3d(0, -1, 0), 1.35);
            if (h == null && nav.canClimb) {
                VoxelQuery.Surface s = q.surface(pos, 1.0);
                if (s.found && s.dist < 0.95) return new Vector3d(s.normal);
            }
            if (h == null) { air = true; airTicks = 0; vel.mul(0.5); return up; }
            n = new Vector3d(0, 1, 0);
        }
        double err = nav.hover - h.dist;
        pos.fma(err * 0.25, n);
        return new Vector3d(h.normal);
    }

    private void fall() {
        airTicks++;
        vel.y -= 0.08; vel.mul(0.99);
        double len = vel.length();
        int n = Math.max(1, (int) Math.ceil(len / 0.25));
        for (int i = 0; i < n; i++) {
            pos.fma(1.0 / n, vel);
            VoxelQuery.Surface s = q.surface(pos, 0.7);
            boolean leaving = s.found && vel.dot(s.normal) > 0.02;
            if (s.found && s.dist < 0.46 && !leaving && !(limp && s.normal.y < 0.5)) {
                collide();
                air = false;
                Vector3d w = snapAxis(s.normal);
                if (nav.canClimb || w.y > 0.5) turnUp(w, 0.35);
                vel.zero(); path = null; repath = 0;
                return;
            }
            collide();
        }
        if (q.waterAt(pos)) { air = false; vel.mul(0.3); return; }
        turnUp(new Vector3d(0, 1, 0), 0.15);
        if (vel.x * vel.x + vel.z * vel.z > 0.01) turnTo(new Vector3d(vel.x, 0, vel.z), 0.4);
    }

    private static Vector3d snapAxis(Vector3d n) {
        double x = Math.abs(n.x), y = Math.abs(n.y), z = Math.abs(n.z);
        if (y >= x && y >= z) return new Vector3d(0, Math.signum(n.y), 0);
        return x > z ? new Vector3d(Math.signum(n.x), 0, 0) : new Vector3d(0, 0, Math.signum(n.z));
    }

    private void collide() {
        for (int i = 0; i < 3; i++) {
            VoxelQuery.Surface s = q.surface(pos, 0.6);
            if (!s.found) return;
            if (s.dist <= 1e-6) { // inside a block
                BlockPos c = nav.snap(pos, 1);
                if (c != null) pos.lerp(new Vector3d(c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5), 0.5);
                return;
            }
            if (s.dist >= RADIUS) return;
            pos.fma((RADIUS - s.dist) / s.dist, new Vector3d(pos).sub(s.closest));
        }
    }

    private void turnUp(Vector3d to, double k) {
        double dot = up.dot(to);
        if (dot > 0.99999) return;
        Quaterniond r;
        if (dot < -0.999) r = new Quaterniond().fromAxisAngleRad(new Vector3d(up).cross(fwd).normalize(), Math.PI * k);
        else r = new Quaterniond().slerp(new Quaterniond().rotationTo(up, to), k);
        r.transform(up).normalize();
        r.transform(fwd);
        square();
    }

    private void turnTo(Vector3d dir, double k) {
        Vector3d d = new Vector3d(dir);
        d.fma(-d.dot(up), up);
        if (d.lengthSquared() < 1e-6) return;
        d.normalize();
        double a = Math.atan2(new Vector3d(fwd).cross(d).dot(up), fwd.dot(d));
        new Quaterniond().fromAxisAngleRad(up, a * k).transform(fwd);
        square();
    }

    private void square() {
        fwd.fma(-fwd.dot(up), up);
        if (fwd.lengthSquared() < 1e-8) fwd.set(up.y, up.z, up.x).fma(-up.dot(up.y, up.z, up.x), up);
        fwd.normalize();
    }

    /** free height over the surface here (how tall it may stand), up to max */
    public double headroom(double max) {
        VoxelQuery.Hit h = q.raycast(pos, up, max - nav.hover);
        return h == null ? max : nav.hover + h.dist;
    }

    private void openDoor(CrawlNav.Node n) {
        BlockPos p = new BlockPos(n.x, n.y, n.z);
        IBlockState s = q.world().getBlockState(p);
        if (CrawlNav.woodenDoor(s) && !BlockDoor.isOpen(q.world(), p) && s.getBlock() != Blocks.AIR)
            ((BlockDoor) s.getBlock()).toggleDoor(q.world(), p, true);
    }
}
