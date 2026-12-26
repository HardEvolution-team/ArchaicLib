/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid;

import com.electrifiedded.archaiclib.modern.kinetics.KineticText;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;
import javax.annotation.Nullable;
import java.util.List;

/** What goggles say about tanks. */
public final class FluidText {
    private FluidText() {}
    private static String mb(int n) { return KineticText.number(n) + KineticText.tr("generic.unit.millibuckets"); }

    public static boolean contents(List<String> l, @Nullable IFluidHandler h) {
        IFluidTankProperties[] tanks = h == null ? null : h.getTankProperties();
        if (tanks == null || tanks.length == 0) return false;
        KineticText.line(l, 0, KineticText.tr("gui.goggles.fluid_container"));
        boolean any = false;
        for (IFluidTankProperties t : tanks) {
            FluidStack f = t.getContents();
            if (f == null || f.amount <= 0) continue;
            any = true;
            KineticText.line(l, 1, TextFormatting.GRAY + f.getLocalizedName());
            KineticText.line(l, 1, TextFormatting.GOLD + mb(f.amount) + TextFormatting.GRAY + " / " + TextFormatting.DARK_GRAY + mb(t.getCapacity()));
        }
        if (!any) KineticText.line(l, 1, TextFormatting.GRAY + KineticText.tr("gui.goggles.fluid_container.capacity") + TextFormatting.GOLD + mb(tanks[0].getCapacity()));
        return true;
    }
}
