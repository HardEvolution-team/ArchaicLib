/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.fluids.FluidStack;
import javax.annotation.Nullable;
import java.util.function.Predicate;

/** One open side of a pipe: the pressure on it, what flows there and which way. */
public final class PipeSide {
    public final EnumFacing side;
    /** pressure inwards and outwards */
    float in, out;
    @Nullable PipeSource source, before;
    @Nullable Flow flow;
    @Nullable PipeNetwork network;
    private boolean splash;

    PipeSide(EnumFacing d) { side = d; }

    public static final class Flow {
        public FluidStack fluid;
        public boolean inbound, complete;
        float progress, progressBefore;
        Flow(boolean in, FluidStack f) { inbound = in; fluid = f; }
        /** how far the head of the stream has come, 0..1 */
        public float progress(float partial) { return progressBefore + (progress - progressBefore) * partial; }
    }

    float pressure(boolean inbound) { return inbound ? in : out; }
    /** more than 0: outwards */
    float balance() { return out - in; }
    boolean pressed() { return in != 0 || out != 0; }
    boolean isOpenEnd() { return source instanceof OpenEnd; }

    @Nullable FluidStack brings() { return flow != null && flow.inbound && flow.complete ? flow.fluid : null; }
    @Nullable FluidStack givesOut() { return flow != null && !flow.inbound && flow.complete ? flow.fluid : null; }

    void wipe() {
        in = out = 0;
        if (source != null) before = source;
        source = null;
        resetNetwork();
    }
    void resetNetwork() { if (network != null) network.reset(); }

    boolean flip() {
        if (flow == null || balance() == 0 || in != 0 && out != 0 || balance() < 0 == flow.inbound) return false;
        flow.inbound = !flow.inbound;
        if (!flow.complete) flow = null;
        return true;
    }

    boolean findSource(World w, BlockPos pos) {
        if (source != null) return true;
        BlockPos p = pos.offset(side);
        if (!w.isBlockLoaded(p)) return false;
        PipeFace f = new PipeFace(pos, side);
        if (PipeGraph.isOpenEnd(w, pos, side)) source = before instanceof OpenEnd ? before : new OpenEnd(f);
        else if (PipeGraph.handler(w, p, side.getOpposite()) != null) source = new PipeSource.Tank(f);
        else source = PipeGraph.at(w, p) == null ? new PipeSource.Wall(f) : new PipeSource.Pipe(f);
        return true;
    }

    private boolean begin(boolean inbound, @Nullable FluidStack f) {
        if (f == null) return false;
        flow = new Flow(inbound, f.copy());
        return true;
    }

    /** @param inside what the pipe holds, as far as it did not come from here; @return whether the clients must know */
    boolean run(World w, BlockPos pos, @Nullable FluidStack inside, Predicate<FluidStack> lets) {
        PipeNetwork kept = network;
        network = null;
        if (!findSource(w, pos)) return false;
        if (flow == null) {
            if (!pressed()) return false;
            boolean first = balance() < 0;
            for (int i = 0; i < 2; i++) {
                boolean inbound = first == (i == 0);
                if (pressure(inbound) != 0 && begin(inbound, inbound ? source.offers(w, lets) : inside)) return true;
            }
            return false;
        }
        FluidStack f = flow.inbound ? source.offers(w, lets) : inside;
        if (!pressed() || f == null || !f.isFluidEqual(flow.fluid)) { flow = null; return true; }
        if (flow.inbound != balance() < 0) {
            boolean inbound = !flow.inbound;
            if (inbound || inside != null) {
                PipeGraph.resetNetworks(w, pos, side);
                begin(inbound, inbound ? source.offers(w, lets) : inside);
                return true;
            }
        }
        if (!source.ends() || !flow.inbound) return false;
        network = kept != null ? kept : new PipeNetwork(w, new PipeFace(pos, side));
        network.tick(source);
        return false;
    }

    void advance(World w, BlockPos pos) {
        if (flow == null) return;
        if (w.isRemote) {
            findSource(w, pos);
            com.electrifiedded.archaiclib.modern.fluid.pipe.client.PipeFx.tick(w, pos, side, flow, isOpenEnd(), splash);
            splash = false;
        }
        flow.progressBefore = flow.progress;
        flow.progress = Math.min(1, flow.progress + 1 / 32f + MathHelper.clamp(pressure(flow.inbound) / 128, 0, 1) * 31 / 32);
        if (flow.progress >= 1) flow.complete = true;
    }

    NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        if (pressed()) { t.setFloat("In", in); t.setFloat("Out", out); }
        if (isOpenEnd()) t.setTag("OpenEnd", ((OpenEnd) source).write());
        if (flow != null) {
            NBTTagCompound f = new NBTTagCompound();
            f.setTag("Fluid", flow.fluid.writeToNBT(new NBTTagCompound()));
            f.setBoolean("In", flow.inbound);
            if (!flow.complete) f.setFloat("Progress", flow.progress);
            t.setTag("Flow", f);
        }
        return t;
    }

    void read(NBTTagCompound t, BlockPos pos, boolean client) {
        in = t.getFloat("In");
        out = t.getFloat("Out");
        source = t.hasKey("OpenEnd") ? new OpenEnd(new PipeFace(pos, side)).read(t.getCompoundTag("OpenEnd")) : null;
        NBTTagCompound f = t.getCompoundTag("Flow");
        FluidStack s = FluidStack.loadFluidStackFromNBT(f.getCompoundTag("Fluid"));
        if (s == null) { flow = null; return; }
        boolean fresh = flow == null;
        if (fresh) { flow = new Flow(false, s); splash = client; }
        flow.fluid = s;
        flow.inbound = f.getBoolean("In");
        flow.complete = !f.hasKey("Progress");
        if (flow.complete) flow.progress = flow.progressBefore = 1;
        else if (fresh || !client) flow.progress = flow.progressBefore = f.getFloat("Progress");
    }
}
