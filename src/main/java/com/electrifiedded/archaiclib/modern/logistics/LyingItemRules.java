/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import net.minecraft.init.Items;
import net.minecraft.item.*;

import java.util.*;

/** How items lie on a depot or belt. */
public final class LyingItemRules {
    private LyingItemRules() {}
    private static final Set<Item> UPRIGHT = new HashSet<>(Arrays.asList(Items.GLASS_BOTTLE, Items.CAKE, Items.BOWL, Items.MUSHROOM_STEW, Items.RABBIT_STEW, Items.BEETROOT_SOUP));

    /** these stand and face the camera */
    public static void upright(Item... i) { UPRIGHT.addAll(Arrays.asList(i)); }
    public static boolean isUpright(ItemStack s) { return s.getItem() instanceof ItemPotion || UPRIGHT.contains(s.getItem()); }
}
