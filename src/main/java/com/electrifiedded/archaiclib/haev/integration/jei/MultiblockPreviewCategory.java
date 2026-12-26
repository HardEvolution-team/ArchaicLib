package com.electrifiedded.archaiclib.haev.integration.jei;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockPreviewRegistry;
import mezz.jei.api.IGuiHelper;
import mezz.jei.api.gui.IDrawable;
import mezz.jei.api.gui.IRecipeLayout;
import mezz.jei.api.ingredients.IIngredients;
import mezz.jei.api.recipe.IRecipeCategory;
import net.minecraft.item.ItemStack;

/**
 * One JEI category PER multiblock (UID {@code "archaiclib.mb_preview." + id}) showing that
 * structure as a live rotating 3D scene. A category per structure means clicking a controller
 * opens exactly its own page — not a shared page listing every multiblock. Ported/adapted from
 * GregTech's multiblock info page.
 */
public class MultiblockPreviewCategory implements IRecipeCategory<MultiblockPreviewWrapper> {

    public static final String UID_PREFIX = "archaiclib.mb_preview.";

    static final int WIDTH = 160;
    static final int HEIGHT = 120;

    private final String uid;
    private final ItemStack icon;
    private final IDrawable background;
    private final IDrawable iconDrawable;

    public MultiblockPreviewCategory(IGuiHelper guiHelper, MultiblockPreviewRegistry.Entry entry) {
        this.uid = uidFor(entry.id);
        this.icon = (entry.catalyst != null && !entry.catalyst.isEmpty())
                ? entry.catalyst : new ItemStack(net.minecraft.init.Blocks.IRON_BLOCK);
        this.background = guiHelper.createBlankDrawable(WIDTH, HEIGHT);
        this.iconDrawable = guiHelper.createDrawableIngredient(icon);
    }

    public static String uidFor(String id) {
        return UID_PREFIX + id;
    }

    @Override public String getUid() { return uid; }
    @Override public String getModName() { return Tags.MOD_ID; }
    @Override public IDrawable getBackground() { return background; }
    @Override public IDrawable getIcon() { return iconDrawable; }

    @Override
    public String getTitle() {
        return icon.getDisplayName();
    }

    @Override
    public void setRecipe(IRecipeLayout layout, MultiblockPreviewWrapper wrapper, IIngredients ingredients) {
        // Parts list ("what you need to build it") along the bottom, incl. hatches. Slots cover the
        // largest variant, so switching variants only re-fills them.
        java.util.List<ItemStack> parts = wrapper.getParts();
        int perRow = 8;
        int n = wrapper.maxParts();
        for (int i = 0; i < n; i++) {
            int x = 2 + (i % perRow) * 18;
            int y = HEIGHT - 20 + (i / perRow) * 18;
            layout.getItemStacks().init(i, true, x, y);
            layout.getItemStacks().set(i, i < parts.size() ? parts.get(i) : null);
        }
        wrapper.attachLayout(layout);
    }
}
