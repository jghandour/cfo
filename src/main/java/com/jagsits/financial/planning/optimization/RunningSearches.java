package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.SearchId;
import java.util.Optional;
import lombok.Builder;

/**
 * The searches running now that their callers named, while they run: how far each has got, and a stop. Nothing is kept
 * once a search returns.
 */
public interface RunningSearches {

    /** Whether it started: an id already running is refused, as putting over it would leave that search unstoppable. */
    boolean start(SearchId id, SearchControl control);

    void finish(SearchId id, SearchControl control);

    boolean stop(SearchId id);

    Optional<Progress> findProgress(SearchId id);

    /**
     * How far a search has got.
     *
     * @param mostRuns the most plans it projects; it stops sooner when no single change improves its best
     */
    @Builder(toBuilder = true)
    record Progress(int runs, long mostRuns) {}
}
