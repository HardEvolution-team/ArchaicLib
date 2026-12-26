package com.electrifiedded.archaiclib.modern.logistics;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.items.*;

/** A tile with an item handler that items may slide or fall onto from the side: depot, basin, belt. A chest is none. */
public interface ISideInput {
    /** @param moving direction in which the item moves */
    default boolean takesMoving(EnumFacing moving) { return true; }

    /** a funnel above may put items on it and take them off, see {@link ILineTaker} */
    default boolean carriesFunnel() { return false; }

    /** Takes an item from a belt; does not change {@code c}. @return what does not fit */
    default ItemStack slideIn(Carried c, EnumFacing moving, boolean simulate) {
        IItemHandler h = ((TileEntity) this).getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, moving.getOpposite());
        return h == null ? c.stack : ItemHandlerHelper.insertItemStacked(h, c.stack.copy(), simulate);
    }
}
