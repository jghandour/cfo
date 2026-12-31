package com.jagsits.financial.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;

class FuturesTest {

    @Test
    void joinsAResult() {
        assertThat(Futures.join(CompletableFuture.completedFuture(7))).isEqualTo(7);
    }

    @Test
    void joinsResultsInOrder() {
        var futures = List.of(CompletableFuture.supplyAsync(() -> "a"), CompletableFuture.completedFuture("b"));
        assertThat(Futures.joinAll(futures)).containsExactly("a", "b");
    }

    @Test
    void rethrowsAnUncheckedCauseAsItself() {
        var cause = new IllegalStateException("failed");
        assertThatThrownBy(() -> Futures.join(CompletableFuture.supplyAsync(() -> {
                    throw cause;
                })))
                .isSameAs(cause);
    }

    @Test
    void rethrowsAnErrorAsItself() {
        var cause = new AssertionError("failed");
        assertThatThrownBy(() -> Futures.join(CompletableFuture.supplyAsync(() -> {
                    throw cause;
                })))
                .isSameAs(cause);
    }

    @Test
    void keepsTheCompletionExceptionOfACheckedCause() {
        var cause = new Exception("checked");
        assertThatThrownBy(() -> Futures.join(CompletableFuture.failedFuture(cause)))
                .isInstanceOf(CompletionException.class)
                .hasCause(cause);
    }

    @Test
    void failsWithTheFirstFailureInOrder() {
        var first = new IllegalStateException("first");
        var futures = List.of(
                CompletableFuture.<Integer>failedFuture(first),
                CompletableFuture.<Integer>failedFuture(new IllegalArgumentException("second")));
        assertThatThrownBy(() -> Futures.joinAll(futures)).isSameAs(first);
    }
}
