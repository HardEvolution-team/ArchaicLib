package com.electrifiedded.archaiclib.legacy.block;

import com.electrifiedded.archaiclib.v1710.api.block.ArchaicRenderPart;
import com.electrifiedded.archaiclib.v1710.api.client.IIcon;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.7.10 {@code BlockVine} on {@link LegacyBlock}: meta bits = attached walls (1 south/+Z, 2 west/-X, 4 north/-Z,
 * 8 east/+X), meta 0 = hanging from the ceiling. No collision, climbable, replaceable, drops nothing without shears,
 * falls off when every support is gone. Rendered as one double-sided plane per attached wall.
 */
public class LegacyBlockVine extends LegacyBlock implements net.minecraftforge.common.IShearable {

    public LegacyBlockVine() {
        super(Material.VINE);
        setTickRandomly(true);
        setHardness(0.2F);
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
    public AxisAlignedBB getCollisionBoundingBoxFromPool(World world, int x, int y, int z) {
        return null;
    }

    @Override
    public boolean isLadder(IBlockAccess world, int x, int y, int z, EntityLivingBase entity) {
        return true;
    }

    @Override
    public boolean isReplaceable(IBlockAccess world, BlockPos pos) {
        return true;
    }

    @Override
    public int quantityDropped(java.util.Random rand) {
        return 0;
    }

    @Override
    public void setBlockBoundsBasedOnState(IBlockAccess world, int x, int y, int z) {
        int m = LegacyMetaBlock.meta(world, new BlockPos(x, y, z));
        float[] b = bounds(m);
        setBlockBounds(b[0], b[1], b[2], b[3], b[4], b[5]);
    }

    private static float[] bounds(int m) {
        float f = 0.0625F;
        float x0 = 1, y0 = 1, z0 = 1, x1 = 0, y1 = 0, z1 = 0;
        boolean any = m > 0;
        if ((m & 2) != 0) { x1 = Math.max(x1, f); x0 = 0; y0 = 0; y1 = 1; z0 = 0; z1 = 1; }
        if ((m & 8) != 0) { x0 = Math.min(x0, 1 - f); x1 = 1; y0 = 0; y1 = 1; z0 = 0; z1 = 1; }
        if ((m & 4) != 0) { z1 = Math.max(z1, f); z0 = 0; x0 = 0; x1 = 1; y0 = 0; y1 = 1; }
        if ((m & 1) != 0) { z0 = Math.min(z0, 1 - f); z1 = 1; x0 = 0; x1 = 1; y0 = 0; y1 = 1; }
        if (!any) return new float[] { 0, 1 - f, 0, 1, 1, 1 };
        return new float[] { x0, y0, z0, x1, y1, z1 };
    }

    @Override
    protected int legacyPlacementMeta(World world, BlockPos pos, int side, float hx, float hy, float hz, int itemMeta) {
        switch (side) {
            case 2: return 1;
            case 3: return 4;
            case 4: return 8;
            case 5: return 2;
            default: return 0;
        }
    }

    @Override
    public boolean canPlaceBlockOnSide(World world, int x, int y, int z, int side) {
        switch (side) {
            case 1: return solid(world, x, y + 1, z);
            case 2: return solid(world, x, y, z + 1);
            case 3: return solid(world, x, y, z - 1);
            case 4: return solid(world, x + 1, y, z);
            case 5: return solid(world, x - 1, y, z);
            default: return false;
        }
    }

    protected boolean solid(World world, int x, int y, int z) {
        IBlockState s = world.getBlockState(new BlockPos(x, y, z));
        return s.isFullCube() && s.getMaterial().blocksMovement();
    }

    @Override
    public void onNeighborBlockChange(World world, int x, int y, int z, Block neighbor) {
        if (world.isRemote) return;
        BlockPos pos = new BlockPos(x, y, z);
        int m = meta(world, pos);
        int keep = m;
        if ((m & 1) != 0 && !solid(world, x, y, z + 1)) keep &= ~1;
        if ((m & 2) != 0 && !solid(world, x - 1, y, z)) keep &= ~2;
        if ((m & 4) != 0 && !solid(world, x, y, z - 1)) keep &= ~4;
        if ((m & 8) != 0 && !solid(world, x + 1, y, z)) keep &= ~8;
        boolean above = solid(world, x, y + 1, z) || world.getBlockState(pos.up()).getBlock() == this;
        if (keep == 0 && !above) {
            world.setBlockToAir(pos);
        } else if (keep != m) {
            LegacyMetaBlock.setMeta(world, pos, keep, 2);
        }
    }

    @Override
    public boolean isShearable(net.minecraft.item.ItemStack item, IBlockAccess world, BlockPos pos) {
        return true;
    }

    @Override
    public java.util.List<net.minecraft.item.ItemStack> onSheared(net.minecraft.item.ItemStack item, IBlockAccess world, BlockPos pos, int fortune) {
        java.util.List<net.minecraft.item.ItemStack> l = new ArrayList<>();
        l.add(new net.minecraft.item.ItemStack(this, 1, 0));
        return l;
    }

    @Override
    public int getArchaicItemRenderKey(int meta) {
        return 1; // inventory: one plane
    }

    @Override
    @SideOnly(Side.CLIENT)
    public List<ArchaicRenderPart> getArchaicRenderParts(int m) {
        IIcon ic = getIcon(2, m);
        List<ArchaicRenderPart> parts = new ArrayList<>();
        double d = 0.05D;
        if ((m & 1) != 0) parts.add(plane(ic, 'z', 1 - d));
        if ((m & 2) != 0) parts.add(plane(ic, 'x', d));
        if ((m & 4) != 0) parts.add(plane(ic, 'z', d));
        if ((m & 8) != 0) parts.add(plane(ic, 'x', 1 - d));
        if (m == 0) parts.add(ArchaicRenderPart.quad(ic, new double[] { 0, 1 - d, 0, 0, 0 }, new double[] { 0, 1 - d, 1, 0, 16 },
                new double[] { 1, 1 - d, 1, 16, 16 }, new double[] { 1, 1 - d, 0, 16, 0 }).doubleSided().renderAllFaces());
        return parts;
    }

    private static ArchaicRenderPart plane(IIcon ic, char axis, double c) {
        if (axis == 'z')
            return ArchaicRenderPart.quad(ic, new double[] { 0, 1, c, 0, 0 }, new double[] { 0, 0, c, 0, 16 },
                    new double[] { 1, 0, c, 16, 16 }, new double[] { 1, 1, c, 16, 0 }).doubleSided().renderAllFaces();
        return ArchaicRenderPart.quad(ic, new double[] { c, 1, 1, 0, 0 }, new double[] { c, 0, 1, 0, 16 },
                new double[] { c, 0, 0, 16, 16 }, new double[] { c, 1, 0, 16, 0 }).doubleSided().renderAllFaces();
    }

    @Override
    public EnumFacing getArchaicRenderUp(int key) {
        return EnumFacing.UP;
    }
}
