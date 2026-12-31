package com.jagsits.financial.common;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Waiting for runs made in parallel, a failed run failing the caller as itself, not wrapped in its future's. */
public final class Futures {

    private Futures() {}

    /** Its result; a run that threw an unchecked exception or an error rethrows it as it was thrown. */
    public static <T> T join(CompletableFuture<T> future) {
        try {
            return future.join();
        } catch (CompletionException e) {
            switch (e.getCause()) {
                case RuntimeException cause -> throw cause;
                case Error cause -> throw cause;
                case null, default -> throw e;
            }
        }
    }

    /** Their results in order; the first of them to fail, in that order, throws as {@link #join} does. */
    public static <T> List<T> joinAll(List<CompletableFuture<T>> futures) {
        return futures.stream().map(Futures::join).toList();
    }
}
