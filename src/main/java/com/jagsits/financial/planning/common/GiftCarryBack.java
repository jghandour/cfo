package com.jagsits.financial.planning.common;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;

/**
 * A final return's gifts carried back to the year before the death, refunded with the final return's balance.
 *
 * @param gifts  of the gifts the person made in the year of death and their estate's (s. 118.1(1) "total charitable
 *     gifts" (c)(i)(B), (C)), those the year before claims
 * @param refund the year before's tax less what it is with the gifts, and the year of death's as first filed less as
 *     filed with what the reassessment leaves it (the minimum tax it carries on)
 */
@Builder(toBuilder = true)
public record GiftCarryBack(
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        Money gifts,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "152(6)(c)",
                name = "Reassessment where certain deductions claimed")
        Money refund)
        implements Deflatable<GiftCarryBack> {

    public GiftCarryBack {
        requireNonNull(gifts);
        requireNonNull(refund);
    }

    @Override
    public GiftCarryBack deflate(Factor inflationFactor) {
        return toBuilder()
                .gifts(gifts.deflate(inflationFactor))
                .refund(refund.deflate(inflationFactor))
                .build();
    }
}
