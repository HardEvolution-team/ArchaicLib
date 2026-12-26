package com.electrifiedded.archaiclib.haev.part;

import net.minecraft.nbt.NBTTagCompound;

import javax.annotation.Nonnull;

/**
 * Maintenance hatch (GT-style): carries a boolean "needs maintenance" flag the controller can
 * read to gate operation. Minimal port — real GT has problem types and tools; here it is a
 * single flag the multiblock logic can honour, extendable later.
 */
public class TileMaintenanceHatch extends TileMultiblockHatchBase {

    private boolean needsMaintenance;

    public boolean needsMaintenance() { return needsMaintenance; }

    public void setNeedsMaintenance(boolean value) {
        if (this.needsMaintenance != value) {
            this.needsMaintenance = value;
            markDirty();
            syncToClient();
        }
    }

    @Nonnull
    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound c) {
        super.writeToNBT(c);
        c.setBoolean("needsMaint", needsMaintenance);
        return c;
    }

    @Override
    public void readFromNBT(NBTTagCompound c) {
        super.readFromNBT(c);
        needsMaintenance = c.getBoolean("needsMaint");
    }
}
