package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

/**
 * Physical mass estimates for ferromagnetic item entities. The REE treats one Minecraft block as one
 * cubic metre, so a solid iron block weighs {@code density * 1 m^3 = 7870 kg}. Smaller registered
 * iron products are fractions of that reference mass. This deliberately uses registry/OreDictionary
 * names rather than hard-coded mod items, so common iron ingots and steel items participate too.
 */
public final class MagneticItemMass {

    private MagneticItemMass() {}

    /** One cubic metre is one Minecraft block. */
    public static final double BLOCK_IRON_KG = IronMaterial.DENSITY;
    public static final double INGOT_IRON_KG = BLOCK_IRON_KG / 9.0;
    public static final double NUGGET_IRON_KG = INGOT_IRON_KG / 9.0;
    public static final double DUST_IRON_KG = INGOT_IRON_KG / 9.0;
    public static final double PLATE_IRON_KG = INGOT_IRON_KG;
    public static final double ROD_IRON_KG = INGOT_IRON_KG / 2.0;

    /** Return true for iron/steel ore-dictionary material, but not generic metal names. */
    public static boolean isFerromagnetic(ItemStack stack) {
        return materialName(stack) != null;
    }

    /** Total physical mass of the stack in kilograms, or zero for non-ferromagnetic items. */
    public static double massKg(ItemStack stack) {
        String name = materialName(stack);
        return name == null ? 0.0 : massKg(name, stack.getCount());
    }

    /**
     * Pure mass lookup for a normalized ore-dictionary/registry material key and a stack count. Kept
     * public so the physical scale can be unit-tested without initializing Minecraft's item registry.
     */
    public static double massKg(String materialKey, int count) {
        if (!isFerromagneticName(materialKey) || count <= 0) return 0.0;
        return unitMassKg(materialKey) * count;
    }

    /** First matching ore-dictionary material name, falling back to the registry path. */
    private static String materialName(ItemStack stack) {
        if (stack.isEmpty()) return null;
        for (int id : OreDictionary.getOreIDs(stack)) {
            String ore = OreDictionary.getOreName(id);
            if (isFerromagneticName(ore)) return ore;
        }
        String path = stack.getItem().getRegistryName() == null ? "" : stack.getItem().getRegistryName().getPath();
        return isFerromagneticName(path) ? path : null;
    }

    /** Field needed for a pole force equal to {@code captureFraction} of the item's weight. */
    public static double requiredFieldTesla(double massKg, double poleAreaM2, double captureFraction) {
        if (massKg <= 0 || poleAreaM2 <= 0 || captureFraction <= 0) return 0;
        return Math.sqrt(2.0 * massKg * 9.80665 * captureFraction * IronMaterial.MU0 / poleAreaM2);
    }

    /**
     * Flux density required at the core pole to capture an item at {@code distanceM}. The local field
     * requirement comes from balancing {@code F=B²A/(2μ0)} against a fraction of its weight; the
     * pole field is then increased by the inverse of {@link Magnetics#poleField}'s 1/r³ falloff.
     */
    public static double requiredPoleFluxTesla(double massKg, double poleAreaM2,
                                               double captureFraction, double distanceM) {
        double local = requiredFieldTesla(massKg, poleAreaM2, captureFraction);
        if (local <= 0 || poleAreaM2 <= 0 || distanceM < 0) return local;
        double radius = Math.sqrt(poleAreaM2 / Math.PI);
        if (radius <= 0) return Double.POSITIVE_INFINITY;
        double ratio = Math.max(distanceM, radius) / radius;
        return local * ratio * ratio * ratio;
    }

    /** Current needed for a solenoid pole field, before saturation: {@code B = μ0 μr N I / L}. */
    public static double requiredCurrentAmps(double fieldTesla, double turns, double lengthM, double muR) {
        if (lengthM <= 0 || Math.abs(turns) <= 0 || muR <= 0) return Double.POSITIVE_INFINITY;
        return Math.abs(fieldTesla) * lengthM / (IronMaterial.MU0 * muR * Math.abs(turns));
    }

    private static boolean isFerromagneticName(String name) {
        if (name == null) return false;
        String n = name.toLowerCase();
        return n.contains("iron") || n.contains("steel") || n.contains("magnetite") || n.contains("hematite");
    }

    private static double unitMassKg(String name) {
        String n = name.toLowerCase();
        if (n.contains("block") || n.contains("ore")) return BLOCK_IRON_KG;
        if (n.contains("nugget")) return NUGGET_IRON_KG;
        if (n.contains("dust")) return DUST_IRON_KG;
        if (n.contains("rod") || n.contains("stick")) return ROD_IRON_KG;
        if (n.contains("plate")) return PLATE_IRON_KG;
        // An ingot is the conservative and explicit fallback for unknown iron products.
        return INGOT_IRON_KG;
    }
}
