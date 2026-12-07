package com.electrifiedded.archaiclib.legacy.item;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Base for 1.7 mod potions whose icon sits in the mod's own 18x18-cell atlas (1.7 {@code setIconIndex(x, y)} +
 * binding the sheet in {@code getStatusIconIndex}). That 1.7 trick breaks on the 1.12 HUD (icons are drawn later
 * in a batch), so here the icon is drawn by the Forge inventory/HUD hooks instead. Sheet is 256x256 like 1.7.
 */
public class LegacySheetPotion extends Potion {
    private final ResourceLocation sheet;
    private final int iconX, iconY;

    /** @param iconX/iconY 1.7 setIconIndex arguments (cells of 18 px, first row at v = 198 like the vanilla sheet) */
    public LegacySheetPotion(boolean bad, int color, ResourceLocation sheet, int iconX, int iconY) {
        super(bad, color);
        this.sheet = sheet;
        this.iconX = iconX;
        this.iconY = iconY;
    }

    @Override
    public boolean hasStatusIcon() { return false; }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderInventoryEffect(int x, int y, PotionEffect effect, Minecraft mc) {
        draw(mc, x + 6, y + 7, 1.0F);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void renderHUDEffect(int x, int y, PotionEffect effect, Minecraft mc, float alpha) {
        draw(mc, x + 3, y + 3, alpha);
    }

    @SideOnly(Side.CLIENT)
    private void draw(Minecraft mc, int x, int y, float alpha) {
        mc.getTextureManager().bindTexture(sheet);
        GlStateManager.color(1.0F, 1.0F, 1.0F, alpha);
        Gui.drawModalRectWithCustomSizedTexture(x, y, iconX * 18, 198 + iconY * 18, 18, 18, 256, 256);
    }
}
