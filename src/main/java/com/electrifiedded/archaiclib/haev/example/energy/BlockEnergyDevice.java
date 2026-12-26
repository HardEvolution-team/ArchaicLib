package com.electrifiedded.archaiclib.haev.example.energy;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.InventoryHelper;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * Shared block for the HellYeah energy example tiles (generator, consumer, cell). Each carries a
 * {@link TileEntity} built by the supplied factory; right-clicking opens its GUI (all the example
 * tiles are {@code IGuiHost}s). Drops any items held in the tile's item-handler on break, so the
 * cell's battery slots don't swallow items.
 */
public class BlockEnergyDevice extends Block {

    private final Supplier<TileEntity> factory;

    public BlockEnergyDevice(String id, Supplier<TileEntity> factory) {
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

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player,
                                    EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
        if (!world.isRemote) {
            player.openGui(HaevModule.host(), 0, world, pos.getX(), pos.getY(), pos.getZ());
        }
        return true;
    }

    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        TileEntity te = world.getTileEntity(pos);
        if (te != null && te.hasCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null)) {
            IItemHandler h = te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null);
            if (h != null) {
                for (int i = 0; i < h.getSlots(); i++) {
                    if (!h.getStackInSlot(i).isEmpty()) {
                        InventoryHelper.spawnItemStack(world, pos.getX(), pos.getY(), pos.getZ(),
                                h.getStackInSlot(i));
                    }
                }
            }
        }
        super.breakBlock(world, pos, state);
    }
}
