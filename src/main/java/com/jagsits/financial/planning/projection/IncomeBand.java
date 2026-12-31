package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** The floor topped up to on December 31 and the ceiling shortfalls hold RRSP and RRIF draws under. */
@Builder(toBuilder = true)
record IncomeBand(
        @Planner @Nullable Money floor, @Planner @Nullable Money ceiling) implements Deflatable<IncomeBand> {

    @Override
    public IncomeBand deflate(Factor inflationFactor) {
        return toBuilder()
                .floor(floor == null ? null : floor.deflate(inflationFactor))
                .ceiling(ceiling == null ? null : ceiling.deflate(inflationFactor))
                .build();
    }
}
