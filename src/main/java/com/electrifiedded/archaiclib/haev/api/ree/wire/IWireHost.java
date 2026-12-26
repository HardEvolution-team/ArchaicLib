package com.electrifiedded.archaiclib.haev.api.ree.wire;

import net.minecraft.util.math.BlockPos;

import java.util.Set;

/**
 * A block that hosts {@link WireVoxel}s — the pixel-wire block, and any machine whose socket face
 * exposes wire cells. The REE network manager reads the voxel set to discover connectivity and
 * never mutates it (placement/removal go through the tile itself).
 */
public interface IWireHost {

    /** This host's block position. */
    BlockPos wirePos();

    /** The wire cells this host currently contains (0..15 grid coordinates, each with a polarity). */
    Set<WireVoxel> wireVoxels();
}
