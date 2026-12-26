package com.electrifiedded.archaiclib.haev.api.multiblock;

import net.minecraft.util.math.BlockPos;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * A concrete block layout for previewing (as opposed to the runtime {@link
 * com.electrifiedded.archaiclib.haev.api.multiblock.Pattern}, which matches predicates). Adapted from GregTech's
 * {@code MultiblockShapeInfo}: describes exactly which block sits at each position so the 3D
 * preview can build a fake world.
 *
 * <p>Aisle convention matches the rest of this mod: {@code aisles[z][row][x]}, row 0 = top
 * (highest Y). Positions are relative, min-corner at (0,0,0).
 */
public final class MultiblockShapeInfo {

    private final Map<BlockPos, BlockInfo> blocks;
    private final int sizeX, sizeY, sizeZ;
    private final BlockPos controllerCell; // grid pos of the controller symbol, or null

    private MultiblockShapeInfo(Map<BlockPos, BlockInfo> blocks, int sizeX, int sizeY, int sizeZ,
                                BlockPos controllerCell) {
        this.blocks = blocks;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.controllerCell = controllerCell;
    }

    /**
     * A copy without the cells whose block matches {@code drop} (e.g. a core that a shader replaces).
     * The bounding box and controller cell are kept, so the shape stays aligned with the original.
     */
    public MultiblockShapeInfo without(java.util.function.Predicate<BlockInfo> drop) {
        Map<BlockPos, BlockInfo> kept = new LinkedHashMap<>();
        for (Map.Entry<BlockPos, BlockInfo> e : blocks.entrySet()) {
            if (!drop.test(e.getValue())) kept.put(e.getKey(), e.getValue());
        }
        return new MultiblockShapeInfo(kept, sizeX, sizeY, sizeZ, controllerCell);
    }

    /**
     * A copy with every cell's block passed through {@code fn} (e.g. swap a tier-dependent part for a
     * preview variant). Cells mapped to {@code null} / {@link BlockInfo#EMPTY} are dropped; box and
     * controller cell are kept.
     */
    public MultiblockShapeInfo map(java.util.function.UnaryOperator<BlockInfo> fn) {
        Map<BlockPos, BlockInfo> out = new LinkedHashMap<>();
        for (Map.Entry<BlockPos, BlockInfo> e : blocks.entrySet()) {
            BlockInfo v = fn.apply(e.getValue());
            if (v != null && v != BlockInfo.EMPTY) out.put(e.getKey(), v);
        }
        return new MultiblockShapeInfo(out, sizeX, sizeY, sizeZ, controllerCell);
    }

    public Map<BlockPos, BlockInfo> getBlocks() { return blocks; }
    public int getSizeX() { return sizeX; }
    public int getSizeY() { return sizeY; }
    public int getSizeZ() { return sizeZ; }

    /** Grid position of the controller cell (min-corner origin), or null if not marked. */
    public BlockPos getControllerCell() { return controllerCell; }

    /**
     * Build a shape from aisles and a symbol→block resolver. A resolver returning {@code null}
     * or {@link BlockInfo#EMPTY} (e.g. for air) leaves that cell empty. Pass the controller
     * symbol so the auto-builder can align the shape to a placed controller ({@code 0} = none).
     */
    public static MultiblockShapeInfo fromAisles(List<String[]> aisles, Function<Character, BlockInfo> legend,
                                                 char controllerSymbol) {
        int sizeZ = aisles.size();
        int sizeY = aisles.get(0).length;
        int sizeX = aisles.get(0)[0].length();
        Map<BlockPos, BlockInfo> map = new LinkedHashMap<>();
        BlockPos ctrl = null;
        for (int z = 0; z < sizeZ; z++) {
            String[] aisle = aisles.get(z);
            for (int row = 0; row < sizeY; row++) {
                int y = sizeY - 1 - row;
                String line = aisle[row];
                for (int x = 0; x < line.length(); x++) {
                    char c = line.charAt(x);
                    if (controllerSymbol != 0 && c == controllerSymbol) {
                        ctrl = new BlockPos(x, y, z);
                    }
                    BlockInfo info = legend.apply(c);
                    if (info != null && info != BlockInfo.EMPTY
                            && info.getBlockState().getBlock() != net.minecraft.init.Blocks.AIR) {
                        map.put(new BlockPos(x, y, z), info);
                    }
                }
            }
        }
        return new MultiblockShapeInfo(map, sizeX, sizeY, sizeZ, ctrl);
    }

    /** Overload without a controller symbol (no builder alignment). */
    public static MultiblockShapeInfo fromAisles(List<String[]> aisles, Function<Character, BlockInfo> legend) {
        return fromAisles(aisles, legend, (char) 0);
    }

    /**
     * Build a preview shape straight from a {@link Pattern} — no hand-written legend. Each cell uses
     * its predicate's {@link IPredicate#previewBlock()} (block/state predicates resolve; any/air/ore
     * resolve to nothing). Cells are shifted to non-negative box coordinates (the pattern stores them
     * controller-relative, i.e. negative for the far/bottom side) so the whole shape renders and the
     * controller cell lands at the shift origin.
     */
    public static MultiblockShapeInfo fromPattern(Pattern pattern) {
        // Collect drawable cells first, tracking the min corner.
        Map<BlockPos, BlockInfo> raw = new LinkedHashMap<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        for (int i = 0; i < pattern.cellCount(); i++) {
            IPredicate pred = pattern.predicateAt(pattern.cellSymbol(i));
            net.minecraft.block.state.IBlockState state = pred.previewState();
            if (state == null || state.getBlock() == net.minecraft.init.Blocks.AIR) continue;
            BlockPos rel = pattern.cellRelPos(i);
            raw.put(rel, new BlockInfo(state));
            minX = Math.min(minX, rel.getX());
            minY = Math.min(minY, rel.getY());
            minZ = Math.min(minZ, rel.getZ());
        }
        if (raw.isEmpty()) return new MultiblockShapeInfo(new LinkedHashMap<>(), 0, 0, 0, new BlockPos(0, 0, 0));

        Map<BlockPos, BlockInfo> map = new LinkedHashMap<>();
        for (Map.Entry<BlockPos, BlockInfo> e : raw.entrySet()) {
            map.put(e.getKey().add(-minX, -minY, -minZ), e.getValue());
        }
        // Controller is at relative (0,0,0) -> box coord (-min).
        BlockPos ctrl = new BlockPos(-minX, -minY, -minZ);
        return new MultiblockShapeInfo(map, pattern.getSizeX(), pattern.getSizeY(), pattern.getSizeZ(), ctrl);
    }

    /**
     * The distinct blocks in this shape as item stacks with counts (GregTech "parts" list).
     * Air and items that have no block form are skipped.
     */
    public List<net.minecraft.item.ItemStack> toParts() {
        Map<String, net.minecraft.item.ItemStack> byKey = new LinkedHashMap<>();
        for (BlockInfo info : blocks.values()) {
            net.minecraft.block.Block block = info.getBlockState().getBlock();
            net.minecraft.item.Item item = net.minecraft.item.Item.getItemFromBlock(block);
            if (item == net.minecraft.init.Items.AIR) continue;
            int meta = block.damageDropped(info.getBlockState()); // item damage, NOT block meta (meta encodes FACING etc.)
            net.minecraft.item.ItemStack stack = new net.minecraft.item.ItemStack(item, 1, meta);
            String key = item.getRegistryName() + "@" + meta;
            net.minecraft.item.ItemStack existing = byKey.get(key);
            if (existing == null) byKey.put(key, stack);
            else existing.grow(1);
        }
        return new java.util.ArrayList<>(byKey.values());
    }
}
