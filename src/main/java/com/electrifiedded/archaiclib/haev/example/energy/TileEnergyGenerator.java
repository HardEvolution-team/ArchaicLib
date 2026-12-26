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
 * Example energy SOURCE: a creative-style generator that mints a fixed amount of {@link Energy}
 * every tick into its own buffer, which the network then hands out to consumers/batteries. Handy
 * for eyeballing distribution without needing fuel.
 *
 * <p>Generates 10k HE/t up to a 1M HE buffer. Its GUI shows the buffer fill live via
 * {@link ISyncedGuiHost} field sync (a permille bar, like the IC2 hatches).
 */
public class TileEnergyGenerator extends TileEnergyStorageBase implements ITickable, ISyncedGuiHost {

    private static final Energy CAPACITY = Energy.of(1_000_000L);
    private static final Energy PER_TICK = Energy.of(10_000L);

    private int clientPermille;

    public TileEnergyGenerator() {
        // Generator: can extract onto the grid, never receives from it.
        super(EnergyStorage.generatorOnly(CAPACITY));
    }

    @Override
    public IEnergyConnectable.Role getEnergyRole() {
        return IEnergyConnectable.Role.SOURCE;
    }

    @Override
    public void update() {
        if (world == null || world.isRemote) return;
        energy.receiveInternal(PER_TICK); // mint fuel-free energy into the buffer
    }

    // --- GUI ---

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        b.title("tile.archaiclib.energy_generator.name");
        b.bar(20, 25, 136, 14, 0xFF33CC33, BarElement.Direction.RIGHT, this::displayFraction);
        b.label(20, 43, 0x404040, () -> energyLabel());
        b.label(20, 55, 0x606060, () -> "+" + PER_TICK.toDisplayString() + "/t");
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
    @Override public int getSyncField(int id) {
        return (int) Math.round(displayFraction() * 1000.0);
    }
    @Override public void setSyncField(int id, int value) { if (id == 0) clientPermille = value; }
}
