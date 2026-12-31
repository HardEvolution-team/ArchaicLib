package com.electrifiedded.archaiclib.modern.recipe;

import com.electrifiedded.archaiclib.modern.world.ModernItems;
import com.electrifiedded.archaiclib.original.OriginalModAssets;
import com.google.gson.*;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.*;
import net.minecraft.util.NonNullList;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.crafting.CompoundIngredient;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fluids.*;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.OreIngredient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Recipes of a 1.21 mod (data/&lt;ns&gt;/recipe/**.json of the original jar) as 1.12 recipes: crafting and smelting go to
 * the vanilla registries, machine types asked for with {@link #machine} are kept here. Common tags become ore dictionary
 * names, tags of the mod are read from the jar, and its own items get the ore names of their common tags.
 * <p>
 * Only items with a true 1.12 counterpart count ({@link ModernItems#exact}): a look-alike substitute would turn
 * deepslate into stone. A recipe with a missing item is left out, and so is a machine recipe that gives back its own
 * input, because 1.12 has one item where 1.21 has two (ink sac = black dye) and it would multiply.
 * <pre>
 * ModernRecipes R = new ModernRecipes("create", "create").machine("create:milling").tag("c:stripped_logs", "logWood").install(); // preInit
 * Processing p = R.find("create:milling", stack);
 * </pre>
 */
public final class ModernRecipes {
    private static final Logger LOG = LogManager.getLogger("ArchaicLib/ModernRecipes");
    private static final Map<String, String> TAGS = new HashMap<>(), KINDS = new HashMap<>();

    static {
        String[] t = {"c:rods/wooden", "stickWood", "c:cobblestones", "cobblestone", "c:stones", "stone", "c:glass_blocks/colorless", "blockGlassColorless",
                "c:glass_blocks", "blockGlass", "c:glass_panes/colorless", "paneGlassColorless", "c:glass_panes", "paneGlass", "c:strings", "string",
                "c:slimeballs", "slimeball", "c:leathers", "leather", "c:feathers", "feather", "c:gunpowders", "gunpowder", "c:ender_pearls", "enderpearl",
                "c:obsidians", "obsidian", "c:netherracks", "netherrack", "c:sands", "sand", "c:gravels", "gravel", "c:end_stones", "endstone", "c:eggs", "egg",
                "c:bones", "bone", "c:player_workstations/crafting_tables", "workbench", "c:chests/wooden", "chestWood", "c:chests", "chest",
                "c:nether_stars", "netherStar", "c:crops/wheat", "cropWheat", "minecraft:planks", "plankWood", "minecraft:logs", "logWood",
                "minecraft:wooden_slabs", "slabWood", "minecraft:wooden_stairs", "stairWood", "minecraft:wooden_doors", "doorWood",
                "minecraft:wooden_fences", "fenceWood", "minecraft:leaves", "treeLeaves", "minecraft:saplings", "treeSapling", "minecraft:wool", "wool",
                "minecraft:sand", "sand", "minecraft:dirt", "dirt"};
        for (int i = 0; i < t.length; i += 2) TAGS.put(t[i], t[i + 1]);
        String[] k = {"ingots", "ingot", "nuggets", "nugget", "plates", "plate", "dusts", "dust", "gems", "gem", "ores", "ore", "rods", "rod",
                "raw_materials", "raw", "storage_blocks", "block", "dyes", "dye", "flours", "flour"};
        for (int i = 0; i < k.length; i += 2) KINDS.put(k[i], k[i + 1]);
    }

    /** a recipe that has no place in 1.12 */
    private static final class Skip extends RuntimeException {
        Skip(String why) { super(why, null, false, false); }
    }

    private static final class Any extends CompoundIngredient {
        Any(Collection<Ingredient> c) { super(c); }
    }

    /** One result of a machine recipe. */
    public static final class Output {
        public final ItemStack stack;
        /** 0..1, for each item of the stack */
        public final float chance;
        public Output(ItemStack s, float c) { stack = s; chance = c; }

        public ItemStack roll(Random r) {
            int n = stack.getCount();
            if (chance < 1) for (int i = stack.getCount(); i > 0; i--) if (r.nextFloat() > chance) n--;
            if (n <= 0) return ItemStack.EMPTY;
            ItemStack s = stack.copy();
            s.setCount(n);
            return s;
        }
    }

    /** A machine recipe. One without items has only {@link #fluids}. */
    public static class Processing {
        public final String id, type;
        public final List<Ingredient> inputs;
        public final List<Output> results;
        public final int time;
        /** taken in and given out besides the items */
        public final List<FluidStack> fluids, fluidResults;
        /** at least this much, see {@link IHeater} */
        public final int heat;
        /** the second input is a tool that stays as it is */
        public boolean keepsTool;

        public Processing(String id, String type, List<Ingredient> in, List<Output> out, int time) {
            this(id, type, in, out, time, Collections.emptyList(), Collections.emptyList(), IHeater.COLD);
        }

        public Processing(String id, String type, List<Ingredient> in, List<Output> out, int time, List<FluidStack> fluids, List<FluidStack> fluidResults, int heat) {
            this.id = id; this.type = type; inputs = in; results = out; this.time = time;
            this.fluids = fluids; this.fluidResults = fluidResults; this.heat = heat;
        }

        @Override
        public String toString() {
            StringBuilder b = new StringBuilder();
            for (Ingredient i : inputs) b.append(Arrays.toString(i.getMatchingStacks())).append(' ');
            for (FluidStack f : fluids) b.append(f.amount).append("mB ").append(f.getFluid().getName()).append(' ');
            b.append("->");
            for (Output o : results) b.append(' ').append(o.stack).append('*').append(o.chance);
            for (FluidStack f : fluidResults) b.append(' ').append(f.amount).append("mB ").append(f.getFluid().getName());
            if (heat > 0) b.append(" heat ").append(heat);
            return b.append(" in ").append(time).toString();
        }

        public boolean takes(ItemStack s) { return !s.isEmpty() && !inputs.isEmpty() && inputs.get(0).apply(s); }

        /** what comes out of this very item */
        public List<ItemStack> roll(ItemStack in, Random r) { return roll(r); }
        public List<ItemStack> roll(Random r) {
            List<ItemStack> l = new ArrayList<>();
            for (Output o : results) { ItemStack s = o.roll(r); if (!s.isEmpty()) l.add(s); }
            return l;
        }
    }

    private final String port, ns;
    private final Map<String, Supplier<ItemStack>> items = new HashMap<>();
    private final Map<String, String> tags = new HashMap<>(), fluidNames = new HashMap<>();
    private final Map<String, List<Processing>> machines = new LinkedHashMap<>();
    private final Set<String> left = new HashSet<>();
    private ZipFile zip;

    /** @param port mod id given to {@link OriginalModAssets#require}; {@code ns} = namespace of the original's data */
    public ModernRecipes(String port, String ns) { this.port = port; this.ns = ns; }

    /** the 1.12 item for a modern id, in these recipes only */
    public ModernRecipes item(String modernId, Supplier<ItemStack> s) { items.put(modernId, s); return this; }
    /** the ore dictionary name for a modern tag; "" = nothing */
    public ModernRecipes tag(String modernTag, String ore) { tags.put(modernTag, ore); return this; }
    /** the 1.12 name for a modern fluid or fluid tag; without it the path of the id counts */
    public ModernRecipes fluid(String modernId, String name) { fluidNames.put(modernId, name); return this; }
    private final Map<String, List<IRecipe>> grids = new LinkedHashMap<>();
    /** shaped recipes of any size for a machine; they are not registered for the crafting table, see {@link #gridRecipes} */
    public ModernRecipes grid(String... types) { for (String t : types) grids.put(t, new ArrayList<>()); return this; }
    public List<IRecipe> gridRecipes(String type) { return Collections.unmodifiableList(grids.getOrDefault(type, Collections.emptyList())); }
    public ModernRecipes machine(String... types) { for (String t : types) machines.put(t, new ArrayList<>()); return this; }
    /** recipes (path below recipe/, without .json) that are not wanted */
    public ModernRecipes without(String... paths) { left.addAll(Arrays.asList(paths)); return this; }

    private String sequence;
    private final Map<String, Assembly> assemblies = new LinkedHashMap<>();
    private final Map<String, List<Processing>> steps = new HashMap<>();
    /** the recipe type whose recipes are several steps of the machines, see {@link Assembly} */
    public ModernRecipes sequences(String type) { sequence = type; return this; }
    public Collection<Assembly> assemblies() { return Collections.unmodifiableCollection(assemblies.values()); }
    public Assembly assembly(String id) { return assemblies.get(id); }
    /** the steps of assemblies done by machines of this type; they are not in {@link #all} */
    public List<Processing> steps(String type) { return Collections.unmodifiableList(steps.getOrDefault(type, Collections.emptyList())); }
    private final Map<String, Supplier<Ingredient>> groups = new HashMap<>();
    /** the 1.12 items for a modern tag that has no ore dictionary name */
    public ModernRecipes tag(String modernTag, Supplier<Ingredient> i) { groups.put(modernTag, i); return this; }

    private ModernRecipes host;
    private final Map<String, String[]> variants = new HashMap<>();
    private final List<java.util.function.Supplier<List<Processing>>> extra = new ArrayList<>();
    /** for an addon: its machine recipes go into the lists of the mod it extends, where that mod's machines find them */
    public ModernRecipes into(ModernRecipes h) { host = h; return this; }
    /** a modern fluid tag that stands for several 1.12 fluids: a machine recipe is made once for each */
    public ModernRecipes variants(String modernId, String... names) { variants.put(modernId, names); return this; }
    /** machine recipes written in code, added after those of the jar */
    public ModernRecipes extra(java.util.function.Supplier<List<Processing>> s) { extra.add(s); return this; }

    public ModernRecipes install() {
        // after the host has emptied and filled its lists
        if (host != null) MinecraftForge.EVENT_BUS.register(new Object() {
            @SubscribeEvent(priority = EventPriority.LOWEST) public void late(RegistryEvent.Register<IRecipe> ev) {
                machines.forEach((type, l) -> host.machines.computeIfAbsent(type, k -> new ArrayList<>()).addAll(l));
            }
        });
        MinecraftForge.EVENT_BUS.register(this);
        return this;
    }

    private void machine(String path, String type, JsonObject o) {
        String tag = null;
        if (o.has("ingredients")) for (JsonElement e : o.getAsJsonArray("ingredients")) if (isFluid(e) && e.getAsJsonObject().has("tag") && variants.containsKey(e.getAsJsonObject().get("tag").getAsString())) tag = e.getAsJsonObject().get("tag").getAsString();
        if (tag == null) { machines.get(type).add(processing(path, type, o)); return; }
        String was = fluidNames.get(tag);
        String[] names = variants.get(tag);
        for (int i = 0; i < names.length; i++) {
            fluidNames.put(tag, names[i]);
            machines.get(type).add(processing(i == 0 ? path : path + "_" + i, type, o));
        }
        fluidNames.put(tag, was == null ? names[0] : was);
    }

    public List<Processing> all(String type) { return Collections.unmodifiableList(machines.getOrDefault(type, Collections.emptyList())); }

    /** all json files below a folder of the original jar; items and tags can be asked for meanwhile */
    public void each(String dir, java.util.function.BiConsumer<String, JsonObject> f) {
        if (!open()) return;
        try {
            for (ZipEntry e : below(dir)) {
                try { f.accept(e.getName().substring(dir.length(), e.getName().length() - 5), read(e)); }
                catch (IOException | RuntimeException x) { LOG.warn("[{}] {} is not understood: {}", port, e.getName(), x.toString()); }
            }
        } finally { close(); }
    }
    /** the 1.12 items for a modern id, or for a tag that starts with # */
    public ItemStack[] stacks(String id) {
        JsonObject o = new JsonObject();
        o.addProperty(id.startsWith("#") ? "tag" : "item", id.startsWith("#") ? id.substring(1) : id);
        try { return ingredient(o).getMatchingStacks(); } catch (Skip s) { return new ItemStack[0]; }
    }

    /** first recipe that takes this stack as its first input, or null */
    public Processing find(String type, ItemStack s) {
        if (s.isEmpty()) return null;
        for (Processing p : steps.getOrDefault(type, Collections.emptyList())) if (p.takes(s)) return p;
        for (Processing p : machines.getOrDefault(type, Collections.emptyList())) if (p.takes(s)) return p;
        return null;
    }

    // ---- loading ----

    private boolean open() {
        File f = OriginalModAssets.jarOf(port);
        if (f == null) { LOG.warn("[{}] no original jar, no recipes", port); return false; }
        try { zip = new ZipFile(f); return true; }
        catch (IOException e) { LOG.error("[{}] cannot open {}", port, f, e); return false; }
    }

    private void close() {
        try { zip.close(); } catch (IOException ignored) { }
        zip = null;
    }

    private JsonObject read(ZipEntry e) throws IOException {
        try (Reader r = new InputStreamReader(zip.getInputStream(e), StandardCharsets.UTF_8)) { return new JsonParser().parse(r).getAsJsonObject(); }
    }

    private List<ZipEntry> below(String dir) {
        List<ZipEntry> l = new ArrayList<>();
        for (Enumeration<? extends ZipEntry> en = zip.entries(); en.hasMoreElements(); ) {
            ZipEntry e = en.nextElement();
            if (e.getName().startsWith(dir) && e.getName().endsWith(".json")) l.add(e);
        }
        l.sort(Comparator.comparing(ZipEntry::getName));
        return l;
    }

    /** the mod's items under the ore names of their common tags */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void ores(RegistryEvent.Register<Item> ev) {
        if (!open()) return;
        try {
            String dir = "data/c/tags/item/";
            for (ZipEntry e : below(dir)) {
                String ore = oreName("c:" + e.getName().substring(dir.length(), e.getName().length() - 5));
                if (ore == null) continue;
                for (JsonElement v : read(e).getAsJsonArray("values")) {
                    String id = value(v);
                    if (!id.startsWith(ns + ":")) continue;
                    ItemStack s = stack(id);
                    if (!s.isEmpty()) OreDictionary.registerOre(ore, s);
                }
            }
        } catch (IOException | RuntimeException x) {
            LOG.error("[{}] cannot read the item tags", port, x);
        } finally { close(); }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void recipes(RegistryEvent.Register<IRecipe> ev) {
        if (!open()) return;
        for (List<Processing> l : machines.values()) l.clear();
        for (List<IRecipe> l : grids.values()) l.clear();
        assemblies.clear();
        steps.clear();
        int craft = 0, smelt = 0, skipped = 0;
        try {
            String dir = "data/" + ns + "/recipe/";
            for (ZipEntry e : below(dir)) {
                String path = e.getName().substring(dir.length(), e.getName().length() - 5);
                if (left.contains(path)) continue;
                try {
                    JsonObject o = read(e);
                    String type = o.get("type").getAsString();
                    boolean grid = grids.containsKey(type), shaped = grid || type.equals("minecraft:crafting_shaped");
                    if (!shaped && !type.equals("minecraft:crafting_shapeless") && !type.equals("minecraft:smelting") && !machines.containsKey(type) && !type.equals(sequence)) continue;
                    if (o.has("neoforge:conditions")) for (JsonElement c : o.getAsJsonArray("neoforge:conditions")) if (!holds(c.getAsJsonObject())) throw new Skip("condition");
                    if (type.equals(sequence)) { assemble(path, o); continue; }
                    if (machines.containsKey(type)) {
                        machine(path, type, o);
                        continue;
                    }
                    ItemStack out = result(o.getAsJsonObject("result"));
                    if (type.equals("minecraft:smelting")) {
                        for (ItemStack in : filled(ingredient(o.get("ingredient"))).getMatchingStacks())
                            if (FurnaceRecipes.instance().getSmeltingResult(in).isEmpty()) {
                                FurnaceRecipes.instance().addSmeltingRecipe(in, out, o.has("experience") ? o.get("experience").getAsFloat() : 0);
                                smelt++;
                            }
                        continue;
                    }
                    IRecipe r = shaped ? shaped(o, out) : shapeless(o, out);
                    r.setRegistryName(new ResourceLocation(port, path));
                    if (grid) { grids.get(type).add(r); continue; }
                    ev.getRegistry().register(r);
                    LOG.debug("[{}] {}: crafting {}", port, path, out);
                    craft++;
                } catch (Skip s) {
                    skipped++;
                    LOG.debug("[{}] {}: {}", port, path, s.getMessage());
                } catch (IOException | RuntimeException x) {
                    LOG.warn("[{}] recipe {} is not understood: {}", port, path, x.toString());
                }
            }
        } finally { close(); }
        for (java.util.function.Supplier<List<Processing>> s : extra) for (Processing p : s.get()) machines.computeIfAbsent(p.type, k -> new ArrayList<>()).add(p);
        StringBuilder m = new StringBuilder();
        machines.forEach((k, l) -> m.append(", ").append(k).append(' ').append(l.size()));
        grids.forEach((k, l) -> m.append(", ").append(k).append(' ').append(l.size()));
        if (sequence != null) m.append(", ").append(sequence).append(' ').append(assemblies.size());
        LOG.info("[{}] recipes: crafting {}, smelting {}{}; {} left out (no such items here)", port, craft, smelt, m, skipped);
    }

    // ---- one recipe ----

    private IRecipe shapeless(JsonObject o, ItemStack out) {
        NonNullList<Ingredient> l = NonNullList.create();
        for (JsonElement e : o.getAsJsonArray("ingredients")) l.add(filled(ingredient(e)));
        return new ShapelessRecipes("", out, l);
    }

    private IRecipe shaped(JsonObject o, ItemStack out) {
        JsonArray rows = o.getAsJsonArray("pattern");
        JsonObject key = o.getAsJsonObject("key");
        Map<Character, Ingredient> k = new HashMap<>();
        k.put(' ', Ingredient.EMPTY);
        for (Map.Entry<String, JsonElement> e : key.entrySet()) k.put(e.getKey().charAt(0), filled(ingredient(e.getValue())));
        int h = rows.size(), w = rows.get(0).getAsString().length();
        NonNullList<Ingredient> l = NonNullList.create();
        for (JsonElement r : rows) for (char c : r.getAsString().toCharArray()) l.add(k.get(c));
        return new ShapedRecipes("", w, h, l, out);
    }

    private void assemble(String path, JsonObject o) {
        ItemStack between = result(o.getAsJsonObject("transitional_item"));
        List<Output> out = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("results")) {
            JsonObject r = e.getAsJsonObject();
            try { out.add(new Output(result(r), r.has("chance") ? r.get("chance").getAsFloat() : 1)); }
            // salvage may be missing, the thing itself may not
            catch (Skip s) { if (out.isEmpty()) throw s; }
        }
        Assembly a = new Assembly(path, filled(ingredient(o.get("ingredient"))), between, o.has("loops") ? o.get("loops").getAsInt() : 5, out);
        for (JsonElement e : o.getAsJsonArray("sequence")) {
            JsonObject s = e.getAsJsonObject();
            String type = s.get("type").getAsString();
            if (!machines.containsKey(type)) throw new Skip(type);
            Processing p = processing(path, type, s, true);
            for (Ingredient i : p.inputs) filled(i);
            a.steps.add(new Assembly.Step(a, a.steps.size(), p));
        }
        assemblies.put(path, a);
        for (Assembly.Step s : a.steps) steps.computeIfAbsent(s.type, k -> new ArrayList<>()).add(s);
        LOG.debug("[{}] {}: {} steps * {}", port, path, a.steps.size(), a.loops);
    }
    private Processing processing(String path, String type, JsonObject o) { return processing(path, type, o, false); }
    private Processing processing(String path, String type, JsonObject o, boolean step) {
        // one item for another: many of these recipes turn the variants of a stone into each other
        if (type.equals("minecraft:stonecutting"))
            return new Processing(path, type, Collections.singletonList(filled(ingredient(o.get("ingredient")))), Collections.singletonList(new Output(result(o.getAsJsonObject("result")), 1)), 50);
        List<Ingredient> in = new ArrayList<>();
        List<FluidStack> fluids = new ArrayList<>(), fluidOut = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("ingredients")) {
            if (isFluid(e)) fluids.add(fluid(e.getAsJsonObject()));
            else in.add(ingredient(e));
        }
        if (in.isEmpty() && fluids.isEmpty()) throw new Skip("no input");
        List<Output> out = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("results")) {
            JsonObject r = e.getAsJsonObject();
            if (isFluid(r)) { fluidOut.add(fluid(r)); continue; }
            ItemStack s = result(r);
            if (!step) for (Ingredient i : in) if (i.apply(s)) throw new Skip("gives back its input");
            out.add(new Output(s, r.has("chance") ? r.get("chance").getAsFloat() : 1));
        }
        String h = o.has("heat_requirement") ? o.get("heat_requirement").getAsString() : "none";
        int heat = h.equals("superheated") ? IHeater.SUPERHEATED : h.equals("heated") ? IHeater.HEATED : IHeater.COLD;
        Processing p = new Processing(path, type, in, out, o.has("processing_time") ? o.get("processing_time").getAsInt() : 0, fluids, fluidOut, heat);
        p.keepsTool = o.has("keep_held_item") && o.get("keep_held_item").getAsBoolean();
        return p;
    }

    private static boolean isFluid(JsonElement e) { return e.isJsonObject() && e.getAsJsonObject().has("amount"); }

    /** {fluid | tag | id, amount} */
    private FluidStack fluid(JsonObject o) {
        String id = (o.has("fluid") ? o.get("fluid") : o.has("fluids") ? o.get("fluids") : o.has("tag") ? o.get("tag") : o.get("id")).getAsString();
        if (o.has("components")) {
            JsonObject c = o.getAsJsonObject("components"), p = c.has("minecraft:potion_contents") ? c.getAsJsonObject("minecraft:potion_contents") : new JsonObject();
            String bottle = c.has("create:potion_fluid_bottle_type") ? c.get("create:potion_fluid_bottle_type").getAsString() : "regular";
            FluidStack f = p.has("potion") ? com.electrifiedded.archaiclib.modern.fluid.PotionFluid.of(p.get("potion").getAsString(), bottle, o.get("amount").getAsInt()) : null;
            if (f == null) throw new Skip("fluid with components");
            return f;
        }
        // 1.12 fluids have no domain: c:milk is "milk", if a mod has it
        Fluid f = FluidRegistry.getFluid(fluidNames.getOrDefault(id, id.substring(id.indexOf(':') + 1)));
        if (f == null) throw new Skip("fluid " + id);
        return new FluidStack(f, o.get("amount").getAsInt());
    }

    private boolean holds(JsonObject c) {
        String t = c.get("type").getAsString();
        switch (t.substring(t.indexOf(':') + 1)) {
            case "mod_loaded": return Loader.isModLoaded(c.get("modid").getAsString());
            case "not": return !holds(c.getAsJsonObject("value"));
            case "tag_empty": { String ore = oreName(c.get("tag").getAsString()); return ore == null || OreDictionary.getOres(ore, false).isEmpty(); }
            case "and": for (JsonElement e : c.getAsJsonArray("values")) if (!holds(e.getAsJsonObject())) return false; return true;
            case "or": for (JsonElement e : c.getAsJsonArray("values")) if (holds(e.getAsJsonObject())) return true; return false;
            case "true": return true;
            default: return false;
        }
    }

    private ItemStack result(JsonObject o) {
        // fluids have an amount
        if (o.has("components") || o.has("amount") || !o.has("id") && !o.has("item")) throw new Skip("result");
        String id = (o.has("id") ? o.get("id") : o.get("item")).getAsString();
        ItemStack s = stack(id);
        if (s.isEmpty()) throw new Skip(id);
        s = s.copy();
        s.setCount(o.has("count") ? o.get("count").getAsInt() : 1);
        return s;
    }

    private Ingredient ingredient(JsonElement e) {
        List<Ingredient> l = new ArrayList<>();
        collect(e, l);
        if (l.isEmpty()) throw new Skip(e.toString());
        return l.size() == 1 ? l.get(0) : new Any(l);
    }

    private void collect(JsonElement e, List<Ingredient> l) {
        if (e.isJsonArray()) { for (JsonElement x : e.getAsJsonArray()) collect(x, l); return; }
        JsonObject o = e.getAsJsonObject();
        if (o.has("type") || o.has("amount")) throw new Skip("special ingredient");
        if (o.has("item")) add(o.get("item").getAsString(), l);
        else if (o.has("tag")) tag(o.get("tag").getAsString(), l, new HashSet<>());
    }

    private void add(String id, List<Ingredient> l) {
        ItemStack s = stack(id);
        if (!s.isEmpty()) l.add(Ingredient.fromStacks(s));
    }

    private void tag(String tag, List<Ingredient> l, Set<String> seen) {
        if (!seen.add(tag)) return;
        if (groups.containsKey(tag)) { l.add(groups.get(tag).get()); return; }
        String ore = oreName(tag);
        // the mod's own items are in the ore dictionary already
        if (ore != null) { l.add(new OreIngredient(ore)); return; }
        int c = tag.indexOf(':');
        ZipEntry f = zip.getEntry("data/" + tag.substring(0, c) + "/tags/item/" + tag.substring(c + 1) + ".json");
        if (f == null) return;
        try {
            for (JsonElement v : read(f).getAsJsonArray("values")) {
                String id = value(v);
                if (id.startsWith("#")) tag(id.substring(1), l, seen);
                else add(id, l);
            }
        } catch (IOException x) { throw new Skip(tag + ": " + x); }
    }

    /** nothing in the ore dictionary: the recipe could never be made */
    private static Ingredient filled(Ingredient i) {
        if (i.getMatchingStacks().length == 0) throw new Skip("nothing to put in");
        return i;
    }

    private static String value(JsonElement v) { return v.isJsonObject() ? v.getAsJsonObject().get("id").getAsString() : v.getAsString(); }

    private String oreName(String tag) {
        String o = tags.containsKey(tag) ? tags.get(tag) : TAGS.get(tag);
        if (o != null) return o.isEmpty() ? null : o;
        int s = tag.indexOf('/');
        if (!tag.startsWith("c:") || s < 0) return null;
        String kind = KINDS.get(tag.substring(2, s));
        if (kind == null || tag.indexOf('/', s + 1) >= 0) return null;
        StringBuilder b = new StringBuilder(kind);
        for (String w : tag.substring(s + 1).split("_")) if (!w.isEmpty()) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }

    private ItemStack stack(String id) {
        Supplier<ItemStack> own = items.get(id);
        if (own != null) return own.get();
        if (id.startsWith("minecraft:")) return ModernItems.exact(id);
        if (host != null && id.startsWith(host.ns + ":")) return host.stack(id);
        ResourceLocation rl = new ResourceLocation(id);
        // the items of other mods went by other ids and metas in 1.12
        return id.startsWith(ns + ":") && ForgeRegistries.ITEMS.containsKey(rl) ? new ItemStack(ForgeRegistries.ITEMS.getValue(rl)) : ItemStack.EMPTY;
    }
}
