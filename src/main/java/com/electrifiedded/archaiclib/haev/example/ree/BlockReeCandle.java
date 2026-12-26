package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.arc.AirField;
import com.electrifiedded.archaiclib.haev.ree.AirWorldEffects;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.Random;

/**
 * A test candle: an open flame as a source of <b>primary ionisation</b>. A flame is ~1 800 K gas full
 * of ions (chemi-ionisation, ~10⁹–10¹⁰ pairs/cm³); air that thin and that conductive breaks down at a
 * fraction of its cold strength. Put it under a gap that holds off on its own and the gap flashes
 * over through the flame and its plume — the classic demonstration that a flame "conducts", and the
 * reason a Jacob's ladder is easy to start with a lighter.
 *
 * <p>While lit it keeps its flame and plume in the {@link AirField} (hot, ionised cells above it) and
 * reports its flame zone to breakdown paths through {@link #flameFactor}.
 */
public class BlockReeCandle extends Block {

    public static final PropertyBool LIT = PropertyBool.create("lit");
    private static final AxisAlignedBB BOX = new AxisAlignedBB(6 / 16.0, 0, 6 / 16.0, 10 / 16.0, 9 / 16.0, 10 / 16.0);
    /** Air update period, ticks. */
    private static final int PERIOD = 10;
    /** Flame zone inside the block (local coordinates). */
    private static final double FLAME_Y0 = 9 / 16.0, FLAME_Y1 = 15 / 16.0, FLAME_R = 0.09;
    /** Excess temperature / ionisation the flame keeps in its cell, and in the plume cell above. */
    public static final double FLAME_HEAT_K = 160, FLAME_IONS = 4, PLUME_HEAT_K = 70, PLUME_IONS = 1.5;

    public BlockReeCandle() {
        super(Material.CIRCUITS);
        setRegistryName(Tags.MOD_ID, "ree_candle");
        setTranslationKey(Tags.MOD_ID + ".ree_candle");
        setHardness(0.1f);
        setSoundType(net.minecraft.block.SoundType.CLOTH);
        setDefaultState(blockState.getBaseState().withProperty(LIT, true));
    }

    /**
     * Breakdown factor of the air at a point inside this block (local coordinates): ~0.15 inside the
     * flame, 1 elsewhere (the plume above is in the air field).
     */
    public double flameFactor(IBlockState state, double lx, double ly, double lz) {
        if (!state.getValue(LIT) || ly < FLAME_Y0 || ly > FLAME_Y1) return 1;
        double dx = lx - 0.5, dz = lz - 0.5;
        double r = FLAME_R * (1 - 0.5 * (ly - FLAME_Y0) / (FLAME_Y1 - FLAME_Y0));
        return dx * dx + dz * dz <= r * r * 4 ? 0.15 : 1;
    }

    // ------------------------------------------------------------------ flame upkeep

    @Override
    public void onBlockAdded(World world, BlockPos pos, IBlockState state) {
        if (!world.isRemote && state.getValue(LIT)) world.scheduleUpdate(pos, this, PERIOD);
    }

    @Override
    public void updateTick(World world, BlockPos pos, IBlockState state, Random rand) {
        if (world.isRemote || !state.getValue(LIT)) return;
        if (world.isRainingAt(pos.up())) {
            // Rain puts it out.
            world.setBlockState(pos, state.withProperty(LIT, false));
            world.playSound(null, pos, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.4f, 1.6f);
            return;
        }
        AirField f = AirWorldEffects.INSTANCE.field(world);
        double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        f.hold(x, pos.getY() + 0.8, z, FLAME_HEAT_K, FLAME_IONS);
        f.hold(x, pos.getY() + 0.8 + AirField.CELL_M, z, PLUME_HEAT_K, PLUME_IONS);
        world.scheduleUpdate(pos, this, PERIOD);
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
        ItemStack held = player.getHeldItem(hand);
        boolean lit = state.getValue(LIT);
        if (!lit && !(held.getItem() == Items.FLINT_AND_STEEL || held.getItem() == net.minecraft.item.Item.getItemFromBlock(net.minecraft.init.Blocks.TORCH))) {
            return false;
        }
        if (!world.isRemote) {
            world.setBlockState(pos, state.withProperty(LIT, !lit));
            if (lit) {
                world.playSound(null, pos, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.3f, 2.0f);
            } else {
                world.playSound(null, pos, SoundEvents.ITEM_FLINTANDSTEEL_USE, SoundCategory.BLOCKS, 0.8f, 1.2f);
                if (held.getItem() == Items.FLINT_AND_STEEL) held.damageItem(1, player);
                world.scheduleUpdate(pos, this, PERIOD);
            }
        }
        return true;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void randomDisplayTick(IBlockState state, World world, BlockPos pos, Random rand) {
        if (!state.getValue(LIT)) return;
        double x = pos.getX() + 0.5, y = pos.getY() + 0.68, z = pos.getZ() + 0.5;
        world.spawnParticle(EnumParticleTypes.FLAME, x, y, z, 0, 0, 0);
        if (rand.nextInt(3) == 0) world.spawnParticle(EnumParticleTypes.SMOKE_NORMAL, x, y + 0.2, z, 0, 0.01, 0);
    }

    // ------------------------------------------------------------------ block plumbing

    @Override
    @SuppressWarnings("deprecation")
    public int getLightValue(IBlockState state) {
        return state.getValue(LIT) ? 12 : 0;
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, LIT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState().withProperty(LIT, (meta & 1) != 0);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(LIT) ? 1 : 0;
    }

    @Override
    @SuppressWarnings("deprecation")
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        return BOX;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean isOpaqueCube(IBlockState state) { return false; }

    @Override
    @SuppressWarnings("deprecation")
    public boolean isFullCube(IBlockState state) { return false; }

    @Override
    @SuppressWarnings("deprecation")
    public BlockFaceShape getBlockFaceShape(IBlockAccess world, IBlockState state, BlockPos pos, EnumFacing face) {
        return BlockFaceShape.UNDEFINED;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public BlockRenderLayer getRenderLayer() { return BlockRenderLayer.CUTOUT; }

    @Override
    @SuppressWarnings("deprecation")
    public boolean canPlaceBlockAt(World world, BlockPos pos) {
        return super.canPlaceBlockAt(world, pos) && world.getBlockState(pos.down()).isSideSolid(world, pos.down(), EnumFacing.UP);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void neighborChanged(IBlockState state, World world, BlockPos pos, Block block, BlockPos from) {
        if (!world.getBlockState(pos.down()).isSideSolid(world, pos.down(), EnumFacing.UP)) {
            dropBlockAsItem(world, pos, state, 0);
            world.setBlockToAir(pos);
        }
    }
}
