package com.electrifiedded.archaiclib.haev.tool;

import com.electrifiedded.archaiclib.haev.api.multiblock.io.CapturedStructure;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Scans a wand's box selection and produces a normalized {@link CapturedStructure}
 * (requirement §2.1). Steps:
 * <ol>
 *   <li>Read every block in the A–B box.</li>
 *   <li>Normalize each position relative to the controller and de-rotate by the controller's
 *       facing → canonical (facing-NORTH) coordinates, so X is "right of front", etc.</li>
 *   <li>Group identical blockstates into one symbol; states differing only in an
 *       ignored property collapse together, otherwise they become distinct symbols.</li>
 *   <li>Air becomes {@code ANY} by default, or strict {@code AIR} when the wand's option is set.</li>
 *   <li>Warn when the same block ends up split across multiple symbols (§2.3).</li>
 * </ol>
 */
public final class StructureCapture {

    private StructureCapture() {}

    /** De-rotate a world offset by {@code facing} into canonical (NORTH) coordinates. */
    public static void inverseRotate(int x, int z, EnumFacing facing, int[] out) {
        switch (facing) {
            case NORTH: out[0] = x;  out[1] = z;  break;
            case EAST:  out[0] = z;  out[1] = -x; break;
            case SOUTH: out[0] = -x; out[1] = -z; break;
            case WEST:  out[0] = -z; out[1] = x;  break;
            default:    out[0] = x;  out[1] = z;  break;
        }
    }

    public static CapturedStructure capture(World world, BlockPos a, BlockPos b,
                                            BlockPos controller, EnumFacing facing,
                                            boolean strictAir, Set<String> ignoredProps,
                                            Iterable<WandData.Port> ports) {
        int minX = Math.min(a.getX(), b.getX()), maxX = Math.max(a.getX(), b.getX());
        int minY = Math.min(a.getY(), b.getY()), maxY = Math.max(a.getY(), b.getY());
        int minZ = Math.min(a.getZ(), b.getZ()), maxZ = Math.max(a.getZ(), b.getZ());

        // First pass: canonical bounding box (rotation may swap X/Z extents).
        int[] r = new int[2];
        int cxMin = Integer.MAX_VALUE, cxMax = Integer.MIN_VALUE;
        int czMin = Integer.MAX_VALUE, czMax = Integer.MIN_VALUE;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                inverseRotate(x - controller.getX(), z - controller.getZ(), facing, r);
                cxMin = Math.min(cxMin, r[0]); cxMax = Math.max(cxMax, r[0]);
                czMin = Math.min(czMin, r[1]); czMax = Math.max(czMax, r[1]);
            }
        }
        int cyMin = minY - controller.getY(), cyMax = maxY - controller.getY();

        CapturedStructure out = new CapturedStructure();
        out.sizeX = cxMax - cxMin + 1;
        out.sizeY = cyMax - cyMin + 1;
        out.sizeZ = czMax - czMin + 1;
        out.ctrlX = -cxMin; out.ctrlY = -cyMin; out.ctrlZ = -czMin;
        out.aisles = new char[out.sizeZ][out.sizeY][out.sizeX];
        for (char[][] slice : out.aisles) for (char[] row : slice) java.util.Arrays.fill(row, '?');

        // Symbol assignment.
        Map<String, Character> sigToSymbol = new LinkedHashMap<>();
        Map<Character, String> symbolBlock = new LinkedHashMap<>();
        SymbolAllocator alloc = new SymbolAllocator();
        BlockPos.MutableBlockPos cur = new BlockPos.MutableBlockPos();

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cur.setPos(x, y, z);
                    IBlockState state = world.getBlockState(cur);
                    inverseRotate(x - controller.getX(), z - controller.getZ(), facing, r);
                    int cx = r[0] - cxMin, cy = y - controller.getY() - cyMin, cz = r[1] - czMin;
                    int row = (out.sizeY - 1) - cy; // row 0 = top

                    boolean isController = (x == controller.getX() && y == controller.getY() && z == controller.getZ());
                    boolean air = state.getMaterial() == net.minecraft.block.material.Material.AIR;

                    char symbol;
                    if (isController) {
                        symbol = alloc.reserveController();
                        out.controllerSymbol = symbol;
                        registerLegend(out, symbol, state, ignoredProps, false, false);
                    } else if (air) {
                        String sig = strictAir ? "#air" : "#any";
                        symbol = sigToSymbol.computeIfAbsent(sig, k -> alloc.next());
                        registerLegend(out, symbol, state, ignoredProps, true, strictAir);
                    } else {
                        String sig = signature(state, ignoredProps);
                        symbol = sigToSymbol.computeIfAbsent(sig, k -> alloc.next());
                        registerLegend(out, symbol, state, ignoredProps, false, false);
                        symbolBlock.put(symbol, regName(state));
                    }
                    out.aisles[cz][row][cx] = symbol;
                }
            }
        }

        // §2.3 warning: same block registry name split across multiple symbols.
        Map<String, Integer> blockSymbolCount = new LinkedHashMap<>();
        for (String block : symbolBlock.values()) {
            blockSymbolCount.merge(block, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> e : blockSymbolCount.entrySet()) {
            if (e.getValue() > 1) {
                out.warnings.add("Block '" + e.getKey() + "' produced " + e.getValue()
                        + " distinct symbols (differing blockstate properties). "
                        + "Mark a property as ignored if they should be one symbol.");
            }
        }

        // Ports → canonical offsets.
        if (ports != null) {
            for (WandData.Port port : ports) {
                inverseRotate(port.pos.getX() - controller.getX(),
                        port.pos.getZ() - controller.getZ(), facing, r);
                out.ports.add(new CapturedStructure.PortSpec(
                        r[0], port.pos.getY() - controller.getY(), r[1], port.role));
            }
        }
        return out;
    }

    private static void registerLegend(CapturedStructure out, char symbol, IBlockState state,
                                       Set<String> ignoredProps, boolean air, boolean strictAir) {
        if (out.legend.containsKey(symbol)) return;
        CapturedStructure.Legend legend = new CapturedStructure.Legend();
        if (air) {
            legend.type = strictAir ? CapturedStructure.Type.AIR : CapturedStructure.Type.ANY;
        } else {
            legend.type = CapturedStructure.Type.EXACT;
            legend.block = regName(state);
            for (Map.Entry<IProperty<?>, Comparable<?>> e : state.getProperties().entrySet()) {
                if (ignoredProps != null && ignoredProps.contains(e.getKey().getName())) continue;
                legend.properties.put(e.getKey().getName(), String.valueOf(e.getValue()));
            }
        }
        out.legend.put(symbol, legend);
    }

    private static String signature(IBlockState state, Set<String> ignoredProps) {
        StringBuilder sb = new StringBuilder(regName(state));
        for (Map.Entry<IProperty<?>, Comparable<?>> e : state.getProperties().entrySet()) {
            if (ignoredProps != null && ignoredProps.contains(e.getKey().getName())) continue;
            sb.append('|').append(e.getKey().getName()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private static String regName(IBlockState state) {
        return state.getBlock().getRegistryName() == null
                ? state.getBlock().toString() : state.getBlock().getRegistryName().toString();
    }

    /** Allocates readable symbols, skipping space/quotes; reserves one for the controller. */
    private static final class SymbolAllocator {
        private static final String POOL = "ABDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        private int i = 0;
        private boolean controllerTaken = false;

        char reserveController() { controllerTaken = true; return 'C'; }

        char next() {
            while (i < POOL.length()) {
                char c = POOL.charAt(i++);
                if (controllerTaken && c == 'C') continue;
                return c;
            }
            throw new IllegalStateException("ran out of symbols (>" + POOL.length() + " unique blocks)");
        }
    }
}
