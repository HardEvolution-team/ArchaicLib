/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import com.electrifiedded.archaiclib.modern.multi.IMultiTile;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants.NBT;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Supplier;

/** A piece of the world that moves: finds its blocks, takes them out and puts them back. Subclasses say where it starts. */
public abstract class Contraption {
    public static int maxBlocks = 2048;
    private static final Map<String, Supplier<Contraption>> KINDS = new HashMap<>();
    public static void kind(String id, Supplier<Contraption> s) { KINDS.put(id, s); }

    /** blocks still to look at */
    public static final class Search {
        private final LinkedHashSet<BlockPos> open = new LinkedHashSet<>();
        public final Set<BlockPos> seen = new HashSet<>();
        public void add(BlockPos p) { if (!seen.contains(p)) open.add(p.toImmutable()); }
        public void clear() { open.clear(); }
        BlockPos next() { Iterator<BlockPos> i = open.iterator(); BlockPos p = i.next(); i.remove(); return p; }
    }

    @Nullable public EntityContraption entity;
    public BlockPos anchor = BlockPos.ORIGIN;
    public final Map<BlockPos, MovedBlock> blocks = new LinkedHashMap<>();
    public AxisAlignedBB bounds = new AxisAlignedBB(BlockPos.ORIGIN);
    public final Map<BlockPos, MovingContext> parts = new LinkedHashMap<>();
    public final List<BlockPos> seats = new ArrayList<>();
    /** who sits on which seat */
    public final Map<UUID, Integer> riders = new HashMap<>();
    final Map<BlockPos, Entity> firstRiders = new HashMap<>();
    /** bearings whose load keeps its direction: entity -> place of the bearing and its side */
    public final Map<UUID, BlockPos> hanging = new HashMap<>();
    public final Map<BlockPos, EnumFacing> pendingHanging = new LinkedHashMap<>();
    public final List<AxisAlignedBB> glue = new ArrayList<>();
    private final Set<EntityGlue> glueUsed = new HashSet<>();
    public final List<ItemStack> disabled = new ArrayList<>();
    public final ContraptionStorage storage = new ContraptionStorage(this);
    public boolean stalled;
    private boolean placed;
    /** changes with the blocks */
    public int version;

    public abstract String kindId();
    /** only moves, never turns: stops at blocks in its way */
    public boolean translates() { return false; }
    /** a bearing on it looking this way keeps its load upright */
    protected boolean steadies(EnumFacing f, BlockPos local) { return false; }
    protected boolean isAnchor(BlockPos p) { return p.equals(anchor); }
    protected boolean firstBlocks(World w, BlockPos p, @Nullable EnumFacing forced, Search q) throws AssemblyException { return true; }
    protected boolean placesItself(World w, BlockPos p, IBlockState s, RawBlocks raw) { return false; }
    protected boolean removesItself(World w, BlockPos p, IBlockState s, RawBlocks raw) { return false; }
    public BlockPos local(BlockPos p) { return p.subtract(anchor); }

    // ---- finding the blocks ----

    protected boolean search(World w, BlockPos pos, @Nullable EnumFacing forced) throws AssemblyException {
        anchor = pos.toImmutable();
        Search q = new Search();
        if (!MoveRules.isBrittle(w.getBlockState(pos))) q.add(pos);
        if (!firstBlocks(w, pos, forced, q)) return false;
        while (!q.open.isEmpty()) if (!take(w, forced, q)) return false;
        return true;
    }

    private boolean take(World w, @Nullable EnumFacing forced, Search q) throws AssemblyException {
        BlockPos p = q.next();
        q.seen.add(p);
        if (w.isOutsideBuildHeight(p)) return true;
        if (!w.isBlockLoaded(p)) throw AssemblyException.unloaded(p);
        if (isAnchor(p)) return true;
        IBlockState s = w.getBlockState(p);
        if (!MoveRules.isNeeded(s, w, p)) return true;
        if (!MoveRules.isAllowed(s, w, p)) throw AssemblyException.unmovable(p, s);
        for (MoveRules.Drag d : MoveRules.dragsOf(s.getBlock())) d.drag(this, w, p, s, forced, q);
        s = w.getBlockState(p);
        for (EnumFacing f : EnumFacing.VALUES) {
            BlockPos n = p.offset(f);
            if (isAnchor(n) || !w.isBlockLoaded(n)) continue;
            IBlockState o = w.getBlockState(n);
            if (o.getBlock().isAir(o, w, n)) continue;
            if (!MoveRules.isAllowed(o, w, n)) { if (f == forced && MoveRules.isNeeded(o, w, n)) throw AssemblyException.unmovable(n, o); continue; }
            if (q.seen.contains(n)) continue;
            boolean stick = (MoveRules.isSticky(s) || MoveRules.isSticky(o)) && !MoveRules.isBrittle(o) && !MoveRules.isLoose(s, f) && !MoveRules.isLoose(o, f.getOpposite())
                    && s.getPushReaction() != net.minecraft.block.material.EnumPushReaction.PUSH_ONLY && o.getPushReaction() != net.minecraft.block.material.EnumPushReaction.PUSH_ONLY;
            if (stick || MoveRules.isAttached(o, w, n, f.getOpposite()) || EntityGlue.glued(w, p, f, glueUsed) || f == forced && !MoveRules.isLoose(s, forced)) q.add(n);
        }
        add(w, p);
        if (blocks.size() > maxBlocks) throw AssemblyException.tooLarge();
        return true;
    }

    public void add(World w, BlockPos p) {
        TileEntity t = w.getTileEntity(p);
        BlockPos l = local(p);
        MovedBlock b = MoveRules.captured(new MovedBlock(l, w.getBlockState(p), t == null ? null : MoveRules.nbtOf(t)), t, w, p);
        if (t instanceof IMultiTile && b.nbt != null) b.nbt.setLong("MovedOrigin", local(((IMultiTile) t).multiOrigin()).toLong());
        add(b);
    }
    protected void add(MovedBlock b) {
        if (blocks.putIfAbsent(b.pos, b) != null) return;
        bounds = blocks.size() == 1 ? new AxisAlignedBB(b.pos) : bounds.union(new AxisAlignedBB(b.pos));
        MovingPart m = MoveRules.partOf(b.state);
        if (m != null) parts.put(b.pos, new MovingContext(this, b));
    }
    public void seat(World w, BlockPos p) {
        BlockPos l = local(p);
        seats.add(l);
        com.electrifiedded.archaiclib.modern.entity.EntitySeat s = com.electrifiedded.archaiclib.modern.block.ModernSeat.seatAt(w, p);
        if (s != null && s.isBeingRidden()) firstRiders.put(l, s.getPassengers().get(0));
    }

    /** the box that holds it at every angle */
    protected void boundsAround(Axis a) {
        double r = 0;
        for (BlockPos p : blocks.keySet()) {
            double x = a == Axis.X ? 0 : p.getX(), y = a == Axis.Y ? 0 : p.getY(), z = a == Axis.Z ? 0 : p.getZ();
            r = Math.max(r, Math.sqrt(x * x + y * y + z * z));
        }
        r = Math.ceil(r) + 1;
        bounds = new AxisAlignedBB(a == Axis.X ? bounds.minX : -r, a == Axis.Y ? bounds.minY : -r, a == Axis.Z ? bounds.minZ : -r, a == Axis.X ? bounds.maxX : r + 1, a == Axis.Y ? bounds.maxY : r + 1, a == Axis.Z ? bounds.maxZ : r + 1);
    }

    // ---- out of the world and back ----

    public void removeFrom(World w, BlockPos offset) {
        for (EntityGlue g : glueUsed) { glue.add(g.area().offset(-anchor.getX() - offset.getX(), -anchor.getY() - offset.getY(), -anchor.getZ() - offset.getZ())); g.setDead(); }
        glueUsed.clear();
        RawBlocks raw = new RawBlocks(w);
        for (Iterator<MovedBlock> i = blocks.values().iterator(); i.hasNext(); ) {
            MovedBlock b = i.next();
            BlockPos p = b.pos.add(anchor).add(offset);
            if (removesItself(w, p, b.state, raw)) continue;
            if (w.getBlockState(p).getBlock() != MoveRules.expected(b.state.getBlock(), w.getBlockState(p).getBlock())) { i.remove(); parts.remove(b.pos); continue; }
            raw.set(p, Blocks.AIR.getDefaultState());
        }
        raw.finish();
    }

    /** solid blocks first, so that torches find their walls */
    public void placeInto(World w, Placing to) {
        if (placed) return;
        placed = true;
        storage.save();
        Map<BlockPos, NBTTagCompound> multi = moveMulti(to);
        RawBlocks raw = new RawBlocks(w);
        List<TileEntity> tiles = new ArrayList<>();
        for (boolean brittle : new boolean[]{false, true}) for (MovedBlock b : blocks.values()) {
            if (MoveRules.isBrittle(b.state) != brittle) continue;
            BlockPos p = to.apply(b.pos);
            IBlockState s = to.apply(b.state);
            if (placesItself(w, p, s, raw)) continue;
            NBTTagCompound n = multi.getOrDefault(b.pos, b.nbt);
            IBlockState there = w.getBlockState(p);
            boolean soft = s.getCollisionBoundingBox(w, p) == Block.NULL_AABB && there.getCollisionBoundingBox(w, p) != Block.NULL_AABB;
            if (w.isOutsideBuildHeight(p) || there.getBlockHardness(w, p) < 0 || soft) { drop(w, p, s, n); continue; }
            if (!there.getBlock().isAir(there, w, p)) w.destroyBlock(p, !there.getMaterial().isLiquid());
            raw.set(p, s);
            TileEntity t = w.getTileEntity(p);
            if (t == null) continue;
            if (n != null) {
                n = n.copy();
                n.setInteger("x", p.getX()); n.setInteger("y", p.getY()); n.setInteger("z", p.getZ());
                n.removeTag("MovedOrigin");
                t.readFromNBT(n);
            }
            t.markDirty();
            tiles.add(t);
        }
        if (to.axis != null) for (TileEntity t : tiles) MoveRules.placed(t, to);
        raw.finish();
        for (AxisAlignedBB g : glue) {
            Vec3d a = to.apply(new Vec3d(g.minX, g.minY, g.minZ)), b = to.apply(new Vec3d(g.maxX, g.maxY, g.maxZ));
            w.spawnEntity(new EntityGlue(w, new AxisAlignedBB(Math.round(a.x), Math.round(a.y), Math.round(a.z), Math.round(b.x), Math.round(b.y), Math.round(b.z))));
        }
    }

    /** no room: the block and what was in it lie on the ground */
    private static void drop(World w, BlockPos p, IBlockState s, @Nullable NBTTagCompound n) {
        w.playEvent(2001, p, Block.getStateId(s));
        s.getBlock().dropBlockAsItem(w, p, s, 0);
        if (n == null || !s.getBlock().hasTileEntity(s)) return;
        TileEntity t = s.getBlock().createTileEntity(w, s);
        if (t == null) return;
        t.setWorld(w);
        t.readFromNBT(n);
        Object o = MoveRules.contents(t);
        if (o instanceof net.minecraft.inventory.IInventory) net.minecraft.inventory.InventoryHelper.dropInventoryItems(w, p, (net.minecraft.inventory.IInventory) o);
        else if (o instanceof net.minecraftforge.items.IItemHandler) { net.minecraftforge.items.IItemHandler h = (net.minecraftforge.items.IItemHandler) o; for (int i = 0; i < h.getSlots(); i++) Block.spawnAsEntity(w, p, h.getStackInSlot(i).copy()); }
    }

    /** tanks and vaults: which corner holds the contents after a turn */
    private Map<BlockPos, NBTTagCompound> moveMulti(Placing to) {
        Map<BlockPos, List<BlockPos>> bodies = new LinkedHashMap<>();
        for (MovedBlock b : blocks.values()) if (b.nbt != null && b.nbt.hasKey("MovedOrigin")) bodies.computeIfAbsent(BlockPos.fromLong(b.nbt.getLong("MovedOrigin")), k -> new ArrayList<>()).add(b.pos);
        Map<BlockPos, NBTTagCompound> out = new HashMap<>();
        bodies.forEach((origin, l) -> {
            boolean whole = blocks.containsKey(origin) && !to.tilts();
            BlockPos min = null;
            for (BlockPos p : l) { BlockPos q = to.apply(p); min = min == null ? q : new BlockPos(Math.min(min.getX(), q.getX()), Math.min(min.getY(), q.getY()), Math.min(min.getZ(), q.getZ())); }
            BlockPos first = to.unapply(min);
            for (BlockPos p : l) {
                BlockPos from = p.equals(first) ? origin : p.equals(origin) ? first : p;
                MovedBlock src = blocks.get(from), own = blocks.get(p);
                NBTTagCompound n = (whole && src != null ? src : own).nbt.copy();
                if (whole && l.size() > 1) { if (p.equals(first)) n.removeTag("Controller"); else n.setLong("Controller", min.toLong()); }
                else { n.removeTag("Controller"); n.setInteger("Size", 1); n.setInteger("Length", 1); n.setInteger("Height", 1); n.setBoolean("Uninitialized", true); }
                out.put(p, n);
            }
        });
        return out;
    }

    // ---- parts ----

    public void startMoving(World w) {
        for (MovingContext c : parts.values()) { c.world = w; MoveRules.partOf(c.state()).start(c); }
        for (ItemStack s : disabled) switchParts(s, false);
    }
    public void stop(World w) {
        for (MovingContext c : parts.values()) {
            c.world = w;
            MoveRules.partOf(c.state()).stop(c);
            c.position = null;
            c.motion = c.relativeMotion = Vec3d.ZERO;
        }
    }
    /** @param which empty = all */
    public void switchParts(ItemStack which, boolean on) {
        for (MovingContext c : parts.values()) {
            MovingPart m = MoveRules.partOf(c.state());
            ItemStack i = m.switchedBy(c);
            if (i.isEmpty() || !which.isEmpty() && !ItemStack.areItemsEqual(i, which)) continue;
            c.disabled = !on;
            if (!on && c.world != null) m.switchedOff(c);
        }
        version++;
    }
    public boolean isSwitchedOff(ItemStack s) { for (ItemStack d : disabled) if (d.isEmpty() || ItemStack.areItemsEqual(d, s)) return true; return false; }

    void change(BlockPos local, IBlockState s) {
        MovedBlock b = blocks.get(local);
        if (b == null) return;
        MovedBlock n = new MovedBlock(local, s, b.nbt);
        blocks.put(local, n);
        MovingContext c = parts.get(local);
        if (c != null) c.block = n;
        version++;
    }

    // ---- data ----

    protected void writeMore(NBTTagCompound t) {}
    protected void readMore(NBTTagCompound t) {}

    public final NBTTagCompound write(boolean forClient) {
        if (!forClient) storage.save();
        NBTTagCompound t = new NBTTagCompound();
        t.setString("Type", kindId());
        t.setLong("Anchor", anchor.toLong());
        Map<IBlockState, Integer> palette = new LinkedHashMap<>();
        NBTTagList l = new NBTTagList();
        for (MovedBlock b : blocks.values()) {
            NBTTagCompound c = new NBTTagCompound();
            c.setLong("Pos", b.pos.toLong());
            Integer id = palette.get(b.state);
            if (id == null) palette.put(b.state, id = palette.size());
            c.setInteger("State", id);
            if (b.nbt != null) c.setTag("Data", forClient ? shown(b) : b.nbt);
            l.appendTag(c);
        }
        t.setTag("BlockList", l);
        NBTTagList pal = new NBTTagList();
        for (IBlockState s : palette.keySet()) pal.appendTag(NBTUtil.writeBlockState(new NBTTagCompound(), s));
        t.setTag("Palette", pal);
        l = new NBTTagList();
        for (MovingContext c : parts.values()) l.appendTag(c.write());
        t.setTag("Actors", l);
        l = new NBTTagList();
        for (BlockPos p : seats) l.appendTag(new NBTTagLong(p.toLong()));
        t.setTag("Seats", l);
        t.setTag("Passengers", writeRiders());
        l = new NBTTagList();
        for (Map.Entry<UUID, BlockPos> e : hanging.entrySet()) { NBTTagCompound c = new NBTTagCompound(); c.setUniqueId("Id", e.getKey()); c.setLong("Pos", e.getValue().toLong()); l.appendTag(c); }
        t.setTag("SubContraptions", l);
        l = new NBTTagList();
        for (AxisAlignedBB b : glue) l.appendTag(EntityGlue.write(b));
        t.setTag("Superglue", l);
        l = new NBTTagList();
        for (ItemStack s : disabled) l.appendTag(s.writeToNBT(new NBTTagCompound()));
        t.setTag("DisabledActors", l);
        t.setBoolean("Stalled", stalled);
        t.setTag("Bounds", EntityGlue.write(bounds));
        writeMore(t);
        return t;
    }
    NBTTagList writeRiders() {
        NBTTagList l = new NBTTagList();
        for (Map.Entry<UUID, Integer> e : riders.entrySet()) { NBTTagCompound c = new NBTTagCompound(); c.setUniqueId("Id", e.getKey()); c.setInteger("Seat", e.getValue()); l.appendTag(c); }
        return l;
    }
    void readRiders(NBTTagList l) { riders.clear(); for (int i = 0; i < l.tagCount(); i++) riders.put(l.getCompoundTagAt(i).getUniqueId("Id"), l.getCompoundTagAt(i).getInteger("Seat")); }
    /** clients need not know what is in the chests */
    private static NBTTagCompound shown(MovedBlock b) {
        if (!b.nbt.hasKey("Items") && !b.nbt.hasKey("Inventory")) return b.nbt;
        NBTTagCompound n = b.nbt.copy();
        if (b.state.getBlock().hasTileEntity(b.state) && b.nbt.getTagList("Items", NBT.TAG_COMPOUND).tagCount() > 0) n.removeTag("Items");
        if (b.nbt.getCompoundTag("Inventory").getTagList("Items", NBT.TAG_COMPOUND).tagCount() > 9) n.removeTag("Inventory");
        return n;
    }

    @Nullable
    public static Contraption read(World w, NBTTagCompound t) {
        Supplier<Contraption> k = KINDS.get(t.getString("Type"));
        if (k == null) return null;
        Contraption c = k.get();
        c.anchor = BlockPos.fromLong(t.getLong("Anchor"));
        NBTTagList pal = t.getTagList("Palette", NBT.TAG_COMPOUND), l = t.getTagList("BlockList", NBT.TAG_COMPOUND);
        IBlockState[] states = new IBlockState[pal.tagCount()];
        for (int i = 0; i < states.length; i++) states[i] = NBTUtil.readBlockState(pal.getCompoundTagAt(i));
        for (int i = 0; i < l.tagCount(); i++) { NBTTagCompound b = l.getCompoundTagAt(i); c.add(new MovedBlock(BlockPos.fromLong(b.getLong("Pos")), states[b.getInteger("State")], b.hasKey("Data") ? b.getCompoundTag("Data") : null)); }
        l = t.getTagList("Actors", NBT.TAG_COMPOUND);
        for (int i = 0; i < l.tagCount(); i++) { MovingContext m = c.parts.get(BlockPos.fromLong(l.getCompoundTagAt(i).getLong("Pos"))); if (m != null) m.read(l.getCompoundTagAt(i)); }
        for (MovingContext m : c.parts.values()) m.world = w;
        l = t.getTagList("Seats", NBT.TAG_LONG);
        for (NBTBase b : l) c.seats.add(BlockPos.fromLong(((NBTTagLong) b).getLong()));
        c.readRiders(t.getTagList("Passengers", NBT.TAG_COMPOUND));
        l = t.getTagList("SubContraptions", NBT.TAG_COMPOUND);
        for (int i = 0; i < l.tagCount(); i++) c.hanging.put(l.getCompoundTagAt(i).getUniqueId("Id"), BlockPos.fromLong(l.getCompoundTagAt(i).getLong("Pos")));
        l = t.getTagList("Superglue", NBT.TAG_COMPOUND);
        for (int i = 0; i < l.tagCount(); i++) c.glue.add(EntityGlue.read(l.getCompoundTagAt(i)));
        l = t.getTagList("DisabledActors", NBT.TAG_COMPOUND);
        for (int i = 0; i < l.tagCount(); i++) c.disabled.add(new ItemStack(l.getCompoundTagAt(i)));
        c.stalled = t.getBoolean("Stalled");
        c.bounds = EntityGlue.read(t.getCompoundTag("Bounds"));
        c.readMore(t);
        return c;
    }

    // ---- shapes ----

    private final Map<BlockPos, AxisAlignedBB[]> boxes = new HashMap<>();
    private int boxesOf = -1;
    @Nullable private ContraptionWorld inside;
    /** the world its tiles believe to be in */
    @Nullable public World home() { return entity == null ? null : entity.world; }
    /** what is seen of a block and can be touched; null = nothing */
    @Nullable public IBlockState visible(MovedBlock b) { return b.state; }
    public ContraptionWorld world() { return world(home()); }
    /** for one that is only looked at and never became an entity */
    public ContraptionWorld world(World w) {
        if (inside == null || inside.real != w) inside = new ContraptionWorld(w, this);
        return inside;
    }
    private static final AxisAlignedBB[] NONE = {};
    /** collision boxes of a block, in local coordinates */
    AxisAlignedBB[] boxesAt(BlockPos p) {
        MovedBlock b = blocks.get(p);
        if (b == null) return NONE;
        if (boxesOf != version) { boxes.clear(); boxesOf = version; }
        return boxes.computeIfAbsent(b.pos, k -> {
            List<AxisAlignedBB> l = new ArrayList<>();
            if (visible(b) == null) return NONE;
            try { b.state.addCollisionBoxToList(world(), k, new AxisAlignedBB(k).grow(1), l, null, false); }
            catch (RuntimeException e) { l.add(new AxisAlignedBB(k)); }
            return l.toArray(NONE);
        });
    }

    private final Map<EnumFacing, List<BlockPos>> fronts = new EnumMap<>(EnumFacing.class);
    /** blocks with nothing of their own before them on this side */
    List<BlockPos> front(EnumFacing f) {
        return fronts.computeIfAbsent(f, k -> {
            List<BlockPos> l = new ArrayList<>();
            for (BlockPos p : blocks.keySet()) { MovedBlock n = blocks.get(p.offset(k)); if (n == null || boxesAt(n.pos).length == 0) if (boxesAt(p).length > 0 || parts.containsKey(p)) l.add(p); }
            return l;
        });
    }

    /** would it hit something when its anchor stands here? */
    public boolean blocked(World w, BlockPos at, EnumFacing towards) {
        for (BlockPos l : front(towards)) {
            BlockPos p = l.add(at);
            if (!w.isBlockLoaded(p)) return true;
            if (w.isOutsideBuildHeight(p)) { if (p.getY() < 0) return true; continue; }
            IBlockState s = w.getBlockState(p);
            if (s.getBlock().isAir(s, w, p)) continue;
            boolean soft = s.getCollisionBoundingBox(w, p) == Block.NULL_AABB || s.getMaterial().isLiquid();
            MovingPart m = MoveRules.partOf(blocks.get(l).state);
            Boolean c = m == null ? null : m.clears(w, p, s);
            if (c != null) { if (!c && !soft) return true; continue; }
            if (s.getBlock() == Blocks.COCOA || passes(w, l, s, towards)) continue;
            if (!soft && !s.getBlock().isReplaceable(w, p)) return true;
        }
        return false;
    }
    protected boolean passes(World w, BlockPos local, IBlockState there, EnumFacing towards) { return false; }
}
