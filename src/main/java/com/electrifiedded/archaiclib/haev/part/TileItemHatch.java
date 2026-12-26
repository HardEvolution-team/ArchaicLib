package com.electrifiedded.archaiclib.haev.part;

import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.IGuiHost;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.ItemStackHandler;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Item hatch: exposes a small {@link ItemStackHandler} as a Forge item capability. When the
 * structure forms, the controller's combined item view aggregates these by reference (no
 * per-tick copy). Serves both input and output roles — the pattern's port role decides usage.
 *
 * <p>GUI is declared via {@link IGuiHost} (constructor API) — no bespoke Container/Gui classes.
 */
public class TileItemHatch extends TileMultiblockHatchBase implements IGuiHost {

    private final ItemStackHandler inventory = new ItemStackHandler(9) {
        @Override protected void onContentsChanged(int slot) { markDirty(); }
    };

    public ItemStackHandler getInventory() { return inventory; }

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        b.theme(com.electrifiedded.archaiclib.haev.api.gui.GuiTheme.DARK).title("tile.archaiclib.item_hatch.name").centerTitle();
        b.panel(59, 16, 58, 58, com.electrifiedded.archaiclib.haev.api.gui.elements.PanelElement.Style.FRAME);
        b.slotGrid(inventory, 0, 3, 3, 61, 18); // 3x3 buffer
        b.playerInventory(playerInv);
    }

    @Override
    public boolean isUsableBy(EntityPlayer player) {
        return player.getDistanceSq(pos) <= 64.0;
    }

    @Override
    public boolean hasCapability(@Nonnull Capability<?> cap, @Nullable EnumFacing side) {
        return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY || super.hasCapability(cap, side);
    }

    @Nullable
    @Override
    public <T> T getCapability(@Nonnull Capability<T> cap, @Nullable EnumFacing side) {
        if (cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY) {
            return CapabilityItemHandler.ITEM_HANDLER_CAPABILITY.cast(inventory);
        }
        return super.getCapability(cap, side);
    }

    @Nonnull
    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound c) {
        super.writeToNBT(c);
        c.setTag("inv", inventory.serializeNBT());
        return c;
    }

    @Override
    public void readFromNBT(NBTTagCompound c) {
        super.readFromNBT(c);
        if (c.hasKey("inv")) inventory.deserializeNBT(c.getCompoundTag("inv"));
    }
}
