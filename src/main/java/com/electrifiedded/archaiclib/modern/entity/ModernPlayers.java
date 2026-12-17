package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ResourceLocation;

/** Player checks / actions MCreator generates as anonymous-class soup. */
public final class ModernPlayers {
    private ModernPlayers() {}

    public static boolean isCreative(Entity e) { return e instanceof EntityPlayer && ((EntityPlayer) e).capabilities.isCreativeMode; }

    public static boolean isSpectator(Entity e) { return e instanceof EntityPlayer && ((EntityPlayer) e).isSpectator(); }

    /** GameType SURVIVAL or ADVENTURE */
    public static boolean isSurvivalLike(Entity e) { return e instanceof EntityPlayer && !isCreative(e) && !isSpectator(e); }

    /** "/stopsound player [category] [sound]"; null = all */
    public static void stopSound(Entity e, String category, String sound) {
        if (!(e instanceof EntityPlayerMP)) return;
        net.minecraft.network.PacketBuffer buf = new net.minecraft.network.PacketBuffer(io.netty.buffer.Unpooled.buffer());
        buf.writeString(category == null ? "" : category);
        buf.writeString(sound == null ? "" : sound);
        ((EntityPlayerMP) e).connection.sendPacket(new net.minecraft.network.play.server.SPacketCustomPayload("MC|StopSound", buf));
    }

    /** award every remaining criterion (MCreator "award advancement") */
    public static void grantAdvancement(Entity e, ResourceLocation id) {
        if (!(e instanceof EntityPlayerMP)) return;
        EntityPlayerMP p = (EntityPlayerMP) e;
        if (p.getServer() == null) return;
        Advancement adv = p.getServer().getAdvancementManager().getAdvancement(id);
        if (adv == null) return;
        AdvancementProgress pr = p.getAdvancements().getProgress(adv);
        if (pr.isDone()) return;
        for (String c : pr.getRemaningCriteria()) p.getAdvancements().grantCriterion(adv, c);
    }
}
