package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry;
import com.electrifiedded.archaiclib.haev.api.ree.schematic.SchematicLibrary;
import com.electrifiedded.archaiclib.haev.api.ree.schematic.SchematicPart;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.ItemStack;
import net.minecraft.util.NonNullList;

/**
 * ONE item for every JSON schematic module: the stack's {@code Schematic} tag names which. Loaded
 * schematics can change at runtime ({@code /ree schematics reload}), so they cannot be separate
 * registry items. The creative tab lists one stack per loaded schematic.
 */
public final class ItemSchematicPart extends ItemPart {

    public static ItemSchematicPart INSTANCE;

    public ItemSchematicPart() {
        super("schematic_part");
        INSTANCE = this;
    }

    public static ItemStack stackFor(SchematicPart def) {
        if (INSTANCE == null) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(INSTANCE);
        s.setTagInfo("Schematic", new net.minecraft.nbt.NBTTagString(def.id()));
        return s;
    }

    @Override
    public PartDefinition definition(ItemStack stack) {
        if (stack.getTagCompound() == null) return null;
        return PartRegistry.get(stack.getTagCompound().getString("Schematic"));
    }

    @Override
    public String getItemStackDisplayName(ItemStack stack) {
        PartDefinition def = definition(stack);
        return def != null ? def.displayName() : super.getItemStackDisplayName(stack);
    }

    @Override
    public void getSubItems(CreativeTabs tab, NonNullList<ItemStack> items) {
        if (!isInCreativeTab(tab)) return;
        for (SchematicPart p : SchematicLibrary.current()) items.add(stackFor(p));
    }
}
