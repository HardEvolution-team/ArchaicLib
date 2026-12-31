package com.electrifiedded.archaiclib.flux.core;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BackflowTest {
    private static final BlockPos A = new BlockPos(0, 0, 0), B = new BlockPos(1, 0, 0);

    @Test void remembersOnlyTheOppositeDirection() {
        Backflow flow = new Backflow();
        flow.sent(A, B, 640, 100);
        assertEquals(640, flow.recent(A, B, 101));
        assertEquals(0, flow.recent(B, A, 101));
    }

    @Test void addsUpPacketsOfOneTickAndKeepsThePeak() {
        Backflow flow = new Backflow();
        flow.sent(A, B, 40, 100);
        flow.sent(A, B, 60, 100);
        flow.sent(A, B, 10, 101);
        assertEquals(100, flow.recent(A, B, 101));
        flow.sent(A, B, 10, 110);
        assertEquals(10, flow.recent(A, B, 100 + Backflow.MEMORY + 1));
    }

    @Test void forgets() {
        Backflow flow = new Backflow();
        flow.sent(A, B, 40, 100);
        assertEquals(0, flow.recent(A, B, 100 + Backflow.MEMORY + 1));
        assertEquals(0, flow.recent(A, B, 5));
    }
}
