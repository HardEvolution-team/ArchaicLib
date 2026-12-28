package com.electrifiedded.archaiclib.modern.client;

/** A tile renderer that draws through {@link Pose}: it is called without setting up GL for each tile. */
public interface BatchedTiles {
    boolean drawsInBatch();
}
