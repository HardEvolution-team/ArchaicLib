/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

/** A tile that works on items carried by the block two below: press, spout, deployer. Server side. */
public interface IItemProcessor {
    enum Result { PASS, HOLD, REMOVE }

    /** an item has come below; HOLD keeps it there */
    Result received(Carried item, IItemCarrier carrier);
    /** each tick while it is held; the machine may {@link IItemCarrier#replace} it */
    Result held(Carried item, IItemCarrier carrier);
}
