package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import lombok.Builder;
import lombok.With;

/**
 * The taxable dividends that would recover what's left of each RDTOH.
 *
 * @param eligible    eligible dividends to recover eligible RDTOH
 * @param nonEligible non-eligible dividends to recover non-eligible RDTOH
 */
@With
@Builder(toBuilder = true)
public record RdtohRecovery(
        @Planner Money eligible, @Planner Money nonEligible) implements Deflatable<RdtohRecovery> {

    public RdtohRecovery {
        requireNonNull(eligible);
        requireNonNull(nonEligible);
    }

    @Override
    public RdtohRecovery deflate(Factor inflationFactor) {
        return RdtohRecovery.builder()
                .eligible(eligible.deflate(inflationFactor))
                .nonEligible(nonEligible.deflate(inflationFactor))
                .build();
    }
}
