package com.electrifiedded.archaiclib.modern.map;

import com.electrifiedded.archaiclib.v1710.api.network.*;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.*;
import net.minecraft.init.Items;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.*;
import net.minecraftforge.common.*;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.*;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.relauncher.Side;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.BiFunction;

/**
 * Marks with a picture and a name on filled maps, like the banners of newer versions. They belong to the map, are saved with the world
 * and go away when what they stand for does.
 */
public final class MapMarks {
    private MapMarks() {}
    public static final int MOST = 256;

    /** what stands at a block */
    public static final class Mark {
        public final BlockPos source, target;
        public final String name;
        String kind = "";
        /** @param target where the mark is drawn */
        public Mark(BlockPos source, BlockPos target, String name) { this.source = source.toImmutable(); this.target = target.toImmutable(); this.name = name; }
        public String kind() { return kind; }
        boolean same(@Nullable Mark o) { return o != null && source.equals(o.source) && target.equals(o.target) && name.equals(o.name); }
        NBTTagCompound write() { NBTTagCompound t = new NBTTagCompound(); t.setString("Kind", kind); t.setLong("Source", source.toLong()); t.setLong("Target", target.toLong()); t.setString("Name", name); return t; }
        static Mark read(NBTTagCompound t) { Mark m = new Mark(BlockPos.fromLong(t.getLong("Source")), BlockPos.fromLong(t.getLong("Target")), t.getString("Name")); m.kind = t.getString("Kind"); return m; }
    }
    /** a kind of mark: its picture (8 x 8) and what a block says now, null = nothing (any more) */
    public static final class Kind {
        public final ResourceLocation picture;
        final BiFunction<World, BlockPos, Mark> now;
        Kind(ResourceLocation r, BiFunction<World, BlockPos, Mark> f) { picture = r; now = f; }
    }
    private static final Map<String, Kind> KINDS = new HashMap<>();
    @Nullable public static Kind kind(String id) { return KINDS.get(id); }

    private static ArchaicChannel channel;
    /** in preInit of the mod, on both sides */
    public static synchronized void kind(String id, ResourceLocation picture, BiFunction<World, BlockPos, Mark> now) {
        KINDS.put(id, new Kind(picture, now));
        if (channel != null) return;
        channel = new ArchaicChannel("al_mapmarks", Shown.class);
        MinecraftForge.EVENT_BUS.register(MapMarks.class);
        if (FMLCommonHandler.instance().getSide() == Side.CLIENT) com.electrifiedded.archaiclib.modern.map.client.MapMarksClient.install();
    }

    // ---- the marks of all maps ----

    public static final class Data extends WorldSavedData {
        final Map<Integer, List<Mark>> maps = new TreeMap<>();
        public Data(String n) { super(n); }
        @Override public void readFromNBT(NBTTagCompound t) { MapMarks.read(t, maps); }
        @Override public NBTTagCompound writeToNBT(NBTTagCompound t) { return write(t, maps); }
    }
    private static void read(NBTTagCompound t, Map<Integer, List<Mark>> to) {
        for (NBTBase b : t.getTagList("Maps", 10)) { List<Mark> l = new ArrayList<>(); for (NBTBase m : ((NBTTagCompound) b).getTagList("Marks", 10)) l.add(Mark.read((NBTTagCompound) m)); to.put(((NBTTagCompound) b).getInteger("Id"), l); }
    }
    private static NBTTagCompound write(NBTTagCompound t, Map<Integer, List<Mark>> from) {
        NBTTagList l = new NBTTagList();
        from.forEach((id, k) -> { NBTTagCompound n = new NBTTagCompound(); NBTTagList m = new NBTTagList(); for (Mark x : k) m.appendTag(x.write()); n.setInteger("Id", id); n.setTag("Marks", m); l.appendTag(n); });
        t.setTag("Maps", l);
        return t;
    }
    private static final String NAME = "archaiclib_mapmarks";
    @Nullable
    private static Data data() {
        World w = DimensionManager.getWorld(0);
        if (w == null || w.getMapStorage() == null) return null;
        Data d = (Data) w.getMapStorage().getOrLoadData(Data.class, NAME);
        if (d == null) w.getMapStorage().setData(NAME, d = new Data(NAME));
        return d;
    }
    public static List<Mark> of(ItemStack map) { Data d = data(); return d == null ? Collections.emptyList() : Collections.unmodifiableList(d.maps.getOrDefault(map.getMetadata(), Collections.emptyList())); }

    /** the name of its field is not the same in every environment */
    private static int dimension(MapData m) { return m.writeToNBT(new NBTTagCompound()).getInteger("dimension"); }
    /** @return x and y in halves of a pixel, null = not on the map */
    @Nullable
    public static byte[] place(MapData m, BlockPos p) {
        double s = 1 << m.scale, x = (p.getX() + .5 - m.xCenter) / s, z = (p.getZ() + .5 - m.zCenter) / s;
        return Math.abs(x) > 63 || Math.abs(z) > 63 ? null : new byte[]{(byte) (x * 2 + .5), (byte) (z * 2 + .5)};
    }

    /** puts the mark of a block on a map or takes it away; server. @return false = that is not possible */
    public static boolean toggle(World w, ItemStack map, String kind, BlockPos source) {
        Data d = data();
        MapData m = map.getItem() == Items.FILLED_MAP ? Items.FILLED_MAP.getMapData(map, w) : null;
        Mark now = KINDS.get(kind).now.apply(w, source);
        if (d == null || m == null || now == null || dimension(m) != w.provider.getDimension() || place(m, source) == null || place(m, now.target) == null) return false;
        now.kind = kind;
        List<Mark> l = d.maps.computeIfAbsent(map.getMetadata(), k -> new ArrayList<>());
        if (!l.removeIf(x -> x.kind.equals(kind) && x.source.equals(source))) {
            if (l.size() >= MOST) return false;
            l.add(now);
        }
        changed(d);
        return true;
    }
    private static void changed(Data d) { d.maps.values().removeIf(List::isEmpty); d.markDirty(); for (EntityPlayerMP p : FMLCommonHandler.instance().getMinecraftServerInstance().getPlayerList().getPlayers()) tell(p, d); }
    private static void tell(EntityPlayerMP p, Data d) { Shown s = new Shown(); s.data = write(new NBTTagCompound(), d.maps); channel.sendToPlayer(s, p); }

    // ---- they follow what they stand for ----

    @SubscribeEvent
    public static void tick(TickEvent.WorldTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.world.isRemote || e.world.getTotalWorldTime() % 40 != 0) return;
        Data d = data();
        if (d == null || d.maps.isEmpty()) return;
        boolean any = false;
        for (Map.Entry<Integer, List<Mark>> k : d.maps.entrySet()) {
            MapData m = (MapData) e.world.loadData(MapData.class, "map_" + k.getKey());
            if (m == null || dimension(m) != e.world.provider.getDimension()) continue;
            for (ListIterator<Mark> i = k.getValue().listIterator(); i.hasNext(); ) {
                Mark x = i.next();
                Kind q = KINDS.get(x.kind);
                if (q == null || !e.world.isBlockLoaded(x.source)) continue;
                Mark now = q.now.apply(e.world, x.source);
                if (x.same(now)) continue;
                any = true;
                if (now == null || place(m, now.target) == null) i.remove(); else { now.kind = x.kind; i.set(now); }
            }
        }
        if (any) changed(d);
    }
    @SubscribeEvent
    public static void joined(PlayerEvent.PlayerLoggedInEvent e) { Data d = data(); if (d != null && e.player instanceof EntityPlayerMP) tell((EntityPlayerMP) e.player, d); }

    /** client: by number of the map */
    public static final Map<Integer, List<Mark>> SHOWN = new HashMap<>();
    public static final class Shown extends AbstractPacket {
        private NBTTagCompound data;
        @Override public void writeTo(ByteBuf b, Side s) { ByteBufUtils.writeTag(b, data); }
        @Override public void readFrom(ByteBuf b, Side s) { data = ByteBufUtils.readTag(b); }
        @Override public void execute(Side s, EntityPlayer p) { if (s.isClient() && data != null) { SHOWN.clear(); read(data, SHOWN); } }
    }
}
