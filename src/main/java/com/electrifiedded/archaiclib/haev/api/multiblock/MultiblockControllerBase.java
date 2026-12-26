package com.electrifiedded.archaiclib.haev.api.multiblock;

import com.electrifiedded.archaiclib.haev.api.multiblock.event.MultiblockBrokenEvent;
import com.electrifiedded.archaiclib.haev.api.multiblock.event.MultiblockFormedEvent;
import com.electrifiedded.archaiclib.haev.api.multiblock.event.MultiblockPartAddedEvent;
import com.electrifiedded.archaiclib.haev.api.multiblock.impl.AsyncStructureWorker;
import com.electrifiedded.archaiclib.haev.api.multiblock.impl.CombinedCapabilities;
import com.electrifiedded.archaiclib.haev.api.multiblock.impl.PatternCache;
import com.electrifiedded.archaiclib.haev.api.multiblock.impl.WorldSnapshot;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;

/**
 * Base tile-entity for multiblock controllers. Subclasses provide {@link #buildPatterns()};
 * this class handles the whole lifecycle:
 *
 * <ul>
 *   <li><b>Coalesced incremental checks</b> — neighbour/part changes set a dirty flag and
 *       run one deferred check on the next tick, not a rescan per change. Changes outside a
 *       formed structure's bounding box are ignored (requirement §1.1, §3).</li>
 *   <li><b>Off-thread heavy validation</b> — the snapshot is captured on the server thread,
 *       the O(n) predicate match runs on the shared {@link AsyncStructureWorker}, and the
 *       result is applied back here in {@link #update()} on the server thread. No locking in
 *       the hot path; patterns/predicates are immutable.</li>
 *   <li><b>Capability aggregation by reference</b> — on (re)form the controller collects the
 *       parts' own capability instances into combined views; nothing is copied per tick.</li>
 *   <li><b>Events</b> — form / break / part-added posted on the Forge bus.</li>
 *   <li><b>Lazy-revalidate persistence</b> — formed state, facing and part/port positions are
 *       saved; after chunk load the structure is trusted and only lazily re-checked.</li>
 * </ul>
 */
public abstract class MultiblockControllerBase extends TileEntity implements ITickable {

    // Ticks to wait after chunk load before the first (lazy) revalidation.
    private static final int LAZY_REVALIDATE_DELAY = 20;

    protected EnumFacing facing = EnumFacing.NORTH;
    private boolean formed;
    private int matchedIndex = -1;
    private String lastFailureReason; // why the last validation didn't form (null when formed)

    // Absolute positions of matched cells / ports (main-thread only).
    private final List<BlockPos> partPositions = new ArrayList<>();
    private final EnumMap<PortRole, List<BlockPos>> ports = new EnumMap<>(PortRole.class);
    private BlockPos structureMin, structureMax; // bbox of formed structure

    // Combined capability views (rebuilt only on (re)form).
    private CombinedCapabilities.Items combinedItems;
    private CombinedCapabilities.Fluids combinedFluids;
    private CombinedCapabilities.Energy combinedEnergy;

    // IC2 energy hatches, collected by role (rebuilt only on (re)form).
    private final List<IEnergyInputPart> energyInputs = new ArrayList<>();
    private final List<IEnergyOutputPart> energyOutputs = new ArrayList<>();

    // Scheduling state.
    private boolean needsCheck;
    private transient Future<MatchResult> pendingJob;
    private int lazyRevalidateIn = -1;
    private boolean needsRelinkAfterLoad;
    private int idleRecheckTimer;
    private static final int IDLE_RECHECK_INTERVAL = 20; // ticks (~1s) between passive rechecks

    // ------------------------------------------------------------------
    // Subclass contract
    // ------------------------------------------------------------------

    /** Build the alternative patterns for this controller. Called once per class, cached. */
    protected abstract List<Pattern> buildPatterns();

    /** Cached, immutable pattern list shared by all instances of this controller class. */
    public final List<Pattern> getPatterns() {
        return PatternCache.get(getClass(), this::buildPatterns);
    }

    /**
     * The concrete block layout of this multiblock, for the JEI 3D preview and the auto-builder.
     * Return {@code null} if this controller has no preview shape. Positions are relative to the
     * controller at the shape's controller cell (canonical, facing-NORTH orientation).
     */
    public MultiblockShapeInfo getShapeInfo() {
        return null;
    }

    /**
     * Giant structures: capture only the pattern cells instead of their whole bounding box, and never
     * load chunks for a check (an unloaded cell postpones the check; a formed structure stays formed).
     * Default false (dense box capture, the cheapest for small structures).
     */
    protected boolean sparseSnapshot() {
        return false;
    }

    /** Ticks between passive rechecks (formed or not). Raise it for structures with tens of thousands of cells. */
    protected int recheckInterval() {
        return IDLE_RECHECK_INTERVAL;
    }

    /** Hook: structure just formed (main thread). */
    protected void onStructureFormed() {}

    /** Hook: structure just broke (main thread). */
    protected void onStructureBroken() {}

    // ------------------------------------------------------------------
    // Public state
    // ------------------------------------------------------------------

    public boolean isFormed() { return formed; }
    public EnumFacing getFacing() { return facing; }

    /** Why the last check failed to form (e.g. "predicate 'air' failed at rel 0,0,1"), or null. */
    @Nullable public String getLastFailureReason() { return lastFailureReason; }

    public void setFacing(EnumFacing facing) {
        if (this.facing != facing) {
            this.facing = facing;
            requestFullScan();
        }
    }

    /** Absolute positions of ports with the given role (empty if none / unformed). */
    public List<BlockPos> getPorts(PortRole role) {
        return Collections.unmodifiableList(ports.getOrDefault(role, Collections.emptyList()));
    }

    /** Absolute positions of every matched cell (empty if unformed). Main-thread state. */
    public List<BlockPos> getPartPositions() {
        return Collections.unmodifiableList(partPositions);
    }

    /** Min corner of the formed structure's bounding box, or {@code null} if unformed. */
    @Nullable public BlockPos getStructureMin() { return structureMin; }

    /** Max corner of the formed structure's bounding box, or {@code null} if unformed. */
    @Nullable public BlockPos getStructureMax() { return structureMax; }

    /**
     * Geometric centre of the formed structure's bounding box (block-space, +0.5 not applied),
     * or {@code null} if unformed.
     */
    @Nullable
    public net.minecraft.util.math.Vec3d getStructureCenter() {
        if (structureMin == null || structureMax == null) return null;
        return new net.minecraft.util.math.Vec3d(
                (structureMin.getX() + structureMax.getX() + 1) * 0.5,
                (structureMin.getY() + structureMax.getY() + 1) * 0.5,
                (structureMin.getZ() + structureMax.getZ() + 1) * 0.5);
    }

    @Nullable public IItemHandler getCombinedItemHandler() { return combinedItems; }
    @Nullable public IFluidHandler getCombinedFluidHandler() { return combinedFluids; }
    @Nullable public IEnergyStorage getCombinedEnergy() { return combinedEnergy; }

    /**
     * Pull up to {@code max} EU total from all energy input hatches (IC2). Returns the amount
     * actually drained — call this from the subclass's tick to power the multiblock.
     */
    public double drainEnergyInputs(double max) {
        double drained = 0;
        for (IEnergyInputPart in : energyInputs) {
            if (drained >= max) break;
            drained += in.drainBuffer(max - drained);
        }
        return drained;
    }

    /** Push up to {@code amount} EU total into energy output hatches; returns amount accepted. */
    public double fillEnergyOutputs(double amount) {
        double filled = 0;
        for (IEnergyOutputPart out : energyOutputs) {
            if (filled >= amount) break;
            filled += out.fillBuffer(amount - filled);
        }
        return filled;
    }

    /** The linked energy input parts (empty if unformed). Main-thread state; do not modify. */
    public List<IEnergyInputPart> getEnergyInputParts() {
        return Collections.unmodifiableList(energyInputs);
    }

    /** The linked energy output parts (empty if unformed). Main-thread state; do not modify. */
    public List<IEnergyOutputPart> getEnergyOutputParts() {
        return Collections.unmodifiableList(energyOutputs);
    }

    /** Total EU currently buffered across all energy input hatches. */
    public double getTotalInputEnergy() {
        double sum = 0;
        for (IEnergyInputPart in : energyInputs) sum += in.getBuffer();
        return sum;
    }

    // ------------------------------------------------------------------
    // Triggers (§1.1: click / chunk load / neighbour change / fallback)
    // ------------------------------------------------------------------

    /** Force a full check now-ish (screwdriver/hand click, or fallback). */
    public void requestFullScan() {
        needsCheck = true;
    }

    /** Coalesced neighbour-change trigger; ignores changes irrelevant to a formed structure. */
    public void onNeighborChange(BlockPos changedNeighbor) {
        if (formed && structureMin != null && !withinStructureBox(changedNeighbor)) {
            return; // change outside our footprint — no reflow (requirement §3)
        }
        needsCheck = true;
    }

    /** A part reported that it was added/changed. */
    public void onPartChanged(BlockPos partPos) {
        onNeighborChange(partPos);
    }

    private boolean withinStructureBox(BlockPos p) {
        return p.getX() >= structureMin.getX() - 1 && p.getX() <= structureMax.getX() + 1
                && p.getY() >= structureMin.getY() - 1 && p.getY() <= structureMax.getY() + 1
                && p.getZ() >= structureMin.getZ() - 1 && p.getZ() <= structureMax.getZ() + 1;
    }

    // ------------------------------------------------------------------
    // Tick loop
    // ------------------------------------------------------------------

    @Override
    public void update() {
        if (world == null || world.isRemote) return;

        // Re-link references restored from NBT once the parts' TEs are available.
        if (needsRelinkAfterLoad) {
            needsRelinkAfterLoad = false;
            relinkAfterLoad();
        }

        // Apply a finished async result on the main thread.
        if (pendingJob != null && pendingJob.isDone()) {
            Future<MatchResult> job = pendingJob;
            pendingJob = null;
            try {
                applyResult(job.get());
            } catch (Exception e) {
                // Fallback: on any worker failure, request another full scan next chance.
                needsCheck = true;
            }
        }

        // Lazy post-load revalidation countdown.
        if (lazyRevalidateIn > 0 && --lazyRevalidateIn == 0) {
            needsCheck = true;
        }

        // Passive periodic recheck while unformed: a shell of plain blocks can't notify us
        // (vanilla only notifies 6 direct neighbours), so poll every second until it forms.
        // Cheap: the heavy match runs off-thread and only when the snapshot actually dispatches.
        if (!formed && pendingJob == null) {
            if (++idleRecheckTimer >= recheckInterval()) {
                idleRecheckTimer = 0;
                needsCheck = true;
            }
        }

        // Passive periodic recheck WHILE formed too: breaking a plain interior block (not a TE, not
        // a direct neighbour) sends no notification, so without this the structure would stay
        // "formed" forever. Poll every second; the match runs off-thread and unforms on mismatch.
        if (formed && pendingJob == null) {
            if (++idleRecheckTimer >= recheckInterval()) {
                idleRecheckTimer = 0;
                needsCheck = true;
            }
        }

        // Dispatch one coalesced check per tick when idle.
        if (needsCheck && pendingJob == null) {
            needsCheck = false;
            dispatchValidation();
        }
    }

    private void dispatchValidation() {
        List<Pattern> patterns = getPatterns();
        EnumFacing[] facings = candidateFacings();
        // Main-thread capture over every candidate facing; off-thread match tries each.
        WorldSnapshot snapshot = sparseSnapshot()
                ? WorldSnapshot.captureSparse(world, pos, facings, patterns)
                : WorldSnapshot.capture(world, pos, facings, patterns);
        if (snapshot == null) { // sparse: part of the structure is in unloaded chunks - try again later
            if (!formed) lastFailureReason = "structure area is not fully loaded";
            return;
        }
        pendingJob = AsyncStructureWorker.get().submit(pos, facings, patterns, snapshot);
    }

    /**
     * Which facings the validator should try. Default: only the controller's current facing
     * (like GregTech — facing is fixed by the controller front). Override to return all four
     * horizontals for a forgiving "auto-orient" controller that forms whichever way it is built.
     */
    protected EnumFacing[] candidateFacings() {
        return new EnumFacing[]{ facing };
    }

    // ------------------------------------------------------------------
    // Result application (main thread)
    // ------------------------------------------------------------------

    private void applyResult(MatchResult r) {
        boolean wasFormed = formed;
        EnumFacing prevFacing = facing;
        lastFailureReason = r.isMatched() ? null : r.getFailureReason();

        if (r.isMatched()) {
            Set<BlockPos> previousParts = new HashSet<>(partPositions);
            matchedIndex = r.getPatternIndex();
            this.facing = r.getFacing(); // adopt the orientation that actually matched
            storeStructure(r);
            formed = true;
            rebuildCapabilities();
            stampParts(previousParts);

            if (!wasFormed) {
                onStructureFormed();
                MinecraftForge.EVENT_BUS.post(new MultiblockFormedEvent(this));
                announceFormed(true);
                spawnFormedParticles();
            }
        } else if (wasFormed) {
            BlockPos brokenMin = structureMin, brokenMax = structureMax; // capture before clearStructure nulls them
            unstampParts();
            clearStructure();
            formed = false;
            onStructureBroken();
            MinecraftForge.EVENT_BUS.post(new MultiblockBrokenEvent(this));
            announceFormed(false);
            spawnBrokenParticles(brokenMin, brokenMax);
        }
        // Only resync on a real change. The periodic while-formed recheck lands here every second;
        // syncToClient() is a block update, i.e. a chunk-mesh rebuild on every watching client —
        // doing that unconditionally made nearby geometry flicker once per second.
        if (wasFormed != formed || prevFacing != facing) {
            markDirty();
            syncToClient();
        }
    }

    /**
     * Tell nearby players when the structure forms / breaks (action-bar). Server side; uses a
     * translation component so the block name resolves on each client (no client-only I18n here).
     */
    private void announceFormed(boolean formedNow) {
        if (world == null || world.isRemote) return;
        String nameKey = world.getBlockState(pos).getBlock().getTranslationKey() + ".name";
        net.minecraft.util.text.TextFormatting color = formedNow
                ? net.minecraft.util.text.TextFormatting.GREEN : net.minecraft.util.text.TextFormatting.RED;
        net.minecraft.util.text.ITextComponent msg = new net.minecraft.util.text.TextComponentTranslation(nameKey)
                .appendText(formedNow ? ": structure complete" : ": structure broken")
                .setStyle(new net.minecraft.util.text.Style().setColor(color));
        for (net.minecraft.entity.player.EntityPlayer p :
                world.getEntitiesWithinAABB(net.minecraft.entity.player.EntityPlayer.class,
                        new net.minecraft.util.math.AxisAlignedBB(pos).grow(24))) {
            p.sendStatusMessage(msg, true);
        }
    }

    /**
     * Burst of particles along the edges of the formed structure's bounding box, so a successful
     * assembly is visually obvious. Server side — {@code WorldServer.spawnParticle} replicates to
     * every watching client.
     */
    private void spawnFormedParticles() {
        edgeParticles(structureMin, structureMax, net.minecraft.util.EnumParticleTypes.END_ROD, 24);
    }

    /** Angrier burst (smoke + lava) along the box edges when the structure breaks. */
    private void spawnBrokenParticles(BlockPos min, BlockPos max) {
        edgeParticles(min, max, net.minecraft.util.EnumParticleTypes.SMOKE_LARGE, 16);
        edgeParticles(min, max, net.minecraft.util.EnumParticleTypes.LAVA, 6);
    }

    /** Sample {@code steps} points along each of the 12 bounding-box edges and spawn a particle. */
    private void edgeParticles(BlockPos min, BlockPos max, net.minecraft.util.EnumParticleTypes type, int steps) {
        if (world == null || world.isRemote || min == null || max == null
                || !(world instanceof net.minecraft.world.WorldServer)) {
            return;
        }
        net.minecraft.world.WorldServer ws = (net.minecraft.world.WorldServer) world;
        double x0 = min.getX(), y0 = min.getY(), z0 = min.getZ();
        double x1 = max.getX() + 1.0, y1 = max.getY() + 1.0, z1 = max.getZ() + 1.0;
        double[][] edges = {
                {x0, y0, z0, x1, y0, z0}, {x0, y0, z1, x1, y0, z1}, {x0, y1, z0, x1, y1, z0}, {x0, y1, z1, x1, y1, z1},
                {x0, y0, z0, x0, y1, z0}, {x1, y0, z0, x1, y1, z0}, {x0, y0, z1, x0, y1, z1}, {x1, y0, z1, x1, y1, z1},
                {x0, y0, z0, x0, y0, z1}, {x1, y0, z0, x1, y0, z1}, {x0, y1, z0, x0, y1, z1}, {x1, y1, z0, x1, y1, z1},
        };
        for (double[] e : edges) {
            for (int i = 0; i <= steps; i++) {
                double t = (double) i / steps;
                ws.spawnParticle(type, e[0] + (e[3] - e[0]) * t, e[1] + (e[4] - e[1]) * t, e[2] + (e[5] - e[2]) * t,
                        1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    private void storeStructure(MatchResult r) {
        partPositions.clear();
        for (BlockPos off : r.getPartPositions()) partPositions.add(pos.add(off));

        ports.clear();
        for (Map.Entry<PortRole, List<BlockPos>> e : r.getPorts().entrySet()) {
            List<BlockPos> abs = new ArrayList<>(e.getValue().size());
            for (BlockPos off : e.getValue()) abs.add(pos.add(off));
            ports.put(e.getKey(), abs);
        }
        recomputeBox();
    }

    private void clearStructure() {
        partPositions.clear();
        ports.clear();
        structureMin = structureMax = null;
        combinedItems = null;
        combinedFluids = null;
        combinedEnergy = null;
        energyInputs.clear();
        energyOutputs.clear();
        matchedIndex = -1;
    }

    private void recomputeBox() {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : partPositions) {
            minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
            minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
            minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
        }
        structureMin = new BlockPos(minX, minY, minZ);
        structureMax = new BlockPos(maxX, maxY, maxZ);
    }

    private void stampParts(Set<BlockPos> previousParts) {
        for (BlockPos p : partPositions) {
            if (p.equals(pos)) continue;
            TileEntity te = partTile(p);
            if (te instanceof IMultiblockPart) {
                IMultiblockPart part = (IMultiblockPart) te;
                part.setControllerPos(pos);
                part.onStructureFormed(this);
            }
            if (!previousParts.contains(p)) {
                MinecraftForge.EVENT_BUS.post(new MultiblockPartAddedEvent(this, p));
            }
        }
    }

    private void unstampParts() {
        for (BlockPos p : partPositions) {
            TileEntity te = partTile(p);
            if (te instanceof IMultiblockPart) {
                IMultiblockPart part = (IMultiblockPart) te;
                if (pos.equals(part.getControllerPos())) {
                    part.setControllerPos(null);
                    part.onStructureBroken();
                }
            }
        }
    }

    /** Collect the parts' own capability instances by reference (no per-tick copy). */
    private void rebuildCapabilities() {
        List<IItemHandler> items = collect(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY);
        List<IFluidHandler> fluids = collect(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY);
        List<IEnergyStorage> energy = collect(CapabilityEnergy.ENERGY);
        combinedItems = items.isEmpty() ? null : new CombinedCapabilities.Items(items);
        combinedFluids = fluids.isEmpty() ? null : new CombinedCapabilities.Fluids(fluids);
        combinedEnergy = energy.isEmpty() ? null : new CombinedCapabilities.Energy(energy);

        // IC2 energy hatches (not Forge caps) — collect by role, by reference.
        energyInputs.clear();
        energyOutputs.clear();
        for (BlockPos p : partPositions) {
            if (p.equals(pos)) continue;
            TileEntity te = partTile(p);
            if (te instanceof IEnergyInputPart) energyInputs.add((IEnergyInputPart) te);
            if (te instanceof IEnergyOutputPart) energyOutputs.add((IEnergyOutputPart) te);
        }
    }

    /** Tile at a part cell, without loading its chunk and without a map lookup for plain blocks. */
    @Nullable
    private TileEntity partTile(BlockPos p) {
        if (!world.isBlockLoaded(p, false)) return null;
        net.minecraft.block.state.IBlockState st = world.getBlockState(p);
        return st.getBlock().hasTileEntity(st) ? world.getTileEntity(p) : null;
    }

    private <T> List<T> collect(Capability<T> cap) {
        List<T> out = new ArrayList<>();
        for (BlockPos p : partPositions) {
            if (p.equals(pos)) continue;
            TileEntity te = partTile(p);
            if (te != null && te.hasCapability(cap, null)) {
                T inst = te.getCapability(cap, null);
                if (inst != null) out.add(inst);
            }
        }
        return out;
    }

    /** After chunk load: trust persisted formed state, just rebuild live references. */
    private void relinkAfterLoad() {
        if (formed) {
            recomputeBox();
            rebuildCapabilities();
            stampParts(new HashSet<>(partPositions)); // relink without re-firing PartAdded
        }
        lazyRevalidateIn = LAZY_REVALIDATE_DELAY;
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /**
     * Forge's default for modded tile entities is {@code oldState != newState}: ANY blockstate change
     * (FORMED/ACTIVE flag, FACING rotation) would destroy this tile and spawn a fresh one, wiping the
     * formed structure, process progress and inventory. Only a different block may replace the tile.
     */
    @Override
    public boolean shouldRefresh(net.minecraft.world.World world, BlockPos pos,
                                 net.minecraft.block.state.IBlockState oldState,
                                 net.minecraft.block.state.IBlockState newState) {
        return oldState.getBlock() != newState.getBlock();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (world != null && !world.isRemote) {
            needsRelinkAfterLoad = true; // §1.1(b): first chunk online -> (lazy) relink + revalidate
        }
    }

    @Override
    public void invalidate() {
        super.invalidate();
        if (pendingJob != null) {
            pendingJob.cancel(true);
            pendingJob = null;
        }
    }

    // ------------------------------------------------------------------
    // NBT (persist formed state + facing + positions; revalidate lazily)
    // ------------------------------------------------------------------

    @Nonnull
    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound c) {
        super.writeToNBT(c);
        c.setBoolean("mbFormed", formed);
        c.setInteger("mbFacing", facing.getIndex());
        c.setInteger("mbPattern", matchedIndex);
        long[] packed = new long[partPositions.size()];
        for (int i = 0; i < packed.length; i++) packed[i] = partPositions.get(i).toLong();
        c.setTag("mbPartsL", new net.minecraft.nbt.NBTTagLongArray(packed));
        NBTTagCompound portTag = new NBTTagCompound();
        for (Map.Entry<PortRole, List<BlockPos>> e : ports.entrySet()) {
            portTag.setTag(e.getKey().name(), writePositions(e.getValue()));
        }
        c.setTag("mbPorts", portTag);
        return c;
    }

    @Override
    public void readFromNBT(NBTTagCompound c) {
        super.readFromNBT(c);
        formed = c.getBoolean("mbFormed");
        facing = EnumFacing.byIndex(c.getInteger("mbFacing"));
        matchedIndex = c.getInteger("mbPattern");
        partPositions.clear();
        if (c.hasKey("mbPartsL")) {
            for (long l : longArray(c.getTag("mbPartsL"))) partPositions.add(BlockPos.fromLong(l));
        } else {
            readPositions(c.getTagList("mbParts", 10), partPositions); // pre-packed saves
        }
        ports.clear();
        NBTTagCompound portTag = c.getCompoundTag("mbPorts");
        for (PortRole role : PortRole.values()) {
            if (portTag.hasKey(role.name())) {
                List<BlockPos> list = new ArrayList<>();
                readPositions(portTag.getTagList(role.name(), 10), list);
                ports.put(role, list);
            }
        }
        needsRelinkAfterLoad = true;
    }

    /** NBTTagLongArray has no public getter in 1.12; read its data through the field. */
    private static long[] longArray(net.minecraft.nbt.NBTBase tag) {
        if (!(tag instanceof net.minecraft.nbt.NBTTagLongArray)) return new long[0];
        try {
            if (LONG_DATA == null) {
                for (java.lang.reflect.Field f : net.minecraft.nbt.NBTTagLongArray.class.getDeclaredFields()) {
                    if (f.getType() == long[].class) { f.setAccessible(true); LONG_DATA = f; }
                }
            }
            return (long[]) LONG_DATA.get(tag);
        } catch (Exception e) {
            return new long[0];
        }
    }

    private static java.lang.reflect.Field LONG_DATA;

    private static NBTTagList writePositions(List<BlockPos> list) {
        NBTTagList tag = new NBTTagList();
        for (BlockPos p : list) {
            NBTTagCompound e = new NBTTagCompound();
            e.setInteger("x", p.getX());
            e.setInteger("y", p.getY());
            e.setInteger("z", p.getZ());
            tag.appendTag(e);
        }
        return tag;
    }

    private static void readPositions(NBTTagList tag, List<BlockPos> out) {
        for (int i = 0; i < tag.tagCount(); i++) {
            NBTTagCompound e = tag.getCompoundTagAt(i);
            out.add(new BlockPos(e.getInteger("x"), e.getInteger("y"), e.getInteger("z")));
        }
    }

    // ------------------------------------------------------------------
    // Client sync (formed + facing drive rendering)
    // ------------------------------------------------------------------

    protected void syncToClient() {
        if (world != null && !world.isRemote) {
            world.notifyBlockUpdate(pos, world.getBlockState(pos), world.getBlockState(pos), 3);
        }
    }

    /**
     * Send this tile's update packet ({@link #getUpdatePacket()}) to every player watching the
     * chunk, WITHOUT a block update. Use this for frequent value syncs (energy readouts, render
     * parameters): {@link #syncToClient()} triggers a chunk-mesh rebuild on each client, which
     * flickers if done every few ticks.
     */
    protected void sendUpdatePacketToWatchers() {
        if (!(world instanceof net.minecraft.world.WorldServer)) return;
        net.minecraft.server.management.PlayerChunkMapEntry entry =
                ((net.minecraft.world.WorldServer) world).getPlayerChunkMap()
                        .getEntry(pos.getX() >> 4, pos.getZ() >> 4);
        SPacketUpdateTileEntity pkt = getUpdatePacket();
        if (entry != null && pkt != null) entry.sendPacket(pkt);
    }

    @Nonnull
    @Override
    public NBTTagCompound getUpdateTag() {
        NBTTagCompound c = super.getUpdateTag();
        c.setBoolean("mbFormed", formed);
        c.setInteger("mbFacing", facing.getIndex());
        return c;
    }

    @Nullable
    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(pos, 0, getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity pkt) {
        NBTTagCompound c = pkt.getNbtCompound();
        formed = c.getBoolean("mbFormed");
        facing = EnumFacing.byIndex(c.getInteger("mbFacing"));
    }
}
