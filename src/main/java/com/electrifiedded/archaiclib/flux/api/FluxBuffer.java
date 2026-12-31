package com.electrifiedded.archaiclib.flux.api;

import net.minecraft.nbt.NBTTagCompound;

import java.math.BigInteger;

/**
 * Hybrid-precision energy buffer with no practical upper bound.
 *
 * <p>Both the stored amount and the capacity live in a plain {@code long} on the fast path.
 * Only when a value actually leaves the {@code long} range does it get promoted to a
 * {@link BigInteger}; when it shrinks back it is demoted again. So a buffer that never
 * exceeds ~9.2e18 costs exactly what a {@code long} field costs: one add plus a sign check
 * per insert, with no allocation.</p>
 *
 * <p>Invariant: {@code bigX != null} implies {@code bigX > Long.MAX_VALUE}; otherwise the
 * {@code long} field is authoritative. Every value is non-negative.</p>
 *
 * <p>Not thread-safe: like everything else on a tile entity, use it from the server thread.</p>
 */
public final class FluxBuffer implements ITieredFlux, FluxForgeStorage {

    private long stored;
    private BigInteger bigStored;

    private long capacity;
    private BigInteger bigCapacity;
    private boolean unlimited;

    private long maxReceive;
    private long maxExtract;

    private int inputTier = FluxTier.ANY;
    private int outputTier = FluxTier.ANY;
    private long inputAmperage = Long.MAX_VALUE;
    private long outputAmperage = 1;

    /** Buffer with the given capacity and no per-operation limits. */
    public FluxBuffer(long capacity) {
        this(capacity, Long.MAX_VALUE, Long.MAX_VALUE);
    }

    public FluxBuffer(long capacity, long maxReceive, long maxExtract) {
        setCapacity(capacity);
        this.maxReceive = Math.max(0, maxReceive);
        this.maxExtract = Math.max(0, maxExtract);
    }

    /** Buffer with no capacity limit at all. */
    public static FluxBuffer unlimited() {
        FluxBuffer b = new FluxBuffer(0);
        b.unlimited = true;
        return b;
    }

    // ------------------------------------------------------------------ IFluxStorage

    @Override
    public long receiveFlux(long amount, boolean simulate) {
        if (amount <= 0) return 0;
        long accepted = Math.min(Math.min(amount, maxReceive), room()); // Long.MAX_VALUE limit = none
        if (!simulate && accepted > 0) add(accepted);
        return accepted;
    }

    @Override
    public long extractFlux(long amount, boolean simulate) {
        if (amount <= 0) return 0;
        long extracted = Math.min(Math.min(amount, maxExtract), getStored());
        if (!simulate && extracted > 0) subtract(extracted);
        return extracted;
    }

    @Override
    public BigInteger receiveFluxExact(BigInteger amount, boolean simulate) {
        if (amount.signum() <= 0) return BigInteger.ZERO;
        if (FluxMath.fitsLong(amount) && bigStored == null && bigCapacity == null && !unlimited) {
            return BigInteger.valueOf(receiveFlux(amount.longValue(), simulate)); // fast path
        }
        BigInteger accepted = amount;
        BigInteger lim = FluxMath.limit(maxReceive);
        if (lim != null) accepted = FluxMath.min(accepted, lim);
        BigInteger room = roomExact();
        if (room != null) accepted = FluxMath.min(accepted, room);
        if (!simulate && accepted.signum() > 0) setStoredUnclamped(getStoredExact().add(accepted));
        return accepted;
    }

    @Override
    public BigInteger extractFluxExact(BigInteger amount, boolean simulate) {
        if (amount.signum() <= 0) return BigInteger.ZERO;
        if (FluxMath.fitsLong(amount) && bigStored == null) {
            return BigInteger.valueOf(extractFlux(amount.longValue(), simulate)); // fast path
        }
        BigInteger extracted = FluxMath.min(amount, getStoredExact());
        BigInteger lim = FluxMath.limit(maxExtract);
        if (lim != null) extracted = FluxMath.min(extracted, lim);
        if (!simulate && extracted.signum() > 0) setStoredUnclamped(getStoredExact().subtract(extracted));
        return extracted;
    }

    /** Exact free space, or {@code null} when unlimited. */
    public BigInteger roomExact() {
        if (unlimited) return null;
        return getCapacityExact().subtract(getStoredExact()).max(BigInteger.ZERO);
    }

    private void setStoredUnclamped(BigInteger v) {
        if (FluxMath.fitsLong(v)) {
            stored = v.longValue();
            bigStored = null;
        } else {
            stored = 0;
            bigStored = v;
        }
    }

    @Override
    public long getStored() {
        return bigStored == null ? stored : Long.MAX_VALUE;
    }

    @Override
    public BigInteger getStoredExact() {
        return bigStored != null ? bigStored : BigInteger.valueOf(stored);
    }

    @Override
    public long getCapacity() {
        if (unlimited || bigCapacity != null) return Long.MAX_VALUE;
        return capacity;
    }

    @Override
    public BigInteger getCapacityExact() {
        if (unlimited) return null;
        return bigCapacity != null ? bigCapacity : BigInteger.valueOf(capacity);
    }

    @Override
    public boolean isUnlimited() {
        return unlimited;
    }

    @Override
    public boolean canReceive() {
        return maxReceive > 0;
    }

    @Override
    public boolean canExtract() {
        return maxExtract > 0;
    }

    @Override public int getInputTier() { return inputTier; }

    @Override public int getOutputTier() { return outputTier; }

    @Override public long getInputAmperage() { return inputAmperage; }

    @Override public long getOutputAmperage() { return outputAmperage; }

    /** Tier data only matters in EU and GTEU modes. Chainable. */
    public FluxBuffer setTiers(int inputTier, int outputTier) {
        this.inputTier = inputTier;
        this.outputTier = outputTier;
        return this;
    }

    public FluxBuffer setAmperage(long input, long output) {
        this.inputAmperage = Math.max(0, input);
        this.outputAmperage = Math.max(0, output);
        return this;
    }

    // ------------------------------------------------------------------ arithmetic

    /** Free space, saturated to {@code Long.MAX_VALUE}. */
    public long room() {
        if (unlimited) return Long.MAX_VALUE;
        if (bigCapacity == null && bigStored == null) {
            return Math.max(0, capacity - stored); // both in [0, Long.MAX], cannot overflow
        }
        return saturate(getCapacityExact().subtract(getStoredExact()));
    }

    private void add(long amount) {
        if (bigStored == null) {
            long r = stored + amount;
            if (r >= 0) { // both operands are non-negative, so a negative result means overflow
                stored = r;
                return;
            }
            bigStored = BigInteger.valueOf(stored).add(BigInteger.valueOf(amount));
            stored = 0;
        } else {
            bigStored = bigStored.add(BigInteger.valueOf(amount));
        }
    }

    private void subtract(long amount) {
        if (bigStored == null) {
            stored -= amount;
            return;
        }
        BigInteger r = bigStored.subtract(BigInteger.valueOf(amount));
        if (r.bitLength() < 64) {
            stored = r.longValue();
            bigStored = null;
        } else {
            bigStored = r;
        }
    }

    private static long saturate(BigInteger v) {
        return FluxMath.saturate(v);
    }

    // ------------------------------------------------------------------ mutation

    public void setCapacity(long capacity) {
        this.unlimited = false;
        this.capacity = Math.max(0, capacity);
        this.bigCapacity = null;
        clampToCapacity();
    }

    public void setCapacity(BigInteger capacity) {
        this.unlimited = false;
        if (capacity.signum() <= 0) {
            this.capacity = 0;
            this.bigCapacity = null;
        } else if (capacity.bitLength() < 64) {
            this.capacity = capacity.longValue();
            this.bigCapacity = null;
        } else {
            this.capacity = 0;
            this.bigCapacity = capacity;
        }
        clampToCapacity();
    }

    /**
     * Changes the limit without cutting what is already stored. Mods overfill their own machines
     * (IC2 does it when several sources feed one sink in a tick); reading the capacity must not
     * destroy that surplus. An overfull buffer simply accepts nothing.
     */
    public void updateCapacity(BigInteger capacity) {
        unlimited = false;
        if (FluxMath.fitsLong(capacity)) {
            this.capacity = Math.max(0, capacity.longValue());
            bigCapacity = null;
        } else {
            this.capacity = 0;
            bigCapacity = capacity.max(BigInteger.ZERO);
        }
    }

    /** {@code long} form of {@link #updateCapacity(BigInteger)}. */
    public void updateCapacity(long capacity) {
        unlimited = false;
        this.capacity = Math.max(0, capacity);
        bigCapacity = null;
    }

    public void setUnlimited() {
        this.unlimited = true;
        this.capacity = 0;
        this.bigCapacity = null;
    }

    public void setStored(long value) {
        this.stored = Math.max(0, value);
        this.bigStored = null;
        clampToCapacity();
    }

    public void setStored(BigInteger value) {
        if (value.signum() <= 0) {
            stored = 0;
            bigStored = null;
        } else if (value.bitLength() < 64) {
            stored = value.longValue();
            bigStored = null;
        } else {
            stored = 0;
            bigStored = value;
        }
        clampToCapacity();
    }

    public void setMaxReceive(long maxReceive) { this.maxReceive = Math.max(0, maxReceive); }

    public void setMaxExtract(long maxExtract) { this.maxExtract = Math.max(0, maxExtract); }

    public long getMaxReceive() { return maxReceive; }

    public long getMaxExtract() { return maxExtract; }

    private void clampToCapacity() {
        if (unlimited) return;
        if (bigCapacity == null && bigStored == null) {
            if (stored > capacity) stored = capacity;
            return;
        }
        if (getStoredExact().compareTo(getCapacityExact()) > 0) setStored(getCapacityExact());
    }

    /** Fill ratio in [0, 1] for GUIs; 0 for unlimited buffers. */
    public double getFillRatio() {
        if (unlimited) return 0;
        if (bigCapacity == null && bigStored == null) {
            return capacity == 0 ? 0 : (double) stored / capacity;
        }
        return getStoredExact().doubleValue() / getCapacityExact().doubleValue();
    }

    // ------------------------------------------------------------------ NBT

    /** Writes only the stored amount: capacity is configuration, owned by whoever builds the buffer. */
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        if (bigStored == null) {
            tag.setLong("Flux", stored);
        } else {
            tag.setByteArray("FluxBig", bigStored.toByteArray());
        }
        return tag;
    }

    public void readFromNBT(NBTTagCompound tag) {
        if (tag.hasKey("FluxBig", 7)) {
            setStored(new BigInteger(tag.getByteArray("FluxBig")));
        } else {
            setStored(tag.getLong("Flux"));
        }
    }

    @Override
    public String toString() {
        return "FluxBuffer[" + getStoredExact() + " / " + (unlimited ? "inf" : getCapacityExact()) + "]";
    }
}
