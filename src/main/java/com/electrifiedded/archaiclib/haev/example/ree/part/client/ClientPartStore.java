package com.electrifiedded.archaiclib.haev.example.ree.part.client;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.Collection;

/**
 * Client mirror of the parts in the player's current dimension, fed only by {@code PartMessages}.
 * Keeps a pin-cell index so the wire renderer can draw pins as tinned leads.
 */
@SideOnly(Side.CLIENT)
public final class ClientPartStore {

    private static final Int2ObjectLinkedOpenHashMap<ClientPart> PARTS = new Int2ObjectLinkedOpenHashMap<>();
    private static final LongOpenHashSet PIN_CELLS = new LongOpenHashSet();

    private ClientPartStore() {}

    public static Collection<ClientPart> all() { return PARTS.values(); }

    public static ClientPart get(int id) { return PARTS.get(id); }

    /** Whether a global cell key ({@code CircuitAssembler#cellKey}) is some part's pin. */
    public static boolean isPin(long cellKey) { return PIN_CELLS.contains(cellKey); }

    /** Bumped whenever the pin set changes (wire geometry tinted as pins must be rebuilt). */
    public static int pinEpoch;

    public static void clear() {
        PARTS.clear();
        PIN_CELLS.clear();
        pinEpoch++;
    }

    public static void replaceAll(NBTTagCompound tag) {
        clear();
        NBTTagList list = tag.getTagList("Parts", 10);
        for (int i = 0; i < list.tagCount(); i++) put(ClientPart.fromNbt(list.getCompoundTagAt(i)));
    }

    public static void upsert(NBTTagCompound tag) {
        ClientPart p = ClientPart.fromNbt(tag);
        if (p == null) return;
        remove(p.id);
        put(p);
    }

    public static void remove(int id) {
        ClientPart old = PARTS.remove(id);
        if (old == null) return;
        for (PartDefinition.Pin pin : old.def.pins()) PIN_CELLS.remove(PartInstance.cellKey(old.globalCell(pin.cell())));
        pinEpoch++;
    }

    public static void visuals(int[] ids, float[] temps, float[] glows) {
        for (int i = 0; i < ids.length; i++) {
            ClientPart p = PARTS.get(ids[i]);
            if (p == null) continue;
            p.temperatureC = temps[i];
            int ch = com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual.GLOW_CHANNELS;
            double max = 0;
            for (int c = 0; c < ch && i * ch + c < glows.length; c++) {
                p.glowCh[c] = glows[i * ch + c];
                max = Math.max(max, p.glowCh[c]);
            }
            p.glow = max;
        }
    }

    private static void put(ClientPart p) {
        if (p == null) return;
        PARTS.put(p.id, p);
        for (PartDefinition.Pin pin : p.def.pins()) PIN_CELLS.add(PartInstance.cellKey(p.globalCell(pin.cell())));
        pinEpoch++;
    }
}
