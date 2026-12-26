package com.electrifiedded.archaiclib.haev.api.ree.schematic;

/** A schematic file is malformed; the message says where and why (shown to the author). */
public class SchematicException extends RuntimeException {

    public SchematicException(String message) {
        super(message);
    }
}
