/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.air;

import com.electrifiedded.archaiclib.modern.recipe.IHeater;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.monster.*;
import net.minecraft.entity.passive.*;
import net.minecraft.init.*;
import net.minecraft.item.*;
import net.minecraft.item.crafting.FurnaceRecipes;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.BiFunction;

/** The four usual kinds. Smelting comes from the furnace, washing and haunting recipes from the mod. */
public final class AirProcesses {
    private AirProcesses() {}
    public static final DamageSource FIRE = new DamageSource("create.fan_fire").setFireDamage().setDamageBypassesArmor(), LAVA = new DamageSource("create.fan_lava").setFireDamage().setDamageBypassesArmor();

    /** makes the results of one item; null if there is no recipe */
    public interface Recipes extends BiFunction<ItemStack, Random, List<ItemStack>> {}

    private static boolean installed;
    public static synchronized void install(Recipes washing, Recipes haunting) {
        if (installed) return;
        installed = true;
        AirProcess.add(new Washing(washing));
        AirProcess.add(new Haunting(haunting));
        AirProcess.add(new Smoking());
        AirProcess.add(new Blasting());
    }

    private static int heat(World w, BlockPos p, IBlockState s) { return s.getBlock() instanceof IHeater ? ((IHeater) s.getBlock()).heat(w, p, s) : IHeater.COLD; }

    private static ItemStack smelted(ItemStack s) { return FurnaceRecipes.instance().getSmeltingResult(s); }
    /** what 1.14+ makes in a smoker */
    public static boolean isFood(ItemStack in) { return in.getItem() instanceof ItemFood || smelted(in).getItem() instanceof ItemFood; }

    private static List<ItemStack> smelt(ItemStack in) {
        ItemStack r = smelted(in);
        return AirProcess.each(in, () -> Collections.singletonList(r));
    }

    private abstract static class ByRecipe extends AirProcess {
        private final Recipes recipes;
        ByRecipe(String id, int priority, Recipes r) { super(id, priority); recipes = r; }
        @Override public boolean works(ItemStack s, World w) { return recipes.apply(s, w.rand) != null; }
        @Nullable @Override
        public List<ItemStack> make(ItemStack s, World w) {
            if (!works(s, w)) return null;
            return each(s, () -> recipes.apply(s, w.rand));
        }
    }

    private static final class Washing extends ByRecipe {
        Washing(Recipes r) { super("splashing", 400, r); }
        @Override public boolean comesFrom(World w, BlockPos pos) { return w.getBlockState(pos).getMaterial() == Material.WATER; }
        @Override public int colour1() { return 0x4499FF; }
        @Override public int colour2() { return 0x2277FF; }
        @Override public EnumParticleTypes extra(Random r) { return r.nextInt(16) == 0 ? EnumParticleTypes.WATER_SPLASH : null; }
        @Override
        public void sparkle(World w, double x, double y, double z) {
            if (w.rand.nextInt(8) != 0) return;
            w.spawnParticle(EnumParticleTypes.REDSTONE, x + (w.rand.nextFloat() - .5) * .5, y + .5, z + (w.rand.nextFloat() - .5) * .5, .001, .33, 1);
            w.spawnParticle(EnumParticleTypes.WATER_SPLASH, x + (w.rand.nextFloat() - .5) * .5, y + .5, z + (w.rand.nextFloat() - .5) * .5, 0, .125, 0);
        }
        @Override
        public void touch(Entity e) {
            if (e.world.isRemote) return;
            if (e instanceof EntityEnderman || e instanceof EntitySnowman || e instanceof EntityBlaze) e.attackEntityFrom(DamageSource.DROWN, 2);
            if (!e.isBurning()) return;
            e.extinguish();
            e.world.playSound(null, e.getPosition(), SoundEvents.ENTITY_GENERIC_EXTINGUISH_FIRE, SoundCategory.NEUTRAL, .7f, 1.6f + (e.world.rand.nextFloat() - e.world.rand.nextFloat()) * .4f);
        }
    }

    /** 1.12 has no soul fire: fire on soul sand counts */
    private static final class Haunting extends ByRecipe {
        Haunting(Recipes r) { super("haunting", 300, r); }
        @Override public boolean comesFrom(World w, BlockPos pos) { return w.getBlockState(pos).getBlock() == Blocks.FIRE && w.getBlockState(pos.down()).getBlock() == Blocks.SOUL_SAND; }
        @Override public int colour1() { return 0; }
        @Override public int colour2() { return 0x126568; }
        @Override public EnumParticleTypes extra(Random r) { return r.nextInt(32) == 0 ? EnumParticleTypes.SMOKE_NORMAL : null; }
        @Override
        public void sparkle(World w, double x, double y, double z) {
            if (w.rand.nextInt(8) != 0) return;
            double a = w.rand.nextDouble() * Math.PI * 2;
            // a colour instead of a speed
            w.spawnParticle(EnumParticleTypes.SPELL_MOB, x + Math.cos(a) * .15, y + .45, z + Math.sin(a) * .15, .1, .85, .9);
            if (w.rand.nextBoolean()) w.spawnParticle(EnumParticleTypes.SMOKE_NORMAL, x, y + .25, z, 0, 0, 0);
        }
        @Override
        public void touch(Entity e) {
            World w = e.world;
            if (w.isRemote) {
                if (e instanceof EntityHorse && w.rand.nextInt(3) == 0) w.spawnParticle(EnumParticleTypes.SMOKE_LARGE, e.posX, e.posY + .5, e.posZ, (w.rand.nextFloat() - .5) * .5, .1, (w.rand.nextFloat() - .5) * .5);
                return;
            }
            if (!(e instanceof EntityLivingBase)) return;
            ((EntityLivingBase) e).addPotionEffect(new PotionEffect(MobEffects.BLINDNESS, 30, 0, false, false));
            ((EntityLivingBase) e).addPotionEffect(new PotionEffect(MobEffects.SLOWNESS, 20, 1, false, false));
            if (!(e instanceof EntityHorse)) return;
            int n = e.getEntityData().getInteger("CreateHaunting");
            if (n < 100) {
                if (n % 10 == 0) w.playSound(null, e.getPosition(), SoundEvents.ENTITY_VEX_AMBIENT, SoundCategory.NEUTRAL, 1, 1.5f * n / 100 + .5f);
                e.getEntityData().setInteger("CreateHaunting", n + 1);
                return;
            }
            w.playSound(null, e.getPosition(), SoundEvents.ENTITY_GENERIC_EXTINGUISH_FIRE, SoundCategory.NEUTRAL, 1.25f, .65f);
            EntityHorse h = (EntityHorse) e;
            NBTTagCompound t = h.writeToNBT(new NBTTagCompound());
            if (t.hasKey("ArmorItem")) h.entityDropItem(new ItemStack(t.getCompoundTag("ArmorItem")), 0);
            for (String k : new String[]{"UUIDMost", "UUIDLeast", "ArmorItem"}) t.removeTag(k);
            EntitySkeletonHorse s = new EntitySkeletonHorse(w);
            s.readFromNBT(t);
            s.getEntityData().removeTag("CreateHaunting");
            h.setDead();
            w.spawnEntity(s);
        }
    }

    private static final class Smoking extends AirProcess {
        Smoking() { super("smoking", 200); }
        @Override public boolean comesFrom(World w, BlockPos pos) { IBlockState s = w.getBlockState(pos); return s.getBlock() == Blocks.FIRE || heat(w, pos, s) == IHeater.WARM; }
        @Override public boolean works(ItemStack s, World w) { return !smelted(s).isEmpty() && isFood(s); }
        @Nullable @Override public List<ItemStack> make(ItemStack s, World w) { return works(s, w) ? smelt(s) : null; }
        @Override public int colour1() { return 0; }
        @Override public int colour2() { return 0x555555; }
        @Override public EnumParticleTypes extra(Random r) { return r.nextInt(16) != 0 ? null : r.nextBoolean() ? EnumParticleTypes.SMOKE_NORMAL : EnumParticleTypes.SMOKE_LARGE; }
        @Override public void sparkle(World w, double x, double y, double z) { if (w.rand.nextInt(8) == 0) w.spawnParticle(EnumParticleTypes.EXPLOSION_NORMAL, x, y + .25, z, 0, 1 / 16d, 0); }
        @Override public void touch(Entity e) { burn(e, 2, FIRE, 2); }
    }

    private static final class Blasting extends AirProcess {
        Blasting() { super("blasting", 100); }
        @Override public boolean comesFrom(World w, BlockPos pos) { IBlockState s = w.getBlockState(pos); return s.getMaterial() == Material.LAVA || heat(w, pos, s) >= IHeater.HEATED; }
        @Override public boolean works(ItemStack s, World w) { return true; }
        /** what cannot be smelted burns, and so does food */
        @Override public List<ItemStack> make(ItemStack s, World w) { return smelted(s).isEmpty() || isFood(s) ? Collections.emptyList() : smelt(s); }
        @Override public int colour1() { return 0xFF4400; }
        @Override public int colour2() { return 0xFF8855; }
        @Override public float opacity() { return .5f; }
        @Override public EnumParticleTypes extra(Random r) { return r.nextInt(32) == 0 ? EnumParticleTypes.FLAME : null; }
        @Override public void sparkle(World w, double x, double y, double z) { if (w.rand.nextInt(8) == 0) w.spawnParticle(EnumParticleTypes.SMOKE_LARGE, x, y + .25, z, 0, 1 / 16d, 0); }
        @Override public void touch(Entity e) { burn(e, 10, LAVA, 4); }
    }

    private static void burn(Entity e, int seconds, DamageSource d, float n) {
        if (e.world.isRemote || e.isImmuneToFire()) return;
        e.setFire(seconds);
        e.attackEntityFrom(d, n);
    }
}
