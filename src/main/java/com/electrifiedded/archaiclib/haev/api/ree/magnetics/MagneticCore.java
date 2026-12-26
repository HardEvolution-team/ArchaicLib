package com.electrifiedded.archaiclib.haev.api.ree.magnetics;

/**
 * A ferromagnetic core: one connected run of {@code IRON} voxels, reduced to the geometry the
 * {@link Magnetics} solenoid formulas need. Purely geometric and World-free.
 *
 * <p>The axis is the core's longest dimension (a rod points along it); {@code lengthM} is the extent
 * along that axis and {@code crossSectionM2} the area perpendicular to it, both in metres derived from
 * the voxel count and {@link IronMaterial#VOXEL_SIZE}. {@code cellKeys} are the global-cell keys of
 * every iron voxel (see {@link MagneticAssembler#cellKey}) so the effects layer knows exactly which
 * pixels to heat and melt, and where the pole faces are.
 *
 * @param id             stable index within a grid's model
 * @param axisPointX/Y/Z a point on the core axis, in global pixel coordinates
 * @param axisDirX/Y/Z   unit vector along the core axis
 * @param lengthM        core length along the axis, m
 * @param crossSectionM2 core cross-sectional area, m²
 * @param volumeM3       total iron volume (voxel count × voxel³), m³
 * @param cellKeys       global-cell keys of the iron voxels
 */
public record MagneticCore(int id,
                           double axisPointX, double axisPointY, double axisPointZ,
                           double axisDirX, double axisDirY, double axisDirZ,
                           double lengthM, double crossSectionM2, double volumeM3,
                           long[] cellKeys) {

    /**
     * A stable identity for this core across rebuilds: the smallest of its cell keys. Two rebuilds of
     * the same physical iron run produce the same canonical key, so the effects layer can carry a
     * core's accumulated temperature between solves.
     */
    public long canonicalKey() {
        long min = Long.MAX_VALUE;
        for (long k : cellKeys) if (k < min) min = k;
        return min == Long.MAX_VALUE ? 0 : min;
    }
}
