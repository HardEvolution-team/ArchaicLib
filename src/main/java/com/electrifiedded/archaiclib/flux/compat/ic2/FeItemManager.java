package com.electrifiedded.archaiclib.flux.compat.ic2;

import com.electrifiedded.archaiclib.flux.api.FluxMath;
import com.electrifiedded.archaiclib.flux.api.FluxUnit;
import com.electrifiedded.archaiclib.flux.api.FluxUtil;
import ic2.api.item.IBackupElectricItemManager;
import ic2.api.item.IElectricItem;
import ic2.api.item.ISpecialElectricItem;
import ic2.core.util.Util;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.IEnergyStorage;

/**
 * Lets IC2 chargers, batteries and armour work with items that only know Forge Energy. IC2's own items never
 * get here, so this and {@link ElectricItemPort} cannot call each other in a circle.
 */
public final class FeItemManager implements IBackupElectricItemManager {

    private static IEnergyStorage fe(ItemStack stack) {
        // One capability answers for the whole stack: charging sixteen items must not cost as much as one.
        if (stack == null || stack.isEmpty() || stack.getCount() != 1) return null;
        if (stack.getItem() instanceof IElectricItem || stack.getItem() instanceof ISpecialElectricItem) return null;
        return stack.getCapability(CapabilityEnergy.ENERGY, null);
    }

    /** Whole units only, rounded down. A tiny slack absorbs double noise such as 99.9999999. */
    private static int units(double eu) { return FluxUtil.toInt(FluxUnit.HYEU.fromQuanta(FluxMath.quantaLong(eu + 1e-6))); }

    private static int unitsUp(double eu) { return (int) Math.min(Integer.MAX_VALUE, Math.ceil(Math.max(0, eu) - 1e-6)); }

    @Override public boolean handles(ItemStack stack) { return fe(stack) != null; }

    @Override public double charge(ItemStack stack, double amount, int tier, boolean ignoreTransferLimit, boolean simulate) {
        IEnergyStorage fe = fe(stack);
        return fe == null || !fe.canReceive() ? 0 : fe.receiveEnergy(units(amount), simulate);
    }

    @Override public double discharge(ItemStack stack, double amount, int tier, boolean ignoreTransferLimit, boolean externally, boolean simulate) {
        IEnergyStorage fe = fe(stack);
        return fe == null || !fe.canExtract() ? 0 : fe.extractEnergy(units(amount), simulate);
    }

    @Override public double getCharge(ItemStack stack) {
        IEnergyStorage fe = fe(stack);
        return fe == null ? 0 : fe.getEnergyStored();
    }

    @Override public double getMaxCharge(ItemStack stack) {
        IEnergyStorage fe = fe(stack);
        return fe == null ? 0 : fe.getMaxEnergyStored();
    }

    @Override public boolean canUse(ItemStack stack, double amount) {
        IEnergyStorage fe = fe(stack);
        int need = unitsUp(amount);
        return fe != null && fe.canExtract() && fe.extractEnergy(need, true) >= need;
    }

    @Override public boolean use(ItemStack stack, double amount, EntityLivingBase entity) {
        if (!canUse(stack, amount)) return false;
        fe(stack).extractEnergy(unitsUp(amount), false);
        return true;
    }

    @Override public void chargeFromArmor(ItemStack stack, EntityLivingBase entity) {}

    @Override public String getToolTip(ItemStack stack) {
        return Util.toSiString(getCharge(stack), 3) + '/' + Util.toSiString(getMaxCharge(stack), 3) + " EU";
    }

    @Override public int getTier(ItemStack stack) { return 1; }
}
