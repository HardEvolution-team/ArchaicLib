package com.electrifiedded.archaiclib.haev.example.ree.client;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Client mirror of hot magnetic-core temperatures (°C), pushed periodically by the server. Keyed by
 * global cell key; entries expire after a few seconds without a refresh so cores cool visually even
 * if the stream stops. Used by the wire renderer to glow iron voxels red-hot.
 */
@SideOnly(Side.CLIENT)
public final class ClientCoreHeat {

    /** Entry lifetime in client ticks — the server re-sends every 40 ticks while hot. */
    private static final long EXPIRE_TICKS = 100;

    private static final Long2LongOpenHashMap HEAT = new Long2LongOpenHashMap();
    // value packing: tempC (0..2047) << 50 | expiryTick (48 bits)

    private ClientCoreHeat() {}

    public static void replaceAll(long[] keys, int[] tempsC, long nowTick) {
        HEAT.clear();
        for (int i = 0; i < keys.length; i++) {
            HEAT.put(keys[i], pack(tempsC[i], nowTick + EXPIRE_TICKS));
        }
    }

    /** Temperature of an iron voxel's cell, or 20 °C ambient if unknown/expired. */
    public static double temperatureAt(long cellKey, long nowTick) {
        long v = HEAT.get(cellKey);
        if (v == 0) return 20.0;
        if ((v & 0xFFFFFFFFFFFFL) <= nowTick) {
            HEAT.remove(cellKey);
            return 20.0;
        }
        return (v >> 50) & 0x7FF;
    }

    private static long pack(int tempC, long expiryTick) {
        return ((long) Math.max(0, Math.min(2047, tempC)) << 50) | (expiryTick & 0xFFFFFFFFFFFFL);
    }

    /** Every core cell hotter than {@code minC}: (cell key, °C). */
    public static void forEachHot(double minC, long nowTick, java.util.function.ObjLongConsumer<Double> out) {
        for (it.unimi.dsi.fastutil.longs.Long2LongMap.Entry e : HEAT.long2LongEntrySet()) {
            long v = e.getLongValue();
            if ((v & 0xFFFFFFFFFFFFL) <= nowTick) continue;
            double t = (v >> 50) & 0x7FF;
            if (t >= minC) out.accept(t, e.getLongKey());
        }
    }
}
