package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireRouter;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;
import java.util.Locale;

/**
 * The wire spool — a finite-budget tool that lays physical insulated strands between two points,
 * <b>including from wire to wire</b>: clicking an existing strand targets THE STRAND (wire voxels
 * are tangible via {@link WireTargeting}), so strands can be pulled starting at any laid end and
 * finished by clicking another run — the joins become deliberate reciprocal-contact splices.
 *
 * <p><b>Behaviour (spec §3):</b> a fresh spool holds {@link #SPOOL_METERS} = 10 m stored as an NBT
 * double ({@code Wire.meters}) — not durability-bar semantics. <b>Shift + right-click</b> records
 * an anchor at the exact sub-block hit vector; a second <b>shift + right-click</b> lays the strand.
 * Clicking the same cell again cancels the anchor.
 *
 * <p><b>Path geometry:</b> the voxel-traversal option — an A* walk over the global 1-pixel lattice
 * ({@link WireRouter}) biased toward straight runs, snapping onto the {@code WireVoxel}/
 * {@code CircuitAssembler} machinery directly.
 *
 * <p><b>Length accounting:</b> the strand's real occupied path is billed — each A* step is one face
 * move of exactly one pixel — deducted up front; an insufficient spool refuses outright and reports
 * how much is missing. No auto-fusion: only consecutive segments of the SAME strand (and the two
 * explicit splice joints the player clicked onto) ever get reciprocal contacts.
 */
public class ItemWireSpool extends Item {

    /** Metres of wire on a fresh spool. */
    public static final double SPOOL_METERS = 10.0;
    /** Metres of wire on a full reel (hundreds-of-metres runs). */
    public static final double REEL_METERS = 500.0;
    /** Interaction reach for wire targeting (matches the vanilla block reach). */
    private static final double REACH = 6.0;
    /** Step budget cap for the A* route — a hopeless route fails instead of hanging. */
    private static final int MAX_EXPANSIONS = 65536;
    private static final String NBT_KEY = "Wire";
    private static final double PX = 1.0 / 16.0;

    private final double capacityMeters;
    /** Bare (uninsulated) copper: every touching face conducts; exposed to arcs/water/bodies. */
    private boolean bare;

    public ItemWireSpool bare() { this.bare = true; return this; }

    /** Set by the lay call so the static path code knows which strand kind to place. */
    private static final ThreadLocal<Boolean> LAYING_BARE = ThreadLocal.withInitial(() -> false);

    public ItemWireSpool(String name, double capacityMeters) {
        setRegistryName(Tags.MOD_ID, name);
        setTranslationKey(Tags.MOD_ID + "." + name);
        setMaxStackSize(1);
        this.capacityMeters = capacityMeters;
    }

    // ------------------------------------------------------------------
    // Targeting: wires are tangible — both entry points resolve through WireTargeting
    // ------------------------------------------------------------------

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                      EnumFacing facing, float hx, float hy, float hz) {
        if (!player.isSneaking()) return EnumActionResult.PASS;
        if (world.isRemote) return EnumActionResult.SUCCESS;

        ItemStack stack = player.getHeldItem(hand);
        Vec3d blockHitVec = new Vec3d(pos.getX() + hx, pos.getY() + hy, pos.getZ() + hz);
        double blockDistSq = player.getPositionEyes(1.0F).squareDistanceTo(blockHitVec);

        // If the click actually landed on a wire voxel nearer than the block face, target THE WIRE:
        // nudge the point a hair inside its voxel so it resolves to that exact cell.
        WireTargeting.Hit wh = WireTargeting.pick(world, player, REACH);
        if (wh != null && WireTargeting.distanceSqFrom(player, wh) <= blockDistSq) {
            return proceed(player, world, stack, inward(wh));
        }
        // Otherwise anchor on the clicked surface's AIR-side cell (not inside the block itself).
        Vec3d surface = new Vec3d(
                pos.getX() + hx + facing.getXOffset() * PX * 0.25,
                pos.getY() + hy + facing.getYOffset() * PX * 0.25,
                pos.getZ() + hz + facing.getZOffset() * PX * 0.25);
        return proceed(player, world, stack, surface);
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (!player.isSneaking()) return super.onItemRightClick(world, player, hand);
        if (!world.isRemote) {
            // Vanilla never calls onItemUse when the ray misses all blocks — but a strand floating
            // in open air is still a valid target. Catch those clicks here.
            WireTargeting.Hit wh = WireTargeting.pick(world, player, REACH);
            if (wh != null) {
                return new ActionResult<>(proceed(player, world, stack, inward(wh)), stack);
            }
        }
        return super.onItemRightClick(world, player, hand);
    }

    /**
     * A point a hair INSIDE the picked voxel: the raw hit vector sits exactly on the AABB boundary
     * between two cells, so flooring it could pick the neighbour. Nudging against the entry face
     * pins the point to the clicked voxel.
     */
    private static Vec3d inward(WireTargeting.Hit wh) {
        double e = PX * 0.05;
        return new Vec3d(
                wh.hitVec().x - wh.face().getXOffset() * e,
                wh.hitVec().y - wh.face().getYOffset() * e,
                wh.hitVec().z - wh.face().getZOffset() * e);
    }

    // ------------------------------------------------------------------
    // Anchor / lay state machine
    // ------------------------------------------------------------------

    private EnumActionResult proceed(EntityPlayer player, World world, ItemStack stack, Vec3d point) {
        NBTTagCompound s = state(stack);
        if (!hasAnchor(s)) {
            s.setDouble("ax", point.x); s.setDouble("ay", point.y); s.setDouble("az", point.z);
            msg(player, "message." + Tags.MOD_ID + ".spool_anchor",
                    String.format(Locale.ROOT, "%.3f", remainingMeters(stack)));
            return EnumActionResult.SUCCESS;
        }

        Vec3d anchor = new Vec3d(s.getDouble("ax"), s.getDouble("ay"), s.getDouble("az"));
        s.removeTag("ax"); s.removeTag("ay"); s.removeTag("az");

        int[] start = pixelOf(anchor.x, anchor.y, anchor.z);
        int[] end = pixelOf(point.x, point.y, point.z);
        if (start[0] == end[0] && start[1] == end[1] && start[2] == end[2]) {
            msg(player, "message." + Tags.MOD_ID + ".spool_cancel");
            return EnumActionResult.SUCCESS;
        }

        LAYING_BARE.set(bare);
        LayResult r;
        try {
            r = layStrand(world, start, end, remainingMeters(stack));
        } finally {
            LAYING_BARE.set(false);
        }
        switch (r.status) {
            case NO_PATH -> msg(player, "message." + Tags.MOD_ID + ".spool_no_path");
            case BLOCKED -> msg(player, "message." + Tags.MOD_ID + ".spool_blocked");
            case TOO_CLOSE -> msg(player, "message." + Tags.MOD_ID + ".spool_cancel");
            case INSUFFICIENT -> msg(player, "message." + Tags.MOD_ID + ".spool_short",
                    String.format(Locale.ROOT, "%.3f", r.lengthM - r.budget()));
            case LAID -> {
                if (!player.capabilities.isCreativeMode) {
                    s.setDouble("meters", remainingMeters(stack) - r.lengthM);
                }
                msg(player, "message." + Tags.MOD_ID + ".spool_laid",
                        String.format(Locale.ROOT, "%.3f", r.lengthM),
                        String.format(Locale.ROOT, "%.3f", remainingMeters(stack)));
            }
        }
        return r.status == LayStatus.LAID ? EnumActionResult.SUCCESS : EnumActionResult.FAIL;
    }

    // ------------------------------------------------------------------
    // NBT state (remaining metres + optional anchor)
    // ------------------------------------------------------------------

    private static NBTTagCompound state(ItemStack stack) {
        NBTTagCompound root = stack.getTagCompound();
        NBTTagCompound s = root == null ? null : root.getCompoundTag(NBT_KEY);
        if (s == null || !s.hasKey("meters")) {
            if (s == null) s = new NBTTagCompound();
            double cap = stack.getItem() instanceof ItemWireSpool spool
                    ? spool.capacityMeters : SPOOL_METERS;
            if (!s.hasKey("meters")) s.setDouble("meters", cap);
            if (root == null) root = new NBTTagCompound();
            root.setTag(NBT_KEY, s);
            stack.setTagCompound(root);
        }
        return s;
    }

    public static double remainingMeters(ItemStack stack) {
        NBTTagCompound root = stack.getTagCompound();
        NBTTagCompound s = root == null ? null : root.getCompoundTag(NBT_KEY);
        if (s == null || !s.hasKey("meters")) {
            return stack.getItem() instanceof ItemWireSpool spool ? spool.capacityMeters : SPOOL_METERS;
        }
        return s.getDouble("meters");
    }

    private static boolean hasAnchor(NBTTagCompound s) { return s.hasKey("ax"); }

    // ------------------------------------------------------------------
    // Strand laying with explicit splice joints
    // ------------------------------------------------------------------

    private enum LayStatus { LAID, NO_PATH, BLOCKED, TOO_CLOSE, INSUFFICIENT }

    private record LayResult(LayStatus status, double lengthM, double budget) {}

    /**
     * Route, pre-check, place and splice in one all-or-nothing pass. Nothing touches the world
     * unless every check — budget included — has passed.
     *
     * <p>Splice rule: if the start or end cell already holds a CONDUCTOR (the player deliberately
     * clicked an existing strand or a machine-adjacent run), that endpoint voxel is NOT overwritten
     * — the path is trimmed to stop beside it and the joint is connected with one reciprocal
     * contact pair. This is the only way two independently-laid strands ever join.
     */
    private static LayResult layStrand(World world, int[] start, int[] end, double budget) {
        ReeWireManager mgr = ReeWireManager.INSTANCE;
        WireStore store = mgr.store(world);

        WireVoxel startV = conductorAt(store, start);
        WireVoxel endV = conductorAt(store, end);
        // Device sockets live on TILES, not in the store — they join by exposing our side's face
        // toward them (sockets already expose all faces).
        boolean startTile = startV == null && hasTileVoxel(world, start);
        boolean endTile = endV == null && hasTileVoxel(world, end);

        List<int[]> path = WireRouter.route(start, end, new PixelGrid(world, mgr), MAX_EXPANSIONS);
        if (path.isEmpty()) return new LayResult(LayStatus.NO_PATH, 0, budget);

        // Trim joined endpoints off the laid path (their cells stay owned by the existing runs —
        // store conductors OR device-tile sockets).
        if ((startV != null || startTile) && path.size() > 0) path = path.subList(1, path.size());
        if ((endV != null || endTile) && path.size() > 0) path = path.subList(0, path.size() - 1);
        if (path.isEmpty()) return new LayResult(LayStatus.TOO_CLOSE, 0, budget);

        // Pre-check every cell so refusal is all-or-nothing (conductors only; iron coexists).
        for (int[] p : path) {
            BlockPos bp = blockOf(p);
            if (store.voxelAt(bp.toLong(), mod(p[0]), mod(p[1]), mod(p[2]), WireVoxel.Kind.NEUTRAL) != null) {
                return new LayResult(LayStatus.BLOCKED, 0, budget);
            }
        }

        double needed = Math.max(1, path.size() - 1) * WireMaterial.VOXEL_SIZE_M;
        if (needed > budget + 1e-9) return new LayResult(LayStatus.INSUFFICIENT, needed, budget);

        // ---- mutate the world (all checks passed) ----
        List<int[]> laid = new java.util.ArrayList<>(path.size());
        for (int[] p : path) {
            BlockPos bp = blockOf(p);
            mgr.add(world, bp, LAYING_BARE.get() ? WireVoxel.bareWire(mod(p[0]), mod(p[1]), mod(p[2]))
                    : WireVoxel.isolatedWire(mod(p[0]), mod(p[1]), mod(p[2])));
            laid.add(p);
        }
        // Chain the laid cells with reciprocal contacts.
        for (int i = 1; i < laid.size(); i++) {
            splice(world, store, laid.get(i - 1), laid.get(i));
        }
        // Explicit splice joints onto whatever the player clicked (store conductors).
        int joined = 0;
        if (startV != null && splice(world, store, start, laid.get(0))) joined++;
        if (endV != null && splice(world, store, laid.get(laid.size() - 1), end)) joined++;
        // Device joints: ANY socket the two end cells touch gets connected (sockets expose all
        // faces; our side's contact is added here). This covers both precise pin clicks and
        // strands terminated against the device body next to the pin.
        joined += autoJoinDevices(world, store, laid);

        com.electrifiedded.archaiclib.haev.api.ree.wire.WireSavedData.forWorld(world).strands().register(laid);
        com.electrifiedded.archaiclib.haev.HaevModule.LOGGER.info(
                "[REE-spool] laid {} cells ({} -> {}); storeJoints={} tileJoints={}",
                laid.size(), fmt(start), fmt(end), (startV != null || endV != null), joined);
        return new LayResult(LayStatus.LAID, needed, budget);
    }

    /**
     * The world as the pixel router sees it: a cell is free if no wire owns it and it is clear of the
     * block's real collision shape (slabs, stairs, fences, panes — not just full cubes), so a strand
     * never runs inside a block. Cells lying against a surface are a little cheaper, so the strand
     * runs along walls and floors like a laid cable instead of across the open air.
     */
    static final class PixelGrid implements WireRouter.Grid {
        private static final double HUG_COST = 0.9;
        private final World world;
        private final ReeWireManager mgr;
        private final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<List<AxisAlignedBB>> shapes =
                new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
        private final BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();

        PixelGrid(World world, ReeWireManager mgr) { this.world = world; this.mgr = mgr; }

        /** Collision boxes of a block in local coordinates (cached for the search). */
        private List<AxisAlignedBB> shape(int bx, int by, int bz) {
            long k = mp.setPos(bx, by, bz).toLong();
            List<AxisAlignedBB> s = shapes.get(k);
            if (s != null) return s;
            mp.setPos(bx, by, bz);
            if (by < 0 || by >= world.getHeight() || !world.isBlockLoaded(mp)) {
                s = List.of(Block.FULL_BLOCK_AABB);
            } else {
                net.minecraft.block.state.IBlockState st = world.getBlockState(mp);
                if (st.getMaterial() == net.minecraft.block.material.Material.AIR) {
                    s = List.of();
                } else {
                    List<AxisAlignedBB> out = new java.util.ArrayList<>();
                    BlockPos imm = mp.toImmutable();
                    st.addCollisionBoxToList(world, imm, Block.FULL_BLOCK_AABB.offset(imm), out, null, false);
                    for (int i = 0; i < out.size(); i++) out.set(i, out.get(i).offset(-bx, -by, -bz));
                    s = out;
                }
            }
            shapes.put(k, s);
            return s;
        }

        /** Whether the pixel cell (its slightly shrunk cube) overlaps the block's collision shape. */
        private boolean inside(int gx, int gy, int gz) {
            int bx = Math.floorDiv(gx, 16), by = Math.floorDiv(gy, 16), bz = Math.floorDiv(gz, 16);
            List<AxisAlignedBB> s = shape(bx, by, bz);
            if (s.isEmpty()) return false;
            double e = 0.004;
            double x0 = Math.floorMod(gx, 16) / 16.0 + e, y0 = Math.floorMod(gy, 16) / 16.0 + e,
                    z0 = Math.floorMod(gz, 16) / 16.0 + e, x1 = x0 + 1 / 16.0 - 2 * e,
                    y1 = y0 + 1 / 16.0 - 2 * e, z1 = z0 + 1 / 16.0 - 2 * e;
            for (AxisAlignedBB b : s) {
                if (x1 > b.minX && x0 < b.maxX && y1 > b.minY && y0 < b.maxY && z1 > b.minZ && z0 < b.maxZ) return true;
            }
            return false;
        }

        @Override
        public boolean isFree(int gx, int gy, int gz) {
            return !inside(gx, gy, gz) && !mgr.isBlocked(world, gx, gy, gz);
        }

        @Override
        public double stepCost(int gx, int gy, int gz) {
            if (inside(gx, gy - 1, gz) || inside(gx + 1, gy, gz) || inside(gx - 1, gy, gz)
                    || inside(gx, gy, gz + 1) || inside(gx, gy, gz - 1) || inside(gx, gy + 1, gz)) return HUG_COST;
            return 1;
        }

        @Override
        public double minStepCost() { return HUG_COST; }
    }

    private static String fmt(int[] g) {
        return "(" + g[0] + "," + g[1] + "," + g[2] + ")";
    }

    /**
     * For each END cell of a freshly laid strand: find every face-adjacent DEVICE-tile conductor
     * (machine socket pixels) and expose our face toward it. Returns how many joints were made.
     * Only tile voxels qualify — player-laid strands are NEVER auto-spliced to each other
     * (insulation rule).
     */
    private static int autoJoinDevices(World world, WireStore store, List<int[]> laid) {
        if (laid.isEmpty()) return 0;
        int[] ends = laid.get(0);
        int[] end = laid.get(laid.size() - 1);
        int joined = 0;
        joined += joinAdjacentDevices(world, store, ends);
        if (!sameCellStatic(ends, end)) joined += joinAdjacentDevices(world, store, end);
        return joined;
    }

    private static boolean sameCellStatic(int[] a, int[] b) {
        return a[0] == b[0] && a[1] == b[1] && a[2] == b[2];
    }

    private static int joinAdjacentDevices(World world, WireStore store, int[] cell) {
        int joined = 0;
        for (EnumFacing f : EnumFacing.VALUES) {
            int[] n = new int[]{cell[0] + f.getXOffset(), cell[1] + f.getYOffset(), cell[2] + f.getZOffset()};
            BlockPos nbp = blockOf(n);
            java.util.Set<WireVoxel> inStore = ReeWireManager.INSTANCE.store(world).at(nbp.toLong());
            boolean tileConductor = ReeWireManager.INSTANCE.voxelsAt(world, nbp).stream()
                    .anyMatch(v -> !inStore.contains(v) && !v.isIron());
            // Part pins are store conductors, not tile sockets — recognise them explicitly so a
            // strand ending next to a pin splices onto THE CONTACT.
            boolean partPin = ReeWireManager.INSTANCE.isPin(world, n[0], n[1], n[2]);
            if (!tileConductor && !partPin) continue;
            EnumFacing back = faceBetween(cell, n);
            WireVoxel ours = conductorAt(store, cell);
            if (back == null || ours == null || ours.connects(back)) continue;
            if (ReeWireManager.INSTANCE.expose(world, blockOf(cell), ours, back)) joined++;
        }
        return joined;
    }

    /** Whether a global cell holds a wire voxel from a device TILE (not from the player store). */
    private static boolean hasTileVoxel(World world, int[] g) {
        BlockPos bp = blockOf(g);
        java.util.Set<WireVoxel> inStore = ReeWireManager.INSTANCE.store(world).at(bp.toLong());
        return ReeWireManager.INSTANCE.voxelsAt(world, bp).stream().anyMatch(v -> !inStore.contains(v) && !v.isIron());
    }

    /** Connect the conductor voxels of two face-adjacent global cells (reciprocal contacts). */
    private static boolean splice(World world, WireStore store, int[] a, int[] b) {
        WireVoxel va = conductorAt(store, a);
        WireVoxel vb = conductorAt(store, b);
        if (va == null || vb == null) return false;
        EnumFacing face = faceBetween(a, b);
        if (face == null) return false;
        return ReeWireManager.INSTANCE.connect(world, blockOf(a), va, blockOf(b), vb, face);
    }

    private static WireVoxel conductorAt(WireStore store, int[] g) {
        return store.voxelAt(blockOf(g).toLong(), mod(g[0]), mod(g[1]), mod(g[2]), WireVoxel.Kind.NEUTRAL);
    }

    /** The face direction from global pixel cell {@code a} to face-adjacent {@code b}. */
    private static EnumFacing faceBetween(int[] a, int[] b) {
        int dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        if (dx == 1) return EnumFacing.EAST;
        if (dx == -1) return EnumFacing.WEST;
        if (dy == 1) return EnumFacing.UP;
        if (dy == -1) return EnumFacing.DOWN;
        if (dz == 1) return EnumFacing.SOUTH;
        if (dz == -1) return EnumFacing.NORTH;
        return null;
    }

    // ------------------------------------------------------------------
    // Coordinate helpers (exact world coords <-> global pixel lattice)
    // ------------------------------------------------------------------

    /** Global pixel cell containing an exact world point: floor(coord / pixelSize). */
    private static int[] pixelOf(double x, double y, double z) {
        return new int[]{(int) Math.floor(x / PX), (int) Math.floor(y / PX), (int) Math.floor(z / PX)};
    }

    private static BlockPos blockOf(int[] g) {
        return new BlockPos(Math.floorDiv(g[0], 16), Math.floorDiv(g[1], 16), Math.floorDiv(g[2], 16));
    }

    private static int mod(int g) { return Math.floorMod(g, 16); }

    private static void msg(EntityPlayer player, String key, Object... args) {
        player.sendMessage(new net.minecraft.util.text.TextComponentTranslation(key, args));
    }
}
