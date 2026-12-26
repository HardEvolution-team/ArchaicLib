package com.electrifiedded.archaiclib.haev.example.energy;

import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/**
 * Block form of the {@link TileEnergyCable} conduit. No GUI — it exists only to link energy devices
 * into one grid. Kept as a simple full cube for the example; a real cable would use a connected
 * bounding-box model.
 */
public class BlockEnergyCable extends Block {

    public BlockEnergyCable() {
        super(Material.CLOTH);
        setRegistryName(Tags.MOD_ID, "energy_cable");
        setTranslationKey(Tags.MOD_ID + ".energy_cable");
        setHardness(0.5F);
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return true;
    }

    @Nullable
    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return new TileEnergyCable();
    }
}
