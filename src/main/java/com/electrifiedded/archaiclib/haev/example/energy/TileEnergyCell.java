package com.electrifiedded.archaiclib.haev.example.energy;

import com.electrifiedded.archaiclib.haev.api.energy.Energy;
import com.electrifiedded.archaiclib.haev.api.energy.EnergyStorage;
import com.electrifiedded.archaiclib.haev.api.energy.EnergyTransfer;
import com.electrifiedded.archaiclib.haev.api.energy.IHellYeahEnergyStorage;
import com.electrifiedded.archaiclib.haev.api.energy.item.EnergyItems;
import com.electrifiedded.archaiclib.haev.api.energy.item.EnergySlot;
import com.electrifiedded.archaiclib.haev.api.energy.network.TileEnergyStorageBase;
import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.ISyncedGuiHost;
import com.electrifiedded.archaiclib.haev.api.gui.elements.BarElement;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ITickable;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.ItemStackHandler;

import javax.annotation.Nullable;

/**
 * Example energy STORAGE (battery/cell): a big buffer on the grid, plus two item slots that show
 * off the item-energy API:
 * <ul>
 *   <li><b>charge slot</b> — the cell pushes energy <em>into</em> a battery item placed here
 *       ({@link EnergySlot.Mode#CHARGE}),</li>
 *   <li><b>discharge slot</b> — the cell pulls energy <em>out</em> of a battery item placed here
 *       ({@link EnergySlot.Mode#DISCHARGE}), feeding its buffer / the grid.</li>
 * </ul>
 * Both transfers use {@link EnergyTransfer}, so they're conserving and respect item throughput.
 * Default role ({@code STORAGE}) means the network both fills and drains this cell as needed.
 *
 * <p>Buffer 10M HE; item transfer 50k HE/t each way.
 */
public class TileEnergyCell extends TileEnergyStorageBase implements ITickable, ISyncedGuiHost {

    private static final Energy CAPACITY = Energy.of(10_000_000L);
    private static final Energy ITEM_RATE = Energy.of(50_000L);

    // Slot 0 = charge (battery to be filled), slot 1 = discharge (battery to be drained).
    private final ItemStackHandler slots = new ItemStackHandler(2) {
        @Override protected void onContentsChanged(int slot) { markDirty(); }
    };

    private int clientPermille;

    public TileEnergyCell() {
        super(new EnergyStorage(CAPACITY));
    }

    public ItemStackHandler getSlots() { return slots; }

    @Override
    public void update() {
        if (world == null || world.isRemote) return;

        // Charge slot: buffer -> item.
        IHellYeahEnergyStorage charge = EnergyItems.storageOf(slots.getStackInSlot(0));
        if (charge != null) EnergyTransfer.move(energy, charge, ITEM_RATE);

        // Discharge slot: item -> buffer.
        IHellYeahEnergyStorage discharge = EnergyItems.storageOf(slots.getStackInSlot(1));
        if (discharge != null) EnergyTransfer.move(discharge, energy, ITEM_RATE);
    }

    // --- GUI ---

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        b.title("tile.archaiclib.energy_cell.name");
        b.bar(20, 25, 136, 14, 0xFFFFCC00, BarElement.Direction.RIGHT, this::displayFraction);
        b.label(20, 43, 0x404040, this::energyLabel);
        // Charge slot (left) filters to chargeable items; discharge slot (right) to dischargeable.
        b.slot(slots, 0, 44, 58, EnergySlot.filter(EnergySlot.Mode.CHARGE), 1);
        b.label(44, 78, 0x606060, () -> "charge");
        b.slot(slots, 1, 116, 58, EnergySlot.filter(EnergySlot.Mode.DISCHARGE), 1);
        b.label(112, 78, 0x606060, () -> "drain");
        b.playerInventory(playerInv);
    }

    private String energyLabel() {
        Energy shown = (world != null && !world.isRemote)
                ? energy.getStored()
                : CAPACITY.multiply(clientPermille).divide(1000);
        return shown.toDisplayString() + " / " + CAPACITY.toDisplayString();
    }

    private double displayFraction() {
        if (world != null && !world.isRemote) {
            return CAPACITY.isPositive() ? energy.getStored().toDouble() / CAPACITY.toDouble() : 0;
        }
        return clientPermille / 1000.0;
    }

    @Override public int getSyncFieldCount() { return 1; }
    @Override public int getSyncField(int id) { return (int) Math.round(displayFraction() * 1000.0); }
    @Override public void setSyncField(int id, int value) { if (id == 0) clientPermille = value; }

    // --- NBT (buffer handled by super; persist the item slots too) ---

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound c) {
        super.writeToNBT(c);
        c.setTag("slots", slots.serializeNBT());
        return c;
    }

    @Override
    public void readFromNBT(NBTTagCompound c) {
        super.readFromNBT(c);
        if (c.hasKey("slots")) slots.deserializeNBT(c.getCompoundTag("slots"));
    }

    // --- item-handler capability (so the battery slots hold items and drop on break) ---

    @Override
    public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing side) {
        return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY || super.hasCapability(cap, side);
    }

    @Override
    public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing side) {
        if (cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY) {
            return CapabilityItemHandler.ITEM_HANDLER_CAPABILITY.cast(slots);
        }
        return super.getCapability(cap, side);
    }
}
