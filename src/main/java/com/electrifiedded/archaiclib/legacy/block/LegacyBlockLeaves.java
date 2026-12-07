package com.electrifiedded.archaiclib.legacy.block;

import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.IShearable;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 1.7.10 {@code BlockLeaves} on {@link LegacyBlock}: meta {@code & 3} type (see {@link #typeMask()}), bit 4 = placed by
 * a player (never decays), bit 8 = check decay. Same decay search as 1.7 (radius 4 through leaves to a log that
 * {@code canSustainLeaves}), logs call {@code beginLeavesDecay} on break, shears give the type, opaque on fast graphics
 * like vanilla leaves, rain drips. Drops are the subclass's ({@code getDrops}/{@code dropBlockAsItemWithChance}).
 */
public class LegacyBlockLeaves extends LegacyBlock implements IShearable {
    private int[] surroundings;

    public LegacyBlockLeaves() {
        super(Material.LEAVES);
        setTickRandomly(true);
        setHardness(0.2F);
        setLightOpacity(1);
        setSoundType(SoundType.PLANT);
    }

    /** Meta bits that name the leaf type (shear/pick result, item damage). */
    protected int typeMask() {
        return 3;
    }

    /** Vanilla leaves are opaque on fast graphics (BlockLeaves.leavesFancy). */
    public static boolean fancy() {
        return !Blocks.LEAVES.getDefaultState().isOpaqueCube();
    }

    @Override
    public boolean isOpaqueCube() {
        return !fancy();
    }

    @Override
    public boolean renderAsNormalBlock() {
        return false;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public net.minecraft.util.BlockRenderLayer getRenderLayer() {
        return fancy() ? net.minecraft.util.BlockRenderLayer.CUTOUT_MIPPED : net.minecraft.util.BlockRenderLayer.SOLID;
    }

    /** 1.7: leaves between leaves of the same block are hidden on fast graphics. */
    @Override
    @SideOnly(Side.CLIENT)
    public boolean shouldSideBeRendered(IBlockAccess world, int x, int y, int z, int side) {
        if (!fancy() && world.getBlockState(new BlockPos(x, y, z)).getBlock() == this) return false;
        return super.shouldSideBeRendered(world, x, y, z, side);
    }

    /** 1.7 ItemLeaves: player-placed leaves never decay. */
    @Override
    protected int legacyPlacementMeta(World world, BlockPos pos, int side, float hx, float hy, float hz, int itemMeta) {
        return (itemMeta & typeMask()) | 4;
    }

    @Override
    public boolean isLeaves(IBlockAccess world, int x, int y, int z) {
        return true;
    }

    @Override
    public void beginLeavesDecay(IBlockState state, World world, BlockPos pos) {
        int m = meta(state);
        if ((m & 8) == 0) LegacyMetaBlock.setMeta(world, pos, m | 8, 4);
    }

    @Override
    public void breakBlock(World world, int x, int y, int z, Block block, int meta) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!world.isAreaLoaded(pos.add(-2, -2, -2), pos.add(2, 2, 2))) return;
        for (BlockPos p : BlockPos.getAllInBoxMutable(pos.add(-1, -1, -1), pos.add(1, 1, 1))) {
            IBlockState s = world.getBlockState(p);
            if (s.getBlock().isLeaves(s, world, p)) s.getBlock().beginLeavesDecay(s, world, p.toImmutable());
        }
    }

    @Override
    public void updateTick(World world, int x, int y, int z, Random rand) {
        if (world.isRemote) return;
        BlockPos pos = new BlockPos(x, y, z);
        int m = meta(world, pos);
        if ((m & 8) == 0 || (m & 4) != 0) return;
        final int r = 4, size = 32, sq = size * size, half = size / 2;
        if (surroundings == null) surroundings = new int[size * size * size];
        int[] t = surroundings;
        if (world.isAreaLoaded(pos.add(-r - 1, -r - 1, -r - 1), pos.add(r + 1, r + 1, r + 1))) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int i = -r; i <= r; i++)
                for (int j = -r; j <= r; j++)
                    for (int k = -r; k <= r; k++) {
                        p.setPos(x + i, y + j, z + k);
                        IBlockState s = world.getBlockState(p);
                        Block b = s.getBlock();
                        int v;
                        if (b.canSustainLeaves(s, world, p)) v = 0;
                        else if (b.isLeaves(s, world, p)) v = -2;
                        else v = -1;
                        t[(i + half) * sq + (j + half) * size + k + half] = v;
                    }
            for (int step = 1; step <= 4; step++)
                for (int i = -r; i <= r; i++)
                    for (int j = -r; j <= r; j++)
                        for (int k = -r; k <= r; k++) {
                            int c = (i + half) * sq + (j + half) * size + k + half;
                            if (t[c] != step - 1) continue;
                            int[] ns = {c - sq, c + sq, c - size, c + size, c - 1, c + 1};
                            for (int n : ns) if (t[n] == -2) t[n] = step;
                        }
        }
        if (t[half * sq + half * size + half] >= 0) LegacyMetaBlock.setMeta(world, pos, m & ~8, 4);
        else removeLeaves(world, x, y, z);
    }

    protected void removeLeaves(World world, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        dropBlockAsItem(world, x, y, z, meta(world, pos), 0);
        world.setBlockToAir(pos);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void randomDisplayTick(World world, int x, int y, int z, Random rand) {
        BlockPos pos = new BlockPos(x, y, z);
        if (world.isRainingAt(pos.up()) && !world.getBlockState(pos.down()).isTopSolid() && rand.nextInt(15) == 1) {
            world.spawnParticle(EnumParticleTypes.DRIP_WATER, x + rand.nextFloat(), y - 0.05, z + rand.nextFloat(), 0, 0, 0);
        }
    }

    @Override
    public boolean isShearable(ItemStack item, IBlockAccess world, BlockPos pos) {
        return true;
    }

    @Override
    public List<ItemStack> onSheared(ItemStack item, IBlockAccess world, BlockPos pos, int fortune) {
        List<ItemStack> ret = new ArrayList<>();
        ret.add(new ItemStack(this, 1, meta(world, pos) & typeMask()));
        return ret;
    }

    @Override
    public int damageDropped(int meta) {
        return meta & typeMask();
    }

    @Override
    public boolean canBeReplacedByLeaves(IBlockAccess world, int x, int y, int z) {
        return true;
    }

    @Override
    public int getFlammability(IBlockAccess world, BlockPos pos, EnumFacing face) {
        return 60;
    }

    @Override
    public int getFireSpreadSpeed(IBlockAccess world, BlockPos pos, EnumFacing face) {
        return 30;
    }
}
