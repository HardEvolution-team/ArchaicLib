package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.init.MobEffects;
import net.minecraft.util.MovementInput;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.InputUpdateEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.function.ToIntFunction;

/**
 * A drunk player: the camera rolls, the steps wander, from a high level on the aim drifts.
 * The method is that of Create: Alconautics. Install once with what the mod knows about the player.
 */
public final class Tipsy {
    private final ToIntFunction<EntityPlayerSP> level;
    private final java.util.function.Predicate<EntityPlayerSP> hangover;
    private EntityPlayerSP seen;
    private double before;
    private float sway;

    private Tipsy(ToIntFunction<EntityPlayerSP> level, java.util.function.Predicate<EntityPlayerSP> hangover) { this.level = level; this.hangover = hangover; }

    /** @param level 0..10 */
    public static void install(ToIntFunction<EntityPlayerSP> level, java.util.function.Predicate<EntityPlayerSP> hangover) {
        MinecraftForge.EVENT_BUS.register(new Tipsy(level, hangover));
    }

    @SubscribeEvent
    public void camera(EntityViewRenderEvent.CameraSetup e) {
        EntityPlayerSP p = Minecraft.getMinecraft().player;
        if (p == null || p.isSpectator() || e.getEntity() != p) { seen = null; return; }
        double time = p.ticksExisted + e.getRenderPartialTicks();
        if (p != seen) { seen = p; before = time; sway = 0; }
        float target = Math.max(level.applyAsInt(p) / 10f, hangover.test(p) ? .16f : 0);
        if (p.isPotionActive(MobEffects.NAUSEA)) target *= .55f;
        double passed = MathHelper.clamp(time - before, 0, 1);
        before = time;
        sway += (target - sway) * (float) (1 - Math.exp(-passed * .12));
        if (sway < 1e-3f) return;
        e.setRoll(e.getRoll() + (float) (7 * drift(time) + 1.5 * Math.sin(time * .21)) * sway);
    }

    @SubscribeEvent
    public void stagger(InputUpdateEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP p = mc.player;
        if (p == null || e.getEntityPlayer() != p || mc.currentScreen != null || p.isSpectator() || p.isRiding() || !p.onGround
                || p.isInWater() || p.isOnLadder() || p.capabilities.isFlying || p.isElytraFlying()) return;
        MovementInput in = e.getMovementInput();
        int drunk = level.applyAsInt(p);
        float max = Math.max(hangover.test(p) ? 6 : 0, Math.max(0, drunk - 3) * 5);
        if (max == 0 || in.moveForward == 0 && in.moveStrafe == 0) return;
        float brace = in.sneak ? .25f : 1;
        float angle = (float) (max * brace * drift(p.ticksExisted) * Math.PI / 180);
        float f = in.moveForward, l = in.moveStrafe;
        // a sprint is not broken off
        if (f >= .8f) {
            double heading = Math.atan2(l, f), limit = Math.acos(.8f / Math.hypot(f, l)), most = Math.max(Math.abs(heading), limit - 1e-4);
            angle = (float) (MathHelper.clamp(heading + angle, -most, most) - heading);
        }
        float cos = MathHelper.cos(angle), sin = MathHelper.sin(angle);
        in.moveForward = f * cos - l * sin;
        in.moveStrafe = l * cos + f * sin;
        if (drunk >= 6 && mc.gameSettings.thirdPersonView == 0)
            p.turn((float) ((drift(p.ticksExisted) - drift(p.ticksExisted - 1)) * (drunk - 5) * brace / .15), 0);
    }

    private static double drift(double time) { return .78 * Math.sin(time * .117) + .22 * Math.sin(time * .239 + .7); }
}
