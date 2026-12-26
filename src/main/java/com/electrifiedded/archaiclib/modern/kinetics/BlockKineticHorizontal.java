/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import com.electrifiedded.archaiclib.modern.block.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.function.Supplier;

/** A shaft along x or z only. */
public class BlockKineticHorizontal extends BlockKinetic {
    public BlockKineticHorizontal(ModernSpec s, Supplier<? extends TileKinetic> tile, net.minecraft.block.properties.IProperty<?>... more) { super(s, tile, org.apache.commons.lang3.ArrayUtils.add(more, ModernProps.HORIZONTAL_AXIS)); }

    @Override
    public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, int meta, EntityLivingBase p) {
        Axis found = null;
        boolean both = false;
        for (EnumFacing f : EnumFacing.HORIZONTALS) if (BlockKineticDual.shaftAt(w, pos, f)) { both |= found != null && found != f.getAxis(); found = f.getAxis(); }
        if (found == null || both) found = p == null ? Axis.X : p.getHorizontalFacing().rotateY().getAxis();
        return getDefaultState().withProperty(ModernProps.HORIZONTAL_AXIS, found);
    }
}
