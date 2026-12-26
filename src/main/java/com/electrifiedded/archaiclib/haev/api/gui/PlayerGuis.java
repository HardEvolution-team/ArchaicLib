package com.electrifiedded.archaiclib.haev.api.gui;

import com.electrifiedded.archaiclib.haev.HaevModule;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Constructed GUIs that belong to the player rather than to a tile: worn armor, a held tool, a
 * backpack... Register a factory once (both sides, same order — e.g. in pre-init) and open it from the
 * server with {@link #open}. The window has no reach check: it stays open wherever the player walks
 * ({@link IGuiHost#isUsableBy} still applies — return false there when the target item is gone).
 *
 * <pre>{@code
 * static final ResourceLocation ARMOR = new ResourceLocation("mymod", "armor");
 * PlayerGuis.register(ARMOR, (player, slot) -> new ArmorGuiHost(player, slot));   // pre-init
 * PlayerGuis.open(player, ARMOR, 2);                                              // server side
 * }</pre>
 */
public final class PlayerGuis {

    /** GUI id routed by the library's {@code CommonGuiHandler} (x = factory index, y = argument). */
    public static final int GUI_ID = 7701;

    @FunctionalInterface
    public interface Factory {
        /** Build the host for {@code player}; {@code arg} is whatever was passed to {@link #open}. Null = refuse. */
        IGuiHost create(EntityPlayer player, int arg);
    }

    private static final List<Factory> FACTORIES = new ArrayList<>();
    private static final Map<ResourceLocation, Integer> IDS = new HashMap<>();

    private PlayerGuis() {}

    public static synchronized void register(ResourceLocation key, Factory factory) {
        if (IDS.containsKey(key)) throw new IllegalStateException("player GUI already registered: " + key);
        IDS.put(key, FACTORIES.size());
        FACTORIES.add(factory);
    }

    /** Open (server side) the player GUI {@code key} with argument {@code arg}. */
    public static void open(EntityPlayer player, ResourceLocation key, int arg) {
        Integer id = IDS.get(key);
        if (id == null) throw new IllegalArgumentException("unknown player GUI: " + key);
        player.openGui(HaevModule.host(), GUI_ID, player.world, id, arg, 0);
    }

    /** Used by the GUI handler. */
    public static IGuiHost create(int index, EntityPlayer player, int arg) {
        if (index < 0 || index >= FACTORIES.size()) return null;
        return FACTORIES.get(index).create(player, arg);
    }
}
