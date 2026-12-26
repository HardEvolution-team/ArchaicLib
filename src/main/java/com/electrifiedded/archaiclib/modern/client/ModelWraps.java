package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraftforge.client.event.ModelBakeEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

/** Puts something around the baked models of a block. */
public final class ModelWraps {
    private ModelWraps() {}
    private static final Map<String, UnaryOperator<IBakedModel>> ALL = new HashMap<>();

    /** @param block registry name; its item keeps its model. In preInit */
    public static synchronized void add(String block, UnaryOperator<IBakedModel> wrap) {
        if (ALL.isEmpty()) MinecraftForge.EVENT_BUS.register(Events.class);
        ALL.merge(block, wrap, (a, b) -> m -> b.apply(a.apply(m)));
    }

    public static final class Events {
        @SubscribeEvent(priority = EventPriority.LOW)
        public static void bake(ModelBakeEvent e) {
            for (ModelResourceLocation l : new ArrayList<>(e.getModelRegistry().getKeys())) {
                UnaryOperator<IBakedModel> u = l.getVariant().equals("inventory") ? null : ALL.get(l.getNamespace() + ":" + l.getPath());
                IBakedModel m = u == null ? null : e.getModelRegistry().getObject(l);
                if (m != null) e.getModelRegistry().putObject(l, u.apply(m));
            }
        }
    }
}
