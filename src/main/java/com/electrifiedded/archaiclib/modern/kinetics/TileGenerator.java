/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

/** A part that turns on its own. Call {@link #updateGenerated()} whenever {@link #generatedSpeed()} changes. */
public abstract class TileGenerator extends TileKinetic {
    private boolean reactivate = true;

    @Override protected void restart() { super.restart(); reactivate = true; }

    @Override
    public void removeSource() {
        if (hasSource() && isGenerator()) reactivate = true;
        super.removeSource();
    }

    @Override
    public void setSource(BlockPos from) {
        super.setSource(from);
        TileKinetic s = RotationPropagator.at(world, from);
        if (s == null) return;
        float own = generatedSpeed(), in = s.theoreticalSpeed() * RotationPropagator.ratio(s, this);
        // driven against its own direction: the next tick breaks it, whichever of the two was placed last
        if (own != 0 && Math.signum(own) != Math.signum(in)) reactivate = true;
        else if (Math.abs(in) >= Math.abs(own)) reactivate = false;
    }

    @Override
    protected void kineticTick() {
        if (!reactivate) return;
        reactivate = false;
        updateGenerated();
    }

    public void updateGenerated() {
        if (world == null || world.isRemote) return;
        float want = generatedSpeed(), before = rpm;
        if (before != want) apply(before, want);
        if (isInvalid()) return;
        if (hasNetwork() && want != 0) {
            net().setCapacity(this, stressCapacity());
            net().setImpact(this, stressImpact());
        }
        onSpeedChanged(before);
        sync();
    }

    private void apply(float before, float want) {
        if (want == 0) {
            if (hasSource()) { net().setCapacity(this, 0); net().setImpact(this, stressImpact()); return; }
            detach();
            rpm = 0;
            setNetwork(null);
            return;
        }
        if (before != 0 && hasSource()) {
            // driven by something faster
            if (Math.abs(before) >= Math.abs(want)) {
                if (Math.signum(before) != Math.signum(want)) world.destroyBlock(pos, true);
                return;
            }
            detach();
            source = null;
            rpm = want;
            setNetwork(pos.toLong());
            attach();
            return;
        }
        if (before != 0) detach();
        rpm = want;
        if (!hasNetwork()) setNetwork(pos.toLong());
        attach();
    }

    @Override
    public boolean addGoggleLines(java.util.List<String> l, boolean sneaking) {
        boolean some = super.addGoggleLines(l, sneaking);
        float su = KineticConfig.stress ? ownCapacity() : 0;
        if (su == 0) return some;
        statLines(l, "gui.goggles.generator_stats", "tooltip.capacityProvided", su * Math.abs(generatedSpeed()));
        return true;
    }

    protected static float towards(float rpm, EnumFacing f) { return f.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE ? rpm : -rpm; }
}
