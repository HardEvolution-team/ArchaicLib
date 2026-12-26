package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockLadder;

/** 1.20 LadderBlock of any material. */
public class ModernLadder extends BlockLadder {
    public ModernLadder(ModernSpec s) {
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        s.applyPublic(this);
    }
}
