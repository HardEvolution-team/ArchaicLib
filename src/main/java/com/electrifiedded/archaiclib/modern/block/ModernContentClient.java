package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;

/** Client half of {@link ModernContent}: item models "modid:name#inventory". */
public final class ModernContentClient {
    private static final List<ModernContent> ALL = new ArrayList<>();
    private static boolean registered;

    static synchronized void track(ModernContent c) {
        ALL.add(c);
        if (!registered) { registered = true; com.electrifiedded.archaiclib.modern.client.ModernObjLoader.install(); MinecraftForge.EVENT_BUS.register(new ModernContentClient()); }
    }

    @SubscribeEvent
    public void onModels(ModelRegistryEvent e) {
        for (ModernContent c : ALL)
            for (Item i : c.items())
                if (c.hasModel(i) && i.getRegistryName() != null)
                    ModelLoader.setCustomModelResourceLocation(i, 0, new ModelResourceLocation(i.getRegistryName(), "inventory"));
    }
}
