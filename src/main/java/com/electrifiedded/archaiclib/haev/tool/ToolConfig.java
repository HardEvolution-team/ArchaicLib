package com.electrifiedded.archaiclib.haev.tool;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraftforge.fml.common.Loader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

/**
 * Light configuration for the Structure Tool (requirement §2.1 port tag, §2.2 output paths).
 * Backed by a plain properties file at {@code config/<modid>/multiblock.properties}, created
 * with defaults on first use — no Forge {@code @Config} ceremony needed.
 */
public final class ToolConfig {

    private static ToolConfig instance;

    public final String portTag;       // OreDictionary name that flags a block as a port target
    public final String jsonDir;       // where JSON structures are written
    public final String javaDir;       // where generated Java is written
    public final String javaPackage;   // package for generated Java

    private ToolConfig(Properties p, File configRoot) {
        this.portTag = p.getProperty("portTag", "blockMultiblockPort");
        this.jsonDir = p.getProperty("jsonDir",
                new File(configRoot, Tags.MOD_ID + "/structures").getPath());
        this.javaDir = p.getProperty("javaDir",
                new File(configRoot, Tags.MOD_ID + "/structures/generated-java").getPath());
        this.javaPackage = p.getProperty("javaPackage", "com.electrifiedded.archaiclib.haev.generated");
    }

    public static synchronized ToolConfig get() {
        if (instance == null) instance = load();
        return instance;
    }

    private static ToolConfig load() {
        File configRoot = Loader.instance().getConfigDir();
        File file = new File(configRoot, Tags.MOD_ID + "/multiblock.properties");
        Properties p = new Properties();
        if (file.exists()) {
            try (FileInputStream in = new FileInputStream(file)) {
                p.load(in);
            } catch (Exception e) {
                org.apache.logging.log4j.LogManager.getLogger("HaEvUtilAPI").warn("Failed to read {}, using defaults", file, e);
            }
        } else {
            // Seed defaults so the file is discoverable/editable.
            p.setProperty("portTag", "blockMultiblockPort");
            p.setProperty("jsonDir", new File(configRoot, Tags.MOD_ID + "/structures").getPath());
            p.setProperty("javaDir", new File(configRoot, Tags.MOD_ID + "/structures/generated-java").getPath());
            p.setProperty("javaPackage", "com.electrifiedded.archaiclib.haev.generated");
            try {
                file.getParentFile().mkdirs();
                try (FileOutputStream out = new FileOutputStream(file)) {
                    p.store(out, "HaEvUtilAPI multiblock Structure Tool config");
                }
            } catch (Exception e) {
                org.apache.logging.log4j.LogManager.getLogger("HaEvUtilAPI").warn("Failed to write default {}", file, e);
            }
        }
        return new ToolConfig(p, configRoot);
    }
}
