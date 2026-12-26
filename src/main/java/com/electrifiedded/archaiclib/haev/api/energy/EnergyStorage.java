package com.electrifiedded.archaiclib.haev.api.energy;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.INBTSerializable;

import javax.annotation.Nonnull;

/**
 * Default mutable {@link IHellYeahEnergyStorage}. Holds an {@link Energy} amount within a capacity
 * (which may be {@link Energy#MAX}), with independent receive/extract throughput limits and
 * receive/extract enable flags.
 *
 * <p>Not thread-safe — mutation is expected on the server thread only, like a vanilla tile field.
 * Serializes its stored amount to/from NBT as an exact string ({@link Energy#toStorageString()}),
 * so even {@code 10^300 HE} survives a save round-trip without precision loss.
 *
 * <p>Use directly as a field inside a tile, item provider, or standalone holder. Builders:
 * <pre>{@code
 * new EnergyStorage(Energy.of(100_000));                 // 100k cap, unlimited throughput
 * new EnergyStorage(Energy.MAX);                          // unlimited buffer
 * new EnergyStorage(cap, maxIn, maxOut).setStored(cap);   // pre-filled
 * EnergyStorage.consumerOnly(cap);                        // can receive, can't extract
 * EnergyStorage.generatorOnly(cap);                       // can extract, can't receive
 * }</pre>
 */
public class EnergyStorage implements IHellYeahEnergyStorage, INBTSerializable<NBTTagCompound> {

    protected Energy stored = Energy.ZERO;
    protected Energy capacity;
    protected Energy maxReceive;
    protected Energy maxExtract;
    protected boolean canReceive = true;
    protected boolean canExtract = true;

    public EnergyStorage(@Nonnull Energy capacity) {
        this(capacity, Energy.MAX, Energy.MAX);
    }

    public EnergyStorage(@Nonnull Energy capacity, @Nonnull Energy maxThroughput) {
        this(capacity, maxThroughput, maxThroughput);
    }

    public EnergyStorage(@Nonnull Energy capacity, @Nonnull Energy maxReceive, @Nonnull Energy maxExtract) {
        this.capacity = capacity;
        this.maxReceive = maxReceive;
        this.maxExtract = maxExtract;
    }

    // --- factory presets ---

    public static EnergyStorage consumerOnly(@Nonnull Energy capacity) {
        EnergyStorage s = new EnergyStorage(capacity);
        s.canExtract = false;
        return s;
    }

    public static EnergyStorage generatorOnly(@Nonnull Energy capacity) {
        EnergyStorage s = new EnergyStorage(capacity);
        s.canReceive = false;
        return s;
    }

    // --- configuration (fluent) ---

    public EnergyStorage setStored(@Nonnull Energy amount) {
        this.stored = capacity.isUnbounded() ? amount : amount.min(capacity);
        return this;
    }

    public EnergyStorage setCapacity(@Nonnull Energy capacity) {
        this.capacity = capacity;
        if (!capacity.isUnbounded()) stored = stored.min(capacity);
        return this;
    }

    public EnergyStorage setThroughput(@Nonnull Energy maxReceive, @Nonnull Energy maxExtract) {
        this.maxReceive = maxReceive;
        this.maxExtract = maxExtract;
        return this;
    }

    public EnergyStorage setCanReceive(boolean v) { this.canReceive = v; return this; }
    public EnergyStorage setCanExtract(boolean v) { this.canExtract = v; return this; }

    // --- IHellYeahEnergyStorage ---

    @Nonnull
    @Override
    public Energy receive(@Nonnull Energy amount, boolean simulate) {
        if (!canReceive || !amount.isPositive()) return Energy.ZERO;
        Energy accepted = amount.min(maxReceive).min(getFreeSpace());
        if (!simulate && accepted.isPositive()) {
            stored = stored.add(accepted);
        }
        return accepted;
    }

    @Nonnull
    @Override
    public Energy extract(@Nonnull Energy amount, boolean simulate) {
        if (!canExtract || !amount.isPositive()) return Energy.ZERO;
        Energy removed = amount.min(maxExtract).min(stored);
        if (!simulate && removed.isPositive()) {
            stored = stored.subtract(removed);
        }
        return removed;
    }

    /**
     * Add energy directly, ignoring the {@link #canReceive} flag but still respecting capacity.
     * For internal generation (a generator minting its own energy into its output buffer, which by
     * definition can't {@code receive} from the grid). Returns the amount actually stored.
     */
    @Nonnull
    public Energy receiveInternal(@Nonnull Energy amount) {
        if (!amount.isPositive()) return Energy.ZERO;
        Energy accepted = amount.min(getFreeSpace());
        if (accepted.isPositive()) stored = stored.add(accepted);
        return accepted;
    }

    /**
     * Remove energy directly, ignoring the {@link #canExtract} flag. For internal consumption (a
     * machine burning its input buffer, which by definition can't be {@code extract}ed by the grid).
     * Returns the amount actually removed (less than requested if the buffer ran dry).
     */
    @Nonnull
    public Energy consumeInternal(@Nonnull Energy amount) {
        if (!amount.isPositive()) return Energy.ZERO;
        Energy removed = amount.min(stored);
        if (removed.isPositive()) stored = stored.subtract(removed);
        return removed;
    }

    @Nonnull @Override public Energy getStored()        { return stored; }
    @Nonnull @Override public Energy getCapacity()      { return capacity; }
    @Nonnull @Override public Energy getMaxThroughput() { return maxReceive.max(maxExtract); }
    @Override public boolean canReceive()               { return canReceive; }
    @Override public boolean canExtract()               { return canExtract; }

    // --- NBT ---

    @Override
    public NBTTagCompound serializeNBT() {
        NBTTagCompound c = new NBTTagCompound();
        c.setString("stored", stored.toStorageString());
        c.setString("capacity", capacity.toStorageString());
        c.setString("maxReceive", maxReceive.toStorageString());
        c.setString("maxExtract", maxExtract.toStorageString());
        c.setBoolean("canReceive", canReceive);
        c.setBoolean("canExtract", canExtract);
        return c;
    }

    @Override
    public void deserializeNBT(NBTTagCompound c) {
        stored = Energy.parse(c.getString("stored"));
        // Capacity/throughput are usually fixed by the tile's constructor; only override if present
        // (lets an existing tile change its cap in code without stale NBT pinning the old value).
        if (c.hasKey("capacity"))   capacity   = Energy.parse(c.getString("capacity"));
        if (c.hasKey("maxReceive")) maxReceive = Energy.parse(c.getString("maxReceive"));
        if (c.hasKey("maxExtract")) maxExtract = Energy.parse(c.getString("maxExtract"));
        if (c.hasKey("canReceive")) canReceive = c.getBoolean("canReceive");
        if (c.hasKey("canExtract")) canExtract = c.getBoolean("canExtract");
        if (!capacity.isUnbounded()) stored = stored.min(capacity);
    }
}
