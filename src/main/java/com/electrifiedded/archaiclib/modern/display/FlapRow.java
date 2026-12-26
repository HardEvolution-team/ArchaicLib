/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.display;

import net.minecraft.nbt.*;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.ITextComponent;

import javax.annotation.Nullable;
import java.util.*;

/** One line of a split-flap board: parts of a fixed width, each with the signs its flaps run through. */
public final class FlapRow {
    /** width of a sign, in pixels of the font */
    public static final float MONO = 7, WIDE = 9;

    public static final class Part {
        public final float width;
        public final String cycle;
        public final boolean single, gap;
        public boolean right, wide;
        private boolean turned;
        @Nullable private ITextComponent text;
        // client
        public String[] signs = {" "};
        public final boolean[] spins;
        public int ticks;
        public String shown;

        /** @param single the whole part is one flap */
        public Part(float width, String cycle, boolean single, boolean gap) {
            this.width = width;
            this.cycle = cycle;
            this.single = single;
            this.gap = gap;
            spins = new boolean[single ? 1 : Math.max(0, (int) (width / MONO))];
            shown = blank(spins.length);
        }
        public Part right() { right = true; return this; }
        public Part wide() { wide = true; return this; }
        public void text(ITextComponent t) { text = t; turned = true; }
        @Nullable public ITextComponent text() { return text; }

        private void show(boolean flips) {
            if (text == null) return;
            String s = text.getUnformattedText();
            if (!single) {
                if (right) s = s.trim();
                s = s.toUpperCase(Locale.ROOT);
                s = s.substring(0, Math.min(spins.length, s.length()));
                String room = blank(spins.length - s.length());
                s = right ? room + s : s + room;
                if (!shown.isEmpty()) for (int i = 0; i < spins.length; i++) spins[i] |= flips && shown.charAt(i) != s.charAt(i);
            } else if (!shown.isEmpty()) spins[0] |= flips && !s.equals(shown);
            shown = s;
            ticks = 0;
        }

        /** client; @return how many still turn */
        public int tick(boolean instant, Random r) {
            int max = Math.max(4, (int) (signs.length * 1.75f));
            if (ticks > max) return 0;
            ticks++;
            if (ticks <= max && ticks < 2) return ticks == 1 ? 0 : spins.length;
            int n = 0;
            for (int i = 0; i < spins.length; i++) {
                boolean on = !instant && r.nextInt(Math.max(1, MathHelper.clamp(8 - ticks, 1, 10) * max / 4)) != 0;
                on &= max > 5 || ticks < 2;
                spins[i] &= on;
                if (i > 0 && r.nextInt(3) > 0) spins[i - 1] &= on;
                if (i < spins.length - 1 && r.nextInt(3) > 0) spins[i + 1] &= on;
                if (ticks > max) spins[i] = false;
                if (spins[i]) n++;
            }
            return n;
        }

        private NBTTagCompound write(boolean toClient) {
            NBTTagCompound t = new NBTTagCompound();
            t.setFloat("Width", width);
            t.setString("Cycle", cycle);
            if (right) t.setBoolean("RightAligned", true);
            if (single) t.setBoolean("SingleFlap", true);
            if (gap) t.setBoolean("Gap", true);
            if (wide) t.setBoolean("Wide", true);
            if (text != null) t.setString("Text", ITextComponent.Serializer.componentToJson(text));
            if (turned) t.setBoolean("Transition", true);
            if (toClient) turned = false;
            return t;
        }
        private static Part read(NBTTagCompound t) {
            Part p = new Part(Math.min(4096, t.getFloat("Width")), t.getString("Cycle"), t.hasKey("SingleFlap"), t.hasKey("Gap"));
            p.right = t.hasKey("RightAligned");
            p.wide = t.hasKey("Wide");
            p.update(t);
            return p;
        }
        private void update(NBTTagCompound t) {
            if (t.hasKey("Text")) text = ITextComponent.Serializer.jsonToComponent(t.getString("Text"));
            show(t.getBoolean("Transition"));
        }
    }
    private static String blank(int n) { char[] c = new char[Math.max(0, n)]; Arrays.fill(c, ' '); return new String(c); }

    private String key = "";
    public List<Part> parts = new ArrayList<>();

    public FlapRow(int chars) { plain(chars); }
    public void plain(int chars) { set("Default", new Part(chars * MONO, "alphabet", false, false)); }
    public boolean is(String k) { return key.equals(k); }
    /** the same key = the same parts */
    public void set(String k, Part... p) { key = k; parts = new ArrayList<>(Arrays.asList(p)); }

    public NBTTagCompound write(boolean toClient) {
        NBTTagCompound t = new NBTTagCompound();
        t.setString("Key", key);
        NBTTagList l = new NBTTagList();
        for (Part p : parts) l.appendTag(p.write(toClient));
        t.setTag("Sections", l);
        return t;
    }
    /** keeps the parts, and what turns, if the kind is the same */
    public void read(NBTTagCompound t) {
        NBTTagList l = t.getTagList("Sections", 10);
        boolean same = key.equals(t.getString("Key")) && l.tagCount() == parts.size();
        for (int i = 0; same && i < l.tagCount(); i++) same = parts.get(i).width == l.getCompoundTagAt(i).getFloat("Width");
        key = t.getString("Key");
        if (!same) parts = new ArrayList<>();
        for (int i = 0; i < l.tagCount(); i++) if (same) parts.get(i).update(l.getCompoundTagAt(i)); else parts.add(Part.read(l.getCompoundTagAt(i)));
    }
}
