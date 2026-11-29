package com.electrifiedded.archaiclib.legacy.block;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFire;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.item.EntityFallingBlock;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Random;

/**
 * 1.7.10 {@code BlockFalling} (sand, gravel) on {@link LegacyBlock}: falls when unsupported, with the old SRG helper
 * names {@code func_149831_e} (canFallBelow) and {@code func_149829_a} (onStartFalling) kept for ported code.
 */
public class LegacyBlockFalling extends LegacyBlock {

    public static boolean fallInstantly;

    public LegacyBlockFalling() {
        this(Material.SAND);
    }

    public LegacyBlockFalling(Material material) {
        super(material);
    }

    @Override
    public void onBlockAdded(World world, int x, int y, int z) {
        world.scheduleUpdate(new BlockPos(x, y, z), this, tickRate(world));
    }

    @Override
    public void onNeighborBlockChange(World world, int x, int y, int z, Block neighbor) {
        world.scheduleUpdate(new BlockPos(x, y, z), this, tickRate(world));
    }

    @Override
    public void updateTick(World world, int x, int y, int z, Random rand) {
        if (!world.isRemote) fall(world, x, y, z);
    }

    protected void fall(World world, int x, int y, int z) {
        if (func_149831_e(world, x, y - 1, z) && y >= 0) {
            BlockPos pos = new BlockPos(x, y, z);
            byte r = 32;
            if (!fallInstantly && world.isAreaLoaded(pos.add(-r, -r, -r), pos.add(r, r, r))) {
                if (!world.isRemote) {
                    EntityFallingBlock e = new EntityFallingBlock(world, x + 0.5D, y, z + 0.5D, world.getBlockState(pos));
                    func_149829_a(e);
                    world.spawnEntity(e);
                }
            } else {
                IBlockState state = world.getBlockState(pos);
                world.setBlockToAir(pos);
                BlockPos p = pos.down();
                while (func_149831_e(world, p.getX(), p.getY(), p.getZ()) && p.getY() > 0) p = p.down();
                if (p.getY() > 0) world.setBlockState(p.up(), state);
            }
        }
    }

    /** 1.7 {@code onStartFalling}. */
    protected void func_149829_a(EntityFallingBlock entity) {
    }

    @Override
    public int tickRate(World world) {
        return 2;
    }

    /** 1.7 {@code canFallBelow}. */
    public static boolean func_149831_e(World world, int x, int y, int z) {
        IBlockState s = world.getBlockState(new BlockPos(x, y, z));
        Block b = s.getBlock();
        Material m = s.getMaterial();
        return b.isAir(s, world, new BlockPos(x, y, z)) || b instanceof BlockFire || m == Material.WATER || m == Material.LAVA;
    }

    /** 1.7 {@code onEndFalling}. */
    public void func_149828_a(World world, int x, int y, int z, int meta) {
    }
}
