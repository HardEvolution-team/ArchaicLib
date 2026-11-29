package com.electrifiedded.archaiclib.legacy.block;

import com.electrifiedded.archaiclib.v1710.api.client.IIcon;
import net.minecraft.block.material.Material;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * 1.7.10 {@code BlockRotatedPillar} (logs, quartz pillar): meta {@code & 3} = type, {@code & 12} = axis
 * (0 up/down, 4 east/west, 8 north/south). Icons come from {@link #getSideIcon(int)} / {@link #getTopIcon(int)};
 * the old protected {@code field_150164_N} top icon field is kept.
 */
public abstract class LegacyBlockRotatedPillar extends LegacyBlock {

    @SideOnly(Side.CLIENT)
    protected IIcon field_150164_N;

    protected LegacyBlockRotatedPillar(Material material) {
        super(material);
    }

    @Override
    protected int legacyPlacementMeta(World world, net.minecraft.util.math.BlockPos pos, int side, float hx, float hy, float hz, int itemMeta) {
        int type = itemMeta & 3;
        int axis = 0;
        switch (side) {
            case 0: case 1: axis = 0; break;
            case 2: case 3: axis = 8; break;
            case 4: case 5: axis = 4; break;
        }
        return type | axis;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        int axis = meta & 12;
        int type = meta & 3;
        boolean top = axis == 0 && (side == 1 || side == 0)
                || axis == 4 && (side == 5 || side == 4)
                || axis == 8 && (side == 2 || side == 3);
        return top ? getTopIcon(type) : getSideIcon(type);
    }

    @SideOnly(Side.CLIENT)
    protected abstract IIcon getSideIcon(int type);

    @SideOnly(Side.CLIENT)
    protected IIcon getTopIcon(int type) {
        return field_150164_N;
    }

    @Override
    public int damageDropped(int meta) {
        return meta & 3;
    }

    /** Model key: logs need a different face mapping per axis, so every meta bakes on its own (the default). */
    @Override
    public EnumFacing getArchaicRenderUp(int key) {
        return EnumFacing.UP;
    }
}
