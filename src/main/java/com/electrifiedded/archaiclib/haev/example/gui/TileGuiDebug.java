package com.electrifiedded.archaiclib.haev.example.gui;

import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.GuiFormat;
import com.electrifiedded.archaiclib.haev.api.gui.GuiTheme;
import com.electrifiedded.archaiclib.haev.api.gui.IGuiHost;
import com.electrifiedded.archaiclib.haev.api.gui.elements.PanelElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.TextElement;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.ItemStackHandler;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;

/**
 * Showcase of the constructor GUI API: every element type, server-synced values, server actions and
 * live theme switching — declared in {@link #buildGui} with no Container/Gui classes. Right-click the
 * {@code archaiclib:gui_debug} block in-game to see it.
 */
public class TileGuiDebug extends TileEntity implements IGuiHost {

    private static final ItemStack[] SHOWCASE = {
            new ItemStack(Items.IRON_INGOT), new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.DIAMOND),
            new ItemStack(Items.EMERALD), new ItemStack(Blocks.FURNACE), new ItemStack(Items.REDSTONE, 12)
    };

    private final ItemStackHandler left = new ItemStackHandler(9);   // 3x3
    private final ItemStackHandler fuel = new ItemStackHandler(1);
    private final ItemStackHandler output = new ItemStackHandler(1);
    private final FluidTank tank = new FluidTank(new FluidStack(FluidRegistry.WATER, 6000), 10000);

    // server state driven by GUI actions
    private boolean power = true;
    private int themeIndex;
    private int clicks;

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        // live theme picked by the "Theme" cycle button
        IntSupplier theme = b.syncInt(() -> themeIndex);
        b.title("GUI API Showcase").centerTitle()
                .theme(() -> GuiTheme.values()[Math.floorMod(theme.getAsInt(), GuiTheme.values().length)]);

        // server-side animated values (mirrored exactly to the client)
        DoubleSupplier progress = b.syncDouble(() -> power ? (world.getTotalWorldTime() % 100) / 100.0 : 0);
        DoubleSupplier stored = b.syncDouble(() -> (Math.sin(world.getTotalWorldTime() / 40.0) + 1) / 2 * 40_000);
        IntSupplier ticks = b.syncInt(() -> (int) world.getTotalWorldTime());

        // --- slots: grid, hinted fuel slot, big take-only result slot ---
        b.slotGrid(left, 0, 3, 3, 8, 18);
        b.hintedSlot(fuel, 0, 70, 55, new ItemStack(Items.COAL), s -> TileEntityFurnace.getItemBurnTime(s) > 0)
                .withTooltip("Fuel slot", "§7shows a faded hint while empty");
        b.arrow(68, 22, progress).recipeArea(68, 22, 24, 17, "minecraft.smelting");
        b.flame(72, 40, () -> 1 - progress.getAsDouble());
        b.outputSlot(output, 0, 98, 18);

        // --- gauges ---
        b.energyBar(132, 18, 10, 54, stored, () -> 40_000, "EU");
        b.tankProc(146, 18, 16, 54, "Coolant", b.syncTank(() -> tank));
        b.panel(166, 18, 26, 54, PanelElement.Style.DARK);
        b.ghostSlot(170, 22, b.syncStack(() -> SHOWCASE[(int) (world.getTotalWorldTime() / 40 % SHOWCASE.length)]))
                .withTooltip("Ghost slot", "§7read-only item display", "§7press R/U for JEI");
        b.lamp(175, 48, () -> power ? 0x35D04A : 0);
        b.lamp(175, 60, () -> progress.getAsDouble() > 0.5 ? 0xE8C020 : 0);

        // --- progress + text ---
        b.progressBar(8, 78, 120, 8, -1, progress).withTooltip(() -> Arrays.asList(
                "Progress: " + GuiFormat.percent(progress.getAsDouble()),
                "§7striped + eased animation"));
        b.text(132, 77, 60, TextElement.Align.RIGHT, () -> -1, () -> GuiFormat.percent(progress.getAsDouble()));
        b.syncedText(8, 90, () -> "Server tick: " + GuiFormat.group(world.getTotalWorldTime()) + "  clicks: " + clicks);

        // --- controls: toggle, cycle (left/right click), action button ---
        b.toggle(8, 102, 64, 16, "Power", () -> power, () -> power = !power);
        String[] names = Arrays.stream(GuiTheme.values()).map(Enum::name).toArray(String[]::new);
        b.cycle(76, 102, 70, 16, names, () -> themeIndex, i -> themeIndex = i)
                .withTooltip("Theme", "§7LMB next, RMB previous");
        b.iconButton(150, 102, 42, 16, new ItemStack(Items.REDSTONE), "+1", () -> clicks++);

        b.playerInventory(playerInv);
    }

    @Override
    public boolean isUsableBy(EntityPlayer player) {
        return world.getTileEntity(pos) == this;
    }

    // --- persistence + item-handler capability so slots actually hold items ---

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        super.writeToNBT(nbt);
        nbt.setTag("l", left.serializeNBT());
        nbt.setTag("f", fuel.serializeNBT());
        nbt.setTag("o", output.serializeNBT());
        nbt.setBoolean("power", power);
        nbt.setInteger("theme", themeIndex);
        nbt.setInteger("clicks", clicks);
        return nbt;
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        super.readFromNBT(nbt);
        if (nbt.hasKey("l")) left.deserializeNBT(nbt.getCompoundTag("l"));
        if (nbt.hasKey("f")) fuel.deserializeNBT(nbt.getCompoundTag("f"));
        if (nbt.hasKey("o")) output.deserializeNBT(nbt.getCompoundTag("o"));
        power = !nbt.hasKey("power") || nbt.getBoolean("power");
        themeIndex = nbt.getInteger("theme");
        clicks = nbt.getInteger("clicks");
    }

    @Override
    public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing side) {
        return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY || super.hasCapability(cap, side);
    }

    @Override
    public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing side) {
        if (cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY) return CapabilityItemHandler.ITEM_HANDLER_CAPABILITY.cast(left);
        return super.getCapability(cap, side);
    }
}
