package com.electrifiedded.archaiclib.haev.api.multiblock;

import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fluent builder for {@link Pattern}. Aisle layout matches GTCEu:
 *
 * <pre>{@code
 * Pattern p = new PatternBuilder()
 *     .aisle("XXX", "XCX", "XXX")   // aisle 0 (nearest the controller front)
 *     .aisle("X X", "X X", "X X")   // aisle 1
 *     .aisle("XXX", "XSX", "XXX")   // aisle 2
 *     .where('X', Predicates.exact(casing))
 *     .where('C', Predicates.exact(controllerBlock))   // controller cell
 *     .where('S', Predicates.capability(CapabilityEnergy.ENERGY), PortRole.ENERGY_INPUT)
 *     .where(' ', Predicates.air())
 *     .controller('C')
 *     .build();
 * }</pre>
 *
 * <p>Each {@code aisle(...)} is one slice stacked along the +Z axis (depth into the front).
 * Within an aisle, string index 0 is the <b>top</b> row (highest Y) and characters run
 * left→right along +X. The {@link #controller(char)} symbol fixes the origin: after build,
 * every cell position is stored relative to it (controller = 0,0,0).
 */
public final class PatternBuilder {

    private final List<String[]> aisles = new ArrayList<>();
    private final Map<Character, IPredicate> predicates = new LinkedHashMap<>();
    private final Map<Character, PortRole> roles = new LinkedHashMap<>();
    private char controllerSymbol = 0;

    public PatternBuilder aisle(String... rows) {
        if (rows == null || rows.length == 0) {
            throw new IllegalArgumentException("aisle must have at least one row");
        }
        int width = rows[0].length();
        for (String r : rows) {
            if (r.length() != width) {
                throw new IllegalArgumentException("ragged aisle: rows must be equal length");
            }
        }
        aisles.add(rows);
        return this;
    }

    public PatternBuilder where(char symbol, IPredicate predicate) {
        return where(symbol, predicate, PortRole.NONE);
    }

    public PatternBuilder where(char symbol, IPredicate predicate, PortRole role) {
        predicates.put(symbol, predicate);
        roles.put(symbol, role == null ? PortRole.NONE : role);
        return this;
    }

    /** Marks which symbol is the controller cell (the structure origin). Required. */
    public PatternBuilder controller(char symbol) {
        this.controllerSymbol = symbol;
        return this;
    }

    public Pattern build() {
        if (aisles.isEmpty()) {
            throw new IllegalStateException("pattern has no aisles");
        }
        if (controllerSymbol == 0) {
            throw new IllegalStateException("controller symbol not set (call controller(char))");
        }

        int sizeZ = aisles.size();
        int sizeY = aisles.get(0).length;
        int sizeX = aisles.get(0)[0].length();

        // Resolve controller offset and validate every symbol has a predicate.
        BlockPos ctrl = null;
        for (int z = 0; z < sizeZ; z++) {
            String[] aisle = aisles.get(z);
            if (aisle.length != sizeY || aisle[0].length() != sizeX) {
                throw new IllegalStateException("all aisles must share the same dimensions");
            }
            for (int row = 0; row < sizeY; row++) {
                String line = aisle[row];
                int y = sizeY - 1 - row; // row 0 = top = highest Y
                for (int x = 0; x < sizeX; x++) {
                    char c = line.charAt(x);
                    if (!predicates.containsKey(c)) {
                        throw new IllegalStateException("symbol '" + c + "' has no predicate (call where(...))");
                    }
                    if (c == controllerSymbol) {
                        if (ctrl != null) {
                            throw new IllegalStateException("controller symbol '" + c + "' appears more than once");
                        }
                        ctrl = new BlockPos(x, y, z);
                    }
                }
            }
        }
        if (ctrl == null) {
            throw new IllegalStateException("controller symbol '" + controllerSymbol + "' not found in aisles");
        }

        // Build the symbol table.
        char[] symbols = new char[predicates.size()];
        IPredicate[] preds = new IPredicate[predicates.size()];
        PortRole[] portRoles = new PortRole[predicates.size()];
        Map<Character, Integer> symbolIndex = new LinkedHashMap<>();
        int si = 0;
        for (Map.Entry<Character, IPredicate> e : predicates.entrySet()) {
            symbols[si] = e.getKey();
            preds[si] = e.getValue();
            portRoles[si] = roles.getOrDefault(e.getKey(), PortRole.NONE);
            symbolIndex.put(e.getKey(), si);
            si++;
        }

        // Flatten cells relative to the controller.
        int total = sizeX * sizeY * sizeZ;
        int[] cx = new int[total], cy = new int[total], cz = new int[total], cs = new int[total];
        int n = 0;
        for (int z = 0; z < sizeZ; z++) {
            String[] aisle = aisles.get(z);
            for (int row = 0; row < sizeY; row++) {
                int y = sizeY - 1 - row;
                String line = aisle[row];
                for (int x = 0; x < sizeX; x++) {
                    char c = line.charAt(x);
                    cx[n] = x - ctrl.getX();
                    cy[n] = y - ctrl.getY();
                    cz[n] = z - ctrl.getZ();
                    cs[n] = symbolIndex.get(c);
                    n++;
                }
            }
        }

        return new Pattern(symbols, preds, portRoles, cx, cy, cz, cs,
                sizeX, sizeY, sizeZ, ctrl);
    }
}
