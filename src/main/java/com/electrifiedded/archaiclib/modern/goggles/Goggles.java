/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.goggles;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.relauncher.Side;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** What counts as goggles. A mod calls {@link #install} with the item drawn beside the text. */
public final class Goggles {
    private Goggles() {}
    private static final List<Predicate<EntityPlayer>> WORN = new ArrayList<>();
    public static ItemStack icon = ItemStack.EMPTY;
    private static boolean on;

    public static synchronized void install(ItemStack iconStack, Predicate<EntityPlayer> worn) {
        icon = iconStack;
        WORN.add(worn);
        if (on) return;
        on = true;
        if (FMLCommonHandler.instance().getSide() == Side.CLIENT) com.electrifiedded.archaiclib.modern.goggles.client.GoggleOverlay.install();
    }

    /** more ways to see the information: armour of another mod, a held item... */
    public static synchronized void alsoWorn(Predicate<EntityPlayer> worn) { WORN.add(worn); }

    public static boolean isWearing(EntityPlayer p) {
        for (Predicate<EntityPlayer> w : WORN) if (w.test(p)) return true;
        return false;
    }
}
