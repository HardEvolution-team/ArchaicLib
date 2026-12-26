package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import com.electrifiedded.archaiclib.haev.api.gui.SlotSink;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * A scrollable grid of {@link IInventory} slots: {@code count} slots in {@code cols} columns, of which
 * {@code rows} rows are visible, plus a scroll bar on the right. Every slot exists in the container on
 * both sides with a fixed slot number, so the server never needs to know the scroll position — the
 * client screen only moves the visible slots into the window and hides the rest
 * ({@link Slot#isEnabled()}). Mouse wheel over the grid or a drag on the bar scrolls it.
 *
 * <p>{@code x}/{@code y} are the top-left of the first visible cell.
 */
public final class ScrollGridElement implements GuiElement {

    /** Width of the scroll bar, and the gap between grid and bar. */
    public static final int BAR_W = 12, BAR_GAP = 2;

    private final int x, y, cols, rows, count;
    private final List<InventorySlotElement> cells = new ArrayList<>();
    private final List<Slot> slots = new ArrayList<>();
    private int scroll; // first visible row (client state)

    public ScrollGridElement(IInventory inv, int start, int count, int cols, int rows, int x, int y,
                             IntUnaryOperator limit, boolean bulk) {
        this.x = x;
        this.y = y;
        this.cols = Math.max(1, cols);
        this.count = Math.max(0, count);
        this.rows = Math.max(1, Math.min(rows, totalRows()));
        for (int i = 0; i < this.count; i++) {
            final int row = i / this.cols;
            InventorySlotElement cell = new InventorySlotElement(inv, start + i, x, y, limit).bulk(bulk)
                    .visibleIf(() -> row >= scroll && row < scroll + this.rows);
            cells.add(cell);
        }
    }

    /** Players can only take items out of the grid (no inserting by click or shift-click). */
    public ScrollGridElement extractOnly() {
        for (InventorySlotElement c : cells) c.extractOnly(true);
        return this;
    }

    public int totalRows() { return (count + cols - 1) / cols; }
    public int visibleRows() { return rows; }
    public int maxScroll() { return Math.max(0, totalRows() - rows); }
    public int scroll() { return scroll; }
    public boolean scrollable() { return maxScroll() > 0; }

    /** Scroll to {@code row} (clamped) and move the visible slots into place. */
    public void setScroll(int row) {
        scroll = Math.max(0, Math.min(maxScroll(), row));
        place();
    }

    private void place() {
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            int row = i / cols - scroll, col = i % cols;
            boolean shown = row >= 0 && row < rows;
            s.xPos = shown ? x + col * 18 + 1 : -2000;
            s.yPos = shown ? y + row * 18 + 1 : -2000;
        }
    }

    /** Bounds of the scroll bar track, relative to the GUI: {x, y, w, h}. */
    public int[] barBounds() {
        return new int[]{x + cols * 18 + BAR_GAP, y, BAR_W, rows * 18};
    }

    /** {y, h} of the thumb inside the track (relative to the GUI). */
    public int[] thumb() {
        int[] b = barBounds();
        int track = b[3] - 2;
        int h = Math.max(10, track * rows / Math.max(1, totalRows()));
        int max = maxScroll();
        int off = max == 0 ? 0 : (track - h) * scroll / max;
        return new int[]{b[1] + 1 + off, h};
    }

    /** Scroll position for a mouse at {@code mouseY} (relative to the GUI) dragging the thumb by its middle. */
    public int scrollAt(int mouseY) {
        int[] b = barBounds();
        int[] t = thumb();
        int track = b[3] - 2 - t[1];
        if (track <= 0) return 0;
        double f = (mouseY - b[1] - 1 - t[1] / 2.0) / track;
        return (int) Math.round(Math.max(0, Math.min(1, f)) * maxScroll());
    }

    /** True if (mx,my) relative to the GUI is over the visible cells. */
    public boolean overGrid(int mx, int my) {
        return mx >= x && mx < x + cols * 18 && my >= y && my < y + rows * 18;
    }

    @Override public Kind kind() { return Kind.SLOT; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return cols * 18 + BAR_GAP + BAR_W; }
    @Override public int height() { return rows * 18; }

    @Override
    public void addSlots(SlotSink sink) {
        slots.clear();
        for (InventorySlotElement cell : cells) {
            cell.addSlots((slot, player) -> {
                slots.add(slot);
                sink.add(slot, player);
            });
        }
        place();
    }
}
