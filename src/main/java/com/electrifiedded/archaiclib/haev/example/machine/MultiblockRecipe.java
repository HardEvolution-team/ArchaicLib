package com.electrifiedded.archaiclib.haev.example.machine;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;
import net.minecraftforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable description of one recipe processed by a {@link RecipeMultiblockController}:
 * item inputs/outputs, optional fluid inputs/outputs, the EU/tick draw and the duration in
 * ticks. Fully immutable after construction; safe to share across threads.
 *
 * <p>{@link #matches(IItemHandler, IFluidHandler)} tests only <em>availability</em> — that the
 * combined hatches currently hold at least the required inputs. Actual consumption/insertion is
 * done by the controller with simulate-then-commit against the same handlers.
 */
public final class MultiblockRecipe {

    private final List<ItemStack> itemInputs;
    private final List<ItemStack> itemOutputs;
    private final List<FluidStack> fluidInputs;
    private final List<FluidStack> fluidOutputs;
    private final int euPerTick;
    private final int durationTicks;

    public MultiblockRecipe(List<ItemStack> itemInputs, List<ItemStack> itemOutputs,
                            @Nullable List<FluidStack> fluidInputs, @Nullable List<FluidStack> fluidOutputs,
                            int euPerTick, int durationTicks) {
        this.itemInputs = copyItems(itemInputs);
        this.itemOutputs = copyItems(itemOutputs);
        this.fluidInputs = copyFluids(fluidInputs);
        this.fluidOutputs = copyFluids(fluidOutputs);
        this.euPerTick = euPerTick;
        this.durationTicks = Math.max(1, durationTicks);
    }

    /** Item-only convenience constructor. */
    public MultiblockRecipe(List<ItemStack> itemInputs, List<ItemStack> itemOutputs,
                            int euPerTick, int durationTicks) {
        this(itemInputs, itemOutputs, null, null, euPerTick, durationTicks);
    }

    private static List<ItemStack> copyItems(@Nullable List<ItemStack> in) {
        if (in == null || in.isEmpty()) return Collections.emptyList();
        List<ItemStack> out = new ArrayList<>(in.size());
        for (ItemStack s : in) if (s != null && !s.isEmpty()) out.add(s.copy());
        return Collections.unmodifiableList(out);
    }

    private static List<FluidStack> copyFluids(@Nullable List<FluidStack> in) {
        if (in == null || in.isEmpty()) return Collections.emptyList();
        List<FluidStack> out = new ArrayList<>(in.size());
        for (FluidStack f : in) if (f != null && f.amount > 0) out.add(f.copy());
        return Collections.unmodifiableList(out);
    }

    public List<ItemStack> getItemInputs()   { return itemInputs; }
    public List<ItemStack> getItemOutputs()  { return itemOutputs; }
    public List<FluidStack> getFluidInputs() { return fluidInputs; }
    public List<FluidStack> getFluidOutputs(){ return fluidOutputs; }
    public int getEuPerTick()    { return euPerTick; }
    public int getDurationTicks(){ return durationTicks; }

    // ------------------------------------------------------------------
    // Matching (availability check only)
    // ------------------------------------------------------------------

    /**
     * True when {@code items} (nullable) holds at least every item input and {@code fluids}
     * (nullable) holds at least every fluid input. A recipe with fluid inputs cannot match a
     * null fluid handler; likewise for items.
     */
    public boolean matches(@Nullable IItemHandler items, @Nullable IFluidHandler fluids) {
        if (!itemInputs.isEmpty()) {
            if (items == null) return false;
            for (ItemStack req : itemInputs) {
                if (countAvailable(items, req) < req.getCount()) return false;
            }
        }
        if (!fluidInputs.isEmpty()) {
            if (fluids == null) return false;
            for (FluidStack req : fluidInputs) {
                if (fluidAvailable(fluids, req) < req.amount) return false;
            }
        }
        return true;
    }

    /** Total count of items in {@code handler} matching {@code req} (item + meta + NBT). */
    static int countAvailable(IItemHandler handler, ItemStack req) {
        int total = 0;
        for (int i = 0; i < handler.getSlots(); i++) {
            ItemStack in = handler.getStackInSlot(i);
            if (!in.isEmpty() && stacksEqual(in, req)) total += in.getCount();
        }
        return total;
    }

    /** Total amount of {@code req}'s fluid available across all tanks of {@code handler}. */
    static int fluidAvailable(IFluidHandler handler, FluidStack req) {
        int total = 0;
        IFluidTankProperties[] props = handler.getTankProperties();
        if (props == null) return 0;
        for (IFluidTankProperties p : props) {
            FluidStack in = p.getContents();
            if (in != null && in.isFluidEqual(req)) total += in.amount;
        }
        return total;
    }

    /** Item + metadata + NBT equality, ignoring count. */
    static boolean stacksEqual(ItemStack a, ItemStack b) {
        return ItemStack.areItemsEqual(a, b) && ItemStack.areItemStackTagsEqual(a, b);
    }
}
