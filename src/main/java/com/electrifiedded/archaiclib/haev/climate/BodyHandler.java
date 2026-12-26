package com.electrifiedded.archaiclib.haev.climate;

import com.electrifiedded.archaiclib.haev.api.climate.BodyModel;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import com.electrifiedded.archaiclib.haev.api.climate.HeatSources;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.MobEffects;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumDifficulty;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-side body temperature: every {@code body.updateTicks} the two-node {@link BodyModel} is
 * advanced in REAL seconds from the ambient {@link ClimateService} sample, worn armor and activity,
 * then symptoms, hunger and damage follow the core stage.
 *
 * <p>State lives in the player's own entity NBT ({@link #TAG}), not in a capability, so it survives
 * the system being switched off (an unattached capability would be dropped on save).
 */
public final class BodyHandler {

    public static final BodyHandler INSTANCE = new BodyHandler();
    public static final String TAG = "haevutilapi_body";

    public static final DamageSource HYPOTHERMIA =
            new DamageSource("archaiclib.hypothermia").setDamageBypassesArmor().setDamageIsAbsolute();
    public static final DamageSource HEATSTROKE =
            new DamageSource("archaiclib.heatstroke").setDamageBypassesArmor().setDamageIsAbsolute();

    /** Live per-player data (the NBT is the persistent copy). */
    public static final class Entry {
        public final BodyModel.State state;
        public BodyModel.Flows flows;
        public BodyModel.Stage stage = BodyModel.Stage.NORMAL;
        public double airC, feltC;
        double lastX, lastY, lastZ;
        boolean hasLast;
        /** Item effects: extra watts into the body (grelka +, cool drink −) until a tick. */
        public double itemWatts;
        public long itemUntil;

        Entry(BodyModel.State s) { this.state = s; }
    }

    private final Map<UUID, Entry> entries = new HashMap<>();

    private BodyHandler() {}

    public Entry entry(EntityPlayer p) {
        return entries.computeIfAbsent(p.getUniqueID(), u -> new Entry(load(p)));
    }

    private static BodyModel.State load(EntityPlayer p) {
        NBTTagCompound d = p.getEntityData();
        if (!d.hasKey(TAG)) return new BodyModel.State();
        NBTTagCompound t = d.getCompoundTag(TAG);
        return new BodyModel.State(t.getDouble("core"), t.getDouble("skin"), t.getDouble("wet"));
    }

    private static void save(EntityPlayer p, BodyModel.State s) {
        NBTTagCompound t = new NBTTagCompound();
        t.setDouble("core", s.coreC);
        t.setDouble("skin", s.skinC);
        t.setDouble("wet", s.wetness);
        p.getEntityData().setTag(TAG, t);
    }

    /** Debug: set core temperature (skin follows). */
    public void setCore(EntityPlayer p, double coreC) {
        Entry e = entry(p);
        e.state.coreC = coreC;
        e.state.skinC = Math.min(e.state.skinC, coreC);
        save(p, e.state);
    }

    /** Add an item heat effect (W) for {@code ticks}. */
    public void addItemHeat(EntityPlayer p, double watts, int ticks) {
        Entry e = entry(p);
        long now = p.world.getTotalWorldTime();
        if (now > e.itemUntil) e.itemWatts = 0;
        e.itemWatts += watts;
        e.itemUntil = Math.max(e.itemUntil, now + ticks);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent ev) {
        if (ev.phase != TickEvent.Phase.END || ev.player.world.isRemote) return;
        if (!ClimateConfig.modules.body) return;
        EntityPlayer p = ev.player;
        int n = ClimateConfig.body.updateTicks;
        if (p.ticksExisted % n != 0) return;
        if (p.isSpectator() || p.isCreative() || p.isDead) return;
        Entry e = entry(p);
        double dt = n / 20.0 * ClimateConfig.time.bodyTimeScale;
        update(p, e, dt, n);
        save(p, e.state);
        if (p instanceof EntityPlayerMP mp) ClimateNetwork.sendBody(mp, e);
    }

    private void update(EntityPlayer p, Entry e, double dt, int ticks) {
        ClimateConfig.Body cfg = ClimateConfig.body;
        BlockPos pos = new BlockPos(p.posX, p.posY + 0.2, p.posZ);
        ClimateService.Sample s = ClimateService.INSTANCE.sample(p.world, pos);

        // Activity from motion since the last update.
        double moved = 0;
        if (e.hasLast) {
            double dx = p.posX - e.lastX, dz = p.posZ - e.lastZ;
            moved = Math.sqrt(dx * dx + dz * dz) / (ticks / 20.0);
        }
        e.lastX = p.posX; e.lastY = p.posY; e.lastZ = p.posZ; e.hasLast = true;
        double act = 0;
        if (p.isInWater() && moved > 0.3) act += cfg.swimMetabolism;
        else if (p.isSprinting() && moved > 3) act += cfg.sprintMetabolism;
        else if (moved > 0.5) act += cfg.walkMetabolism * Math.min(1.5, moved / 4.3);
        if (p.isSwingInProgress) act += cfg.workMetabolism;
        long now = p.world.getTotalWorldTime();
        if (now <= e.itemUntil) act += e.itemWatts; else e.itemWatts = 0;

        BodyModel.Clothing cloth = clothing(p, s.air());
        boolean submerged = p.isInWater();
        boolean rain = s.raining() && p.world.isRainingAt(pos.up());
        double radiant = HeatSources.radiantFlux(e.state.skinC, s.sources());
        BodyModel.Environment env = new BodyModel.Environment(s.air(), s.windMs(), s.humidity(),
                submerged, rain, radiant, s.solarWm2(), act);
        e.flows = BodyModel.step(e.state, env, cloth, cfg, dt, cfg.substeps);
        e.stage = BodyModel.stageOf(e.state.coreC, cfg);
        e.airC = s.air();
        e.feltC = com.electrifiedded.archaiclib.haev.api.climate.Atmosphere.feelsLike(s.air(),
                s.windMs() * cloth.windFactor(), s.humidity());

        // Hunger: shivering and sweating burn food.
        p.addExhaustion((float) ((e.flows.shiverFraction() * cfg.shiverExhaustion
                + e.flows.sweatFraction() * cfg.sweatExhaustion) * dt));
        symptoms(p, e, ticks);
    }

    /** Worn armor as clothing: weighted clo, wind and solar factors; metal bridges heat in the cold. */
    static BodyModel.Clothing clothing(EntityPlayer p, double airC) {
        double clo = ClimateConfig.body.baseClothingClo;
        if (!ClimateConfig.modules.armorInsulation) return new BodyModel.Clothing(clo, 1, 1);
        double[] w = ClimateConfig.armor.slotWeights;
        EntityEquipmentSlot[] slots = {EntityEquipmentSlot.HEAD, EntityEquipmentSlot.CHEST,
                EntityEquipmentSlot.LEGS, EntityEquipmentSlot.FEET};
        double wind = 0, solar = 0, wsum = 0;
        ClimateTables tables = ClimateTables.get();
        for (int i = 0; i < 4; i++) {
            double weight = i < w.length ? w[i] : 1;
            wsum += weight;
            ItemStack st = p.getItemStackFromSlot(slots[i]);
            double pw = 1, ps = 1;
            if (!st.isEmpty()) {
                double[] a;
                if (st.getItem() instanceof ItemArmor arm) a = tables.armor(arm);
                else if (st.getItem() instanceof IClothing c) a = new double[]{c.clo(), c.windFactor(), 1, 0};
                else a = null;
                if (a != null) {
                    double c = a[0];
                    if (a[3] > 0 && airC < 5) c *= 1 - ClimateConfig.armor.conductiveColdLoss;
                    clo += c * weight;
                    pw = a[1];
                    ps = a[2];
                }
            }
            wind += pw * weight;
            solar += ps * weight;
        }
        return new BodyModel.Clothing(clo, wind / wsum, solar / wsum);
    }

    private static void symptoms(EntityPlayer p, Entry e, int ticks) {
        ClimateConfig.Body cfg = ClimateConfig.body;
        int dur = ticks + 60;
        switch (e.stage) {
            case MILD_HYPOTHERMIA -> effect(p, MobEffects.SLOWNESS, dur, 0);
            case MODERATE_HYPOTHERMIA -> {
                effect(p, MobEffects.SLOWNESS, dur, 1);
                effect(p, MobEffects.MINING_FATIGUE, dur, 0);
                effect(p, MobEffects.WEAKNESS, dur, 0);
            }
            case SEVERE_HYPOTHERMIA, LETHAL_COLD -> {
                effect(p, MobEffects.SLOWNESS, dur, 2);
                effect(p, MobEffects.MINING_FATIGUE, dur, 1);
                effect(p, MobEffects.WEAKNESS, dur, 1);
                effect(p, MobEffects.NAUSEA, dur + 100, 0);
            }
            case HEAT_EXHAUSTION -> {
                effect(p, MobEffects.WEAKNESS, dur, 0);
                effect(p, MobEffects.HUNGER, dur, 0);
                effect(p, MobEffects.SLOWNESS, dur, 0);
            }
            case HEAT_STROKE, LETHAL_HEAT -> {
                effect(p, MobEffects.WEAKNESS, dur, 1);
                effect(p, MobEffects.SLOWNESS, dur, 1);
                effect(p, MobEffects.NAUSEA, dur + 100, 0);
            }
            default -> {}
        }
        if (!canHurt(p)) return;
        float dmg = switch (e.stage) {
            case SEVERE_HYPOTHERMIA, HEAT_STROKE -> 1f;
            case LETHAL_COLD, LETHAL_HEAT -> 4f;
            default -> 0f;
        };
        if (dmg > 0) p.attackEntityFrom(e.stage.cold() ? HYPOTHERMIA : HEATSTROKE, dmg);
        else if (e.state.skinC < cfg.frostbiteSkinBelow) p.attackEntityFrom(HYPOTHERMIA, 1f);
        else if (e.state.skinC > cfg.burnSkinAbove) p.attackEntityFrom(HEATSTROKE, 1f);
    }

    private static boolean canHurt(EntityPlayer p) {
        if (p.capabilities.disableDamage) return false;
        return p.world.getDifficulty() != EnumDifficulty.PEACEFUL || ClimateConfig.modules.damageOnPeaceful;
    }

    private static void effect(EntityPlayer p, Potion potion, int duration, int amp) {
        PotionEffect cur = p.getActivePotionEffect(potion);
        if (cur != null && cur.getAmplifier() > amp) return;
        p.addPotionEffect(new PotionEffect(potion, duration, amp, true, false));
    }

    @SubscribeEvent
    public void onClone(PlayerEvent.Clone ev) {
        entries.remove(ev.getOriginal().getUniqueID());
        if (ev.isWasDeath()) {
            ev.getEntityPlayer().getEntityData().removeTag(TAG); // a fresh body
        } else if (ev.getOriginal().getEntityData().hasKey(TAG)) {
            ev.getEntityPlayer().getEntityData().setTag(TAG, ev.getOriginal().getEntityData().getCompoundTag(TAG).copy());
        }
    }

    @SubscribeEvent
    public void onLogout(net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent ev) {
        Entry e = entries.remove(ev.player.getUniqueID());
        if (e != null) save(ev.player, e.state);
    }

    /** Forget live entries (system disabled / server stop); NBT keeps the data. */
    public void clear() { entries.clear(); }
}
