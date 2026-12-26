package com.electrifiedded.archaiclib.haev.api.multiblock.impl;

import com.electrifiedded.archaiclib.haev.api.multiblock.MatchResult;
import com.electrifiedded.archaiclib.haev.api.multiblock.Pattern;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared worker pool for structure validation. A single reused {@link ExecutorService}
 * (never a thread-per-call, per the Californium approach in requirement §1.1) runs the pure
 * {@link StructureValidator} against already-captured {@link WorldSnapshot}s.
 *
 * <p>Each worker thread keeps its own validator (with its scratch buffers) in a {@link
 * ThreadLocal}, so jobs never contend and the hot path holds no locks. The controller
 * captures the snapshot on the main thread, submits here, then polls the returned {@link
 * Future} on later ticks and applies the result on the main thread.
 */
public final class AsyncStructureWorker {

    private static final AsyncStructureWorker INSTANCE = new AsyncStructureWorker();

    public static AsyncStructureWorker get() {
        return INSTANCE;
    }

    private final ExecutorService pool;
    private final ThreadLocal<StructureValidator> validators =
            ThreadLocal.withInitial(StructureValidator::new);

    private AsyncStructureWorker() {
        int threads = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
        this.pool = Executors.newFixedThreadPool(threads, new ThreadFactory() {
            private final AtomicInteger n = new AtomicInteger();
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "archaiclib-multiblock-worker-" + n.incrementAndGet());
                t.setDaemon(true); // never block server shutdown
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            }
        });
    }

    /** Submit a validation job. The snapshot must already be captured (main thread). */
    public Future<MatchResult> submit(BlockPos controllerPos, EnumFacing facing,
                                      List<Pattern> patterns, WorldSnapshot snapshot) {
        return submit(controllerPos, new EnumFacing[]{ facing }, patterns, snapshot);
    }

    /** Submit a validation job that tries each candidate facing; returns the first that forms. */
    public Future<MatchResult> submit(BlockPos controllerPos, EnumFacing[] facings,
                                      List<Pattern> patterns, WorldSnapshot snapshot) {
        return pool.submit(() -> validators.get().validate(controllerPos, facings, patterns, snapshot));
    }

    public void shutdown() {
        pool.shutdownNow();
    }
}
