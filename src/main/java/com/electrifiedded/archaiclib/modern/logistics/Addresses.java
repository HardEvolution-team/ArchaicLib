/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.logistics;

import java.util.*;
import java.util.regex.*;

/** Names of places with wildcards: * ? [abc] {one,two}. Either side may have them. */
public final class Addresses {
    private Addresses() {}
    private static final Map<String, Pattern> KNOWN = new LinkedHashMap<String, Pattern>(64, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, Pattern> e) { return size() > 256; } };

    public static boolean match(String box, String address) {
        if (address.trim().isEmpty()) return box.trim().isEmpty();
        if (address.equals("*") || box.equals("*") || address.equals(box)) return true;
        return pattern(box).matcher(address).matches() || pattern(address).matcher(box).matches();
    }
    public static synchronized Pattern pattern(String glob) {
        return KNOWN.computeIfAbsent(glob, g -> {
            StringBuilder b = new StringBuilder();
            int group = 0;
            for (int i = 0; i < g.length(); i++) {
                char c = g.charAt(i);
                if (c == '\\' && i + 1 < g.length()) b.append(Pattern.quote(String.valueOf(g.charAt(++i))));
                else if (c == '*') b.append(".*");
                else if (c == '?') b.append('.');
                else if (c == '{') { b.append("(?:"); group++; }
                else if (c == '}' && group > 0) { b.append(')'); group--; }
                else if (c == ',' && group > 0) b.append('|');
                else if (c == '[' && g.indexOf(']', i + 1) > i + 1) {
                    int e = g.indexOf(']', i + 1);
                    String in = g.substring(i + 1, e);
                    b.append(in.startsWith("!") ? "[^" : "[").append((in.startsWith("!") ? in.substring(1) : in).replace("\\", "\\\\").replace("[", "\\[").replace("^", "\\^").replace("&", "\\&")).append(']');
                    i = e;
                } else b.append(Pattern.quote(String.valueOf(c)));
            }
            try { return Pattern.compile(b.toString(), Pattern.DOTALL); } catch (PatternSyntaxException e) { return Pattern.compile(Pattern.quote(g)); }
        });
    }
}
