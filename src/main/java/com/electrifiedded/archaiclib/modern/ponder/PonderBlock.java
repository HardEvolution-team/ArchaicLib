/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import com.electrifiedded.archaiclib.modern.world.ModernBlockStates;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;

import java.util.*;

/** State of a block of a newer version: scenes are written for those. {@link #state} is what 1.12.2 shows for it. */
public final class PonderBlock {
    public static final PonderBlock AIR = of("minecraft:air");
    public final String name;
    public final Map<String, String> props;
    private IBlockState state;

    private PonderBlock(String name, Map<String, String> props) { this.name = name; this.props = props; }

    public static PonderBlock of(String name) { return new PonderBlock(name.indexOf(':') < 0 ? "minecraft:" + name : name, Collections.emptyMap()); }
    /** a block that has no name in newer versions */
    public static PonderBlock of(IBlockState s) {
        Map<String, String> m = new TreeMap<>();
        s.getProperties().forEach((k, v) -> m.put(k.getName(), Prop.text(v)));
        PonderBlock b = new PonderBlock(String.valueOf(s.getBlock().getRegistryName()), m);
        b.state = s;
        return b;
    }
    static PonderBlock read(NBTTagCompound t) {
        Map<String, String> m = new TreeMap<>();
        NBTTagCompound p = t.getCompoundTag("Properties");
        for (String k : p.getKeySet()) m.put(k, p.getString(k));
        return new PonderBlock(t.getString("Name"), m);
    }

    public IBlockState state() {
        if (state == null) { IBlockState s = ModernBlockStates.state(name, props); state = s == null ? Blocks.AIR.getDefaultState() : s; }
        return state;
    }

    public boolean isAir() { return name.equals("minecraft:air"); }
    public boolean is(String n) { return name.equals(n); }
    public boolean hasProperty(Prop<?> p) { return props.containsKey(p.name); }
    public <T> T getValue(Prop<T> p) { String v = props.get(p.name); return v == null ? p.values.get(0) : p.parse.apply(v); }
    public <T, V extends T> PonderBlock setValue(Prop<T> p, V v) { return with(p.name, Prop.text(v)); }
    public PonderBlock with(String name, String value) {
        Map<String, String> m = new TreeMap<>(props);
        m.put(name, value);
        return new PonderBlock(this.name, m);
    }
    public <T> PonderBlock cycle(Prop<T> p) { return setValue(p, p.next(getValue(p))); }

    @Override public boolean equals(Object o) { return o instanceof PonderBlock && ((PonderBlock) o).name.equals(name) && ((PonderBlock) o).props.equals(props); }
    @Override public int hashCode() { return name.hashCode() * 31 + props.hashCode(); }
    @Override public String toString() { return name + props; }
}
