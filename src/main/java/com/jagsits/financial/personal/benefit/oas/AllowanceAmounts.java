package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;

/** OAS Act s. 22(3), (4), 22.1. */
@Builder(toBuilder = true)
public record AllowanceAmounts(
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "22(3)", name = "Amount of allowance")
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "22(4)", name = "Amount of allowance")
        Money base,

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "22.1(2)", name = "Additional amount to the allowance")
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "22.1(3)", name = "Additional amount to the allowance")
        Money topUp) {

    public static final AllowanceAmounts NONE =
            AllowanceAmounts.builder().base(Money.ZERO).topUp(Money.ZERO).build();

    public AllowanceAmounts {
        requireNonNull(base);
        requireNonNull(topUp);
    }

    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "22(3)", name = "Amount of allowance")
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "22(4)", name = "Amount of allowance")
    @JsonProperty
    public Money total() {
        return base.plus(topUp);
    }

    public AllowanceAmounts plus(AllowanceAmounts other) {
        return AllowanceAmounts.builder()
                .base(base.plus(other.base))
                .topUp(topUp.plus(other.topUp))
                .build();
    }
}
