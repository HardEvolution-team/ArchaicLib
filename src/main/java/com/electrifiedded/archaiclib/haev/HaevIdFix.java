package com.electrifiedded.archaiclib.haev;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.datafix.FixTypes;
import net.minecraft.util.datafix.IFixableData;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ModFixs;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.IForgeRegistryEntry;

/** Worlds saved with the standalone HaEv UtilAPI: {@code haevutilapi:x} ids are now {@code archaiclib:x}. */
public final class HaevIdFix {

    private static final String OLD = "haevutilapi";

    private HaevIdFix() {}

    public static void install() {
        MinecraftForge.EVENT_BUS.register(new HaevIdFix());
        ModFixs fixes = FMLCommonHandler.instance().getDataFixer().init(Tags.MOD_ID, 1);
        fixes.registerFix(FixTypes.BLOCK_ENTITY, new IFixableData() {
            @Override
            public int getFixVersion() {
                return 1;
            }

            @Override
            public NBTTagCompound fixTagCompound(NBTTagCompound tag) {
                String id = tag.getString("id");
                if (id.startsWith(OLD + ":")) tag.setString("id", Tags.MOD_ID + id.substring(OLD.length()));
                return tag;
            }
        });
    }

    @SubscribeEvent
    public <T extends IForgeRegistryEntry<T>> void onMissing(RegistryEvent.MissingMappings<T> event) {
        IForgeRegistry<T> registry = event.getRegistry();
        for (RegistryEvent.MissingMappings.Mapping<T> mapping : event.getAllMappings()) {
            if (!OLD.equals(mapping.key.getNamespace())) continue;
            T now = registry.getValue(new ResourceLocation(Tags.MOD_ID, mapping.key.getPath()));
            if (now != null) mapping.remap(now);
        }
    }
}
