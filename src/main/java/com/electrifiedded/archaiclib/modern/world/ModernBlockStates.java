package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityBed;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * 1.13+ ("flattened") block states -> 1.12 block states, for structure templates, block ids in data files and items
 * of modern mods. Same-named 1.12 blocks are used as they are, colour/wood/stone families go to the 1.12 block with
 * the right variant, blocks 1.12 does not have get the closest-looking 1.12 block (deepslate -> stone family,
 * blackstone -> dark nether bricks/black clay, lanterns -> torches...). Properties that exist with the same name on
 * the 1.12 block (facing, half, axis, open, part...) are copied; the rest is dropped (1.12 computes connections).
 * <p>
 * Mods add or override entries with {@link #register}. Results are cached per (name, properties).
 */
public final class ModernBlockStates {
    private ModernBlockStates() {}

    private static final Logger LOG = LogManager.getLogger("ArchaicLib/ModernBlockStates");

    /** A converted state plus what has to be done to its tile entity (bed colour etc.). */
    public static final class Resolved {
        public final IBlockState state;
        @Nullable public final Consumer<TileEntity> tileInit;

        Resolved(IBlockState state, @Nullable Consumer<TileEntity> tileInit) { this.state = state; this.tileInit = tileInit; }
    }

    private static final Map<String, BiFunction<String, Map<String, String>, Resolved>> CUSTOM = new ConcurrentHashMap<>();
    private static final Map<String, Resolved> CACHE = new ConcurrentHashMap<>();
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static final Resolved SKIP = new Resolved(null, null);

    /** Custom conversion for a modern block id (with namespace), e.g. a mod's own blocks in its structures. */
    public static void register(String modernId, BiFunction<String, Map<String, String>, Resolved> fn) {
        CUSTOM.put(modernId, fn);
        CACHE.clear();
    }

    /** Fixed 1.12 state for a modern block id. */
    public static void register(String modernId, IBlockState state) { register(modernId, (n, p) -> new Resolved(state, null)); }

    public static Resolved of(IBlockState s) { return new Resolved(s, null); }

    public static Resolved of(IBlockState s, Consumer<TileEntity> init) { return new Resolved(s, init); }

    /** The 1.12 state, or null for blocks that are not placed (air, structure void, jigsaw, structure block). */
    @Nullable
    public static IBlockState state(String name, Map<String, String> props) {
        Resolved r = resolve(name, props);
        return r == null ? null : r.state;
    }

    /** Full conversion; null for blocks that are not placed. */
    @Nullable
    public static Resolved resolve(String name, @Nullable Map<String, String> props) {
        if (props == null) props = Collections.emptyMap();
        if (!name.contains(":")) name = "minecraft:" + name;
        String key = name + props;
        Resolved r = CACHE.get(key);
        if (r == null) {
            r = compute(name, props);
            if (r == null) r = SKIP;
            CACHE.put(key, r);
        }
        return r == SKIP ? null : r;
    }

    // ------------------------------------------------------------------ tables

    static final String[] COLORS = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
    private static final Map<String, String> WOOD_ALIAS = new HashMap<>();
    private static final Map<String, String> EXACT = new HashMap<>();
    /** stone-like material -> {full block spec, stairs block, slab spec, wall spec} */
    private static final Map<String, String[]> STONE = new HashMap<>();

    static {
        for (String w : new String[]{"oak", "spruce", "birch", "jungle", "acacia", "dark_oak"}) WOOD_ALIAS.put(w, w);
        WOOD_ALIAS.put("mangrove", "jungle");
        WOOD_ALIAS.put("crimson", "acacia");
        WOOD_ALIAS.put("warped", "dark_oak");
        WOOD_ALIAS.put("cherry", "birch");
        WOOD_ALIAS.put("bamboo", "birch");
        WOOD_ALIAS.put("pale_oak", "birch");

        String[] cobble = {"cobblestone", "stone_stairs", "stone_slab[variant=cobblestone]", "cobblestone_wall[variant=cobblestone]"};
        String[] mossy = {"mossy_cobblestone", "stone_stairs", "stone_slab[variant=cobblestone]", "cobblestone_wall[variant=mossy_cobblestone]"};
        String[] stone = {"stone", "stone_stairs", "stone_slab[variant=stone]", "cobblestone_wall[variant=cobblestone]"};
        String[] bricks = {"stonebrick", "stone_brick_stairs", "stone_slab[variant=stone_brick]", "cobblestone_wall[variant=cobblestone]"};
        String[] dark = {"nether_brick", "nether_brick_stairs", "stone_slab[variant=nether_brick]", "nether_brick_fence"};
        STONE.put("cobblestone", cobble);
        STONE.put("mossy_cobblestone", mossy);
        STONE.put("stone", stone);
        STONE.put("smooth_stone", new String[]{"double_stone_slab[variant=stone,seamless=true]", "stone_stairs", "stone_slab[variant=stone]", cobble[3]});
        STONE.put("stone_brick", bricks);
        STONE.put("stone_bricks", bricks);
        STONE.put("mossy_stone_brick", new String[]{"stonebrick[variant=mossy_stonebrick]", "stone_brick_stairs", "stone_slab[variant=stone_brick]", mossy[3]});
        STONE.put("mossy_stone_bricks", STONE.get("mossy_stone_brick"));
        STONE.put("cracked_stone_bricks", new String[]{"stonebrick[variant=cracked_stonebrick]", "stone_brick_stairs", "stone_slab[variant=stone_brick]", cobble[3]});
        STONE.put("chiseled_stone_bricks", new String[]{"stonebrick[variant=chiseled_stonebrick]", "stone_brick_stairs", "stone_slab[variant=stone_brick]", cobble[3]});
        for (String s : new String[]{"granite", "diorite", "andesite"}) {
            STONE.put(s, new String[]{"stone[variant=" + s + "]", "stone_stairs", "stone_slab[variant=cobblestone]", cobble[3]});
            STONE.put("polished_" + s, new String[]{"stone[variant=smooth_" + s + "]", "stone_brick_stairs", "stone_slab[variant=stone_brick]", cobble[3]});
        }
        STONE.put("brick", new String[]{"brick_block", "brick_stairs", "stone_slab[variant=brick]", cobble[3]});
        STONE.put("bricks", STONE.get("brick"));
        STONE.put("mud_brick", STONE.get("brick"));
        STONE.put("mud_bricks", STONE.get("brick"));
        STONE.put("packed_mud", STONE.get("brick"));
        for (String s : new String[]{"sandstone", "smooth_sandstone", "cut_sandstone", "chiseled_sandstone"})
            STONE.put(s, new String[]{s.equals("sandstone") ? "sandstone" : "sandstone[type=" + (s.startsWith("chiseled") ? "chiseled" : "smooth") + "_sandstone]",
                    "sandstone_stairs", "stone_slab[variant=sand]", cobble[3]});
        for (String s : new String[]{"red_sandstone", "smooth_red_sandstone", "cut_red_sandstone", "chiseled_red_sandstone"})
            STONE.put(s, new String[]{s.equals("red_sandstone") ? "red_sandstone" : "red_sandstone[type=" + (s.startsWith("chiseled") ? "chiseled" : "smooth") + "_red_sandstone]",
                    "red_sandstone_stairs", "stone_slab2[variant=red_sandstone]", cobble[3]});
        STONE.put("nether_brick", dark);
        STONE.put("nether_bricks", dark);
        STONE.put("red_nether_brick", new String[]{"red_nether_brick", "nether_brick_stairs", "stone_slab[variant=nether_brick]", "nether_brick_fence"});
        STONE.put("red_nether_bricks", STONE.get("red_nether_brick"));
        STONE.put("quartz", new String[]{"quartz_block", "quartz_stairs", "stone_slab[variant=quartz]", cobble[3]});
        STONE.put("smooth_quartz", STONE.get("quartz"));
        STONE.put("purpur", new String[]{"purpur_block", "purpur_stairs", "purpur_slab", cobble[3]});
        STONE.put("prismarine", new String[]{"prismarine", "stone_brick_stairs", "stone_slab[variant=stone_brick]", cobble[3]});
        STONE.put("prismarine_brick", new String[]{"prismarine[variant=prismarine_bricks]", "stone_brick_stairs", "stone_slab[variant=stone_brick]", cobble[3]});
        STONE.put("dark_prismarine", new String[]{"prismarine[variant=dark_prismarine]", "stone_brick_stairs", "stone_slab[variant=stone_brick]", cobble[3]});
        STONE.put("end_stone_brick", new String[]{"end_bricks", "stone_brick_stairs", "stone_slab[variant=stone_brick]", cobble[3]});
        STONE.put("end_stone_bricks", STONE.get("end_stone_brick"));
        // 1.16+ / 1.17+ stones without a 1.12 block: closest look
        STONE.put("cobbled_deepslate", cobble);
        STONE.put("deepslate", stone);
        STONE.put("polished_deepslate", new String[]{"stone[variant=smooth_andesite]", "stone_brick_stairs", "stone_slab[variant=stone_brick]", cobble[3]});
        STONE.put("deepslate_brick", bricks);
        STONE.put("deepslate_bricks", bricks);
        STONE.put("deepslate_tile", bricks);
        STONE.put("deepslate_tiles", bricks);
        STONE.put("cracked_deepslate_bricks", STONE.get("cracked_stone_bricks"));
        STONE.put("cracked_deepslate_tiles", STONE.get("cracked_stone_bricks"));
        STONE.put("chiseled_deepslate", STONE.get("chiseled_stone_bricks"));
        STONE.put("reinforced_deepslate", new String[]{"obsidian", "nether_brick_stairs", "stone_slab[variant=nether_brick]", "nether_brick_fence"});
        STONE.put("blackstone", new String[]{"stained_hardened_clay[color=black]", "nether_brick_stairs", "stone_slab[variant=nether_brick]", "nether_brick_fence"});
        STONE.put("polished_blackstone", STONE.get("blackstone"));
        STONE.put("gilded_blackstone", STONE.get("blackstone"));
        STONE.put("polished_blackstone_brick", dark);
        STONE.put("polished_blackstone_bricks", dark);
        STONE.put("cracked_polished_blackstone_bricks", dark);
        STONE.put("chiseled_polished_blackstone", dark);
        STONE.put("tuff", STONE.get("andesite"));
        STONE.put("polished_tuff", STONE.get("polished_andesite"));
        STONE.put("tuff_brick", bricks);
        STONE.put("tuff_bricks", bricks);
        STONE.put("basalt", STONE.get("andesite"));
        STONE.put("polished_basalt", STONE.get("polished_andesite"));
        STONE.put("smooth_basalt", STONE.get("polished_andesite"));
        STONE.put("calcite", STONE.get("polished_diorite"));
        STONE.put("dripstone_block", STONE.get("granite"));

        String[][] exact = {
                {"grass_block", "grass"}, {"short_grass", "tallgrass[type=tall_grass]"}, {"grass", "tallgrass[type=tall_grass]"},
                {"fern", "tallgrass[type=fern]"}, {"dead_bush", "deadbush"}, {"coarse_dirt", "dirt[variant=coarse_dirt]"},
                {"podzol", "dirt[variant=podzol]"}, {"rooted_dirt", "dirt"}, {"mud", "dirt[variant=coarse_dirt]"},
                {"dirt_path", "grass_path"}, {"farmland", "farmland"}, {"mycelium", "mycelium"},
                {"soul_soil", "soul_sand"}, {"cobweb", "web"}, {"chiseled_bookshelf", "bookshelf"}, {"note_block", "noteblock"},
                {"torch", "torch"}, {"soul_torch", "torch"}, {"wall_torch", "torch"}, {"soul_wall_torch", "torch"},
                {"redstone_wall_torch", "redstone_torch"}, {"lantern", "torch"}, {"soul_lantern", "torch"}, {"candle", "torch"},
                {"campfire", "netherrack"}, {"soul_campfire", "netherrack"},
                {"chain", "iron_bars"}, {"ochre_froglight", "glowstone"}, {"verdant_froglight", "glowstone"},
                {"pearlescent_froglight", "glowstone"}, {"shroomlight", "glowstone"}, {"barrel", "chest"},
                {"smoker", "furnace"}, {"blast_furnace", "furnace"}, {"cartography_table", "crafting_table"},
                {"fletching_table", "crafting_table"}, {"smithing_table", "crafting_table"}, {"loom", "crafting_table"},
                {"composter", "cauldron"}, {"lectern", "bookshelf"}, {"grindstone", "anvil"}, {"stonecutter", "double_stone_slab[variant=stone,seamless=true]"},
                {"bell", "gold_block"}, {"spawner", "mob_spawner"}, {"snow", "snow_layer"}, {"snow_block", "snow"},
                {"powder_snow", "snow"}, {"terracotta", "hardened_clay"}, {"magma_block", "magma"},
                {"nether_wart_block", "nether_wart_block"}, {"warped_wart_block", "nether_wart_block"},
                {"crimson_nylium", "netherrack"}, {"warped_nylium", "netherrack"}, {"nether_gold_ore", "quartz_ore"},
                {"ancient_debris", "obsidian"}, {"crying_obsidian", "obsidian"}, {"respawn_anchor", "obsidian"},
                {"lodestone", "stonebrick[variant=chiseled_stonebrick]"}, {"target", "hay_block"},
                {"glass_pane", "glass_pane"}, {"tinted_glass", "stained_glass[color=black]"},
                {"iron_chain", "iron_bars"}, {"lily_pad", "waterlily"}, {"sugar_cane", "reeds"},
                {"cave_vines", "vine"}, {"twisting_vines", "vine"}, {"weeping_vines", "vine"}, {"glow_lichen", "vine"},
                {"moss_block", "leaves[variant=oak,decayable=false,check_decay=false]"}, {"moss_carpet", "carpet[color=green]"},
                {"azalea_leaves", "leaves[variant=oak,decayable=false,check_decay=false]"},
                {"flowering_azalea_leaves", "leaves[variant=oak,decayable=false,check_decay=false]"},
                {"hay_block", "hay_block"}, {"bone_block", "bone_block"}, {"poppy", "red_flower[type=poppy]"},
                {"dandelion", "yellow_flower"}, {"blue_orchid", "red_flower[type=blue_orchid]"}, {"allium", "red_flower[type=allium]"},
                {"azure_bluet", "red_flower[type=houstonia]"}, {"red_tulip", "red_flower[type=red_tulip]"},
                {"orange_tulip", "red_flower[type=orange_tulip]"}, {"white_tulip", "red_flower[type=white_tulip]"},
                {"pink_tulip", "red_flower[type=pink_tulip]"}, {"oxeye_daisy", "red_flower[type=oxeye_daisy]"},
                {"cornflower", "red_flower[type=blue_orchid]"}, {"lily_of_the_valley", "red_flower[type=oxeye_daisy]"},
                {"wither_rose", "red_flower[type=poppy]"}, {"sunflower", "double_plant[variant=sunflower]"},
                {"lilac", "double_plant[variant=syringa]"}, {"rose_bush", "double_plant[variant=rose]"},
                {"peony", "double_plant[variant=paeonia]"}, {"tall_grass", "double_plant[variant=double_grass]"},
                {"large_fern", "double_plant[variant=double_fern]"}, {"melon", "melon_block"}, {"jack_o_lantern", "lit_pumpkin"},
                {"carved_pumpkin", "pumpkin"}, {"nether_portal", "portal"}, {"end_stone", "end_stone"},
                {"iron_bars", "iron_bars"}, {"bricks", "brick_block"}, {"nether_bricks", "nether_brick"},
                {"red_nether_bricks", "red_nether_brick"}, {"cauldron", "cauldron"}, {"water_cauldron", "cauldron[level=3]"},
                {"lava_cauldron", "cauldron"}, {"powder_snow_cauldron", "cauldron"}, {"enchanting_table", "enchanting_table"},
                {"oak_sign", "standing_sign"}, {"oak_wall_sign", "wall_sign"}, {"player_head", "skull"},
                {"skeleton_skull", "skull"}, {"skeleton_wall_skull", "skull"}, {"redstone_lamp", "redstone_lamp"},
                {"slime_block", "slime"}, {"sea_lantern", "sea_lantern"}, {"kelp", "air"}, {"kelp_plant", "air"},
                {"seagrass", "air"}, {"tall_seagrass", "air"}, {"bubble_column", "water"}, {"light", "air"},
                {"amethyst_block", "purpur_block"}, {"budding_amethyst", "purpur_block"}, {"copper_block", "hardened_clay"},
                {"raw_iron_block", "iron_block"}, {"raw_gold_block", "gold_block"}, {"sculk", "stained_hardened_clay[color=cyan]"},
                {"decorated_pot", "flower_pot"}, {"scaffolding", "fence"}, {"honey_block", "slime"}, {"honeycomb_block", "hay_block"},
                {"bee_nest", "hay_block"}, {"beehive", "hay_block"}, {"dried_kelp_block", "coal_block"},
                {"hanging_roots", "air"}, {"spore_blossom", "air"}, {"pointed_dripstone", "air"}, {"sculk_vein", "air"},
        };
        for (String[] e : exact) EXACT.put(e[0], e[1]);
    }

    // ------------------------------------------------------------------ conversion

    @Nullable
    private static Resolved compute(String name, Map<String, String> props) {
        BiFunction<String, Map<String, String>, Resolved> c = CUSTOM.get(name);
        if (c != null) return c.apply(name, props);
        String ns = name.substring(0, name.indexOf(':')), id = name.substring(name.indexOf(':') + 1);
        if (!ns.equals("minecraft")) {
            Block b = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(name));
            if (b != null && b != Blocks.AIR && ForgeRegistries.BLOCKS.containsKey(new ResourceLocation(name)))
                return new Resolved(copy(b.getDefaultState(), props), null);
            warn(name);
            return null;
        }
        if (id.equals("air") || id.equals("cave_air") || id.equals("void_air")) return new Resolved(Blocks.AIR.getDefaultState(), null);
        if (id.equals("structure_void") || id.equals("structure_block") || id.equals("jigsaw")) return null;

        // colours
        for (int i = 0; i < COLORS.length; i++) {
            String col = COLORS[i];
            if (!id.startsWith(col + "_")) continue;
            String rest = id.substring(col.length() + 1);
            EnumDyeColor dye = EnumDyeColor.byMetadata(i);
            String c12 = "[color=" + dye.getName() + "]";
            switch (rest) {
                case "wool": return spec("wool" + c12, props);
                case "carpet": return spec("carpet" + c12, props);
                case "concrete": return spec("concrete" + c12, props);
                case "concrete_powder": return spec("concrete_powder" + c12, props);
                case "terracotta": return spec("stained_hardened_clay" + c12, props);
                case "stained_glass": return spec("stained_glass" + c12, props);
                case "stained_glass_pane": return spec("stained_glass_pane" + c12, props);
                case "glazed_terracotta": return spec((dye == EnumDyeColor.SILVER ? "silver" : col) + "_glazed_terracotta", props);
                case "shulker_box": return spec((dye == EnumDyeColor.SILVER ? "silver" : col) + "_shulker_box", props);
                case "bed": {
                    Resolved r = spec("bed", props);
                    return r == null ? null : new Resolved(r.state, te -> { if (te instanceof TileEntityBed) ((TileEntityBed) te).setColor(dye); });
                }
                case "banner": case "wall_banner": return spec(rest.equals("banner") ? "standing_banner" : "wall_banner", props);
                case "candle": return spec("torch", props);
                default: break;
            }
        }

        // woods
        for (Map.Entry<String, String> w : WOOD_ALIAS.entrySet()) {
            String wood = w.getKey();
            if (!id.startsWith(wood + "_") && !id.startsWith("stripped_" + wood + "_")) continue;
            if (wood.equals("oak") && id.startsWith("dark_oak")) continue;
            if (wood.equals("oak") && id.startsWith("pale_oak")) continue;
            String v = w.getValue();
            String rest = id.substring(id.indexOf(wood + "_") + wood.length() + 1);
            boolean old = !v.equals("acacia") && !v.equals("dark_oak");
            String suffix = v.equals("oak") ? "" : v + "_";
            switch (rest) {
                case "planks": return spec("planks[variant=" + v + "]", props);
                case "stairs": return spec(v + "_stairs", props);
                case "slab": return slab("wooden_slab[variant=" + v + "]", "double_wooden_slab[variant=" + v + "]", props);
                case "fence": return spec(v.equals("oak") ? "fence" : suffix + "fence", props);
                case "fence_gate": return spec(v.equals("oak") ? "fence_gate" : suffix + "fence_gate", props);
                case "door": return spec(v.equals("oak") ? "wooden_door" : suffix + "door", props);
                case "trapdoor": return spec("trapdoor", props);
                case "button": return spec("wooden_button", props);
                case "pressure_plate": return spec("wooden_pressure_plate", props);
                case "sign": case "hanging_sign": return spec("standing_sign", props);
                case "wall_sign": case "wall_hanging_sign": return spec("wall_sign", props);
                case "log": case "stem": case "hyphae": case "wood": {
                    Map<String, String> p = new HashMap<>(props);
                    if (rest.equals("wood") || rest.equals("hyphae")) p.put("axis", "none");
                    return spec((old ? "log" : "log2") + "[variant=" + v + "]", p);
                }
                case "leaves": return spec((old ? "leaves" : "leaves2") + "[variant=" + v + ",decayable=false,check_decay=false]", Collections.emptyMap());
                case "sapling": case "propagule": return spec("sapling[type=" + v + "]", Collections.emptyMap());
                default: break;
            }
        }
        if (id.equals("crimson_stem") || id.equals("warped_stem") || id.equals("mangrove_roots")) return spec("log[variant=jungle]", props);

        // stones: full / stairs / slab / wall
        String[] fam = STONE.get(id);
        if (fam != null) return spec(fam[0], props);
        for (String sfx : new String[]{"_stairs", "_slab", "_wall"}) {
            if (!id.endsWith(sfx)) continue;
            String base = id.substring(0, id.length() - sfx.length());
            String[] f = STONE.get(base);
            if (f == null) f = STONE.get(base + "s");
            if (f == null) continue;
            if (sfx.equals("_stairs")) return spec(f[1], props);
            if (sfx.equals("_wall")) return spec(f[3], Collections.emptyMap());
            String dbl = f[2].startsWith("stone_slab2") ? f[2].replace("stone_slab2", "double_stone_slab2")
                    : f[2].startsWith("purpur_slab") ? "purpur_double_slab" : f[2].replace("stone_slab", "double_stone_slab");
            return slab(f[2], dbl, props);
        }

        // one block with a property today, two blocks then
        boolean lit = "true".equals(props.get("lit")), powered = "true".equals(props.get("powered"));
        switch (id) {
            case "repeater": return spec(powered ? "powered_repeater" : "unpowered_repeater", props);
            case "comparator": return spec(powered ? "powered_comparator" : "unpowered_comparator", props);
            case "powered_rail": return spec("golden_rail", props);
            case "redstone_lamp": return spec(lit ? "lit_redstone_lamp" : "redstone_lamp", props);
            case "furnace": case "smoker": case "blast_furnace": return spec(lit ? "lit_furnace" : "furnace", props);
            case "redstone_torch": case "redstone_wall_torch":
                return spec("false".equals(props.get("lit")) ? "unlit_redstone_torch" : "redstone_torch", id.equals("redstone_torch") ? Collections.singletonMap("facing", "up") : props);
            default: break;
        }

        String ex = EXACT.get(id);
        if (ex != null) {
            Map<String, String> p = props;
            if (id.endsWith("wall_torch")) { p = new HashMap<>(props); }
            else if (id.contains("torch") || id.contains("lantern") || id.equals("candle")) p = Collections.singletonMap("facing", "up");
            return spec(ex, p);
        }

        // ores and misc with modern variants
        if (id.startsWith("deepslate_") && id.endsWith("_ore")) return spec(id.substring("deepslate_".length()), props);
        if (id.endsWith("_button")) return spec("stone_button", props);
        if (id.endsWith("_pressure_plate")) return spec(id.contains("gold") ? "light_weighted_pressure_plate" : id.contains("iron") ? "heavy_weighted_pressure_plate" : "stone_pressure_plate", props);
        if (id.endsWith("_wall_head") || id.endsWith("_head") || id.endsWith("_skull")) return spec("skull", props);
        if (id.contains("copper")) return spec(id.contains("slab") ? "stone_slab[variant=brick]" : id.contains("stairs") ? "brick_stairs" : "hardened_clay", props);
        if (id.startsWith("potted_")) return spec("flower_pot", Collections.emptyMap());
        if (id.endsWith("_carpet")) return spec("carpet", Collections.emptyMap());

        // same name in 1.12
        Resolved same = spec(id, props);
        if (same != null) return same;
        warn(name);
        return null;
    }

    private static void warn(String name) {
        if (WARNED.add(name)) LOG.warn("No 1.12 block for modern block {} - skipped", name);
    }

    @Nullable
    private static Resolved slab(String single, String dbl, Map<String, String> props) {
        String type = props.getOrDefault("type", "bottom");
        if (type.equals("double")) return spec(dbl, Collections.emptyMap());
        return spec(single, Collections.singletonMap("half", type.equals("top") ? "top" : "bottom"));
    }

    /** "name[k=v,k=v]" (namespace optional) -> state with those values, then same-named modern props copied. */
    @Nullable
    public static Resolved spec(String spec, Map<String, String> props) {
        IBlockState s = parse(spec);
        if (s == null) return null;
        return new Resolved(copy(s, withSpecKeysRemoved(spec, props)), null);
    }

    private static Map<String, String> withSpecKeysRemoved(String spec, Map<String, String> props) {
        int b = spec.indexOf('[');
        if (b < 0 || props.isEmpty()) return props;
        Map<String, String> p = new HashMap<>(props);
        for (String kv : spec.substring(b + 1, spec.length() - 1).split(",")) p.remove(kv.split("=")[0]);
        return p;
    }

    /** Parses "minecraft:stone[variant=granite]" to a 1.12 state; null if the block does not exist. */
    @Nullable
    public static IBlockState parse(String spec) {
        int b = spec.indexOf('[');
        String n = b < 0 ? spec : spec.substring(0, b);
        ResourceLocation rl = new ResourceLocation(n.contains(":") ? n : "minecraft:" + n);
        if (!ForgeRegistries.BLOCKS.containsKey(rl)) return null;
        IBlockState s = ForgeRegistries.BLOCKS.getValue(rl).getDefaultState();
        if (b >= 0) {
            Map<String, String> p = new HashMap<>();
            for (String kv : spec.substring(b + 1, spec.length() - 1).split(",")) {
                String[] a = kv.split("=");
                if (a.length == 2) p.put(a[0].trim(), a[1].trim());
            }
            s = copy(s, p);
        }
        return s;
    }

    /** Sets every property of {@code props} that the 1.12 block has (by name, value parsed by the property). */
    public static IBlockState copy(IBlockState s, Map<String, String> props) {
        if (props.isEmpty()) return s;
        for (IProperty<?> prop : s.getPropertyKeys()) {
            String v = props.get(prop.getName());
            if (v == null && prop.getName().equals("facing") && props.containsKey("face")) v = buttonFacing(props);
            if (v == null) continue;
            if (prop.getName().equals("facing") && props.containsKey("face")) v = buttonFacing(props);
            s = with(s, prop, v);
        }
        return s;
    }

    private static String buttonFacing(Map<String, String> props) {
        String face = props.get("face");
        if ("floor".equals(face)) return "up";
        if ("ceiling".equals(face)) return "down";
        return props.get("facing");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static IBlockState with(IBlockState s, IProperty prop, String v) {
        com.google.common.base.Optional o = prop.parseValue(v);
        if (!o.isPresent() && prop.getName().equals("half")) o = prop.parseValue(v.equals("top") ? "upper" : v.equals("bottom") ? "lower" : v);
        return o.isPresent() ? s.withProperty(prop, (Comparable) o.get()) : s;
    }
}
