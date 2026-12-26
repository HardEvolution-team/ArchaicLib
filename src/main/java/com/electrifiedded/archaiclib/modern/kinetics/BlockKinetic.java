/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics;

import com.electrifiedded.archaiclib.modern.block.ModernBlock;
import com.electrifiedded.archaiclib.modern.block.ModernSpec;
import com.electrifiedded.archaiclib.modern.block.ModernProps;
import com.electrifiedded.archaiclib.modern.wrench.IWrenchable;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/** Block of a rotation network part: axis or facing property, tile, placement that lines up with the shafts around. */
public class BlockKinetic extends ModernBlock implements IRotor, IWrenchable {
    private final Supplier<? extends TileKinetic> tile;
    /** the whole block model turns: drawn by the tile renderer, not into the chunk */
    private boolean turning;

    public BlockKinetic(ModernSpec spec, Supplier<? extends TileKinetic> tile, IProperty<?>... props) {
        super(spec, props);
        this.tile = tile;
    }

    public BlockKinetic turning() { turning = true; return this; }
    public boolean isTurning() { return turning; }

    @Override public boolean hasTileEntity(IBlockState s) { return true; }
    @Override public TileEntity createTileEntity(World w, IBlockState s) { return tile.get(); }
    @Override public EnumBlockRenderType getRenderType(IBlockState s) { return turning ? EnumBlockRenderType.ENTITYBLOCK_ANIMATED : EnumBlockRenderType.MODEL; }

    @Override public Axis rotorAxis(IBlockState s) { return axis() != null ? s.getValue(axis()) : s.getValue(facing()).getAxis(); }
    @Override public boolean shaftTowards(IBlockAccess w, BlockPos pos, IBlockState s, EnumFacing side) { return side.getAxis() == rotorAxis(s); }

    /** the side with a shaft end towards {@code pos}; null if there is none or shafts of different axes meet here */
    @Nullable
    public static EnumFacing shaftSide(World w, BlockPos pos) {
        EnumFacing found = null;
        for (EnumFacing f : EnumFacing.VALUES) {
            BlockPos p = pos.offset(f);
            IBlockState s = w.getBlockState(p);
            if (!(s.getBlock() instanceof IRotor) || !((IRotor) s.getBlock()).shaftTowards(w, p, s, f.getOpposite())) continue;
            if (found != null && found.getAxis() != f.getAxis()) return null;
            found = f;
        }
        return found;
    }

    @Override
    public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, int meta, EntityLivingBase placer) {
        IBlockState s = super.getStateForPlacement(w, pos, side, hx, hy, hz, meta, placer);
        boolean sneak = placer != null && placer.isSneaking();
        EnumFacing shaft = sneak ? null : shaftSide(w, pos);
        EnumFacing toPlacer = placer == null ? side : EnumFacing.getDirectionFromEntityLiving(pos, placer);
        if (axis() != null) return s.withProperty(axis(), sneak ? side.getAxis() : shaft != null ? shaft.getAxis() : toPlacer.getAxis());
        if (facing() != null) return s.withProperty(facing(), shaft != null ? shaft : sneak ? toPlacer.getOpposite() : toPlacer);
        return s;
    }

    // ---- wrench ----

    /** the state after a quarter turn around the clicked side; the same state if it cannot turn */
    protected IBlockState wrenchTurn(IBlockState s, EnumFacing side) {
        Axis around = side.getAxis();
        if (axis() != null) {
            Axis to = EnumFacing.getFacingFromAxis(EnumFacing.AxisDirection.POSITIVE, s.getValue(axis())).rotateAround(around).getAxis();
            return axis().getAllowedValues().contains(to) ? s.withProperty(axis(), to) : s;
        }
        if (facing() == null) return s;
        EnumFacing f = s.getValue(facing());
        if (f.getAxis() == around) return hasProp(ModernProps.ALONG_FIRST) ? s.cycleProperty(ModernProps.ALONG_FIRST) : s;
        f = f.rotateAround(around);
        if (!facing().getAllowedValues().contains(f)) return s;
        s = s.withProperty(facing(), f);
        return around == Axis.Y && hasProp(ModernProps.ALONG_FIRST) ? s.cycleProperty(ModernProps.ALONG_FIRST) : s;
    }

    /** may the block stay here with this state? */
    protected boolean fitsHere(World w, BlockPos pos, IBlockState s) { return true; }

    @Override
    public boolean wrenched(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumFacing side) {
        IBlockState to = wrenchTurn(s, side);
        if (to == s || !fitsHere(w, pos, to)) return false;
        TileKinetic.switchState(w, pos, to);
        return true;
    }

    @Nullable
    protected static TileKinetic tileAt(World w, BlockPos pos) { return RotationPropagator.at(w, pos); }
}
