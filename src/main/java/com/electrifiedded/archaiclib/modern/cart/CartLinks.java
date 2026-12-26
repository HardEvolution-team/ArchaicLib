/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.cart;

import com.electrifiedded.archaiclib.modern.contraption.EntityContraption;
import com.electrifiedded.archaiclib.v1710.api.network.*;
import io.netty.buffer.ByteBuf;
import net.minecraft.block.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.*;
import net.minecraft.entity.item.*;
import net.minecraft.entity.player.*;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Rods between minecarts: each cart has at most one in front and one behind, and keeps its distance to the other one.
 * The links are saved with the carts; a chain that is not loaded as a whole, or of which one cart is held, stands still.
 */
public final class CartLinks {
    private CartLinks() {}
    private static final String KEY = "ArchaicCartLink";
    /** blocks */
    public static int longest = 32;
    private static ArchaicChannel channel;

    /** why two carts were not linked; the names are those of the original's messages */
    public enum Result { OK, TWO_COUPLINGS_MAX, UNLOADED, NO_LOOPS, TOO_FAR, SAME }

    public static synchronized void install() {
        if (channel != null) return;
        channel = new ArchaicChannel("al_cartlinks", Shown.class);
        MinecraftForge.EVENT_BUS.register(CartLinks.class);
    }

    // ---- data: "front" and "back" of a cart ----

    private static NBTTagCompound data(Entity c) { return c.getEntityData().getCompoundTag(KEY); }
    private static String side(boolean front) { return front ? "Front" : "Back"; }
    @Nullable public static UUID linked(Entity c, boolean front) { NBTTagCompound t = data(c); return t.hasUniqueId(side(front)) ? t.getUniqueId(side(front)) : null; }
    public static int count(Entity c) { return (linked(c, true) != null ? 1 : 0) + (linked(c, false) != null ? 1 : 0); }
    private static void set(Entity c, boolean front, UUID other, float length) {
        NBTTagCompound t = data(c);
        t.setUniqueId(side(front), other);
        t.setFloat(side(front) + "Length", length);
        c.getEntityData().setTag(KEY, t);
    }
    @Nullable private static EntityMinecart find(World w, @Nullable UUID id) { Entity e = id == null ? null : ((WorldServer) w).getEntityFromUuid(id); return e instanceof EntityMinecart && !e.isDead ? (EntityMinecart) e : null; }
    /** the other end of a link */
    private static boolean frontOf(Entity c, UUID other) { return other.equals(linked(c, true)); }

    /** all carts that hang together, {@code c} first; null in it = one that is not loaded */
    public static List<EntityMinecart> chain(EntityMinecart c) {
        List<EntityMinecart> l = new ArrayList<>(Collections.singletonList(c));
        for (boolean front : new boolean[]{true, false}) {
            EntityMinecart at = c;
            boolean way = front;
            while (at != null && l.size() < 1000) {
                UUID id = linked(at, way);
                if (id == null) break;
                EntityMinecart next = find(c.world, id);
                if (l.contains(next)) break;
                l.add(next);
                if (next != null) way = !frontOf(next, at.getUniqueID());
                at = next;
            }
        }
        return l;
    }

    /** both carry the same blocks */
    public static boolean shares(Entity c) { return data(c).hasUniqueId("Shares"); }
    /** the other cart under the same blocks; server, null if there is none or it is not loaded */
    @Nullable public static EntityMinecart sharer(Entity c) { return shares(c) ? find(c.world, data(c).getUniqueId("Shares")) : null; }
    /** links two carts that carry the same blocks. {@link #unlink} and the loss of one of them put the blocks down */
    public static boolean share(EntityMinecart a, EntityMinecart b) {
        if (shares(a) || shares(b) || (int) a.getPositionVector().distanceTo(b.getPositionVector()) < 2 || link(a, b) != Result.OK) return false;
        for (int i = 0; i < 2; i++) { NBTTagCompound t = data(i == 0 ? a : b); t.setUniqueId("Shares", (i == 0 ? b : a).getUniqueID()); (i == 0 ? a : b).getEntityData().setTag(KEY, t); }
        return true;
    }
    /** the blocks were put down */
    public static void unshare(EntityMinecart c) {
        if (!shares(c)) return;
        UUID id = data(c).getUniqueId("Shares");
        EntityMinecart o = find(c.world, id);
        for (EntityMinecart k : new EntityMinecart[]{c, o}) {
            if (k == null) continue;
            UUID other = k == c ? id : c.getUniqueID();
            for (boolean f : new boolean[]{true, false}) if (other.equals(linked(k, f))) clear(k, f);
        }
    }

    public static Result link(EntityMinecart a, EntityMinecart b) {
        if (a == b) return Result.SAME;
        int d = Math.max(2, (int) a.getPositionVector().distanceTo(b.getPositionVector()));
        if (d > longest) return Result.TOO_FAR;
        if (count(a) == 2 || count(b) == 2) return Result.TWO_COUPLINGS_MAX;
        List<EntityMinecart> l = chain(a);
        if (l.contains(null) || chain(b).contains(null)) return Result.UNLOADED;
        if (l.contains(b)) return Result.NO_LOOPS;
        set(a, linked(a, true) == null, b.getUniqueID(), d);
        set(b, linked(b, true) == null, a.getUniqueID(), d);
        return Result.OK;
    }
    /** @return links that were taken away */
    public static int unlink(EntityMinecart c) {
        int n = 0;
        UUID blocks = shares(c) ? data(c).getUniqueId("Shares") : null;
        for (boolean front : new boolean[]{true, false}) {
            UUID id = linked(c, front);
            if (id == null) continue;
            // nobody paid for that one
            if (!id.equals(blocks)) n++;
            EntityMinecart o = find(c.world, id);
            if (o != null) { boolean f = frontOf(o, c.getUniqueID()); clear(o, f); }
            clear(c, front);
        }
        return n;
    }

    // ---- motion ----

    private static final Map<EntityMinecart, Vec3d> HELD = new WeakHashMap<>();
    private static final Map<UUID, EntityMinecart> SEEN = new HashMap<>();

    @SubscribeEvent
    public static void tick(TickEvent.WorldTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.world.isRemote) return;
        List<EntityMinecart> all = new ArrayList<>();
        for (Entity c : e.world.loadedEntityList) if (c instanceof EntityMinecart && !c.isDead && count(c) > 0) all.add((EntityMinecart) c);
        if (all.isEmpty()) return;
        Set<EntityMinecart> done = Collections.newSetFromMap(new IdentityHashMap<>());
        for (EntityMinecart c : all) {
            SEEN.put(c.getUniqueID(), c);
            // a partner that was destroyed, not unloaded
            for (boolean f : new boolean[]{true, false}) { UUID id = linked(c, f); EntityMinecart o = id == null ? null : SEEN.get(id); if (o != null && o.isDead) { clear(c, f); SEEN.remove(id); } }
            if (!done.add(c)) continue;
            List<EntityMinecart> l = chain(c);
            boolean hold = false;
            for (EntityMinecart o : l) { hold |= o == null || held(o); if (o != null) done.add(o); }
            for (EntityMinecart o : l) if (o != null) hold(o, hold);
        }
        for (EntityMinecart c : all) for (boolean f : new boolean[]{true, false}) {
            EntityMinecart o = find(e.world, linked(c, f));
            // each pair once
            if (o == null || c.getUniqueID().compareTo(o.getUniqueID()) > 0) continue;
            float n = data(c).getFloat(side(f) + "Length");
            soft(c, o, n);
            hard(c, o, n);
            if ((e.world.getTotalWorldTime() + c.getEntityId()) % 10 == 0) tell(c, o);
        }
    }
    private static void clear(Entity c, boolean front) {
        NBTTagCompound t = data(c);
        if (t.hasUniqueId("Shares") && t.hasUniqueId(side(front)) && t.getUniqueId("Shares").equals(t.getUniqueId(side(front)))) { t.removeTag("SharesMost"); t.removeTag("SharesLeast"); }
        t.removeTag(side(front) + "Most"); t.removeTag(side(front) + "Least"); t.removeTag(side(front) + "Length");
        c.getEntityData().setTag(KEY, t);
    }

    /** by blocks that work on it */
    private static boolean held(EntityMinecart c) {
        for (Entity p : c.getPassengers()) if (p instanceof EntityContraption && ((EntityContraption) p).contraption != null && ((EntityContraption) p).contraption.stalled) return true;
        return false;
    }
    private static void hold(EntityMinecart c, boolean on) {
        Vec3d v = HELD.get(c);
        if (on) {
            if (v == null) HELD.put(c, new Vec3d(c.motionX, c.motionY, c.motionZ));
            c.motionX = c.motionY = c.motionZ = 0;
        } else if (v != null) { HELD.remove(c); if (!held(c)) motion(c, v); }
    }
    private static void motion(Entity c, Vec3d v) { c.motionX = v.x; c.motionY = v.y; c.motionZ = v.z; }
    private static boolean pushable(EntityMinecart c) {
        if (HELD.containsKey(c)) return false;
        if (!(c instanceof EntityMinecartFurnace)) return true;
        EntityMinecartFurnace f = (EntityMinecartFurnace) c;
        return Math.abs(f.pushX) < 1e-5 && Math.abs(f.pushZ) < 1e-5;
    }
    private static Vec3d clamp(Vec3d v, double most) { double l = v.length(); return l > most ? v.scale(most / l) : v; }

    /** direction of the rail under a place; null if there is none */
    @Nullable
    private static Vec3d rail(EntityMinecart c, Vec3d at) {
        BlockPos p = new BlockPos(at.x, at.y, at.z);
        if (BlockRailBase.isRailBlock(c.world, p.down())) p = p.down();
        IBlockState s = c.world.getBlockState(p);
        if (!BlockRailBase.isRailBlock(s)) return null;
        switch (((BlockRailBase) s.getBlock()).getRailDirection(c.world, p, s, c)) {
            case EAST_WEST: return new Vec3d(1, 0, 0);
            case ASCENDING_EAST: return new Vec3d(1, 1, 0).normalize();
            case ASCENDING_WEST: return new Vec3d(1, -1, 0).normalize();
            case ASCENDING_NORTH: return new Vec3d(0, -1, 1).normalize();
            case ASCENDING_SOUTH: return new Vec3d(0, 1, 1).normalize();
            case NORTH_EAST: case SOUTH_WEST: return new Vec3d(1, 0, 1).normalize();
            case NORTH_WEST: case SOUTH_EAST: return new Vec3d(1, 0, -1).normalize();
            default: return new Vec3d(0, 0, 1);
        }
    }

    /** the step along the rail that changes the distance to {@code link} by {@code less} */
    private static Vec3d along(Vec3d link, double less, Vec3d rail) {
        double dot = rail.dotProduct(link);
        if (dot == 0 || less == 0) return Vec3d.ZERO;
        Vec3d a = rail.scale(-Math.signum(dot));
        double r = link.length() - less, b = -a.dotProduct(link), q = b * b - (link.lengthSquared() - r * r);
        if (q < 0) return a.scale(link.dotProduct(a));
        // the nearer of the two places on the rail
        double t = -b - Math.sqrt(q), u = -b + Math.sqrt(q);
        return a.scale(Math.abs(t) < Math.abs(u) ? t : u);
    }

    private static void soft(EntityMinecart a, EntityMinecart b, float length) {
        EntityMinecart[] c = {a, b};
        Vec3d[] v = new Vec3d[2], next = new Vec3d[2];
        for (int i = 0; i < 2; i++) { v[i] = clamp(new Vec3d(c[i].motionX, c[i].motionY, c[i].motionZ), 1); next[i] = c[i].getPositionVector().add(v[i]); }
        double stress = length - next[0].distanceTo(next[1]);
        if (Math.abs(stress) < 1e-5) return;
        boolean pa = pushable(a), pb = pushable(b);
        for (int i = 0; i < 2; i++) {
            if (!(i == 0 ? pa : pb)) continue;
            double by = -stress / 2 * (pa != pb ? 2 : 1);
            Vec3d link = next[1 - i].subtract(next[i]), rail = rail(c[i], next[i]);
            Vec3d d = rail != null ? along(link, by, rail) : link.normalize().scale(by);
            motion(c[i], clamp(v[i].add(clamp(d, c[i].getMaxCartSpeedOnRail())), c[i].getMaxCartSpeedOnRail()));
        }
    }

    private static void hard(EntityMinecart a, EntityMinecart b, float length) {
        if (!pushable(a) && pushable(b)) { EntityMinecart t = a; a = b; b = t; }
        boolean first = true;
        for (EntityMinecart c : new EntityMinecart[]{a, b, a}) {
            EntityMinecart o = c == a ? b : a;
            double stress = length - c.getPositionVector().distanceTo(o.getPositionVector());
            if (Math.abs(stress) < 1 / 8d) continue;
            double by = first ? -stress / 2 : -stress;
            if (!pushable(c)) by /= 2;
            Vec3d link = o.getPositionVector().subtract(c.getPositionVector()), rail = rail(c, c.getPositionVector());
            Vec3d d = clamp(rail != null ? along(link, by, rail) : link.normalize().scale(by), Math.min(1.75, c.getMaxCartSpeedOnRail()));
            if (rail != null) {
                Vec3d to = c.getPos(c.posX + d.x, c.posY + d.y, c.posZ + d.z);
                // never off the rails
                if (to != null) c.setPosition(to.x, to.y, to.z);
            } else {
                c.move(MoverType.SELF, d.x, d.y, d.z);
                c.motionX *= .95; c.motionY *= .95; c.motionZ *= .95;
            }
            first = false;
        }
    }

    // ---- picture ----

    private static void tell(EntityMinecart a, EntityMinecart b) {
        Shown m = new Shown();
        m.a = a.getEntityId(); m.b = b.getEntityId();
        for (EntityPlayer p : ((WorldServer) a.world).getEntityTracker().getTrackingPlayers(a)) if (p instanceof EntityPlayerMP) channel.sendToPlayer(m, (EntityPlayerMP) p);
    }
    public static long key(int a, int b) { return (long) a << 32 | b; }

    /** two carts are linked; sent again and again, so that nothing has to be taken back */
    public static final class Shown extends AbstractPacket {
        private int a, b;
        @Override public void writeTo(ByteBuf o, Side s) { o.writeInt(a).writeInt(b); }
        @Override public void readFrom(ByteBuf o, Side s) { a = o.readInt(); b = o.readInt(); }
        @Override public void execute(Side s, EntityPlayer p) { if (s.isClient() && p != null) LINKS.put(key(a, b), p.world.getTotalWorldTime()); }
    }
    /** client: pair of ids -> world time of the last message */
    public static final Map<Long, Long> LINKS = new java.util.concurrent.ConcurrentHashMap<>();
}
