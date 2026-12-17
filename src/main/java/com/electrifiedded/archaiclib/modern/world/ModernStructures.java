package com.electrifiedded.archaiclib.modern.world;

import com.electrifiedded.archaiclib.world.ChunkStagedGen;
import com.electrifiedded.archaiclib.world.StagedWorld;
import net.minecraft.block.material.Material;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraftforge.fml.common.IWorldGenerator;
import net.minecraftforge.fml.common.registry.GameRegistry;

import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * 1.18+ data-driven structures (worldgen/structure + structure_set with random_spread placement) as a 1.12 world
 * generator. Start chunks are picked with the exact 1.20 random_spread math (same seed -> same chunk grid), the
 * template goes in with a random rotation at the MOTION_BLOCKING_NO_LEAVES surface, built by a lag-free
 * {@link ChunkStagedGen} job.
 * <pre>
 * ModernStructures.single("man", "man", "house").spread(60, 10, 1708580401)
 *     .biomes(b -> !BiomeDictionary.hasType(b, Type.WATER)).beardBox().register();
 * </pre>
 */
public final class ModernStructures {
    private ModernStructures() {}

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("ArchaicLib/ModernStructures");

    /** A structure made of one template (a jigsaw with size 1 and a single-element start pool). */
    public static Single single(String portModId, String ns, String path) { return new Single(portModId, ns, path); }

    /** 1.20 RandomSpreadStructurePlacement.getPotentialStructureChunk (linear spread). */
    public static boolean isStart(long worldSeed, int cx, int cz, int spacing, int separation, int salt, boolean triangular) {
        int rx = Math.floorDiv(cx, spacing), rz = Math.floorDiv(cz, spacing);
        Random r = new Random((long) rx * 341873128712L + (long) rz * 132897987541L + worldSeed + (long) salt);
        int k = spacing - separation;
        int ox = triangular ? (r.nextInt(k) + r.nextInt(k)) / 2 : r.nextInt(k);
        int oz = triangular ? (r.nextInt(k) + r.nextInt(k)) / 2 : r.nextInt(k);
        return rx * spacing + ox == cx && rz * spacing + oz == cz;
    }

    /** First y above the highest motion-blocking non-leaf block (works inside staged jobs). */
    public static int surface(World w, int x, int z) {
        int y = Math.min(StagedWorld.getHeightValue(w, x, z) + 1, 255);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
        while (p.getY() > 0) {
            Material m = StagedWorld.getState(w, p).getMaterial();
            if (m != Material.LEAVES && (m.blocksMovement() || m.isLiquid())) return p.getY() + 1;
            p.setY(p.getY() - 1);
        }
        return 0;
    }

    public static final class Single implements IWorldGenerator {
        final String port, ns, path;
        int spacing = 32, separation = 8, salt;
        boolean triangular;
        int yOffset;
        Predicate<Biome> biomes = b -> true;
        Predicate<World> worlds = w -> w.provider.getDimension() == 0;
        BooleanSupplier enabled = () -> true;
        final ModernTemplate.Options opts = new ModernTemplate.Options();

        Single(String port, String ns, String path) { this.port = port; this.ns = ns; this.path = path; }

        /** structure_set random_spread values. */
        public Single spread(int spacing, int separation, int salt) { this.spacing = spacing; this.separation = separation; this.salt = salt; return this; }

        public Single triangular() { triangular = true; return this; }

        /** Biome at the start chunk centre (1.20 "biomes" tag). */
        public Single biomes(Predicate<Biome> p) { biomes = p; return this; }

        public Single worlds(Predicate<World> p) { worlds = p; return this; }

        /** Config switch, checked for every chunk. */
        public Single enabled(BooleanSupplier s) { enabled = s; return this; }

        /** Shift relative to the surface (1.20 start_height; ground layer 0 sits in the surface block by default). */
        public Single yOffset(int dy) { yOffset = dy; return this; }

        /** 1.20 terrain_adaptation beard_box: terrain cleared inside the box, ground layer bearded down. */
        public Single beardBox() { opts.clearBox(true).beard(0, 12); return this; }

        /** 1.20 block_ignore processor: these modern block ids are never placed. */
        public Single ignore(String... modernIds) { opts.ignore(modernIds); return this; }

        public ModernTemplate.Options options() { return opts; }

        public Single register() {
            ChunkStagedGen.register();
            GameRegistry.registerWorldGenerator(this, 50);
            return this;
        }

        @Override
        public void generate(Random random, int cx, int cz, World w, IChunkGenerator gen, IChunkProvider prov) {
            if (w.isRemote || !enabled.getAsBoolean() || !worlds.test(w) || !w.getWorldInfo().isMapFeaturesEnabled()) return;
            if (!isStart(w.getSeed(), cx, cz, spacing, separation, salt, triangular)) return;
            Biome b = w.getBiomeProvider().getBiome(new BlockPos(cx * 16 + 8, 64, cz * 16 + 8));
            if (!biomes.test(b)) return;
            long seed = w.getSeed() ^ (cx * 341873128712L + cz * 132897987541L + salt);
            StagedWorld.submit(w, () -> build(w, cx, cz, new Random(seed)));
        }

        /** Builds the structure for start chunk cx,cz now (or staged when called inside a job). */
        public boolean build(World w, int cx, int cz, Random rand) {
            ModernTemplate t = ModernTemplate.load(port, ns, path);
            if (t == null) return false;
            Rotation rot = Rotation.values()[rand.nextInt(4)];
            int sx = t.rotatedSizeX(rot), sz = t.rotatedSizeZ(rot);
            int x0 = cx * 16, z0 = cz * 16;
            int y = surface(w, x0 + sx / 2, z0 + sz / 2) - 1 + yOffset;
            if (y < 2 || y + t.sizeY > 255) return false;
            t.place(w, new BlockPos(x0, y, z0), rot, opts, rand);
            LOG.info("Placed {}:{} at {} {} {} ({})", ns, path, x0, y, z0, rot);
            return true;
        }
    }
}
