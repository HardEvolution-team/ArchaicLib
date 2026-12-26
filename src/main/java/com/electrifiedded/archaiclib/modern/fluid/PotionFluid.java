/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid;

import net.minecraft.init.Items;
import net.minecraft.init.PotionTypes;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.PotionEffect;
import net.minecraft.potion.PotionType;
import net.minecraft.potion.PotionUtils;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import javax.annotation.Nullable;
import com.electrifiedded.archaiclib.modern.fluid.pipe.OpenEnd;

/** Any potion as a fluid; the tag is that of the item, "Bottle" says which kind of bottle it came from. */
public final class PotionFluid extends Fluid {
    private static PotionFluid it;
    private PotionFluid(ResourceLocation still, ResourceLocation flow) { super("potion", still, flow); }

    /** in preInit; without it potions stay in their bottles */
    public static synchronized void register(ResourceLocation still, ResourceLocation flow) {
        if (it != null) return;
        PotionFluid f = new PotionFluid(still, flow);
        // another mod may have one with other tags
        if (!FluidRegistry.registerFluid(f)) return;
        it = f;
        OpenEnd.EFFECTS.put("potion", (w, a, s) -> {
            if (w.getTotalWorldTime() % 5 != 0) return;
            for (EntityLivingBase e : w.getEntitiesWithinAABB(EntityLivingBase.class, a, EntityLivingBase::canBeHitWithPotion))
                for (PotionEffect p : PotionUtils.getFullEffectsFromTag(s.tag))
                    if (p.getPotion().isInstant()) p.getPotion().affectEntity(null, null, e, p.getAmplifier(), .5); else e.addPotionEffect(new PotionEffect(p));
        });
    }

    public static boolean isIt(@Nullable FluidStack f) { return it != null && f != null && f.getFluid() == it; }

    /** @param kind regular, splash or lingering; null = there is no such potion or no potion fluid */
    @Nullable
    public static FluidStack of(String potion, String kind, int amount) {
        if (it == null || !PotionType.REGISTRY.containsKey(new ResourceLocation(potion))) return null;
        NBTTagCompound t = new NBTTagCompound();
        t.setString("Potion", new ResourceLocation(potion).toString());
        t.setString("Bottle", kind.toUpperCase(java.util.Locale.ROOT));
        return new FluidStack(it, amount, t);
    }

    private static Item bottle(@Nullable NBTTagCompound t) {
        String b = t == null ? "" : t.getString("Bottle");
        return b.equals("SPLASH") ? Items.SPLASH_POTION : b.equals("LINGERING") ? Items.LINGERING_POTION : Items.POTIONITEM;
    }

    /** null if this is no potion */
    @Nullable
    static FluidStack out(ItemStack s) {
        Item i = s.getItem();
        if (i != Items.POTIONITEM && i != Items.SPLASH_POTION && i != Items.LINGERING_POTION) return null;
        PotionType p = PotionUtils.getPotionFromItem(s);
        if (p == PotionTypes.WATER && i == Items.POTIONITEM && PotionUtils.getFullEffectsFromItem(s).isEmpty()) return new FluidStack(FluidRegistry.WATER, 250);
        if (it == null || !s.hasTagCompound()) return null;
        NBTTagCompound t = s.getTagCompound().copy();
        t.setString("Bottle", i == Items.POTIONITEM ? "REGULAR" : i == Items.SPLASH_POTION ? "SPLASH" : "LINGERING");
        return new FluidStack(it, 250, t);
    }

    static ItemStack bottled(FluidStack f) {
        if (f.getFluid() == FluidRegistry.WATER) return PotionUtils.addPotionToItemStack(new ItemStack(Items.POTIONITEM), PotionTypes.WATER);
        ItemStack s = new ItemStack(bottle(f.tag));
        if (f.tag != null) { NBTTagCompound t = f.tag.copy(); t.removeTag("Bottle"); s.setTagCompound(t); }
        return s;
    }

    @Override public int getColor(FluidStack f) {
        if (f.tag == null) return 0xFFF800F8;
        if (f.tag.hasKey("CustomPotionColor", 99)) return 0xFF000000 | f.tag.getInteger("CustomPotionColor");
        return 0xFF000000 | PotionUtils.getPotionColorFromEffectList(PotionUtils.getFullEffectsFromTag(f.tag));
    }
    @Override public String getLocalizedName(FluidStack f) { return bottled(f).getDisplayName(); }
}
