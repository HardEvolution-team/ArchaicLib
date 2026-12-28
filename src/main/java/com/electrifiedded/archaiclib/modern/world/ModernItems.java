package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.13+ item ids -> 1.12 item + meta. Same-named 1.12 items first, then a table of renamed/merged items, then the
 * block conversion of {@link ModernBlockStates} for block items (wool colours, planks, stone variants...).
 * Items 1.12 does not have give {@link ItemStack#EMPTY} unless a substitute was registered with {@link #register}.
 */
public final class ModernItems {
    private ModernItems() {}

    private static final Map<String, String> TABLE = new HashMap<>();
    private static final Map<String, ItemStack> CUSTOM = new ConcurrentHashMap<>();

    static {
        String[][] t = {
                {"cobweb", "web"}, {"player_head", "skull@3"}, {"skeleton_skull", "skull@0"}, {"wither_skeleton_skull", "skull@1"},
                {"zombie_head", "skull@2"}, {"creeper_head", "skull@4"}, {"dragon_head", "skull@5"}, {"piglin_head", "skull@2"},
                {"ink_sac", "dye@0"}, {"black_dye", "dye@0"}, {"red_dye", "dye@1"}, {"green_dye", "dye@2"}, {"cocoa_beans", "dye@3"},
                {"brown_dye", "dye@3"}, {"lapis_lazuli", "dye@4"}, {"blue_dye", "dye@4"}, {"purple_dye", "dye@5"}, {"cyan_dye", "dye@6"},
                {"light_gray_dye", "dye@7"}, {"gray_dye", "dye@8"}, {"pink_dye", "dye@9"}, {"lime_dye", "dye@10"},
                {"yellow_dye", "dye@11"}, {"light_blue_dye", "dye@12"}, {"magenta_dye", "dye@13"}, {"orange_dye", "dye@14"},
                {"bone_meal", "dye@15"}, {"white_dye", "dye@15"}, {"cod", "fish@0"}, {"salmon", "fish@1"}, {"tropical_fish", "fish@2"},
                {"pufferfish", "fish@3"}, {"cooked_cod", "cooked_fish@0"}, {"cooked_salmon", "cooked_fish@1"},
                {"charcoal", "coal@1"}, {"golden_apple", "golden_apple@0"}, {"enchanted_golden_apple", "golden_apple@1"},
                {"oak_boat", "boat"}, {"oak_door", "wooden_door"}, {"spruce_door", "spruce_door"}, {"clock", "clock"},
                {"melon_slice", "melon"}, {"glistering_melon_slice", "speckled_melon"}, {"sugar_cane", "reeds"},
                {"nether_wart", "nether_wart"}, {"wheat_seeds", "wheat_seeds"}, {"firework_rocket", "fireworks"},
                {"firework_star", "firework_charge"}, {"snowball", "snowball"}, {"experience_bottle", "experience_bottle"},
                {"fire_charge", "fire_charge"}, {"writable_book", "writable_book"}, {"map", "map"}, {"filled_map", "filled_map"},
                {"music_disc_13", "record_13"}, {"music_disc_cat", "record_cat"}, {"music_disc_blocks", "record_blocks"},
                {"music_disc_chirp", "record_chirp"}, {"music_disc_far", "record_far"}, {"music_disc_mall", "record_mall"},
                {"music_disc_mellohi", "record_mellohi"}, {"music_disc_stal", "record_stal"}, {"music_disc_strad", "record_strad"},
                {"music_disc_ward", "record_ward"}, {"music_disc_11", "record_11"}, {"music_disc_wait", "record_wait"},
                {"zombified_piglin_spawn_egg", "spawn_egg"}, {"scute", "leather"}, {"turtle_helmet", "leather_helmet"},
                {"netherite_ingot", "diamond"}, {"netherite_scrap", "iron_ingot"}, {"raw_iron", "iron_ingot"},
                {"raw_gold", "gold_ingot"}, {"raw_copper", "brick"}, {"copper_ingot", "brick"}, {"amethyst_shard", "quartz"},
                {"netherite_sword", "diamond_sword"}, {"netherite_pickaxe", "diamond_pickaxe"}, {"netherite_axe", "diamond_axe"},
                {"netherite_shovel", "diamond_shovel"}, {"netherite_hoe", "diamond_hoe"}, {"netherite_helmet", "diamond_helmet"},
                {"netherite_chestplate", "diamond_chestplate"}, {"netherite_leggings", "diamond_leggings"},
                {"netherite_boots", "diamond_boots"}, {"crossbow", "bow"}, {"trident", "iron_sword"}, {"spyglass", "compass"},
                {"glow_ink_sac", "glowstone_dust"}, {"honey_bottle", "potion"}, {"honeycomb", "sugar"}, {"sweet_berries", "apple"},
                {"glow_berries", "apple"}, {"suspicious_stew", "mushroom_stew"}, {"dried_kelp", "cooked_fish@0"},
                {"red_sand", "sand@1"}, {"podzol", "dirt@2"},
                {"short_grass", "tallgrass@1"}, {"grass", "tallgrass@1"}, {"fern", "tallgrass@2"}, {"grass_block", "grass"},
                {"sunflower", "double_plant@0"}, {"lilac", "double_plant@1"}, {"tall_grass", "double_plant@2"},
                {"large_fern", "double_plant@3"}, {"rose_bush", "double_plant@4"}, {"peony", "double_plant@5"},
        };
        for (String[] e : t) TABLE.put(e[0], e[1]);
    }

    /** Substitute (or override) for a modern item id, e.g. {@code register("minecraft:phantom_membrane", new ItemStack(Items.LEATHER))}. */
    public static void register(String modernId, ItemStack stack) { CUSTOM.put(norm(modernId), stack.copy()); }

    private static String norm(String id) { return id.contains(":") ? id : "minecraft:" + id; }

    /** Count-1 stack for the modern id, or EMPTY. */
    public static ItemStack stack(String modernId) { return stack(modernId, 1); }

    public static ItemStack stack(String modernId, int count) {
        String id = norm(modernId);
        ItemStack c = CUSTOM.get(id);
        if (c != null) { ItemStack r = c.copy(); r.setCount(count * c.getCount()); return r; }
        String path = id.substring(id.indexOf(':') + 1);
        if (id.startsWith("minecraft:")) {
            String m = TABLE.get(path);
            if (m != null) {
                int at = m.indexOf('@');
                Item it = ForgeRegistries.ITEMS.getValue(new ResourceLocation(at < 0 ? m : m.substring(0, at)));
                if (it != null) return new ItemStack(it, count, at < 0 ? 0 : Integer.parseInt(m.substring(at + 1)));
            }
        }
        ResourceLocation rl = new ResourceLocation(id);
        if (ForgeRegistries.ITEMS.containsKey(rl) && id.startsWith("minecraft:") && !isFlattenedClash(path)) {
            return new ItemStack(ForgeRegistries.ITEMS.getValue(rl), count);
        }
        if (!id.startsWith("minecraft:") && ForgeRegistries.ITEMS.containsKey(rl)) return new ItemStack(ForgeRegistries.ITEMS.getValue(rl), count);
        IBlockState s = ModernBlockStates.state(id, null);
        if (s != null && s.getBlock() != Blocks.AIR) {
            Block b = s.getBlock();
            Item it = Item.getItemFromBlock(b);
            if (it != Items.AIR) return new ItemStack(it, count, b.damageDropped(s));
        }
        return ItemStack.EMPTY;
    }

    /** words of ids that came after 1.12: {@link #stack} gives a look-alike for them */
    private static final java.util.regex.Pattern LATER = java.util.regex.Pattern.compile("(^|_)(deepslate|blackstone|copper|tuff|calcite|dripstone|amethyst"
            + "|warped|crimson|mangrove|cherry|bamboo|pale|mud|muddy|netherite|basalt|sculk|kelp|coral|honey|honeycomb|scute|turtle|crossbow|trident|spyglass|glow"
            + "|berries|suspicious|cornflower|lily_of_the_valley|wither_rose|torchflower|pitcher|petals|campfire|barrel|smoker|blast_furnace|loom|composter"
            + "|lectern|grindstone|stonecutter|bell|raw|rooted|powder_snow|lodestone|respawn|crying|ancient|target|shroomlight|froglight|moss|azalea|candle"
            + "|tinted|gilded|bee|beehive|scaffolding|conduit|lightning|seagrass|piglin_head|soul_(soil|torch|lantern)|sea_pickle|nether_gold_ore"
            + "|stripped|cut_sandstone|smooth_(quartz|sandstone|red_sandstone|stone)|cartography|fletching|smithing|decorated|chiseled_bookshelf)(_|$)|^(lantern|chain|iron_chain|packed_mud)$");

    /** Like {@link #stack}, but EMPTY where 1.12 only has a look-alike. For recipes. */
    public static ItemStack exact(String modernId) {
        String id = norm(modernId);
        return id.startsWith("minecraft:") && LATER.matcher(id.substring(id.indexOf(':') + 1)).find() ? ItemStack.EMPTY : stack(id);
    }

    /** 1.12 ids that exist but stand for a whole family there (the modern id with that name means one variant). */
    private static final java.util.Set<String> CLASH = new java.util.HashSet<>(java.util.Arrays.asList(
            "planks", "log", "log2", "sapling", "wool", "carpet", "skull", "dye", "fish", "cooked_fish", "red_flower",
            "leaves", "leaves2", "tallgrass", "stonebrick", "concrete", "concrete_powder", "stained_glass",
            "stained_glass_pane", "stained_hardened_clay", "bed", "banner", "spawn_egg", "double_plant"));

    private static boolean isFlattenedClash(String path) { return CLASH.contains(path); }

    /** A 1.20 item stack compound ({id, Count, tag}) as a 1.12 stack (tag copied as is). */
    public static ItemStack fromModernNbt(@Nullable NBTTagCompound nbt) {
        if (nbt == null || !nbt.hasKey("id")) return ItemStack.EMPTY;
        int count = nbt.hasKey("Count") ? nbt.getByte("Count") : nbt.hasKey("count") ? nbt.getInteger("count") : 1;
        ItemStack s = stack(nbt.getString("id"), Math.max(1, count));
        if (!s.isEmpty() && nbt.hasKey("tag", 10)) {
            NBTTagCompound tag = nbt.getCompoundTag("tag").copy();
            tag.removeTag("Damage");
            if (nbt.getCompoundTag("tag").hasKey("Damage")) s.setItemDamage(nbt.getCompoundTag("tag").getInteger("Damage"));
            if (!tag.isEmpty()) s.setTagCompound(tag);
        }
        return s;
    }
}
