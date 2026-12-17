package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockDoor;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Random;
import java.util.function.Supplier;

/** 1.20 DoorBlock; item = ItemDoor made by ModernContent. powered is dropped from the 1.20 json and expanded back. */
public class ModernDoor extends BlockDoor {
    private Supplier<Item> item = () -> Item.getItemFromBlock(this);
    public ModernDoor(ModernSpec s) {
        super(s.material);
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
    }
    public ModernDoor item(Supplier<Item> i) { item = i; return this; }
    @Override public Item getItemDropped(IBlockState s, Random r, int fortune) { return s.getValue(HALF) == EnumDoorHalf.UPPER ? net.minecraft.init.Items.AIR : item.get(); }
    @Override public ItemStack getItem(World w, BlockPos p, IBlockState s) { return new ItemStack(item.get()); }
}
