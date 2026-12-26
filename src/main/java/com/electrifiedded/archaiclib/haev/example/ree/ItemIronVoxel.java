package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * The iron-voxel item: paints ferromagnetic {@code IRON} {@link WireVoxel}s into the free-wire store,
 * exactly like {@link ItemPixelWire} paints conductor pixels. Iron is a magnetic core, not a
 * conductor — it never joins the copper circuit — so building a rod of iron voxels and coiling wire
 * around it makes an electromagnet / transformer / induction furnace emerge on its own; nothing here
 * knows about those, it only places iron.
 *
 * <ul>
 *   <li><b>Right-click a surface</b> — add an iron pixel flush on that face's air-side cell.</li>
 *   <li><b>Right-click an existing iron pixel</b> — grow a new iron pixel on the clicked face.</li>
 *   <li><b>Sneak + right-click an iron pixel</b> — remove it.</li>
 * </ul>
 */
public class ItemIronVoxel extends Item {

    private static final double PX = 1.0 / 16.0;
    private static final double REACH = 6.0;

    public ItemIronVoxel() {
        setRegistryName(Tags.MOD_ID, "iron_voxel");
        setTranslationKey(Tags.MOD_ID + ".iron_voxel");
        setMaxStackSize(64);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                      EnumFacing facing, float hx, float hy, float hz) {
        ItemStack stack = player.getHeldItem(hand);
        if (world.isRemote) return EnumActionResult.SUCCESS;

        Hit hit = rayPickIron(world, player);
        if (hit != null) {
            if (player.isSneaking()) {
                if (ReeWireManager.INSTANCE.remove(world, hit.pos, WireVoxel.iron(hit.x, hit.y, hit.z))
                        && !player.capabilities.isCreativeMode) {
                    giveBack(player);
                }
                return EnumActionResult.SUCCESS;
            }
            int nx = hit.x + hit.face.getXOffset();
            int ny = hit.y + hit.face.getYOffset();
            int nz = hit.z + hit.face.getZOffset();
            placeAcross(world, player, stack, hit.pos, nx, ny, nz);
            return EnumActionResult.SUCCESS;
        }

        if (player.isSneaking()) return EnumActionResult.PASS;
        int tx = clamp((int) Math.floor(hx * 16.0));
        int ty = clamp((int) Math.floor(hy * 16.0));
        int tz = clamp((int) Math.floor(hz * 16.0));
        boolean positive = facing.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
        int edge = positive ? 0 : 15;
        int cx = facing.getAxis() == EnumFacing.Axis.X ? edge : tx;
        int cy = facing.getAxis() == EnumFacing.Axis.Y ? edge : ty;
        int cz = facing.getAxis() == EnumFacing.Axis.Z ? edge : tz;
        BlockPos air = pos.offset(facing);
        if (ReeWireManager.INSTANCE.add(world, air, WireVoxel.iron(cx, cy, cz))
                && !player.capabilities.isCreativeMode) {
            stack.shrink(1);
        }
        return EnumActionResult.SUCCESS;
    }

    private void placeAcross(World world, EntityPlayer player, ItemStack stack, BlockPos origin,
                             int gx, int gy, int gz) {
        int dx = 0, dy = 0, dz = 0;
        if (gx < 0) { dx = -1; gx = 15; } else if (gx > 15) { dx = 1; gx = 0; }
        if (gy < 0) { dy = -1; gy = 15; } else if (gy > 15) { dy = 1; gy = 0; }
        if (gz < 0) { dz = -1; gz = 15; } else if (gz > 15) { dz = 1; gz = 0; }
        BlockPos target = origin.add(dx, dy, dz);
        if (ReeWireManager.INSTANCE.add(world, target, WireVoxel.iron(gx, gy, gz))
                && !player.capabilities.isCreativeMode) {
            stack.shrink(1);
        }
    }

    private void giveBack(EntityPlayer player) {
        ItemStack back = new ItemStack(this);
        if (!player.inventory.addItemStackToInventory(back)) player.dropItem(back, false);
    }

    /** A picked iron cell: block pos, local coords, and the face the ray entered through. */
    private record Hit(BlockPos pos, int x, int y, int z, EnumFacing face) {}

    /** The nearest free-store iron pixel under the crosshair (within reach), or null. */
    private static Hit rayPickIron(World world, EntityPlayer player) {
        Vec3d start = player.getPositionEyes(1.0F);
        Vec3d dir = player.getLookVec();
        Vec3d end = start.add(dir.scale(REACH));

        Hit best = null;
        double bestSq = Double.MAX_VALUE;
        BlockPos center = new BlockPos(start.add(dir.scale(2.0)));
        for (int ox = -2; ox <= 2; ox++) for (int oy = -2; oy <= 2; oy++) for (int oz = -2; oz <= 2; oz++) {
            BlockPos bp = center.add(ox, oy, oz);
            for (WireVoxel v : ReeWireManager.INSTANCE.at(world, bp)) {
                if (!v.isIron()) continue;
                AxisAlignedBB box = new AxisAlignedBB(
                        bp.getX() + v.x() * PX, bp.getY() + v.y() * PX, bp.getZ() + v.z() * PX,
                        bp.getX() + (v.x() + 1) * PX, bp.getY() + (v.y() + 1) * PX, bp.getZ() + (v.z() + 1) * PX);
                RayTraceResult rt = box.calculateIntercept(start, end);
                if (rt == null) continue;
                double d = rt.hitVec.squareDistanceTo(start);
                if (d < bestSq) {
                    bestSq = d;
                    best = new Hit(bp, v.x(), v.y(), v.z(), rt.sideHit);
                }
            }
        }
        return best;
    }

    private static int clamp(int c) { return Math.min(15, Math.max(0, c)); }
}
