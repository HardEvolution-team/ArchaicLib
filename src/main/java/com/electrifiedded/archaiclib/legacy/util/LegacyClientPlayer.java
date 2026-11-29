package com.electrifiedded.archaiclib.legacy.util;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** The client player for ported 1.7 tooltip code ({@code addInformation(stack, player, list, advanced)}). Client only. */
@SideOnly(Side.CLIENT)
public final class LegacyClientPlayer {
    private LegacyClientPlayer() {}

    public static EntityPlayer get() {
        return net.minecraft.client.Minecraft.getMinecraft().player;
    }
}
