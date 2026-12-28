/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import com.electrifiedded.archaiclib.modern.world.IRelayWorld;
import com.electrifiedded.archaiclib.modern.goggles.IGoggleInfo;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.server.management.PlayerChunkMapEntry;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;

/** A part of a rotation network: speed, where it comes from, stress. Generators extend {@link TileGenerator}. */
public class TileKinetic extends TileEntity implements ITickable, IGoggleInfo {
    @Nullable public Long network;
    @Nullable public BlockPos source;
    boolean networkDirty;
    /** look for a source on the next tick */
    protected boolean attachPending = true;
    protected float rpm, capacity, stress;
    protected boolean overstressed;
    private int networkSize, flicker, validation;
    private float lastImpact, lastCapacity;
    private boolean started, syncPending;
    @Nullable private IBlockState cachedState;
    /** client: flash after the network got overstressed (1 -> 0) or recovered (-1 -> 0) */
    public float stressFlash;

    // ---- state ----

    /** The block state of this part; still known while the block is being removed. */
    public IBlockState rotorState() {
        if (seen) return cachedState;
        if (world != null && !isInvalid() && world.isBlockLoaded(pos)) {
            IBlockState s = world.getBlockState(pos);
            if (s.getBlock() instanceof IRotor) cachedState = s;
        }
        return cachedState != null ? cachedState : net.minecraft.init.Blocks.AIR.getDefaultState();
    }

    /** client, drawing: the state and the light, looked up once a tick */
    private boolean seen;
    public int seenTick = -1, seenLight;
    public final void seen(int tick, int light) {
        seen = false;
        rotorState();
        seen = cachedState != null;
        seenTick = tick;
        seenLight = light;
    }
    @Override public void updateContainingBlockInfo() { super.updateContainingBlockInfo(); seen = false; }
    @Override public void setPos(BlockPos p) { super.setPos(p); seen = false; box = null; }

    public float generatedSpeed() { return 0; }
    public boolean isGenerator() { return generatedSpeed() != 0; }
    /** rpm the part really turns with */
    public float speed() { return overstressed ? 0 : rpm; }
    /** rpm without regard to overstress */
    public float theoreticalSpeed() { return rpm; }
    void setSpeed(float s) {
        if (rpm == s) return;
        rpm = s;
        if (network == null) return;
        // the stress goes with the speed
        KineticNetwork n = KineticNetworks.get(world, network);
        if (n != null) n.dirty = networkDirty = true;
    }
    /** client: on a moving contraption, where no network drives it */
    public void show(float s) { rpm = s; overstressed = false; }
    public boolean hasSource() { return source != null; }
    /** side of the driving part; null without a source */
    @Nullable
    public net.minecraft.util.EnumFacing sourceSide() {
        if (source == null) return null;
        BlockPos d = source.subtract(pos);
        return net.minecraft.util.EnumFacing.getFacingFromVector(d.getX(), d.getY(), d.getZ());
    }
    public boolean hasNetwork() { return network != null; }
    public boolean isOverstressed() { return overstressed; }
    public float networkCapacity() { return capacity; }
    public float networkStress() { return stress; }
    int flicker() { return flicker; }

    protected Block stressKey() { return rotorState().getBlock(); }
    public float stressImpact() { return lastImpact = StressValues.impactOf(stressKey()); }
    public float stressCapacity() { return lastCapacity = ownCapacity(); }
    /** stress units per rpm that this part gives; for parts whose strength changes */
    protected float ownCapacity() { return StressValues.capacityOf(stressKey()); }

    /** rpm below which the machine does not work */
    protected float minimumSpeed() { return 0; }
    public boolean fastEnough() { return Math.abs(speed()) >= minimumSpeed(); }

    // ---- hooks ----

    /** ratio for special connections (belts, chains, controllers); 0 = the usual rules */
    protected float customRatio(TileKinetic to, BlockPos diff, boolean shafts) { return 0; }
    /** rpm given to a part whose speed is no fixed multiple of this one's (speed controller); NaN = use the ratio */
    protected float speedTo(TileKinetic to) { return Float.NaN; }
    /** the other direction of {@link #speedTo} */
    protected float speedFrom(TileKinetic from) { return Float.NaN; }
    protected boolean customConnection(TileKinetic other) { return false; }
    /** places besides the six sides where a connected part may be */
    protected void addConnectionPlaces(List<BlockPos> l) {
        IBlockState s = rotorState();
        IRotor.Cog cog = IRotor.cogOf(s);
        if (cog == IRotor.Cog.NONE) return;
        Axis axis = ((IRotor) s.getBlock()).rotorAxis(s);
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            if (Math.abs(x) + Math.abs(y) + Math.abs(z) != 2) continue;
            BlockPos d = new BlockPos(x, y, z);
            // small wheels meet large ones in their own plane; large ones also meet large ones at a right angle
            if (cog == IRotor.Cog.LARGE || IRotor.along(axis, d) == 0) l.add(pos.add(d));
        }
    }

    public void onSpeedChanged(float before) {
        float now = speed();
        if (before == 0 && now != 0 && !world.isRemote && (isGenerator() || age < 5)) { starts++; sync(); }
        if ((before == 0) != (now == 0) || Math.signum(before) != Math.signum(now)) flicker += 5;
        markDirty();
    }

    /** client: every tick while it turns */
    public static java.util.function.Consumer<TileKinetic> humming = t -> {};
    /** client: it has begun to turn, or has just been placed on something that turns */
    public static java.util.function.Consumer<TileKinetic> sparks = t -> {};
    private int starts, age;

    // ---- network ----

    KineticNetwork net() { return KineticNetworks.getOrCreate(world, network); }

    void setNetwork(@Nullable Long id) {
        if (Objects.equals(network, id)) return;
        leaveNetwork();
        network = id;
        markDirty();
        if (id == null) return;
        KineticNetwork n = net();
        n.initialized = true;
        n.add(this);
    }

    private void leaveNetwork() {
        if (network == null) return;
        KineticNetwork n = net();
        n.remove(this);
        KineticNetworks.dropIfEmpty(world, n);
    }

    public void setSource(BlockPos from) {
        source = from;
        TileKinetic t = RotationPropagator.at(world, from);
        if (t == null) removeSource();
        else setNetwork(t.network);
    }

    public void removeSource() {
        float before = speed();
        rpm = 0;
        source = null;
        setNetwork(null);
        onSpeedChanged(before);
    }

    /** new totals of the network */
    protected void networkState(float cap, float str, int size) {
        networkDirty = false;
        capacity = cap;
        stress = str;
        networkSize = size;
        // only the saved numbers changed; a whole markDirty would look for comparators around each part of the network
        world.markChunkDirty(pos, this);
        boolean over = KineticConfig.stress && cap < str;
        if (over == overstressed) return;
        float before = speed();
        overstressed = over;
        onSpeedChanged(before);
        sync();
    }

    /** in a scene: turns as fast as the scene says, without a network */
    public void showSpeed(float to) {
        if (!onScreen()) return;
        float before = speed();
        rpm = to;
        if (before != speed()) onSpeedChanged(before);
    }
    private boolean onScreen() { return world instanceof IRelayWorld; }
    public void attach() { attachPending = false; if (!onScreen()) RotationPropagator.added(this); }
    public void detach() { if (!onScreen()) RotationPropagator.removed(this); }

    private void clearKinetics() {
        rpm = stress = capacity = lastImpact = lastCapacity = 0;
        source = null;
        network = null;
        overstressed = false;
    }

    /** Changes the state in place; rebuilds the connections if the rotation axis changes. */
    public static void switchState(World w, BlockPos pos, IBlockState to) {
        if (w.isRemote) return;
        TileKinetic t = RotationPropagator.at(w, pos);
        IBlockState from = w.getBlockState(pos);
        if (from == to) return;
        boolean rebuild = t != null && (!(to.getBlock() instanceof IRotor) || !((IRotor) to.getBlock()).sameRotation(from, to));
        if (rebuild) { t.detach(); t.removeSource(); }
        w.setBlockState(pos, to, 3);
        TileKinetic now = RotationPropagator.at(w, pos);
        if (now != null && (rebuild || now instanceof TileGenerator)) now.restart();
    }

    protected void restart() { attachPending = true; }

    // ---- life ----

    @Override
    public void update() {
        if (world.isRemote) { clientTick(); return; }
        if (onScreen()) { kineticTick(); if (syncPending && !isInvalid()) { syncPending = false; ((IRelayWorld) world).relay(this); } return; }
        if (!started) { started = true; start(); }
        if (attachPending) attach();
        if (isInvalid()) return;
        if (age < 5) age++;
        if (validation-- <= 0) { validation = KineticConfig.validationTicks - Math.floorMod(pos.hashCode(), KineticConfig.validationTicks / 4 + 1); validateSource(); }
        if (flicker > 0) flicker--;
        if (networkDirty) { networkDirty = false; if (hasNetwork()) net().updateIfDirty(); }
        kineticTick();
        if (syncPending && !isInvalid()) { syncPending = false; sendNow(); }
    }

    /** first server tick after loading or placing */
    protected void start() {
        if (!hasNetwork()) return;
        KineticNetwork n = net();
        if (!n.initialized) n.restore(capacity, stress, networkSize);
        n.load(this, lastCapacity, lastImpact);
    }

    /** server work of the subclass, each tick */
    protected void kineticTick() {}

    protected void clientTick() {
        if (speed() != 0 && !onScreen()) humming.accept(this);
        if (stressFlash != 0) { stressFlash *= .9f; if (Math.abs(stressFlash) < 1 / 128f) stressFlash = 0; }
    }

    private void validateSource() {
        if (!hasSource()) { if (rpm != 0 && !isGenerator()) { rpm = 0; sync(); } return; }
        if (!hasNetwork()) { removeSource(); sync(); return; }
        if (!world.isBlockLoaded(source)) return;
        TileKinetic s = RotationPropagator.at(world, source);
        if (s == null || s.rpm == 0) { detach(); removeSource(); sync(); }
    }

    @Override
    public void invalidate() {
        boolean first = !isInvalid();
        if (first && world != null && !world.isRemote) rotorState();
        super.invalidate();
        seen = false;
        if (!first || world == null || world.isRemote) return;
        leaveNetwork();
        detach();
    }

    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        if (world == null || world.isRemote || network == null) return;
        KineticNetwork n = KineticNetworks.get(world, network);
        if (n == null) return;
        n.unload(this);
        KineticNetworks.dropIfEmpty(world, n);
    }

    @Override public boolean shouldRefresh(World w, BlockPos p, IBlockState a, IBlockState b) { return a.getBlock() != b.getBlock(); }

    // ---- saving and sync ----

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound t) {
        super.writeToNBT(t);
        t.setFloat("Speed", rpm);
        if (attachPending) t.setBoolean("NeedsSpeedUpdate", true);
        if (source != null) t.setLong("Source", source.toLong());
        if (network != null) {
            NBTTagCompound n = new NBTTagCompound();
            n.setLong("Id", network);
            n.setFloat("Stress", stress);
            n.setFloat("Capacity", capacity);
            n.setInteger("Size", networkSize);
            n.setBoolean("Overstressed", overstressed);
            n.setFloat("AddedStress", lastImpact);
            n.setFloat("AddedCapacity", lastCapacity);
            t.setTag("Network", n);
        }
        return t;
    }

    @Override
    public void readFromNBT(NBTTagCompound t) {
        super.readFromNBT(t);
        clearKinetics();
        rpm = t.getFloat("Speed");
        attachPending = t.getBoolean("NeedsSpeedUpdate");
        if (t.hasKey("Source")) source = BlockPos.fromLong(t.getLong("Source"));
        if (t.hasKey("Network")) {
            NBTTagCompound n = t.getCompoundTag("Network");
            network = n.getLong("Id");
            stress = n.getFloat("Stress");
            capacity = n.getFloat("Capacity");
            networkSize = n.getInteger("Size");
            lastImpact = n.getFloat("AddedStress");
            lastCapacity = n.getFloat("AddedCapacity");
            // told by the server, whose config may differ
            overstressed = n.hasKey("Overstressed") ? n.getBoolean("Overstressed") : KineticConfig.stress && capacity < stress;
        }
    }

    /** send this part to the clients at the end of its tick; does not rebuild the chunk mesh */
    public void sync() { syncPending = true; markDirty(); }

    private void sendNow() {
        PlayerChunkMapEntry e = ((WorldServer) world).getPlayerChunkMap().getEntry(pos.getX() >> 4, pos.getZ() >> 4);
        if (e != null) e.sendPacket(getUpdatePacket());
    }

    @Override public NBTTagCompound getUpdateTag() { return writeToNBT(new NBTTagCompound()); }
    @Override public SPacketUpdateTileEntity getUpdatePacket() { NBTTagCompound t = getUpdateTag(); t.setInteger("Starts", starts); return new SPacketUpdateTileEntity(pos, 0, t); }

    @Override
    public void onDataPacket(NetworkManager m, SPacketUpdateTileEntity p) {
        boolean before = overstressed;
        int was = starts;
        readFromNBT(p.getNbtCompound());
        starts = p.getNbtCompound().getInteger("Starts");
        if (starts != was && speed() != 0 && !onScreen()) sparks.accept(this);
        if (before == overstressed || rpm == 0) return;
        stressFlash = overstressed ? 1 : -1;
        for (int i = 0; i < (overstressed ? 5 : 2); i++)
            world.spawnParticle(overstressed ? EnumParticleTypes.SMOKE_NORMAL : EnumParticleTypes.CLOUD, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5,
                    puff(overstressed), puff(overstressed), puff(overstressed));
    }

    private double puff(boolean strong) { return (world.rand.nextDouble() - .5) * (strong ? .4 : .15); }

    // ---- goggles ----

    protected static void statLines(List<String> l, String head, String what, float su) {
        KineticText.line(l, 0, KineticText.tr(head));
        KineticText.line(l, 0, TextFormatting.GRAY + KineticText.tr(what));
        KineticText.line(l, 1, TextFormatting.AQUA + KineticText.su(su) + " " + TextFormatting.DARK_GRAY + KineticText.tr("gui.goggles.at_current_speed"));
    }

    @Override
    public boolean addGoggleLines(List<String> l, boolean sneaking) {
        float su = KineticConfig.stress ? StressValues.impactOf(stressKey()) : 0;
        if (su == 0) return false;
        statLines(l, "gui.goggles.kinetic_stats", "tooltip.stressImpact", su * Math.abs(theoreticalSpeed()));
        return true;
    }

    @Override
    public boolean addHoverLines(List<String> l, boolean sneaking) {
        if (!overstressed) {
            if (speed() == 0 || fastEnough()) return false;
            KineticText.line(l, 0, TextFormatting.GOLD + KineticText.tr("tooltip.speedRequirement"));
            for (String s : KineticText.hint(KineticText.tr("gui.contraptions.not_fast_enough", rotorState().getBlock().getLocalizedName()), 36)) KineticText.line(l, 0, s);
            return true;
        }
        KineticText.line(l, 0, TextFormatting.GOLD + KineticText.tr("gui.stressometer.overstressed"));
        for (String s : KineticText.hint(KineticText.tr("gui.contraptions.network_overstressed"), 36)) KineticText.line(l, 0, s);
        return true;
    }

    private AxisAlignedBB box;
    @Override public AxisAlignedBB getRenderBoundingBox() { return box != null ? box : (box = new AxisAlignedBB(pos).grow(1)); }
    @Override public double getMaxRenderDistanceSquared() { return 96 * 96; }

    /** rpm -> degrees per tick */
    public static float degreesPerTick(float rpm) { return rpm * .3f; }
}
