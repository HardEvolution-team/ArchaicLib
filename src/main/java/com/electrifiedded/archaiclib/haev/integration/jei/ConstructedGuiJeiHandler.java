package com.electrifiedded.archaiclib.haev.integration.jei;

import com.electrifiedded.archaiclib.haev.api.gui.client.ConstructedGuiScreen;
import mezz.jei.api.gui.IAdvancedGuiHandler;
import net.minecraft.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Lets JEI see the items shown by constructed GUIs outside of real slots (ghost slots / item
 * displays), so hovering one and pressing R/U looks up its recipes/uses.
 */
public class ConstructedGuiJeiHandler implements IAdvancedGuiHandler<ConstructedGuiScreen> {

    @Override
    public Class<ConstructedGuiScreen> getGuiContainerClass() {
        return ConstructedGuiScreen.class;
    }

    @Nullable
    @Override
    public Object getIngredientUnderMouse(ConstructedGuiScreen gui, int mouseX, int mouseY) {
        ItemStack s = gui.getStackUnderMouse(mouseX, mouseY);
        return s.isEmpty() ? null : s;
    }
}
