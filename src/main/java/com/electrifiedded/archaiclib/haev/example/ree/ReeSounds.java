package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/** Sounds of the electrical physics (synthesised: capacitor snap, AC arc buzz, power-arc roar, corona). */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class ReeSounds {

    public static final SoundEvent SPARK = make("ree.spark");
    public static final SoundEvent ARC_BUZZ = make("ree.arc_buzz");
    public static final SoundEvent ARC_ROAR = make("ree.arc_roar");
    public static final SoundEvent CORONA = make("ree.corona");
    public static final SoundEvent ZAP = make("ree.zap");
    public static final SoundEvent SIZZLE = make("ree.sizzle");

    private ReeSounds() {}

    private static SoundEvent make(String name) {
        ResourceLocation id = new ResourceLocation(Tags.MOD_ID, name);
        return new SoundEvent(id).setRegistryName(id);
    }

    @SubscribeEvent
    public static void onRegister(RegistryEvent.Register<SoundEvent> e) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.REALISTIC_ENERGY) return;
        e.getRegistry().registerAll(SPARK, ARC_BUZZ, ARC_ROAR, CORONA, ZAP, SIZZLE);
    }
}
