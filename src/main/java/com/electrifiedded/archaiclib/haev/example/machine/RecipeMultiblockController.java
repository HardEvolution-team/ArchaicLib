package com.electrifiedded.archaiclib.haev.example.machine;

import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockControllerBase;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;

/**
 * Abstract {@link MultiblockControllerBase} that runs {@link MultiblockRecipe}s from a
 * {@link MultiblockRecipeMap} using the controller's aggregated hatch I/O and IC2 energy.
 *
 * <p>Process (GregTech-style): when idle, find a recipe whose inputs are present and
 * <b>consume those inputs immediately</b> ("сначала ресурсы, потом крафт"). Then each server
 * tick drain {@code euPerTick} from the energy input hatches; progress only advances on ticks
 * where the full EU was available (so it visibly stalls with no power rather than voiding).
 * On completion, insert the outputs — if the output buffer is full it holds at 100% and keeps
 * retrying until they fit (inputs are already spent, so nothing is lost or duplicated).
 */
public abstract class RecipeMultiblockController extends MultiblockControllerBase {

    private int progress;                 // ticks accumulated into the current recipe
    private int currentIndex = -1;        // index into the recipe map; >=0 means a craft is running (inputs already consumed)
    private transient MultiblockRecipe current; // resolved lazily from currentIndex

    /** The recipe map this controller processes. */
    public abstract MultiblockRecipeMap getRecipeMap();

    // ------------------------------------------------------------------
    // Tick
    // ------------------------------------------------------------------

    @Override
    public void update() {
        super.update();
        if (world == null || world.isRemote || !isFormed()) return;

        IItemHandler items = getCombinedItemHandler();
        IFluidHandler fluids = getCombinedFluidHandler();

        // Resume a craft that is already running (inputs consumed) — restored from NBT or ongoing.
        if (current == null && currentIndex >= 0) {
            current = getRecipeMap().getByIndex(currentIndex);
            if (current == null) { resetProgress(); return; }
        }

        // Idle: look for a recipe and CONSUME its inputs up front to start a craft.
        if (current == null) {
            MultiblockRecipe found = getRecipeMap().findRecipe(items, fluids);
            if (found == null) return;
            if (!consumeInputs(found, items, fluids)) return; // race: inputs vanished
            current = found;
            currentIndex = getRecipeMap().indexOf(found);
            progress = 0;
            markDirty();
            return;
        }

        // Running: needs power to advance (inputs already spent).
        int need = current.getEuPerTick();
        if (need > 0 && drainEnergyInputs(need) < need - 1e-6) {
            markDirty();
            return; // hold: not enough EU this tick
        }

        if (++progress >= current.getDurationTicks()) {
            if (outputRecipe(current, items, fluids)) {
                resetProgress();
            } else {
                progress = current.getDurationTicks(); // outputs full: hold at 100%, retry next tick
            }
        }
        markDirty();
    }

    private void resetProgress() {
        progress = 0;
        currentIndex = -1;
        current = null;
    }

    // ------------------------------------------------------------------
    // Input consumption (at start) and output insertion (at end)
    // ------------------------------------------------------------------

    /** Simulate-then-commit: only consume if EVERY input is fully available. */
    private boolean consumeInputs(MultiblockRecipe r, @Nullable IItemHandler items, @Nullable IFluidHandler fluids) {
        if (!r.matches(items, fluids)) return false;
        for (ItemStack in : r.getItemInputs()) extractExact(items, in);
        for (FluidStack in : r.getFluidInputs()) {
            if (fluids != null) fluids.drain(in.copy(), true);
        }
        return true;
    }

    /** Insert outputs if they all fit (simulate first); return false to hold if not. */
    private boolean outputRecipe(MultiblockRecipe r, @Nullable IItemHandler items, @Nullable IFluidHandler fluids) {
        if (!r.getItemOutputs().isEmpty()) {
            if (items == null) return false;
            for (ItemStack out : r.getItemOutputs()) {
                if (!ItemHandlerHelper.insertItemStacked(items, out.copy(), true).isEmpty()) return false;
            }
        }
        if (!r.getFluidOutputs().isEmpty()) {
            if (fluids == null) return false;
            for (FluidStack out : r.getFluidOutputs()) {
                if (fluids.fill(out.copy(), false) < out.amount) return false;
            }
        }
        for (ItemStack out : r.getItemOutputs()) ItemHandlerHelper.insertItemStacked(items, out.copy(), false);
        for (FluidStack out : r.getFluidOutputs()) fluids.fill(out.copy(), true);
        return true;
    }

    /** Remove exactly {@code req.getCount()} matching items across all slots. */
    private static void extractExact(IItemHandler handler, ItemStack req) {
        int remaining = req.getCount();
        for (int i = 0; i < handler.getSlots() && remaining > 0; i++) {
            ItemStack in = handler.getStackInSlot(i);
            if (in.isEmpty() || !MultiblockRecipe.stacksEqual(in, req)) continue;
            ItemStack taken = handler.extractItem(i, remaining, false);
            remaining -= taken.getCount();
        }
    }

    // ------------------------------------------------------------------
    // Status / rendering helpers
    // ------------------------------------------------------------------

    /** Progress scaled to {@code scale} (e.g. for an arrow of width N px). 0 when idle. */
    public int getProgressScaled(int scale) {
        if (current == null || current.getDurationTicks() <= 0) return 0;
        return progress * scale / current.getDurationTicks();
    }

    public boolean isWorking() { return current != null; }

    /** Raw progress ticks (for GUI sync). */
    public int getProgress() { return progress; }
    public void setProgressForClient(int p) { this.progress = p; }

    /** Duration of the running recipe, or 0 when idle (for GUI sync). */
    public int getCurrentDuration() { return current == null ? 0 : current.getDurationTicks(); }
    public void setCurrentDurationForClient(int d) {
        this.clientDuration = d;
    }
    private transient int clientDuration;
    /** Duration usable client-side (synced), falling back to the running recipe server-side. */
    public int getDurationForDisplay() {
        return current != null ? current.getDurationTicks() : clientDuration;
    }

    // ------------------------------------------------------------------
    // NBT
    // ------------------------------------------------------------------

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound c) {
        super.writeToNBT(c);
        c.setInteger("mbProgress", progress);
        c.setInteger("mbRecipeIndex", currentIndex);
        return c;
    }

    @Override
    public void readFromNBT(NBTTagCompound c) {
        super.readFromNBT(c);
        progress = c.getInteger("mbProgress");
        currentIndex = c.hasKey("mbRecipeIndex") ? c.getInteger("mbRecipeIndex") : -1;
        current = null; // re-resolved from currentIndex on the next tick (map exists by then)
    }
}
