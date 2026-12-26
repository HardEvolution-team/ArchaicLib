/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.value;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;

import java.util.*;

/** Copies what is set in the {@link IValueBox}es of a tile to another one with boxes of the same titles. */
public final class ValueCopy {
    private ValueCopy() {}
    /** Implemented by a tile with settings besides its boxes. */
    public interface Extra {
        void copySettings(NBTTagCompound to);
        /** @param simulate only look whether it could. @return whether there is something for it */
        boolean pasteSettings(EntityPlayer p, NBTTagCompound from, boolean simulate);
    }

    private static Collection<IValueBox> boxes(TileEntity t, EnumFacing side) {
        Set<IValueBox> l = Collections.newSetFromMap(new IdentityHashMap<>());
        List<IValueBox> r = new ArrayList<>();
        if (!(t instanceof IValueHost)) return r;
        List<EnumFacing> sides = new ArrayList<>(Arrays.asList(EnumFacing.VALUES));
        sides.remove(side);
        sides.add(0, side);
        for (EnumFacing f : sides) for (IValueBox b : ((IValueHost) t).valuesOn(f)) if (l.add(b)) r.add(b);
        return r;
    }

    /** empty = nothing to copy */
    public static NBTTagCompound copy(TileEntity t, EnumFacing side) {
        NBTTagCompound r = new NBTTagCompound();
        for (IValueBox b : boxes(t, side)) {
            NBTTagCompound c = b.valueCopy();
            if (c != null && !r.hasKey(b.valueKey())) r.setTag(b.valueKey(), c);
        }
        if (t instanceof Extra) { NBTTagCompound c = new NBTTagCompound(); ((Extra) t).copySettings(c); if (!c.isEmpty()) r.setTag("Extra", c); }
        return r;
    }
    /** @return whether something was, or with {@code simulate} would be, set */
    public static boolean paste(EntityPlayer p, TileEntity t, EnumFacing side, NBTTagCompound from, boolean simulate) {
        boolean any = false;
        Set<String> done = new HashSet<>();
        for (IValueBox b : boxes(t, side)) if (from.hasKey(b.valueKey(), 10) && done.add(b.valueKey())) any |= b.valuePaste(p, from.getCompoundTag(b.valueKey()), simulate);
        if (t instanceof Extra && from.hasKey("Extra", 10)) any |= ((Extra) t).pasteSettings(p, from.getCompoundTag("Extra"), simulate);
        return any;
    }
}
