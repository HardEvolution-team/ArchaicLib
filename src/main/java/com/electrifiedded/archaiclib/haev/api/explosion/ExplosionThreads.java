package com.electrifiedded.archaiclib.haev.api.explosion;

import java.util.concurrent.ForkJoinPool;

/** CPU workers never keep a dedicated server alive after shutdown. */
public final class ExplosionThreads {
    public static final ForkJoinPool POOL = new ForkJoinPool(Math.max(1, Runtime.getRuntime().availableProcessors() / 2),
            pool -> {
                var worker = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
                worker.setName("haev-explosion-" + worker.getPoolIndex());
                worker.setDaemon(true);
                return worker;
            }, null, false);
    private ExplosionThreads() {}
}
