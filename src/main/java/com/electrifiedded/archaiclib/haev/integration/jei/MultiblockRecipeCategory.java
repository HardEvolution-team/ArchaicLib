package com.electrifiedded.archaiclib.haev.integration.jei;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.example.machine.MultiblockRecipeMap;
import mezz.jei.api.IGuiHelper;
import mezz.jei.api.gui.IDrawable;
import mezz.jei.api.gui.IGuiItemStackGroup;
import mezz.jei.api.gui.IRecipeLayout;
import mezz.jei.api.ingredients.IIngredients;
import mezz.jei.api.ingredients.VanillaTypes;
import mezz.jei.api.recipe.IRecipeCategory;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;

import java.util.List;

/**
 * One JEI category per {@link MultiblockRecipeMap}. UID is {@code "archaiclib.mb_recipe." + mapId}.
 * Lays out input items in a small grid on the left, output items on the right, and draws the
 * EU/tick + duration text from the wrapper. Modeled after {@code MolecularTransformerCategory}.
 */
public class MultiblockRecipeCategory implements IRecipeCategory<MultiblockRecipeWrapper> {

    public static final String UID_PREFIX = "archaiclib.mb_recipe.";

    private static final int WIDTH = 160;
    private static final int HEIGHT = 90;
    private static final int IN_X = 4, IN_Y = 4;    // input grid origin
    private static final int OUT_X = 122;           // output column x
    private static final int SLOT = 18;

    private final String uid;
    private final String mapId;
    private final IDrawable background;

    public MultiblockRecipeCategory(IGuiHelper guiHelper, MultiblockRecipeMap map) {
        this.mapId = map.getId();
        this.uid = UID_PREFIX + map.getId();
        this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
    }

    public static String uidFor(String mapId) {
        return UID_PREFIX + mapId;
    }

    @Override
    public String getUid() {
        return uid;
    }

    @Override
    public String getTitle() {
        // Falls back to the raw key if unlocalized, which is fine for a dev/test machine.
        return I18n.format("jei.archaiclib.mb_recipe." + mapId);
    }

    @Override
    public String getModName() {
        return Tags.MOD_ID;
    }

    @Override
    public IDrawable getBackground() {
        return background;
    }

    @Override
    public void setRecipe(IRecipeLayout recipeLayout, MultiblockRecipeWrapper wrapper, IIngredients ingredients) {
        IGuiItemStackGroup group = recipeLayout.getItemStacks();

        List<List<ItemStack>> inputs = ingredients.getInputs(VanillaTypes.ITEM);
        List<List<ItemStack>> outputs = ingredients.getOutputs(VanillaTypes.ITEM);

        int slot = 0;
        // Inputs: up to a 3-wide grid on the left.
        for (int i = 0; i < inputs.size(); i++) {
            int col = i % 3, row = i / 3;
            group.init(slot, true, IN_X + col * SLOT, IN_Y + row * SLOT);
            slot++;
        }
        // Outputs: a column on the right.
        for (int i = 0; i < outputs.size(); i++) {
            group.init(slot, false, OUT_X, IN_Y + i * SLOT);
            slot++;
        }
        group.set(ingredients);
    }
}
