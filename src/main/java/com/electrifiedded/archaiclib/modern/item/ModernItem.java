package com.electrifiedded.archaiclib.modern.item;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.item.EnumRarity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/** 1.20 Item.Properties in one item: stacksTo, durability, rarity, isFoil. Subclass for use()/hurtEnemy procedures. */
public class ModernItem extends Item {
    private EnumRarity rarity = EnumRarity.COMMON;
    private boolean foil;

    public ModernItem() {}

    public ModernItem stacksTo(int n) { setMaxStackSize(n); return this; }
    public ModernItem durability(int d) { setMaxDamage(d); setMaxStackSize(1); return this; }
    public ModernItem rarity(EnumRarity r) { rarity = r; return this; }
    public ModernItem foil() { foil = true; return this; }

    // ---- 1.20 item procedures as lambdas: use(), useOn(), hurtEnemy() ----
    public interface Use { boolean use(World w, EntityPlayer p, EnumHand hand, ItemStack stack); }
    public interface UseOn { boolean useOn(World w, EntityPlayer p, EnumHand hand, ItemStack stack, BlockPos pos, EnumFacing side); }
    public interface Hit { void hit(ItemStack stack, EntityLivingBase target, EntityLivingBase attacker); }
    private Use use; private UseOn useOn; private Hit hit;
    /** right click in air/at a block; return true to swing and succeed */
    public ModernItem onUse(Use u) { use = u; return this; }
    public ModernItem onUseOnBlock(UseOn u) { useOn = u; return this; }
    public ModernItem onHurtEnemy(Hit h) { hit = h; return this; }

    @Override public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand h) {
        ItemStack st = p.getHeldItem(h);
        if (use != null && use.use(w, p, h, st)) return new ActionResult<>(EnumActionResult.SUCCESS, st.getCount() <= 0 ? ItemStack.EMPTY : st);
        return super.onItemRightClick(w, p, h);
    }
    @Override public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand h, EnumFacing f, float x, float y, float z) {
        if (useOn != null && useOn.useOn(w, p, h, p.getHeldItem(h), pos, f)) return EnumActionResult.SUCCESS;
        return super.onItemUse(p, w, pos, h, f, x, y, z);
    }
    @Override public boolean hitEntity(ItemStack s, EntityLivingBase t, EntityLivingBase a) {
        if (hit != null) hit.hit(s, t, a);
        return super.hitEntity(s, t, a);
    }

    @Override public EnumRarity getRarity(ItemStack s) { return s.isItemEnchanted() && rarity == EnumRarity.COMMON ? EnumRarity.RARE : rarity; }
    @Override public boolean hasEffect(ItemStack s) { return foil || super.hasEffect(s); }
}
