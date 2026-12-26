package com.electrifiedded.archaiclib.haev.api.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.network.IReeDeviceProvider;
import com.electrifiedded.archaiclib.haev.api.ree.network.ReeNetworkManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IReeDevice;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-side hub for pixel parts — the single place parts are placed, removed, tuned, simulated and
 * synced. It is to parts what {@link ReeWireManager} is to wire:
 *
 * <ul>
 *   <li>places a part only into free, non-solid cells, writing its pins into the wire store as plain
 *       conductor voxels (so every wire tool joins them) and reserving its body cells (so no wire
 *       runs through the body) — see {@link ReeWireManager.CellReservation};</li>
 *   <li>is the network's {@link IReeDeviceProvider}: each part is an {@link IReeDevice} in whatever
 *       grid its pins touch;</li>
 *   <li>after each solve integrates the part's temperature and destroys it when it overheats; parts
 *       in no energized grid cool down and read zero;</li>
 *   <li>reports every change through an injected {@link Listener} (packets, particles) so this api
 *       stays free of networking.</li>
 * </ul>
 */
public final class ReePartManager implements ReeWireManager.CellReservation, IReeDeviceProvider {

    public static final ReePartManager INSTANCE = new ReePartManager();

    /** Client sync + world effects hooks, injected at mod init. */
    public interface Listener {
        Listener NONE = new Listener() {};

        /** A part appeared or its identity-level data (params, toggle, burnt) changed. */
        default void upserted(World world, PartInstance part) {}

        default void removed(World world, int partId) {}

        /** Temperature/glow changed enough to be worth re-sending. */
        default void visuals(World world, Collection<PartInstance> parts) {}

        /** The part just failed (burst, burned, shorted) — smoke, sound. */
        default void failed(World world, PartInstance part) {}

        /** The part is dangerously hot this solve (smoke wisps). */
        default void smoking(World world, PartInstance part) {}
    }

    public enum PlaceResult { OK, OCCUPIED, SOLID, INVALID }

    public record Placement(PlaceResult result, PartInstance part) {}

    /** Parts that went this many ticks without a solve are treated as unpowered. */
    private static final int STALE_TICKS = 12;

    private Listener listener = Listener.NONE;
    private final Map<World, Int2ObjectOpenHashMap<PartDevice>> devices = new HashMap<>();
    private final Map<World, Int2LongOpenHashMap> lastSolved = new HashMap<>();
    private final Map<World, Map<Integer, PartInstance>> visualDirty = new HashMap<>();
    private final Map<Integer, double[]> lastSent = new HashMap<>();
    private final List<World> worlds = new ArrayList<>();

    private ReePartManager() {}

    public void setListener(Listener l) { this.listener = l == null ? Listener.NONE : l; }

    /** Wire this manager into the wire store (reservations) and the network (device provider). */
    public void install() {
        ReeWireManager.INSTANCE.setCellReservation(this);
        ReeNetworkManager.INSTANCE.addDeviceProvider(this);
    }

    public PartStore store(World world) {
        return PartSavedData.forWorld(world).store();
    }

    public PartInstance get(World world, int id) {
        return store(world).get(id);
    }

    private void track(World world) {
        if (!worlds.contains(world)) worlds.add(world);
    }

    // ------------------------------------------------------------------
    // Editing
    // ------------------------------------------------------------------

    /**
     * Place a part with its origin (first pin) at global pixel {@code (ogx,ogy,ogz)}. Every cell must
     * be free of wire, iron and other parts, and not inside a solid block.
     */
    public Placement place(World world, PartDefinition def, int ogx, int ogy, int ogz,
                           EnumFacing right, EnumFacing outward, double[] params) {
        if (world.isRemote || !PartGeometry.valid(right, outward)) return new Placement(PlaceResult.INVALID, null);
        PartSavedData data = PartSavedData.forWorld(world);
        PartStore store = data.store();
        PartInstance candidate = new PartInstance(0, def, ogx, ogy, ogz, right, outward, params);
        if (!store.cellsFree(candidate)) return new Placement(PlaceResult.OCCUPIED, null);
        WireStore wires = ReeWireManager.INSTANCE.store(world);
        for (int[] c : def.allCells()) {
            int[] g = candidate.globalCell(c);
            if (wires.isOccupied(g[0], g[1], g[2])) return new Placement(PlaceResult.OCCUPIED, null);
            BlockPos bp = PartInstance.blockOf(g);
            if (bp.getY() < 0 || bp.getY() >= world.getHeight()) return new Placement(PlaceResult.INVALID, null);
            IBlockState state = world.getBlockState(bp);
            if (state.isFullCube() && state.getMaterial().isSolid()) return new Placement(PlaceResult.SOLID, null);
        }

        PartInstance part = new PartInstance(store.nextId(), def, ogx, ogy, ogz, right, outward, params);
        def.initState(part);
        store.put(part);
        data.markDirty();
        for (int[] g : part.pinCells()) {
            ReeWireManager.INSTANCE.addOwned(world, PartInstance.blockOf(g),
                    WireVoxel.wire(Math.floorMod(g[0], 16), Math.floorMod(g[1], 16), Math.floorMod(g[2], 16)));
        }
        track(world);
        ReeNetworkManager.INSTANCE.markDirty(world);
        listener.upserted(world, part);
        return new Placement(PlaceResult.OK, part);
    }

    /** Remove a part and its pins. Returns the removed instance or null. */
    public PartInstance remove(World world, int id) {
        if (world.isRemote) return null;
        PartSavedData data = PartSavedData.forWorld(world);
        PartInstance part = data.store().remove(id);
        if (part == null) return null;
        data.markDirty();
        WireStore wires = ReeWireManager.INSTANCE.store(world);
        for (int[] g : part.pinCells()) {
            BlockPos bp = PartInstance.blockOf(g);
            WireVoxel v = wires.voxelAt(bp.toLong(), Math.floorMod(g[0], 16), Math.floorMod(g[1], 16),
                    Math.floorMod(g[2], 16), WireVoxel.Kind.NEUTRAL);
            if (v != null) ReeWireManager.INSTANCE.removeOwned(world, bp, v);
        }
        Int2ObjectOpenHashMap<PartDevice> devs = devices.get(world);
        if (devs != null) devs.remove(id);
        lastSent.remove(id);
        ReeNetworkManager.INSTANCE.markDirty(world);
        listener.removed(world, id);
        return part;
    }

    /** Step parameter {@code index} by one series value (or a decade when {@code coarse}). */
    public void adjustParam(World world, int id, int index, int dir, boolean coarse) {
        PartInstance p = get(world, id);
        if (p == null || index < 0 || index >= p.def().params().size()) return;
        PartParam param = p.def().params().get(index);
        p.setParam(index, param.step(p.param(index), dir, coarse));
        changed(world, p);
    }

    public void toggle(World world, int id) {
        PartInstance p = get(world, id);
        if (p == null) return;
        p.setToggled(!p.toggled());
        changed(world, p);
    }

    private void changed(World world, PartInstance p) {
        PartSavedData.forWorld(world).markDirty();
        ReeNetworkManager.INSTANCE.markDirty(world);
        listener.upserted(world, p);
    }

    // ------------------------------------------------------------------
    // Wire-store reservations
    // ------------------------------------------------------------------

    private static long key(int gx, int gy, int gz) {
        BlockPos bp = new BlockPos(Math.floorDiv(gx, 16), Math.floorDiv(gy, 16), Math.floorDiv(gz, 16));
        return CircuitAssembler.cellKey(bp.toLong(), Math.floorMod(gx, 16), Math.floorMod(gy, 16), Math.floorMod(gz, 16));
    }

    @Override
    public boolean isReserved(World world, int gx, int gy, int gz) {
        if (world.isRemote) return false;
        return store(world).isBody(key(gx, gy, gz));
    }

    @Override
    public boolean isPin(World world, int gx, int gy, int gz) {
        if (world.isRemote) return false;
        return store(world).isPin(key(gx, gy, gz));
    }

    /** The part owning a global cell (body or pin), or null. */
    public PartInstance partAt(World world, int gx, int gy, int gz) {
        PartStore s = store(world);
        int id = s.ownerAt(key(gx, gy, gz));
        return id == 0 ? null : s.get(id);
    }

    // ------------------------------------------------------------------
    // Network device provider + post-solve physics
    // ------------------------------------------------------------------

    @Override
    public Collection<? extends IReeDevice> devices(World world) {
        if (world.isRemote) return List.of();
        track(world);
        Int2ObjectOpenHashMap<PartDevice> cache = devices.computeIfAbsent(world, w -> new Int2ObjectOpenHashMap<>());
        List<PartDevice> out = new ArrayList<>();
        Map<Integer, Boolean> live = new HashMap<>();
        for (PartInstance p : store(world).all()) {
            PartDevice d = cache.get(p.id());
            if (d == null || d.part() != p) {
                d = new PartDevice(p, world);
                cache.put(p.id(), d);
            }
            live.put(p.id(), Boolean.TRUE);
            out.add(d);
        }
        cache.keySet().removeIf(k -> !live.containsKey(k));
        return out;
    }

    /** Called by {@link PartDevice} after its definition has read the solve. */
    void afterSolve(World world, PartInstance p, double seconds) {
        lastSolved.computeIfAbsent(world, w -> new Int2LongOpenHashMap()).put(p.id(), world.getTotalWorldTime());
        if (p.takeFailureRequest()) fail(world, p);
        integrateHeat(world, p, p.watts(), seconds);
        PartSavedData.forWorld(world).markDirty(); // stateful parts (charge, SoC) changed
        markVisual(world, p);
    }

    private void integrateHeat(World world, PartInstance p, double watts, double seconds) {
        PartDefinition def = p.def();
        double t = PartThermal.step(p.temperatureC(), p.burned() ? 0 : watts,
                def.thermalResistance(p), def.thermalCapacity(p), seconds);
        p.setTemperatureC(t);
        if (p.burned()) return;
        double fail = def.failTemperature(p);
        if (t >= fail) {
            fail(world, p);
        } else if (t >= 0.75 * fail && t > 120) {
            listener.smoking(world, p);
        }
    }

    /** Destroy a part now (overheat, overvoltage, reverse polarity…). */
    public void fail(World world, PartInstance p) {
        if (p.burned()) return;
        p.setBurned(true);
        p.setGlow(0);
        PartSavedData.forWorld(world).markDirty();
        ReeNetworkManager.INSTANCE.markDirty(world);
        listener.failed(world, p);
        listener.upserted(world, p);
    }

    private void markVisual(World world, PartInstance p) {
        double[] prev = lastSent.get(p.id());
        boolean send = prev == null || Math.abs(prev[0] - p.temperatureC()) > 4;
        for (int c = 0; !send && c < PartVisual.GLOW_CHANNELS; c++) {
            double now = p.glow(c), was = prev[1 + c];
            send = Math.abs(was - now) > 0.02 || (was > 0) != (now > 0);
        }
        if (!send) return;
        double[] snap = new double[1 + PartVisual.GLOW_CHANNELS];
        snap[0] = p.temperatureC();
        for (int c = 0; c < PartVisual.GLOW_CHANNELS; c++) snap[1 + c] = p.glow(c);
        lastSent.put(p.id(), snap);
        visualDirty.computeIfAbsent(world, w -> new LinkedHashMap<>()).put(p.id(), p);
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        for (World world : new ArrayList<>(worlds)) {
            long now = world.getTotalWorldTime();
            if (now % 4 == 0) coolStale(world, now);
            Map<Integer, PartInstance> dirty = visualDirty.remove(world);
            if (dirty != null && !dirty.isEmpty()) listener.visuals(world, dirty.values());
        }
    }

    /** Parts not solved recently are unpowered: zero readouts, cool toward ambient. */
    private void coolStale(World world, long now) {
        Int2LongOpenHashMap solved = lastSolved.computeIfAbsent(world, w -> new Int2LongOpenHashMap());
        for (PartInstance p : store(world).all()) {
            long last = solved.getOrDefault(p.id(), Long.MIN_VALUE);
            if (last != Long.MIN_VALUE && now - last <= STALE_TICKS) continue;
            boolean changed = p.powered() || p.glow() > 0 || p.temperatureC() > PartThermal.AMBIENT_C + 0.5;
            if (!changed) continue;
            p.clearReadout();
            integrateHeat(world, p, 0, 0.2);
            markVisual(world, p);
        }
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        World w = event.getWorld();
        worlds.remove(w);
        devices.remove(w);
        lastSolved.remove(w);
        visualDirty.remove(w);
    }

    // ------------------------------------------------------------------
    // Redefinition (data-driven parts reloaded at runtime)
    // ------------------------------------------------------------------

    /**
     * Step 1 of swapping part definitions live: snapshot every part in {@code world} and lift their
     * pins out of the wire store (the new definitions may put pins elsewhere). Call for every loaded
     * world, THEN replace the definitions, THEN {@link #endRedefine}.
     */
    public net.minecraft.nbt.NBTTagCompound beginRedefine(World world) {
        PartStore store = store(world);
        net.minecraft.nbt.NBTTagCompound tag = store.writeToNBT(new net.minecraft.nbt.NBTTagCompound());
        WireStore wires = ReeWireManager.INSTANCE.store(world);
        for (PartInstance p : store.snapshot()) {
            for (int[] g : p.pinCells()) {
                BlockPos bp = PartInstance.blockOf(g);
                WireVoxel v = wires.voxelAt(bp.toLong(), Math.floorMod(g[0], 16), Math.floorMod(g[1], 16),
                        Math.floorMod(g[2], 16), WireVoxel.Kind.NEUTRAL);
                if (v != null) ReeWireManager.INSTANCE.removeOwned(world, bp, v);
            }
        }
        store.clear();
        return tag;
    }

    /**
     * Step 2: rebuild every part from the snapshot under the NEW definitions. A part whose new shape
     * collides with wire or another part is kept as an orphan (not deleted) and counted.
     *
     * @return number of parts that could not be re-seated (unknown definition or collision)
     */
    public int endRedefine(World world, net.minecraft.nbt.NBTTagCompound tag) {
        PartSavedData data = PartSavedData.forWorld(world);
        PartStore store = data.store();
        net.minecraft.nbt.NBTTagList list = tag.getTagList("Parts", 10);
        net.minecraft.nbt.NBTTagList kept = new net.minecraft.nbt.NBTTagList();
        net.minecraft.nbt.NBTTagList rejected = new net.minecraft.nbt.NBTTagList();
        PartStore probe = new PartStore();
        WireStore wires = ReeWireManager.INSTANCE.store(world);
        for (int i = 0; i < list.tagCount(); i++) {
            net.minecraft.nbt.NBTTagCompound t = list.getCompoundTagAt(i).copy();
            // Parts set aside by an earlier failed re-seat get another chance now.
            if (t.getString("def").startsWith("orphan:")) t.setString("def", t.getString("def").substring(7));
            PartInstance p = PartInstance.readFromNBT(t);
            boolean ok = p != null && probe.cellsFree(p);
            if (ok) {
                for (int[] g : p.bodyCellsGlobal()) if (wires.isOccupied(g[0], g[1], g[2])) { ok = false; break; }
                for (int[] g : p.pinCells()) {
                    BlockPos bp = PartInstance.blockOf(g);
                    // A plain conductor already there (an orphan's old pin) is fine; anything else isn't.
                    for (WireVoxel v : wires.at(bp.toLong())) {
                        if (v.x() == Math.floorMod(g[0], 16) && v.y() == Math.floorMod(g[1], 16)
                                && v.z() == Math.floorMod(g[2], 16) && v.kind() != WireVoxel.Kind.NEUTRAL) ok = false;
                    }
                }
            }
            if (ok) {
                probe.put(p);
                kept.appendTag(t);
            } else {
                rejected.appendTag(t);
            }
        }
        // Rejected parts stay in the save as orphans: re-read with their definition hidden.
        net.minecraft.nbt.NBTTagCompound merged = new net.minecraft.nbt.NBTTagCompound();
        merged.setTag("Parts", kept);
        merged.setInteger("NextId", tag.getInteger("NextId"));
        store.readFromNBT(merged);
        for (int i = 0; i < rejected.tagCount(); i++) {
            net.minecraft.nbt.NBTTagCompound t = rejected.getCompoundTagAt(i).copy();
            // Prefixed so a normal world load never restores it unchecked; the next reload retries.
            t.setString("def", "orphan:" + t.getString("def"));
            store.addOrphan(t);
        }
        for (PartInstance p : store.all()) {
            for (int[] g : p.pinCells()) {
                ReeWireManager.INSTANCE.addOwned(world, PartInstance.blockOf(g),
                        WireVoxel.wire(Math.floorMod(g[0], 16), Math.floorMod(g[1], 16), Math.floorMod(g[2], 16)));
            }
        }
        data.markDirty();
        Int2ObjectOpenHashMap<PartDevice> devs = devices.get(world);
        if (devs != null) devs.clear();
        lastSent.clear();
        ReeNetworkManager.INSTANCE.markDirty(world);
        return store.orphanCount();
    }

    /** Parts in {@code world} (server) — for sync snapshots. */
    public Collection<PartInstance> parts(World world) {
        track(world);
        return store(world).all();
    }
}
