package com.jagsits.financial.common.specification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Lightweight thread-safe region-hit tracker for differential specification suites
 * ({@code docs/testing.md}, Structural rules).
 *
 * <p>A {@code *ComparisonTest} declares mandatory statutory boundary regions once ({@link #of(String...)}), records
 * hits during property tries ({@link #hit(String)} / {@link #hitIf(boolean, String)}), and asserts in {@code @AfterAll}
 * that every declared region was exercised at least once ({@link #assertAllHit()}).
 */
public final class BoundaryRegions {

    private final List<String> declared;
    private final Map<String, LongAdder> counts;

    private BoundaryRegions(List<String> declared) {
        this.declared = List.copyOf(declared);
        this.counts = new ConcurrentHashMap<>(declared.size() * 2);
        for (String region : declared) {
            if (region == null || region.isBlank()) {
                throw new IllegalArgumentException("Boundary region name must be non-blank");
            }
            if (counts.putIfAbsent(region, new LongAdder()) != null) {
                throw new IllegalArgumentException("Duplicate boundary region: " + region);
            }
        }
    }

    /** Declares the mandatory statutory boundary regions for a specification suite. */
    public static BoundaryRegions of(String... regions) {
        if (regions.length == 0) {
            throw new IllegalArgumentException("At least one boundary region must be declared");
        }
        return new BoundaryRegions(List.of(regions));
    }

    /** Records a hit on a declared region; fails fast if the region name was not declared. */
    public void hit(String region) {
        LongAdder counter = counts.get(region);
        if (counter == null) {
            throw new IllegalArgumentException("Undeclared boundary region: " + region);
        }
        counter.increment();
    }

    /** Records a hit on {@code region} when {@code condition} holds. */
    public void hitIf(boolean condition, String region) {
        if (condition) {
            hit(region);
        }
    }

    /** Snapshot of hit counts in declaration order. */
    public Map<String, Long> snapshot() {
        var out = new LinkedHashMap<String, Long>(declared.size() * 2);
        for (String region : declared) {
            LongAdder counter = counts.get(region);
            out.put(region, counter == null ? 0L : counter.sum());
        }
        return Collections.unmodifiableMap(out);
    }

    /** Declared regions with zero hits so far, in declaration order. */
    public List<String> missed() {
        var out = new ArrayList<String>();
        for (String region : declared) {
            LongAdder counter = counts.get(region);
            if (counter == null || counter.sum() == 0L) {
                out.add(region);
            }
        }
        return List.copyOf(out);
    }

    /**
     * Asserts that every declared boundary region was hit at least once; not where the run replays chosen cases
     * ({@code -Dspecification.try}, {@code -Dspecification.replay}), which draw no run's spread.
     */
    public void assertAllHit() {
        if (System.getProperty("specification.try") != null || System.getProperty("specification.replay") != null) {
            return;
        }
        List<String> unhit = missed();
        if (!unhit.isEmpty()) {
            throw new AssertionError("Statutory boundary regions with zero hits ("
                    + unhit.size()
                    + "/"
                    + declared.size()
                    + "): "
                    + unhit
                    + " | counts="
                    + snapshot());
        }
    }

    /**
     * Asserts that every declared boundary region was hit when the current run's case count is at least
     * {@code minimumCases} (for rare regions that only reliably appear in larger or {@code --long} runs).
     */
    public void assertAllHitWhenCasesAtLeast(int minimumCases) {
        if (Integer.getInteger("specification.cases", Tries.NORMAL) >= minimumCases) {
            assertAllHit();
        }
    }
}
