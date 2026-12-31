package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import lombok.Builder;

/**
 * One person's Canada workers benefit advances for a year as their RC210 slip splits them (Schedule 6 Step 4), what
 * ITA s. 117(2.1)(b) reads: their whole advances (s. 122.72(1), (3)) are the two together.
 *
 * @param basic                box 10: as if s. 122.72(1) were read without s. 122.7(3), the basic amount's
 * @param disabilitySupplement box 11: as if it were read without s. 122.7(2), the disability supplement's
 */
@Builder(toBuilder = true)
public record WorkersBenefitAdvancesPaid(Money basic, Money disabilitySupplement) {

    public static final WorkersBenefitAdvancesPaid NONE = WorkersBenefitAdvancesPaid.builder()
            .basic(Money.ZERO)
            .disabilitySupplement(Money.ZERO)
            .build();

    public WorkersBenefitAdvancesPaid {
        requireNonNull(basic);
        requireNonNull(disabilitySupplement);
    }

    public Money total() {
        return basic.plus(disabilitySupplement);
    }
}
