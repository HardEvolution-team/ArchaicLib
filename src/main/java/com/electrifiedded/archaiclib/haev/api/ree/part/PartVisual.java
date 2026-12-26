package com.electrifiedded.archaiclib.haev.api.ree.part;

/**
 * What a client knows about a placed part — enough to draw it: its parameter values (a resistor's
 * colour bands, an LED's colour), switch state, burnt flag, body temperature and emitted light.
 * Implemented by the server-side {@link PartInstance} and the client mirror alike.
 */
public interface PartVisual {

    double param(int index);

    boolean toggled();

    boolean burned();

    double temperatureC();

    /** 0..1+, e.g. an LED's relative brightness (the brightest channel). */
    double glow();

    /** Number of independent light channels (several LEDs in one module). */
    int GLOW_CHANNELS = 4;

    /** Brightness of light channel {@code ch}. Channel 0 is {@link #glow()} for single-light parts. */
    default double glow(int ch) { return ch == 0 ? glow() : 0; }
}
