package com.electrifiedded.archaiclib.legacy.world;

import java.lang.reflect.Field;
import java.util.Random;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.gen.feature.WorldGenAbstractTree;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.ObfuscationReflectionHelper;

/**
 * Base for 1.7 {@code BiomeGenBase} subclasses. 1.7 code configured a biome by assigning fields after {@code super(id)}
 * ({@code this.temperature = 1.6F; this.heightVariation = 0.4F; this.topBlock = ...}); in 1.12 those fields are private
 * final and come from {@link Biome.BiomeProperties}. The setters here write them in place (reflection), so the 1.7
 * constructor body can stay as it is:
 * <pre>{@code this.temperature = 1.6F;  ->  setTemperature(1.6F);}</pre>
 * Also bridges the 1.7 method shapes: {@link #decorate(World, Random, int, int)} (chunk block x/z),
 * {@link #getTreeFeature17(Random)} (1.7 func_150567_a: its 1.12 SRG id is getRandomTreeFeature, so the name differs) and {@link #setBiomeName(String)}; {@link #setTopBlock}/{@link
 * #setFillerBlock} take plain blocks + meta.
 */
public class LegacyBiome extends Biome {

    private static final String[][] FIELDS = {
        { "biomeName", "field_76791_y" }, { "baseHeight", "field_76748_D" }, { "heightVariation", "field_76749_E" },
        { "temperature", "field_76750_F" }, { "rainfall", "field_76751_G" }, { "waterColor", "field_76759_H" },
        { "enableSnow", "field_76766_R" }, { "enableRain", "field_76765_S" } };

    public LegacyBiome(String name) {
        super(new BiomeProperties(name));
    }

    public LegacyBiome(BiomeProperties props) {
        super(props);
    }

    private static Field field(String mcp) {
        for (String[] f : FIELDS) if (f[0].equals(mcp)) {
            Field fl = ObfuscationReflectionHelper.findField(Biome.class, f[1]);
            fl.setAccessible(true); // instance final fields are writable once accessible
            return fl;
        }
        throw new IllegalArgumentException(mcp);
    }

    /** Writes one of the private final 1.12 Biome fields (names as in {@link #FIELDS}). */
    public static void setField(Biome b, String mcpName, Object value) {
        try {
            field(mcpName).set(b, value);
        } catch (IllegalAccessException e) {
            throw new RuntimeException("LegacyBiome: cannot set " + mcpName, e);
        }
    }

    public LegacyBiome setTemperature(float v) { setField(this, "temperature", v); return this; }
    public LegacyBiome setRainfall(float v) { setField(this, "rainfall", v); return this; }
    /** 1.7 {@code rootHeight}. */
    public LegacyBiome setRootHeight(float v) { setField(this, "baseHeight", v); return this; }
    public LegacyBiome setHeightVariation(float v) { setField(this, "heightVariation", v); return this; }
    public LegacyBiome setEnableSnow(boolean v) { setField(this, "enableSnow", v); return this; }
    public LegacyBiome setEnableRain(boolean v) { setField(this, "enableRain", v); return this; }
    public LegacyBiome setWaterColor(int v) { setField(this, "waterColor", v); return this; }
    /** 1.7 {@code setDisableRain()}. */
    public LegacyBiome setDisableRain() { return setEnableRain(false); }
    /** 1.7 {@code setBiomeName}: the name is stored raw (1.12 shows it untranslated in F3, like 1.7 did). */
    public LegacyBiome setBiomeName(String s) { setField(this, "biomeName", s); return this; }
    /** 1.7 {@code setHeight(new Height(root, variation))}. */
    public LegacyBiome setHeight(float root, float variation) { return setRootHeight(root).setHeightVariation(variation); }

    public LegacyBiome setTopBlock(Block b) { this.topBlock = b.getDefaultState(); return this; }
    @SuppressWarnings("deprecation")
    public LegacyBiome setTopBlock(Block b, int meta) { this.topBlock = b.getStateFromMeta(meta); return this; }
    public LegacyBiome setFillerBlock(Block b) { this.fillerBlock = b.getDefaultState(); return this; }
    @SuppressWarnings("deprecation")
    public LegacyBiome setFillerBlock(Block b, int meta) { this.fillerBlock = b.getStateFromMeta(meta); return this; }
    public Block getTopBlock() { return topBlock.getBlock(); }
    public Block getFillerBlock() { return fillerBlock.getBlock(); }
    public static IBlockState state(Block b) { return b == null ? null : b.getDefaultState(); }

    /** 1.7 {@code biomeID}. */
    public int biomeID() { return Biome.getIdForBiome(this); }

    @Override
    public final void decorate(World world, Random rand, BlockPos pos) {
        decorate(world, rand, pos.getX(), pos.getZ());
    }

    /** 1.7 decorate: x/z are the chunk's block origin. Override and call super for the vanilla decorator. */
    public void decorate(World world, Random rand, int x, int z) {
        super.decorate(world, rand, new BlockPos(x, 0, z));
    }

    @Override
    public final WorldGenAbstractTree getRandomTreeFeature(Random rand) {
        return getTreeFeature17(rand);
    }

    /** 1.7 tree picker {@code func_150567_a}. */
    public WorldGenAbstractTree getTreeFeature17(Random rand) {
        return super.getRandomTreeFeature(rand);
    }
}
