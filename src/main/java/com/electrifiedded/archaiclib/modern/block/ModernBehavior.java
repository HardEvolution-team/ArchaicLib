package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.Random;

/**
 * The MCreator 1.20 block procedure slots as lambdas, so a port wires its procedures onto a generic block instead of
 * writing a subclass per block: {@code onTick} (= MCreator "OnTickUpdate": random tick if the spec has randomTicks,
 * scheduled every {@link #tickEvery} otherwise, like the original's scheduleTick in onPlace + tick), {@code onAdded},
 * {@code onCollide} (entityInside), {@code onUse} (use; return true = SUCCESS), {@code onNeighbor},
 * {@code onBroken} (destroyed by player), {@code onDisplay} (client random display tick), {@code power}.
 * Held by {@link ModernBlock}, {@link ModernFlower}, {@link ModernPane}; see {@code ModernBlock.behavior()}.
 */
public final class ModernBehavior {
    public interface Tick { void run(World w, BlockPos pos, IBlockState s, Random r); }
    public interface At { void run(World w, BlockPos pos, IBlockState s); }
    public interface Collide { void run(World w, BlockPos pos, IBlockState s, Entity e); }
    public interface Use { boolean run(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side); }
    public interface Broken { void run(World w, BlockPos pos, IBlockState s, @Nullable EntityPlayer p); }
    public interface Power { int get(IBlockState s); }

    public Tick tick, display;
    public At added, neighbor;
    public Collide collide;
    public Use use;
    public Broken broken;
    public Power power;
    /** scheduled tick delay (0 = none) */
    public int every;

    public ModernBehavior onTick(Tick t) { tick = t; return this; }
    public ModernBehavior tickEvery(int ticks) { every = ticks; return this; }
    public ModernBehavior onAdded(At a) { added = a; return this; }
    public ModernBehavior onNeighbor(At a) { neighbor = a; return this; }
    public ModernBehavior onCollide(Collide c) { collide = c; return this; }
    public ModernBehavior onUse(Use u) { use = u; return this; }
    public ModernBehavior onBroken(Broken b) { broken = b; return this; }
    public ModernBehavior onDisplay(Tick t) { display = t; return this; }
    public ModernBehavior power(Power p) { power = p; return this; }

    // ---- dispatch helpers called from the block classes ----

    public void added(Block b, World w, BlockPos pos, IBlockState s) {
        if (w.isRemote) return;
        if (every > 0) w.scheduleUpdate(pos, b, every);
        if (added != null) added.run(w, pos, s);
    }

    public void tick(Block b, World w, BlockPos pos, IBlockState s, Random r) {
        if (w.isRemote) return;
        if (tick != null) tick.run(w, pos, s, r);
        if (every > 0 && w.getBlockState(pos).getBlock() == b) w.scheduleUpdate(pos, b, every);
    }

    // ---- small state helpers used by procedures ----

    /** setBlock keeping the same-named properties (MCreator's "replace block keeping state") */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static IBlockState copyProps(IBlockState from, IBlockState to) {
        for (IProperty p : from.getPropertyKeys()) {
            for (IProperty q : to.getPropertyKeys()) {
                if (q.getName().equals(p.getName()) && q.getAllowedValues().contains(from.getValue(p))) {
                    to = to.withProperty(q, from.getValue(p));
                }
            }
        }
        return to;
    }

    @Nullable
    public static IProperty<?> prop(IBlockState s, String name) {
        for (IProperty<?> p : s.getPropertyKeys()) if (p.getName().equals(name)) return p;
        return null;
    }

    /** integer/boolean property value by name, -1 / 0 when absent */
    public static int getInt(IBlockState s, String name) {
        IProperty<?> p = prop(s, name);
        if (p == null) return -1;
        Object v = s.getValue(p);
        return v instanceof Integer ? (Integer) v : v instanceof Boolean ? ((Boolean) v ? 1 : 0) : -1;
    }

    public static boolean getBool(IBlockState s, String name) { return getInt(s, name) == 1; }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static IBlockState with(IBlockState s, String name, Comparable v) {
        IProperty p = prop(s, name);
        return p != null && p.getAllowedValues().contains(v) ? s.withProperty(p, v) : s;
    }

    /** MCreator getDirectionFromBlockState: facing, else axis positive, else NORTH */
    public static EnumFacing direction(IBlockState s) {
        for (IProperty<?> p : s.getPropertyKeys()) {
            Object v = s.getValue(p);
            if (p.getName().equals("facing") && v instanceof EnumFacing) return (EnumFacing) v;
        }
        for (IProperty<?> p : s.getPropertyKeys()) {
            Object v = s.getValue(p);
            if (v instanceof EnumFacing.Axis) return EnumFacing.getFacingFromAxis(EnumFacing.AxisDirection.POSITIVE, (EnumFacing.Axis) v);
        }
        return EnumFacing.NORTH;
    }
}
