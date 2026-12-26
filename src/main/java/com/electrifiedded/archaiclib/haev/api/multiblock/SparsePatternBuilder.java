package com.electrifiedded.archaiclib.haev.api.multiblock;

import net.minecraft.util.math.BlockPos;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builder for giant {@link Pattern}s given cell by cell instead of as aisles. Only the cells that are
 * put become part of the pattern, so the empty space of a structure hundreds of blocks across costs
 * nothing (an aisle pattern stores every cell of its box, "anything" cells included).
 *
 * <pre>{@code
 * SparsePatternBuilder b = new SparsePatternBuilder()
 *     .where('C', Predicates.block(controller))
 *     .where('#', Predicates.block(casing));
 * b.put(0, 0, 0, 'C');                       // the controller cell is the origin
 * for (int x = -80; x <= 80; x++) b.put(x, -1, 5, '#');
 * Pattern p = b.controller('C').build();
 * }</pre>
 *
 * Coordinates are relative to the controller in the canonical (facing NORTH) orientation, exactly as
 * {@link Pattern} stores them. A later {@link #put} on the same position replaces the earlier symbol.
 * Use with {@link MultiblockControllerBase#sparseSnapshot()} so the capture skips the box as well.
 */
public final class SparsePatternBuilder {

    private final Map<Character, IPredicate> predicates = new LinkedHashMap<>();
    private final Map<Character, PortRole> roles = new LinkedHashMap<>();
    private final Map<Long, Character> cells = new LinkedHashMap<>();
    private char controllerSymbol = 0;

    public SparsePatternBuilder where(char symbol, IPredicate predicate) {
        return where(symbol, predicate, PortRole.NONE);
    }

    public SparsePatternBuilder where(char symbol, IPredicate predicate, PortRole role) {
        predicates.put(symbol, predicate);
        roles.put(symbol, role == null ? PortRole.NONE : role);
        return this;
    }

    public SparsePatternBuilder controller(char symbol) {
        this.controllerSymbol = symbol;
        return this;
    }

    public SparsePatternBuilder put(int x, int y, int z, char symbol) {
        cells.put(new BlockPos(x, y, z).toLong(), symbol);
        return this;
    }

    /** Symbol already put at this position, or 0. */
    public char get(int x, int y, int z) {
        Character c = cells.get(new BlockPos(x, y, z).toLong());
        return c == null ? 0 : c;
    }

    public int size() {
        return cells.size();
    }

    public Pattern build() {
        if (controllerSymbol == 0) {
            throw new IllegalStateException("controller symbol not set (call controller(char))");
        }
        char[] symbols = new char[predicates.size()];
        IPredicate[] preds = new IPredicate[symbols.length];
        PortRole[] portRoles = new PortRole[symbols.length];
        int[] index = new int[Character.MAX_VALUE + 1];
        Arrays.fill(index, -1);
        int si = 0;
        for (Map.Entry<Character, IPredicate> e : predicates.entrySet()) {
            symbols[si] = e.getKey();
            preds[si] = e.getValue();
            portRoles[si] = roles.getOrDefault(e.getKey(), PortRole.NONE);
            index[e.getKey()] = si++;
        }

        int n = cells.size();
        int[] cx = new int[n], cy = new int[n], cz = new int[n], cs = new int[n];
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        int controllers = 0;
        int i = 0;
        for (Map.Entry<Long, Character> e : cells.entrySet()) {
            BlockPos p = BlockPos.fromLong(e.getKey());
            char c = e.getValue();
            if (index[c] < 0) {
                throw new IllegalStateException("symbol '" + c + "' has no predicate (call where(...))");
            }
            if (c == controllerSymbol) {
                if (p.getX() != 0 || p.getY() != 0 || p.getZ() != 0) {
                    throw new IllegalStateException("controller symbol must be put at 0,0,0");
                }
                controllers++;
            }
            cx[i] = p.getX();
            cy[i] = p.getY();
            cz[i] = p.getZ();
            cs[i] = index[c];
            minX = Math.min(minX, cx[i]); maxX = Math.max(maxX, cx[i]);
            minY = Math.min(minY, cy[i]); maxY = Math.max(maxY, cy[i]);
            minZ = Math.min(minZ, cz[i]); maxZ = Math.max(maxZ, cz[i]);
            i++;
        }
        if (controllers != 1) {
            throw new IllegalStateException("controller symbol '" + controllerSymbol + "' must be put exactly once at 0,0,0");
        }
        return new Pattern(symbols, preds, portRoles, cx, cy, cz, cs,
                maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1, new BlockPos(-minX, -minY, -minZ));
    }
}
