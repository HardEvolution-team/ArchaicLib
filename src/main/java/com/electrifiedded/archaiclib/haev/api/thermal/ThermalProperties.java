package com.electrifiedded.archaiclib.haev.api.thermal;

import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;

/**
 * How a material responds to a temperature difference — its thermal inertia. A single dimensionless
 * <em>response rate</em> {@code k} (per tick) drives Newton's law of cooling in {@link ThermalMath}:
 * a high {@code k} means the item snaps to its surroundings quickly (thin metal), a low {@code k}
 * means it holds its temperature (a bucket of water, a wool block). This is deliberately a lumped
 * single parameter rather than real heat-capacity × mass — the point is believable pacing, not a
 * physics engine.
 *
 * <p>{@link #forItem} classifies any item into one of a few bands by its block material / type, so
 * every item in the game gets a sensible rate without a giant hand-authored table.
 */
public record ThermalProperties(double responseRate) {

    /** Fast: thin metal, tools — reaches ambient in a few seconds. */
    public static final ThermalProperties FAST = new ThermalProperties(0.06);
    /** Default for a generic item — tens of seconds to equilibrate. */
    public static final ThermalProperties MEDIUM = new ThermalProperties(0.02);
    /** Slow: water, wool, wood, stone — holds temperature for a long while. */
    public static final ThermalProperties SLOW = new ThermalProperties(0.008);

    public ThermalProperties {
        if (responseRate <= 0 || responseRate > 1) {
            throw new IllegalArgumentException("responseRate must be in (0,1]: " + responseRate);
        }
    }

    /**
     * The thermal band for an item, inferred from its type/material: metals conduct fast, insulating
     * or high-mass materials (wool, wood, stone, water) are slow, everything else is medium.
     */
    public static ThermalProperties forItem(Item item) {
        if (item instanceof ItemBlock ib) {
            Block block = ib.getBlock();
            Material m = block.getDefaultState().getMaterial();
            if (m == Material.IRON) return FAST;
            if (m == Material.CLOTH || m == Material.WOOD || m == Material.ROCK
                    || m == Material.WATER || m == Material.GROUND || m == Material.SAND) {
                return SLOW;
            }
            return MEDIUM;
        }
        // Bare metals (ingots) and tools conduct quickly; a water bucket holds its temperature.
        String path = item.getRegistryName() != null ? item.getRegistryName().getPath() : "";
        if (path.contains("ingot") || path.contains("nugget") || path.contains("_axe")
                || path.contains("_pickaxe") || path.contains("_sword") || path.contains("_shovel")
                || path.contains("_hoe")) {
            return FAST;
        }
        if (path.contains("water_bucket") || path.contains("wool")) return SLOW;
        return MEDIUM;
    }
}

