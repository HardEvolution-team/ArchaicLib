package com.electrifiedded.archaiclib.haev.api.multiblock;

import net.minecraft.util.math.BlockPos;

import javax.annotation.Nullable;

/**
 * Implemented by tile-entities that can belong to a multiblock. The controller stamps its
 * position onto each matched part when the structure forms, and clears it when broken, so
 * a part can find its controller (e.g. to reject being placed into two structures).
 *
 * <p>Purely a back-reference: capability aggregation works off the part's normal Forge
 * capabilities, so a part does not have to implement anything special to contribute
 * energy/fluid/inventory.
 */
public interface IMultiblockPart {

    @Nullable
    BlockPos getControllerPos();

    void setControllerPos(@Nullable BlockPos controllerPos);

    default boolean hasController() {
        return getControllerPos() != null;
    }

    /** Called on the main thread when the owning structure forms. */
    default void onStructureFormed(MultiblockControllerBase controller) {
    }

    /** Called on the main thread when the owning structure breaks. */
    default void onStructureBroken() {
    }
}
