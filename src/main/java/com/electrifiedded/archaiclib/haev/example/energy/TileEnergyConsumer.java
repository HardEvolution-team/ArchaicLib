package com.electrifiedded.archaiclib.haev.example.energy;

import com.electrifiedded.archaiclib.haev.api.energy.Energy;
import com.electrifiedded.archaiclib.haev.api.energy.EnergyStorage;
import com.electrifiedded.archaiclib.haev.api.energy.network.IEnergyConnectable;
import com.electrifiedded.archaiclib.haev.api.energy.network.TileEnergyStorageBase;
import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.ISyncedGuiHost;
import com.electrifiedded.archaiclib.haev.api.gui.elements.BarElement;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.util.ITickable;

/**
 * Example energy SINK: a machine that consumes a fixed amount of {@link Energy} per tick from its
 * input buffer (which the network keeps topping up). Tracks whether it ran last tick so its GUI can
 * show a "powered / starved" readout — useful for watching the network's fair split under load.
 *
 * <p>Draws 5k HE/t, buffer 200k HE.
 */
public class TileEnergyConsumer extends TileEnergyStorageBase implements ITickable, ISyncedGuiHost {

    private static final Energy CAPACITY = Energy.of(200_000L);
    private static final Energy PER_TICK = Energy.of(5_000L);

    private boolean powered;
    private int clientPermille;
    private boolean clientPowered;

    public TileEnergyConsumer() {
        // Consumer: only receives from the grid, never feeds back.
        super(EnergyStorage.consumerOnly(CAPACITY));
    }

    @Override
    public IEnergyConnectable.Role getEnergyRole() {
        return IEnergyConnectable.Role.SINK;
    }

    @Override
    public void update() {
        if (world == null || world.isRemote) return;
        // Consume the tick's load directly out of the buffer (bypasses canExtract=false).
        powered = energy.consumeInternal(PER_TICK).atLeast(PER_TICK);
    }

    // --- GUI ---

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        b.title("tile.archaiclib.energy_consumer.name");
        b.bar(20, 25, 136, 14, 0xFFCC3333, BarElement.Direction.RIGHT, this::displayFraction);
        b.label(20, 43, 0x404040, this::energyLabel);
        b.label(20, 55, 0x606060, () -> "-" + PER_TICK.toDisplayString() + "/t  "
                + (isPowered() ? "§apowered" : "§cstarved"));
        b.playerInventory(playerInv);
    }

    private boolean isPowered() {
        return (world != null && !world.isRemote) ? powered : clientPowered;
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

    // Field 0: buffer permille. Field 1: powered flag.
    @Override public int getSyncFieldCount() { return 2; }
    @Override public int getSyncField(int id) {
        return id == 0 ? (int) Math.round(displayFraction() * 1000.0) : (powered ? 1 : 0);
    }
    @Override public void setSyncField(int id, int value) {
        if (id == 0) clientPermille = value;
        else if (id == 1) clientPowered = value != 0;
    }
}
