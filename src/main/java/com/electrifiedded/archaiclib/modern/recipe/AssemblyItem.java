package com.electrifiedded.archaiclib.modern.recipe;

import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.translation.I18n;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Function;

/** The unfinished thing between the steps of an {@link Assembly}: a bar shows the progress, the tooltip what comes next. */
public class AssemblyItem extends Item {
    private final ModernRecipes recipes;
    private final String prefix;
    private final Function<Assembly.Step, String> describe;
    /** @param prefix of the texts "sequenced_assembly", "assembly.progress" and "assembly.next" */
    public AssemblyItem(ModernRecipes r, String prefix, Function<Assembly.Step, String> describe) {
        recipes = r;
        this.prefix = prefix;
        this.describe = describe;
        setMaxStackSize(1);
    }

    @Override public boolean showDurabilityBar(ItemStack s) { return !Assembly.idOf(s).isEmpty(); }
    @Override public double getDurabilityForDisplay(ItemStack s) { return 1 - Assembly.progress(s); }
    @Override
    public int getRGBDurabilityForDisplay(ItemStack s) {
        float f = MathHelper.clamp(Assembly.progress(s), 0, 1);
        return (int) (255 + (70 - 255) * f) << 16 | (int) (192 + (255 - 192) * f) << 8 | (int) (116 + (224 - 116) * f);
    }

    @SuppressWarnings("deprecation") private String tr(String k, Object... a) { return I18n.translateToLocalFormatted(prefix + k, a); }

    @SideOnly(Side.CLIENT)
    @Override
    public void addInformation(ItemStack s, @Nullable World w, List<String> l, ITooltipFlag f) {
        Assembly a = recipes.assembly(Assembly.idOf(s));
        if (a == null) return;
        int done = Math.max(0, a.done(s)), n = a.steps.size();
        l.add("");
        l.add(TextFormatting.GRAY + tr("sequenced_assembly"));
        l.add(TextFormatting.DARK_GRAY + tr("assembly.progress", done, a.total()));
        for (int i = 0; i < Math.min(n, a.total() - done); i++) {
            String d = describe.apply(a.steps.get((i + done) % n));
            l.add(i == 0 ? TextFormatting.AQUA + tr("assembly.next", d) : TextFormatting.DARK_AQUA + "-> " + d);
        }
    }
}
