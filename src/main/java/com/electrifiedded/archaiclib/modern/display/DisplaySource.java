/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.display;

import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.scoreboard.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.*;
import net.minecraft.util.text.*;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;

/** What a {@link Readout} can read from a block. {@link Line}, {@link Progress} and {@link Values} are the usual kinds. */
public abstract class DisplaySource {
    /** Is there something to read at this place? {@code t} may be null. */
    public interface Where { boolean reads(World w, BlockPos p, IBlockState s, @Nullable TileEntity t); }

    /** One field of the screen: a text ({@code choices} null), a choice, or a number ({@code max} > 0). */
    public static final class Option {
        public final int row, x, width, max;
        public final String key, title;
        @Nullable public final String choices;
        public final String[] of;
        private Option(int row, int x, int width, int max, String key, String title, @Nullable String choices, String... of) { this.row = row; this.x = x; this.width = width; this.max = max; this.key = key; this.title = title; this.choices = choices; this.of = of; }
        public static Option text(int row, int x, int width, String key, String title) { return new Option(row, x, width, 0, key, title, null); }
        public static Option choice(int row, int x, int width, String key, String title, String prefix, String... of) { return new Option(row, x, width, 0, key, title, prefix, of); }
        public static Option number(int row, int x, int width, String key, String title, int max) { return new Option(row, x, width, max, key, title, null); }
    }

    private static final Map<String, DisplaySource> ALL = new LinkedHashMap<>();
    public String id = "";
    private Where where;

    /** order of registration = order on the screen */
    public static synchronized <T extends DisplaySource> T add(String id, T s, Where w) { s.id = id; ((DisplaySource) s).where = w; ALL.put(id, s); return s; }
    @Nullable public static DisplaySource byId(String id) { return ALL.get(id); }
    public static List<DisplaySource> at(World w, BlockPos p) {
        List<DisplaySource> l = new ArrayList<>();
        if (!w.isBlockLoaded(p)) return l;
        IBlockState s = w.getBlockState(p);
        TileEntity t = w.getTileEntity(p);
        for (DisplaySource d : ALL.values()) if (d.where.reads(w, p, s, t)) l.add(d);
        return l;
    }

    /** key after "display_source." */
    public String nameKey() { return id; }
    /** lines of parts; empty = nothing to show */
    public abstract List<List<ITextComponent>> cells(Readout r);
    /** makes the parts of line {@code i} of a flap board */
    public void lay(Readout r, FlapRow row, IntChars chars, int i) { if (!row.is("Default")) row.plain(chars.fit(0)); }
    /** signs that fit into a line with so many gaps */
    public interface IntChars { int fit(int gaps); }
    public int refreshTicks() { return 100; }
    public boolean oneLine() { return false; }
    /** the signal at the link ended */
    public void reset(Readout r) {}
    public void options(Readout r, List<Option> l) {}

    protected static ITextComponent str(String s) { return new TextComponentString(s); }
    protected static ITextComponent tr(String k, Object... a) { return new TextComponentTranslation("create." + k, a); }
    private static FlapRow.Part part(int chars, String cycle, boolean gap) { return new FlapRow.Part(chars * FlapRow.MONO, cycle, false, gap); }

    /** one line, with a label before it */
    public static abstract class Line extends DisplaySource {
        /** null = nothing */
        @Nullable protected abstract ITextComponent line(Readout r);
        protected boolean labels(Readout r) { return true; }
        protected String layout(Readout r) { return "Default"; }
        protected FlapRow.Part value(Readout r, int chars) { String k = layout(r); return part(chars, k.equals("Number") ? "numeric" : k.equals("Instant") ? "instant" : "alphabet", false); }
        protected static String label(Readout r) { return r.settings().getString("Label"); }
        @Override public boolean oneLine() { return true; }
        @Override
        public List<List<ITextComponent>> cells(Readout r) {
            ITextComponent v = line(r);
            if (v == null) return Collections.emptyList();
            return Collections.singletonList(labels(r) && !label(r).isEmpty() ? Arrays.asList(str(label(r) + " "), v) : Collections.singletonList(v));
        }
        @Override
        public void lay(Readout r, FlapRow row, IntChars chars, int i) {
            String k = layout(r), n = labels(r) ? label(r) : "";
            int all = chars.fit(0);
            if (!n.isEmpty()) k = n.length() + "_Labeled_" + k;
            if (row.is(k)) return;
            if (n.isEmpty()) row.set(k, value(r, all));
            else if (n.length() + 1 < all) row.set(k, part(n.length() + 1, "alphabet", false), value(r, all - n.length() - 1));
            else row.set(k, part(all, "alphabet", false));
        }
        @Override public void options(Readout r, List<Option> l) { if (labels(r)) l.add(Option.text(0, 0, 137, "Label", "display_source.label")); }
    }

    /** a share, as a number or as a bar */
    public static abstract class Progress extends Line {
        /** null = nothing */
        @Nullable protected abstract Float share(Readout r);
        protected abstract boolean bar(Readout r);
        protected ITextComponent number(Readout r, float f) { return str(MathHelper.clamp((int) (f * 100), 0, 100) + "%"); }
        @Override protected String layout(Readout r) { return bar(r) ? "Progress" : "Number"; }
        @Override protected FlapRow.Part value(Readout r, int chars) { return bar(r) ? part(chars, "pixel", false).wide() : super.value(r, chars); }
        @Override
        protected ITextComponent line(Readout r) {
            Float f = share(r);
            if (f == null) return null;
            if (!bar(r)) return number(r, f);
            int n = Math.min(r.columns() - (label(r).isEmpty() ? 0 : label(r).length() + 1), 128);
            if (r.target() instanceof net.minecraft.tileentity.TileEntitySign) n = (int) (n * 6 / 9f);
            if (r.onFlaps()) n = (int) (n * FlapRow.MONO / FlapRow.WIDE);
            if (n < 1) return null;
            int full = (int) (MathHelper.clamp(f, 0, 1) * n);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < n; i++) b.append(i < full ? '\u2588' : '\u2592');
            return str(b.toString());
        }
    }

    public static final class Value {
        public final int number;
        public final ITextComponent name;
        public Value(int number, ITextComponent name) { this.number = number; this.name = name; }
    }

    /** lines of a number and a name */
    public static abstract class Values extends DisplaySource {
        /** the highest first, at most {@code most} */
        protected abstract List<Value> values(Readout r, int most);
        protected abstract boolean numberFirst();
        protected boolean shortens(Readout r) { return r.settings().getInteger("Format") == 0; }
        private int highest;
        @Override
        public List<List<ITextComponent>> cells(Readout r) {
            List<List<ITextComponent>> out = new ArrayList<>();
            highest = 0;
            for (Value v : values(r, r.rows())) {
                highest = Math.max(highest, v.number);
                out.add(parts(r, v));
            }
            return out;
        }
        protected List<ITextComponent> parts(Readout r, Value v) {
            ITextComponent n = v.name.createCopy().appendText(" ");
            if (!shortens(r)) return numberFirst() ? Arrays.asList(str(v.number + " "), n) : Arrays.asList(n, str(v.number + " "));
            ITextComponent a, b;
            if (v.number >= 1000000) { a = str(String.valueOf(v.number / 1000000)); b = tr("display_source.value_list.million").appendText(" "); }
            else if (v.number >= 1000) { a = str(String.valueOf(v.number / 1000)); b = tr("display_source.value_list.thousand").appendText(" "); }
            else { a = str(String.valueOf(v.number)); b = str(" "); }
            return numberFirst() ? Arrays.asList(a, b, n) : Arrays.asList(n, a, b);
        }
        protected final int highest() { return highest; }
        @Override
        public void lay(Readout r, FlapRow row, IntChars chars, int i) {
            boolean first = numberFirst(), s = shortens(r);
            int format = s ? 0 : Math.max(4, String.valueOf(highest).length()), all = chars.fit(1);
            String k = "ValueList_" + first + "_" + format;
            if (row.is(k)) return;
            int num = Math.min(all, Math.max(3, format)), name = Math.max(all - num - (s ? 1 : 0), 0);
            FlapRow.Part n = part(name, "alphabet", !first), v = part(num, "number", !s && first).right();
            if (s) { FlapRow.Part x = part(1, "shortened_numbers", first); if (first) row.set(k, v, x, n); else row.set(k, n, v, x); }
            else if (first) row.set(k, v, n);
            else row.set(k, n, v);
        }
        @Override public void options(Readout r, List<Option> l) { l.add(format(0)); }
        protected static Option format(int row) { return Option.choice(row, 0, 75, "Format", "display_source.value_list.display", "display_source.value_list", "shortened", "full_number"); }
    }

    /** an objective of the scoreboard */
    public static class Scores extends Values {
        @Override protected boolean numberFirst() { return false; }
        protected String objective(Readout r) { return r.settings().getString("Objective"); }
        @Override
        protected List<Value> values(Readout r, int most) {
            Scoreboard b = r.readoutWorld().getScoreboard();
            ScoreObjective o = b.getObjective(objective(r));
            if (o == null) return Collections.singletonList(new Value(404, tr("display_source.scoreboard.objective_not_found", objective(r))));
            List<Value> l = new ArrayList<>();
            for (Score s : b.getSortedScores(o)) l.add(new Value(s.getScorePoints(), str(s.getPlayerName())));
            l.sort(Comparator.comparingInt(v -> -v.number));
            return l.size() > most ? l.subList(0, most) : l;
        }
        @Override public void options(Readout r, List<Option> l) { l.add(Option.text(0, 0, 137, "Objective", "display_source.scoreboard.objective")); l.add(format(1)); }
    }
    protected static void drop(NBTTagCompound t, String... keys) { for (String k : keys) t.removeTag(k); }
}
