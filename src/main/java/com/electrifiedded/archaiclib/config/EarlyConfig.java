package com.electrifiedded.archaiclib.config;

import com.electrifiedded.archaiclib.flux.core.FluxConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Runs from the loading plugin, before Forge reads any {@code @Config}: takes over settings of older versions and of the
 * mods that became parts of the library, then fills the switches coremod patches and mixins depend on.
 */
public final class EarlyConfig {
    private static final Logger LOG = LogManager.getLogger("ArchaicLib");

    private EarlyConfig() {}

    public static void load(Path config) {
        Path own = config.resolve("archaiclib");
        try {
            copyMissing(config.resolve("haevutilapi").toFile(), own.toFile());
            copyMissing(config.resolve("hyg.cfg").toFile(), own.resolve("hyg.cfg").toFile());
            migrate(config, own);
            fill(Modules.class, read(own.resolve("modules.cfg")));
            fill(FluxConfig.class, read(own.resolve("flux.cfg")));
        } catch (IOException | RuntimeException e) {
            LOG.error("Could not prepare the config, some settings are at their defaults", e);
        }
        Modules.AtStart.remember();
    }

    private static void migrate(Path config, Path own) throws IOException {
        Path flux = config.resolve("unifiedflux.cfg");
        if (Files.notExists(own.resolve("flux.cfg")) && Files.isRegularFile(flux)) {
            Map<String, String> old = CfgText.values(read(flux)), now = new LinkedHashMap<>();
            if (old.containsKey("general/mode")) now.put("S:mode", old.get("general/mode"));
            String text = old.getOrDefault("general/client/hyeuText", old.get("general/client/heuText"));
            if (text != null) now.put("B:hyeuText", text);
            write(own.resolve("flux.cfg"), now);
        }
        if (Files.exists(own.resolve("modules.cfg"))) return;
        Map<String, String> now = new LinkedHashMap<>();
        move(own.resolve("world_shaders.cfg"), "general/horror/enabled", "horrorShader", now);
        move(own.resolve("texture_packs.cfg"), "general/gothic/enabled", "gothicTextures", now);
        move(own.resolve("climate.cfg"), "general/enabled", "climate", now);
        move(own.resolve("originals.cfg"), "general/autoDownload", "originalDownloads", now);
        // Who had the mod wants the module.
        if (Files.isRegularFile(flux)) now.put("B:unifiedFlux", "true");
        write(own.resolve("modules.cfg"), now);
    }

    /** Takes a switch out of its old file. */
    private static void move(Path file, String path, String name, Map<String, String> to) throws IOException {
        String text = read(file), value = CfgText.values(text).get(path);
        if (value == null) return;
        to.put("B:" + name, value);
        Files.writeString(file, CfgText.without(text, path), StandardCharsets.UTF_8);
    }

    /** Forge adds the other settings and the comments when it loads the file. */
    private static void write(Path file, Map<String, String> values) throws IOException {
        if (values.isEmpty()) return;
        StringBuilder text = new StringBuilder("# Configuration file\n\ngeneral {\n");
        values.forEach((name, value) -> text.append("    ").append(name).append('=').append(value).append('\n'));
        Files.createDirectories(file.getParent());
        Files.writeString(file, text.append("}\n"), StandardCharsets.UTF_8);
    }

    private static String read(Path file) throws IOException {
        return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
    }

    /** Only the switches: Forge reads the rest in time. */
    private static void fill(Class<?> type, String text) {
        Map<String, String> values = CfgText.values(text);
        for (Field f : type.getFields()) {
            String value = values.get("general/" + f.getName());
            if (value == null || f.getType() != boolean.class) continue;
            try {
                f.setBoolean(null, Boolean.parseBoolean(value));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static void copyMissing(File from, File to) {
        File[] files = from.listFiles();
        if (files != null) for (File f : files) copyMissing(f, new File(to, f.getName()));
        if (!from.isFile() || to.exists()) return;
        try {
            Files.createDirectories(to.toPath().getParent());
            Files.copy(from.toPath(), to.toPath());
        } catch (IOException e) {
            LOG.warn("Could not copy old config {}", from, e);
        }
    }
}
