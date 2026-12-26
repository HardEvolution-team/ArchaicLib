/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.*;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import com.electrifiedded.archaiclib.modern.wrench.IWrenchable;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/** A block smaller than a cube that takes the looks of a full block used on it; the wrench gives that back. Drawn by {@code DressedModel}. */
public class BlockDressed extends ModernBlock implements IWrenchable {
    private final Supplier<IBlockState> bare;

    /** @param bare what it looks like without a dress: a state of a full block */
    public BlockDressed(ModernSpec s, Supplier<IBlockState> bare, IProperty<?>... props) { super(s.noOcclusion(), props); this.bare = bare; looksAround(); }

    @Override public boolean hasTileEntity(IBlockState s) { return true; }
    @Override public TileEntity createTileEntity(World w, IBlockState s) { return new Tile(); }
    @Nullable public static Tile at(IBlockAccess w, BlockPos p) { TileEntity t = w.getTileEntity(p); return t instanceof Tile ? (Tile) t : null; }
    /** the state it shows */
    public IBlockState dress(IBlockAccess w, BlockPos p) { Tile t = at(w, p); return t == null || t.dress == null ? bare.get() : t.dress; }

    /** Something drawn whole in place of the cut dress: bars, trapdoors. Its own block = as it is, another one = with the texture of the dress. Null = cut */
    @Nullable public IBlockState whole(IBlockState plain, IBlockState dress) { return null; }

    /** the state an item gives; null = it does not suit */
    @Nullable
    protected IBlockState accepts(World w, BlockPos p, ItemStack st, EnumFacing side, @Nullable EntityLivingBase e) {
        Block b = Block.getBlockFromItem(st.getItem());
        if (st.isEmpty() || !(st.getItem() instanceof ItemBlock) || b instanceof BlockDressed) return null;
        IBlockState s = b.getStateFromMeta(st.getItem().getMetadata(st.getMetadata()));
        if (b.hasTileEntity(s) || s.getRenderType() != EnumBlockRenderType.MODEL || !s.isFullCube() && !s.isFullBlock()) return null;
        for (IProperty<?> i : s.getPropertyKeys()) s = turned(s, i, side);
        return s;
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static IBlockState turned(IBlockState s, IProperty i, EnumFacing side) {
        if (i.getValueClass() == EnumFacing.class && i.getAllowedValues().contains(side)) return s.withProperty(i, side);
        for (Object v : i.getAllowedValues()) if (i.getName().equals("axis") && ((IStringSerializable) v).getName().equals(side.getAxis().getName())) return s.withProperty(i, (Comparable) v);
        return s;
    }

    @Override
    public boolean onBlockActivated(World w, BlockPos p, IBlockState s, EntityPlayer e, EnumHand hand, EnumFacing f, float hx, float hy, float hz) {
        ItemStack h = e.getHeldItem(hand);
        Tile t = at(w, p);
        IBlockState d = t == null || !e.capabilities.allowEdit ? null : accepts(w, p, h, f, e);
        if (d == null) return false;
        if (t.dress != null) {
            // the same again: another direction
            IBlockState n = t.dress.getBlock() == d.getBlock() ? next(t.dress) : t.dress;
            if (n == t.dress) return false;
            if (!w.isRemote) { t.dress = n; t.changed(); w.playSound(null, p, SoundEvents.ENTITY_ITEMFRAME_ADD_ITEM, SoundCategory.BLOCKS, .75f, .95f); }
            return true;
        }
        if (w.isRemote) return true;
        t.put(d, h);
        w.playSound(null, p, d.getBlock().getSoundType(d, w, p, e).getPlaceSound(), SoundCategory.BLOCKS, 1, .75f);
        if (!e.capabilities.isCreativeMode) h.shrink(1);
        return true;
    }
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static IBlockState next(IBlockState s) {
        for (IProperty i : s.getPropertyKeys()) if (i.getValueClass() == EnumFacing.class || i.getName().equals("axis")) return s.cycleProperty(i);
        return s;
    }

    @Override
    public boolean wrenched(World w, BlockPos p, IBlockState s, EntityPlayer e, EnumFacing side) {
        Tile t = at(w, p);
        if (t == null || t.dress == null) return false;
        if (w.isRemote) return true;
        w.playEvent(2001, p, Block.getStateId(t.dress));
        if (!e.capabilities.isCreativeMode) net.minecraftforge.items.ItemHandlerHelper.giveItemToPlayer(e, t.used);
        t.dress = null; t.used = ItemStack.EMPTY;
        t.changed();
        return true;
    }

    /** what is in the other hand is put on at once */
    @Override
    public void onBlockPlacedBy(World w, BlockPos p, IBlockState s, EntityLivingBase e, ItemStack st) {
        Tile t = at(w, p);
        ItemStack h = e.getHeldItemOffhand();
        IBlockState d = w.isRemote || t == null || h == st ? null : accepts(w, p, h, lookOrder(e)[0], e);
        if (d == null) return;
        t.put(d, h);
        if (!(e instanceof EntityPlayer) || !((EntityPlayer) e).capabilities.isCreativeMode) h.shrink(1);
    }
    @Override public void onBlockHarvested(World w, BlockPos p, IBlockState s, EntityPlayer e) { Tile t = at(w, p); if (t != null && e.capabilities.isCreativeMode) t.used = ItemStack.EMPTY; super.onBlockHarvested(w, p, s, e); }
    @Override public void breakBlock(World w, BlockPos p, IBlockState s) { Tile t = at(w, p); if (!w.isRemote && t != null) spawnAsEntity(w, p, t.used); super.breakBlock(w, p, s); }

    @Override public SoundType getSoundType(IBlockState s, World w, BlockPos p, @Nullable Entity e) { IBlockState d = dress(w, p); return d.getBlock().getSoundType(d, w, p, e); }
    @Override public int getLightValue(IBlockState s, IBlockAccess w, BlockPos p) { Tile t = at(w, p); return t == null || t.dress == null ? super.getLightValue(s, w, p) : t.dress.getLightValue(); }
    @Override public float getBlockHardness(IBlockState s, World w, BlockPos p) { Tile t = at(w, p); return t == null || t.dress == null ? super.getBlockHardness(s, w, p) : t.dress.getBlockHardness(w, p); }
    @Override
    public ItemStack getPickBlock(IBlockState s, RayTraceResult h, World w, BlockPos p, EntityPlayer e) { Tile t = at(w, p); return t == null || t.used.isEmpty() || e.isSneaking() ? new ItemStack(this) : t.used.copy(); }
    /** the layer of the dress is looked up while drawing */
    @Override public boolean canRenderInLayer(IBlockState s, BlockRenderLayer l) { return true; }

    public static class Tile extends TileModern {
        @Nullable IBlockState dress;
        ItemStack used = ItemStack.EMPTY;
        void put(IBlockState s, ItemStack st) { dress = s; used = net.minecraftforge.items.ItemHandlerHelper.copyStackWithSize(st, 1); changed(); }
        void changed() { sync(); world.checkLight(pos); }
        @Override protected Object look() { return dress; }
        @Override public NBTTagCompound writeToNBT(NBTTagCompound t) {
            if (dress != null) t.setTag("Material", NBTUtil.writeBlockState(new NBTTagCompound(), dress));
            t.setTag("Item", used.writeToNBT(new NBTTagCompound()));
            return super.writeToNBT(t);
        }
        @Override public void readFromNBT(NBTTagCompound t) {
            super.readFromNBT(t);
            dress = t.hasKey("Material") ? NBTUtil.readBlockState(t.getCompoundTag("Material")) : null;
            if (dress != null && dress.getMaterial() == net.minecraft.block.material.Material.AIR) dress = null;
            used = new ItemStack(t.getCompoundTag("Item"));
        }
        @Override public void onDataPacket(net.minecraft.network.NetworkManager m, net.minecraft.network.play.server.SPacketUpdateTileEntity p) { super.onDataPacket(m, p); world.checkLight(pos); }
    }
}
