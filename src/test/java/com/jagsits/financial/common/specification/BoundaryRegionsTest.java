package com.jagsits.financial.common.specification;

import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link BoundaryRegions}. */
class BoundaryRegionsTest implements WithAssertions {

    @Test
    void passesWhenEveryDeclaredRegionIsHit() {
        var regions = BoundaryRegions.of("december-death", "short-fiscal-year");
        regions.hit("december-death");
        regions.hitIf(false, "short-fiscal-year");
        assertThat(regions.missed()).containsExactly("short-fiscal-year");
        regions.hitIf(true, "short-fiscal-year");

        regions.assertAllHit();
        assertThat(regions.snapshot()).containsEntry("december-death", 1L).containsEntry("short-fiscal-year", 1L);
    }

    @Test
    void failsWithMissedRegionsWhenAnyDeclaredRegionHasZeroHits() {
        var regions = BoundaryRegions.of("region-a", "region-b");
        regions.hit("region-a");

        assertThatThrownBy(regions::assertAllHit)
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("region-b")
                .hasMessageContaining("1/2");
    }

    @Test
    void rejectsUndeclaredOrDuplicateRegions() {
        var regions = BoundaryRegions.of("known");
        assertThatThrownBy(() -> regions.hit("typo")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BoundaryRegions.of("dup", "dup")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(BoundaryRegions::of).isInstanceOf(IllegalArgumentException.class);
    }
}
