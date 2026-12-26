/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.rail;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.*;
import net.minecraft.world.*;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** What stands beside a way and is met by trains: a station, a signal, an observer. */
public abstract class EdgePoint {
    private static final Map<String, Supplier<? extends EdgePoint>> KINDS = new LinkedHashMap<>();
    private static final Map<Class<?>, String> IDS = new HashMap<>();
    public static <T extends EdgePoint> void register(String id, Class<T> k, Supplier<T> s) { KINDS.put(id, s); IDS.put(k, id); }
    @Nullable static EdgePoint create(String id) { Supplier<? extends EdgePoint> s = KINDS.get(id); return s == null ? null : s.get(); }
    final String kind() { return IDS.get(getClass()); }

    public UUID id = UUID.randomUUID();
    protected Railways rails;
    public RailSpot[] edge = new RailSpot[2];
    /** along the way from the second node to the first */
    public double position;
    public double on(RailGraph.Edge e) { return primary(e.from) ? e.length() - position : position; }
    public boolean primary(RailGraph.Node n) { return edge[1].equals(n.spot); }
    public boolean passable(RailGraph.Node towards) { return true; }
    /** several tiles for one */
    public abstract boolean shared();
    public boolean besides(Class<? extends EdgePoint> o, boolean front) { return false; }
    public abstract void tileAdded(TileEntity t, boolean front);
    public abstract void tileGone(BlockPos p, boolean front);
    /** its rails are gone: the tiles look for them again and keep what they know */
    abstract void lost();
    protected final void lostAt(int dim, @Nullable BlockPos p) {
        World w = net.minecraftforge.common.DimensionManager.getWorld(dim);
        TileEntity t = w == null || p == null || !w.isBlockLoaded(p) ? null : w.getTileEntity(p);
        if (!(t instanceof RailTarget.Holder)) return;
        NBTTagCompound n = new NBTTagCompound();
        write(n);
        ((RailTarget.Holder) t).railTarget().lose(n);
    }
    public void removed(RailGraph g) {}
    protected void tick(RailGraph g, boolean before) {}
    protected void drop() { for (RailGraph g : rails.graphs.values()) if (g.remove(id) != null) return; }
    /** its settings without its place */
    protected void readKept(NBTTagCompound t) {}
    protected void read(NBTTagCompound t) { id = t.getUniqueId("Id"); position = t.getDouble("Position"); edge = new RailSpot[]{RailSpot.read(t.getCompoundTag("A")), RailSpot.read(t.getCompoundTag("B"))}; readKept(t); }
    protected void write(NBTTagCompound t) { t.setUniqueId("Id", id); t.setDouble("Position", position); t.setTag("A", edge[0].write()); t.setTag("B", edge[1].write()); }

    /** with one tile */
    public abstract static class Single extends EdgePoint {
        public int dim;
        @Nullable public BlockPos tile;
        @Override public boolean shared() { return false; }
        @Override public void tileAdded(TileEntity t, boolean front) { tile = t.getPos(); dim = t.getWorld().provider.getDimension(); }
        @Override public void tileGone(BlockPos p, boolean front) { drop(); }
        @Override void lost() { lostAt(dim, tile); }
        @Nullable public TileEntity tile() { World w = tile == null ? null : net.minecraftforge.common.DimensionManager.getWorld(dim); return w == null || !w.isBlockLoaded(tile) ? null : w.getTileEntity(tile); }
        @Override protected void read(NBTTagCompound t) { super.read(t); dim = t.getInteger("Dim"); tile = t.hasKey("Tile") ? BlockPos.fromLong(t.getLong("Tile")) : null; }
        @Override protected void write(NBTTagCompound t) { super.write(t); t.setInteger("Dim", dim); if (tile != null) t.setLong("Tile", tile.toLong()); }
    }
}
