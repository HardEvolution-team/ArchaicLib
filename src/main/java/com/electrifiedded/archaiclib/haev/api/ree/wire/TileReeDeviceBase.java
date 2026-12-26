package com.electrifiedded.archaiclib.haev.api.ree.wire;

/**
 * Base tile for a REE machine — a wire host that also participates in the circuit as an
 * {@link IReeDevice}. Subclasses declare {@link #terminals()}, {@link #stamp} their components, and
 * read their operating point in {@link #onSolved}. The socket voxels a device declares as terminals
 * are the red/black pixels players wire into; keep them in the host's voxel set so they render and
 * fuse like any other wire cell.
 */
public abstract class TileReeDeviceBase extends TileWireHostBase implements IReeDevice {
    // Everything needed is inherited: voxel storage/sync/lifecycle from TileWireHostBase, and the
    // circuit contract from IReeDevice (which the subclass implements).
}
