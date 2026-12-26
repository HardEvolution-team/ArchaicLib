package com.electrifiedded.archaiclib.haev.example.transport;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Shared block for the transport pipes (item / fluid). Each carries a light non-ticking pipe tile
 * ({@link com.electrifiedded.archaiclib.haev.api.transport.TilePipeBase}) built by the supplied factory; the pipe
 * registers with its manager, which owns all transfer. No GUI — a simple pipe holds no state.
 *
 * <p>Rendered as a connected model: a central core plus an arm grown toward each side that has a
 * valid neighbour — another pipe of the same kind, or a block exposing the transferred capability
 * on the shared face. Connections are computed live in {@link #getActualState} (read from the
 * world each render) and drive a multipart blockstate, so pipes visually join each other and the
 * machines they feed. The selection/collision box grows with the connections too.
 */
public class BlockPipe extends Block {

    /** Per-side connection flags, keyed to match the multipart blockstate JSON. */
    public static final Map<EnumFacing, PropertyBool> CONNECTED = new EnumMap<>(EnumFacing.class);
    static {
        for (EnumFacing f : EnumFacing.VALUES) CONNECTED.put(f, PropertyBool.create(f.getName()));
    }

    private static final double MIN = 0.3125, MAX = 0.6875; // 5..11 px core
    private static final AxisAlignedBB CORE = new AxisAlignedBB(MIN, MIN, MIN, MAX, MAX, MAX);
    // Per-side arm boxes, from the core face out to the block edge.
    private static final Map<EnumFacing, AxisAlignedBB> ARM = new EnumMap<>(EnumFacing.class);
    static {
        ARM.put(EnumFacing.DOWN,  new AxisAlignedBB(MIN, 0.0, MIN, MAX, MIN, MAX));
        ARM.put(EnumFacing.UP,    new AxisAlignedBB(MIN, MAX, MIN, MAX, 1.0, MAX));
        ARM.put(EnumFacing.NORTH, new AxisAlignedBB(MIN, MIN, 0.0, MAX, MAX, MIN));
        ARM.put(EnumFacing.SOUTH, new AxisAlignedBB(MIN, MIN, MAX, MAX, MAX, 1.0));
        ARM.put(EnumFacing.WEST,  new AxisAlignedBB(0.0, MIN, MIN, MIN, MAX, MAX));
        ARM.put(EnumFacing.EAST,  new AxisAlignedBB(MAX, MIN, MIN, 1.0, MAX, MAX));
    }

    private final Supplier<TileEntity> factory;
    /** The capability whose presence on a neighbour face marks an endpoint worth connecting to. */
    private final Capability<?> connectCap;

    public BlockPipe(String id, Supplier<TileEntity> factory, Capability<?> connectCap) {
        super(Material.IRON);
        this.factory = factory;
        this.connectCap = connectCap;
        setRegistryName(Tags.MOD_ID, id);
        setTranslationKey(Tags.MOD_ID + "." + id);
        setHardness(1.0F);
        IBlockState base = blockState.getBaseState();
        for (PropertyBool p : CONNECTED.values()) base = base.withProperty(p, false);
        setDefaultState(base);
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, CONNECTED.values().toArray(new IProperty[0]));
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return true;
    }

    @Nullable
    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return factory.get();
    }

    // ------------------------------------------------------------------
    // Connection state (computed live, not stored in metadata)
    // ------------------------------------------------------------------

    @Override
    public IBlockState getActualState(IBlockState state, IBlockAccess world, BlockPos pos) {
        for (EnumFacing side : EnumFacing.VALUES) {
            state = state.withProperty(CONNECTED.get(side), canConnectTo(world, pos, side));
        }
        return state;
    }

    /** True if this pipe should connect on {@code side}: to a same-kind pipe or a capability endpoint. */
    private boolean canConnectTo(IBlockAccess world, BlockPos pos, EnumFacing side) {
        BlockPos neighbourPos = pos.offset(side);
        Block neighbour = world.getBlockState(neighbourPos).getBlock();
        // Pipe-to-pipe: only pipes carrying the same payload kind join.
        if (neighbour instanceof BlockPipe && ((BlockPipe) neighbour).connectCap == this.connectCap) {
            return true;
        }
        // Pipe-to-machine: connect if the neighbour exposes our capability on the shared face.
        TileEntity te = world.getTileEntity(neighbourPos);
        return te != null && te.hasCapability(connectCap, side.getOpposite());
    }

    // ------------------------------------------------------------------
    // Shape (core + an arm per connected side)
    // ------------------------------------------------------------------

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        AxisAlignedBB box = CORE;
        for (EnumFacing side : EnumFacing.VALUES) {
            if (canConnectTo(source, pos, side)) box = box.union(ARM.get(side));
        }
        return box;
    }

    @SuppressWarnings("deprecation")
    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }

    @SuppressWarnings("deprecation")
    @Override
    public boolean isFullCube(IBlockState state) {
        return false;
    }

    // Connection flags are derived (getActualState), never persisted — metadata stays 0.
    @SuppressWarnings("deprecation")
    @Override
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState();
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return 0;
    }
}
