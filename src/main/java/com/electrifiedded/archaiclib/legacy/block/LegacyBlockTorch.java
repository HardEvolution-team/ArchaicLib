package com.electrifiedded.archaiclib.legacy.block;

import com.electrifiedded.archaiclib.v1710.api.block.ArchaicRenderPart;
import com.electrifiedded.archaiclib.v1710.api.client.IIcon;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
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
 * 1.7.10 {@code BlockTorch} on {@link LegacyBlock}: meta 1..4 = on the wall (support at -X, +X, -Z, +Z), 5 = on the
 * floor. Rendered like 1.7 {@code renderTorchAtAngle} (four side planes 1/16 from the centre showing the whole icon,
 * the torch drawn in its middle columns) - wall torches are shifted toward the wall instead of tilted.
 */
public class LegacyBlockTorch extends LegacyBlock {

    public LegacyBlockTorch() {
        this(Material.CIRCUITS);
    }

    public LegacyBlockTorch(Material material) {
        super(material);
        setTickRandomly(true);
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

    protected boolean canSupport(World world, int x, int y, int z, EnumFacing face) {
        BlockPos p = new BlockPos(x, y, z);
        IBlockState s = world.getBlockState(p);
        return s.isSideSolid(world, p, face) || face == EnumFacing.UP && s.getBlock().canPlaceTorchOnTop(s, world, p);
    }

    @Override
    public boolean canPlaceBlockAt(World world, int x, int y, int z) {
        return canSupport(world, x - 1, y, z, EnumFacing.EAST) || canSupport(world, x + 1, y, z, EnumFacing.WEST)
                || canSupport(world, x, y, z - 1, EnumFacing.SOUTH) || canSupport(world, x, y, z + 1, EnumFacing.NORTH)
                || canSupport(world, x, y - 1, z, EnumFacing.UP);
    }

    @Override
    protected int legacyPlacementMeta(World world, BlockPos pos, int side, float hx, float hy, float hz, int itemMeta) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (side == 1 && canSupport(world, x, y - 1, z, EnumFacing.UP)) return 5;
        if (side == 2 && canSupport(world, x, y, z + 1, EnumFacing.NORTH)) return 4;
        if (side == 3 && canSupport(world, x, y, z - 1, EnumFacing.SOUTH)) return 3;
        if (side == 4 && canSupport(world, x + 1, y, z, EnumFacing.WEST)) return 2;
        if (side == 5 && canSupport(world, x - 1, y, z, EnumFacing.EAST)) return 1;
        if (canSupport(world, x - 1, y, z, EnumFacing.EAST)) return 1;
        if (canSupport(world, x + 1, y, z, EnumFacing.WEST)) return 2;
        if (canSupport(world, x, y, z - 1, EnumFacing.SOUTH)) return 3;
        if (canSupport(world, x, y, z + 1, EnumFacing.NORTH)) return 4;
        return 5;
    }

    @Override
    public boolean canBlockStay(World world, int x, int y, int z) {
        switch (meta(world, new BlockPos(x, y, z))) {
            case 1: return canSupport(world, x - 1, y, z, EnumFacing.EAST);
            case 2: return canSupport(world, x + 1, y, z, EnumFacing.WEST);
            case 3: return canSupport(world, x, y, z - 1, EnumFacing.SOUTH);
            case 4: return canSupport(world, x, y, z + 1, EnumFacing.NORTH);
            default: return canSupport(world, x, y - 1, z, EnumFacing.UP);
        }
    }

    @Override
    public void onNeighborBlockChange(World world, int x, int y, int z, Block neighbor) {
        if (!world.isRemote && !canBlockStay(world, x, y, z)) {
            dropBlockAsItem(world, x, y, z, meta(world, new BlockPos(x, y, z)), 0);
            world.setBlockToAir(new BlockPos(x, y, z));
        }
    }

    @Override
    public void setBlockBoundsBasedOnState(IBlockAccess world, int x, int y, int z) {
        float[] b = bounds(meta(world, new BlockPos(x, y, z)));
        setBlockBounds(b[0], b[1], b[2], b[3], b[4], b[5]);
    }

    private static float[] bounds(int m) {
        float f = 0.15F;
        switch (m) {
            case 1: return new float[] { 0, 0.2F, 0.5F - f, f * 2, 0.8F, 0.5F + f };
            case 2: return new float[] { 1 - f * 2, 0.2F, 0.5F - f, 1, 0.8F, 0.5F + f };
            case 3: return new float[] { 0.5F - f, 0.2F, 0, 0.5F + f, 0.8F, f * 2 };
            case 4: return new float[] { 0.5F - f, 0.2F, 1 - f * 2, 0.5F + f, 0.8F, 1 };
            default: f = 0.1F; return new float[] { 0.5F - f, 0, 0.5F - f, 0.5F + f, 0.6F, 0.5F + f };
        }
    }

    @Override
    public int getArchaicItemRenderKey(int meta) {
        return 5;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public List<ArchaicRenderPart> getArchaicRenderParts(int m) {
        double ox = 0, oy = 0, oz = 0, s = 0.27D;
        switch (m) {
            case 1: ox = -s; oy = 0.2; break;
            case 2: ox = s; oy = 0.2; break;
            case 3: oz = -s; oy = 0.2; break;
            case 4: oz = s; oy = 0.2; break;
        }
        IIcon ic = getIcon(0, m);
        List<ArchaicRenderPart> parts = new ArrayList<>();
        double c = 0.0625D, cx = 0.5 + ox, cz = 0.5 + oz;
        // four side planes at +-1/16 from the centre
        parts.add(ArchaicRenderPart.quad(ic, v(cx - c, oy + 1, cz - 0.5, 0, 0), v(cx - c, oy, cz - 0.5, 0, 16), v(cx - c, oy, cz + 0.5, 16, 16), v(cx - c, oy + 1, cz + 0.5, 16, 0)).renderAllFaces());
        parts.add(ArchaicRenderPart.quad(ic, v(cx + c, oy + 1, cz + 0.5, 0, 0), v(cx + c, oy, cz + 0.5, 0, 16), v(cx + c, oy, cz - 0.5, 16, 16), v(cx + c, oy + 1, cz - 0.5, 16, 0)).renderAllFaces());
        parts.add(ArchaicRenderPart.quad(ic, v(cx - 0.5, oy + 1, cz + c, 0, 0), v(cx - 0.5, oy, cz + c, 0, 16), v(cx + 0.5, oy, cz + c, 16, 16), v(cx + 0.5, oy + 1, cz + c, 16, 0)).renderAllFaces());
        parts.add(ArchaicRenderPart.quad(ic, v(cx + 0.5, oy + 1, cz - c, 0, 0), v(cx + 0.5, oy, cz - c, 0, 16), v(cx - 0.5, oy, cz - c, 16, 16), v(cx - 0.5, oy + 1, cz - c, 16, 0)).renderAllFaces());
        // top: the 2x2 pixels at u 7..9, v 6..8 like 1.7
        double t = oy + 0.625;
        parts.add(ArchaicRenderPart.quad(ic, v(cx - c, t, cz - c, 7, 6), v(cx - c, t, cz + c, 7, 8), v(cx + c, t, cz + c, 9, 8), v(cx + c, t, cz - c, 9, 6)).renderAllFaces());
        return parts;
    }

    private static double[] v(double x, double y, double z, double u, double vv) {
        return new double[] { x, y, z, u, vv };
    }
}
