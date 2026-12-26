package com.electrifiedded.archaiclib.haev.ree;

import com.electrifiedded.archaiclib.haev.api.ree.arc.AirField;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.MobEffects;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Server owner of one {@link AirField} per dimension: steps it, and lets the ozone it holds act on
 * players. Discharges, flames and candles write into it; breakdown paths read it.
 */
public final class AirWorldEffects {

    public static final AirWorldEffects INSTANCE = new AirWorldEffects();

    public static final DamageSource OZONE = new DamageSource("archaiclib.ozone").setDamageBypassesArmor();

    /** Field update period, ticks. */
    private static final int PERIOD = 4;

    private final Map<Integer, AirField> fields = new HashMap<>();
    private int tick;

    private AirWorldEffects() {}

    /** The air of a (server) world. */
    public AirField field(World world) {
        return fields.computeIfAbsent(world.provider.getDimension(), d -> new AirField());
    }

    /** The air of a world if anything has happened in it yet (no allocation). */
    public AirField fieldIfPresent(World world) {
        return fields.get(world.provider.getDimension());
    }

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.world instanceof WorldServer ws)) return;
        AirField f = fields.get(ws.provider.getDimension());
        if (f == null || f.isEmpty()) return;
        long t = ws.getTotalWorldTime();
        if (t % PERIOD == 0) f.step(PERIOD / 20.0);
        if (t % 20 == 0) breathe(ws, f);
    }

    /**
     * Ozone on the lungs (IEC/OSHA-ish thresholds, compressed for play): ~1 ppm stings — nausea; from
     * ~5 ppm it does real harm and saps strength.
     */
    private static void breathe(WorldServer ws, AirField f) {
        for (EntityPlayer p : ws.playerEntities) {
            if (p.isCreative() || p.isSpectator()) continue;
            double ppm = f.ozoneAt(p.posX, p.posY + p.getEyeHeight(), p.posZ);
            if (ppm >= 1) p.addPotionEffect(new PotionEffect(MobEffects.NAUSEA, 120, 0, true, false));
            if (ppm >= 5) {
                p.addPotionEffect(new PotionEffect(MobEffects.WEAKNESS, 100, 0, true, false));
                p.attackEntityFrom(OZONE, (float) Math.min(4, ppm / 5));
            }
        }
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (!event.getWorld().isRemote) fields.remove(event.getWorld().provider.getDimension());
    }
}
