package com.electrifiedded.archaiclib.modern.data;

import com.electrifiedded.archaiclib.modern.net.ModernNet;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * MCreator "player variables" (the PLAYER_VARIABLES_CAPABILITY with syncPlayerVariables): named numbers, flags and
 * strings per player and per mod namespace. Kept in the player's Forge data, copied over on death (MCreator's
 * persistent variables), and sent to the owning client at the end of any tick in which one changed, so HUD and
 * overlay code can read them client side with the same {@link #of} call.
 * <pre>PlayerVars.Vars v = PlayerVars.of(player, "hybrid_vx"); v.add("FearMeter", 1); if (v.get("PanicAttackTimer") &gt; 0) ...</pre>
 */
public final class PlayerVars {
    static final String TAG = "archaiclib_pv";
    private static boolean hooked;
    /** client mirror of the local player's variables */
    static NBTTagCompound client = new NBTTagCompound();

    private PlayerVars() {}

    public static synchronized void init() {
        if (hooked) return;
        hooked = true;
        ModernNet.init();
        MinecraftForge.EVENT_BUS.register(new PlayerVars.Hook());
    }

    /** the variables of one namespace; on the client side only the local player's are known */
    public static Vars of(EntityPlayer p, String ns) {
        init();
        NBTTagCompound root;
        if (p.world.isRemote) root = client;
        else {
            NBTTagCompound data = p.getEntityData();
            if (!data.hasKey(TAG)) data.setTag(TAG, new NBTTagCompound());
            root = data.getCompoundTag(TAG);
        }
        if (!root.hasKey(ns)) root.setTag(ns, new NBTTagCompound());
        return new Vars(p, root, root.getCompoundTag(ns));
    }

    public static final class Vars {
        final EntityPlayer player;
        final NBTTagCompound root, tag;

        Vars(EntityPlayer p, NBTTagCompound root, NBTTagCompound tag) { player = p; this.root = root; this.tag = tag; }

        public double get(String k) { return tag.getDouble(k); }
        public double get(String k, double def) { return tag.hasKey(k) ? tag.getDouble(k) : def; }
        public int getInt(String k) { return (int) tag.getDouble(k); }
        public void set(String k, double v) {
            if (tag.hasKey(k) && tag.getDouble(k) == v) return;
            tag.setDouble(k, v); dirty();
        }
        public double add(String k, double d) { double v = get(k) + d; set(k, v); return v; }
        /** counts a timer down to 0; returns the new value */
        public double countDown(String k) { double v = get(k); if (v > 0) set(k, v = Math.max(0, v - 1)); return v; }
        public boolean getBool(String k) { return tag.getBoolean(k); }
        public void setBool(String k, boolean v) { if (tag.hasKey(k) && tag.getBoolean(k) == v) return; tag.setBoolean(k, v); dirty(); }
        public String getString(String k) { return tag.getString(k); }
        public void setString(String k, String v) { if (v.equals(tag.getString(k)) && tag.hasKey(k)) return; tag.setString(k, v); dirty(); }
        public NBTTagCompound raw() { return tag; }

        private void dirty() { if (!player.world.isRemote) DIRTY.put(player, Boolean.TRUE); }
    }

    private static final Map<EntityPlayer, Boolean> DIRTY = new HashMap<>();

    static void sync(EntityPlayer p) {
        if (!(p instanceof EntityPlayerMP)) return;
        NBTTagCompound data = p.getEntityData();
        ModernNet.sendVars((EntityPlayerMP) p, data.hasKey(TAG) ? data.getCompoundTag(TAG) : new NBTTagCompound());
    }

    /** client side: replace the mirror (from the sync packet) */
    public static void receive(NBTTagCompound all) { client = all; }

    public static final class Hook {
        @SubscribeEvent
        public void tick(TickEvent.ServerTickEvent e) {
            if (e.phase != TickEvent.Phase.END || DIRTY.isEmpty()) return;
            for (EntityPlayer p : DIRTY.keySet()) sync(p);
            DIRTY.clear();
        }

        @SubscribeEvent
        public void login(net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent e) { sync(e.player); }

        @SubscribeEvent
        public void respawn(net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerRespawnEvent e) { sync(e.player); }

        @SubscribeEvent
        public void dim(net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerChangedDimensionEvent e) { sync(e.player); }

        @SubscribeEvent
        public void logout(net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerLoggedOutEvent e) { DIRTY.remove(e.player); }

        @SubscribeEvent
        public void clone(PlayerEvent.Clone e) {
            NBTTagCompound old = e.getOriginal().getEntityData();
            if (old.hasKey(TAG)) e.getEntityPlayer().getEntityData().setTag(TAG, old.getCompoundTag(TAG).copy());
            DIRTY.remove(e.getOriginal());
        }
    }
}
