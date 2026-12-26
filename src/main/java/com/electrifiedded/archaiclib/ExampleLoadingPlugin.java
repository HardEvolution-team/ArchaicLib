package com.electrifiedded.archaiclib;

import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public class ExampleLoadingPlugin implements IFMLLoadingPlugin {
    @Override
    public @Nullable String[] getASMTransformerClass() {
        return null;
    }

    @Override
    public @Nullable String getModContainerClass() {
        return null;
    }

    @Override
    public @Nullable String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> map) {
        // before Forge loads any @Config: carry the standalone HaEv UtilAPI settings over, once
        java.io.File config = new java.io.File((java.io.File) map.get("mcLocation"), "config");
        copyMissing(new java.io.File(config, "haevutilapi"), new java.io.File(config, "archaiclib"));
        java.io.File grass = new java.io.File(config, "hyg.cfg"), moved = new java.io.File(config, "archaiclib/hyg.cfg");
        if (grass.isFile() && !moved.exists()) {
            try {
                moved.getParentFile().mkdirs();
                java.nio.file.Files.copy(grass.toPath(), moved.toPath());
            } catch (java.io.IOException e) {
                org.apache.logging.log4j.LogManager.getLogger("ArchaicLib").warn("Could not copy old config {}", grass, e);
            }
        }

    }

    private static void copyMissing(java.io.File from, java.io.File to) {
        java.io.File[] files = from.listFiles();
        if (files == null) return;
        for (java.io.File f : files) {
            java.io.File target = new java.io.File(to, f.getName());
            if (f.isDirectory()) copyMissing(f, target);
            else if (!target.exists()) {
                try {
                    target.getParentFile().mkdirs();
                    java.nio.file.Files.copy(f.toPath(), target.toPath());
                } catch (java.io.IOException e) {
                    org.apache.logging.log4j.LogManager.getLogger("ArchaicLib").warn("Could not copy old config {}", f, e);
                }
            }
        }
    }

    @Override
    public @Nullable String getAccessTransformerClass() {
        return null;
    }
}
