/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.rail;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.*;
import net.minecraft.world.*;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** A section of rails between signals; one train at a time. */
public final class SignalGroup {
    public static final int[] COLORS = {0xEBC255, 0x51C054, 0x5391E1, 0xE36E36, 0xCB92BA, 0xA43538, 0xDACAA8, 0xEBEBEB};
    public final UUID id;
    public int color;
    public final Set<Rider> riders = new HashSet<>();
    @Nullable public SignalPoint reserved;
    final Map<UUID, UUID> crossing = new HashMap<>();
    final Set<UUID> beside = new HashSet<>();
    private final Set<SignalGroup> together = new LinkedHashSet<>();
    private final Railways rails;
    SignalGroup(Railways r, UUID id) { rails = r; this.id = id; }
    private Set<SignalGroup> together() { if (together.isEmpty()) walk(together); return together; }
    private void walk(Set<SignalGroup> seen) { if (!seen.add(this)) return; for (UUID u : crossing.values()) { SignalGroup g = rails.groups.get(u); if (g != null) g.walk(seen); } }
    private void forget() { Set<SignalGroup> l = new LinkedHashSet<>(); walk(l); for (SignalGroup g : l) g.together.clear(); }
    public boolean taken(Rider but) { for (SignalGroup g : together()) if (g.reserved != null || g.riders.size() > 1 || !g.riders.isEmpty() && !g.riders.contains(but)) return true; return false; }
    public boolean taken(SignalPoint but) { for (SignalGroup g : together()) if (!g.riders.isEmpty() || g.reserved != null && g.reserved != but) return true; return false; }
    void cross(UUID at, UUID other) { crossing.put(at, other); forget(); recolor(); }
    void uncross(UUID at) { forget(); UUID o = crossing.remove(at); SignalGroup g = o == null ? null : rails.groups.get(o); if (g != null) { g.forget(); g.crossing.remove(at); g.recolor(); } recolor(); }
    /** another color than its neighbours */
    void recolor() {
        int used = 0;
        Set<SignalGroup> t = together();
        for (SignalGroup g : t) for (UUID u : g.beside) { SignalGroup o = rails.groups.get(u); if (o != null && !t.contains(o)) used |= 1 << o.color; }
        int c = 0;
        while (c < COLORS.length - 1 && (used & 1 << c) != 0) c++;
        for (SignalGroup g : t) g.color = c;
        rails.markDirty();
    }
    NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        t.setUniqueId("Id", id);
        t.setInteger("Color", color);
        NBTTagList l = new NBTTagList();
        for (Map.Entry<UUID, UUID> e : crossing.entrySet()) { NBTTagCompound n = new NBTTagCompound(); n.setUniqueId("K", e.getKey()); n.setUniqueId("V", e.getValue()); l.appendTag(n); }
        t.setTag("Crossing", l);
        return t;
    }
    static SignalGroup read(Railways r, NBTTagCompound t) {
        SignalGroup g = new SignalGroup(r, t.getUniqueId("Id"));
        g.color = t.getInteger("Color");
        for (NBTBase b : t.getTagList("Crossing", 10)) g.crossing.put(((NBTTagCompound) b).getUniqueId("K"), ((NBTTagCompound) b).getUniqueId("V"));
        return g;
    }
}
