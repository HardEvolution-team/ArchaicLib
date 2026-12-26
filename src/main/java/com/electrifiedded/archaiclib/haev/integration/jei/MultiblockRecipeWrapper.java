package com.electrifiedded.archaiclib.haev.integration.jei;

import com.electrifiedded.archaiclib.haev.example.machine.MultiblockRecipe;
import mezz.jei.api.ingredients.IIngredients;
import mezz.jei.api.ingredients.VanillaTypes;
import mezz.jei.api.recipe.IRecipeWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

import java.text.NumberFormat;
import java.util.Collections;
import java.util.List;

/**
 * JEI wrapper for one {@link MultiblockRecipe}. Feeds item inputs/outputs to JEI and draws the
 * EU/tick and duration (in seconds) below the grid. Fluids are handed to JEI too if present.
 */
public class MultiblockRecipeWrapper implements IRecipeWrapper {

    private final MultiblockRecipe recipe;
    private final String euText;
    private final String durationText;

    public MultiblockRecipeWrapper(MultiblockRecipe recipe) {
        this.recipe = recipe;
        NumberFormat fmt = NumberFormat.getIntegerInstance();
        this.euText = I18n.format("jei.archaiclib.mb_recipe.eu", fmt.format(recipe.getEuPerTick()));
        this.durationText = I18n.format("jei.archaiclib.mb_recipe.duration",
                fmt.format(recipe.getDurationTicks()),
                String.format("%.1f", recipe.getDurationTicks() / 20.0));
    }

    @Override
    public void getIngredients(IIngredients ingredients) {
        if (!recipe.getItemInputs().isEmpty()) {
            ingredients.setInputs(VanillaTypes.ITEM, recipe.getItemInputs());
        }
        if (!recipe.getItemOutputs().isEmpty()) {
            ingredients.setOutputs(VanillaTypes.ITEM, recipe.getItemOutputs());
        }
        if (!recipe.getFluidInputs().isEmpty()) {
            ingredients.setInputs(VanillaTypes.FLUID, recipe.getFluidInputs());
        }
        if (!recipe.getFluidOutputs().isEmpty()) {
            ingredients.setOutputs(VanillaTypes.FLUID, recipe.getFluidOutputs());
        }
    }

    @Override
    public void drawInfo(Minecraft minecraft, int recipeWidth, int recipeHeight, int mouseX, int mouseY) {
        int y = recipeHeight - 22;
        minecraft.fontRenderer.drawString(euText, 4, y, 0x404040);
        minecraft.fontRenderer.drawString(durationText, 4, y + 10, 0x404040);
    }

    @Override
    public List<String> getTooltipStrings(int mouseX, int mouseY) {
        return Collections.emptyList();
    }

    @Override
    public boolean handleClick(Minecraft minecraft, int mouseX, int mouseY, int mouseButton) {
        return false;
    }
}
