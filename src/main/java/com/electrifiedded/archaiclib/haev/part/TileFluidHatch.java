package com.electrifiedded.archaiclib.haev.part;

import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.IGuiHost;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Fluid hatch: exposes a {@link FluidTank} as a Forge fluid capability, aggregated into the
 * controller's combined fluid view on form. Input/output is decided by the pattern's port role.
 *
 * <p>GUI declared via {@link IGuiHost} (constructor API) — the tank element renders the live fluid.
 */
public class TileFluidHatch extends TileMultiblockHatchBase implements IGuiHost {

    private final FluidTank tank;

    public TileFluidHatch() {
        this(16_000);
    }

    /** For subclasses (e.g. quantum) that want a bigger tank. */
    protected TileFluidHatch(int capacity) {
        this.tank = new FluidTank(capacity) {
            // ponytail: markDirty only. Do NOT notifyBlockUpdate here — onContentsChanged fires
            // during readFromNBT on chunk load (setFluid -> onContentsChanged), and a block update
            // mid-chunk-load hangs spawn-region prep. Client tank syncs via the TE update packet.
            @Override protected void onContentsChanged() { markDirty(); }
        };
    }

    public FluidTank getTank() { return tank; }

    @Override
    public void buildGui(GuiBuilder b, InventoryPlayer playerInv, EntityPlayer player) {
        java.util.function.Supplier<FluidTank> shown = b.syncTank(this::getTank);
        b.theme(com.electrifiedded.archaiclib.haev.api.gui.GuiTheme.DARK).title(guiTitleKey()).centerTitle();
        b.tank(80, 18, tankStyle(), "Tank", shown);
        b.text(8, 22, 66, com.electrifiedded.archaiclib.haev.api.gui.elements.TextElement.Align.RIGHT, () -> -1, () -> {
            FluidStack f = shown.get().getFluid();
            return com.electrifiedded.archaiclib.haev.api.gui.GuiFormat.group(f == null ? 0 : f.amount) + " mB";
        });
        b.text(8, 34, 66, com.electrifiedded.archaiclib.haev.api.gui.elements.TextElement.Align.RIGHT, () -> 0x9AA0AC, () -> {
            FluidStack f = shown.get().getFluid();
            return "/ " + com.electrifiedded.archaiclib.haev.api.gui.GuiFormat.group(shown.get().getCapacity());
        });
        b.text(104, 22, 64, com.electrifiedded.archaiclib.haev.api.gui.elements.TextElement.Align.LEFT, () -> 0x4FC3F7, () -> {
            FluidStack f = shown.get().getFluid();
            return f != null ? f.getLocalizedName() : "";
        });
        b.playerInventory(playerInv);
    }

    /** Translation key for the GUI title. Overridden by the quantum variant. */
    protected String guiTitleKey() {
        return "tile.archaiclib.fluid_hatch.name";
    }

    /** Tank art style (white by default; the quantum output variant uses black). */
    protected GuiBuilder.TankStyle tankStyle() {
        return GuiBuilder.TankStyle.WHITE;
    }

    @Override
    public boolean isUsableBy(EntityPlayer player) {
        return player.getDistanceSq(pos) <= 64.0;
    }

    @Override
    public boolean hasCapability(@Nonnull Capability<?> cap, @Nullable EnumFacing side) {
        return cap == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY || super.hasCapability(cap, side);
    }

    @Nullable
    @Override
    public <T> T getCapability(@Nonnull Capability<T> cap, @Nullable EnumFacing side) {
        if (cap == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY) {
            return CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY.cast(tank);
        }
        return super.getCapability(cap, side);
    }

    @Nonnull
    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound c) {
        super.writeToNBT(c);
        NBTTagCompound t = new NBTTagCompound();
        tank.writeToNBT(t);
        c.setTag("tank", t);
        return c;
    }

    @Override
    public void readFromNBT(NBTTagCompound c) {
        super.readFromNBT(c);
        if (c.hasKey("tank")) tank.readFromNBT(c.getCompoundTag("tank"));
    }
}
