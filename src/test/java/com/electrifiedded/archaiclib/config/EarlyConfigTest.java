package com.electrifiedded.archaiclib.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EarlyConfigTest {
    @TempDir Path config;

    @AfterEach void defaults() {
        Modules.grass = Modules.originalDownloads = true;
        Modules.horrorShader = Modules.climate = Modules.gothicTextures = Modules.unifiedFlux = false;
    }

    private void put(String file, String text) throws IOException {
        Path p = config.resolve(file);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text);
    }

    private Map<String, String> values(String file) throws IOException { return CfgText.values(Files.readString(config.resolve(file))); }

    @Test void readsPathsAndSkipsLists() {
        String text = "general {\r\n    S:list <\r\n        B:grass=false\r\n        }\r\n     >\r\n    \"two words\" {\r\n        B:\"a b\"=true\r\n    }\r\n    I:x=\r\n}\r\n";
        assertEquals(Map.of("general/two words/a b", "true", "general/x", ""), CfgText.values(text));
        assertEquals(text, CfgText.without(text, "none"));
    }

    @Test void removesOnlyTheValueAndItsComment() {
        String text = "general {\n    # Master\n    # switch\n    B:enabled=true\n\n    # Other\n    modules {\n        B:enabled=true\n    }\n}\n";
        assertEquals("general {\n\n    # Other\n    modules {\n        B:enabled=true\n    }\n}\n", CfgText.without(text, "general/enabled"));
    }

    @Test void takesOverOldSwitches() throws IOException {
        put("archaiclib/world_shaders.cfg", "general {\n    horror {\n        B:enabled=true\n        D:fog=2.0\n    }\n}\n");
        put("archaiclib/climate.cfg", "general {\n    B:enabled=true\n    modules {\n        B:body=false\n    }\n}\n");
        put("archaiclib/originals.cfg", "general {\n    B:autoDownload=false\n}\n");
        put("unifiedflux.cfg", "general {\n    S:mode=EU\n    client {\n        B:hyeuText=false\n    }\n}\n");
        EarlyConfig.load(config);
        assertTrue(Modules.horrorShader && Modules.climate && Modules.unifiedFlux && Modules.grass);
        assertFalse(Modules.originalDownloads || Modules.gothicTextures);
        assertEquals(Map.of("general/horror/fog", "2.0"), values("archaiclib/world_shaders.cfg"));
        assertEquals(Map.of("general/modules/body", "false"), values("archaiclib/climate.cfg"));
        assertEquals(Map.of("general/mode", "EU", "general/hyeuText", "false"), values("archaiclib/flux.cfg"));
        com.electrifiedded.archaiclib.flux.core.FluxConfig.hyeuText = true;
    }

    @Test void laterStartsKeepTheFile() throws IOException {
        put("unifiedflux.cfg", "general {\n}\n");
        put("archaiclib/modules.cfg", "general {\n    B:grass=false\n    B:unifiedFlux=false\n}\n");
        EarlyConfig.load(config);
        assertFalse(Modules.grass || Modules.unifiedFlux);
    }

    @Test void nothingIsWrittenOnAFreshInstall() throws IOException {
        EarlyConfig.load(config);
        try (var files = Files.list(config)) { assertEquals(0, files.count()); }
    }
}
