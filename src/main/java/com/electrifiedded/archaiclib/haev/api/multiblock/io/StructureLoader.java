package com.electrifiedded.archaiclib.haev.api.multiblock.io;

import com.electrifiedded.archaiclib.haev.api.multiblock.IPredicate;
import com.electrifiedded.archaiclib.haev.api.multiblock.Pattern;
import com.electrifiedded.archaiclib.haev.api.multiblock.PatternBuilder;
import com.electrifiedded.archaiclib.haev.api.multiblock.PortRole;
import com.electrifiedded.archaiclib.haev.api.multiblock.impl.Predicates;
import net.minecraft.block.Block;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.items.CapabilityItemHandler;

import java.util.List;
import java.util.Map;

/**
 * Rebuilds a live {@link Pattern} from a {@link CapturedStructure} (e.g. one loaded from
 * JSON), resolving legend entries to real {@link IPredicate}s. Used by the "test"/preview
 * command (requirement §2.3) and by any controller that wants to load its pattern from a
 * data file instead of hardcoding it.
 */
public final class StructureLoader {

    private StructureLoader() {}

    public static Pattern toPattern(CapturedStructure s, List<String> warningsOut) {
        PatternBuilder b = new PatternBuilder();
        for (String[] slice : s.aisleStrings()) b.aisle(slice);

        for (Map.Entry<Character, CapturedStructure.Legend> e : s.legend.entrySet()) {
            char sym = e.getKey();
            IPredicate pred = toPredicate(e.getValue(), warningsOut);
            PortRole role = portRoleFor(s, sym);
            b.where(sym, pred, role);
        }
        b.controller(s.controllerSymbol);
        return b.build();
    }

    public static IPredicate toPredicate(CapturedStructure.Legend l, List<String> warningsOut) {
        switch (l.type) {
            case ANY: return Predicates.any();
            case AIR: return Predicates.air();
            case TAG: return Predicates.ore(l.tag);
            case CAPABILITY: {
                Capability<?> cap = capabilityByName(l.capability);
                if (cap == null) {
                    if (warningsOut != null) warningsOut.add("unknown capability '" + l.capability + "' -> matches any block");
                    return Predicates.any();
                }
                return Predicates.capability(cap);
            }
            case EXACT:
            default: {
                Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(l.block));
                if (block == null) {
                    if (warningsOut != null) warningsOut.add("unknown block '" + l.block + "' -> matches any block");
                    return Predicates.any();
                }
                return Predicates.block(block);
            }
        }
    }

    /** Small registry of well-known capability ids used in JSON legends. */
    private static Capability<?> capabilityByName(String id) {
        if (id == null) return null;
        switch (id.toLowerCase()) {
            case "energy": case "forge:energy": return CapabilityEnergy.ENERGY;
            case "item": case "items": case "item_handler": return CapabilityItemHandler.ITEM_HANDLER_CAPABILITY;
            case "fluid": case "fluids": case "fluid_handler": return CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY;
            default: return null;
        }
    }

    private static PortRole portRoleFor(CapturedStructure s, char symbol) {
        for (CapturedStructure.PortSpec port : s.ports) {
            int x = port.x + s.ctrlX, y = port.y + s.ctrlY, z = port.z + s.ctrlZ;
            int row = (s.sizeY - 1) - y;
            if (z >= 0 && z < s.aisles.length && row >= 0 && row < s.aisles[z].length
                    && x >= 0 && x < s.aisles[z][row].length && s.aisles[z][row][x] == symbol) {
                try {
                    return PortRole.valueOf(port.role.toUpperCase());
                } catch (IllegalArgumentException ignored) {
                    return PortRole.NONE;
                }
            }
        }
        return PortRole.NONE;
    }
}
