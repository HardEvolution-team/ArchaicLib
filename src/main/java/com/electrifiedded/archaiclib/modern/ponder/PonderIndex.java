/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import com.electrifiedded.archaiclib.modern.world.ModernItems;
import com.electrifiedded.archaiclib.original.OriginalModAssets;
import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;

import javax.annotation.Nullable;
import java.io.*;
import java.util.*;

/** All scenes and groups. Mods add theirs with {@link #plugin} while they load; what they add is asked for at first use. */
public final class PonderIndex {
    private PonderIndex() {}
    public interface StoryBoard { void program(SceneBuilder b, SceneBuildingUtil u); }
    private static final class Entry {
        final ResourceLocation subject, schematic; final StoryBoard board; final Set<ResourceLocation> tags = new LinkedHashSet<>(); final String port;
        Entry(ResourceLocation subject, ResourceLocation schematic, StoryBoard b, String port) { this.subject = subject; this.schematic = schematic; board = b; this.port = port; }
    }
    static final Map<String, PonderBridge> BRIDGES = new LinkedHashMap<>();
    private static final Map<String, Runnable> PLUGINS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, List<Entry>> SCENES = new LinkedHashMap<>();
    static final Map<ResourceLocation, PonderTag> TAGS = new LinkedHashMap<>();
    static final List<PonderTag> LISTED = new ArrayList<>();
    private static final Map<String, ResourceLocation> BY_ITEM = new HashMap<>();
    private static boolean ready;
    private static String current = "";

    /** @param port the mod whose original jar has the schematics; @param add calls {@link #scene} and {@link #tag} */
    public static void plugin(String port, @Nullable PonderBridge b, Runnable add) {
        PLUGINS.put(port, add);
        if (b != null) BRIDGES.put(port, b);
        PonderTooltip.install();
    }
    @Nullable static PonderBridge bridge(String block) { return BRIDGES.get(block.substring(0, block.indexOf(':'))); }

    public static void scene(ResourceLocation subject, String schematic, StoryBoard b, ResourceLocation... tags) {
        Entry e = new Entry(subject, new ResourceLocation(current, schematic), b, current);
        e.tags.addAll(Arrays.asList(tags));
        SCENES.computeIfAbsent(subject, k -> new ArrayList<>()).add(e);
    }
    /** @param texture 16 x 16; null = the icon is shown */
    public static void tag(ResourceLocation id, @Nullable ResourceLocation texture, ItemStack icon, ItemStack main, boolean listed) {
        PonderTag t = new PonderTag(id, texture, icon, main);
        TAGS.put(id, t);
        if (listed) LISTED.add(t);
    }
    public static void addToTag(ResourceLocation tag, ResourceLocation... subjects) { PonderTag t = TAGS.get(tag); if (t != null) t.subjects.addAll(Arrays.asList(subjects)); }

    private static void ready() {
        if (ready) return;
        ready = true;
        PLUGINS.forEach((k, r) -> { current = k; try { r.run(); } catch (RuntimeException | LinkageError e) { PonderWorld.LOG.error("The scenes of {} cannot be used", k, e); } });
        for (ResourceLocation s : SCENES.keySet()) { ItemStack i = stack(s); if (!i.isEmpty()) BY_ITEM.putIfAbsent(key(i), s); }
    }
    private static String key(ItemStack s) { return s.getItem().getRegistryName() + (s.getHasSubtypes() ? "/" + s.getMetadata() : ""); }
    /** what 1.12.2 has for it; empty if nothing */
    static ItemStack stack(ResourceLocation id) { ItemStack s = ModernItems.exact(id.toString()); return s == null ? ItemStack.EMPTY : s; }

    public static Set<ResourceLocation> subjects() { ready(); return SCENES.keySet(); }
    @Nullable public static ResourceLocation subjectOf(ItemStack s) { ready(); return s.isEmpty() ? null : BY_ITEM.get(key(s)); }
    static List<PonderTag> tagsOf(ResourceLocation subject) { ready(); List<PonderTag> l = new ArrayList<>(); for (PonderTag t : TAGS.values()) if (t.subjects.contains(subject)) l.add(t); return l; }
    static List<PonderTag> listed() { ready(); return LISTED; }

    /** the scenes of something, ready to play */
    public static List<PonderScene> compile(ResourceLocation subject) {
        ready();
        List<PonderScene> l = new ArrayList<>();
        for (Entry e : SCENES.getOrDefault(subject, Collections.emptyList())) {
            try {
                PonderWorld w = new PonderWorld(Minecraft.getMinecraft().world);
                w.load(schematic(e));
                PonderScene s = new PonderScene(w, e.port, subject, e.tags);
                e.board.program(s.builder(), s.util());
                s.begin();
                l.add(s);
            } catch (IOException | RuntimeException | LinkageError x) { PonderWorld.LOG.error("The scene {} of {} cannot be shown", e.schematic, subject, x); }
        }
        return l;
    }
    private static NBTTagCompound schematic(Entry e) throws IOException {
        byte[] b = OriginalModAssets.readOriginal(e.port, "assets/" + e.schematic.getNamespace() + "/ponder/" + e.schematic.getPath() + ".nbt");
        if (b == null) throw new FileNotFoundException(e.schematic.toString());
        return CompressedStreamTools.readCompressed(new ByteArrayInputStream(b));
    }

    /** Plays every scene to its end without showing it. @return a line for each that went wrong */
    public static List<String> check() {
        List<String> l = new ArrayList<>();
        ready();
        int n = 0;
        for (ResourceLocation s : new ArrayList<>(SCENES.keySet())) {
            List<PonderScene> all = compile(s);
            if (all.size() != SCENES.get(s).size()) l.add(s + ": " + (SCENES.get(s).size() - all.size()) + " scenes missing");
            if (stack(s).isEmpty()) l.add(s + ": no item");
            for (PonderScene p : all) {
                n++;
                for (int t = 0; !p.finished && t < 20000; t++) p.tick();
                if (!p.finished) l.add(s + " " + p.id + ": does not end");
                if (p.failures > 0 || !p.world.broken.isEmpty()) l.add(s + " " + p.id + ": " + p.failures + " steps, " + p.world.broken);
                if (p.title().contains(".ponder.")) l.add(s + " " + p.id + ": no title");
                p.delete();
            }
        }
        l.add(0, n + " scenes of " + SCENES.size() + " subjects played");
        return l;
    }
}
