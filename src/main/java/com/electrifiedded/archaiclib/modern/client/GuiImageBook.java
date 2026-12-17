package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * The common MCreator "book" GUI: one full-size page image per page (LurkerBookPageShowN conditions), optional
 * backward/forward ImageButtons, a Done button (closeContainer). Page turning is client side (the 1.20 originals
 * round-trip a player variable for it; nothing on the server depends on the page).
 */
@SideOnly(Side.CLIENT)
public class GuiImageBook extends GuiModern {
    protected final ResourceLocation[] pages;
    protected int page;
    protected ResourceLocation arrowBack, arrowForward;
    protected int backX, forwardX, arrowY, arrowW = 23, arrowH = 13;
    protected String doneKey = "gui.done";
    protected int doneX, doneY, doneW = 46, doneH = 20;

    public GuiImageBook(String id, int w, int h, ResourceLocation... pages) {
        super(id, w, h);
        this.pages = pages;
        doneX = (w - doneW) / 2;
        doneY = h + 4;
    }

    /** page arrows: atlas of {@code w x 2h} (normal + hovered) at (backX, y) and (forwardX, y) */
    public GuiImageBook arrows(ResourceLocation back, ResourceLocation forward, int backX, int forwardX, int y, int w, int h) {
        arrowBack = back; arrowForward = forward; this.backX = backX; this.forwardX = forwardX; arrowY = y; arrowW = w; arrowH = h;
        return this;
    }

    public GuiImageBook done(String key, int x, int y, int w, int h) { doneKey = key; doneX = x; doneY = y; doneW = w; doneH = h; return this; }

    @Override
    protected void addWidgets() {
        button(0, doneKey, doneX, doneY, doneW, doneH, null, () -> mc.displayGuiScreen(null));
        if (pages.length > 1 && arrowBack != null) {
            imageButton(-1, arrowBack, backX, arrowY, arrowW, arrowH, arrowW, arrowH * 2, () -> page > 0, () -> turn(-1));
            imageButton(-1, arrowForward, forwardX, arrowY, arrowW, arrowH, arrowW, arrowH * 2, () -> page < pages.length - 1, () -> turn(1));
        }
    }

    protected void turn(int d) {
        page = Math.max(0, Math.min(pages.length - 1, page + d));
        mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(SoundEvents.ITEM_ARMOR_EQUIP_LEATHER, 1.0F));
    }

    @Override
    protected void drawBg(int mx, int my, float partial) {
        if (pages.length > 0) image(pages[page], 0, 0, imageWidth, imageHeight);
    }
}
