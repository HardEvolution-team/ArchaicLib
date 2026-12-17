package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.entity.IMerchant;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.village.MerchantRecipe;
import net.minecraft.village.MerchantRecipeList;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.VillagerRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 1.14+ villager professions (DeferredRegister VILLAGER_PROFESSIONS + VillagerTradesEvent BasicItemListing) as 1.12
 * Forge professions with one career. The 1.14+ profession texture is an overlay on the base villager, 1.12 wants a
 * whole skin: the client side ({@code modern.client.ModernVillagerSkins}) layers it on the 1.12 villager / zombie
 * villager skin at runtime, so the original's texture is used as it is.
 * <pre>
 * ModernVillagers.profession("man", "cultist")
 *     .trade(1, new ItemStack(Items.EMERALD, 2), ItemStack.EMPTY, new ItemStack(Blocks.STONEBRICK, 1, 3), 10)
 *     .register();   // in preInit
 * </pre>
 * Career name: lang key {@code entity.Villager.<career>}.
 */
public final class ModernVillagers {
    private ModernVillagers() {}

    public static Builder profession(String modid, String name) { return new Builder(modid, name); }

    /** 1.12 skin texture the client builds for a modern profession overlay. */
    public static ResourceLocation skin(String modid, String name, boolean zombie) {
        return new ResourceLocation(modid, "textures/entity/" + (zombie ? "zombie_villager" : "villager") + "/archaic_" + name + ".png");
    }

    /** The 1.14+ overlay texture of the original. */
    public static ResourceLocation overlay(String modid, String name, boolean zombie) {
        return new ResourceLocation(modid, "textures/entity/" + (zombie ? "zombie_villager" : "villager") + "/profession/" + name + ".png");
    }

    public static final List<Builder> ALL = new ArrayList<>();

    /** 1.20 BasicItemListing: fixed offer, maxUses. */
    public static EntityVillager.ITradeList basic(ItemStack buy1, ItemStack buy2, ItemStack sell, int maxUses) {
        return (IMerchant merchant, MerchantRecipeList list, Random random) ->
                list.add(new MerchantRecipe(buy1.copy(), buy2.copy(), sell.copy(), 0, maxUses));
    }

    public static final class Builder {
        public final String modid, name;
        private final List<int[]> levels = new ArrayList<>();
        private final List<EntityVillager.ITradeList> trades = new ArrayList<>();
        public VillagerRegistry.VillagerProfession profession;
        public VillagerRegistry.VillagerCareer career;

        Builder(String modid, String name) { this.modid = modid; this.name = name; }

        /** One BasicItemListing of trade level {@code level} (1 = novice ... 5 = master). */
        public Builder trade(int level, ItemStack buy1, ItemStack buy2, ItemStack sell, int maxUses) {
            return trade(level, basic(buy1, buy2, sell, maxUses));
        }

        /**
         * BasicItemListing by modern item ids (resolved through {@code ModernItems} when the villager makes its offers,
         * so mod items registered later work). {@code buy2} may be null.
         */
        public Builder trade(int level, String buy1, int n1, @javax.annotation.Nullable String buy2, int n2, String sell, int ns, int maxUses) {
            return trade(level, (IMerchant merchant, MerchantRecipeList list, Random random) -> {
                ItemStack a = com.electrifiedded.archaiclib.modern.world.ModernItems.stack(buy1, n1);
                ItemStack b = buy2 == null ? ItemStack.EMPTY : com.electrifiedded.archaiclib.modern.world.ModernItems.stack(buy2, n2);
                ItemStack c = com.electrifiedded.archaiclib.modern.world.ModernItems.stack(sell, ns);
                if (a.isEmpty() || c.isEmpty()) return;
                list.add(new MerchantRecipe(a, b, c, 0, maxUses));
            });
        }

        public Builder trade(int level, EntityVillager.ITradeList t) {
            levels.add(new int[]{level});
            trades.add(t);
            return this;
        }

        /** Registers on the profession registry event (call in preInit or earlier). */
        public Builder register() {
            ALL.add(this);
            MinecraftForge.EVENT_BUS.register(this);
            return this;
        }

        @SubscribeEvent
        public void onRegister(RegistryEvent.Register<VillagerRegistry.VillagerProfession> e) {
            profession = new VillagerRegistry.VillagerProfession(modid + ":" + name,
                    skin(modid, name, false).toString(), skin(modid, name, true).toString());
            e.getRegistry().register(profession);
            career = new VillagerRegistry.VillagerCareer(profession, name);
            int max = 1;
            for (int[] l : levels) max = Math.max(max, l[0]);
            for (int lvl = 1; lvl <= max; lvl++) {
                List<EntityVillager.ITradeList> at = new ArrayList<>();
                for (int i = 0; i < trades.size(); i++) if (levels.get(i)[0] == lvl) at.add(trades.get(i));
                // 1.12 unlocks one level per career step; an empty level would stall the villager
                if (at.isEmpty()) continue;
                career.addTrade(lvl, at.toArray(new EntityVillager.ITradeList[0]));
            }
        }
    }
}
