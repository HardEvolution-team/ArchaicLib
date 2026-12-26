package com.electrifiedded.archaiclib.haev.api.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;

/**
 * Implement this on a {@code TileEntity} to give it a GUI with zero boilerplate: no bespoke
 * {@code Container}, no bespoke {@code GuiScreen}. Describe the layout once in
 * {@link #buildGui(GuiBuilder, InventoryPlayer, EntityPlayer)} and the framework constructs both
 * sides from it.
 *
 * <p>To open it, from the block's {@code onBlockActivated} (server side):
 * <pre>player.openGui(HaevModule.host(), 0, world, pos.getX(), pos.getY(), pos.getZ());</pre>
 * {@code CommonGuiHandler} detects {@code IGuiHost} and dispatches to the generic container/screen.
 */
public interface IGuiHost {

    /**
     * Declare the GUI. Called fresh on both sides each time the window opens.
     *
     * @param b        the builder to populate
     * @param playerInv the opening player's inventory (for player-inventory elements)
     * @param player    the opening player
     */
    void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player);

    /** Distance check for {@code Container#canInteractWith}. Default: 8-block radius. */
    default boolean isUsableBy(EntityPlayer player) {
        return true;
    }
}
