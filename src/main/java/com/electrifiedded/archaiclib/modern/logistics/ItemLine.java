/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Items moving along a line of blocks (belt), at least one block apart. {@link Carried#position} counts blocks from the
 * start of the line. One tile owns the line, saves it and calls {@link #tick} on both sides.
 */
public final class ItemLine {
    /** The line in the world. Names must not equal vanilla ones (reobfuscation). */
    public interface Host extends IItemCarrier {
        World lineWorld();
        int lineLength();
        /** blocks per tick, positive = away from the start */
        float lineSpeed();
        /** machines above work only on level lines */
        boolean lineFlat();
        /** block of a segment; -1 and the length = the blocks before and behind the line */
        BlockPos linePlace(int segment);
        /** direction in which the items move */
        EnumFacing lineMoving();
        Vec3d linePoint(float position);
        /** direction for items that fall off, one block long on each axis; zero while it stands still */
        Vec3d lineThrow();
        void lineChanged();
    }

    private static final float SPACING = 1, NUDGE = 1 / 512f;

    private enum End {
        THROW(0), INSERT(.25f), BLOCKED(.45f);
        /** how far before the end the items stop */
        final float margin;
        End(float m) { margin = m; }
    }

    private final Host host;
    /** the one farthest along comes first */
    private final List<Carried> items = new ArrayList<>();
    private final List<Carried> coming = new ArrayList<>(), going = new ArrayList<>();
    private boolean forward;
    /** has just left the line; clients draw it a moment longer, until the next block shows it */
    @Nullable private Carried leaving;
    private boolean leavingOld;

    public ItemLine(Host h) { host = h; }

    // ---- contents ----

    public List<Carried> shown() {
        if (leaving == null) return items;
        List<Carried> l = new ArrayList<>(items);
        l.add(leaving);
        return l;
    }

    public boolean isEmpty() { return items.isEmpty() && coming.isEmpty(); }

    private void settle() {
        for (Carried c : coming) sortIn(c);
        coming.clear();
        items.removeAll(going);
        going.clear();
    }

    private void sortIn(Carried c) {
        int i = 0;
        while (i < items.size() && !(forward ? items.get(i).position < c.position : items.get(i).position > c.position)) i++;
        items.add(i, c);
    }

    /** takes everything off, positions stay as they are */
    public List<Carried> takeAll() {
        settle();
        List<Carried> l = new ArrayList<>(items);
        items.clear();
        return l;
    }

    public void add(Carried c) { coming.add(c); }

    /** takes off what lies nearer than {@code reach} */
    public List<ItemStack> takeNear(float position, float reach) {
        List<ItemStack> l = new ArrayList<>();
        for (Carried c : items) {
            if (going.contains(c) || Math.abs(position - c.position) >= reach) continue;
            l.add(c.stack);
            going.add(c);
        }
        if (!l.isEmpty()) host.lineChanged();
        return l;
    }

    /** the first item on a segment */
    @Nullable
    public Carried on(int segment) {
        for (Carried c : items) if (!going.contains(c) && c.position > segment && c.position <= segment + 1) return c;
        return null;
    }

    /** everything on a segment; {@code fn} may {@link #replace} it */
    public void each(int segment, java.util.function.Consumer<Carried> fn) {
        for (Carried c : items) if ((int) c.position == segment && !going.contains(c)) fn.accept(c);
    }

    public ItemStack extract(int segment, int n, boolean simulate) {
        Carried c = on(segment);
        if (c == null || n <= 0) return ItemStack.EMPTY;
        n = Math.min(n, c.stack.getCount());
        ItemStack out = ItemHandlerHelper.copyStackWithSize(c.stack, n);
        if (simulate) return out;
        c.stack.shrink(n);
        if (c.stack.isEmpty()) going.add(c);
        host.lineChanged();
        return out;
    }

    // ---- putting on ----

    /** @param moving direction the item comes in; vertical = from above */
    public boolean free(int segment, EnumFacing moving) {
        EnumFacing along = host.lineMoving();
        if (along == moving.getOpposite()) return false;
        float at = along != moving ? segment + .5f : forward ? segment : segment + 1;
        for (Carried c : items) if (blocks(c, segment, moving, at)) return false;
        for (Carried c : coming) if (blocks(c, segment, moving, at)) return false;
        return true;
    }

    private boolean blocks(Carried c, int segment, EnumFacing moving, float at) {
        return c.segment == segment && c.from == moving && (forward ? c.position <= at + 1 : c.position >= at - 1);
    }

    /** from above, onto the middle. @return what does not fit */
    public ItemStack drop(int segment, ItemStack s, boolean simulate) {
        if (s.isEmpty() || !free(segment, EnumFacing.UP)) return s;
        int n = Math.min(s.getCount(), s.getMaxStackSize());
        if (!simulate) {
            Carried c = Carried.loose(ItemHandlerHelper.copyStackWithSize(s, n));
            put(c, segment, EnumFacing.UP, segment + .5f + (forward ? -1 : 1) / 16f);
        }
        return ItemHandlerHelper.copyStackWithSize(s, s.getCount() - n);
    }

    /** from another block. @param lead it lies this far before the segment already, for an even move from line to line */
    public boolean slide(int segment, Carried c, EnumFacing moving, float lead, boolean simulate) {
        float speed = host.lineSpeed();
        if (speed == 0 || !free(segment, moving)) return false;
        if (simulate) return true;
        c = c.copy();
        c.locked = false;
        float at = segment + .5f - Math.signum(speed) / 16f;
        if (moving.getAxis() != EnumFacing.Axis.Y) {
            if (host.lineMoving() == moving) at = speed > 0 ? segment - lead : segment + 1 + lead;
            else c.side = moving.getAxisDirection().getOffset() * (moving.getAxis() == EnumFacing.Axis.X ? -.675f : .675f);
        }
        put(c, segment, moving, at);
        return true;
    }

    private void put(Carried c, int segment, EnumFacing moving, float at) {
        c.segment = segment;
        c.from = moving;
        c.position = c.prevPosition = at;
        c.prevSide = c.side;
        if (moving.getAxis() != EnumFacing.Axis.Y) passed(segment, moving.getOpposite(), true);
        coming.add(c);
        host.lineChanged();
    }

    /** see {@link IItemCarrier#replace} */
    public void replace(Carried item, List<Carried> results, @Nullable Carried left) {
        if (left != null) {
            left.locked = false;
            left.position = (int) item.position + .5f - (forward ? NUDGE : -NUDGE);
            coming.add(left);
        }
        coming.addAll(results);
        going.add(item);
        host.lineChanged();
    }

    // ---- moving ----

    public void tick() {
        if (leaving != null) { if (leavingOld) leaving = null; leavingOld = true; }
        if (!coming.isEmpty() || !going.isEmpty()) { settle(); host.lineChanged(); }
        float speed = host.lineSpeed();
        if (speed == 0) return;
        if (forward != speed > 0) {
            forward = !forward;
            Collections.reverse(items);
            host.lineChanged();
        }
        World w = host.lineWorld();
        boolean client = w.isRemote, flat = host.lineFlat();
        int length = host.lineLength();
        End end = null;
        Carried ahead = null;
        for (Iterator<Carried> i = items.iterator(); i.hasNext(); ) {
            Carried c = i.next();
            c.prevPosition = c.position;
            c.prevSide = c.side;
            if (c.stack.isEmpty()) { i.remove(); continue; }
            Carried front = ahead;
            ahead = c;
            if (client && c.locked) continue;

            float move = speed;
            boolean waits = false;
            if (front != null) {
                float d = front.position - c.position;
                waits = Math.abs(d) <= SPACING;
                move = forward ? Math.min(move, d - SPACING) : Math.max(move, d + SPACING);
            }
            float left = forward ? length - c.position : -c.position;
            if (Math.abs(left) < Math.abs(move) + 1) {
                if (end == null) end = end(w);
                left += forward ? -end.margin : end.margin;
            }
            float step = forward ? Math.min(move, left) : Math.max(move, left);

            if (!client && flat) {
                if (process(c, c.position + step, waits)) { i.remove(); ahead = front; host.lineChanged(); continue; }
                if (c.locked) continue;
            }
            if (c.stay > 0) { c.stay--; continue; }
            if (taken(c, c.position + step, client) || waits || !throughTunnels(c, c.position + step, client)) continue;

            c.position += step;
            float aside = c.restSide() - c.side;
            c.side += MathHelper.clamp(aside * Math.abs(step) * 6, -Math.abs(aside), Math.abs(aside));
            if (step == move || client || end == null || end == End.BLOCKED) continue;

            if (end == End.INSERT) {
                TileEntity t = w.getTileEntity(host.linePlace(forward ? length : -1));
                EnumFacing moving = host.lineMoving();
                if (!(t instanceof ISideInput) || !((ISideInput) t).takesMoving(moving)) continue;
                ItemStack rest = ((ISideInput) t).slideIn(c, moving, false);
                if (rest.getCount() == c.stack.getCount()) continue;
                passed(edge(), moving, false);
                if (rest.isEmpty()) {
                    leaving = c.copy();
                    leavingOld = false;
                    i.remove();
                    ahead = front;
                } else c.stack = rest;
            } else {
                eject(c);
                passed(edge(), host.lineMoving(), false);
                i.remove();
                ahead = front;
            }
            host.lineChanged();
        }
    }

    /** the last segment */
    private int edge() { return forward ? host.lineLength() - 1 : 0; }

    @Nullable
    private TileEntity above(int segment) {
        BlockPos p = host.linePlace(segment).up();
        World w = host.lineWorld();
        return w.isBlockLoaded(p) ? w.getTileEntity(p) : null;
    }

    /** {@link ILineTaker}s up to the next place. @return whether the item stops there */
    private boolean taken(Carried c, float next, boolean client) {
        EnumFacing moving = host.lineMoving();
        int length = host.lineLength();
        for (int s = MathHelper.clamp(MathHelper.floor(c.position), 0, length - 1); forward ? s <= next && s < length : s + 1 >= next && s >= 0; s += forward ? 1 : -1) {
            TileEntity t = above(s);
            if (!(t instanceof ILineTaker) || !((ILineTaker) t).takesFromLine(moving)) continue;
            ILineTaker m = (ILineTaker) t;
            float at = forward ? s + m.takesAt() : s + 1 - m.takesAt();
            if (forward ? next <= at : next >= at) return false;
            boolean stops = m.stopsLine(moving);
            // passed already
            if (!stops && (forward ? c.position > at : c.position < at)) continue;
            if (stops) c.position = at;
            if (!client) {
                ItemStack rest = m.takeFromLine(c.stack, moving);
                if (rest.getCount() != c.stack.getCount()) {
                    c.stack = rest;
                    host.lineChanged();
                    // the empty one goes in the next tick
                    if (rest.isEmpty()) return true;
                }
            }
            if (stops) return true;
        }
        return false;
    }

    /** {@link ILineTunnel}s: from segment to segment. @return false if the item has to wait */
    private boolean throughTunnels(Carried c, float next, boolean client) {
        if (!host.lineFlat()) return true;
        int from = (int) c.position, to = !forward && next == 0 ? -1 : (int) next;
        if (from == to) return true;
        EnumFacing moving = host.lineMoving();
        TileEntity t = above(to);
        int n = c.stack.getCount();
        boolean free = !(t instanceof ILineTunnel) || ((ILineTunnel) t).entersTunnel(c, moving);
        if (n != c.stack.getCount()) host.lineChanged();
        if (!free) return false;
        if (!client) {
            passed(from, moving, false);
            passed(to, moving.getOpposite(), true);
            if (t instanceof ILineTunnel) ((ILineTunnel) t).countedTunnel(c.stack.getCount());
        }
        return true;
    }

    private void passed(int segment, EnumFacing side, boolean inward) {
        TileEntity t = host.lineFlat() && !host.lineWorld().isRemote ? above(segment) : null;
        if (t instanceof ILineTunnel) ((ILineTunnel) t).passedTunnel(side, inward);
    }

    private End end(World w) {
        BlockPos p = host.linePlace(forward ? host.lineLength() : -1);
        if (!w.isBlockLoaded(p)) return End.BLOCKED;
        if (w.getTileEntity(p) instanceof ISideInput) return End.INSERT;
        return w.getBlockState(p).getBlockFaceShape(w, p, host.lineMoving().getOpposite()) == BlockFaceShape.SOLID ? End.BLOCKED : End.THROW;
    }

    @Nullable
    private IItemProcessor machine(int segment) {
        BlockPos p = host.linePlace(segment).up(2);
        World w = host.lineWorld();
        TileEntity t = w.isBlockLoaded(p) ? w.getTileEntity(p) : null;
        return t instanceof IItemProcessor ? (IItemProcessor) t : null;
    }

    /** @return whether the machine has taken the item away */
    private boolean process(Carried c, float next, boolean waits) {
        if (c.locked) {
            IItemProcessor m = machine((int) c.position);
            IItemProcessor.Result r = m == null ? IItemProcessor.Result.PASS : m.held(c, host);
            if (r == IItemProcessor.Result.PASS) { c.locked = false; host.lineChanged(); }
            return r == IItemProcessor.Result.REMOVE;
        }
        if (waits || c.position <= .5f && !forward) return false;
        World w = host.lineWorld();
        for (int s = (int) (c.position + (forward ? .5f : -.5f)); forward ? s + .5f <= next : s + .5f >= next; s += forward ? 1 : -1) {
            // passed already
            if (forward ? s + .5f < c.position : s + .5f > c.position) continue;
            IItemProcessor m = machine(s);
            BlockPos above = host.linePlace(s).up();
            if (m == null || !(w.getTileEntity(above) instanceof ILineTaker) && w.getBlockState(above).getCollisionBoundingBox(w, above) != null) continue;
            IItemProcessor.Result r = m.received(c, host);
            if (r == IItemProcessor.Result.REMOVE) return true;
            if (r != IItemProcessor.Result.HOLD) continue;
            c.position = s + .5f + (forward ? NUDGE : -NUDGE);
            c.locked = true;
            host.lineChanged();
            return false;
        }
        return false;
    }

    // ---- falling off ----

    public void eject(Carried c) {
        if (c.stack.isEmpty()) return;
        Vec3d p = host.linePoint(c.position), m = host.lineThrow().scale(Math.max(Math.abs(host.lineSpeed()), 1 / 8f)).add(0, 1 / 8d, 0);
        World w = host.lineWorld();
        EntityItem e = new EntityItem(w, p.x, p.y + 6 / 16d, p.z, c.stack);
        e.motionX = m.x;
        e.motionY = m.y;
        e.motionZ = m.z;
        e.setDefaultPickupDelay();
        w.spawnEntity(e);
    }

    public void ejectAll() { for (Carried c : takeAll()) eject(c); }

    // ---- saving ----

    public NBTTagCompound write() {
        settle();
        NBTTagCompound t = new NBTTagCompound();
        NBTTagList l = new NBTTagList();
        for (Carried c : items) l.appendTag(c.write());
        t.setTag("Items", l);
        if (leaving != null) t.setTag("LazyItem", leaving.write());
        t.setBoolean("PositiveOrder", forward);
        return t;
    }

    public void read(NBTTagCompound t) {
        items.clear();
        coming.clear();
        going.clear();
        for (NBTBase b : t.getTagList("Items", 10)) {
            Carried c = Carried.read((NBTTagCompound) b);
            if (!c.stack.isEmpty()) items.add(c);
        }
        leaving = t.hasKey("LazyItem") ? Carried.read(t.getCompoundTag("LazyItem")) : null;
        leavingOld = false;
        forward = t.getBoolean("PositiveOrder");
    }
}
