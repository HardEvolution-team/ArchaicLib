/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.util.IStringSerializable;

import java.util.*;
import java.util.function.Function;

/** Property of a block of a newer version, known by its name. */
public final class Prop<T> {
    public final String name;
    final Function<String, T> parse;
    final List<T> values;

    private Prop(String name, Function<String, T> parse, List<T> values) { this.name = name; this.parse = parse; this.values = values; }

    public static Prop<Boolean> bool(String name) { return new Prop<>(name, Boolean::valueOf, Arrays.asList(false, true)); }
    public static Prop<Integer> number(String name, int min, int max) {
        List<Integer> l = new ArrayList<>();
        for (int i = min; i <= max; i++) l.add(i);
        return new Prop<>(name, Integer::valueOf, l);
    }
    public static <E extends Enum<E>> Prop<E> of(String name, Class<E> type) {
        List<E> l = Arrays.asList(type.getEnumConstants());
        return new Prop<>(name, s -> { for (E e : l) if (text(e).equals(s)) return e; return l.get(0); }, l);
    }
    static String text(Object v) { return v instanceof IStringSerializable ? ((IStringSerializable) v).getName() : String.valueOf(v).toLowerCase(Locale.ROOT); }
    T next(T now) { return values.get((values.indexOf(now) + 1) % values.size()); }
}
