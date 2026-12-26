package com.electrifiedded.archaiclib.haev.part;

import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.GuiFormat;
import com.electrifiedded.archaiclib.haev.api.gui.GuiTheme;
import com.electrifiedded.archaiclib.haev.api.gui.IGuiHost;
import com.electrifiedded.archaiclib.haev.api.gui.elements.PanelElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.TextElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.BarElement;
import ic2.api.energy.EnergyNet;
import ic2.api.energy.tile.IEnergyTile;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;

import javax.annotation.Nonnull;

/**
 * Base for energy hatches that participate in the IC2 EnergyNet (requirement: energy via IC2,
 * not Forge). Holds a double EU buffer with a tier and capacity, and manages EnergyNet
 * registration on load/unload exactly like the mod's MFSU tiles. Subclasses implement either
 * {@code IEnergySink} (input) or {@code IEnergySource} (output).
 *
 * <p>GUI declared via {@link ISyncedGuiHost} (constructor API): the EU buffer is field-synced so
 * the charge bar/label update live without a bespoke Container/Gui.
 */
public abstract class TileEnergyHatch extends TileMultiblockHatchBase implements IEnergyTile, IGuiHost {

    protected double buffer;
    protected final double capacity;
    protected final int tier;
    protected final double transferRate;

    private boolean addedToEnergyNet;

    protected TileEnergyHatch(int tier, double capacity, double transferRate) {
        this.tier = tier;
        this.capacity = capacity;
        this.transferRate = transferRate;
    }

    public int getTier() { return tier; }
    public double getBuffer() { return buffer; }
    public double getCapacity() { return capacity; }

    // --- GUI (constructor API) ---

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        // exact doubles through the builder's sync (no 16-bit permille trick any more)
        java.util.function.DoubleSupplier stored = b.syncDouble(() -> buffer);
        b.theme(GuiTheme.DARK).title(guiTitleKey()).centerTitle();
        b.panel(7, 19, 162, 18, PanelElement.Style.DARK);
        b.energyBar(8, 20, 160, 16, stored, () -> capacity, "EU");
        b.text(8, 42, 160, TextElement.Align.CENTER, () -> -1,
                () -> GuiFormat.si(stored.getAsDouble()) + " / " + GuiFormat.si(capacity) + " EU");
        b.text(8, 54, () -> "Tier " + tier);
        b.text(8, 54, 160, TextElement.Align.RIGHT, () -> 0xFFC8CAD0 & 0xFFFFFF,
                () -> GuiFormat.si(transferRate) + " EU/t");
        b.playerInventory(playerInv);
    }

    /** Translation key for the GUI title. Overridden by quantum variants. */
    protected String guiTitleKey() {
        return this instanceof TileEnergyOutputHatch
                ? "tile.archaiclib.energy_output_hatch.name"
                : "tile.archaiclib.energy_input_hatch.name";
    }

    @Override
    public boolean isUsableBy(EntityPlayer player) {
        return player.getDistanceSq(pos) <= 64.0;
    }

    /**
     * The FRONT (overlay) side of this hatch, read from the block's {@link BlockMultiblockHatch#FACING}.
     * Energy only flows through this side. Runs server-side, so reading world state is fine.
     * Defaults to NORTH when the world/state isn't a hatch (e.g. during load races).
     */
    protected EnumFacing frontFacing() {
        if (world == null || pos == null) {
            return EnumFacing.NORTH;
        }
        IBlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof BlockMultiblockHatch) {
            return state.getValue(BlockMultiblockHatch.FACING);
        }
        return EnumFacing.NORTH;
    }

    /** Controller pulls up to {@code max} EU out of an input hatch's buffer. */
    public double drainBuffer(double max) {
        double drained = Math.min(max, buffer);
        buffer -= drained;
        return drained;
    }

    /** Controller pushes EU into an output hatch's buffer; returns the amount accepted. */
    public double fillBuffer(double amount) {
        double accepted = Math.min(amount, capacity - buffer);
        buffer += accepted;
        return accepted;
    }

    // --- EnergyNet lifecycle (mirrors TileMFSUBase) ---

    @Override
    public void onLoad() {
        super.onLoad();
        if (world != null && !world.isRemote && !addedToEnergyNet) {
            EnergyNet.instance.addTile(this);
            addedToEnergyNet = true;
        }
    }

    @Override
    public void invalidate() {
        super.invalidate();
        removeFromEnergyNet();
    }

    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        removeFromEnergyNet();
    }

    private void removeFromEnergyNet() {
        if (world != null && !world.isRemote && addedToEnergyNet) {
            EnergyNet.instance.removeTile(this);
            addedToEnergyNet = false;
        }
    }

    // --- NBT ---

    @Nonnull
    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound c) {
        super.writeToNBT(c);
        c.setDouble("euBuffer", buffer);
        return c;
    }

    @Override
    public void readFromNBT(NBTTagCompound c) {
        super.readFromNBT(c);
        buffer = c.getDouble("euBuffer");
    }
}
