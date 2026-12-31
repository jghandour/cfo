package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Planner;
import lombok.Builder;
import lombok.With;

@With
@Builder(toBuilder = true)
record LifeInsuranceYear(@Planner Money premiums, @Planner Money benefit) implements Deflatable<LifeInsuranceYear> {

    LifeInsuranceYear {
        requireNonNull(premiums);
        requireNonNull(benefit);
    }

    @Override
    public LifeInsuranceYear deflate(Factor inflationFactor) {
        return LifeInsuranceYear.builder()
                .premiums(premiums.deflate(inflationFactor))
                .benefit(benefit.deflate(inflationFactor))
                .build();
    }
}
