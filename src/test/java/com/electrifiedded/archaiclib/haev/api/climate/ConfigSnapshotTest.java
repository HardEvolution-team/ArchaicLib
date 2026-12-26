package com.electrifiedded.archaiclib.haev.api.climate;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Server → client config sync and the client's restore-on-disconnect. */
class ConfigSnapshotTest {

    @Test
    void captureApplyRoundTripsEveryKindOfField() {
        Map<String, String> backup = ConfigSnapshot.capture(ClimateConfig.class);
        assertTrue(backup.containsKey("enabled"));
        assertTrue(backup.containsKey("rooms.maxVolume"));
        assertTrue(backup.containsKey("rooms.materials"));
        assertTrue(backup.containsKey("armor.slotWeights"));
        try {
            boolean enabled = ClimateConfig.enabled;
            int vol = ClimateConfig.rooms.maxVolume;
            String[] mats = ClimateConfig.rooms.materials.clone();
            double[] weights = ClimateConfig.armor.slotWeights.clone();

            // "Server" values.
            ClimateConfig.enabled = !enabled;
            ClimateConfig.rooms.maxVolume = 123;
            ClimateConfig.rooms.materials = new String[]{"a=1,2", "material:wood=0.1,1"};
            ClimateConfig.armor.slotWeights = new double[]{1, 2, 3, 4};
            Map<String, String> server = ConfigSnapshot.capture(ClimateConfig.class);

            ConfigSnapshot.apply(ClimateConfig.class, backup);
            assertEquals(enabled, ClimateConfig.enabled);
            assertEquals(vol, ClimateConfig.rooms.maxVolume);
            assertArrayEquals(mats, ClimateConfig.rooms.materials);
            assertArrayEquals(weights, ClimateConfig.armor.slotWeights);

            ConfigSnapshot.apply(ClimateConfig.class, server);
            assertEquals(!enabled, ClimateConfig.enabled);
            assertEquals(123, ClimateConfig.rooms.maxVolume);
            assertArrayEquals(new String[]{"a=1,2", "material:wood=0.1,1"}, ClimateConfig.rooms.materials);
            assertArrayEquals(new double[]{1, 2, 3, 4}, ClimateConfig.armor.slotWeights);
        } finally {
            ConfigSnapshot.apply(ClimateConfig.class, backup);
        }
    }

    @Test
    void unknownAndMalformedKeysAreIgnored() {
        Map<String, String> backup = ConfigSnapshot.capture(ClimateConfig.class);
        try {
            int vol = ClimateConfig.rooms.maxVolume;
            int n = ConfigSnapshot.apply(ClimateConfig.class,
                    Map.of("rooms.maxVolume", "not a number", "nope.field", "1", "missing", "x"));
            assertEquals(0, n);
            assertEquals(vol, ClimateConfig.rooms.maxVolume);
        } finally {
            ConfigSnapshot.apply(ClimateConfig.class, backup);
        }
    }

    @Test
    void emptyArraysSurvive() {
        Map<String, String> backup = ConfigSnapshot.capture(ClimateConfig.class);
        try {
            ClimateConfig.rooms.heaters = new String[0];
            Map<String, String> snap = ConfigSnapshot.capture(ClimateConfig.class);
            ClimateConfig.rooms.heaters = new String[]{"x=1"};
            ConfigSnapshot.apply(ClimateConfig.class, snap);
            assertEquals(0, ClimateConfig.rooms.heaters.length);
        } finally {
            ConfigSnapshot.apply(ClimateConfig.class, backup);
        }
    }
}
