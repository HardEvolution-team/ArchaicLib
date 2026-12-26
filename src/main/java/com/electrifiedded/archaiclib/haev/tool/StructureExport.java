package com.electrifiedded.archaiclib.haev.tool;

import com.electrifiedded.archaiclib.haev.api.multiblock.codegen.PatternCodeGenerator;
import com.electrifiedded.archaiclib.haev.api.multiblock.io.CapturedStructure;
import com.electrifiedded.archaiclib.haev.api.multiblock.io.StructureJson;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes a captured structure to disk in JSON and/or Java (requirement §2.2 file export).
 * Returns the paths written so the command can report them to the player.
 */
public final class StructureExport {

    private StructureExport() {}

    public enum Format { JAVA, JSON, BOTH }

    public static List<String> export(String name, Format format, CapturedStructure s) throws Exception {
        ToolConfig cfg = ToolConfig.get();
        List<String> written = new ArrayList<>();

        if (format == Format.JSON || format == Format.BOTH) {
            File dir = new File(cfg.jsonDir);
            dir.mkdirs();
            File out = new File(dir, name + ".json");
            Files.write(out.toPath(), StructureJson.write(s).getBytes(StandardCharsets.UTF_8));
            written.add(out.getPath());
        }

        if (format == Format.JAVA || format == Format.BOTH) {
            String className = toClassName(name);
            String code = PatternCodeGenerator.generate(className, cfg.javaPackage, s);
            File dir = new File(cfg.javaDir, cfg.javaPackage.replace('.', '/'));
            dir.mkdirs();
            File out = new File(dir, className + ".java");
            Files.write(out.toPath(), code.getBytes(StandardCharsets.UTF_8));
            written.add(out.getPath());
        }
        return written;
    }

    private static String toClassName(String name) {
        StringBuilder sb = new StringBuilder();
        boolean up = true;
        for (char c : name.toCharArray()) {
            if (c == '_' || c == '-' || c == ' ') { up = true; continue; }
            sb.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        if (sb.length() == 0 || !Character.isJavaIdentifierStart(sb.charAt(0))) sb.insert(0, "Pattern");
        return sb.toString();
    }
}
