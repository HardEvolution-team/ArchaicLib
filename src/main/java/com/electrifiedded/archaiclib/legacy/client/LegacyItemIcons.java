package com.electrifiedded.archaiclib.legacy.client;

import com.electrifiedded.archaiclib.v1710.api.client.IIcon;
import com.electrifiedded.archaiclib.v1710.api.client.IIconRegister;
import com.electrifiedded.archaiclib.v1710.api.item.ArchaicItem;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Generated item models from unchanged 1.7.10 item icon code.
 * <p>For every item of a mod, {@link #bakeAll(String)} calls the item's own 1.7 {@code registerIcons(IIconRegister)}
 * (any visibility, found reflectively) with a <i>recording</i> register, then asks
 * {@code getIconFromDamage(meta)} / {@code getIconFromDamageForRenderPass(meta, pass)} /
 * {@code getIcon(ItemStack, pass)} for every sub-item meta and registers the answer as the item model
 * ({@link ArchaicItem#registerMetaTexture} / {@link ArchaicItem#registerMetaTextureLayers}).
 * <p>Items without their own {@code registerIcons} use the 1.7 default: the texture name given to
 * {@link #bakeAll(String, Map)} ({@code Item.setTextureName}), else the lowercased registry path.
 * <p>Use-time icons (1.7 bows: {@code getIcon(stack, pass, player, usingItem, useRemaining)}) are sampled tick by tick
 * into model frames that switch while the item is in use. Not covered: icons that depend on NBT.
 * Call from the client proxy in preInit, after the items are registered.
 */
@SideOnly(Side.CLIENT)
public final class LegacyItemIcons {

    private static final Map<Item, String> TEXTURE_NAMES = new LinkedHashMap<>();

    private LegacyItemIcons() {}



    /** The recorded icon: just the texture name the 1.7 code registered. */
    public record RecordedIcon(String name) implements IIcon {
        public int getIconWidth() { return 16; }
        public int getIconHeight() { return 16; }
        public float getMinU() { return 0; }
        public float getMaxU() { return 1; }
        public float getInterpolatedU(double u) { return (float) (u / 16.0); }
        public float getMinV() { return 0; }
        public float getMaxV() { return 1; }
        public float getInterpolatedV(double v) { return (float) (v / 16.0); }
        public String getIconName() { return name; }
    }

    /** @param textureNames the 1.7 {@code setTextureName} values collected by the port (common side), may be empty */
    public static void bakeAll(String modid, Map<Item, String> textureNames) {
        TEXTURE_NAMES.putAll(textureNames);
        bakeAll(modid);
    }

    public static void bakeAll(String modid) {
        for (Item item : ForgeRegistries.ITEMS) {
            if (item.getRegistryName() == null || !modid.equals(item.getRegistryName().getNamespace())) continue;
            if (item instanceof ItemBlock) continue;
            // a full 1.7 IItemRenderer (registered before bakeAll) replaces the icon everywhere: builtin model instead
            if (com.electrifiedded.archaiclib.v1710.api.client.ArchaicMinecraftForgeClient.getRenderer(item) != null
                    && !com.electrifiedded.archaiclib.v1710.api.client.ArchaicMinecraftForgeClient.isHeldOnly(item)) continue;
            try {
                bake(item);
            } catch (Throwable t) {
                com.electrifiedded.archaiclib.ExampleMod.LOGGER.warn("LegacyItemIcons: cannot bake icons of {}: {}", item.getRegistryName(), t.toString());
            }
        }
    }

    private static final List<Item> COLORED = new ArrayList<>();
    private static final Map<Item, Map<Integer, String>> BAKED = new java.util.HashMap<>();

    /**
     * 1.7 {@code item.getIconFromDamage(meta)} for ported renderers: the atlas icon of the texture baked for that meta
     * (first layer), or the missing sprite. Items share the block atlas in 1.12 (bind TextureMap.LOCATION_BLOCKS_TEXTURE).
     */
    public static IIcon icon(Item item, int meta) {
        Map<Integer, String> m = BAKED.get(item);
        String name = m == null ? null : m.getOrDefault(meta, m.get(0));
        net.minecraft.client.renderer.texture.TextureMap map = net.minecraft.client.Minecraft.getMinecraft().getTextureMapBlocks();
        if (name == null) return new com.electrifiedded.archaiclib.v1710.client.ArchaicIcon(map.getMissingSprite());
        net.minecraft.util.ResourceLocation rl = new net.minecraft.util.ResourceLocation(name);
        return new com.electrifiedded.archaiclib.v1710.client.ArchaicIcon(map.getAtlasSprite(rl.getNamespace() + ":items/" + rl.getPath()));
    }

    private static void record(Item item, int meta, String name) {
        BAKED.computeIfAbsent(item, k -> new java.util.HashMap<>()).put(meta, name);
    }
    private static boolean colorHook;

    public static void bake(Item item) throws Exception {
        if (find(item.getClass(), "getColorFromItemStack", ItemStack.class, int.class) != null) {
            COLORED.add(item);
            if (!colorHook) {
                colorHook = true;
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(LegacyItemIcons.class);
            }
        }
        IIconRegister reg = name -> new RecordedIcon(normalize(name));
        Method register = find(item.getClass(), "registerIcons", IIconRegister.class);
        if (register != null) {
            register.setAccessible(true);
            register.invoke(item, reg);
        }
        String fallback = TEXTURE_NAMES.containsKey(item) ? normalize(TEXTURE_NAMES.get(item))
                : item.getRegistryName().getNamespace() + ":" + item.getRegistryName().getPath();
        IIcon field = iconField(item);
        IIcon base = field != null ? field : new RecordedIcon(fallback);

        Method byDamage = find(item.getClass(), "getIconFromDamage", int.class);
        Method multi = find(item.getClass(), "requiresMultipleRenderPasses");
        Method byPass = find(item.getClass(), "getIconFromDamageForRenderPass", int.class, int.class);
        Method stackPass = find(item.getClass(), "getIcon", ItemStack.class, int.class);
        Method passes = find(item.getClass(), "getRenderPasses", int.class);
        boolean multiPass = multi != null && Boolean.TRUE.equals(call(multi, item));

        for (int meta : metas(item)) {
            if (multiPass && (byPass != null || stackPass != null)) {
                int n = passes != null ? ((Number) call(passes, item, meta)).intValue() : 2;
                List<String> layers = new ArrayList<>();
                for (int pass = 0; pass < n; pass++) {
                    IIcon ic = byPass != null ? (IIcon) call(byPass, item, meta, pass)
                            : (IIcon) call(stackPass, item, new ItemStack(item, 1, meta), pass);
                    if (ic == null) ic = base;
                    layers.add(ic.getIconName());
                }
                ArchaicItem.registerMetaTextureLayers(item, meta, layers.toArray(new String[0]));
                record(item, meta, layers.get(0));
            } else {
                IIcon ic = null;
                if (byDamage != null) ic = (IIcon) call(byDamage, item, meta);
                else if (stackPass != null) ic = (IIcon) call(stackPass, item, new ItemStack(item, 1, meta), 0);
                if (ic == null) ic = base;
                ArchaicItem.registerMetaTexture(item, meta, ic.getIconName());
                record(item, meta, ic.getIconName());
                bakeUseFrames(item, meta, ic.getIconName());
            }
        }
    }

    /** Longest use time sampled for use-time icons (ticks); 1.7 bows switch frames well before this. */
    private static final int MAX_SAMPLED_TICKS = 100;

    /**
     * 1.7 {@code getIcon(stack, pass, player, usingItem, useRemaining)} (bow pull icons) -> use-time model frames.
     * Plain 1.7 ItemBow subclasses without their own getIcon that kept the vanilla icon get the vanilla 1.7 pull frames.
     */
    private static void bakeUseFrames(Item item, int meta, String baseName) {
        List<ArchaicItem.UseFrame> frames = new ArrayList<>();
        Method use = find(item.getClass(), "getIcon", ItemStack.class, int.class,
                net.minecraft.entity.player.EntityPlayer.class, ItemStack.class, int.class);
        if (use != null) {
            ItemStack stack = new ItemStack(item, 1, meta);
            int max = stack.getMaxItemUseDuration();
            if (max <= 0) return;
            String prev = baseName;
            for (int t = 0; t <= Math.min(MAX_SAMPLED_TICKS, max); t++) {
                Object r = call(use, item, stack, 0, null, stack, max - t);
                String name = r instanceof IIcon i && i.getIconName() != null ? i.getIconName() : baseName;
                if (!name.equals(prev)) {
                    frames.add(new ArchaicItem.UseFrame(t, ArchaicItem.itemTexture(item, name)));
                    prev = name;
                }
            }
        } else if (item instanceof net.minecraft.item.ItemBow && "minecraft:bow_standby".equals(baseName)) {
            // 1.7 ItemBow.getIcon: >0 pulling_0, >13 pulling_1, >17 pulling_2
            frames.add(new ArchaicItem.UseFrame(1, new net.minecraft.util.ResourceLocation("minecraft", "items/bow_pulling_0")));
            frames.add(new ArchaicItem.UseFrame(14, new net.minecraft.util.ResourceLocation("minecraft", "items/bow_pulling_1")));
            frames.add(new ArchaicItem.UseFrame(18, new net.minecraft.util.ResourceLocation("minecraft", "items/bow_pulling_2")));
        }
        if (!frames.isEmpty()) ArchaicItem.registerUseFrames(item, meta, frames);
    }

    /** 1.7 {@code getColorFromItemStack(stack, pass)} -> IItemColor (tint index = render pass). */
    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
    public static void onItemColors(net.minecraftforge.client.event.ColorHandlerEvent.Item event) {
        for (Item item : COLORED) {
            Method m = find(item.getClass(), "getColorFromItemStack", ItemStack.class, int.class);
            event.getItemColors().registerItemColorHandler((stack, tint) -> {
                Object c = call(m, stack.getItem(), stack, Math.max(0, tint));
                return c instanceof Integer i ? i : 0xFFFFFF;
            }, item);
        }
    }

    private static Set<Integer> metas(Item item) {
        Set<Integer> metas = new LinkedHashSet<>();
        if (item.getHasSubtypes()) {
            NonNullList<ItemStack> list = NonNullList.create();
            for (CreativeTabs tab : item.getCreativeTabs()) {
                if (tab != null) item.getSubItems(tab, list);
            }
            for (ItemStack s : list) if (s.getItem() == item) metas.add(s.getMetadata());
        }
        if (metas.isEmpty()) metas.add(0);
        return metas;
    }

    /** 1.7 icon names: "modid:Name" or "name" (= minecraft); 1.12 resource paths must be lower case. */
    private static String normalize(String name) {
        String n = name.indexOf(':') < 0 ? "minecraft:" + name : name;
        return n.toLowerCase(java.util.Locale.ROOT);
    }

    /** Most-derived non-null {@code itemIcon} field (ported classes often re-declare it). */
    private static IIcon iconField(Item item) throws IllegalAccessException {
        for (Class<?> c = item.getClass(); c != null && c != Item.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getName().equals("itemIcon") && IIcon.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Object v = f.get(item);
                    if (v != null) return (IIcon) v;
                }
            }
        }
        return null;
    }

    private static Method find(Class<?> c, String name, Class<?>... params) {
        for (; c != null && c != Item.class && c != Object.class; c = c.getSuperclass()) {
            try {
                return c.getDeclaredMethod(name, params);
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static Object call(Method m, Object target, Object... args) {
        try {
            m.setAccessible(true);
            return m.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }
}
