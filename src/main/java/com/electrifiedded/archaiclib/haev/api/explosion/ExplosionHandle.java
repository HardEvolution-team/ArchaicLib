package com.electrifiedded.archaiclib.haev.api.explosion;

import java.util.UUID;

/** Thread-safe observation/cancellation of a queued explosion. Cancellation does not undo edits. */
public final class ExplosionHandle {
    public enum State { QUEUED, SNAPSHOT, SOLVING, APPLYING, COMPLETE, CANCELLED, FAILED }
    private final UUID id = UUID.randomUUID();
    volatile State state = State.QUEUED;
    volatile Throwable failure;
    private volatile boolean cancelled;

    public UUID id() { return id; }
    public State state() { return state; }
    public Throwable failure() { return failure; }
    public boolean isDone() { return state == State.COMPLETE || state == State.CANCELLED || state == State.FAILED; }
    public void cancel() { cancelled = true; }
    boolean cancelled() { return cancelled; }
}
