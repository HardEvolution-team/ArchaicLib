package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A world reload must preserve intentionally open/connected thin-wire faces exactly. */
class WireStoreContactPersistenceTest {

    @Test
    void roundTripPreservesContactMask() {
        WireStore before = new WireStore();
        long pos = 42L;
        WireVoxel strand = WireVoxel.isolatedWire(3, 4, 5)
                .withContact(EnumFacing.EAST).withContact(EnumFacing.UP);
        before.add(pos, strand);

        NBTTagCompound nbt = before.writeToNBT(new NBTTagCompound());
        WireStore after = new WireStore();
        after.readFromNBT(nbt);
        WireVoxel loaded = after.voxelAt(pos, 3, 4, 5);

        assertNotNull(loaded);
        assertTrue(loaded.connects(EnumFacing.EAST));
        assertTrue(loaded.connects(EnumFacing.UP));
        assertFalse(loaded.connects(EnumFacing.WEST));
        assertFalse(loaded.connects(EnumFacing.DOWN));
    }

    @Test
    void legacyPackedOnlySaveReadsAsAllFacesExposed() {
        NBTTagCompound root = new NBTTagCompound();
        net.minecraft.nbt.NBTTagList wires = new net.minecraft.nbt.NBTTagList();
        NBTTagCompound cell = new NBTTagCompound();
        cell.setLong("p", 99L);
        cell.setIntArray("v", new int[]{WireVoxel.isolatedWire(1, 2, 3).packed() & 0xFFFF});
        // Deliberately no "c" contact array: this is the old save representation.
        wires.appendTag(cell);
        root.setTag("Wires", wires);

        WireStore store = new WireStore();
        store.readFromNBT(root);
        WireVoxel loaded = store.voxelAt(99L, 1, 2, 3);

        assertNotNull(loaded);
        for (EnumFacing face : EnumFacing.VALUES) {
            assertTrue(loaded.connects(face), "legacy wire keeps historical implicit connection on " + face);
        }
    }
}
