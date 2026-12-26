package com.electrifiedded.archaiclib.haev.example.gui;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/** Debug block that opens {@link TileGuiDebug}'s constructor-built GUI on right-click. */
public class BlockGuiDebug extends Block {

    public BlockGuiDebug() {
        super(Material.IRON);
        setRegistryName(Tags.MOD_ID, "gui_debug");
        setTranslationKey(Tags.MOD_ID + ".gui_debug");
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return true;
    }

    @Nullable
    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return new TileGuiDebug();
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
        if (!world.isRemote) {
            player.openGui(HaevModule.host(), 0, world, pos.getX(), pos.getY(), pos.getZ());
        }
        return true;
    }
}
