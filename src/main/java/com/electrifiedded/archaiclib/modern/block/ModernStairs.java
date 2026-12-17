package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockStairs;
import net.minecraft.block.state.IBlockState;

/** 1.20 StairBlock (facing/half/shape names are the same in 1.12). */
public class ModernStairs extends BlockStairs {
    /** base null or air (MCreator passes AIR) -> planks/stone by material (1.12 stairs delegate collision checks to it) */
    public ModernStairs(IBlockState base, ModernSpec s) {
        super(base == null || base.getMaterial() == net.minecraft.block.material.Material.AIR
                ? (s.material == net.minecraft.block.material.Material.WOOD ? net.minecraft.init.Blocks.PLANKS : net.minecraft.init.Blocks.STONE).getDefaultState() : base);
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
        useNeighborBrightness = true;
    }
}
