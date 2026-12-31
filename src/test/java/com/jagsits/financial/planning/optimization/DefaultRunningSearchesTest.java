package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.SearchId;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class DefaultRunningSearchesTest implements WithAssertions {

    /**
     * A second search under a running one's id is refused: the first stays the one stopped, and finishing the refused
     * one removes nothing.
     */
    @Test
    void anIdAlreadyRunningIsRefused() {
        var searches = new DefaultRunningSearches();
        var id = SearchId.of("search");
        var first = new SearchControl(10);
        var second = new SearchControl(10);
        assertThat(searches.start(id, first)).isTrue();
        assertThat(searches.start(id, second)).isFalse();
        searches.finish(id, second);
        assertThat(searches.stop(id)).isTrue();
        assertThat(first.isStopped()).isTrue();
        assertThat(second.isStopped()).isFalse();
        searches.finish(id, first);
        assertThat(searches.stop(id)).isFalse();
    }
}
