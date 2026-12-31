package com.jagsits.financial.app;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What the recording calculators (the beans the checks wrap to see the requests the projection makes them) were asked
 * since {@link #clear()}: one list for every kind, read by the type of what was recorded. The tests of a JVM run one at
 * a time, so a run's calls are the ones since the clear.
 */
final class RecordedCalls {

    private static final List<Object> CALLS = new CopyOnWriteArrayList<>();

    private RecordedCalls() {}

    static void add(Object call) {
        CALLS.add(call);
    }

    static void clear() {
        CALLS.clear();
    }

    /** A copy of what's recorded now. */
    static List<Object> snapshot() {
        return List.copyOf(CALLS);
    }

    /** What's recorded now of this type, in order. */
    static <T> List<T> of(Class<T> type) {
        return of(snapshot(), type);
    }

    static <T> List<T> of(List<Object> calls, Class<T> type) {
        return calls.stream().filter(type::isInstance).map(type::cast).toList();
    }
}
