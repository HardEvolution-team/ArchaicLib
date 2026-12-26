/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid;

import com.electrifiedded.archaiclib.modern.recipe.ModernRecipes.Processing;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandlerItem;
import net.minecraftforge.fluids.capability.IFluidTankProperties;
import net.minecraftforge.items.ItemHandlerHelper;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

/** Fluids into and out of items: by recipes, bottles, and everything with a fluid capability. */
public final class FluidItems {
    private FluidItems() {}
    private static final int BOTTLE = 250;
    private static final List<Supplier<List<Processing>>> EMPTYING = new ArrayList<>(), FILLING = new ArrayList<>();

    /** machine recipes with an item and one fluid */
    public static void recipes(Supplier<List<Processing>> emptying, Supplier<List<Processing>> filling) { EMPTYING.add(emptying); FILLING.add(filling); }

    public record Emptied(FluidStack fluid, ItemStack rest) {}

    @Nullable private static IFluidHandlerItem handler(ItemStack s) { return s.isEmpty() ? null : FluidUtil.getFluidHandler(ItemHandlerHelper.copyStackWithSize(s, 1)); }

    /** what one of these items gives; the stack stays as it is. null = nothing in it */
    @Nullable
    public static Emptied empty(ItemStack s) {
        if (s.isEmpty()) return null;
        for (Supplier<List<Processing>> l : EMPTYING) for (Processing p : l.get())
            if (p.takes(s) && !p.fluidResults.isEmpty()) return new Emptied(p.fluidResults.get(0).copy(), p.results.isEmpty() ? ItemStack.EMPTY : p.results.get(0).stack.copy());
        FluidStack f = PotionFluid.out(s);
        if (f != null) return new Emptied(f, new ItemStack(Items.GLASS_BOTTLE));
        IFluidHandlerItem h = handler(s);
        f = h == null ? null : h.drain(1000, true);
        return f == null || f.amount <= 0 ? null : new Emptied(f, h.getContainer());
    }

    /** with some fluid or other */
    public static boolean canFill(ItemStack s) {
        if (s.isEmpty()) return false;
        for (Supplier<List<Processing>> l : FILLING) for (Processing p : l.get()) if (p.takes(s)) return true;
        if (s.getItem() == Items.GLASS_BOTTLE) return true;
        IFluidHandlerItem h = handler(s);
        if (h != null) for (IFluidTankProperties p : h.getTankProperties()) if (p.canFill() && (p.getContents() == null || p.getContents().amount < p.getCapacity())) return true;
        return false;
    }

    @Nullable
    private static Processing recipe(ItemStack s, FluidStack f) {
        for (Supplier<List<Processing>> l : FILLING) for (Processing p : l.get()) if (p.takes(s) && !p.fluids.isEmpty() && p.fluids.get(0).isFluidEqual(f)) return p;
        return null;
    }
    private static boolean bottles(ItemStack s, FluidStack f) { return s.getItem() == Items.GLASS_BOTTLE && (f.getFluid() == FluidRegistry.WATER || PotionFluid.isIt(f)); }

    /** mB of this fluid that go into one of these items, whether there is as much or not; -1 = they do not go together */
    public static int needs(ItemStack s, @Nullable FluidStack f) {
        if (f == null || s.isEmpty()) return -1;
        Processing p = recipe(s, f);
        if (p != null) return p.fluids.get(0).amount;
        if (bottles(s, f)) return BOTTLE;
        IFluidHandlerItem h = handler(s);
        if (h == null) return -1;
        int n = h.fill(f.copy(), false);
        if (n <= 0) n = h.fill(new FluidStack(f, 1000), false);
        return n <= 0 ? -1 : n;
    }

    /** one item filled with {@link #needs} of the fluid; neither the stack nor the fluid is changed */
    public static ItemStack fill(ItemStack s, FluidStack f, Random r) {
        Processing p = recipe(s, f);
        if (p != null) { List<ItemStack> l = p.roll(s, r); return l.isEmpty() ? ItemStack.EMPTY : l.get(0); }
        if (bottles(s, f)) return PotionFluid.bottled(f);
        IFluidHandlerItem h = handler(s);
        if (h == null) return ItemStack.EMPTY;
        h.fill(new FluidStack(f, needs(s, f)), true);
        return h.getContainer();
    }

    private static void hand(EntityPlayer p, EnumHand hand, ItemStack got, FluidStack f, boolean filled) {
        if (!p.isCreative()) {
            ItemStack s = p.getHeldItem(hand);
            s.shrink(1);
            if (s.isEmpty()) p.setHeldItem(hand, got); else ItemHandlerHelper.giveItemToPlayer(p, got);
        }
        SoundEvent e = filled ? f.getFluid().getFillSound(f) : f.getFluid().getEmptySound(f);
        p.world.playSound(null, p.posX, p.posY + .5, p.posZ, e, SoundCategory.BLOCKS, .5f, 1);
    }

    /** the held item into a tank; server. @return the fluid that went in */
    @Nullable
    public static FluidStack pourFrom(EntityPlayer p, EnumHand hand, IFluidHandler to) {
        Emptied e = empty(p.getHeldItem(hand));
        if (e == null || to.fill(e.fluid.copy(), false) != e.fluid.amount) return null;
        to.fill(e.fluid.copy(), true);
        hand(p, hand, e.rest, e.fluid, false);
        return e.fluid;
    }

    /** out of a tank into the held item; server */
    @Nullable
    public static FluidStack drawInto(EntityPlayer p, EnumHand hand, IFluidHandler from) {
        ItemStack s = p.getHeldItem(hand);
        for (IFluidTankProperties t : from.getTankProperties()) {
            FluidStack f = t.getContents();
            int n = needs(s, f);
            if (n <= 0) continue;
            FluidStack want = new FluidStack(f, n), got = from.drain(want, false);
            if (got == null || got.amount < n) continue;
            ItemStack out = fill(s, want, p.world.rand);
            from.drain(want, true);
            hand(p, hand, out, want, true);
            return want;
        }
        return null;
    }
}
