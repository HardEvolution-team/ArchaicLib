/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe;

import com.electrifiedded.archaiclib.modern.fluid.WorldFluids;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Blocks;
import net.minecraft.init.SoundEvents;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fluids.capability.IFluidHandler;
import java.util.HashMap;
import java.util.Map;

/** A pipe that ends in the open: draws from the source block in front of it, or pours out. */
public final class OpenEnd extends PipeSource {
    /** a pipe has taken a fluid out of the world */
    public static java.util.function.BiConsumer<World, BlockPos> drew = (w, p) -> {};
    /** pouring pipes put source blocks into the world */
    public static boolean placesSources = true;

    /** what a poured fluid does to things in front of the pipe; server, each time something comes out */
    public interface Effect { void apply(World w, AxisAlignedBB area, FluidStack fluid); }
    public static final Map<String, Effect> EFFECTS = new HashMap<>();
    static {
        EFFECTS.put("water", (w, a, f) -> {
            if (w.getTotalWorldTime() % 5 != 0) return;
            for (Entity e : w.getEntitiesWithinAABB(Entity.class, a, Entity::isBurning)) e.extinguish();
            for (BlockPos p : BlockPos.getAllInBox(new BlockPos(a.minX + .5, a.minY + .5, a.minZ + .5), new BlockPos(a.maxX - .5, a.maxY - .5, a.maxZ - .5)))
                if (w.getBlockState(p).getBlock() == Blocks.FIRE) w.setBlockToAir(p);
        });
        EFFECTS.put("lava", (w, a, f) -> {
            if (w.getTotalWorldTime() % 5 == 0) for (Entity e : w.getEntitiesWithinAABB(Entity.class, a, e -> !e.isImmuneToFire())) e.setFire(3);
        });
        EFFECTS.put("milk", (w, a, f) -> {
            if (w.getTotalWorldTime() % 5 == 0) for (EntityLivingBase e : w.getEntitiesWithinAABB(EntityLivingBase.class, a)) e.clearActivePotions();
        });
    }

    private World world;
    private boolean pulling;
    private final Buffer buffer = new Buffer();

    OpenEnd(PipeFace f) { super(f); }
    private BlockPos out() { return face.next(); }

    @Override IFluidHandler handler(World w) { world = w; return buffer; }

    NBTTagCompound write() {
        NBTTagCompound t = buffer.writeToNBT(new NBTTagCompound());
        t.setBoolean("Pulling", pulling);
        return t;
    }
    OpenEnd read(NBTTagCompound t) {
        buffer.setFluid(FluidStack.loadFluidStackFromNBT(t));
        pulling = t.getBoolean("Pulling");
        return this;
    }

    private boolean pour(FluidStack f, boolean really) {
        BlockPos p = out();
        IBlockState s = world.getBlockState(p);
        if (!s.getBlock().isReplaceable(world, p)) return false;
        IBlockState b = WorldFluids.block(f.getFluid(), true);
        // without a block it just runs away
        if (b == null) return true;
        Fluid there = WorldFluids.of(s);
        if (there != null && there != f.getFluid()) { PipeReactions.spill(world, p, f.getFluid(), s); return false; }
        if (there != null && WorldFluids.isSource(world, p, s)) return false;
        if (!really || !placesSources) return true;
        if (world.provider.doesWaterVaporize() && f.getFluid().doesVaporize(f)) {
            world.playSound(null, p, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, .5f, 2.6f + (world.rand.nextFloat() - world.rand.nextFloat()) * .8f);
            return true;
        }
        world.setBlockState(p, b, 11);
        return true;
    }

    private final class Buffer extends FluidTank {
        Buffer() { super(1000); }

        private boolean off() { return world == null || !world.isBlockLoaded(out()); }

        @Override
        public int fill(FluidStack f, boolean really) {
            if (off() || f == null || f.amount <= 0 || !pour(f, false)) return 0;
            if (fluid != null && !fluid.isFluidEqual(f)) setFluid(null);
            pulling = false;
            boolean block = WorldFluids.block(f.getFluid(), true) != null;
            Effect e = EFFECTS.get(f.getFluid().getName());
            if (e != null && !block) { f = f.copy(); f.amount = 1; }
            int n = super.fill(f, really);
            if (!really) return n;
            if (e != null) {
                AxisAlignedBB a = new AxisAlignedBB(out()).expand(0, face.side() == EnumFacing.DOWN ? -2 : -1, 0);
                e.apply(world, a, f);
            }
            if (fluid != null && (fluid.amount >= 1000 || !block) && pour(fluid, true)) setFluid(null);
            return n;
        }

        @Override public FluidStack drain(FluidStack f, boolean really) { return f == null ? null : draw(f.amount, f, really); }
        @Override public FluidStack drain(int max, boolean really) { return draw(max, null, really); }

        private FluidStack draw(int n, FluidStack only, boolean really) {
            if (off() || n <= 0) return null;
            n = Math.min(n, 1000);
            pulling = true;
            if (fluid != null && fluid.amount > 0 && (only == null || fluid.isFluidEqual(only))) return super.drain(n, really);
            FluidStack in = WorldFluids.take(world, out(), false);
            if (in == null || only != null && !in.isFluidEqual(only)) return null;
            if (really) { in = WorldFluids.take(world, out(), true); if (in != null) drew.accept(world, face.next().offset(face.side().getOpposite())); }
            if (in == null) return null;
            int rest = in.amount - n;
            if (rest > 0) in.amount = n;
            if (really && rest > 0) setFluid(new FluidStack(in, rest));
            return in;
        }
    }
}
