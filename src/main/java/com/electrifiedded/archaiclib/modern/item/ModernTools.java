package com.electrifiedded.archaiclib.modern.item;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.init.SoundEvents;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.*;
import net.minecraftforge.common.util.EnumHelper;

/**
 * 1.20 tiers/tools/armor: attack damage and speed given like 1.20 (damage = tier bonus + item bonus + 1, speed = 4 + mod),
 * so the numbers of the original class are copied as they are.
 * <pre>ToolMaterial t = ModernTools.tier("void_onyx", 4, 3062, 12, 8, 18);
 * Item s = ModernTools.sword(t, 3, -2.4f);</pre>
 */
public final class ModernTools {
    private ModernTools() {}

    private static final java.util.UUID DMG = java.util.UUID.fromString("CB3F55D3-645C-4F38-A497-9C13A33DB5CF"), SPD = java.util.UUID.fromString("FA233E1C-4180-4865-B01B-BCCE9785ACA3");

    public static Item.ToolMaterial tier(String name, int level, int uses, float speed, float damageBonus, int enchant) {
        return EnumHelper.addToolMaterial(name.toUpperCase(java.util.Locale.ROOT), level, uses, speed, damageBonus, enchant);
    }

    /** 1.20 ArmorMaterial: durability multiplier, defense {feet, legs, chest, head}, texture "ns:name" -> textures/models/armor/name_layer_N.png */
    public static ItemArmor.ArmorMaterial armor(String texture, int durability, int[] defenseFeetLegsChestHead, int enchant, float toughness) {
        return EnumHelper.addArmorMaterial(texture.replace(':', '_').toUpperCase(java.util.Locale.ROOT), texture, durability,
                defenseFeetLegsChestHead, enchant, SoundEvents.ITEM_ARMOR_EQUIP_DIAMOND, toughness);
    }

    static Multimap<String, AttributeModifier> mods(Multimap<String, AttributeModifier> base, EntityEquipmentSlot slot, double damage, double speed) {
        if (slot != EntityEquipmentSlot.MAINHAND) return base;
        Multimap<String, AttributeModifier> m = HashMultimap.create(base);
        m.removeAll(SharedMonsterAttributes.ATTACK_DAMAGE.getName());
        m.removeAll(SharedMonsterAttributes.ATTACK_SPEED.getName());
        m.put(SharedMonsterAttributes.ATTACK_DAMAGE.getName(), new AttributeModifier(DMG, "Weapon modifier", damage, 0));
        m.put(SharedMonsterAttributes.ATTACK_SPEED.getName(), new AttributeModifier(SPD, "Weapon modifier", speed, 0));
        return m;
    }

    public static class Sword extends ItemSword {
        final double dmg, spd;
        public Sword(Item.ToolMaterial t, float bonus, float speedMod) { super(t); dmg = t.getAttackDamage() + bonus; spd = speedMod; }
        private ModernItem.Hit hit; private ModernItem.Use use;
        /** hurtEnemy procedure */
        public Sword onHurtEnemy(ModernItem.Hit h) { hit = h; return this; }
        /** use() procedure (right click) */
        public Sword onUse(ModernItem.Use u) { use = u; return this; }
        @Override public boolean hitEntity(net.minecraft.item.ItemStack s, net.minecraft.entity.EntityLivingBase t, net.minecraft.entity.EntityLivingBase a) { if (hit != null) hit.hit(s, t, a); return super.hitEntity(s, t, a); }
        @Override public net.minecraft.util.ActionResult<net.minecraft.item.ItemStack> onItemRightClick(net.minecraft.world.World w, net.minecraft.entity.player.EntityPlayer p, net.minecraft.util.EnumHand h) {
            net.minecraft.item.ItemStack st = p.getHeldItem(h);
            if (use != null && use.use(w, p, h, st)) return new net.minecraft.util.ActionResult<>(net.minecraft.util.EnumActionResult.SUCCESS, st);
            return super.onItemRightClick(w, p, h);
        }
        @Override public Multimap<String, AttributeModifier> getItemAttributeModifiers(EntityEquipmentSlot s) { return mods(super.getItemAttributeModifiers(s), s, dmg, spd); }
    }

    public static class Pickaxe extends ItemPickaxe {
        final double dmg, spd;
        public Pickaxe(Item.ToolMaterial t, float bonus, float speedMod) { super(t); dmg = t.getAttackDamage() + bonus; spd = speedMod; }
        @Override public Multimap<String, AttributeModifier> getItemAttributeModifiers(EntityEquipmentSlot s) { return mods(super.getItemAttributeModifiers(s), s, dmg, spd); }
    }

    public static class Axe extends ItemAxe {
        final double dmg, spd;
        public Axe(Item.ToolMaterial t, float bonus, float speedMod) { super(t, t.getAttackDamage() + bonus, speedMod); dmg = t.getAttackDamage() + bonus; spd = speedMod; }
        @Override public Multimap<String, AttributeModifier> getItemAttributeModifiers(EntityEquipmentSlot s) { return mods(super.getItemAttributeModifiers(s), s, dmg, spd); }
    }

    public static class Shovel extends ItemSpade {
        final double dmg, spd;
        public Shovel(Item.ToolMaterial t, float bonus, float speedMod) { super(t); dmg = t.getAttackDamage() + bonus; spd = speedMod; }
        @Override public Multimap<String, AttributeModifier> getItemAttributeModifiers(EntityEquipmentSlot s) { return mods(super.getItemAttributeModifiers(s), s, dmg, spd); }
    }

    /** 1.20 HoeItem used as a weapon (scythes) */
    public static class Hoe extends ItemHoe {
        final double dmg, spd;
        public Hoe(Item.ToolMaterial t, float bonus, float speedMod) { super(t); dmg = t.getAttackDamage() + bonus; spd = speedMod; }
        @Override public Multimap<String, AttributeModifier> getItemAttributeModifiers(EntityEquipmentSlot s) { return mods(super.getItemAttributeModifiers(s), s, dmg, spd); }
    }

    public static class Armor extends ItemArmor {
        private net.minecraft.util.ResourceLocation geo;
        private String texture;

        public Armor(ItemArmor.ArmorMaterial m, EntityEquipmentSlot slot) { super(m, 0, slot); }

        /**
         * own 3D model (1.17+ getHumanoidArmorModel): a geo file whose root bones Head / Body / RightArm / LeftArm /
         * RightLeg / LeftLeg follow the parts of the wearer; texture = full path, null = the texture of the material
         */
        public Armor geo(net.minecraft.util.ResourceLocation model, String tex) { geo = model; texture = tex; return this; }

        @Override
        public String getArmorTexture(net.minecraft.item.ItemStack st, net.minecraft.entity.Entity e, EntityEquipmentSlot s, String type) {
            return type == null ? texture : null;
        }

        @Override
        @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT)
        public net.minecraft.client.model.ModelBiped getArmorModel(net.minecraft.entity.EntityLivingBase e, net.minecraft.item.ItemStack st,
                                                                   EntityEquipmentSlot s, net.minecraft.client.model.ModelBiped def) {
            return geo == null ? null : com.electrifiedded.archaiclib.modern.geo.client.GeoArmorModel.of(geo, def);
        }
    }

    public static class Record extends ItemRecord {
        public Record(String name, net.minecraft.util.SoundEvent s) { super(name, s); }
    }
}
