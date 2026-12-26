package com.electrifiedded.archaiclib.modern.block;

import com.google.common.collect.ImmutableMap;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

/** A block state that knows where it stands, for models that look around. See {@link ModernBlock#looksAround}. */
public final class PlacedState extends BlockStateContainer.StateImplementation {
    public final IBlockState plain;
    public final IBlockAccess world;
    public final BlockPos pos;

    public PlacedState(IBlockState s, IBlockAccess w, BlockPos p) {
        super(s.getBlock(), ImmutableMap.copyOf(s.getProperties()));
        plain = s; world = w; pos = p;
    }

    @Override public <T extends Comparable<T>, V extends T> IBlockState withProperty(IProperty<T> p, V v) { return plain.withProperty(p, v); }
    @Override public <T extends Comparable<T>> IBlockState cycleProperty(IProperty<T> p) { return plain.cycleProperty(p); }
}
