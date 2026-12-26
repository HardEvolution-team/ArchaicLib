package com.electrifiedded.archaiclib.haev.api.ree.schematic;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The set of JSON schematics currently loaded: reads a folder of {@code *.json} files (recursively),
 * reports every error with its file and location, and swaps the resulting {@link SchematicPart}s
 * into the {@link PartRegistry}. World-free; the in-game reload that re-seats placed parts lives in
 * the mod glue.
 */
public final class SchematicLibrary {

    /** Example files shipped in the jar and copied into an empty schematics folder. */
    public static final String[] BUNDLED = {"README_schematics.md", "supercap_100kv.json",
            "led_flasher.json", "step_down_transformer.json", "adjustable_psu.json", "hv_multiplier.json", "nst_15kv.json"};
    public static final String BUNDLED_ROOT = "/assets/archaiclib/ree_schematics/";

    public record LoadResult(List<SchematicPart> parts, List<String> errors, int files) {}

    private static final Map<String, SchematicPart> CURRENT = new LinkedHashMap<>();

    private SchematicLibrary() {}

    /** Parse every {@code *.json} under {@code dir}. Bad files/schematics are skipped and reported. */
    public static LoadResult loadDirectory(Path dir) {
        List<SchematicPart> parts = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Map<String, String> origin = new HashMap<>();
        int files = 0;
        if (!Files.isDirectory(dir)) return new LoadResult(parts, errors, 0);
        List<Path> jsons;
        try (Stream<Path> s = Files.walk(dir)) {
            jsons = s.filter(p -> p.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".json")).sorted().toList();
        } catch (IOException ex) {
            errors.add(dir + ": " + ex.getMessage());
            return new LoadResult(parts, errors, 0);
        }
        for (Path p : jsons) {
            files++;
            String name = dir.relativize(p).toString().replace('\\', '/');
            try {
                String text = Files.readString(p, StandardCharsets.UTF_8);
                for (SchematicPart part : SchematicParser.parseAll(text, name)) {
                    String prev = origin.putIfAbsent(part.id(), name);
                    if (prev != null) {
                        errors.add(name + ": id \"" + part.id().substring(SchematicPart.ID_PREFIX.length())
                                + "\" is already defined in " + prev);
                        continue;
                    }
                    parts.add(part);
                }
            } catch (SchematicException ex) {
                errors.add(ex.getMessage());
            } catch (IOException ex) {
                errors.add(name + ": can't read: " + ex.getMessage());
            } catch (RuntimeException ex) {
                errors.add(name + ": " + ex);
            }
        }
        return new LoadResult(parts, errors, files);
    }

    /** Parse schematic sources received from a server: id → JSON object text. */
    public static List<SchematicPart> parseSources(Map<String, String> sources, List<String> errors) {
        List<SchematicPart> out = new ArrayList<>();
        for (Map.Entry<String, String> e : sources.entrySet()) {
            try {
                out.addAll(SchematicParser.parseAll(e.getValue(), "server:" + e.getKey()));
            } catch (RuntimeException ex) {
                errors.add(ex.getMessage());
            }
        }
        return out;
    }

    /**
     * Make {@code parts} the loaded set: register/replace each, and remove schematics that are no
     * longer defined. Definitions with an identical source keep their existing object.
     */
    public static synchronized void apply(List<SchematicPart> parts) {
        Map<String, SchematicPart> next = new LinkedHashMap<>();
        for (SchematicPart p : parts) next.put(p.id(), p);
        for (String id : new ArrayList<>(CURRENT.keySet())) {
            if (!next.containsKey(id)) PartRegistry.remove(id);
        }
        CURRENT.clear();
        for (SchematicPart p : next.values()) {
            PartDefinition existing = PartRegistry.get(p.id());
            if (existing instanceof SchematicPart sp && sp.source().equals(p.source())) {
                CURRENT.put(p.id(), sp);
                continue;
            }
            PartRegistry.registerOrReplace(p);
            CURRENT.put(p.id(), p);
        }
    }

    public static synchronized List<SchematicPart> current() { return new ArrayList<>(CURRENT.values()); }

    /** id → source text, for syncing to clients. */
    public static synchronized Map<String, String> sources() {
        Map<String, String> out = new LinkedHashMap<>();
        for (SchematicPart p : CURRENT.values()) out.put(p.id(), p.source());
        return out;
    }

    /** Whether the loaded set equals {@code sources} exactly (single player: nothing to re-parse). */
    public static synchronized boolean matches(Map<String, String> sources) {
        return sources().equals(sources);
    }

    /** Copy the bundled examples into {@code dir}: every bundled file that is not there yet (never overwrites). */
    public static void installExamples(Path dir) {
        try {
            Files.createDirectories(dir);
            for (String f : BUNDLED) {
                Path target = dir.resolve(f);
                if (Files.exists(target)) continue;
                try (InputStream in = SchematicLibrary.class.getResourceAsStream(BUNDLED_ROOT + f)) {
                    if (in != null) Files.copy(in, target);
                }
            }
        } catch (IOException ignored) {
            // A missing examples folder is not fatal.
        }
    }
}
