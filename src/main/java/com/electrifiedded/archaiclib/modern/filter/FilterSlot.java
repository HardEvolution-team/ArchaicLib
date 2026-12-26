/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.filter;

import com.electrifiedded.archaiclib.modern.value.IValueBox;
import com.electrifiedded.archaiclib.modern.wrench.WrenchItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.inventory.InventoryHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.util.text.translation.I18n;
import net.minecraft.world.World;
import net.minecraftforge.fluids.*;
import net.minecraftforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.function.*;

/**
 * A place on a tile for an item that says what may pass, with an amount if wanted. A tap with an item sets it, an empty
 * hand clears it, holding "use" opens the amount. The tile returns it from {@code valueOn}, saves it with {@link #write}
 * and {@link #read} and calls {@link #drop} when it is broken. A plain item stays with the player, only an
 * {@link ItemFilter} really goes in.
 */
public class FilterSlot implements IValueBox {
    /** keys of the texts are at this prefix */
    public static String prefix = "create.logistics.";

    private final TileEntity tile;
    private final Function<EnumFacing, Vec3d> spot;
    private final Runnable changed;
    private BooleanSupplier counts = () -> false;
    private String title = "filter";
    private float tilt;

    private ItemStack stack = ItemStack.EMPTY;
    private Predicate<ItemStack> test = s -> true;
    private int amount = 64;
    private boolean exactly;

    /** @param spot null where the field is not; {@code changed} = server, after every change */
    public FilterSlot(TileEntity tile, Function<EnumFacing, Vec3d> spot, Runnable changed) { this.tile = tile; this.spot = spot; this.changed = changed; }
    /** with an amount, while {@code when} is true */
    public FilterSlot counted(BooleanSupplier when) { counts = when; return this; }
    public FilterSlot titled(String key) { title = key; return this; }
    public FilterSlot tilted(float degrees) { tilt = degrees; return this; }

    public boolean isEmpty() { return stack.isEmpty(); }
    public ItemStack stack() { return stack; }
    public boolean test(ItemStack s) { return test.test(s); }
    /** by the fluid in the item */
    public boolean test(FluidStack f) {
        if (stack.isEmpty()) return true;
        FluidStack in = FluidUtil.getFluidContained(stack);
        return in != null && f != null && in.getFluid() == f.getFluid();
    }
    private int most() { return stack.isEmpty() ? 64 : stack.getItem() instanceof ItemFilter ? 64 : stack.getMaxStackSize(); }
    public int amount() { return counts.getAsBoolean() ? Math.min(amount, most()) : 64; }
    public boolean exactly() { return counts.getAsBoolean() && exactly; }

    private void put(ItemStack s) { stack = s; test = ItemFilter.compile(s); }

    // ---- by hand ----

    @Override public boolean valueTakes(ItemStack held) { return !(held.getItem() instanceof WrenchItem); }

    @Override
    public void valueTapped(EntityPlayer p, EnumHand hand) {
        ItemStack held = p.getHeldItem(hand);
        if (!valueTakes(held)) return;
        ItemStack in = held.isEmpty() ? ItemStack.EMPTY : ItemHandlerHelper.copyStackWithSize(held, 1);
        if (ItemStack.areItemStacksEqual(in, stack)) return;
        ItemStack old = stack;
        put(in);
        if (!p.isCreative()) {
            if (in.getItem() instanceof ItemFilter) held.shrink(1);
            if (old.getItem() instanceof ItemFilter) ItemHandlerHelper.giveItemToPlayer(p, old.copy());
        }
        World w = tile.getWorld();
        w.playSound(null, tile.getPos(), SoundEvents.ENTITY_ITEMFRAME_ADD_ITEM, SoundCategory.BLOCKS, .25f, .1f);
        changed.run();
    }

    public void drop() {
        BlockPos o = tile.getPos();
        if (stack.getItem() instanceof ItemFilter) InventoryHelper.spawnItemStack(tile.getWorld(), o.getX(), o.getY(), o.getZ(), stack);
        put(ItemStack.EMPTY);
    }

    // ---- copied ----

    @Override public String valueKey() { return "Filtering"; }
    @Override public NBTTagCompound valueCopy() { return write(); }
    /** a filter item is taken from the player, or is needed at least */
    @Override
    public boolean valuePaste(EntityPlayer p, NBTTagCompound t, boolean simulate) {
        if (simulate) return true;
        ItemStack in = t.hasKey("Filter") ? new ItemStack(t.getCompoundTag("Filter")) : ItemStack.EMPTY;
        if (!ItemStack.areItemStacksEqual(in, stack) && !p.isCreative()) {
            if (in.getItem() instanceof ItemFilter) {
                int at = -1;
                for (int i = 0; i < p.inventory.mainInventory.size() && at < 0; i++) if (p.inventory.mainInventory.get(i).getItem() == in.getItem()) at = i;
                if (at < 0) {
                    p.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(prefix + "filter.requires_item_in_inventory", in.getTextComponent()), true);
                    return false;
                }
                p.inventory.decrStackSize(at, 1);
            }
            if (stack.getItem() instanceof ItemFilter) ItemHandlerHelper.giveItemToPlayer(p, stack.copy());
        }
        read(t);
        changed.run();
        return true;
    }

    // ---- the field ----

    @SuppressWarnings("deprecation") private static String tr(String k) { return I18n.translateToLocal(prefix + k); }

    @Override public String valueTitle() { return prefix + (counts.getAsBoolean() && !stack.isEmpty() ? "filter.extracted_amount" : title); }
    @Nullable @Override public String valueHint() { return prefix + (stack.isEmpty() ? "filter.click_to_set" : counts.getAsBoolean() ? "filter.hold_to_set_amount" : "filter.click_to_replace"); }
    @Override public boolean valueSlides() { return counts.getAsBoolean(); }
    @Override public int valueColumns() { return most(); }
    @Override public int valueMilestone() { return 16; }
    @Override public String[] valueRows() { return new String[]{tr("filter.up_to"), tr("filter.exactly")}; }
    @Override public int valueRow() { return exactly ? 1 : 0; }
    @Override public int valueColumn() { return Math.min(amount, most()); }
    @Override public void applyValue(int row, int column) { exactly = row == 1; amount = Math.max(1, column); changed.run(); }
    @Override public String valueText(int row, int column) { return row == 0 && column >= most() ? tr("filter.any_amount_short") : String.valueOf(Math.max(1, column)); }
    @Override public String valueShort() { return !counts.getAsBoolean() ? "" : !exactly && valueColumn() >= most() ? "*" : (exactly ? "=" : "\u2264") + valueColumn(); }
    @Override public ItemStack valueItem() { return stack; }
    @Nullable @Override public Vec3d valueSpot(EnumFacing side) { return spot.apply(side); }
    @Override public float valueTilt(EnumFacing side) { return tilt; }

    // ---- saving ----

    public NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        if (!stack.isEmpty()) t.setTag("Filter", stack.writeToNBT(new NBTTagCompound()));
        t.setInteger("FilterAmount", amount);
        t.setBoolean("UpTo", !exactly);
        return t;
    }
    public void read(NBTTagCompound t) {
        put(t.hasKey("Filter") ? new ItemStack(t.getCompoundTag("Filter")) : ItemStack.EMPTY);
        amount = t.hasKey("FilterAmount") ? MathHelper.clamp(t.getInteger("FilterAmount"), 1, 64) : 64;
        exactly = t.hasKey("UpTo") && !t.getBoolean("UpTo");
    }
}
