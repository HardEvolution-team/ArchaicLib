package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.TileWireHostBase;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireRouter;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * The auto-routing wire tool. Click one point (an existing wire pixel, a machine socket, or a bare
 * surface), then click a second — and it lays a run of {@link BlockPixelWire} pixels along the
 * shortest voxel path between them, weaving around any wire already in the way so runs never cross
 * (see {@link WireRouter}). This is the "click A, click B, it figures out the neat path" wire.
 *
 * <p>It produces ordinary pixel-wire voxels, so the routed run is electrically identical to a
 * hand-laid one — the network layer fuses it into a single conductor. Point A is held in the item's
 * NBT (so it survives between clicks). Controls: <b>Shift + right-click</b> sets a point (sneaking
 * makes Minecraft skip a machine's GUI, so you can click sockets directly); <b>Ctrl + right-click</b>
 * clears a pending point A (handled client-side by {@code RouterInputHandler} + a reset packet).
 */
public class ItemWireRouter extends Item {

    /** Cap on A* node expansions — the only bound (no spatial radius limit). ~2M snakes far around
     *  big obstacles before giving up. ponytail: raise if a legitimate long detour ever refuses. */
    private static final int MAX_EXPANSIONS = 2_000_000;

    public ItemWireRouter() {
        setRegistryName(Tags.MOD_ID, "wire_router");
        setTranslationKey(Tags.MOD_ID + ".wire_router");
        setMaxStackSize(1);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                      EnumFacing facing, float hx, float hy, float hz) {
        // Only act on Shift+right-click. A plain right-click is passed through so it opens a machine
        // GUI / grows a wire as usual; Ctrl+right-click (reset) is intercepted client-side first.
        if (!player.isSneaking()) return EnumActionResult.PASS;

        ItemStack stack = player.getHeldItem(hand);
        if (world.isRemote) return EnumActionResult.SUCCESS;

        int[] clicked = resolveGlobalVoxel(world, player, pos, facing, hx, hy, hz);

        int[] a = getA(stack);
        if (a == null) {
            setA(stack, clicked);
            msg(player, "Point A set - Shift+click the destination (Ctrl+click cancels)");
            return EnumActionResult.SUCCESS;
        }
        clearA(stack);

        List<int[]> path = WireRouter.route(a, clicked, freeGrid(world, a, clicked), MAX_EXPANSIONS);
        if (path.isEmpty()) {
            msg(player, "No clear route (blocked or too far)");
            return EnumActionResult.FAIL;
        }
        int laid = layPath(world, path);
        msg(player, "Routed " + laid + " wire pixel" + (laid == 1 ? "" : "s"));
        return EnumActionResult.SUCCESS;
    }

    /** Clear a pending point A. Called server-side from the Ctrl+click reset packet. */
    public static void resetPoint(ItemStack stack) {
        clearA(stack);
    }

    /** Lay a deliberately connected thin-wire path. Adjacent cells alone do not short: each edge is
     * recorded as a reciprocal contact after the isolated strands are placed. */
    private int layPath(World world, List<int[]> path) {
        int laid = 0;
        for (int[] g : path) {
            BlockPos bp = blockOf(g);
            if (ReeWireManager.INSTANCE.add(world, bp,
                    WireVoxel.isolatedWire(cell(g[0]), cell(g[1]), cell(g[2])))) laid++;
        }
        for (int i = 1; i < path.size(); i++) connectPathEdge(world, path.get(i - 1), path.get(i));
        return laid; // router is a reusable tool; laying doesn't consume wire items
    }

    private static void connectPathEdge(World world, int[] a, int[] b) {
        BlockPos pa = blockOf(a), pb = blockOf(b);
        WireVoxel va = ReeWireManager.INSTANCE.store(world).voxelAt(pa.toLong(), cell(a[0]), cell(a[1]), cell(a[2]));
        WireVoxel vb = ReeWireManager.INSTANCE.store(world).voxelAt(pb.toLong(), cell(b[0]), cell(b[1]), cell(b[2]));
        net.minecraft.util.EnumFacing face = facing(a, b);
        if (va != null && vb != null) ReeWireManager.INSTANCE.connect(world, pa, va, pb, vb, face);
        else if (va != null) ReeWireManager.INSTANCE.expose(world, pa, va, face);
        else if (vb != null) ReeWireManager.INSTANCE.expose(world, pb, vb, face.getOpposite());
    }

    private static net.minecraft.util.EnumFacing facing(int[] a, int[] b) {
        int dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        if (dx > 0) return net.minecraft.util.EnumFacing.EAST;
        if (dx < 0) return net.minecraft.util.EnumFacing.WEST;
        if (dy > 0) return net.minecraft.util.EnumFacing.UP;
        if (dy < 0) return net.minecraft.util.EnumFacing.DOWN;
        return dz > 0 ? net.minecraft.util.EnumFacing.SOUTH : net.minecraft.util.EnumFacing.NORTH;
    }

    // ------------------------------------------------------------------
    // Click → global voxel
    // ------------------------------------------------------------------

    /**
     * The global voxel (blockPos*16 + cell) the player clicked. Ray-traces the free-wire store and
     * any device sockets near the cursor to pick the exact pixel; on a bare surface, the air-side
     * cell flush against the clicked face (same rule as {@link ItemPixelWire}).
     */
    private static int[] resolveGlobalVoxel(World world, EntityPlayer player, BlockPos pos,
                                            EnumFacing facing, float hx, float hy, float hz) {
        int[] picked = rayPickVoxel(world, player);
        if (picked != null) return picked;

        // Bare surface: the air-side cell touching the clicked face.
        BlockPos air = pos.offset(facing);
        int tx = clampCell((int) Math.floor(hx * 16.0));
        int ty = clampCell((int) Math.floor(hy * 16.0));
        int tz = clampCell((int) Math.floor(hz * 16.0));
        boolean positive = facing.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
        int edge = positive ? 0 : 15;
        int cx = facing.getAxis() == EnumFacing.Axis.X ? edge : tx;
        int cy = facing.getAxis() == EnumFacing.Axis.Y ? edge : ty;
        int cz = facing.getAxis() == EnumFacing.Axis.Z ? edge : tz;
        return new int[]{air.getX() * 16 + cx, air.getY() * 16 + cy, air.getZ() * 16 + cz};
    }

    /** Nearest wire/socket voxel under the crosshair as a global cell, or null. Scans the free-wire
     *  store and device tiles in a 3³ block span around the aimed point. */
    private static int[] rayPickVoxel(World world, EntityPlayer player) {
        Vec3d start = player.getPositionEyes(1.0F);
        Vec3d dir = player.getLookVec();
        Vec3d end = start.add(dir.scale(6.0));
        BlockPos center = new BlockPos(start.add(dir.scale(2.0)));

        int[] best = null;
        double bestSq = Double.MAX_VALUE;
        for (int ox = -2; ox <= 2; ox++) for (int oy = -2; oy <= 2; oy++) for (int oz = -2; oz <= 2; oz++) {
            BlockPos bp = center.add(ox, oy, oz);
            for (WireVoxel v : allVoxelsAt(world, bp)) {
                AxisAlignedBB box = new AxisAlignedBB(
                        bp.getX() + v.x() / 16.0, bp.getY() + v.y() / 16.0, bp.getZ() + v.z() / 16.0,
                        bp.getX() + (v.x() + 1) / 16.0, bp.getY() + (v.y() + 1) / 16.0, bp.getZ() + (v.z() + 1) / 16.0);
                RayTraceResult hit = box.calculateIntercept(start, end);
                if (hit == null) continue;
                double d = hit.hitVec.squareDistanceTo(start);
                if (d < bestSq) {
                    bestSq = d;
                    best = new int[]{bp.getX() * 16 + v.x(), bp.getY() * 16 + v.y(), bp.getZ() * 16 + v.z()};
                }
            }
        }
        return best;
    }

    /** All voxels at a position: free-wire from the store plus any device tile's socket voxels. */
    private static Iterable<WireVoxel> allVoxelsAt(World world, BlockPos bp) {
        List<WireVoxel> out = new ArrayList<>(ReeWireManager.INSTANCE.at(world, bp));
        TileEntity te = world.getTileEntity(bp);
        if (te instanceof TileWireHostBase host) out.addAll(host.wireVoxels());
        return out;
    }

    // ------------------------------------------------------------------
    // World freeness grid for the router
    // ------------------------------------------------------------------

    /**
     * A routed strand only needs an empty logical cell. Unlike the old implicit-fusion wire model,
     * adjacent thin insulated strands do not short: {@link #layPath} creates contacts exclusively
     * along the chosen A* path. This lets the router pack independent circuits side by side while
     * still forbidding two wires from occupying the same cell.
     */
    private static WireRouter.Grid freeGrid(World world, int[] a, int[] b) {
        return (gx, gy, gz) -> cellEmpty(world, gx, gy, gz);
    }

    /** A routable cell: no wire voxel there, and the block permits a wire (any non-full block: air,
     *  water, plants, slabs… — wire coexists, so only a solid full cube blocks it). */
    private static boolean cellEmpty(World world, int gx, int gy, int gz) {
        if (cellHasWire(world, gx, gy, gz)) return false;
        BlockPos bp = new BlockPos(Math.floorDiv(gx, 16), Math.floorDiv(gy, 16), Math.floorDiv(gz, 16));
        IBlockState st = world.getBlockState(bp);
        // Wire threads through anything that isn't a full opaque cube (so through water/slabs/etc.).
        return !st.isFullCube() || st.getBlock().isReplaceable(world, bp);
    }

    /** True if the global cell currently holds a wire voxel (free store or a device socket). */
    private static boolean cellHasWire(World world, int gx, int gy, int gz) {
        BlockPos bp = new BlockPos(Math.floorDiv(gx, 16), Math.floorDiv(gy, 16), Math.floorDiv(gz, 16));
        int cx = Math.floorMod(gx, 16), cy = Math.floorMod(gy, 16), cz = Math.floorMod(gz, 16);
        if (ReeWireManager.INSTANCE.isBlocked(world, gx, gy, gz)) return true; // wire or a part body
        TileEntity te = world.getTileEntity(bp);
        if (te instanceof TileWireHostBase host) {
            for (WireVoxel v : host.wireVoxels()) {
                if (v.x() == cx && v.y() == cy && v.z() == cz) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Helpers + NBT (point A)
    // ------------------------------------------------------------------

    private static BlockPos blockOf(int[] g) {
        return new BlockPos(Math.floorDiv(g[0], 16), Math.floorDiv(g[1], 16), Math.floorDiv(g[2], 16));
    }
    private static int cell(int g) { return Math.floorMod(g, 16); }
    private static int clampCell(int c) { return Math.min(15, Math.max(0, c)); }

    private static int[] getA(ItemStack s) {
        NBTTagCompound t = s.getTagCompound();
        if (t == null || !t.hasKey("ax")) return null;
        return new int[]{t.getInteger("ax"), t.getInteger("ay"), t.getInteger("az")};
    }
    private static void setA(ItemStack s, int[] g) {
        NBTTagCompound t = s.getTagCompound();
        if (t == null) { t = new NBTTagCompound(); s.setTagCompound(t); }
        t.setInteger("ax", g[0]); t.setInteger("ay", g[1]); t.setInteger("az", g[2]);
    }
    private static void clearA(ItemStack s) {
        NBTTagCompound t = s.getTagCompound();
        if (t != null) { t.removeTag("ax"); t.removeTag("ay"); t.removeTag("az"); }
    }

    private static void msg(EntityPlayer p, String s) {
        p.sendStatusMessage(new TextComponentString("[Router] " + s), true);
    }
}
