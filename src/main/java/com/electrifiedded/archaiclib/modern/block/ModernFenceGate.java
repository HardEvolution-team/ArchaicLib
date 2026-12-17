package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockPlanks;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

/** 1.20 FenceGateBlock (facing/in_wall/open/powered as in 1.12). */
public class ModernFenceGate extends BlockFenceGate {
    private final MapColor color;
    public ModernFenceGate(ModernSpec s) {
        super(BlockPlanks.EnumType.OAK);
        color = s.color;
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
    }
    @Override public MapColor getMapColor(IBlockState s, IBlockAccess w, BlockPos p) { return color; }
}
