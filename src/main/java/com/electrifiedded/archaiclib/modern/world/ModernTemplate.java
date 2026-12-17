package com.electrifiedded.archaiclib.modern.world;

import com.electrifiedded.archaiclib.original.OriginalModAssets;
import com.electrifiedded.archaiclib.world.StagedWorld;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.passive.EntityVillager;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.Mirror;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.fml.common.registry.VillagerRegistry;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A 1.17+ structure template (.nbt from {@code data/<ns>/structures/}, read from a port's original jar) placed into a
 * 1.12 world. Block states go through {@link ModernBlockStates}, chest loot tables through {@link ModernLoot},
 * container items through {@link ModernItems}, villagers keep their (mapped) profession. Placement uses
 * {@link StagedWorld}, so inside a {@link com.electrifiedded.archaiclib.world.ChunkStagedGen} job it never loads or
 * generates a chunk.
 * <pre>
 * ModernTemplate t = ModernTemplate.load("man", "man", "house");   // port mod id, namespace, structure path
 * t.place(world, origin, Rotation.CLOCKWISE_90, ModernTemplate.Options.DEFAULT, rand);
 * </pre>
 */
public final class ModernTemplate {
    private static final Logger LOG = LogManager.getLogger("ArchaicLib/ModernTemplate");
    private static final Map<String, ModernTemplate> CACHE = new ConcurrentHashMap<>();

    public final int sizeX, sizeY, sizeZ;
    private final ModernBlockStates.Resolved[] palette;
    private final String[] paletteNames;
    private final int[] pos;   // x,y,z triples
    private final int[] state; // palette index per block
    private final NBTTagCompound[] tileNbt;
    private final List<NBTTagCompound> entities = new ArrayList<>();

    /** What to do on placement; the defaults match a jigsaw piece with a block_ignore(air) processor. */
    public static class Options {
        public static final Options DEFAULT = new Options();
        /** Write the template's air (false: air keeps whatever the world has there, like 1.20 block_ignore air). */
        public boolean placeAir = false;
        /** Clear the world's blocks inside the bounding box above {@link #groundLayer} where the template has air (1.20 beard_box). */
        public boolean clearBox = false;
        /** Template layer standing on the ground; blocks under it are filled down to solid ground (beard). -1 = none. */
        public int groundLayer = -1;
        /** How deep the beard goes at most. */
        public int beardDepth = 12;
        public boolean spawnEntities = true;
        /** Modern block ids not placed at all (1.20 block_ignore processor), e.g. "minecraft:structure_block". */
        public final java.util.Set<String> ignore = new java.util.HashSet<>();

        public Options placeAir(boolean v) { placeAir = v; return this; }
        public Options clearBox(boolean v) { clearBox = v; return this; }
        public Options beard(int layer, int depth) { groundLayer = layer; beardDepth = depth; return this; }
        public Options entities(boolean v) { spawnEntities = v; return this; }
        public Options ignore(String... modernIds) { for (String id : modernIds) ignore.add(id.contains(":") ? id : "minecraft:" + id); return this; }
    }

    /** Called for every tile entity the template has, after the default handling (loot, items, bed colour). */
    public interface TileHook { void apply(World w, BlockPos p, TileEntity te, NBTTagCompound modernNbt, Random rand); }

    /** Makes an entity from its modern NBT; return null to skip. Position/rotation are set afterwards. */
    public interface EntityFactory { @Nullable Entity create(World w, NBTTagCompound modernNbt, Random rand); }

    private static final List<TileHook> TILE_HOOKS = new ArrayList<>();
    private static final Map<String, EntityFactory> ENTITY_FACTORIES = new ConcurrentHashMap<>();
    /** modern villager profession id -> 1.12 profession registry name */
    private static final Map<String, String> PROFESSIONS = new ConcurrentHashMap<>();

    static {
        String[][] p = {{"farmer", "farmer"}, {"fisherman", "farmer"}, {"shepherd", "farmer"}, {"fletcher", "farmer"},
                {"librarian", "librarian"}, {"cartographer", "librarian"}, {"cleric", "priest"}, {"armorer", "smith"},
                {"weaponsmith", "smith"}, {"toolsmith", "smith"}, {"mason", "smith"}, {"butcher", "butcher"},
                {"leatherworker", "butcher"}, {"nitwit", "nitwit"}};
        for (String[] e : p) PROFESSIONS.put("minecraft:" + e[0], "minecraft:" + e[1]);
    }

    public static void addTileHook(TileHook h) { TILE_HOOKS.add(h); }

    /** Entity factory for a modern entity id (e.g. "mymod:cultist"). */
    public static void registerEntity(String modernId, EntityFactory f) { ENTITY_FACTORIES.put(modernId, f); }

    /** Maps a modern villager profession id to a 1.12 one (registry name); same id is tried first. */
    public static void mapProfession(String modernId, String profession12) { PROFESSIONS.put(modernId, profession12); }

    private ModernTemplate(NBTTagCompound nbt) {
        NBTTagList size = nbt.getTagList("size", 3);
        sizeX = size.getIntAt(0);
        sizeY = size.getIntAt(1);
        sizeZ = size.getIntAt(2);
        NBTTagList pal = nbt.hasKey("palette", 9) ? nbt.getTagList("palette", 10)
                : (NBTTagList) nbt.getTagList("palettes", 9).get(0);
        palette = new ModernBlockStates.Resolved[pal.tagCount()];
        paletteNames = new String[pal.tagCount()];
        for (int i = 0; i < palette.length; i++) {
            NBTTagCompound e = pal.getCompoundTagAt(i);
            Map<String, String> props = new HashMap<>();
            NBTTagCompound pr = e.getCompoundTag("Properties");
            for (String k : pr.getKeySet()) props.put(k, pr.getString(k));
            paletteNames[i] = e.getString("Name");
            palette[i] = ModernBlockStates.resolve(e.getString("Name"), props);
        }
        NBTTagList blocks = nbt.getTagList("blocks", 10);
        pos = new int[blocks.tagCount() * 3];
        state = new int[blocks.tagCount()];
        tileNbt = new NBTTagCompound[blocks.tagCount()];
        for (int i = 0; i < blocks.tagCount(); i++) {
            NBTTagCompound b = blocks.getCompoundTagAt(i);
            NBTTagList p = b.getTagList("pos", 3);
            pos[i * 3] = p.getIntAt(0);
            pos[i * 3 + 1] = p.getIntAt(1);
            pos[i * 3 + 2] = p.getIntAt(2);
            state[i] = b.getInteger("state");
            if (b.hasKey("nbt", 10)) tileNbt[i] = b.getCompoundTag("nbt");
        }
        NBTTagList ents = nbt.getTagList("entities", 10);
        for (int i = 0; i < ents.tagCount(); i++) entities.add(ents.getCompoundTagAt(i));
    }

    /** Reads data/&lt;ns&gt;/structures/&lt;path&gt;.nbt from the original jar of {@code portModId}; null if missing. Cached. */
    @Nullable
    public static ModernTemplate load(String portModId, String ns, String path) {
        String key = portModId + "|" + ns + ":" + path;
        ModernTemplate t = CACHE.get(key);
        if (t != null) return t;
        byte[] data = OriginalModAssets.readOriginal(portModId, "data/" + ns + "/structures/" + path + ".nbt");
        if (data == null) {
            LOG.warn("Structure {}:{} not found in the original of {}", ns, path, portModId);
            return null;
        }
        try {
            t = new ModernTemplate(CompressedStreamTools.readCompressed(new ByteArrayInputStream(data)));
        } catch (IOException e) {
            LOG.error("Could not read structure {}:{}", ns, path, e);
            return null;
        }
        ModernLoot.source(ns, portModId);
        CACHE.put(key, t);
        return t;
    }

    /** Size along x/z after rotation. */
    public int rotatedSizeX(Rotation r) { return r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90 ? sizeZ : sizeX; }

    public int rotatedSizeZ(Rotation r) { return r == Rotation.CLOCKWISE_90 || r == Rotation.COUNTERCLOCKWISE_90 ? sizeX : sizeZ; }

    /**
     * Template position -> world position. {@code origin} is the min corner of the rotated footprint (the template is
     * rotated in place, so the structure always covers origin..origin+rotatedSize).
     */
    public BlockPos transform(BlockPos origin, Rotation r, int x, int y, int z) {
        int tx, tz;
        switch (r) {
            case CLOCKWISE_90: tx = sizeZ - 1 - z; tz = x; break;
            case CLOCKWISE_180: tx = sizeX - 1 - x; tz = sizeZ - 1 - z; break;
            case COUNTERCLOCKWISE_90: tx = z; tz = sizeX - 1 - x; break;
            default: tx = x; tz = z;
        }
        return origin.add(tx, y, tz);
    }

    private Vec3d transform(BlockPos origin, Rotation r, double x, double y, double z) {
        double tx, tz;
        switch (r) {
            case CLOCKWISE_90: tx = sizeZ - z; tz = x; break;
            case CLOCKWISE_180: tx = sizeX - x; tz = sizeZ - z; break;
            case COUNTERCLOCKWISE_90: tx = z; tz = sizeX - x; break;
            default: tx = x; tz = z;
        }
        return new Vec3d(origin.getX() + tx, origin.getY() + y, origin.getZ() + tz);
    }

    /** Places the template; works inside and outside staged generation jobs. */
    public void place(World w, BlockPos origin, Rotation rot, Options o, Random rand) {
        Mirror mirror = Mirror.NONE;
        if (o.clearBox) {
            boolean[] solid = new boolean[sizeX * sizeY * sizeZ];
            for (int i = 0; i < state.length; i++) {
                ModernBlockStates.Resolved r = palette[state[i]];
                if (r != null && r.state.getBlock() != Blocks.AIR)
                    solid[(pos[i * 3 + 1] * sizeZ + pos[i * 3 + 2]) * sizeX + pos[i * 3]] = true;
            }
            int from = Math.max(0, o.groundLayer + 1);
            for (int y = from; y < sizeY; y++) for (int z = 0; z < sizeZ; z++) for (int x = 0; x < sizeX; x++) {
                if (solid[(y * sizeZ + z) * sizeX + x]) continue;
                BlockPos p = transform(origin, rot, x, y, z);
                if (StagedWorld.getState(w, p).getMaterial() != Material.AIR) StagedWorld.setState(w, p, Blocks.AIR.getDefaultState(), 2);
            }
        }
        for (int i = 0; i < state.length; i++) {
            ModernBlockStates.Resolved r = palette[state[i]];
            if (r == null || r.state == null) continue;
            if (!o.placeAir && r.state.getBlock() == Blocks.AIR) continue;
            if (!o.ignore.isEmpty() && o.ignore.contains(paletteNames[state[i]])) continue;
            int x = pos[i * 3], y = pos[i * 3 + 1], z = pos[i * 3 + 2];
            BlockPos p = transform(origin, rot, x, y, z);
            IBlockState s = r.state.withMirror(mirror).withRotation(rot);
            StagedWorld.setState(w, p, s, 2);
            if (y == o.groundLayer && o.groundLayer >= 0) beard(w, p, s, o.beardDepth);
        }
        for (int i = 0; i < state.length; i++) {
            ModernBlockStates.Resolved r = palette[state[i]];
            if (r == null || r.state == null || (tileNbt[i] == null && r.tileInit == null)) continue;
            if (!o.ignore.isEmpty() && o.ignore.contains(paletteNames[state[i]])) continue;
            BlockPos p = transform(origin, rot, pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2]);
            TileEntity te = StagedWorld.getTileEntity(w, p.getX(), p.getY(), p.getZ());
            if (te == null) continue;
            if (r.tileInit != null) r.tileInit.accept(te);
            NBTTagCompound nbt = tileNbt[i] == null ? new NBTTagCompound() : tileNbt[i];
            if (te instanceof IInventory) {
                IInventory inv = (IInventory) te;
                if (nbt.hasKey("LootTable", 8)) {
                    long seed = nbt.hasKey("LootTableSeed") ? nbt.getLong("LootTableSeed") : rand.nextLong();
                    ModernLoot.fill(w, nbt.getString("LootTable"), inv, new Random(seed == 0 ? rand.nextLong() : seed));
                } else if (nbt.hasKey("Items", 9)) {
                    NBTTagList items = nbt.getTagList("Items", 10);
                    for (int k = 0; k < items.tagCount(); k++) {
                        NBTTagCompound it = items.getCompoundTagAt(k);
                        int slot = it.getByte("Slot") & 255;
                        if (slot < inv.getSizeInventory()) inv.setInventorySlotContents(slot, ModernItems.fromModernNbt(it));
                    }
                }
            }
            for (TileHook h : TILE_HOOKS) h.apply(w, p, te, nbt, rand);
        }
        if (o.spawnEntities) for (NBTTagCompound e : entities) spawn(w, origin, rot, e, rand);
    }

    private static void beard(World w, BlockPos top, IBlockState s, int depth) {
        IBlockState fill = s.getBlock() == Blocks.GRASS ? Blocks.DIRT.getDefaultState() : s;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(top);
        for (int d = 0; d < depth && p.getY() > 1; d++) {
            p.setY(p.getY() - 1);
            IBlockState cur = StagedWorld.getState(w, p);
            Material m = cur.getMaterial();
            if (m.blocksMovement() && m != Material.LEAVES && m != Material.WOOD && m != Material.PLANTS) break;
            StagedWorld.setState(w, p.toImmutable(), fill, 2);
        }
    }

    private void spawn(World w, BlockPos origin, Rotation rot, NBTTagCompound e, Random rand) {
        NBTTagCompound nbt = e.getCompoundTag("nbt");
        NBTTagList bp = e.getTagList("pos", 6);
        if (bp.tagCount() < 3) return;
        String id = nbt.getString("id");
        Entity ent;
        EntityFactory f = ENTITY_FACTORIES.get(id);
        if (f != null) ent = f.create(w, nbt, rand);
        else if (id.equals("minecraft:villager")) ent = villager(w, nbt, rand);
        else {
            ent = EntityList.createEntityByIDFromName(new ResourceLocation(id), w);
            if (ent instanceof EntityLiving) ((EntityLiving) ent).enablePersistence();
        }
        if (ent == null) return;
        Vec3d v = transform(origin, rot, bp.getDoubleAt(0), bp.getDoubleAt(1), bp.getDoubleAt(2));
        float yaw = 0;
        NBTTagList r = nbt.getTagList("Rotation", 5);
        if (r.tagCount() > 0) yaw = r.getFloatAt(0);
        yaw += rot.ordinal() * 90f;
        ent.setLocationAndAngles(v.x, v.y, v.z, yaw, 0);
        ent.setRotationYawHead(yaw);
        if (nbt.hasKey("CustomName", 8)) {
            String n = nbt.getString("CustomName");
            try {
                n = net.minecraft.util.text.ITextComponent.Serializer.jsonToComponent(n).getUnformattedText();
            } catch (RuntimeException ignored) {}
            ent.setCustomNameTag(n);
        }
        if (nbt.getBoolean("NoAI") && ent instanceof EntityLiving) ((EntityLiving) ent).setNoAI(true);
        if (nbt.getBoolean("PersistenceRequired") && ent instanceof EntityLiving) ((EntityLiving) ent).enablePersistence();
        StagedWorld.spawnEntity(w, ent);
    }

    /** A 1.12 villager for a modern villager NBT (VillagerData.profession mapped, level kept as career level). */
    public static EntityVillager villager(World w, NBTTagCompound nbt, Random rand) {
        EntityVillager v = new EntityVillager(w);
        NBTTagCompound data = nbt.getCompoundTag("VillagerData");
        String prof = data.getString("profession");
        VillagerRegistry.VillagerProfession p = null;
        if (!prof.isEmpty() && !prof.equals("minecraft:none")) {
            String mapped = PROFESSIONS.getOrDefault(prof, prof);
            p = ForgeRegistries.VILLAGER_PROFESSIONS.getValue(new ResourceLocation(mapped));
            if (p == null) p = ForgeRegistries.VILLAGER_PROFESSIONS.getValue(new ResourceLocation(prof));
        }
        if (p != null) v.setProfession(p);
        else VillagerRegistry.setRandomProfession(v, rand);
        return v;
    }
}
