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
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * Shared block for the Realistic Energy Engine machines (generator, diode bridge, load). Each is a
 * solid machine carrying a {@link com.electrifiedded.archaiclib.haev.api.ree.wire.TileReeDeviceBase} built by the
 * supplied factory. The tile's socket pixels are drawn on top of the block model by the shared
 * {@code WireTileRenderer} (a TESR), so the red/black terminals are visible without a custom model.
 *
 * <p>Kept non-opaque so the socket pixels and any adjacent wires render without face-culling
 * artifacts at the block seam.
 */
public class BlockReeDevice extends Block {

    private final Supplier<TileEntity> factory;

    public BlockReeDevice(String id, Supplier<TileEntity> factory) {
        super(Material.IRON);
        this.factory = factory;
        setRegistryName(Tags.MOD_ID, id);
        setTranslationKey(Tags.MOD_ID + "." + id);
        setHardness(2.0F);
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return true;
    }

    @Nullable
    @Override
    public TileEntity createTileEntity(World world, IBlockState state) {
        return factory.get();
    }

    /** Right-click opens the device's GUI (config + live V/I/P readout). */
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
