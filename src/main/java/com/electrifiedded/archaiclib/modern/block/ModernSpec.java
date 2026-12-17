package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.util.BlockRenderLayer;

/**
 * 1.20 BlockBehaviour.Properties as one value: {@code ModernSpec.of(Material.ROCK, SoundType.STONE).strength(4, 6).tool("pickaxe", 0)}.
 * Every modern.block class takes one; {@link #applyTo} sets hardness, resistance, light, tool, slipperiness.
 */
public final class ModernSpec {
    public Material material;
    public MapColor color;
    public SoundType sound = SoundType.STONE;
    public float hardness = 0, resistance = 0, slipperiness = 0.6f;
    public int light;
    public String tool;
    public int toolLevel = -1;
    public boolean noCollision, randomTicks, replaceable, transparent;
    public BlockRenderLayer layer = BlockRenderLayer.SOLID;

    private ModernSpec(Material m, SoundType s) { material = m; sound = s; color = m.getMaterialMapColor(); }

    public static ModernSpec of(Material m, SoundType s) { return new ModernSpec(m, s); }

    public static ModernSpec stone() { return of(Material.ROCK, SoundType.STONE).strength(1.5f, 6).tool("pickaxe", 0); }
    public static ModernSpec wood() { return of(Material.WOOD, SoundType.WOOD).strength(2, 3).tool("axe", 0); }
    public static ModernSpec plant() { return of(Material.PLANTS, SoundType.PLANT).noCollision().cutout(); }

    public ModernSpec copy() {
        ModernSpec c = new ModernSpec(material, sound);
        c.color = color; c.hardness = hardness; c.resistance = resistance; c.slipperiness = slipperiness; c.light = light;
        c.tool = tool; c.toolLevel = toolLevel; c.noCollision = noCollision; c.randomTicks = randomTicks; c.replaceable = replaceable;
        c.transparent = transparent; c.layer = layer;
        return c;
    }

    public ModernSpec strength(float h, float r) { hardness = h; resistance = r; return this; }
    public ModernSpec strength(float h) { return strength(h, h); }
    /** 1.20 instabreak */
    public ModernSpec instabreak() { return strength(0, 0); }
    public ModernSpec sound(SoundType s) { sound = s; return this; }
    public ModernSpec color(MapColor c) { color = c; return this; }
    public ModernSpec light(int l) { light = l; return this; }
    public ModernSpec tool(String t, int level) { tool = t; toolLevel = level; return this; }
    public ModernSpec friction(float f) { slipperiness = f; return this; }
    public ModernSpec noCollision() { noCollision = true; transparent = true; return this; }
    /** 1.20 noOcclusion: not a full opaque cube, cutout layer */
    public ModernSpec noOcclusion() { transparent = true; if (layer == BlockRenderLayer.SOLID) layer = BlockRenderLayer.CUTOUT; return this; }
    public ModernSpec cutout() { layer = BlockRenderLayer.CUTOUT; transparent = true; return this; }
    public ModernSpec translucent() { layer = BlockRenderLayer.TRANSLUCENT; transparent = true; return this; }
    public ModernSpec randomTicks() { randomTicks = true; return this; }
    public ModernSpec replaceable() { replaceable = true; return this; }

    /** The public part; the protected setters are applied by each modern block's constructor (see SPEC_INIT). */
    public void applyPublic(Block b) {
        if (tool != null && toolLevel >= 0) b.setHarvestLevel(tool, toolLevel);
        b.setDefaultSlipperiness(slipperiness);
    }
}
