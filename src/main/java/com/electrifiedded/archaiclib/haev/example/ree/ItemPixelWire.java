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
 * The pixel-wire item. Wire is <b>not a block</b>: right-clicking paints a single 1-pixel
 * {@link WireVoxel} into the world's free-wire store ({@link ReeWireManager}) at the cell under your
 * cursor, laid flush against whatever surface you point at. Because it's data and not a block, wire
 * coexists with anything — you can run it through water, through slabs/torches/other non-full blocks,
 * and stack as many pixels in one block space as you like; it never replaces the block that's there.
 *
 * <ul>
 *   <li><b>Right-click a surface</b> — add a pixel on that face's air-side cell (flush to the
 *       surface), consuming one wire (free in creative).</li>
 *   <li><b>Right-click an existing wire pixel</b> — grow a new pixel on the clicked face of it.</li>
 *   <li><b>Sneak + right-click a wire pixel</b> — remove it, dropping one wire back.</li>
 * </ul>
 *
 * <p>Targeting is by manual ray-trace against the free-wire voxels first (so clicks resolve to the
 * exact pixel), then falling back to the block face MC reports.
 */
public class ItemPixelWire extends Item {

    private static final double PX = 1.0 / 16.0;
    private static final double REACH = 6.0;

    public ItemPixelWire() {
        setRegistryName(Tags.MOD_ID, "pixel_wire");
        setTranslationKey(Tags.MOD_ID + ".pixel_wire");
        setMaxStackSize(64);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                      EnumFacing facing, float hx, float hy, float hz) {
        ItemStack stack = player.getHeldItem(hand);
        if (world.isRemote) return EnumActionResult.SUCCESS;

        // 1. Did the player click an existing wire pixel? Ray-trace the store near the aimed block.
        Hit hit = rayPickWire(world, player);
        if (hit != null) {
            WireVoxel live = ReeWireManager.INSTANCE.store(world)
                    .voxelAt(hit.pos().toLong(), hit.x(), hit.y(), hit.z());
            if (player.isSneaking()) {
                // Kind-aware removal: the clicked cell may hold a core pixel rather than copper.
                if (live != null && ReeWireManager.INSTANCE.remove(world, hit.pos(), live)) {
                    if (!player.capabilities.isCreativeMode) giveBack(player);
                }
                return EnumActionResult.SUCCESS;
            }
            if (live != null && live.isIron()) {
                // Growing from a CORE pixel: lay the strand voxel against the core's surface but do
                // not splice — iron never fuses with copper. This is how hand-winding starts.
                int nx = hit.x() + hit.face().getXOffset();
                int ny = hit.y() + hit.face().getYOffset();
                int nz = hit.z() + hit.face().getZOffset();
                placeAcross(world, player, stack, hit.pos(), hit.x(), hit.y(), hit.z(),
                        hit.face(), nx, ny, nz);
                return EnumActionResult.SUCCESS;
            }
            // Grow onto the clicked conductor pixel's face.
            int nx = hit.x() + hit.face().getXOffset();
            int ny = hit.y() + hit.face().getYOffset();
            int nz = hit.z() + hit.face().getZOffset();
            placeAcross(world, player, stack, hit.pos(), hit.x(), hit.y(), hit.z(), hit.face(), nx, ny, nz);
            return EnumActionResult.SUCCESS;
        }

        // 2. Bare surface: paint a pixel flush on the clicked face's air-side cell.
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
        WireVoxel created = WireVoxel.isolatedWire(cx, cy, cz);
        if (ReeWireManager.INSTANCE.add(world, air, created)) {
            // The new strand touches the clicked block through this face. Expose only that face:
            // this joins a matching machine socket/legacy conductor but never auto-merges side-by-side
            // thin traces. It also leaves a deliberate open stub on an ordinary block surface.
            ReeWireManager.INSTANCE.expose(world, air, created, facing.getOpposite());
            if (!player.capabilities.isCreativeMode) stack.shrink(1);
        }
        return EnumActionResult.SUCCESS;
    }

    /** Place at a cell that may spill across a block edge (coord −1 or 16 wraps into the neighbour). */
    private void placeAcross(World world, EntityPlayer player, ItemStack stack, BlockPos origin,
                             int ox, int oy, int oz, EnumFacing face, int gx, int gy, int gz) {
        int dx = 0, dy = 0, dz = 0;
        if (gx < 0) { dx = -1; gx = 15; } else if (gx > 15) { dx = 1; gx = 0; }
        if (gy < 0) { dy = -1; gy = 15; } else if (gy > 15) { dy = 1; gy = 0; }
        if (gz < 0) { dz = -1; gz = 15; } else if (gz > 15) { dz = 1; gz = 0; }
        BlockPos target = origin.add(dx, dy, dz);
        WireVoxel created = WireVoxel.isolatedWire(gx, gy, gz);
        if (ReeWireManager.INSTANCE.add(world, target, created)) {
            // Kind-aware source lookup: growing from a core pixel lays the strand unspliced.
            WireVoxel source = ReeWireManager.INSTANCE.store(world)
                    .voxelAt(origin.toLong(), ox, oy, oz);
            boolean spliced = false;
            if (source != null && !source.isIron()) {
                WireVoxel liveCreated = ReeWireManager.INSTANCE.store(world)
                        .voxelAt(target.toLong(), gx, gy, gz, created.kind());
                if (liveCreated != null) {
                    spliced = ReeWireManager.INSTANCE.connect(world, origin, source, target, liveCreated, face);
                }
            }
            if (!player.capabilities.isCreativeMode) stack.shrink(1);
            if (!spliced && source != null && source.isIron()) {
                player.sendMessage(new net.minecraft.util.text.TextComponentTranslation(
                        "message." + Tags.MOD_ID + ".wound_on_core"));
            }
        }
    }

    private void giveBack(EntityPlayer player) {
        ItemStack back = new ItemStack(this);
        if (!player.inventory.addItemStackToInventory(back)) {
            player.dropItem(back, false);
        }
    }

    // ------------------------------------------------------------------
    // Manual ray-trace against the free-wire store
    // ------------------------------------------------------------------
    /** A picked wire cell: its block pos, local coords, and the face the ray entered through. */
    private record Hit(BlockPos pos, int x, int y, int z, EnumFacing face) {}

    /** The nearest free-wire pixel under the player's crosshair (within reach), or null. */
    private static Hit rayPickWire(World world, EntityPlayer player) {
        WireTargeting.Hit hit = WireTargeting.pick(world, player, REACH);
        if (hit == null) return null;
        return new Hit(hit.pos(), hit.x(), hit.y(), hit.z(), hit.face());
    }

    private static int clamp(int c) { return Math.min(15, Math.max(0, c)); }
}