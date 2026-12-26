/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.value;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.Vec3d;

import javax.annotation.Nullable;

/**
 * A tile with a number (or a list of choices) that players set in the world: a small field on some sides of the block;
 * holding "use" on it opens a slider. {@link ValueBoxes} does input, checks and network. Method names must not equal
 * vanilla ones (reobfuscation).
 */
public interface IValueBox extends IValueHost {
    @Override default IValueBox valueOn(EnumFacing side) { return this; }
    /** translation key of the heading */
    String valueTitle();
    /** last column of the slider */
    int valueColumns();
    default int valueMilestone() { return 32; }
    /** one label for each row */
    String[] valueRows();
    int valueRow();
    int valueColumn();
    /** server: row and column are already within the limits */
    void applyValue(int row, int column);
    /** text of the slider's cursor */
    String valueText(int row, int column);
    /** text of the field in the world */
    String valueShort();
    /** centre of the field in the block (0..1); null = this side has none */
    @Nullable Vec3d valueSpot(EnumFacing side);
    /** how far from the centre a hit still counts */
    default double valueReach() { return .25; }
    /** degrees the field leans back */
    default float valueTilt(EnumFacing side) { return 0; }
    /** false: holding "use" does the same as a tap */
    default boolean valueSlides() { return true; }
    /** false: "use" with this item goes to the block as usual */
    default boolean valueTakes(net.minecraft.item.ItemStack held) { return true; }
    /** shown in the field; the tile's renderer has to call {@code ValueBoxClient.drawItems} */
    default net.minecraft.item.ItemStack valueItem() { return net.minecraft.item.ItemStack.EMPTY; }
    /** place in the sheet of icons (column + row * 16) shown instead of the text; -1 = none */
    default int valueIcon() { return -1; }
    /** key of the second line of the hint; null = "hold to edit" */
    @Nullable default String valueHint() { return null; }
    /** equal keys can be copied to each other */
    default String valueKey() { return valueTitle(); }
    /** what is set; null = cannot be copied */
    @Nullable default net.minecraft.nbt.NBTTagCompound valueCopy() {
        if (!valueSlides()) return null;
        net.minecraft.nbt.NBTTagCompound t = new net.minecraft.nbt.NBTTagCompound();
        t.setInteger("Row", valueRow());
        t.setInteger("Column", valueColumn());
        return t;
    }
    /** @return whether it fits */
    default boolean valuePaste(net.minecraft.entity.player.EntityPlayer p, net.minecraft.nbt.NBTTagCompound t, boolean simulate) {
        int r = t.getInteger("Row"), c = t.getInteger("Column");
        if (!valueSlides() || r < 0 || c < 0 || r >= valueRows().length || c > valueColumns()) return false;
        if (!simulate) applyValue(r, c);
        return true;
    }
    /** server: "use" on the field without holding it */
    default void valueTapped(net.minecraft.entity.player.EntityPlayer p, net.minecraft.util.EnumHand hand) {}
}
