package com.electrifiedded.archaiclib.haev.api.gui;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;

import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Server&rarr;client value mirroring for constructed GUIs, carried over vanilla window properties.
 *
 * <p>A window property is only 16 bits wide, so every value is split into 16-bit <em>words</em>: an
 * {@code int} takes 2, a {@code long}/{@code double} 4, a string 1 + one per char, a stack 6. The
 * container sends only words that changed, so a static value costs nothing after the first tick.
 * Values are exact — no more pre-scaling energy into permille to dodge the short limit.
 *
 * <p>Hosts don't use this class directly: {@code GuiBuilder.syncInt(...)} &amp; co. register a slot
 * and hand back a supplier that reads the live server value on the server and the mirrored value on
 * the client, so the same element code works on both sides.
 */
public final class GuiSync {

    private GuiSync() {}

    /** One mirrored value, serialized as {@link #words()} 16-bit words. */
    public interface Slot {
        int words();

        /** Server: write the current value's words (each 0..0xFFFF) into {@code out[off..]}. */
        void capture(int[] out, int off);

        /** Client: word {@code word} of this value changed to {@code value} (0..0xFFFF). */
        void receive(int word, int value);
    }

    // ------------------------------------------------------------------
    // Primitives
    // ------------------------------------------------------------------

    public static final class IntSlot implements Slot, IntSupplier {
        private final IntSupplier source;
        private int value;

        public IntSlot(IntSupplier source) { this.source = source; }

        @Override public int words() { return 2; }

        @Override
        public void capture(int[] out, int off) {
            int v = source.getAsInt();
            out[off] = v & 0xFFFF;
            out[off + 1] = (v >>> 16) & 0xFFFF;
        }

        @Override
        public void receive(int word, int v) {
            value = word == 0 ? (value & 0xFFFF0000) | v : (value & 0x0000FFFF) | (v << 16);
        }

        @Override public int getAsInt() { return value; }
    }

    public static final class LongSlot implements Slot, LongSupplier {
        private final LongSupplier source;
        private long value;

        public LongSlot(LongSupplier source) { this.source = source; }

        @Override public int words() { return 4; }

        @Override
        public void capture(int[] out, int off) {
            long v = source.getAsLong();
            for (int i = 0; i < 4; i++) out[off + i] = (int) ((v >>> (16 * i)) & 0xFFFF);
        }

        @Override
        public void receive(int word, int v) {
            long mask = 0xFFFFL << (16 * word);
            value = (value & ~mask) | (((long) v & 0xFFFF) << (16 * word));
        }

        @Override public long getAsLong() { return value; }
    }

    /** Doubles travel as their exact IEEE bits (4 words). */
    public static final class DoubleSlot implements Slot, DoubleSupplier {
        private final LongSlot bits;

        public DoubleSlot(DoubleSupplier source) {
            this.bits = new LongSlot(() -> Double.doubleToRawLongBits(source.getAsDouble()));
        }

        @Override public int words() { return 4; }
        @Override public void capture(int[] out, int off) { bits.capture(out, off); }
        @Override public void receive(int word, int v) { bits.receive(word, v); }
        @Override public double getAsDouble() { return Double.longBitsToDouble(bits.getAsLong()); }
    }

    public static final class BoolSlot implements Slot, BooleanSupplier {
        private final BooleanSupplier source;
        private boolean value;

        public BoolSlot(BooleanSupplier source) { this.source = source; }

        @Override public int words() { return 1; }
        @Override public void capture(int[] out, int off) { out[off] = source.getAsBoolean() ? 1 : 0; }
        @Override public void receive(int word, int v) { value = v != 0; }
        @Override public boolean getAsBoolean() { return value; }
    }

    /** UTF-16 string, truncated to {@code maxLen} chars: one length word + one word per char. */
    public static final class StringSlot implements Slot, Supplier<String> {
        private final Supplier<String> source;
        private final char[] chars;
        private int length;
        private String cached = "";
        private boolean dirty;

        public StringSlot(Supplier<String> source, int maxLen) {
            this.source = source;
            this.chars = new char[Math.max(1, maxLen)];
        }

        @Override public int words() { return 1 + chars.length; }

        @Override
        public void capture(int[] out, int off) {
            String s = source.get();
            if (s == null) s = "";
            int n = Math.min(s.length(), chars.length);
            out[off] = n;
            for (int i = 0; i < chars.length; i++) out[off + 1 + i] = i < n ? s.charAt(i) : 0;
        }

        @Override
        public void receive(int word, int v) {
            if (word == 0) length = Math.min(v, chars.length);
            else chars[word - 1] = (char) v;
            dirty = true;
        }

        @Override
        public String get() {
            if (dirty) {
                cached = new String(chars, 0, length);
                dirty = false;
            }
            return cached;
        }
    }

    // ------------------------------------------------------------------
    // Composites
    // ------------------------------------------------------------------

    /** A value made of several child slots laid out back to back. */
    abstract static class Composite implements Slot {
        private final Slot[] parts;
        private final int words;

        Composite(Slot... parts) {
            this.parts = parts;
            int w = 0;
            for (Slot p : parts) w += p.words();
            this.words = w;
        }

        @Override public int words() { return words; }

        @Override
        public void capture(int[] out, int off) {
            for (Slot p : parts) {
                p.capture(out, off);
                off += p.words();
            }
        }

        @Override
        public void receive(int word, int v) {
            for (Slot p : parts) {
                if (word < p.words()) {
                    p.receive(word, v);
                    changed();
                    return;
                }
                word -= p.words();
            }
        }

        /** Hook: a word changed (rebuild the cached client value). */
        protected void changed() {}
    }

    /** Item + meta + count (no NBT — enough to render an icon and name). */
    public static final class StackSlot extends Composite implements Supplier<ItemStack> {
        private final IntSlot id, meta, count;
        private ItemStack cached = ItemStack.EMPTY;
        private boolean dirty;

        public StackSlot(Supplier<ItemStack> source) {
            this(new IntSlot(() -> stackOf(source).isEmpty() ? -1 : Item.getIdFromItem(stackOf(source).getItem())),
                    new IntSlot(() -> stackOf(source).getMetadata()),
                    new IntSlot(() -> stackOf(source).getCount()));
        }

        private StackSlot(IntSlot id, IntSlot meta, IntSlot count) {
            super(id, meta, count);
            this.id = id;
            this.meta = meta;
            this.count = count;
        }

        private static ItemStack stackOf(Supplier<ItemStack> s) {
            ItemStack st = s.get();
            return st == null ? ItemStack.EMPTY : st;
        }

        @Override protected void changed() { dirty = true; }

        @Override
        public ItemStack get() {
            if (dirty) {
                dirty = false;
                Item item = id.getAsInt() < 0 ? null : Item.getItemById(id.getAsInt());
                cached = item == null || count.getAsInt() <= 0 ? ItemStack.EMPTY
                        : new ItemStack(item, count.getAsInt(), meta.getAsInt());
            }
            return cached;
        }
    }

    /** A fluid tank mirror: fluid name + amount + capacity. The client gets its own {@link FluidTank}. */
    public static final class TankSlot extends Composite implements Supplier<FluidTank> {
        private final StringSlot name;
        private final IntSlot amount, capacity;
        private final FluidTank mirror = new FluidTank(0);
        private boolean dirty;

        public TankSlot(Supplier<FluidTank> source) {
            this(new StringSlot(() -> {
                        FluidTank t = source.get();
                        FluidStack f = t == null ? null : t.getFluid();
                        return f == null || f.getFluid() == null ? "" : FluidRegistry.getFluidName(f.getFluid());
                    }, 48),
                    new IntSlot(() -> {
                        FluidTank t = source.get();
                        return t == null ? 0 : t.getFluidAmount();
                    }),
                    new IntSlot(() -> {
                        FluidTank t = source.get();
                        return t == null ? 0 : t.getCapacity();
                    }));
        }

        private TankSlot(StringSlot name, IntSlot amount, IntSlot capacity) {
            super(name, amount, capacity);
            this.name = name;
            this.amount = amount;
            this.capacity = capacity;
        }

        @Override protected void changed() { dirty = true; }

        @Override
        public FluidTank get() {
            if (dirty) {
                dirty = false;
                mirror.setCapacity(Math.max(0, capacity.getAsInt()));
                String n = name.get();
                mirror.setFluid(n.isEmpty() || amount.getAsInt() <= 0 ? null : FluidRegistry.getFluidStack(n, amount.getAsInt()));
            }
            return mirror;
        }
    }
}
