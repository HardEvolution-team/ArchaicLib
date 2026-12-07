package com.electrifiedded.archaiclib.legacy.item;

import net.minecraft.client.model.ModelBiped;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.SoundEvents;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.EnumHelper;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * 1.7 {@code ItemArmor} shape on 1.12: construct with the 1.7 armor type (0 helmet, 1 chest, 2 legs, 3 boots),
 * override {@link #getArmorTexture17} / {@link #getArmorModel17} with the 1.7 int slot (same numbering).
 * Icons keep the 1.7 {@code registerIcons/getIconFromDamage} methods (baked by LegacyItemIcons).
 */
public class LegacyArmor extends ItemArmor {
    /** 1.7 {@code armorType}: 0 head, 1 chest, 2 legs, 3 feet. */
    public final int armorType17;

    public LegacyArmor(ArmorMaterial material, int renderIndex, int armorType17) {
        super(material, renderIndex, slotOf(armorType17));
        this.armorType17 = armorType17;
    }

    public static EntityEquipmentSlot slotOf(int type17) {
        switch (type17) {
            case 0: return EntityEquipmentSlot.HEAD;
            case 1: return EntityEquipmentSlot.CHEST;
            case 2: return EntityEquipmentSlot.LEGS;
            default: return EntityEquipmentSlot.FEET;
        }
    }

    public static int typeOf(EntityEquipmentSlot slot) {
        switch (slot) {
            case HEAD: return 0;
            case CHEST: return 1;
            case LEGS: return 2;
            default: return 3;
        }
    }

    /**
     * 1.7 {@code EnumHelper.addArmorMaterial(name, durability, reductions, enchantability)}: reductions in 1.7 order
     * (helmet, chest, legs, boots) - 1.12 wants them reversed (boots first).
     */
    public static ArmorMaterial material(String name, String texture, int durability, int[] reductions17, int enchantability) {
        int[] r = {reductions17[3], reductions17[2], reductions17[1], reductions17[0]};
        return EnumHelper.addArmorMaterial(name, texture, durability, r, enchantability, SoundEvents.ITEM_ARMOR_EQUIP_GENERIC, 0.0F);
    }

    /** 1.7 {@code getArmorTexture(stack, entity, slot, type)}; type is null or "overlay" as in 1.7. */
    public String getArmorTexture17(ItemStack stack, Entity entity, int slot, String type) {
        return null;
    }

    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EntityEquipmentSlot slot, String type) {
        return getArmorTexture17(stack, entity, typeOf(slot), type);
    }

    /** 1.7 {@code getArmorModel(entity, stack, armorSlot)}; prepare with {@link #prepare}. */
    @SideOnly(Side.CLIENT)
    public ModelBiped getArmorModel17(EntityLivingBase entity, ItemStack stack, int slot) {
        return null;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModelBiped getArmorModel(EntityLivingBase entity, ItemStack stack, EntityEquipmentSlot slot, ModelBiped _default) {
        ModelBiped m = getArmorModel17(entity, stack, typeOf(slot));
        if (m != null && _default != null) m.setModelAttributes(_default);
        return m;
    }

    /** The 1.7 part-visibility boilerplate of custom armor models (pose comes from the 1.12 layer). */
    @SideOnly(Side.CLIENT)
    public static ModelBiped prepare(ModelBiped m, EntityLivingBase entity, int slot) {
        m.bipedHead.showModel = slot == 0;
        m.bipedHeadwear.showModel = slot == 0;
        m.bipedBody.showModel = slot == 1 || slot == 2;
        m.bipedRightArm.showModel = slot == 1;
        m.bipedLeftArm.showModel = slot == 1;
        m.bipedRightLeg.showModel = slot == 2;
        m.bipedLeftLeg.showModel = slot == 2;
        m.isSneak = entity.isSneaking();
        m.isRiding = entity.isRiding();
        m.isChild = entity.isChild();
        return m;
    }

    /** 1.7 dyeable-armor NBT ("display.color") helpers for non-leather materials. */
    public static int dyeColor(ItemStack stack, int fallback) {
        net.minecraft.nbt.NBTTagCompound t = stack.getTagCompound();
        if (t == null || !t.hasKey("display")) return fallback;
        net.minecraft.nbt.NBTTagCompound d = t.getCompoundTag("display");
        return d.hasKey("color") ? d.getInteger("color") : fallback;
    }

    public static void setDyeColor(ItemStack stack, int color) {
        if (!stack.hasTagCompound()) stack.setTagCompound(new net.minecraft.nbt.NBTTagCompound());
        net.minecraft.nbt.NBTTagCompound t = stack.getTagCompound();
        if (!t.hasKey("display")) t.setTag("display", new net.minecraft.nbt.NBTTagCompound());
        t.getCompoundTag("display").setInteger("color", color);
    }

    public static void removeDyeColor(ItemStack stack) {
        net.minecraft.nbt.NBTTagCompound t = stack.getTagCompound();
        if (t != null && t.hasKey("display")) t.getCompoundTag("display").removeTag("color");
    }
}
