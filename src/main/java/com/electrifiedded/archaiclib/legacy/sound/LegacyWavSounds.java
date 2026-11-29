package com.electrifiedded.archaiclib.legacy.sound;

import net.minecraft.util.ResourceLocation;

import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pre-1.6 mods shipped their sounds as {@code .wav} (registered through SoundLoadEvent / soundPoolSounds.addSound).
 * 1.12 only looks for {@code sounds/<name>.ogg} and only has the OGG codec registered. Sounds listed here are looked up
 * as {@code sounds/<name>.wav} instead (Sound mixin) and played through paulscode's CodecWav (registered on the client).
 * Register the sound file names used in the port's sounds.json, e.g. {@code register("sunson:boss/boss_hurt1")}.
 */
public final class LegacyWavSounds {
    private static final Set<String> WAV = ConcurrentHashMap.newKeySet();
    private static boolean codec;

    private LegacyWavSounds() {}

    /** @param soundName the "name" of a sound file entry in sounds.json ("domain:path", no extension) */
    public static void register(String soundName) {
        WAV.add(new ResourceLocation(soundName).toString().toLowerCase(Locale.ROOT));
    }

    public static boolean isWav(ResourceLocation soundName) {
        return !WAV.isEmpty() && WAV.contains(soundName.toString());
    }

    public static Set<String> all() {
        return Collections.unmodifiableSet(WAV);
    }

    /** client: make paulscode decode .wav (the jar ships with the game, only the OGG codec is registered by default) */
    public static synchronized void registerCodec() {
        if (codec) return;
        codec = true;
        try {
            Class<?> cfg = Class.forName("paulscode.sound.SoundSystemConfig");
            Class<?> wav = Class.forName("paulscode.sound.codecs.CodecWav");
            cfg.getMethod("setCodec", String.class, Class.class).invoke(null, "wav", wav);
        } catch (Throwable t) {
            com.electrifiedded.archaiclib.ExampleMod.LOGGER.warn("WAV codec not available, legacy .wav sounds stay silent: {}", t.toString());
        }
    }
}
