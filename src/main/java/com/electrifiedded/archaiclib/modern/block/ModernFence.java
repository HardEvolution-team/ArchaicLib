package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockFence;

/** 1.20 FenceBlock (north/east/south/west booleans as in 1.12). */
public class ModernFence extends BlockFence {
    public ModernFence(ModernSpec s) {
        super(s.material, s.color);
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
    }
}
