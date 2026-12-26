/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.filter;

import com.electrifiedded.archaiclib.modern.gui.ModernMenus;
import com.electrifiedded.archaiclib.modern.item.ModernItem;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.util.*;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.translation.I18n;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Predicate;

/** An item that stands for many: a list of items, or things that are true about them. "Use" opens its screen. */
public class ItemFilter extends ModernItem {
    static final int SIZE = 18, ANY = 0, ALL = 1, NONE = 2;
    private static final String MENU = "archaiclib:filter";
    /** set by the first mod with filters */
    public static String prefix = "create.gui.";

    public final boolean attributes;

    /** in preInit, both sides */
    public ItemFilter(boolean attributes) {
        this.attributes = attributes;
        ModernMenus.container(MENU, (p, x, y, z) -> menu(p, x), (p, x, y, z) -> Client.screen(menu(p, x)));
    }

    private static final class Client {
        static Object screen(FilterMenu m) { return m == null ? null : new com.electrifiedded.archaiclib.modern.filter.client.GuiFilter(m); }
    }
    @Nullable
    private static FilterMenu menu(EntityPlayer p, int hand) { return p.getHeldItem(EnumHand.values()[hand & 1]).getItem() instanceof ItemFilter ? new FilterMenu(p, EnumHand.values()[hand & 1]) : null; }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
        ItemStack s = p.getHeldItem(hand);
        if (p.isSneaking() || hand != EnumHand.MAIN_HAND) return new ActionResult<>(EnumActionResult.PASS, s);
        ModernMenus.openContainer(p, MENU, hand.ordinal(), 0, 0);
        return new ActionResult<>(EnumActionResult.SUCCESS, s);
    }

    // ---- what is in it ----

    static List<ItemStack> items(ItemStack f) {
        List<ItemStack> l = new ArrayList<>(Collections.nCopies(SIZE, ItemStack.EMPTY));
        if (f.hasTagCompound()) for (NBTBase b : f.getTagCompound().getTagList("Items", 10)) {
            int i = ((NBTTagCompound) b).getByte("Slot");
            if (i >= 0 && i < SIZE) l.set(i, new ItemStack((NBTTagCompound) b));
        }
        return l;
    }
    static List<ItemAttributes.Entry> entries(ItemStack f) {
        List<ItemAttributes.Entry> l = new ArrayList<>();
        if (f.hasTagCompound()) for (NBTBase b : f.getTagCompound().getTagList("Attributes", 10)) l.add(ItemAttributes.Entry.read((NBTTagCompound) b));
        return l;
    }
    static boolean flag(ItemStack f, String k) { return f.hasTagCompound() && f.getTagCompound().getBoolean(k); }
    static int mode(ItemStack f) { return f.hasTagCompound() ? f.getTagCompound().getByte("Mode") : ANY; }

    // ---- testing ----

    /** Ready to be asked often. An empty stack lets everything through, an item only its own kind. */
    public static Predicate<ItemStack> compile(ItemStack f) { return compile(f, false, 0); }

    /** filters of another kind test here; null = what the slots say */
    @Nullable protected Predicate<ItemStack> tester(ItemStack f) { return null; }
    private static Predicate<ItemStack> compile(ItemStack f, boolean data, int depth) {
        if (f.isEmpty()) return s -> true;
        Predicate<ItemStack> own = f.getItem() instanceof ItemFilter ? ((ItemFilter) f.getItem()).tester(f) : null;
        if (own != null) return own;
        if (!(f.getItem() instanceof ItemFilter) || !f.hasTagCompound() || depth > 8) {
            ItemStack k = f.copy();
            return s -> s.getItem() == k.getItem() && (data ? s.getItemDamage() == k.getItemDamage() && ItemStack.areItemStackTagsEqual(s, k) : k.isItemStackDamageable() || s.getMetadata() == k.getMetadata());
        }
        if (((ItemFilter) f.getItem()).attributes) {
            List<ItemAttributes.Entry> l = entries(f);
            int mode = mode(f);
            return s -> {
                for (ItemAttributes.Entry e : l) if (e.fits(s) == (mode != ALL)) return mode == ANY;
                return mode != ANY;
            };
        }
        List<Predicate<ItemStack>> l = new ArrayList<>();
        for (ItemStack s : items(f)) if (!s.isEmpty()) l.add(compile(s, flag(f, "RespectNBT"), depth + 1));
        boolean deny = flag(f, "Blacklist");
        return s -> {
            for (Predicate<ItemStack> p : l) if (p.test(s)) return !deny;
            return deny;
        };
    }

    // ---- texts ----

    @SuppressWarnings("deprecation") private static String tr(String k) { return I18n.translateToLocal(prefix + k); }

    @Override
    @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT) public void addInformation(ItemStack s, @Nullable World w, List<String> l, ITooltipFlag f) {
        super.addInformation(s, w, l, f);
        if (!s.hasTagCompound()) return;
        List<String> what = new ArrayList<>();
        String head;
        if (attributes) {
            int m = mode(s);
            head = tr("attribute_filter." + (m == ANY ? "allow_list_disjunctive" : m == ALL ? "allow_list_conjunctive" : "deny_list"));
            for (ItemAttributes.Entry e : entries(s)) what.add(e.text());
        } else {
            head = tr(flag(s, "Blacklist") ? "filter.deny_list" : "filter.allow_list");
            for (ItemStack i : items(s)) if (!i.isEmpty()) what.add(i.getDisplayName());
        }
        if (what.isEmpty()) return;
        l.add(TextFormatting.GOLD + head);
        for (int i = 0; i < what.size(); i++) {
            if (i > 3) { l.add(TextFormatting.DARK_GRAY + "- ..."); break; }
            l.add(TextFormatting.GRAY + "- " + what.get(i));
        }
    }
}
