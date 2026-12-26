/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.fluid.pipe;


/** A tile that fluids run through: pipe, valve, pump. */
public interface IPipeHost {
    PipeFlow pipeFlow();
    /** server: tell the clients and save */
    void pipeChanged();
}
