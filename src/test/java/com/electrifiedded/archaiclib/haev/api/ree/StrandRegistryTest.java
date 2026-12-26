package com.electrifiedded.archaiclib.haev.api.ree;

import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.StrandRegistry;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * "Цельный провод": one spool-laid strand is ONE logical object. Registering a path yields a
 * strand with real length; cutting a middle voxel splits it into two independent strands (a burnout
 * literally cuts the wire), trimming an end shortens it, and everything survives an NBT round trip.
 */
class StrandRegistryTest {

    /** Ordered global pixel path along X starting at block (0,0,0) pixel (3,4,5). */
    private static List<int[]> path(int length) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < length; i++) out.add(new int[]{3 + i, 4, 5});
        return out;
    }

    private static long cellKey(int[] g) {
        BlockPos bp = new BlockPos(Math.floorDiv(g[0], 16), Math.floorDiv(g[1], 16), Math.floorMod(g[2], 16));
        // floorMod bug guard: rebuild properly (y uses floorMod too)
        bp = new BlockPos(Math.floorDiv(g[0], 16), Math.floorDiv(g[1], 16), Math.floorDiv(g[2], 16));
        return CircuitAssembler.cellKey(bp.toLong(),
                Math.floorMod(g[0], 16), Math.floorMod(g[1], 16), Math.floorMod(g[2], 16));
    }

    @Test
    void registeredStrandHasRealLength() {
        StrandRegistry reg = new StrandRegistry();
        StrandRegistry.Strand s = reg.register(path(17)); // 16 steps × 1/16 m = 1 m
        assertEquals(1.0, s.lengthM(), 1e-12);
        assertNotNull(reg.byCell(cellKey(new int[]{10, 4, 5})));
        assertNull(reg.byCell(cellKey(new int[]{10, 4, 6})), "unrelated cells are not part of it");
    }

    @Test
    void cuttingTheMiddleSplitsIntoTwoStrands() {
        StrandRegistry reg = new StrandRegistry();
        reg.register(path(9)); // cells x=3..11
        long mid = cellKey(new int[]{7, 4, 5});

        reg.onCellRemoved(mid);

        // Both surviving halves exist; the cut cell belongs to neither.
        assertNotNull(reg.byCell(cellKey(new int[]{3, 4, 5})), "head half alive");
        assertNotNull(reg.byCell(cellKey(new int[]{11, 4, 5})), "tail half alive");
        assertNull(reg.byCell(mid));
        // And they are DIFFERENT strands now.
        assertNotEquals(reg.byCell(cellKey(new int[]{3, 4, 5})).id(),
                        reg.byCell(cellKey(new int[]{11, 4, 5})).id());
    }

    private static void assertNotEquals(long a, long b) {
        assertTrue(a != b, "split halves must be distinct strands");
    }

    @Test
    void trimmingAnEndShortensWithoutSplitting() {
        StrandRegistry reg = new StrandRegistry();
        StrandRegistry.Strand s = reg.register(path(9));
        reg.onCellRemoved(cellKey(new int[]{11, 4, 5})); // tail end
        StrandRegistry.Strand same = reg.byCell(cellKey(new int[]{3, 4, 5}));
        assertNotNull(same);
        assertEquals(7 * 0.0625, same.lengthM(), 1e-12, "one pixel trimmed off the length");
        assertEquals(s.id(), same.id(), "an end trim keeps the strand identity");
    }

    @Test
    void removingTheLastCellRetiresTheStrand() {
        StrandRegistry reg = new StrandRegistry();
        reg.register(path(2));
        reg.onCellRemoved(cellKey(new int[]{3, 4, 5}));
        reg.onCellRemoved(cellKey(new int[]{4, 4, 5}));
        assertNull(reg.byCell(cellKey(new int[]{3, 4, 5})));
        assertNull(reg.byCell(cellKey(new int[]{4, 4, 5})));
    }

    @Test
    void nbtRoundTripPreservesStrandsAndIds() {
        StrandRegistry reg = new StrandRegistry();
        reg.register(path(9));
        reg.onCellRemoved(cellKey(new int[]{7, 4, 5})); // split -> two strands
        long nextIdBefore = reg.register(path(3)).id();

        NBTTagCompound tag = new NBTTagCompound();
        reg.writeToNBT(tag);
        StrandRegistry restored = new StrandRegistry();
        restored.readFromNBT(tag);

        assertNotNull(restored.byCell(cellKey(new int[]{4, 4, 5})));
        assertNotNull(restored.byCell(cellKey(new int[]{9, 4, 5})));
        assertNotEquals(restored.byCell(cellKey(new int[]{4, 4, 5})).id(),
                        restored.byCell(cellKey(new int[]{9, 4, 5})).id());
        // New registrations must not reuse a pre-save id.
        assertTrue(restored.register(path(2)).id() > nextIdBefore,
                "id counter survives the round trip");
    }
}
