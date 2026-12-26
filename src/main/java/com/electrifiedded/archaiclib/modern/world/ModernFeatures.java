package com.electrifiedded.archaiclib.modern.world;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraftforge.fml.common.IWorldGenerator;
import net.minecraftforge.fml.common.registry.GameRegistry;

import java.util.Random;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * 1.18+ placed features added by a biome modifier ("forge:add_features"), as a 1.12 world generator.
 * Covers the common MCreator chain: rarity_filter / count -> in_square -> heightmap -> biome -> simple_block.
 * <pre>
 * ModernFeatures.simpleBlock((w, r) -&gt; CORPSE.getDefaultState()).rarity(17).oceanFloor()
 *         .biomes(b -&gt; BiomeDictionary.hasType(b, CONIFEROUS)).register();
 * </pre>
 * Positions are taken inside the 1.12 population window (chunk origin + 8), so nothing spills into unloaded chunks.
 */
public final class ModernFeatures {
    private ModernFeatures() {}

    public static Scatter simpleBlock(BiFunction<World, Random, IBlockState> state) { return new Scatter(state); }

    public static final class Scatter implements IWorldGenerator {
        final BiFunction<World, Random, IBlockState> state;
        int rarity = 1, count = 1, weight = 10;
        boolean oceanFloor;
        Predicate<Biome> biomes = b -> true;
        Predicate<World> worlds = w -> w.provider.getDimension() == 0;
        BooleanSupplier enabled = () -> true;
        Placer placer;

        Scatter(BiFunction<World, Random, IBlockState> state) { this.state = state; }

        /** rarity_filter chance: placed in 1 of {@code n} chunks */
        public Scatter rarity(int n) { rarity = Math.max(1, n); return this; }

        /** count placement modifier */
        public Scatter count(int n) { count = Math.max(1, n); return this; }

        /** heightmap OCEAN_FLOOR(_WG): first solid block, fluids skipped; default is WORLD_SURFACE (fluids stop it) */
        public Scatter oceanFloor() { oceanFloor = true; return this; }

        public Scatter biomes(Predicate<Biome> p) { biomes = p; return this; }

        public Scatter worlds(Predicate<World> p) { worlds = p; return this; }

        public Scatter enabled(BooleanSupplier s) { enabled = s; return this; }

        public Scatter weight(int w) { weight = w; return this; }

        /** Custom placement instead of simple_block's "air/replaceable and canPlaceBlockAt" rule. */
        public Scatter placer(Placer p) { placer = p; return this; }

        public Scatter register() {
            GameRegistry.registerWorldGenerator(this, weight);
            return this;
        }

        @Override
        public void generate(Random rand, int cx, int cz, World w, IChunkGenerator gen, IChunkProvider prov) {
            if (w.isRemote || !enabled.getAsBoolean() || !worlds.test(w)) return;
            if (rand.nextInt(rarity) != 0) return;
            for (int i = 0; i < count; i++) {
                int x = cx * 16 + 8 + rand.nextInt(16), z = cz * 16 + 8 + rand.nextInt(16);
                BlockPos p = new BlockPos(x, surface(w, x, z, oceanFloor), z);
                if (p.getY() <= 0 || p.getY() > 255) continue;
                if (!biomes.test(w.getBiome(p))) continue;
                IBlockState s = state.apply(w, rand);
                if (s == null) continue;
                if (placer != null) { placer.place(w, p, s, rand); continue; }
                IBlockState at = w.getBlockState(p);
                if ((at.getMaterial() == Material.AIR || at.getBlock().isReplaceable(w, p)) && s.getBlock().canPlaceBlockAt(w, p))
                    w.setBlockState(p, s, 2);
            }
        }
    }

    /** Veins in the stone of the overworld, like the 1.20 "ore" feature with count and a uniform height. */
    public static void ore(java.util.function.Supplier<IBlockState> ore, int size, int count, int minY, int maxY, BooleanSupplier enabled) {
        GameRegistry.registerWorldGenerator((rand, cx, cz, w, gen, prov) -> {
            if (w.isRemote || w.provider.getDimension() != 0 || !enabled.getAsBoolean()) return;
            net.minecraft.world.gen.feature.WorldGenMinable vein = new net.minecraft.world.gen.feature.WorldGenMinable(ore.get(), size);
            // the vein itself adds 8 to x and z
            for (int i = 0; i < count; i++) vein.generate(w, rand, new BlockPos(cx * 16 + rand.nextInt(16), minY + rand.nextInt(maxY - minY + 1), cz * 16 + rand.nextInt(16)));
        }, 10);
    }

    public interface Placer { void place(World w, BlockPos p, IBlockState s, Random rand); }

    /** y of the first free block above the surface: WORLD_SURFACE stops at fluids, OCEAN_FLOOR goes through them. */
    public static int surface(World w, int x, int z, boolean oceanFloor) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, Math.min(w.getHeight(x, z) + 1, 255), z);
        while (p.getY() > 0) {
            Material m = w.getBlockState(p).getMaterial();
            if (m.blocksMovement() || !oceanFloor && m.isLiquid()) return p.getY() + 1;
            p.setY(p.getY() - 1);
        }
        return 0;
    }
}
