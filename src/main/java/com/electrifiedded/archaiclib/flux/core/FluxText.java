package com.electrifiedded.archaiclib.flux.core;

import java.util.regex.Pattern;

/** Only labels change. Preserve displayed values, separators and formatting codes. */
public final class FluxText {
    private static final Pattern UNIT = Pattern.compile(
            "Forge Energy|Redstone Flux|(?<![A-Za-z])(?:RF|FE|EU)(?![A-Za-z])"
            + "|(?<=\\d)([kKMGT]?)(?:RF|FE|EU|HE|J)(?![A-Za-z])"
            + "|(\\d[\\s\\u00a0]+(?:§.)*)(?:MJ|gJ|HE|J|([kKMGT])(?:FE|RF|EU))(?![A-Za-z])");

    private FluxText() {}

    public static String rewrite(String text) {
        return text == null ? null : UNIT.matcher(text).replaceAll("$1$2$3HYEU");
    }
}
