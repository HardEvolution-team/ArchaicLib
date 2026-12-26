/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.value;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.*;
import net.minecraft.util.text.translation.I18n;

import javax.annotation.Nullable;
import java.util.function.*;

/** One of a few named things, each with an icon. */
public class ChoiceBox implements IValueBox {
    private final String title, prefix;
    private final String[] names;
    private final int icon;
    private final Function<EnumFacing, Vec3d> spot;
    private final IntConsumer changed;
    private int value;

    /** @param prefix the name of each choice is at {@code prefix + name}; {@code icon} = of the first one, the others follow; {@code changed} = server */
    public ChoiceBox(String title, String prefix, String[] names, int icon, Function<EnumFacing, Vec3d> spot, IntConsumer changed) {
        this.title = title; this.prefix = prefix; this.names = names; this.icon = icon; this.spot = spot; this.changed = changed;
    }
    public int value() { return value; }
    public void set(int v) { value = MathHelper.clamp(v, 0, names.length - 1); }

    @Override public String valueTitle() { return title; }
    @Override public int valueColumns() { return names.length - 1; }
    @Override public int valueMilestone() { return 1; }
    @SuppressWarnings("deprecation") @Override public String[] valueRows() { return new String[]{I18n.translateToLocal(title)}; }
    @Override public int valueRow() { return 0; }
    @Override public int valueColumn() { return value; }
    @Override public void applyValue(int row, int column) { set(column); changed.accept(value); }
    @SuppressWarnings("deprecation") @Override public String valueText(int row, int column) { return I18n.translateToLocal(prefix + names[column]); }
    @Override public String valueShort() { return ""; }
    @Override public int valueIcon() { return icon + value; }
    @Nullable @Override public Vec3d valueSpot(EnumFacing side) { return spot.apply(side); }
}
