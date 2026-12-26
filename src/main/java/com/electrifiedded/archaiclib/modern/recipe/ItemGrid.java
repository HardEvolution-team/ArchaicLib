/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.recipe;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import java.util.*;

/** Items lying in a grid of any size that machines hand on to each other: x to the right, y up, the owner's own item at 0, 0. */
public final class ItemGrid {
    public record Cell(int x, int y) {}
    public final Map<Cell, ItemStack> cells = new LinkedHashMap<>();

    public ItemGrid() {}
    public ItemGrid(ItemStack s) { cells.put(new Cell(0, 0), s); }

    /** into the grid of a neighbour, for which this one lies at {@code dx}, {@code dy} */
    public void addTo(ItemGrid o, int dx, int dy) { cells.forEach((c, s) -> o.cells.put(new Cell(c.x + dx, c.y + dy), s)); }

    public boolean holdsNothing() { for (ItemStack s : cells.values()) if (!s.isEmpty()) return false; return true; }
    public ItemStack first() { return cells.getOrDefault(new Cell(0, 0), ItemStack.EMPTY); }

    /** {x0, y0, x1, y1} of all cells, or only of those with an item; null = none */
    public int[] bounds(boolean filled) {
        int[] b = null;
        for (Map.Entry<Cell, ItemStack> e : cells.entrySet()) {
            if (filled && e.getValue().isEmpty()) continue;
            Cell c = e.getKey();
            if (b == null) b = new int[]{c.x, c.y, c.x, c.y};
            else { b[0] = Math.min(b[0], c.x); b[1] = Math.min(b[1], c.y); b[2] = Math.max(b[2], c.x); b[3] = Math.max(b[3], c.y); }
        }
        return b;
    }

    /** For {@link net.minecraft.item.crafting.IRecipe}: without empty rows and columns around, but at least 3x3 (some recipes count on it). null = no items */
    public InventoryCrafting crafting() {
        int[] b = bounds(true);
        if (b == null) return null;
        InventoryCrafting v = new InventoryCrafting(new Container() { @Override public boolean canInteractWith(EntityPlayer p) { return false; } @Override public void onCraftMatrixChanged(net.minecraft.inventory.IInventory i) {} },
                Math.max(3, b[2] - b[0] + 1), Math.max(3, b[3] - b[1] + 1));
        cells.forEach((c, s) -> { if (!s.isEmpty()) v.setInventorySlotContents(c.x - b[0] + (b[3] - c.y) * v.getWidth(), s.copy()); });
        return v;
    }

    public NBTTagList write() {
        NBTTagList l = new NBTTagList();
        cells.forEach((c, s) -> {
            NBTTagCompound t = new NBTTagCompound();
            t.setInteger("x", c.x);
            t.setInteger("y", c.y);
            t.setTag("item", s.writeToNBT(new NBTTagCompound()));
            l.appendTag(t);
        });
        return l;
    }
    public static ItemGrid read(NBTTagList l) {
        ItemGrid g = new ItemGrid();
        for (int i = 0; i < l.tagCount(); i++) {
            NBTTagCompound t = l.getCompoundTagAt(i);
            g.cells.put(new Cell(t.getInteger("x"), t.getInteger("y")), new ItemStack(t.getCompoundTag("item")));
        }
        return g;
    }
}
