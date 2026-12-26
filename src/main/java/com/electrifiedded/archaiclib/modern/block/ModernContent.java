package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemDoor;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Function;

/**
 * Registers a modern mod's blocks and items under their 1.20 ids: ItemBlocks (slab/door items for those families),
 * translation keys "modid.name" (tile.modid.name.name / item.modid.name.name in the converted lang), creative tab,
 * and on the client "modid:name#inventory" item models (the 1.20 models/item/name.json loads through
 * {@link ModernAssetFixer}, which this also installs for the domain).
 * <pre>
 * ModernContent C = new ModernContent("midnightlurker", tab);   // preInit, before the registry events
 * Block G = C.block("gloomstone", new ModernBlock(ModernSpec.stone().strength(4, 6)));
 * Item I = C.item("void_onyx", new Item());
 * </pre>
 */
public final class ModernContent {
    public final String modid;
    @Nullable public CreativeTabs tab;
    private final Map<String, Block> blocks = new LinkedHashMap<>();
    private final Map<String, Item> items = new LinkedHashMap<>();
    private final Set<Item> noModel = new HashSet<>();

    public ModernContent(String modid, @Nullable CreativeTabs tab) {
        this.modid = modid;
        this.tab = tab;
        ModernAssetFixer.install(modid);
        MinecraftForge.EVENT_BUS.register(this);
        if (FMLCommonHandler.instance().getSide() == Side.CLIENT) ModernContentClient.track(this);
    }

    /** block + its default item (ItemBlock, or the family's item for slabs/doors) */
    public <B extends Block> B block(String name, B b) { return block(name, b, ModernContent::defaultItem); }

    /** block without an item (wall variants, pots, fire...) */
    public <B extends Block> B blockOnly(String name, B b) { return block(name, b, null); }

    public <B extends Block> B block(String name, B b, @Nullable Function<Block, Item> itemFn) {
        b.setRegistryName(modid, name);
        b.setTranslationKey(modid + "." + name);
        if (tab != null && itemFn != null) b.setCreativeTab(tab);
        if (b instanceof ModernButton) ModernAssetFixer.keyMapper(b, ModernAssetFixer::buttonKeys);
        blocks.put(name, b);
        if (itemFn != null) {
            Item i = itemFn.apply(b);
            if (i != null) {
                item(name, i);
                if (b instanceof ModernDoor) ((ModernDoor) b).item(() -> i);
            }
        }
        return b;
    }

    public static Item defaultItem(Block b) {
        if (b instanceof ModernSlab) return new ModernSlabItem((ModernSlab) b);
        if (b instanceof ModernDoor) return new ItemDoor(b);
        return new ItemBlock(b);
    }

    public <I extends Item> I item(String name, I i) {
        if (i.getRegistryName() == null) i.setRegistryName(modid, name);
        i.setTranslationKey(modid + "." + name);
        if (tab != null) i.setCreativeTab(tab);
        items.put(name, i);
        return i;
    }

    /** item registered but its model is handled elsewhere (geo/TEISR) */
    public <I extends Item> I itemNoModel(String name, I i) { item(name, i); noModel.add(i); return i; }

    private final List<net.minecraft.util.SoundEvent> sounds = new ArrayList<>();
    /** a sound of the original's sounds.json */
    public net.minecraft.util.SoundEvent sound(String name) {
        net.minecraft.util.ResourceLocation id = new net.minecraft.util.ResourceLocation(modid, name);
        // asked for twice: the same one
        for (net.minecraft.util.SoundEvent o : sounds) if (id.equals(o.getRegistryName())) return o;
        net.minecraft.util.SoundEvent s = new net.minecraft.util.SoundEvent(id).setRegistryName(id);
        sounds.add(s);
        return s;
    }
    @SubscribeEvent
    public void onSounds(RegistryEvent.Register<net.minecraft.util.SoundEvent> e) { for (net.minecraft.util.SoundEvent s : sounds) e.getRegistry().register(s); }

    public Block block(String name) { return blocks.get(name); }
    public Item item(String name) { return items.get(name); }
    public Collection<Block> blocks() { return blocks.values(); }
    public Collection<Item> items() { return items.values(); }
    boolean hasModel(Item i) { return !noModel.contains(i); }

    @SubscribeEvent
    public void onBlocks(RegistryEvent.Register<Block> e) { for (Block b : blocks.values()) e.getRegistry().register(b); }

    @SubscribeEvent
    public void onItems(RegistryEvent.Register<Item> e) { for (Item i : items.values()) e.getRegistry().register(i); }
}
