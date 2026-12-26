/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.filter;

import com.electrifiedded.archaiclib.modern.air.AirProcesses;
import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.enchantment.*;
import net.minecraft.init.Items;
import net.minecraft.item.*;
import net.minecraft.item.crafting.FurnaceRecipes;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.translation.I18n;
import net.minecraftforge.fluids.*;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fml.common.*;
import net.minecraftforge.oredict.OreDictionary;

import java.util.*;
import java.util.function.*;

/** What an attribute filter can tell about an item. A kind lists the values an item has; a plain "yes" is the value "". */
public final class ItemAttributes {
    private ItemAttributes() {}

    /** texts are at {@code prefix + kind} and {@code prefix + kind + ".inverted"} */
    public static String prefix = "create.item_attributes.";

    private static final class Kind {
        final String id;
        final Function<ItemStack, ? extends Collection<String>> values;
        final UnaryOperator<String> label;
        Kind(String id, Function<ItemStack, ? extends Collection<String>> values, UnaryOperator<String> label) { this.id = id; this.values = values; this.label = label; }
    }
    private static final Map<String, Kind> KINDS = new LinkedHashMap<>();

    /** both sides, same order */
    public static synchronized void add(String id, Function<ItemStack, ? extends Collection<String>> values, UnaryOperator<String> label) { KINDS.put(id, new Kind(id, values, label)); }
    public static void add(String id, Predicate<ItemStack> is) { add(id, s -> is.test(s) ? Collections.singleton("") : Collections.emptySet(), v -> v); }

    public static final class Entry {
        public final String kind, value;
        public final boolean inverted;
        public Entry(String kind, String value, boolean inverted) { this.kind = kind; this.value = value; this.inverted = inverted; }

        public boolean fits(ItemStack s) { Kind k = KINDS.get(kind); return k != null && k.values.apply(s).contains(value) != inverted; }
        /** the same thing, inverted or not */
        public boolean about(Entry e) { return kind.equals(e.kind) && value.equals(e.value); }
        @SuppressWarnings("deprecation")
        public String text() {
            Kind k = KINDS.get(kind);
            // three kinds are one with a word in between
            String key = prefix + (kind.equals("book_copy") ? "book_copy_" + value : kind) + (inverted ? ".inverted" : "");
            return I18n.translateToLocalFormatted(key, k == null ? value : k.label.apply(value));
        }
        NBTTagCompound write() {
            NBTTagCompound t = new NBTTagCompound();
            t.setString("Kind", kind);
            t.setString("Value", value);
            t.setBoolean("Inverted", inverted);
            return t;
        }
        static Entry read(NBTTagCompound t) { return new Entry(t.getString("Kind"), t.getString("Value"), t.getBoolean("Inverted")); }
    }

    /** all that is true about an item */
    public static List<Entry> of(ItemStack s) {
        List<Entry> l = new ArrayList<>();
        if (!s.isEmpty()) for (Kind k : KINDS.values()) for (String v : k.values.apply(s)) l.add(new Entry(k.id, v, false));
        return l;
    }

    @SuppressWarnings("deprecation") private static String tr(String key) { return I18n.translateToLocal(key); }

    private static Collection<String> one(String v) { return v == null || v.isEmpty() ? Collections.emptySet() : Collections.singleton(v); }

    private static String fluid(ItemStack s) {
        FluidStack f = FluidUtil.getFluidContained(s);
        return f == null || f.amount <= 0 ? null : f.getFluid().getName();
    }

    private static String shulker(ItemStack s) {
        if (!(Block.getBlockFromItem(s.getItem()) instanceof net.minecraft.block.BlockShulkerBox)) return null;
        NBTTagCompound t = s.getSubCompound("BlockEntityTag");
        int n = t == null ? 0 : t.getTagList("Items", 10).tagCount();
        if (n == 0) return "empty";
        if (n < 27) return "partial";
        for (net.minecraft.nbt.NBTBase b : t.getTagList("Items", 10)) { ItemStack i = new ItemStack((NBTTagCompound) b); if (i.getCount() < i.getMaxStackSize()) return "partial"; }
        return "full";
    }

    private static final String[] DYES = {"Black", "Red", "Green", "Brown", "Blue", "Purple", "Cyan", "LightGray", "Gray", "Pink", "Lime", "Yellow", "LightBlue", "Magenta", "Orange", "White"};
    private static Collection<String> colours(ItemStack s) {
        Set<String> l = new LinkedHashSet<>();
        for (int id : OreDictionary.getOreIDs(s)) for (int i = 0; i < 16; i++) if (OreDictionary.getOreName(id).equals("dye" + DYES[i])) l.add(EnumDyeColor.byDyeDamage(i).getTranslationKey());
        Block b = Block.getBlockFromItem(s.getItem());
        if (b instanceof net.minecraft.block.BlockShulkerBox) for (net.minecraft.item.EnumDyeColor c : net.minecraft.item.EnumDyeColor.values()) if (net.minecraft.block.BlockShulkerBox.getBlockByColor(c) == b) l.add(c.getTranslationKey());
        else if (b instanceof net.minecraft.block.BlockColored || b instanceof net.minecraft.block.BlockCarpet || b instanceof net.minecraft.block.BlockStainedGlass || b instanceof net.minecraft.block.BlockStainedGlassPane)
            l.add(EnumDyeColor.byMetadata(s.getMetadata()).getTranslationKey());
        return l;
    }

    /** the getter is client side only */
    private static final java.lang.reflect.Field TAB = net.minecraftforge.fml.relauncher.ReflectionHelper.findField(CreativeTabs.class, "tabLabel", "field_78034_o");
    private static String tab(CreativeTabs t) {
        try { return t == null ? null : (String) TAB.get(t); } catch (IllegalAccessException e) { return null; }
    }

    private static boolean smelts(ItemStack s) { return !FurnaceRecipes.instance().getSmeltingResult(s).isEmpty(); }

    static {
        add("placeable", s -> s.getItem() instanceof ItemBlock || s.getItem() instanceof ItemBlockSpecial);
        add("consumable", s -> s.getItem() instanceof ItemFood);
        add("fluid_container", s -> s.hasCapability(CapabilityFluidHandler.FLUID_HANDLER_ITEM_CAPABILITY, null));
        add("enchanted", ItemStack::isItemEnchanted);
        add("max_enchanted", s -> { for (Map.Entry<Enchantment, Integer> e : EnchantmentHelper.getEnchantments(s).entrySet()) if (e.getValue() >= e.getKey().getMaxLevel()) return true; return false; });
        add("renamed", ItemStack::hasDisplayName);
        add("damaged", ItemStack::isItemDamaged);
        add("badly_damaged", s -> s.isItemDamaged() && s.getItemDamage() / (float) s.getMaxDamage() > .75f);
        add("not_stackable", s -> !s.isStackable());
        add("equipable", s -> net.minecraft.entity.EntityLiving.getSlotForItemStack(s).getSlotType() == net.minecraft.inventory.EntityEquipmentSlot.Type.ARMOR);
        add("furnace_fuel", TileEntityFurnace::isItemFuel);
        add("smeltable", ItemAttributes::smelts);
        add("smokable", s -> smelts(s) && AirProcesses.isFood(s));
        add("blastable", s -> smelts(s) && !AirProcesses.isFood(s));
        add("in_tag", s -> { Set<String> l = new TreeSet<>(); for (int i : OreDictionary.getOreIDs(s)) l.add(OreDictionary.getOreName(i)); return l; }, v -> v);
        add("in_item_group", s -> { CreativeTabs t = s.getItem().getCreativeTab(); return one(tab(t)); }, v -> {
            for (CreativeTabs t : CreativeTabs.CREATIVE_TAB_ARRAY) if (v.equals(tab(t))) return tr("itemGroup." + v);
            return v;
        });
        add("added_by", s -> one(s.getItem().getCreatorModId(s)), v -> { ModContainer m = Loader.instance().getIndexedModList().get(v); return m == null ? v.equals("minecraft") ? "Minecraft" : v : m.getName(); });
        add("has_enchant", s -> { List<String> l = new ArrayList<>(); for (Enchantment e : EnchantmentHelper.getEnchantments(s).keySet()) l.add(String.valueOf(e.getRegistryName())); return l; },
                v -> { Enchantment e = Enchantment.REGISTRY.getObject(new ResourceLocation(v)); return e == null ? v : tr(e.getName()); });
        add("shulker_level", s -> one(shulker(s)), v -> tr(prefix + "shulker_level." + v));
        add("color", ItemAttributes::colours, v -> tr("item.fireworksCharge." + v));
        add("has_fluid", s -> one(fluid(s)), v -> { Fluid f = FluidRegistry.getFluid(v); return f == null ? v : f.getLocalizedName(new FluidStack(f, 1000)); });
        add("has_name", s -> one(s.hasDisplayName() ? s.getDisplayName() : null), v -> v);
        add("book_author", s -> one(s.getItem() == Items.WRITTEN_BOOK && s.hasTagCompound() ? s.getTagCompound().getString("author") : null), v -> v);
        add("book_copy", s -> one(s.getItem() != Items.WRITTEN_BOOK ? null : new String[]{"original", "first", "second", "tattered"}[Math.max(0, Math.min(3, ItemWrittenBook.getGeneration(s)))]), v -> v);
    }
}
