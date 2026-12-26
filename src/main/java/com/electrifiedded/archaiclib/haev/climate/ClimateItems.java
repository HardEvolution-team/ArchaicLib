package com.electrifiedded.archaiclib.haev.climate;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import com.electrifiedded.archaiclib.haev.api.climate.HeatSources;
import com.electrifiedded.archaiclib.haev.api.climate.RoomScanner;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.translation.I18n;
import net.minecraft.world.World;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Climate items: thermometer (exact numbers on the HUD while carried; right-click reads the air),
 * hot-water bottle (warms the body for a while), cooling drink (cools it), and the debugger (air,
 * sources, room boundary at a clicked block). Items are content and always registered — inert while
 * the system is off.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID)
public final class ClimateItems {

    public static Item thermometer, hotWaterBottle, coolDrink, debugger;

    private ClimateItems() {}

    @SubscribeEvent
    public static void onRegisterItems(RegistryEvent.Register<Item> e) {
        thermometer = reg(e, new Thermometer(), "climate_thermometer");
        hotWaterBottle = reg(e, new HeatItem(+120, 20 * 600, false), "hot_water_bottle");
        coolDrink = reg(e, new HeatItem(-150, 20 * 180, true), "cooling_drink");
        debugger = reg(e, new Debugger(), "climate_debugger");
    }

    private static Item reg(RegistryEvent.Register<Item> e, Item item, String id) {
        item.setRegistryName(Tags.MOD_ID, id).setTranslationKey(Tags.MOD_ID + "." + id)
                .setCreativeTab(com.electrifiedded.archaiclib.haev.HaevTab.TAB);
        e.getRegistry().register(item);
        return item;
    }

    @SideOnly(Side.CLIENT)
    @SubscribeEvent
    public static void onRegisterModels(ModelRegistryEvent e) {
        for (Item i : new Item[]{thermometer, hotWaterBottle, coolDrink, debugger}) {
            ModelLoader.setCustomModelResourceLocation(i, 0, new ModelResourceLocation(i.getRegistryName(), "inventory"));
        }
    }

    /** Whether the player carries a thermometer anywhere in the inventory. */
    public static boolean hasThermometer(EntityPlayer p) {
        for (ItemStack s : p.inventory.mainInventory) if (s.getItem() == thermometer) return true;
        return p.inventory.offHandInventory.get(0).getItem() == thermometer;
    }

    static String c(double v) { return String.format(Locale.ROOT, "%.1f°C", v); }

    static final class Thermometer extends Item {
        Thermometer() { setMaxStackSize(1); }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            if (!w.isRemote && ClimateSystem.isActive()) {
                ClimateService.Sample s = ClimateService.INSTANCE.sample(w, p.getPosition());
                p.sendStatusMessage(new TextComponentTranslation("archaiclib.climate.thermometer",
                        c(s.air()), Math.round(s.humidity() * 100), String.format(Locale.ROOT, "%.1f", s.windMs())), true);
            }
            return new ActionResult<>(EnumActionResult.SUCCESS, p.getHeldItem(hand));
        }
    }

    /** Consumable that adds {@code watts} to the body for {@code ticks}. */
    static final class HeatItem extends Item {
        final double watts;
        final int ticks;
        final boolean drink;

        HeatItem(double watts, int ticks, boolean drink) {
            this.watts = watts; this.ticks = ticks; this.drink = drink;
            setMaxStackSize(drink ? 16 : 1);
        }

        @Override public int getMaxItemUseDuration(ItemStack s) { return 32; }

        @Override public EnumAction getItemUseAction(ItemStack s) { return drink ? EnumAction.DRINK : EnumAction.BOW; }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            p.setActiveHand(hand);
            return new ActionResult<>(EnumActionResult.SUCCESS, p.getHeldItem(hand));
        }

        @Override
        public ItemStack onItemUseFinish(ItemStack s, World w, EntityLivingBase e) {
            if (!w.isRemote && e instanceof EntityPlayer p && ClimateSystem.isActive()) {
                BodyHandler.INSTANCE.addItemHeat(p, watts, ticks);
                if (!p.capabilities.isCreativeMode) {
                    s.shrink(1);
                    // A used bottle is empty either way.
                    ItemStack empty = new ItemStack(Items.GLASS_BOTTLE);
                    if (s.isEmpty()) return empty;
                    if (!p.inventory.addItemStackToInventory(empty)) p.dropItem(empty, false);
                }
            }
            return s;
        }

        @SideOnly(Side.CLIENT)
        @Override
        public void addInformation(ItemStack s, @Nullable World w, List<String> tip, ITooltipFlag f) {
            tip.add(I18n.translateToLocalFormatted("archaiclib.climate.heat_item", (int) watts, ticks / 20));
        }
    }

    static final class Debugger extends Item {
        Debugger() { setMaxStackSize(1); }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side,
                                          float hx, float hy, float hz) {
            if (w.isRemote) return EnumActionResult.SUCCESS;
            BlockPos at = pos.offset(side);
            if (!ClimateSystem.isActive()) {
                p.sendMessage(new TextComponentString("Climate system is disabled"));
                return EnumActionResult.SUCCESS;
            }
            ClimateService.Sample s = ClimateService.INSTANCE.compute(w, at, w.getTotalWorldTime());
            ClimateService.Sample live = ClimateService.INSTANCE.sample(w, at);
            p.sendMessage(new TextComponentString(String.format(Locale.ROOT,
                    "§e[%d %d %d]§r base %s, +sources %s, live %s (room=%s), wind %.1f m/s, RH %d%%, sky %d, solar %.0f W/m²",
                    at.getX(), at.getY(), at.getZ(), c(s.baseAir()), c(s.air()), c(live.air()), live.inRoom(),
                    s.windMs(), Math.round(s.humidity() * 100), s.skyLight(), s.solarWm2())));
            for (HeatSources.Located l : s.sources()) {
                p.sendMessage(new TextComponentString(String.format(Locale.ROOT, "  source %s at %.1f m",
                        c(l.spec().temperatureC()), l.distanceM())));
            }
            RoomScanner.Result r = RoomTracker.INSTANCE.roomAt(w, at);
            if (r == null) {
                RoomScanner.Snapshot snap = RoomTracker.snapshot(w, at, ClimateConfig.rooms.scanRadius);
                RoomScanner.Result probe = RoomScanner.scan(snap, at.getX(), at.getY(), at.getZ(),
                        ClimateConfig.rooms.maxVolume, ClimateConfig.rooms.openingConductance,
                        ClimateConfig.rooms.wallSkinCapacity, 0);
                p.sendMessage(new TextComponentString("  not a tracked room: " + probe.reason()
                        + (probe.enclosed() ? " (volume " + probe.volume() + ", tracked soon)" : "")));
            } else {
                var t = r.thermal();
                p.sendMessage(new TextComponentString(String.format(Locale.ROOT,
                        "  room: %d m³, %d walls, %d openings, UA %.0f W/K, C %.1f MJ/K, heat %.0f W, τ %.0f min game, T∞ %s",
                        t.volume(), t.wallFaces(), t.openFaces(), t.ua(), t.capacity() / 1e6, t.sourceWatts(),
                        t.tau() / 60, c(t.equilibrium(s.baseAir())))));
            }
            return EnumActionResult.SUCCESS;
        }
    }
}
