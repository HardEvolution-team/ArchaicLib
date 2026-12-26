package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.CoilWinder;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.IronMaterial;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticCore;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.MagneticModel;
import com.electrifiedded.archaiclib.haev.api.ree.magnetics.Winding;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler.Assembly;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Automatically winds a working solenoid around the connected iron core under the cursor.
 *
 * <p><b>Why this version works where the old one didn't:</b> the plan is validated against the REAL
 * detection pipeline ({@link MagneticAssembler}) <em>before</em> a single voxel touches the world —
 * the wound geometry must come back as exactly one winding with the requested turn count and two
 * live terminals, otherwise the action refuses with a reason instead of leaving an electrically dead
 * decoration. Leads are pushed beyond the assembler's wrap-classification radius (the failure that
 * used to make finished coils inert), rings hug their own slice of the core (tight fit on any
 * prism), and every ring stays electrically open at one point so no shorted turn can form.
 */
public final class ItemCoilWinder extends Item {

    private static final double PX = 1.0 / 16.0;
    private static final double REACH = 6.0;
    private static final int DEFAULT_TURNS = 3;
    private static final String NBT_TURNS = "CoilTurns";

    public ItemCoilWinder() {
        setRegistryName(Tags.MOD_ID, "coil_winder");
        setTranslationKey(Tags.MOD_ID + ".coil_winder");
        setMaxStackSize(1);
    }

    private static int turnsOf(ItemStack stack) {
        NBTTagCompound tag = stack.getTagCompound();
        return tag == null || !tag.hasKey(NBT_TURNS) ? DEFAULT_TURNS : tag.getInteger(NBT_TURNS);
    }

    private static void setTurns(ItemStack stack, int turns) {
        NBTTagCompound tag = stack.hasTagCompound() ? stack.getTagCompound() : new NBTTagCompound();
        tag.setInteger(NBT_TURNS, turns);
        stack.setTagCompound(tag);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                      EnumFacing facing, float hx, float hy, float hz) {
        if (world.isRemote) return EnumActionResult.SUCCESS;
        ItemStack stack = player.getHeldItem(hand);

        Hit hit = rayPickIron(world, player);
        if (hit == null) {
            message(player, "Aim at an iron voxel core");
            return EnumActionResult.FAIL;
        }
        MagneticCore core = coreAt(world, hit);
        if (core == null) {
            message(player, "No connected iron core found");
            return EnumActionResult.FAIL;
        }
        int maxFit = Math.max(1, ((int) Math.round(core.lengthM() / IronMaterial.VOXEL_SIZE) - 1) / 2 + 1);

        // Sneak+click CYCLES the turn count (persisted on the item); normal click WINDS with it.
        if (player.isSneaking()) {
            int next = turnsOf(stack) >= Math.min(8, maxFit) ? 1 : turnsOf(stack) + 1;
            setTurns(stack, next);
            message(player, "Turns set to " + next + " (core fits up to " + Math.min(8, maxFit) + ")");
            return EnumActionResult.SUCCESS;
        }
        int turns = Math.min(Math.max(1, turnsOf(stack)), maxFit);

        List<CoilWinder.Cell> ironCells = ironCellsOf(world, core);
        CoilWinder.Plan plan = CoilWinder.plan(core, ironCells, turns);
        if (plan == null) {
            message(player, "Core is too short for " + turns + " turn(s)");
            return EnumActionResult.FAIL;
        }

        // Whole-plan placement pre-check (conductors block; iron coexists; full blocks block).
        if (!canPlace(world, plan.path())) {
            message(player, "Coil path is blocked (needs clear cells around the whole core)");
            return EnumActionResult.FAIL;
        }

        // Dry-run: rebuild the exact detection pipeline over (existing iron ∪ planned coil) and
        // require ONE live winding with the requested turns BEFORE mutating anything.
        String problem = dryRunProblem(core, ironCells, plan, turns);
        if (problem != null) {
            message(player, "Plan rejected: " + problem);
            return EnumActionResult.FAIL;
        }

        ItemStack wire = findWire(player);
        int need = plan.wireCells();
        if (!player.capabilities.isCreativeMode && (wire.isEmpty() || wire.getCount() < need)) {
            message(player, "Need " + need + " pixel wire (have "
                    + (wire.isEmpty() ? 0 : wire.getCount()) + ")");
            return EnumActionResult.FAIL;
        }

        for (CoilWinder.Cell c : plan.path()) {
            ReeWireManager.INSTANCE.add(world, blockOf(c),
                    WireVoxel.isolatedWire(Math.floorMod(c.x(), 16),
                            Math.floorMod(c.y(), 16), Math.floorMod(c.z(), 16)));
        }
        // Only the planner's links become contacts — the ring-closure gaps stay insulated.
        for (CoilWinder.Link link : plan.links()) connect(world, link.a(), link.b());
        if (!player.capabilities.isCreativeMode) wire.shrink(need);

        double resistance = countWrapCells(core, plan) * CircuitAssembler.RESISTANCE_PER_VOXEL;
        message(player, "Wound " + plan.turns() + " turn(s): " + need + " pixels, ~"
                + String.format("%.3f Ω", resistance));
        return EnumActionResult.SUCCESS;
    }

    // ------------------------------------------------------------------
    // Dry-run validation through the real assembler
    // ------------------------------------------------------------------

    /**
     * Build (iron ∪ planned coil) as synthetic hosts, run {@link MagneticAssembler} + {@link
     * CircuitAssembler} exactly like {@code ReeNetworkManager.solve}, and report why the plan would
     * fail as a magnet (or null if it validates).
     */
    private static String dryRunProblem(MagneticCore core, List<CoilWinder.Cell> ironCells,
                                        CoilWinder.Plan plan, int requestedTurns) {
        Map<BlockPos, Set<WireVoxel>> fixture = new HashMap<>();
        for (CoilWinder.Cell c : ironCells) {
            fixture.computeIfAbsent(blockOf(c), k -> new LinkedHashSet<>())
                    .add(WireVoxel.iron(Math.floorMod(c.x(), 16), Math.floorMod(c.y(), 16),
                            Math.floorMod(c.z(), 16)));
        }
        Map<String, WireVoxelBuilder> built = new HashMap<>();
        for (CoilWinder.Cell c : plan.path()) {
            built.put(key(c), new WireVoxelBuilder(
                    WireVoxel.isolatedWire(Math.floorMod(c.x(), 16), Math.floorMod(c.y(), 16),
                            Math.floorMod(c.z(), 16))));
        }
        for (CoilWinder.Link l : plan.links()) {
            WireVoxelBuilder a = built.get(key(l.a())), b = built.get(key(l.b()));
            EnumFacing face = faceBetween(l.a(), l.b());
            if (face == null || a == null || b == null) return "internal: bad link";
            a.contact(face);
            b.contact(face.getOpposite());
        }
        for (Map.Entry<String, WireVoxelBuilder> e : built.entrySet()) {
            CoilWinder.Cell c = parseKey(e.getKey());
            fixture.computeIfAbsent(blockOf(c), k -> new LinkedHashSet<>()).add(e.getValue().build());
        }

        List<com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost> hosts = new ArrayList<>();
        for (Map.Entry<BlockPos, Set<WireVoxel>> e : fixture.entrySet()) {
            hosts.add(new FixtureHost(e.getKey(), e.getValue()));
        }
        try {
            MagneticModel mag = MagneticAssembler.assemble(hosts);
            Winding mine = null;
            for (Winding w : mag.windings()) {
                mine = w; // single-core fixture: any winding found belongs to it
                break;
            }
            if (mine == null) return "geometry would not be detected as a winding";
            if (Math.abs(Math.abs(mine.turns()) - requestedTurns) > 0.5) {
                return "detected " + Math.abs(mine.turns()) + " of " + requestedTurns + " turn(s)";
            }
            Assembly asm = CircuitAssembler.assemble(hosts, List.of(), mag.interiorCells());
            Integer na = asm.cellToNode().get(mine.keyA());
            Integer nb = asm.cellToNode().get(mine.keyB());
            if (na == null || nb == null || na.intValue() == nb.intValue()) {
                return "coil terminals would not reach the circuit";
            }
            return null;
        } catch (Exception ex) {
            return ex.getClass().getSimpleName();
        }
    }

    private record FixtureHost(BlockPos pos, Set<WireVoxel> voxels)
            implements com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost {
        @Override public BlockPos wirePos() { return pos; }
        @Override public Set<WireVoxel> wireVoxels() { return voxels; }
    }

    /** Mutable contact mask while assembling the dry-run fixture. */
    private static final class WireVoxelBuilder {
        private WireVoxel v;
        WireVoxelBuilder(WireVoxel v) { this.v = v; }
        void contact(EnumFacing f) { v = v.withContact(f); }
        WireVoxel build() { return v; }
    }

    // ------------------------------------------------------------------
    // Placement helpers
    // ------------------------------------------------------------------

    /**
     * Wind a coil around the iron core containing the given iron pixel (programmatic use: test scenes,
     * scripted builds). Returns the plan (leads are its first/last path cells) or null.
     */
    public static CoilWinder.Plan windAt(World world, BlockPos pos, int x, int y, int z, int turns) {
        MagneticCore core = coreAt(world, new Hit(pos, x, y, z));
        if (core == null) return null;
        CoilWinder.Plan plan = CoilWinder.plan(core, ironCellsOf(world, core), turns);
        if (plan == null || !canPlace(world, plan.path())) return null;
        for (CoilWinder.Cell c : plan.path()) {
            ReeWireManager.INSTANCE.add(world, blockOf(c), WireVoxel.isolatedWire(Math.floorMod(c.x(), 16),
                    Math.floorMod(c.y(), 16), Math.floorMod(c.z(), 16)));
        }
        for (CoilWinder.Link link : plan.links()) connect(world, link.a(), link.b());
        return plan;
    }

    /** Circuit key of a planner cell. */
    public static long keyOf(CoilWinder.Cell c) { return globalCell(c); }

    private static ItemStack findWire(EntityPlayer player) {
        for (ItemStack s : player.inventory.mainInventory) {
            if (s.getItem() == ReeExampleBootstrap.pixelWire) return s;
        }
        ItemStack offhand = player.getHeldItemOffhand();
        return offhand.getItem() == ReeExampleBootstrap.pixelWire ? offhand : ItemStack.EMPTY;
    }

    /** Validate the whole plan before making a single world edit, avoiding partial coils. */
    private static boolean canPlace(World world, List<CoilWinder.Cell> cells) {
        Set<Long> seen = new HashSet<>();
        for (CoilWinder.Cell c : cells) {
            long gk = globalCell(c);
            if (!seen.add(gk)) return false;
            // A cell holding ONLY an iron core pixel still accepts copper (coexistence by kind);
            // another CONDUCTOR blocks the path.
            if (ReeWireManager.INSTANCE.store(world).voxelAt(blockOf(c).toLong(),
                    Math.floorMod(c.x(), 16), Math.floorMod(c.y(), 16), Math.floorMod(c.z(), 16),
                    WireVoxel.Kind.NEUTRAL) != null) {
                return false;
            }
            BlockPos bp = blockOf(c);
            IBlockState state = world.getBlockState(bp);
            if (state.isFullCube() && !state.getBlock().isReplaceable(world, bp)) return false;
        }
        return true;
    }

    private static List<CoilWinder.Cell> ironCellsOf(World world, MagneticCore core) {
        List<CoilWinder.Cell> out = new ArrayList<>();
        for (long cellKey : core.cellKeys()) {
            BlockPos bp = BlockPos.fromLong(cellKey >> 12);
            int lx = (int) (cellKey & 0xF), ly = (int) ((cellKey >> 4) & 0xF), lz = (int) ((cellKey >> 8) & 0xF);
            out.add(new CoilWinder.Cell(bp.getX() * 16 + lx, bp.getY() * 16 + ly, bp.getZ() * 16 + lz));
        }
        return out;
    }

    /** Wrap cells carry the coil's real copper resistance (leads excluded, per the assembler). */
    private static int countWrapCells(MagneticCore core, CoilWinder.Plan plan) {
        // Every planned cell except the two lead tails sits within the wrap radius by construction.
        return Math.max(0, plan.path().size() - 2);
    }

    private static MagneticCore coreAt(World world, Hit start) {
        Map<String, CoilWinder.Cell> iron = new HashMap<>();
        for (long key : ReeWireManager.INSTANCE.store(world).positions().toLongArray()) {
            BlockPos bp = BlockPos.fromLong(key);
            for (WireVoxel v : ReeWireManager.INSTANCE.at(world, bp)) {
                if (!v.isIron()) continue;
                CoilWinder.Cell c = new CoilWinder.Cell(bp.getX() * 16 + v.x(),
                        bp.getY() * 16 + v.y(), bp.getZ() * 16 + v.z());
                iron.put(key(c), c);
            }
        }
        CoilWinder.Cell seed = new CoilWinder.Cell(start.pos().getX() * 16 + start.x(),
                start.pos().getY() * 16 + start.y(), start.pos().getZ() * 16 + start.z());
        if (!iron.containsKey(key(seed))) return null;

        List<CoilWinder.Cell> cells = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        ArrayDeque<CoilWinder.Cell> queue = new ArrayDeque<>();
        queue.add(seed);
        visited.add(key(seed));
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        while (!queue.isEmpty()) {
            CoilWinder.Cell c = queue.remove();
            cells.add(c);
            minX = Math.min(minX, c.x()); maxX = Math.max(maxX, c.x());
            minY = Math.min(minY, c.y()); maxY = Math.max(maxY, c.y());
            minZ = Math.min(minZ, c.z()); maxZ = Math.max(maxZ, c.z());
            for (int[] d : STEPS) {
                CoilWinder.Cell n = new CoilWinder.Cell(c.x() + d[0], c.y() + d[1], c.z() + d[2]);
                String k = key(n);
                if (iron.containsKey(k) && visited.add(k)) queue.add(n);
            }
        }
        int sx = maxX - minX + 1, sy = maxY - minY + 1, sz = maxZ - minZ + 1;
        double dirX = 0, dirY = 0, dirZ = 0;
        int length, crossA, crossB;
        if (sx >= sy && sx >= sz) { dirX = 1; length = sx; crossA = sy; crossB = sz; }
        else if (sy >= sz) { dirY = 1; length = sy; crossA = sx; crossB = sz; }
        else { dirZ = 1; length = sz; crossA = sx; crossB = sy; }
        double voxel = IronMaterial.VOXEL_SIZE;
        long[] keys = new long[cells.size()];
        double cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < cells.size(); i++) {
            CoilWinder.Cell c = cells.get(i);
            cx += c.x(); cy += c.y(); cz += c.z();
            keys[i] = CircuitAssembler.cellKey(blockOf(c).toLong(), Math.floorMod(c.x(), 16),
                    Math.floorMod(c.y(), 16), Math.floorMod(c.z(), 16));
        }
        return new MagneticCore(0, cx / cells.size(), cy / cells.size(), cz / cells.size(),
                dirX, dirY, dirZ, length * voxel, crossA * crossB * voxel * voxel,
                cells.size() * voxel * voxel * voxel, keys);
    }

    private record Hit(BlockPos pos, int x, int y, int z) {}

    private static Hit rayPickIron(World world, EntityPlayer player) {
        // Shared tangible-wire picker: the core pixel under the crosshair, however it sits.
        WireTargeting.Hit hit = WireTargeting.pick(world, player, REACH);
        if (hit == null || !hit.voxel().isIron()) return null;
        return new Hit(hit.pos(), hit.x(), hit.y(), hit.z());
    }

    private static void connect(World world, CoilWinder.Cell a, CoilWinder.Cell b) {
        EnumFacing face = faceBetween(a, b);
        if (face == null) return; // not a direct conductor segment
        BlockPos pa = blockOf(a), pb = blockOf(b);
        WireStore store = ReeWireManager.INSTANCE.store(world);
        WireVoxel va = store.voxelAt(pa.toLong(), Math.floorMod(a.x(), 16),
                Math.floorMod(a.y(), 16), Math.floorMod(a.z(), 16), WireVoxel.Kind.NEUTRAL);
        WireVoxel vb = store.voxelAt(pb.toLong(), Math.floorMod(b.x(), 16),
                Math.floorMod(b.y(), 16), Math.floorMod(b.z(), 16), WireVoxel.Kind.NEUTRAL);
        if (va != null && vb != null) ReeWireManager.INSTANCE.connect(world, pa, va, pb, vb, face);
    }

    private static EnumFacing faceBetween(CoilWinder.Cell a, CoilWinder.Cell b) {
        int dx = b.x() - a.x(), dy = b.y() - a.y(), dz = b.z() - a.z();
        if (dx == 1 && dy == 0 && dz == 0) return EnumFacing.EAST;
        if (dx == -1 && dy == 0 && dz == 0) return EnumFacing.WEST;
        if (dx == 0 && dy == 1 && dz == 0) return EnumFacing.UP;
        if (dx == 0 && dy == -1 && dz == 0) return EnumFacing.DOWN;
        if (dx == 0 && dy == 0 && dz == 1) return EnumFacing.SOUTH;
        if (dx == 0 && dy == 0 && dz == -1) return EnumFacing.NORTH;
        return null;
    }

    private static final int[][] STEPS = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
    private static String key(CoilWinder.Cell c) { return c.x() + "," + c.y() + "," + c.z(); }
    private static CoilWinder.Cell parseKey(String k) {
        String[] p = k.split(",");
        return new CoilWinder.Cell(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
    }
    private static long globalCell(CoilWinder.Cell c) {
        return CircuitAssembler.cellKey(blockOf(c).toLong(), Math.floorMod(c.x(), 16),
                Math.floorMod(c.y(), 16), Math.floorMod(c.z(), 16));
    }
    private static BlockPos blockOf(CoilWinder.Cell c) {
        return new BlockPos(Math.floorDiv(c.x(), 16), Math.floorDiv(c.y(), 16), Math.floorDiv(c.z(), 16));
    }
    private static void message(EntityPlayer p, String text) {
        p.sendStatusMessage(new TextComponentString("[Coil Winder] " + text), true);
    }
}
