package com.electrifiedded.archaiclib.haev.api.gui.client;

import com.electrifiedded.archaiclib.haev.HaevModule;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Client-side store of the key bindings made in GUIs ({@link com.electrifiedded.archaiclib.haev.api.gui.elements.KeyBindElement}).
 * Bindings are plain {@code id -> LWJGL key code} pairs saved to {@code config/archaiclib/keybinds.cfg}.
 *
 * <p>Mods react to presses by registering a handler for an id prefix:
 * <pre>{@code GuiKeyBinds.addHandler("icwth.armor.", id -> Network.send(new ToggleMessage(id)));}</pre>
 * Presses are only reported in game (no screen open), once per key-down edge.
 */
@SideOnly(Side.CLIENT)
public final class GuiKeyBinds {

    public static final GuiKeyBinds INSTANCE = new GuiKeyBinds();

    private final Map<String, Integer> binds = new HashMap<>();
    private final Map<String, List<Consumer<String>>> handlers = new HashMap<>();
    private final Set<Integer> down = new HashSet<>();
    private Path file;
    private boolean registered;

    private GuiKeyBinds() {}

    /** Load the bindings and start polling (idempotent; the library calls it on client pre-init). */
    public static void init(Path configDir) {
        INSTANCE.file = configDir.resolve("archaiclib").resolve("keybinds.cfg");
        INSTANCE.load();
        if (!INSTANCE.registered) {
            INSTANCE.registered = true;
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(INSTANCE);
        }
    }

    /** Key code bound to {@code id}, or {@link Keyboard#KEY_NONE}. */
    public static int get(String id) {
        Integer k = INSTANCE.binds.get(id);
        return k == null ? Keyboard.KEY_NONE : k;
    }

    /** Bind {@code id} to {@code key} ({@link Keyboard#KEY_NONE} clears) and save. */
    public static void set(String id, int key) {
        if (key == Keyboard.KEY_NONE) INSTANCE.binds.remove(id);
        else INSTANCE.binds.put(id, key);
        INSTANCE.save();
    }

    /** Display name of the key bound to {@code id} ("—" when unbound). */
    public static String keyName(String id) {
        int k = get(id);
        if (k == Keyboard.KEY_NONE) return "—";
        String n = Keyboard.getKeyName(k);
        return n == null ? "#" + k : n;
    }

    /** Fire {@code handler(id)} whenever a bound id starting with {@code prefix} is pressed in game. */
    public static void addHandler(String prefix, Consumer<String> handler) {
        INSTANCE.handlers.computeIfAbsent(prefix, p -> new ArrayList<>()).add(handler);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        boolean inGame = mc.player != null && mc.currentScreen == null && mc.inGameHasFocus;
        for (Map.Entry<String, Integer> e : binds.entrySet()) {
            int key = e.getValue();
            boolean pressed = inGame && key > 0 && key < Keyboard.KEYBOARD_SIZE && Keyboard.isKeyDown(key);
            if (pressed && down.add(key)) fire(e.getKey());
            else if (!pressed) down.remove(key);
        }
    }

    private void fire(String id) {
        for (Map.Entry<String, List<Consumer<String>>> h : handlers.entrySet()) {
            if (!id.startsWith(h.getKey())) continue;
            for (Consumer<String> c : h.getValue()) {
                try {
                    c.accept(id);
                } catch (RuntimeException ex) {
                    HaevModule.LOGGER.error("Key bind handler failed for {}", id, ex);
                }
            }
        }
    }

    private void load() {
        binds.clear();
        if (file == null || !Files.isRegularFile(file)) return;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException ex) {
            HaevModule.LOGGER.warn("Could not read {}", file, ex);
            return;
        }
        for (String id : p.stringPropertyNames()) {
            try {
                int k = Integer.parseInt(p.getProperty(id).trim());
                if (k != Keyboard.KEY_NONE) binds.put(id, k);
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private void save() {
        if (file == null) return;
        Properties p = new Properties();
        for (Map.Entry<String, Integer> e : binds.entrySet()) p.setProperty(e.getKey(), String.valueOf(e.getValue()));
        try {
            Files.createDirectories(file.getParent());
            try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                p.store(w, "HaEv UtilAPI GUI key bindings (id = LWJGL key code)");
            }
        } catch (IOException ex) {
            HaevModule.LOGGER.warn("Could not write {}", file, ex);
        }
    }
}
