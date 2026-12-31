package com.electrifiedded.archaiclib.modern.block;

import com.electrifiedded.archaiclib.original.OriginalModAssets;
import com.google.gson.*;
import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Serves 1.13+ (1.20) block/item assets of a modern mod's original jar to 1.12:
 * <ul>
 * <li>models: parents 1.12 lacks are mapped to their 1.12 twins (template_wall_post -> wall_post, slab -> half_slab,
 * door_bottom_left -> door_bottom, template_fence_gate -> fence_gate_closed ...), vanilla texture folders
 * block/ item/ -> blocks/ items/;</li>
 * <li>blockstates of the domain's registered blocks: variant keys are re-sorted like 1.12 writes them, properties the
 * 1.12 block lacks (waterlogged...) are dropped, properties the 1.20 file does not name are expanded over all values,
 * values are mapped (wall low/tall/none on boolean props), "" -> normal, model "ns:block/x" -> "ns:x";
 * multipart "when" is cleaned the same way.</li>
 * </ul>
 * Per-block {@link #keyMapper} rewrites 1.20 properties into the 1.12 block's own (button face+facing -> facing).
 * <pre>ModernAssetFixer.install("midnightlurker");</pre> (call in preInit, both sides; only acts on the client).
 */
public final class ModernAssetFixer {
    private ModernAssetFixer() {}

    private static final Logger LOG = LogManager.getLogger("ArchaicLib/ModernAssetFixer");
    private static final Set<String> DOMAINS = ConcurrentHashMap.newKeySet();
    private static final Map<String, String> PARENTS = new HashMap<>();
    /** 1.13+ vanilla texture path (blocks/x, items/x) -> 1.12 name; only applied to minecraft-namespace references */
    private static final Map<String, String> TEX = new HashMap<>();
    private static final Map<Block, Function<Map<String, String>, Map<String, String>>> KEY_MAPPERS = new ConcurrentHashMap<>();
    private static boolean installed;
    private static final Gson GSON = new GsonBuilder().create();

    static {
        String[][] p = {
                {"template_wall_post", "wall_post"}, {"template_wall_side", "wall_side"}, {"template_wall_side_tall", "wall_side"},
                {"template_fence_gate", "fence_gate_closed"}, {"template_fence_gate_open", "fence_gate_open"},
                {"template_fence_gate_wall", "wall_gate_closed"}, {"template_fence_gate_wall_open", "wall_gate_open"},
                {"template_orientable_trapdoor_bottom", "trapdoor_bottom"}, {"template_orientable_trapdoor_top", "trapdoor_top"},
                {"template_orientable_trapdoor_open", "trapdoor_open"}, {"template_trapdoor_bottom", "trapdoor_bottom"},
                {"template_trapdoor_top", "trapdoor_top"}, {"template_trapdoor_open", "trapdoor_open"},
                {"door_bottom_left", "door_bottom"}, {"door_bottom_right", "door_bottom_rh"},
                {"door_top_left", "door_top"}, {"door_top_right", "door_top_rh"},
                {"door_bottom_left_open", "door_bottom_rh"}, {"door_bottom_right_open", "door_bottom"},
                {"door_top_left_open", "door_top_rh"}, {"door_top_right_open", "door_top"},
                {"slab", "half_slab"}, {"cube_column_horizontal", "cube_column"}, {"slab_top", "upper_slab"},
                {"template_glass_pane_post", "pane_post"}, {"template_glass_pane_side", "pane_side"},
                {"template_glass_pane_side_alt", "pane_side_alt"}, {"template_glass_pane_noside", "pane_noside"},
                {"template_glass_pane_noside_alt", "pane_noside_alt"},
                {"grass_block", "grass_normal"}, {"template_torch", "torch"}, {"template_torch_wall", "torch_wall"},
                {"template_single_face", "block"}, {"leaves", "leaves"},
        };
        TEX.put("blocks/redstone_torch", "blocks/redstone_torch_on");
        for (String[] e : p) PARENTS.put("block/" + e[0], "block/" + e[1]);
        PARENTS.put("item/template_spawn_egg", "item/generated");
        // 1.13 flattening: vanilla texture names that changed (without the blocks/ items/ folder)
        String[] woods = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak"};
        String[] woods12 = {"oak", "spruce", "birch", "jungle", "acacia", "big_oak"};
        for (int i = 0; i < woods.length; i++) {
            TEX.put("blocks/" + woods[i] + "_planks", "blocks/planks_" + woods12[i]);
            TEX.put("blocks/" + woods[i] + "_log", "blocks/log_" + woods12[i]);
            TEX.put("blocks/" + woods[i] + "_log_top", "blocks/log_" + woods12[i] + "_top");
            TEX.put("blocks/" + woods[i] + "_leaves", "blocks/leaves_" + woods12[i]);
            TEX.put("blocks/" + woods[i] + "_door_bottom", "blocks/door_" + (i == 0 ? "wood" : woods12[i]) + "_lower");
            TEX.put("blocks/" + woods[i] + "_door_top", "blocks/door_" + (i == 0 ? "wood" : woods12[i]) + "_upper");
            TEX.put("blocks/" + woods[i] + "_sapling", "blocks/sapling_" + (i == 5 ? "roofed_oak" : woods12[i]));
            TEX.put("blocks/stripped_" + woods[i] + "_log", "blocks/log_" + woods12[i]);
            TEX.put("blocks/stripped_" + woods[i] + "_log_top", "blocks/log_" + woods12[i] + "_top");
        }
        String[][] t = {
                {"stone_bricks", "stonebrick"}, {"mossy_stone_bricks", "stonebrick_mossy"}, {"cracked_stone_bricks", "stonebrick_cracked"},
                {"chiseled_stone_bricks", "stonebrick_carved"}, {"bricks", "brick"}, {"grass_block_top", "grass_top"},
                {"grass_block_side", "grass_side"}, {"short_grass", "tallgrass"}, {"grass", "tallgrass"}, {"dirt_path_top", "grass_path_top"},
                {"rail", "rail_normal"}, {"powered_rail", "rail_golden"}, {"powered_rail_on", "rail_golden_powered"}, {"detector_rail", "rail_detector"}, {"detector_rail_on", "rail_detector_powered"},
                {"stonecutter_bottom", "stone_slab_top"}, {"smooth_stone_slab_side", "stone_slab_side"}, {"white_concrete_powder", "concrete_powder_white"}, {"light_blue_concrete_powder", "concrete_powder_light_blue"},
                {"activator_rail", "rail_activator"}, {"activator_rail_on", "rail_activator_powered"}, {"piston_top", "piston_top_normal"}, {"copper_block", "hardened_clay_stained_orange"}, {"cobblestone", "cobblestone"}, {"mossy_cobblestone", "cobblestone_mossy"}, {"smooth_stone", "stone_slab_top"},
                {"granite", "stone_granite"}, {"diorite", "stone_diorite"}, {"andesite", "stone_andesite"},
                {"polished_granite", "stone_granite_smooth"}, {"polished_diorite", "stone_diorite_smooth"}, {"polished_andesite", "stone_andesite_smooth"},
                {"nether_bricks", "nether_brick"}, {"red_nether_bricks", "red_nether_brick"}, {"end_stone_bricks", "end_bricks"},
                {"terracotta", "hardened_clay"}, {"snow", "snow"}, {"ice", "ice"}, {"packed_ice", "ice_packed"},
                {"iron_bars", "iron_bars"}, {"glass", "glass"}, {"glass_pane_top", "glass_pane_top"}, {"torch", "torch_on"},
                {"crafting_table_top", "crafting_table_top"}, {"furnace_front", "furnace_front_off"}, {"oak_trapdoor", "trapdoor"},
                {"iron_trapdoor", "iron_trapdoor"}, {"iron_door_bottom", "door_iron_lower"}, {"iron_door_top", "door_iron_upper"},
                {"cobweb", "web"}, {"magma", "magma"}, {"red_sand", "red_sand"}, {"sandstone", "sandstone_normal"},
                {"sandstone_top", "sandstone_top"}, {"redstone_lamp", "redstone_lamp_off"}, {"spawner", "mob_spawner"},
                {"bookshelf", "bookshelf"}, {"hay_block_side", "hay_block_side"}, {"podzol_top", "dirt_podzol_top"},
                {"coarse_dirt", "coarse_dirt"}, {"rooted_dirt", "dirt"}, {"anvil", "anvil_base"}, {"water_still", "water_still"}, {"lava_still", "lava_still"},
        };
        for (String[] e : t) TEX.put("blocks/" + e[0], "blocks/" + e[1]);
        String[] colors = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
        for (String c : colors) {
            String c12 = c.equals("light_gray") ? "silver" : c;
            TEX.put("blocks/" + c + "_wool", "blocks/wool_colored_" + c12);
            TEX.put("blocks/" + c + "_terracotta", "blocks/hardened_clay_stained_" + c12);
            TEX.put("blocks/" + c + "_stained_glass", "blocks/glass_" + c12);
            TEX.put("blocks/" + c + "_concrete", "blocks/concrete_" + c12);
        }
        String[][] it = {{"items/oak_door", "items/door_wood"}, {"items/stick", "items/stick"}, {"items/bone", "items/bone"},
                {"items/music_disc_13", "items/record_13"}, {"items/book", "items/book_normal"}, {"items/writable_book", "items/book_writable"},
                {"items/written_book", "items/book_written"}, {"items/enchanted_book", "items/book_enchanted"}};
        for (String[] e : it) TEX.put(e[0], e[1]);
    }


    /** extra 1.13 -> 1.12 vanilla texture renames for {@link #install} domains, e.g. "blocks/warped_planks" -> "blocks/planks_big_oak" */
    public static void textureAlias(String modern, String legacy) { TEX.put(modern, legacy); }

    /** Fix the assets of these domains (the mod's original namespace). */
    public static synchronized void install(String... domains) {
        DOMAINS.addAll(Arrays.asList(domains));
        if (installed) return;
        installed = true;
        OriginalModAssets.addTransformer(ModernAssetFixer::apply);
    }

    public static boolean handles(String domain) { return DOMAINS.contains(domain); }

    /** Rewrites one 1.20 variant (property -> value, already without unknown props) into the 1.12 block's. */
    public static void keyMapper(Block b, Function<Map<String, String>, Map<String, String>> fn) { KEY_MAPPERS.put(b, fn); }

    /** 1.20 button (face=floor|wall|ceiling, facing) -> 1.12 BlockButton facing (up/down/horizontal). */
    public static Map<String, String> buttonKeys(Map<String, String> in) {
        Map<String, String> out = new HashMap<>(in);
        String face = out.remove("face");
        if ("floor".equals(face)) out.put("facing", "up");
        else if ("ceiling".equals(face)) out.put("facing", "down");
        return out;
    }

    static byte[] apply(String path, byte[] data) {
        String p = path.toLowerCase(Locale.ROOT);
        boolean picture = p.endsWith(".png") && (p.contains("/textures/block/") || p.contains("/textures/item/"));
        if (!p.endsWith(".json") && !picture || !p.startsWith("assets/")) return data;
        int slash = p.indexOf('/', 7);
        String ns = p.substring(7, slash);
        if (!DOMAINS.contains(ns)) return data;
        String rest = p.substring(slash + 1);
        if (picture) return square(data);
        try {
            if (rest.startsWith("models/")) return model(data);
            if (rest.startsWith("blockstates/")) {
                Block b = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(ns, rest.substring(12, rest.length() - 5)));
                if (b == null || b.getRegistryName() == null || !b.getRegistryName().getNamespace().equals(ns)) return data;
                return blockstate(b, data);
            }
        } catch (RuntimeException e) {
            LOG.warn("Cannot convert {}", path, e);
        }
        return data;
    }

    private static JsonObject parse(byte[] data) { return new JsonParser().parse(new String(data, StandardCharsets.UTF_8)).getAsJsonObject(); }

    /**
     * 1.12 takes a block or item texture that is not square only as a strip of animation frames; 1.14+ also takes one
     * twice as wide as high. Its rows are doubled: the uv of the models count from 0 to 16 whatever the size.
     */
    private static byte[] square(byte[] data) {
        if (data.length < 24) return data;
        int w = java.nio.ByteBuffer.wrap(data, 16, 4).getInt(), h = java.nio.ByteBuffer.wrap(data, 20, 4).getInt();
        if (h <= 0 || w <= h || w % h != 0) return data;
        try {
            java.awt.image.BufferedImage in = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(data));
            java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(w, w, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < w; y++) out.setRGB(0, y, w, 1, in.getRGB(0, y * h / w, w, 1, null, 0, w), 0, w);
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(out, "png", b);
            return b.toByteArray();
        } catch (java.io.IOException | RuntimeException e) {
            LOG.warn("could not make a texture square: {}", e.toString());
            return data;
        }
    }

    private static byte[] out(JsonObject o) { return GSON.toJson(o).getBytes(StandardCharsets.UTF_8); }

    // ---- models ----

    static String vanillaRef(String ref) {
        String r = ref.startsWith("minecraft:") ? ref.substring(10) : ref;
        if (r.contains(":")) return ref;
        return r;
    }

    private static byte[] model(byte[] data) {
        JsonObject o = parse(data);
        if (o.has("children") && o.has("loader")) composite(o);
        if (o.has("parent")) {
            String par = o.get("parent").getAsString();
            String v = vanillaRef(par);
            if (!v.contains(":")) {
                String m = PARENTS.get(v);
                if (m != null) o.addProperty("parent", m);
                else o.addProperty("parent", v);
            }
        }
        if (o.has("textures") && o.get("textures").isJsonObject()) {
            for (Map.Entry<String, JsonElement> t : o.getAsJsonObject("textures").entrySet()) {
                if (!t.getValue().isJsonPrimitive()) continue;
                String v = t.getValue().getAsString();
                if (v.startsWith("#")) continue;
                String r = vanillaRef(v);
                if (r.contains(":")) continue;
                if (r.startsWith("block/")) r = "blocks/" + r.substring(6);
                else if (r.startsWith("item/")) r = "items/" + r.substring(5);
                r = TEX.getOrDefault(r, r);
                t.setValue(new JsonPrimitive(r));
            }
        }
        o.remove("render_type");
        // armour trims are not in 1.12; their models want pictures that 1.20 makes itself
        if (o.has("overrides") && o.get("overrides").isJsonArray()) {
            JsonArray keep = new JsonArray();
            for (JsonElement e : o.getAsJsonArray("overrides")) {
                JsonObject when = e.isJsonObject() ? e.getAsJsonObject().getAsJsonObject("predicate") : null;
                if (when == null || !when.has("trim_type") && !when.has("minecraft:trim_type")) keep.add(e);
            }
            if (keep.size() == 0) o.remove("overrides"); else o.add("overrides", keep);
        }
        return out(o);
    }

    /** a model of several parts for different render layers: all parts in one */
    private static void composite(JsonObject o) {
        JsonArray all = new JsonArray();
        JsonObject tex = o.has("textures") ? o.getAsJsonObject("textures") : new JsonObject();
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("children").entrySet()) {
            JsonObject c = e.getValue().getAsJsonObject();
            // a part that only points to another model would need that file
            if (!c.has("elements")) return;
            if (c.has("textures")) for (Map.Entry<String, JsonElement> t : c.getAsJsonObject("textures").entrySet()) tex.add(t.getKey(), t.getValue());
            all.addAll(c.getAsJsonArray("elements"));
        }
        o.add("textures", tex);
        o.add("elements", all);
        o.remove("children");
        o.remove("loader");
    }

    // ---- blockstates ----

    private static Map<String, IProperty<?>> props(Block b) {
        Map<String, IProperty<?>> m = new TreeMap<>();
        for (IProperty<?> p : b.getBlockState().getProperties()) m.put(p.getName(), p);
        return m;
    }

    private static <T extends Comparable<T>> String valueName(IProperty<T> p, String v) {
        for (T t : p.getAllowedValues()) if (p.getName(t).equals(v)) return v;
        if (p.getValueClass() == Boolean.class) {
            if (v.equals("low") || v.equals("tall")) return "true";
            if (v.equals("none")) return "false";
        }
        return null;
    }

    private static <T extends Comparable<T>> List<String> names(IProperty<T> p) {
        List<String> l = new ArrayList<>();
        for (T t : p.getAllowedValues()) l.add(p.getName(t));
        return l;
    }

    /** 1.20 key -> cleaned map or null when a value has no 1.12 counterpart */
    private static Map<String, String> clean(Block b, Map<String, IProperty<?>> props, String key) {
        Map<String, String> in = new HashMap<>();
        if (!key.isEmpty() && !key.equals("normal")) {
            for (String kv : key.split(",")) {
                int eq = kv.indexOf('=');
                if (eq > 0) in.put(kv.substring(0, eq).trim(), kv.substring(eq + 1).trim());
            }
        }
        Function<Map<String, String>, Map<String, String>> km = KEY_MAPPERS.get(b);
        if (km != null) in = km.apply(in);
        Map<String, String> out = new TreeMap<>();
        for (Map.Entry<String, String> e : in.entrySet()) {
            IProperty<?> p = props.get(e.getKey());
            if (p == null) continue;
            String v = valueName(p, e.getValue());
            if (v == null) return null;
            out.put(e.getKey(), v);
        }
        return out;
    }

    private static String fixModel(String m) {
        String v = vanillaRef(m);
        int c = v.indexOf(':');
        String ns = c < 0 ? "minecraft" : v.substring(0, c);
        String path = c < 0 ? v : v.substring(c + 1);
        // no such model in 1.12
        if (ns.equals("minecraft") && path.equals("block/air")) return "archaiclib:empty";
        if (path.startsWith("block/")) path = path.substring(6);
        else path = "../" + path; // models/block/../x
        return ns + ":" + path;
    }

    private static JsonElement fixModels(JsonElement e) {
        if (e.isJsonArray()) {
            JsonArray a = new JsonArray();
            for (JsonElement x : e.getAsJsonArray()) a.add(fixModels(x));
            return a;
        }
        JsonObject o = new JsonParser().parse(e.toString()).getAsJsonObject();
        if (o.has("model")) o.addProperty("model", fixModel(o.get("model").getAsString()));
        return o;
    }

    private static byte[] blockstate(Block b, byte[] data) {
        JsonObject o = parse(data);
        Map<String, IProperty<?>> props = props(b);
        if (o.has("variants")) {
            JsonObject out = new JsonObject();
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("variants").entrySet()) {
                Map<String, String> m = clean(b, props, e.getKey());
                if (m == null) continue;
                JsonElement models = fixModels(e.getValue());
                List<Map<String, String>> all = new ArrayList<>();
                all.add(m);
                for (Map.Entry<String, IProperty<?>> p : props.entrySet()) {
                    if (m.containsKey(p.getKey())) continue;
                    List<Map<String, String>> next = new ArrayList<>();
                    for (Map<String, String> x : all)
                        for (String v : names(p.getValue())) { Map<String, String> y = new TreeMap<>(x); y.put(p.getKey(), v); next.add(y); }
                    all = next;
                    if (all.size() > 4096) break;
                }
                for (Map<String, String> x : all) {
                    String k = key(x);
                    if (!out.has(k)) out.add(k, models);
                }
            }
            JsonObject r = new JsonObject();
            r.add("variants", out);
            return out(r);
        }
        if (o.has("multipart")) {
            JsonArray parts = new JsonArray();
            for (JsonElement pe : o.getAsJsonArray("multipart")) {
                JsonObject part = pe.getAsJsonObject();
                JsonObject np = new JsonObject();
                np.add("apply", fixModels(part.get("apply")));
                if (part.has("when")) {
                    JsonObject w = when(b, props, part.getAsJsonObject("when"));
                    if (w == null) continue;
                    if (w.size() > 0) np.add("when", w);
                }
                parts.add(np);
            }
            JsonObject r = new JsonObject();
            r.add("multipart", parts);
            return out(r);
        }
        return data;
    }

    private static JsonObject when(Block b, Map<String, IProperty<?>> props, JsonObject w) {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> e : w.entrySet()) {
            if (e.getKey().equals("OR") || e.getKey().equals("AND")) {
                JsonArray a = new JsonArray();
                for (JsonElement x : e.getValue().getAsJsonArray()) {
                    JsonObject c = when(b, props, x.getAsJsonObject());
                    if (c != null) a.add(c);
                }
                if (a.size() == 0) return null;
                out.add(e.getKey(), a);
                continue;
            }
            IProperty<?> p = props.get(e.getKey());
            if (p == null) continue;
            String raw = e.getValue().getAsString();
            boolean neg = raw.startsWith("!");
            if (neg) raw = raw.substring(1);
            LinkedHashSet<String> vals = new LinkedHashSet<>();
            for (String v : raw.split("\\|")) { String m = valueName(p, v); if (m != null) vals.add(m); }
            if (vals.isEmpty()) return null;
            out.addProperty(e.getKey(), (neg ? "!" : "") + String.join("|", vals));
        }
        return out;
    }

    private static String key(Map<String, String> m) {
        if (m.isEmpty()) return "normal";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) { if (sb.length() > 0) sb.append(','); sb.append(e.getKey()).append('=').append(e.getValue()); }
        return sb.toString();
    }
}
