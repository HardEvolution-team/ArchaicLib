package com.electrifiedded.archaiclib.haev.example.machine.gui;

import com.electrifiedded.archaiclib.haev.example.machine.TileTestAssembler;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IContainerListener;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

/**
 * Container for the Test Assembler controller GUI. It holds no machine slots (I/O lives in the
 * hatches); it exists to sync live status — progress, recipe duration, buffered EU and formed
 * flag — to the client via window properties so the screen can draw a progress arrow and EU bar.
 */
public class ContainerTestAssembler extends Container {

    private final TileTestAssembler tile;

    // Last-sent values for change detection.
    private int lastProgress = -1;
    private int lastDuration = -1;
    private int lastEnergy = -1;
    private int lastFormed = -1;

    public ContainerTestAssembler(InventoryPlayer playerInv, TileTestAssembler tile) {
        this.tile = tile;
        // Player inventory + hotbar (so the GUI is a normal interactable window).
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlotToContainer(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlotToContainer(new Slot(playerInv, col, 8 + col * 18, 142));
        }
    }

    public TileTestAssembler getTile() { return tile; }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        int progress = tile.getProgress();
        int duration = tile.getCurrentDuration();
        int energy = (int) Math.min(Integer.MAX_VALUE, tile.getTotalInputEnergy());
        int formed = tile.isFormed() ? 1 : 0;
        for (IContainerListener l : listeners) {
            if (progress != lastProgress) l.sendWindowProperty(this, 0, progress);
            if (duration != lastDuration) l.sendWindowProperty(this, 1, duration);
            if (energy != lastEnergy) l.sendWindowProperty(this, 2, energy);
            if (formed != lastFormed) l.sendWindowProperty(this, 3, formed);
        }
        lastProgress = progress;
        lastDuration = duration;
        lastEnergy = energy;
        lastFormed = formed;
    }

    @Override
    public void updateProgressBar(int id, int value) {
        switch (id) {
            case 0: tile.setProgressForClient(value); break;
            case 1: tile.setCurrentDurationForClient(value); break;
            case 2: clientEnergy = value; break;
            case 3: clientFormed = value == 1; break;
        }
    }

    // Client-side mirror of synced non-tile values.
    private int clientEnergy;
    private boolean clientFormed;
    public int getClientEnergy() { return clientEnergy; }
    public boolean getClientFormed() { return clientFormed; }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return player.getDistanceSq(tile.getPos()) <= 64.0;
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        return ItemStack.EMPTY; // no machine slots to shuttle into
    }
}
