package com.electrifiedded.archaiclib.modern.geo.client;

import com.electrifiedded.archaiclib.ExampleMod;
import com.electrifiedded.archaiclib.modern.geo.GeoAnimation;
import com.electrifiedded.archaiclib.modern.geo.GeoModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads ".geo.json" / ".animation.json" through the resource manager (so they come from the port jar,
 * resource packs or the original jar served by OriginalJarResourcePack) and caches them until F3+T.
 */
@SideOnly(Side.CLIENT)
public final class GeoResources {
    private static final Map<ResourceLocation, GeoModel> MODELS = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Map<String, GeoAnimation>> ANIMS = new ConcurrentHashMap<>();
    private static boolean listening;

    private GeoResources() {}

    public static GeoModel model(ResourceLocation loc) {
        listen();
        return MODELS.computeIfAbsent(loc, l -> {
            String json = read(l);
            if (json == null) return null;
            try { return GeoModel.parse(l.toString(), json); }
            catch (RuntimeException e) { ExampleMod.LOGGER.error("GeoResources: bad model {}", l, e); return null; }
        });
    }

    public static Map<String, GeoAnimation> animations(ResourceLocation loc) {
        if (loc == null) return Collections.emptyMap();
        listen();
        return ANIMS.computeIfAbsent(loc, l -> {
            String json = read(l);
            if (json == null) return Collections.emptyMap();
            try { return GeoAnimation.parseFile(json); }
            catch (RuntimeException e) { ExampleMod.LOGGER.error("GeoResources: bad animation file {}", l, e); return Collections.emptyMap(); }
        });
    }

    private static String read(ResourceLocation l) {
        try (IResource r = Minecraft.getMinecraft().getResourceManager().getResource(l); InputStream in = r.getInputStream()) {
            byte[] b = com.electrifiedded.archaiclib.original.OriginalModAssets.readAll(in);
            String s = new String(b, StandardCharsets.UTF_8);
            return s.startsWith("﻿") ? s.substring(1) : s;
        } catch (Exception e) {
            ExampleMod.LOGGER.warn("GeoResources: missing {} ({})", l, e.toString());
            return null;
        }
    }

    private static synchronized void listen() {
        if (listening) return;
        IResourceManager rm = Minecraft.getMinecraft().getResourceManager();
        if (rm instanceof IReloadableResourceManager) {
            ((IReloadableResourceManager) rm).registerReloadListener(m -> clear());
            listening = true;
        }
    }

    public static void clear() {
        for (GeoModel m : MODELS.values()) if (m != null) GeoRenderer.release(m);
        MODELS.clear();
        ANIMS.clear();
        GeoDesigns.clear();
    }
}
