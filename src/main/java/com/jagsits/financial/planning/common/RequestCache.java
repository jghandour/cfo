package com.jagsits.financial.planning.common;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.util.function.SingletonSupplier;

/**
 * A calculator's answers kept by the whole request, for one caller whose requests repeat, as long as the caller keeps
 * it (docs/architecture.md, Calculators match CRA): a calculator is a pure function of its request, and the request's
 * every field is in its equality, so no answer outlives what it was asked of.
 *
 * <p>Past its limit it lets go of the request asked longest ago, so a run asks its calculator the same number of times
 * every time it runs (docs/architecture.md, Caches: Caffeine's eviction is by sampled frequency, its sketch hashing the
 * requests, an enum's hash differing from one JVM to the next). Each answer is worked out once, outside the lock that
 * keeps the order, so callers on other threads wait only for the request they share.
 */
@RequiredArgsConstructor
public final class RequestCache<Q, R> {

    private final Function<Q, R> calculator;
    /** More than the distinct requests the caller asks while it keeps the cache. */
    private final int limit;
    /** In the order last asked: an access-ordered map. */
    private final Map<Q, SingletonSupplier<R>> answers = new LinkedHashMap<>(16, 0.75f, true);

    public R answer(Q request) {
        SingletonSupplier<R> answer;
        synchronized (answers) {
            answer = answers.computeIfAbsent(request, asked -> SingletonSupplier.of(() -> calculator.apply(asked)));
            if (answers.size() > limit) {
                var askedLongestAgo = answers.keySet().iterator();
                askedLongestAgo.next();
                askedLongestAgo.remove();
            }
        }
        return answer.obtain();
    }
}
