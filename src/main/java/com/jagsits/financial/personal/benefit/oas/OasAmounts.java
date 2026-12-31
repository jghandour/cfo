package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;

@Builder(toBuilder = true)
public record OasAmounts(
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7", name = "Amount of pension")
        Money gross,

        @Statute(act = Act.INCOME_TAX_ACT, section = "180.2(2)", name = "Social benefits repayment")
        Money recovery)
        implements Deflatable<OasAmounts> {

    public static final OasAmounts NONE =
            OasAmounts.builder().gross(Money.ZERO).recovery(Money.ZERO).build();

    public OasAmounts {
        requireNonNull(gross);
        requireNonNull(recovery);
    }

    @Planner
    @JsonProperty
    public Money net() {
        return gross.minus(recovery);
    }

    public OasAmounts plus(OasAmounts other) {
        return OasAmounts.builder()
                .gross(gross.plus(other.gross))
                .recovery(recovery.plus(other.recovery))
                .build();
    }

    @Override
    public OasAmounts deflate(Factor inflationFactor) {
        return OasAmounts.builder()
                .gross(gross.deflate(inflationFactor))
                .recovery(recovery.deflate(inflationFactor))
                .build();
    }
}
