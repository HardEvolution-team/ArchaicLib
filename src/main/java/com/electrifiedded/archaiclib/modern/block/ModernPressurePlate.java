package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockPressurePlate;

/** 1.20 PressurePlateBlock (powered). */
public class ModernPressurePlate extends BlockPressurePlate {
    public ModernPressurePlate(ModernSpec s, boolean mobsOnly) {
        super(s.material, mobsOnly ? Sensitivity.MOBS : Sensitivity.EVERYTHING);
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
    }
}
