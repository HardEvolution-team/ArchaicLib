package com.electrifiedded.archaiclib.modern.world;

import com.electrifiedded.archaiclib.original.OriginalModAssets;
import com.google.gson.*;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.loot.LootContext;
import net.minecraft.world.storage.loot.LootTable;
import net.minecraft.world.storage.loot.LootTableManager;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.20 loot tables (data/&lt;ns&gt;/loot_tables/...json, read from the original jar of a port) turned into 1.12
 * {@link LootTable}s: item ids go through {@link ModernItems} (entries without a 1.12 item are dropped), pools get
 * the names 1.12 Forge needs, {@code set_potion} becomes {@code set_nbt}, unknown functions/conditions are dropped.
 */
public final class ModernLoot {
    private ModernLoot() {}

    private static final Logger LOG = LogManager.getLogger("ArchaicLib/ModernLoot");
    private static final Map<String, LootTable> CACHE = new ConcurrentHashMap<>();
    /** modern table id -> port mod id whose original jar has it */
    private static final Map<String, String> SOURCE = new ConcurrentHashMap<>();

    private static final Set<String> FUNCTIONS = new HashSet<>(Arrays.asList("set_count", "set_damage", "set_nbt",
            "enchant_randomly", "enchant_with_levels", "looting_enchant", "furnace_smelt", "set_attributes", "set_data"));
    private static final Set<String> CONDITIONS = new HashSet<>(Arrays.asList("random_chance", "random_chance_with_looting",
            "killed_by_player", "entity_properties", "entity_scores"));

    /** Tables of namespace {@code ns} are read from the original jar of {@code portModId}. */
    public static void source(String ns, String portModId) { SOURCE.put(ns, portModId); }

    /** The converted table, or null if missing/unreadable. Needs a world for the loot manager. */
    @Nullable
    public static LootTable get(World world, String modernId) {
        ResourceLocation rl = new ResourceLocation(modernId);
        String key = rl.toString();
        LootTable t = CACHE.get(key);
        if (t != null) return t;
        String port = SOURCE.get(rl.getNamespace());
        byte[] data = port == null ? null : OriginalModAssets.readOriginal(port, "data/" + rl.getNamespace() + "/loot_tables/" + rl.getPath() + ".json");
        if (data == null) {
            LootTable vanilla = world.getLootTableManager().getLootTableFromLocation(rl);
            return vanilla == LootTable.EMPTY_LOOT_TABLE ? null : vanilla;
        }
        try {
            JsonObject json = new JsonParser().parse(new String(data, StandardCharsets.UTF_8)).getAsJsonObject();
            convert(json);
            Gson gson = ObfuscationReflectionHelper.getPrivateValue(LootTableManager.class, null, "field_186526_b");
            t = ForgeHooks.loadLootTable(gson, new ResourceLocation(rl.getNamespace(), "modern/" + rl.getPath()), json.toString(), true, world.getLootTableManager());
        } catch (RuntimeException e) {
            LOG.error("Could not convert loot table {}", key, e);
            return null;
        }
        if (t != null) CACHE.put(key, t);
        return t;
    }

    /** Fills an inventory (e.g. a just placed chest) from a modern table, like a 1.12 chest opened for the first time. */
    public static boolean fill(World world, String modernId, IInventory inv, Random rand) {
        if (!(world instanceof WorldServer)) return false;
        LootTable t = get(world, modernId);
        if (t == null) return false;
        t.fillInventory(inv, rand, new LootContext.Builder((WorldServer) world).build());
        return true;
    }

    static void convert(JsonObject table) {
        table.remove("random_sequence");
        JsonArray pools = table.has("pools") ? table.getAsJsonArray("pools") : new JsonArray();
        JsonArray outPools = new JsonArray();
        int i = 0;
        for (JsonElement pe : pools) {
            JsonObject pool = pe.getAsJsonObject();
            pool.addProperty("name", "pool" + i++);
            filterConditions(pool);
            JsonArray outEntries = new JsonArray();
            for (JsonElement ee : pool.getAsJsonArray("entries")) {
                JsonObject e = ee.getAsJsonObject();
                String type = e.has("type") ? e.get("type").getAsString().replace("minecraft:", "") : "item";
                if (type.equals("empty")) { e.addProperty("type", "empty"); outEntries.add(e); continue; }
                if (type.equals("loot_table")) { outEntries.add(e); continue; }
                if (!type.equals("item")) continue;
                ItemStack st = ModernItems.stack(e.get("name").getAsString());
                if (st.isEmpty()) continue;
                e.addProperty("name", st.getItem().getRegistryName().toString());
                e.addProperty("entryName", "e" + outEntries.size());
                JsonArray fns = new JsonArray();
                if (st.getMetadata() != 0) {
                    JsonObject meta = new JsonObject();
                    meta.addProperty("function", "set_data");
                    meta.addProperty("data", st.getMetadata());
                    fns.add(meta);
                }
                if (st.hasTagCompound()) {
                    JsonObject nbt = new JsonObject();
                    nbt.addProperty("function", "set_nbt");
                    nbt.addProperty("tag", st.getTagCompound().toString());
                    fns.add(nbt);
                }
                if (e.has("functions")) for (JsonElement fe : e.getAsJsonArray("functions")) {
                    JsonObject f = fe.getAsJsonObject();
                    String fn = f.get("function").getAsString().replace("minecraft:", "");
                    if (fn.equals("set_potion")) {
                        NBTTagCompound tag = new NBTTagCompound();
                        tag.setString("Potion", f.get("id").getAsString());
                        JsonObject nbt = new JsonObject();
                        nbt.addProperty("function", "set_nbt");
                        nbt.addProperty("tag", tag.toString());
                        fns.add(nbt);
                        continue;
                    }
                    if (!FUNCTIONS.contains(fn)) continue;
                    f.addProperty("function", fn);
                    if (f.has("add")) f.remove("add");
                    filterConditions(f);
                    fns.add(f);
                }
                e.remove("functions");
                if (fns.size() > 0) e.add("functions", fns);
                filterConditions(e);
                e.addProperty("type", "item");
                if (!e.has("weight")) e.addProperty("weight", 1);
                outEntries.add(e);
            }
            pool.add("entries", outEntries);
            if (outEntries.size() > 0) outPools.add(pool);
        }
        table.add("pools", outPools);
    }

    private static void filterConditions(JsonObject o) {
        if (!o.has("conditions")) return;
        JsonArray out = new JsonArray();
        for (JsonElement ce : o.getAsJsonArray("conditions")) {
            JsonObject c = ce.getAsJsonObject();
            String n = c.get("condition").getAsString().replace("minecraft:", "");
            if (!CONDITIONS.contains(n)) continue;
            c.addProperty("condition", n);
            out.add(c);
        }
        o.add("conditions", out);
    }
}
