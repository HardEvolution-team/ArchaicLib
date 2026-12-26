/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.translation.I18n;

/** Why something cannot start to move. */
public class AssemblyException extends Exception {
    /** below "create.gui.assembly.exception." */
    public static String prefix = "create.gui.assembly.exception.";
    public final String key;
    public final Object[] args;

    public AssemblyException(String key, Object... args) { super(key, null, false, false); this.key = key; this.args = args; }

    public static AssemblyException unmovable(BlockPos p, IBlockState s) { return new AssemblyException("unmovableBlock", p.getX(), p.getY(), p.getZ(), s.getBlock().getLocalizedName()); }
    public static AssemblyException unloaded(BlockPos p) { return new AssemblyException("chunkNotLoaded", p.getX(), p.getY(), p.getZ()); }
    /** a key of its own */
    public static AssemblyException other(String key, Object... args) { return new AssemblyException("!" + key, args); }
    public static AssemblyException tooLarge() { return new AssemblyException("structureTooLarge", Contraption.maxBlocks); }

    /** key and arguments in one line, to be saved with the tile */
    public String pack() { StringBuilder b = new StringBuilder(key); for (Object a : args) b.append('\u0001').append(a); return b.toString(); }
    @SuppressWarnings("deprecation")
    public static String text(String packed) {
        String[] l = packed.split("\u0001");
        return I18n.translateToLocalFormatted(l[0].startsWith("!") ? l[0].substring(1) : prefix + l[0], (Object[]) java.util.Arrays.copyOfRange(l, 1, l.length));
    }
}
