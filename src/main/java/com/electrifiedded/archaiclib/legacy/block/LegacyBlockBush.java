package com.electrifiedded.archaiclib.legacy.block;

import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.IPlantable;

import java.util.Random;

/**
 * 1.7.10 {@code BlockBush} on top of {@link LegacyBlock}: cross render, no collision, needs soil below
 * ({@link #canPlaceBlockOn(Block)}), drops itself when the soil goes ({@code checkAndDropBlock}).
 */
public class LegacyBlockBush extends LegacyBlock implements IPlantable {

    public LegacyBlockBush() {
        this(Material.PLANTS);
    }

    public LegacyBlockBush(Material material) {
        super(material);
        setTickRandomly(true);
        float f = 0.2F;
        setBlockBounds(0.5F - f, 0.0F, 0.5F - f, 0.5F + f, f * 3.0F, 0.5F + f);
        setSoundType(SoundType.PLANT);
    }

    @Override
    public boolean isOpaqueCube() {
        return false;
    }

    @Override
    public boolean renderAsNormalBlock() {
        return false;
    }

    @Override
    public int getRenderType() {
        return 1;
    }

    /** 1.7: grass, dirt or farmland. */
    protected boolean canPlaceBlockOn(Block block) {
        return block == Blocks.GRASS || block == Blocks.DIRT || block == Blocks.FARMLAND;
    }

    @Override
    public boolean canPlaceBlockAt(World world, int x, int y, int z) {
        return super.canPlaceBlockAt(world, x, y, z) && canBlockStay(world, x, y, z);
    }

    @Override
    public boolean canBlockStay(World world, int x, int y, int z) {
        return canPlaceBlockOn(world.getBlockState(new BlockPos(x, y - 1, z)).getBlock());
    }

    @Override
    public void onNeighborBlockChange(World world, int x, int y, int z, Block neighbor) {
        checkAndDropBlock(world, x, y, z);
    }

    @Override
    public void updateTick(World world, int x, int y, int z, Random rand) {
        checkAndDropBlock(world, x, y, z);
    }

    protected void checkAndDropBlock(World world, int x, int y, int z) {
        if (!canBlockStay(world, x, y, z)) {
            BlockPos pos = new BlockPos(x, y, z);
            dropBlockAsItem(world, x, y, z, meta(world, pos), 0);
            world.setBlockState(pos, Blocks.AIR.getDefaultState(), 2);
        }
    }

    @Override
    public AxisAlignedBB getCollisionBoundingBoxFromPool(World world, int x, int y, int z) {
        return null;
    }

    @Override
    public boolean isReplaceable(IBlockAccess world, BlockPos pos) {
        return false;
    }

    @Override
    public net.minecraftforge.common.EnumPlantType getPlantType(IBlockAccess world, BlockPos pos) {
        return super.getPlantType(world, pos);
    }

    @Override
    public IBlockState getPlant(IBlockAccess world, BlockPos pos) {
        return super.getPlant(world, pos);
    }
}
