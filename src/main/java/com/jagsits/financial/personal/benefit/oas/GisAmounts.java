package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;

@Builder(toBuilder = true)
public record GisAmounts(
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "12", name = "Amount of supplement")
        Money base,

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "12.1", name = "Additional amount")
        Money topUp)
        implements Deflatable<GisAmounts> {

    public static final GisAmounts NONE =
            GisAmounts.builder().base(Money.ZERO).topUp(Money.ZERO).build();

    public GisAmounts {
        requireNonNull(base);
        requireNonNull(topUp);
    }

    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "12", name = "Amount of supplement")
    @JsonProperty
    public Money total() {
        return base.plus(topUp);
    }

    public GisAmounts plus(GisAmounts other) {
        return GisAmounts.builder()
                .base(base.plus(other.base))
                .topUp(topUp.plus(other.topUp))
                .build();
    }

    @Override
    public GisAmounts deflate(Factor inflationFactor) {
        return GisAmounts.builder()
                .base(base.deflate(inflationFactor))
                .topUp(topUp.deflate(inflationFactor))
                .build();
    }
}
