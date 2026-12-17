package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockButton;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** 1.20 ButtonBlock; its face+facing blockstate is mapped onto 1.12's 6-way facing (ModernAssetFixer.buttonKeys). */
public class ModernButton extends BlockButton {
    private final boolean wooden;
    public ModernButton(ModernSpec s, boolean wooden) {
        super(wooden);
        this.wooden = wooden;
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
    }
    @Override
    protected void playClickSound(EntityPlayer p, World w, BlockPos pos) {
        w.playSound(p, pos, wooden ? SoundEvents.BLOCK_WOOD_BUTTON_CLICK_ON : SoundEvents.BLOCK_STONE_BUTTON_CLICK_ON, SoundCategory.BLOCKS, 0.3F, 0.6F);
    }
    @Override
    protected void playReleaseSound(World w, BlockPos pos) {
        w.playSound(null, pos, wooden ? SoundEvents.BLOCK_WOOD_BUTTON_CLICK_OFF : SoundEvents.BLOCK_STONE_BUTTON_CLICK_OFF, SoundCategory.BLOCKS, 0.3F, 0.5F);
    }
}
