/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.display;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.*;
import net.minecraft.util.math.*;
import net.minecraft.util.text.*;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Predicate;

/** What can show the text of a {@link DisplaySource}. */
public abstract class DisplayTarget {
    private static final String KEY = "DisplayLink";
    private static final Map<Predicate<TileEntity>, DisplayTarget> ALL = new LinkedHashMap<>();
    public static synchronized void add(Predicate<TileEntity> of, DisplayTarget t) { ALL.put(of, t); }
    static { add(t -> t instanceof TileEntitySign, new Sign()); }

    @Nullable
    public static DisplayTarget at(World w, BlockPos p) {
        TileEntity t = w.isBlockLoaded(p) ? w.getTileEntity(p) : null;
        if (t != null) for (Map.Entry<Predicate<TileEntity>, DisplayTarget> e : ALL.entrySet()) if (e.getKey().test(t)) return e.getValue();
        return null;
    }

    /** @param text lines of parts */
    public abstract void accept(int line, List<List<ITextComponent>> text, Readout r, DisplaySource from);
    public abstract int rows(Readout r);
    public abstract int columns(Readout r);
    public boolean flaps() { return false; }
    /** key and arguments of the name of a line; the client translates it */
    public String lineKey() { return rowsAreOne() ? "display_target.single_line" : "display_target.line"; }
    protected boolean rowsAreOne() { return false; }
    /** what is marked while a link is bound to it */
    public AxisAlignedBB bounds(World w, BlockPos p) { return w.getBlockState(p).getBoundingBox(w, p).offset(p); }

    public static ITextComponent join(List<ITextComponent> l) { ITextComponent c = new TextComponentString(""); for (ITextComponent x : l) c.appendSibling(x); return c; }

    // ---- two links on one target ----

    protected static void reserve(int line, TileEntity target, Readout r) {
        if (line == 0) return;
        NBTTagCompound t = target.getTileData().getCompoundTag(KEY);
        t.setLong("Line" + line, r.readoutPos().toLong());
        target.getTileData().setTag(KEY, t);
    }
    protected boolean reserved(int line, TileEntity target, Readout r) {
        NBTTagCompound t = target.getTileData().getCompoundTag(KEY);
        if (!t.hasKey("Line" + line)) return false;
        BlockPos p = BlockPos.fromLong(t.getLong("Line" + line));
        if (p.equals(r.readoutPos())) return false;
        TileEntity o = r.readoutWorld().isBlockLoaded(p) ? r.readoutWorld().getTileEntity(p) : null;
        if (o instanceof Readout && ((Readout) o).targetSpot().equals(r.targetSpot())) return true;
        t.removeTag("Line" + line);
        return false;
    }

    private static final class Sign extends DisplayTarget {
        @Override
        public void accept(int line, List<List<ITextComponent>> text, Readout r, DisplaySource from) {
            TileEntity t = r.target();
            if (!(t instanceof TileEntitySign)) return;
            TileEntitySign s = (TileEntitySign) t;
            for (int i = 0; i < text.size() && i + line < 4; i++) {
                if (i == 0) reserve(i + line, s, r);
                else if (reserved(i + line, s, r)) break;
                s.signText[i + line] = join(text.get(i));
            }
            s.markDirty();
            r.readoutWorld().notifyBlockUpdate(s.getPos(), s.getBlockType().getDefaultState(), r.readoutWorld().getBlockState(s.getPos()), 2);
        }
        @Override public int rows(Readout r) { return 4; }
        @Override public int columns(Readout r) { return 15; }
    }
}
