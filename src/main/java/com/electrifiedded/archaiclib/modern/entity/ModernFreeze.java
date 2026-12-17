package com.electrifiedded.archaiclib.modern.entity;

import com.electrifiedded.archaiclib.modern.data.PlayerVars;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.DamageSource;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.UUID;

/**
 * 1.17 freezing (Entity.setTicksFrozen / powder snow) for 1.12: frozen ticks live in the entity's Forge data, thaw by
 * 2 a tick, slow the entity in proportion (up to -0.05 speed like vanilla), and once fully frozen (140) deal 1 freeze
 * damage every 40 ticks. Players' value is mirrored into {@link PlayerVars} ("archaiclib"/"frozen") for the client
 * frost overlay ({@code ModernOverlays.frost()}).
 */
public final class ModernFreeze {
    public static final int FULL = 140;
    static final String TAG = "archaiclib_frozen";
    static final UUID SLOW = UUID.fromString("1eaf83ff-7207-4596-b37a-d7a07b3ec4ce");
    public static final DamageSource FREEZE = new DamageSource("freeze").setDamageBypassesArmor();
    private static boolean hooked;

    private ModernFreeze() {}

    public static int get(Entity e) { return e.getEntityData().getInteger(TAG); }

    public static void set(Entity e, int ticks) {
        hook();
        e.getEntityData().setInteger(TAG, Math.max(0, ticks));
    }

    /** Entity.isFullyFrozen */
    public static boolean full(Entity e) { return get(e) >= FULL; }

    private static synchronized void hook() {
        if (hooked) return;
        hooked = true;
        MinecraftForge.EVENT_BUS.register(new ModernFreeze.Hook());
    }

    public static final class Hook {
        @SubscribeEvent
        public void tick(LivingEvent.LivingUpdateEvent ev) {
            EntityLivingBase e = ev.getEntityLiving();
            if (e.world.isRemote) return;
            int t = get(e);
            IAttributeInstance speed = e.getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED);
            if (speed != null && speed.getModifier(SLOW) != null) speed.removeModifier(SLOW);
            if (t <= 0) {
                if (e instanceof EntityPlayer && e.getEntityData().hasKey(TAG)) {
                    e.getEntityData().removeTag(TAG);
                    PlayerVars.of((EntityPlayer) e, "archaiclib").set("frozen", 0);
                }
                return;
            }
            float frac = Math.min(1f, t / (float) FULL);
            if (speed != null) speed.applyModifier(new AttributeModifier(SLOW, "Powder snow slow", -0.05 * frac, 0).setSaved(false));
            if (t >= FULL && e.ticksExisted % 40 == 0) e.attackEntityFrom(FREEZE, 1f);
            e.getEntityData().setInteger(TAG, t - 2);
            if (e instanceof EntityPlayer) PlayerVars.of((EntityPlayer) e, "archaiclib").set("frozen", frac);
        }
    }
}
