package com.jagsits.financial.app;

import com.jagsits.financial.planning.projection.PlanNormalizer;
import org.assertj.core.api.WithAssertions;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Normalizing a normalized plan changes nothing and adds nothing: each step fills only what's empty. Every projection
 * scenario but the validation ones.
 */
final class NormalizedTwiceChecks implements WithAssertions {

    @Autowired
    PlanNormalizer normalizer;

    void changesNothing(PlanCase plan) {
        var request = plan.request();
        var once = normalizer.normalize(request);
        var twice = normalizer.normalize(once.value());
        assertThat(twice.added()).isEmpty();
        assertThat(twice.value()).isEqualTo(once.value());
    }
}
