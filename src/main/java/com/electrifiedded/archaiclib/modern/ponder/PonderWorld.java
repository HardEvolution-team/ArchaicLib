/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import com.electrifiedded.archaiclib.modern.world.IRelayWorld;
import net.minecraft.block.BlockEventData;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.*;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.*;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.IChunkProvider;
import org.apache.logging.log4j.*;

import javax.annotation.Nullable;
import java.util.*;

/**
 * The small world of a scene. It keeps blocks and their data as the newer version knows them and shows them on two sides
 * as the game has them: tiles that work by themselves do so on {@link #server}, {@link #client} is what is drawn.
 */
public final class PonderWorld {
    static final Logger LOG = LogManager.getLogger("ArchaicLib/Ponder");
    public final Shown client, server;
    @Nullable PonderScene scene;
    public BlockPos size = BlockPos.ORIGIN;
    private final Map<BlockPos, PonderBlock> blocks = new HashMap<>(), firstBlocks = new HashMap<>();
    private final Map<BlockPos, NBTTagCompound> data = new HashMap<>(), firstData = new HashMap<>();
    final Map<BlockPos, Integer> breaking = new HashMap<>();
    public final List<Entity> entities = new ArrayList<>();
    final ParticleManager particles;
    @Nullable private Selection mask;
    private boolean moving;
    int time;
    final Set<String> broken = new HashSet<>();
    final Set<BlockPos> undrawn = new HashSet<>();

    public PonderWorld(World real) {
        client = new Shown(real, true);
        server = new Shown(real, false);
        particles = new ParticleManager(client, Minecraft.getMinecraft().getTextureManager());
    }

    // ---- blocks ----

    void load(NBTTagCompound t) {
        NBTTagList s = t.getTagList("size", 3), palette = t.getTagList("palette", 10);
        size = new BlockPos(s.getIntAt(0), s.getIntAt(1), s.getIntAt(2));
        for (NBTBase b : t.getTagList("blocks", 10)) {
            NBTTagCompound n = (NBTTagCompound) b;
            NBTTagList p = n.getTagList("pos", 3);
            BlockPos at = new BlockPos(p.getIntAt(0), p.getIntAt(1), p.getIntAt(2));
            PonderBlock k = PonderBlock.read(palette.getCompoundTagAt(n.getInteger("state")));
            if (k.isAir()) continue;
            firstBlocks.put(at, k);
            firstData.put(at, n.getCompoundTag("nbt"));
        }
    }

    public boolean inside(BlockPos p) { return p.getX() >= 0 && p.getY() >= 0 && p.getZ() >= 0 && p.getX() < size.getX() && p.getY() < size.getY() && p.getZ() < size.getZ(); }

    public PonderBlock block(BlockPos p) { return blocks.getOrDefault(p, PonderBlock.AIR); }
    /** data of the block as the newer version saves it; empty if it has none. Change it with {@link #edit} */
    public NBTTagCompound data(BlockPos p) { NBTTagCompound t = data.get(p); return t == null ? new NBTTagCompound() : t; }

    void restore() {
        entities.clear();
        breaking.clear();
        undrawn.clear();
        blocks.clear();
        data.clear();
        client.wipe();
        server.wipe();
        particles.clearEffects(client);
        time = 0;
        blocks.putAll(firstBlocks);
        firstData.forEach((p, t) -> data.put(p, t.copy()));
        blocks.forEach((p, b) -> { client.blocks.put(p, b.state()); server.blocks.put(p, b.state()); });
        for (BlockPos p : new ArrayList<>(blocks.keySet())) tiles(p, null);
        PonderIndex.BRIDGES.values().forEach(b -> b.restored(this));
    }
    void restore(Selection s) {
        for (BlockPos q : s) {
            BlockPos p = q.toImmutable();
            if (!firstBlocks.containsKey(p)) continue;
            data.put(p, firstData.get(p).copy());
            blocks.put(p, firstBlocks.get(p));
            show(p, true);
        }
        PonderIndex.BRIDGES.values().forEach(b -> b.restored(this));
        redraw();
    }

    public void set(BlockPos q, PonderBlock b) {
        BlockPos p = q.toImmutable();
        PonderBlock was = block(p);
        if (b.isAir()) blocks.remove(p); else blocks.put(p, b);
        boolean fresh = !was.name.equals(b.name);
        if (fresh) data.remove(p);
        show(p, fresh);
    }
    private void show(BlockPos p, boolean fresh) {
        IBlockState s = block(p).state();
        boolean other = client.blocks.getOrDefault(p, Blocks.AIR.getDefaultState()).getBlock() != s.getBlock();
        for (Shown w : both()) {
            if (s.getBlock() == Blocks.AIR) w.blocks.remove(p); else w.blocks.put(p, s);
            TileEntity t = w.tiles.get(p);
            if (t != null) t.updateContainingBlockInfo();
        }
        if (fresh || other) tiles(p, null);
        else if (client.tiles.containsKey(p)) bridge(p, data(p));
    }

    /** a change of the data by a scene */
    public void edit(BlockPos q, java.util.function.Consumer<NBTTagCompound> change) {
        BlockPos p = q.toImmutable();
        NBTTagCompound before = data(p).copy();
        change.accept(data.computeIfAbsent(p, k -> new NBTTagCompound()));
        bridge(p, before);
    }

    private Shown[] both() { return new Shown[]{server, client}; }

    /** the tile that knows what happens here: the working one if there is one */
    @Nullable public TileEntity tile(BlockPos p) { TileEntity t = server.tiles.get(p); return t != null ? t : client.tiles.get(p); }
    /** the tile of both sides */
    public void eachTile(BlockPos p, java.util.function.Consumer<TileEntity> fn) { for (Shown w : both()) { TileEntity t = w.tiles.get(p); if (t != null) guarded(p, "change", () -> fn.accept(t)); } }

    private void tiles(BlockPos p, @Nullable NBTTagCompound before) {
        PonderBlock b = block(p);
        IBlockState s = b.state();
        PonderBridge g = PonderIndex.bridge(b.name);
        for (Shown w : both()) {
            TileEntity old = w.tiles.remove(p);
            if (old != null) guarded(p, "remove", old::invalidate);
            if (!s.getBlock().hasTileEntity(s)) continue;
            guarded(p, "make", () -> {
                TileEntity t = s.getBlock().createTileEntity(w, s);
                if (t == null || !w.isRemote && (g == null || !g.works(t))) return;
                t.setWorld(w);
                t.setPos(p);
                w.tiles.put(p, t);
            });
        }
        bridge(p, before);
    }
    private void bridge(BlockPos p, @Nullable NBTTagCompound before) {
        PonderBlock b = block(p);
        PonderBridge g = PonderIndex.bridge(b.name);
        if (g != null) eachTile(p, t -> g.load(this, p, b, before, data(p), t));
    }

    private void guarded(BlockPos p, String what, Runnable r) {
        try { r.run(); }
        catch (RuntimeException | LinkageError e) { if (broken.add(block(p).name + what)) LOG.warn("{} at {} cannot {} in a scene", block(p), p, what, e); }
    }

    public java.util.List<BlockPos> tilePositions() { return new ArrayList<>(client.tiles.keySet()); }
    public void redraw() { if (scene != null) scene.redraw(); }

    void setMask(@Nullable Selection s) { mask = s; }

    // ---- life ----

    /** @param shown blocks that are part of the scene now: only those live */
    void tick(java.util.function.Predicate<BlockPos> shown) {
        time++;
        moving = true;
        for (Shown w : both()) for (TileEntity t : new ArrayList<>(w.tiles.values())) {
            BlockPos p = t.getPos();
            if (t instanceof ITickable && w.tiles.get(p) == t && shown.test(p)) guarded(p, "tick", ((ITickable) t)::update);
        }
        for (Shown w : both()) w.events();
        for (Entity e : new ArrayList<>(entities)) {
            try {
                e.lastTickPosX = e.posX; e.lastTickPosY = e.posY; e.lastTickPosZ = e.posZ;
                e.prevRotationYaw = e.rotationYaw; e.prevRotationPitch = e.rotationPitch;
                e.ticksExisted++;
                e.onUpdate();
            } catch (RuntimeException x) { LOG.warn("{} cannot live in a scene", e, x); e.setDead(); }
            if (e.posY <= -.5) e.setDead();
        }
        entities.removeIf(e -> e.isDead);
        particles.updateEffects();
        moving = false;
    }

    public void add(Entity e) { e.setWorld(client); if (e instanceof EntityItem) ((EntityItem) e).setInfinitePickupDelay(); entities.add(e); }

    public void addParticle(@Nullable Particle p) { if (p != null) particles.addEffect(p); }

    /** the bits that fly off a block */
    void crumbs(BlockPos p) { IBlockState s = client.getBlockState(p); if (s.getBlock() != Blocks.AIR) particles.addBlockDestroyEffects(p, s); }

    /** One side. Nothing outside of the scene hears of it. */
    public final class Shown extends World implements IRelayWorld {
        private final World real;
        final Map<BlockPos, IBlockState> blocks = new HashMap<>();
        final Map<BlockPos, TileEntity> tiles = new LinkedHashMap<>();
        private final List<BlockEventData> events = new ArrayList<>();

        Shown(World real, boolean client) {
            super(real.getSaveHandler(), real.getWorldInfo(), real.provider, new Profiler(), client);
            this.real = real;
            addEventListener(new Ears());
        }
        public PonderWorld ponder() { return PonderWorld.this; }
        void wipe() { for (TileEntity t : tiles.values()) { try { t.invalidate(); } catch (RuntimeException e) { LOG.debug("tile", e); } } tiles.clear(); blocks.clear(); events.clear(); }

        @Override
        public void relay(TileEntity t) {
            if (isRemote) return;
            TileEntity c = client.tiles.get(t.getPos());
            net.minecraft.network.play.server.SPacketUpdateTileEntity p = c == null || c.getClass() != t.getClass() ? null : t.getUpdatePacket();
            if (p != null) c.onDataPacket(null, new net.minecraft.network.play.server.SPacketUpdateTileEntity(t.getPos(), 0, p.getNbtCompound().copy()));
        }
        @Override public void particle(Object p) { addParticle((Particle) p); }
        void events() {
            List<BlockEventData> l = new ArrayList<>(events);
            events.clear();
            for (BlockEventData d : l) guarded(d.getPosition(), "hear", () -> {
                if (getBlockState(d.getPosition()).getBlock() != d.getBlock()) return;
                boolean heard = getBlockState(d.getPosition()).onBlockEventReceived(this, d.getPosition(), d.getEventID(), d.getEventParameter());
                if (heard && !isRemote) client.addBlockEvent(d.getPosition(), d.getBlock(), d.getEventID(), d.getEventParameter());
            });
        }

        @Override
        public IBlockState getBlockState(BlockPos p) {
            // what falls goes on through the plate
            if (mask != null && !mask.test(p) || moving && p.getY() < 0) return Blocks.AIR.getDefaultState();
            return blocks.getOrDefault(p, Blocks.AIR.getDefaultState());
        }
        @Override public boolean isAirBlock(BlockPos p) { return getBlockState(p).getBlock() == Blocks.AIR; }
        @Nullable @Override public TileEntity getTileEntity(BlockPos p) { return tiles.get(p); }
        /** by a working tile */
        @Override
        public boolean setBlockState(BlockPos q, IBlockState s, int f) {
            BlockPos p = q.toImmutable();
            if (getBlockState(p) == s || getBlockState(p).getBlock() != s.getBlock()) return false;
            for (Shown w : both()) { w.blocks.put(p, s); TileEntity t = w.tiles.get(p); if (t != null) t.updateContainingBlockInfo(); }
            redraw();
            return true;
        }
        @Override public boolean setBlockState(BlockPos p, IBlockState s) { return setBlockState(p, s, 3); }
        @Override public boolean setBlockToAir(BlockPos p) { return false; }
        @Override public boolean destroyBlock(BlockPos p, boolean d) { return false; }
        @Override public void setTileEntity(BlockPos p, @Nullable TileEntity t) {}
        @Override public void removeTileEntity(BlockPos p) {}
        @Override public void markChunkDirty(BlockPos p, TileEntity t) {}
        @Override public void updateComparatorOutputLevel(BlockPos p, net.minecraft.block.Block b) {}
        @Override public void notifyBlockUpdate(BlockPos p, IBlockState a, IBlockState b, int f) { TileEntity t = tiles.get(p); if (t != null) relay(t); redraw(); }
        @Override public void notifyNeighborsOfStateChange(BlockPos p, net.minecraft.block.Block b, boolean o) {}
        @Override public void notifyNeighborsOfStateExcept(BlockPos p, net.minecraft.block.Block b, EnumFacing f) {}
        @Override public void neighborChanged(BlockPos p, net.minecraft.block.Block b, BlockPos from) {}
        @Override public void scheduleUpdate(BlockPos p, net.minecraft.block.Block b, int d) {}
        @Override public void updateBlockTick(BlockPos p, net.minecraft.block.Block b, int d, int o) {}
        @Override public void scheduleBlockUpdate(BlockPos p, net.minecraft.block.Block b, int d, int o) {}
        @Override public void addBlockEvent(BlockPos p, net.minecraft.block.Block b, int i, int j) { events.add(new BlockEventData(p.toImmutable(), b, i, j)); }
        @Override public void markBlockRangeForRenderUpdate(BlockPos a, BlockPos b) { redraw(); }
        @Override public void markBlockRangeForRenderUpdate(int a, int b, int c, int d, int e, int f) { redraw(); }
        @Override public boolean checkLight(BlockPos p) { return false; }
        @Override public boolean checkLightFor(EnumSkyBlock t, BlockPos p) { return false; }

        @Override public int getCombinedLight(BlockPos p, int least) { return 0xF000F0; }
        @Override public int getLight(BlockPos p) { return 15; }
        @Override public int getLight(BlockPos p, boolean n) { return 15; }
        @Override public int getLightFor(EnumSkyBlock t, BlockPos p) { return 15; }
        @Override public int getLightFromNeighborsFor(EnumSkyBlock t, BlockPos p) { return 15; }
        @Override public float getLightBrightness(BlockPos p) { return 1; }
        @Override public Biome getBiome(BlockPos p) { return Biomes.PLAINS; }
        @Override public Biome getBiomeForCoordsBody(BlockPos p) { return Biomes.PLAINS; }
        @Override public boolean canSeeSky(BlockPos p) { return true; }
        @Override public int getHeight(int x, int z) { return size.getY(); }
        @Override public BlockPos getHeight(BlockPos p) { return new BlockPos(p.getX(), size.getY(), p.getZ()); }
        @Override public boolean isRainingAt(BlockPos p) { return false; }
        @Override public float getRainStrength(float d) { return 0; }

        @Override public boolean isSideSolid(BlockPos p, EnumFacing f) { return isSideSolid(p, f, false); }
        @Override public boolean isSideSolid(BlockPos p, EnumFacing f, boolean d) { return getBlockState(p).isSideSolid(this, p, f); }
        @Override public boolean isBlockLoaded(BlockPos p) { return true; }
        @Override public boolean isBlockLoaded(BlockPos p, boolean e) { return true; }
        @Override public boolean isAreaLoaded(BlockPos a, BlockPos b, boolean e) { return true; }
        @Override public boolean isAreaLoaded(BlockPos p, int r) { return true; }
        @Override public boolean isAreaLoaded(BlockPos p, int r, boolean e) { return true; }
        @Override protected boolean isChunkLoaded(int x, int z, boolean e) { return true; }
        @Override protected IChunkProvider createChunkProvider() { return null; }
        @Override public net.minecraft.world.chunk.Chunk getChunk(int x, int z) { return new net.minecraft.world.chunk.EmptyChunk(this, x, z); }
        @Override public long getTotalWorldTime() { return time; }
        @Override public long getWorldTime() { return 6000; }
        @Override public net.minecraft.scoreboard.Scoreboard getScoreboard() { return real.getScoreboard(); }
        @Nullable @Override public net.minecraft.world.storage.MapStorage getMapStorage() { return real.getMapStorage(); }
        @Override public net.minecraft.world.storage.MapStorage getPerWorldStorage() { return real.getPerWorldStorage(); }

        @Override public boolean spawnEntity(Entity e) { add(e); return true; }
        @Override public void removeEntity(Entity e) { e.setDead(); }
        @Nullable @Override public Entity getEntityByID(int id) { return null; }
        @SuppressWarnings("unchecked")
        @Override
        public <T extends Entity> List<T> getEntitiesWithinAABB(Class<? extends T> k, AxisAlignedBB b, @Nullable com.google.common.base.Predicate<? super T> f) {
            List<T> l = new ArrayList<>();
            // things of the scene lie where the scene puts them
            if (isRemote) for (Entity e : entities) if (k.isInstance(e) && !e.isDead && e.getEntityBoundingBox().intersects(b) && (f == null || f.apply((T) e))) l.add((T) e);
            return l;
        }
        @Override public List<Entity> getEntitiesInAABBexcluding(@Nullable Entity e, AxisAlignedBB b, @Nullable com.google.common.base.Predicate<? super Entity> f) { return new ArrayList<>(); }
        @Nullable @Override public EntityPlayer getClosestPlayer(double x, double y, double z, double d, @Nullable com.google.common.base.Predicate<Entity> f) { return null; }
        @Override public boolean isAnyPlayerWithinRangeAt(double x, double y, double z, double r) { return true; }

        @Override public void playSound(@Nullable EntityPlayer p, double x, double y, double z, SoundEvent s, SoundCategory c, float v, float t) {}
        @Override public void playSound(@Nullable EntityPlayer p, BlockPos b, SoundEvent s, SoundCategory c, float v, float t) {}
        @Override public void playSound(double x, double y, double z, SoundEvent s, SoundCategory c, float v, float t, boolean d) {}
        @Override public void playRecord(BlockPos p, @Nullable SoundEvent s) {}
        @Override public void playEvent(@Nullable EntityPlayer p, int type, BlockPos b, int d) { if (type == 2001) crumbs(b); }
        @Override public Explosion newExplosion(@Nullable Entity e, double x, double y, double z, float s, boolean f, boolean m) { return new Explosion(this, e, x, y, z, s, f, m); }
    }

    /** particles of vanilla reach a world this way */
    private final class Ears implements IWorldEventListener {
        @Override public void spawnParticle(int id, boolean far, double x, double y, double z, double a, double b, double c, int... p) { particles.spawnEffectParticle(id, x, y, z, a, b, c, p); }
        @Override public void spawnParticle(int id, boolean far, boolean few, double x, double y, double z, double a, double b, double c, int... p) { particles.spawnEffectParticle(id, x, y, z, a, b, c, p); }
        @Override public void notifyBlockUpdate(World w, BlockPos p, IBlockState a, IBlockState b, int f) {}
        @Override public void notifyLightSet(BlockPos p) {}
        @Override public void markBlockRangeForRenderUpdate(int a, int b, int c, int d, int e, int f) {}
        @Override public void playSoundToAllNearExcept(@Nullable EntityPlayer p, SoundEvent s, SoundCategory c, double x, double y, double z, float v, float t) {}
        @Override public void playRecord(SoundEvent s, BlockPos p) {}
        @Override public void onEntityAdded(Entity e) {}
        @Override public void onEntityRemoved(Entity e) {}
        @Override public void broadcastSound(int i, BlockPos p, int d) {}
        @Override public void playEvent(EntityPlayer p, int t, BlockPos b, int d) {}
        @Override public void sendBlockBreakProgress(int i, BlockPos p, int n) {}
    }

    /** a thing that falls */
    public EntityItem item(Vec3d at, Vec3d motion, ItemStack s) {
        EntityItem e = new EntityItem(client, at.x, at.y, at.z, s.copy());
        e.motionX = motion.x; e.motionY = motion.y; e.motionZ = motion.z;
        return e;
    }
}
