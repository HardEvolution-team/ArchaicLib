package com.electrifiedded.archaiclib.modern.logistics;

import javax.annotation.Nullable;
import java.util.List;

/** A tile that carries items ({@link Carried}) past the machine two blocks above ({@link IItemProcessor}). */
public interface IItemCarrier {
    /** Puts the results in the place of {@code item}; {@code left} = the part that stays to be worked on. */
    void replace(Carried item, List<Carried> results, @Nullable Carried left);
    /** what lies on this block, for streams of air; {@code fn} may {@link #replace} it */
    default void eachCarried(java.util.function.Consumer<Carried> fn) {}
}
