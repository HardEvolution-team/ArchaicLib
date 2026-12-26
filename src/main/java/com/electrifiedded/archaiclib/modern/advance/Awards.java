/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.advance;

import com.electrifiedded.archaiclib.modern.recipe.ModernRecipes;
import com.google.gson.*;
import net.minecraft.advancements.*;
import net.minecraft.entity.player.*;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.common.*;
import net.minecraftforge.common.util.*;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.eventhandler.*;
import org.apache.logging.log4j.*;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Supplier;

/**
 * Advancements of a port, read from data/&lt;namespace&gt;/advancement of its original jar. Triggers that 1.12 does not know are
 * given by the mod itself: to a player, or to the one who placed a block.
 */
public final class Awards {
    private static final Logger LOG = LogManager.getLogger("ArchaicLib/Awards");
    private static final String OWNER = "ArchaicOwner";
    private static final Map<String, Awards> ALL = new LinkedHashMap<>();
    private final String port, ns;
    private final ModernRecipes items;
    private final Set<String> without = new HashSet<>();
    private final Map<String, Supplier<ItemStack>> icons = new HashMap<>();

    private Awards(String port, String ns, ModernRecipes items) { this.port = port; this.ns = ns; this.items = items; }
    public static synchronized Awards install(String port, String ns, ModernRecipes items) {
        if (ALL.isEmpty()) MinecraftForge.EVENT_BUS.register(Awards.class);
        Awards a = new Awards(port, ns, items);
        ALL.put(port, a);
        return a;
    }
    /** what cannot be reached here; what hangs on it moves up */
    public Awards without(String... ids) { without.addAll(Arrays.asList(ids)); return this; }
    /** a picture for an item that 1.12 does not have */
    public Awards icon(String modernId, Supplier<ItemStack> s) { icons.put(modernId, s); return this; }

    // ---- loading, called while the game reads its own ----

    public static void loadAll(Map<ResourceLocation, Advancement.Builder> to) { for (Awards a : ALL.values()) a.load(to); }

    private void load(Map<ResourceLocation, Advancement.Builder> to) {
        Map<String, JsonObject> all = new LinkedHashMap<>();
        int[] n = {0};
        items.each("data/" + ns + "/advancement/", (k, o) -> {
            if (k.startsWith("recipes/") || !o.has("display") || !o.has("criteria")) return;
            try { convert(o); all.put(k, o); } catch (RuntimeException e) { LOG.warn("[{}] advancement {} is not understood: {}", port, k, e.toString()); }
        });
        for (Map.Entry<String, JsonObject> e : all.entrySet()) {
            if (without.contains(e.getKey())) continue;
            JsonObject o = e.getValue();
            for (int i = 0; i < 100 && o.has("parent"); i++) {
                String p = path(o.get("parent").getAsString());
                if (all.containsKey(p) && !without.contains(p)) { o.addProperty("parent", port + ":" + p); break; }
                JsonObject up = all.get(p);
                if (up == null || !up.has("parent")) { o.remove("parent"); break; }
                o.add("parent", up.get("parent"));
            }
            try { to.put(new ResourceLocation(port, e.getKey()), AdvancementManager.GSON.fromJson(o, Advancement.Builder.class)); n[0]++; }
            catch (RuntimeException x) { LOG.warn("[{}] advancement {} is not understood: {}", port, e.getKey(), x.toString()); }
        }
        LOG.info("[{}] {} advancements", port, n[0]);
    }
    private static String path(String id) { return id.substring(id.indexOf(':') + 1); }

    private void convert(JsonObject o) {
        JsonObject d = o.getAsJsonObject("display"), i = d.getAsJsonObject("icon");
        String id = i.has("id") ? i.get("id").getAsString() : i.get("item").getAsString();
        ItemStack s = icons.containsKey(id) ? icons.get(id).get() : ItemStack.EMPTY;
        if (s.isEmpty()) { ItemStack[] l = items.stacks(id); if (l.length > 0) s = l[0]; }
        if (s.isEmpty()) { LOG.warn("[{}] no picture for {}", port, id); s = new ItemStack(net.minecraft.init.Items.BOOK); }
        d.add("icon", item(s));
        // 1.12 knows the names of colours only
        for (String k : new String[]{"title", "description"}) if (d.get(k).isJsonObject() && d.getAsJsonObject(k).has("color") && d.getAsJsonObject(k).get("color").getAsString().startsWith("#")) d.getAsJsonObject(k).addProperty("color", "gold");
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("criteria").entrySet()) {
            JsonObject c = e.getValue().getAsJsonObject();
            JsonArray want = new JsonArray();
            if (c.get("trigger").getAsString().equals("minecraft:inventory_changed")) {
                if (!c.has("conditions")) continue;
                JsonArray l = c.getAsJsonObject("conditions").getAsJsonArray("items");
                // only "one of these" can be said in 1.12: one entry with one item
                if (l != null && l.size() == 1) { ItemStack[] q = items.stacks(l.get(0).getAsJsonObject().get("items").getAsString()); if (q.length > 0) want.add(item(q[0])); }
            }
            if (want.size() == 0) { c.addProperty("trigger", "minecraft:impossible"); c.remove("conditions"); continue; }
            JsonObject w = new JsonObject();
            w.add("items", want);
            c.add("conditions", w);
        }
    }
    private static JsonObject item(ItemStack s) {
        JsonObject o = new JsonObject();
        o.addProperty("item", String.valueOf(Item.REGISTRY.getNameForObject(s.getItem())));
        if (s.getHasSubtypes() && s.getMetadata() != net.minecraftforge.oredict.OreDictionary.WILDCARD_VALUE) o.addProperty("data", s.getMetadata());
        return o;
    }

    // ---- giving ----

    public void give(@Nullable EntityPlayer p, String id) {
        if (!(p instanceof EntityPlayerMP) || p instanceof FakePlayer || ((EntityPlayerMP) p).connection == null) return;
        EntityPlayerMP m = (EntityPlayerMP) p;
        Advancement a = m.server.getAdvancementManager().getAdvancement(new ResourceLocation(port, id));
        if (a == null) return;
        AdvancementProgress g = m.getAdvancements().getProgress(a);
        if (g.isDone()) return;
        for (String c : g.getRemaningCriteria()) m.getAdvancements().grantCriterion(a, c);
    }
    /** to who placed it */
    public void give(@Nullable TileEntity t, String id) { if (t != null && t.hasWorld() && !t.getWorld().isRemote) give(ownerOf(t.getWorld(), t.getTileData()), id); }
    /** as it is saved with the tile */
    @Nullable public static EntityPlayer ownerOf(World w, NBTTagCompound forgeData) { return forgeData.hasUniqueId(OWNER) ? w.getPlayerEntityByUUID(forgeData.getUniqueId(OWNER)) : null; }
    /** a block that has become a part of a contraption */
    @Nullable public static EntityPlayer ownerOfMoved(World w, @Nullable NBTTagCompound tile) { return tile == null ? null : ownerOf(w, tile.getCompoundTag("ForgeData")); }
    public static void own(@Nullable TileEntity t, @Nullable EntityPlayer p) {
        if (t == null || p == null || p instanceof FakePlayer || t.getWorld().isRemote) return;
        t.getTileData().setUniqueId(OWNER, p.getUniqueID());
        t.markDirty();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getEntity() instanceof EntityPlayer)) return;
        ResourceLocation r = e.getPlacedBlock().getBlock().getRegistryName();
        if (r != null && ALL.containsKey(r.getNamespace())) own(e.getWorld().getTileEntity(e.getPos()), (EntityPlayer) e.getEntity());
    }
}
