package com.jagsits.financial.planning.optimization;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.RequiredArgsConstructor;

/**
 * A search's stop flag and its count of plans projected so far, shared by its runs (each of a sweep's points too),
 * its progress and whoever stops it.
 */
@RequiredArgsConstructor
public final class SearchControl {

    private final long mostRuns;

    private final AtomicBoolean stopped = new AtomicBoolean();
    private final AtomicInteger runs = new AtomicInteger();

    void stop() {
        stopped.set(true);
    }

    boolean isStopped() {
        return stopped.get();
    }

    void counted() {
        runs.incrementAndGet();
    }

    RunningSearches.Progress progress() {
        return RunningSearches.Progress.builder()
                .runs(runs.get())
                .mostRuns(mostRuns)
                .build();
    }
}
