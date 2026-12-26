/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;

/** A tile right above an {@link ItemLine} that takes items off it (funnel). */
public interface ILineTaker {
    /** @param moving direction of the items on the line */
    boolean takesFromLine(EnumFacing moving);
    /** it stands in the way: items that it does not take wait before it */
    boolean stopsLine(EnumFacing moving);
    /** place on the block where it takes them, 0 = where they come in, .5 = middle */
    default float takesAt() { return .5f; }
    /** Server side; does not change {@code s}. @return what is left */
    ItemStack takeFromLine(ItemStack s, EnumFacing moving);
}
