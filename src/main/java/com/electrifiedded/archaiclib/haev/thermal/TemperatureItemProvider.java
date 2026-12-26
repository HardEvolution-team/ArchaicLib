package com.electrifiedded.archaiclib.haev.thermal;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.thermal.TemperatureCapability;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * Attaches a {@link TemperatureCapability.Provider} to <b>every</b> {@link ItemStack} in the game,
 * so temperature is universal — exactly the "given in the tooltip of absolutely every item"
 * requirement. Registered on the Forge event bus; the attach event fires once per stack creation.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class TemperatureItemProvider {

    private static final ResourceLocation KEY = new ResourceLocation(Tags.MOD_ID, "temperature");

    private TemperatureItemProvider() {}

    @SubscribeEvent
    public static void onAttach(AttachCapabilitiesEvent<ItemStack> event) {
        if (!com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig.enabled) return;
        event.addCapability(KEY, new TemperatureCapability.Provider());
    }
}
