package com.electrifiedded.archaiclib.jei;

import com.electrifiedded.archaiclib.modern.recipe.*;
import mezz.jei.api.IGuiHelper;
import mezz.jei.api.gui.*;
import mezz.jei.api.ingredients.IIngredients;
import mezz.jei.api.ingredients.VanillaTypes;
import mezz.jei.api.recipe.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.util.*;

/** Up to nine different inputs (items, then fluids), an arrow and up to twelve results with their chance. Only loaded by JEI. */
class MachineRecipeCategory implements IRecipeCategory<MachineRecipeCategory.Wrapper> {
    private static final int ROWS = 3, COLS = 4, OUT = 80, ARROW = 58;

    static final class Wrapper implements IRecipeWrapper {
        final ModernRecipes.Processing recipe;
        final List<List<ItemStack>> in = new ArrayList<>();

        final String heatKey;

        Wrapper(ModernRecipes.Processing r, IStackHelper h, String heatKey) {
            recipe = r;
            this.heatKey = heatKey;
            // nine times the same item is one slot with the number 9
            for (List<ItemStack> l : h.expandRecipeItemStackInputs(r.inputs)) {
                List<ItemStack> twin = null;
                for (List<ItemStack> o : in) if (same(o, l)) twin = o;
                if (twin == null) { List<ItemStack> c = new ArrayList<>(); for (ItemStack s : l) c.add(s.copy()); in.add(c); }
                else for (ItemStack s : twin) s.grow(1);
            }
        }

        private static boolean same(List<ItemStack> a, List<ItemStack> b) {
            if (a.isEmpty() || a.size() != b.size()) return false;
            for (int i = 0; i < a.size(); i++) if (!ItemStack.areItemsEqual(a.get(i), b.get(i)) || !ItemStack.areItemStackTagsEqual(a.get(i), b.get(i))) return false;
            return true;
        }

        @Override
        public void getIngredients(IIngredients i) {
            i.setInputLists(VanillaTypes.ITEM, in);
            List<ItemStack> l = new ArrayList<>();
            for (ModernRecipes.Output o : recipe.results) l.add(o.stack);
            i.setOutputs(VanillaTypes.ITEM, l);
            i.setInputs(VanillaTypes.FLUID, recipe.fluids);
            i.setOutputs(VanillaTypes.FLUID, recipe.fluidResults);
        }

        @Override
        public void drawInfo(Minecraft mc, int w, int h, int mx, int my) {
            if (heatKey != null && recipe.heat >= IHeater.HEATED) {
                boolean hot = recipe.heat >= IHeater.SUPERHEATED;
                mc.fontRenderer.drawString(I18n.format(heatKey + (hot ? "superheated" : "heated")), OUT, 60, hot ? 0x3C8FB8 : 0xC8641E);
            }
            for (int i = 0; i < recipe.results.size(); i++) {
                float c = recipe.results.get(i).chance;
                if (c >= 1) continue;
                String s = percent(c);
                GlStateManager.pushMatrix();
                GlStateManager.translate(OUT + i % COLS * 26 + 9, i / COLS * 26 + 19, 0);
                GlStateManager.scale(.75f, .75f, 1);
                mc.fontRenderer.drawString(s, -mc.fontRenderer.getStringWidth(s) / 2, 0, 0x606060);
                GlStateManager.popMatrix();
            }
        }
    }

    private static String percent(float c) { return c < .01f ? "<1%" : Math.round(c * 100) + "%"; }

    static List<Wrapper> wrap(ArchaicJei.MachineCategory c, IStackHelper h) {
        List<Wrapper> l = new ArrayList<>();
        for (ModernRecipes.Processing r : c.recipes.get()) {
            Wrapper w = new Wrapper(r, h, c.heatKey);
            // a metal nobody has added
            if (w.in.stream().noneMatch(List::isEmpty)) l.add(w);
        }
        return l;
    }

    private final ArchaicJei.MachineCategory cat;
    private final IDrawable background, icon;
    private final IDrawableStatic slot;

    MachineRecipeCategory(ArchaicJei.MachineCategory c, IGuiHelper gui) {
        cat = c;
        background = gui.createBlankDrawable(OUT + COLS * 26, ROWS * 26);
        slot = gui.getSlotDrawable();
        icon = gui.createDrawableIngredient(c.catalyst.get());
    }

    @Override public String getUid() { return cat.uid; }
    @Override public String getTitle() { return I18n.format(cat.titleKey); }
    @Override public String getModName() { return cat.modName; }
    @Override public IDrawable getBackground() { return background; }
    @Override public IDrawable getIcon() { return icon; }

    @Override
    public void drawExtras(Minecraft mc) { mc.fontRenderer.drawString("->", ARROW, 5, 0x404040); }

    @Override
    public void setRecipe(IRecipeLayout layout, Wrapper w, IIngredients ing) {
        IGuiItemStackGroup g = layout.getItemStacks();
        IGuiFluidStackGroup f = layout.getFluidStacks();
        int n = Math.min(w.in.size(), ROWS * 3), outs = Math.min(w.recipe.results.size(), ROWS * COLS), at = 0;
        int all = n + w.recipe.fluids.size(), x0 = all > ROWS * 2 ? 0 : all > ROWS ? 18 : 36;
        for (; at < n; at++) { int x = x0 + at / ROWS * 18, y = at % ROWS * 26; g.init(at, true, x, y); g.setBackground(at, slot); g.set(at, w.in.get(at)); }
        int k = 0;
        for (FluidStack s : w.recipe.fluids) { fluid(f, k++, true, x0 + at / ROWS * 18, at % ROWS * 26, s); at++; }
        for (int i = 0; i < outs; i++) {
            g.init(n + i, false, OUT + i % COLS * 26, i / COLS * 26);
            g.setBackground(n + i, slot);
            g.set(n + i, w.recipe.results.get(i).stack);
        }
        int o = outs;
        for (FluidStack s : w.recipe.fluidResults) { fluid(f, k++, false, OUT + o % COLS * 26, o / COLS * 26, s); o++; }
        g.addTooltipCallback((i, input, s, tip) -> { if (!input && w.recipe.results.get(i - n).chance < 1) tip.add(1, "§6" + percent(w.recipe.results.get(i - n).chance)); });
    }

    private void fluid(IGuiFluidStackGroup g, int i, boolean in, int x, int y, FluidStack s) {
        // full slot: the tooltip tells the amount
        g.init(i, in, x + 1, y + 1, 16, 16, s.amount, false, null);
        g.setBackground(i, slot);
        g.set(i, s);
    }
}
