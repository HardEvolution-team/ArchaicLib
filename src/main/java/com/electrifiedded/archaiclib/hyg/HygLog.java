package com.electrifiedded.archaiclib.hyg;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class HygLog {
    private static final Logger LOG = LogManager.getLogger(Tags.MOD_NAME);

    private HygLog() {}

    public static void info(String msg) { LOG.info(msg); }
    public static void error(String msg) { LOG.error(msg); }
}
