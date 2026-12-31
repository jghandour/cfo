package com.jagsits.financial.common.specification.property;

import java.lang.reflect.Method;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What a {@link Property}'s run goes through in place of failing at its first failing try ({@link AroundProperty}): it
 * runs each try itself, and says at the end whether the run failed. Made anew for each run, by its no-argument
 * constructor.
 */
public interface PropertyHook {

    /** The run starts: {@code property} of {@code container}. */
    void begin(Class<?> container, Method property);

    /** The cases to run in place of the draws, each one try's arguments in order; none to draw them. */
    List<Replayed> replayed();

    /**
     * One try, the {@code attempt}th from one: runs {@code body} on {@code arguments}, and lets through only an
     * {@code Assume}'s {@code TestAbortedException} (the try is discarded).
     */
    void attempt(int attempt, List<Object> arguments, Runnable body);

    /**
     * The run ends after {@code tries}, on {@code seed}; {@code stopped} is what ended it early (a draw that failed).
     * Throws where the run failed.
     */
    void end(String seed, int tries, @Nullable Throwable stopped);

    /** A case read back from where a run before left it: {@code origin}. */
    record Replayed(String origin, List<Object> arguments) {}
}
