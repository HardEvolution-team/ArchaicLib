package com.electrifiedded.archaiclib.haev.thermal;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.thermal.ITemperature;
import com.electrifiedded.archaiclib.haev.api.thermal.TemperatureCapability;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Appends the live temperature line to <b>every</b> item's tooltip — the visible payoff of the
 * whole system. Reads the {@link TemperatureCapability} the item carries (Forge syncs its NBT to the
 * client for held/inventory stacks), and colour-grades the number cold-blue → hot-red so a glance
 * tells you what you're holding. Unset (never-simulated) stacks show nothing.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID, value = Side.CLIENT)
public final class TemperatureTooltip {

    private TemperatureTooltip() {}

    @SubscribeEvent
    @SideOnly(Side.CLIENT)
    public static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) return;
        ITemperature t = stack.getCapability(TemperatureCapability.TEMPERATURE, null);
        if (t == null || !t.isSet()) return;

        float c = t.getCelsius();
        event.getToolTip().add(colorFor(c) + String.format("♨ %.1f °C", c) + TextFormatting.RESET);
    }

    /** Cold → blue, mild → white/green, hot → gold/red, molten → bright red. */
    private static TextFormatting colorFor(float c) {
        if (c <= 0)   return TextFormatting.AQUA;
        if (c <= 15)  return TextFormatting.BLUE;
        if (c <= 30)  return TextFormatting.WHITE;
        if (c <= 60)  return TextFormatting.YELLOW;
        if (c <= 200) return TextFormatting.GOLD;
        return TextFormatting.RED;
    }
}
