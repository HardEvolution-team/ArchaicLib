package com.electrifiedded.archaiclib.modern.geo.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Alternative designs of a geo entity by file name suffix: ship {@code x_new.geo.json}, {@code skin_new.png},
 * {@code skin_glow_new.png} (and optionally {@code x_new.animation.json}) next to the originals and call
 * {@code renderer.designs(() -> Config.newDesign ? "_new" : "")}. A file the design does not ship falls back
 * to the original one. A new design with a different UV layout must ship its own glow (may be fully transparent).
 */
@SideOnly(Side.CLIENT)
public final class GeoDesigns {
    private static final Map<ResourceLocation, Boolean> EXISTS = new ConcurrentHashMap<>();

    private GeoDesigns() {}

    /** "geo/x.geo.json" + "_new" = "geo/x_new.geo.json"; the base location when there is no such file */
    public static ResourceLocation variant(ResourceLocation base, String suffix) {
        if (base == null || suffix == null || suffix.isEmpty()) return base;
        String path = base.getPath();
        int dot = path.indexOf('.', path.lastIndexOf('/') + 1);
        if (dot < 0) dot = path.length();
        ResourceLocation v = new ResourceLocation(base.getNamespace(), path.substring(0, dot) + suffix + path.substring(dot));
        return EXISTS.computeIfAbsent(v, GeoDesigns::exists) ? v : base;
    }

    private static boolean exists(ResourceLocation l) {
        try {
            Minecraft.getMinecraft().getResourceManager().getResource(l).close();
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }

    static void clear() { EXISTS.clear(); }
}
