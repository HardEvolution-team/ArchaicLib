package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockTrapDoor;

/** 1.20 TrapDoorBlock (facing/half top|bottom/open as in 1.12). */
public class ModernTrapDoor extends BlockTrapDoor {
    public ModernTrapDoor(ModernSpec s) {
        super(s.material);
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
    }
}
