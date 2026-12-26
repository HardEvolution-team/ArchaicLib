package com.electrifiedded.archaiclib.haev.api.multiblock;

import net.minecraftforge.common.capabilities.Capability;

import java.util.Collections;
import java.util.Set;

/**
 * A block matcher for one pattern symbol. <b>Immutable and thread-safe</b> — a predicate
 * is evaluated concurrently against many {@link BlockWorldState} cursors from worker
 * threads and must hold no mutable state (requirement §3).
 *
 * <p>Concrete predicates (exact block, blockstate, OreDictionary, capability, any, air…)
 * are built via {@code com.electrifiedded.archaiclib.haev.api.multiblock.impl.Predicates}.
 */
@FunctionalInterface
public interface IPredicate {

    /** @return true if {@code state} satisfies this predicate. Must be side-effect free. */
    boolean test(BlockWorldState state);

    /** Minimum number of cells across the whole structure that must match. Default: none. */
    default int minCount() {
        return 0;
    }

    /** Maximum number of cells across the whole structure that may match. Default: unbounded. */
    default int maxCount() {
        return Integer.MAX_VALUE;
    }

    /**
     * Capabilities this predicate inspects. The snapshot probes exactly these on the main
     * thread so {@link #test} can read them off-thread without touching the world.
     */
    default Set<Capability<?>> probedCapabilities() {
        return Collections.emptySet();
    }

    /**
     * OreDictionary ids this predicate inspects, so the snapshot pre-resolves them.
     * Empty by default.
     */
    default int[] probedOres() {
        return EMPTY_INTS;
    }

    /** Human-readable description, used by codegen comments and the "test" tool. */
    default String describe() {
        return "predicate";
    }

    /**
     * A representative block to draw for this symbol in the JEI 3D preview, or {@code null} if the
     * symbol has no single block (air / any / ore / capability). Lets previews be built straight
     * from a {@link Pattern} with no hand-written symbol→block legend.
     */
    default net.minecraft.block.Block previewBlock() {
        return null;
    }

    /**
     * The exact blockstate to draw/build for this symbol (so variants like neutronium vs infinity
     * render correctly). Defaults to the {@link #previewBlock()}'s default state; {@code null} if
     * there is no representative block.
     */
    default net.minecraft.block.state.IBlockState previewState() {
        net.minecraft.block.Block b = previewBlock();
        return b == null ? null : b.getDefaultState();
    }

    int[] EMPTY_INTS = new int[0];
}
