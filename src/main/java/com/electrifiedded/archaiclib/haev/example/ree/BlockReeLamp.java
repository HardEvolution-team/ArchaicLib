package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.gui.IGuiHost;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/**
 * The block for the {@link TileReeLamp} consumer. Like {@link BlockReeDevice} it carries a
 * REE device tile (sockets drawn by the {@code WireTileRenderer}) and opens a GUI on right-click,
 * but it additionally reports the lamp's live {@linkplain TileReeLamp#lightLevel() light level} via
 * {@link #getLightValue}, so a powered lamp actually illuminates the world — the visible sign that
 * it's drawing current from the circuit.
 */
public class BlockReeLamp extends Block {

    public BlockReeLamp() {
        super(Material.IRON);
        setRegistryName(Tags.MOD_ID, "ree_lamp");
        setTranslationKey(Tags.MOD_ID + ".ree_lamp");
        setHardness(2.0F);
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return true;
    }

    @Nullable
    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return new TileReeLamp();
    }

    /** Light emitted = the lamp tile's live level (0 when dark, up to 15 at full power). */
    @Override
    @SuppressWarnings("deprecation")
    public int getLightValue(IBlockState state, IBlockAccess world, BlockPos pos) {
        TileEntity te = world.getTileEntity(pos);
        return te instanceof TileReeLamp lamp ? lamp.lightLevel() : 0;
    }

    /** Right-click opens the lamp's GUI (filament config + live V/I/P + lit readout). */
    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
        TileEntity te = world.getTileEntity(pos);
        if (!(te instanceof IGuiHost)) return false;
        if (!world.isRemote) {
            player.openGui(HaevModule.host(), 0, world, pos.getX(), pos.getY(), pos.getZ());
        }
        return true;
    }

    @SuppressWarnings("deprecation")
    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }
}
