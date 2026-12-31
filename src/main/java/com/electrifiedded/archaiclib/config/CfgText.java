package com.electrifiedded.archaiclib.config;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiPredicate;

/** Reads Forge's .cfg text without Forge, for the time before mods load. A path looks like {@code general/horror/enabled}. */
final class CfgText {
    private CfgText() {}

    /** Single values by path. Lists are left out. */
    static Map<String, String> values(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        filter(text, (path, value) -> {
            out.put(path, value);
            return true;
        });
        return out;
    }

    /** The text without the value at {@code path} and the comment right above it. */
    static String without(String text, String path) { return filter(text, (p, v) -> !p.equals(path)); }

    private static String filter(String text, BiPredicate<String, String> keep) {
        StringBuilder out = new StringBuilder(text.length()), comments = new StringBuilder();
        ArrayDeque<String> sections = new ArrayDeque<>();
        boolean list = false;
        for (String line : text.split("(?<=\n)")) {
            String s = line.strip();
            if (!list && s.startsWith("#")) {
                comments.append(line);
                continue;
            }
            boolean kept = true;
            int colon = s.indexOf(':'), eq = s.indexOf('=');
            if (list) list = !s.equals(">");
            else if (colon == 1 && eq > colon) {
                String name = name(s.substring(2, eq));
                kept = keep.test(sections.isEmpty() ? name : String.join("/", sections) + "/" + name, s.substring(eq + 1));
            } else if (colon == 1 && s.endsWith("<")) list = true;
            else if (s.endsWith("{")) sections.addLast(name(s.substring(0, s.length() - 1).strip()));
            else if (s.equals("}")) sections.pollLast();
            if (kept) out.append(comments).append(line);
            comments.setLength(0);
        }
        return out.append(comments).toString();
    }

    private static String name(String s) { return s.length() > 1 && s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s; }
}
