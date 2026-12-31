package com.jagsits.financial.planning.common;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * Refunded with the year's own balance (T1A; T2 Schedule 4; T3A). Each earlier taxation year carried back to is keyed
 * by its last day ({@code LocalDate}).
 *
 * @param refund the earlier years' tax less what it is with the losses
 */
@Builder(toBuilder = true)
public record LossCarryBack(
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        Map<LocalDate, Money> netCapitalLosses,

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        Map<LocalDate, Money> nonCapitalLosses,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "152(6)(c)",
                name = "Reassessment where certain deductions claimed")
        Money refund)
        implements Deflatable<LossCarryBack> {

    public LossCarryBack {
        netCapitalLosses = unmodifiableMap(new LinkedHashMap<>(netCapitalLosses));
        nonCapitalLosses = unmodifiableMap(new LinkedHashMap<>(nonCapitalLosses));
        requireNonNull(refund);
    }

    public Money netCapitalLossesTotal() {
        return Money.sum(netCapitalLosses.values());
    }

    public Money nonCapitalLossesTotal() {
        return Money.sum(nonCapitalLosses.values());
    }

    @Override
    public LossCarryBack deflate(Factor inflationFactor) {
        return toBuilder()
                .netCapitalLosses(Deflatable.deflateEach(netCapitalLosses, inflationFactor))
                .nonCapitalLosses(Deflatable.deflateEach(nonCapitalLosses, inflationFactor))
                .refund(refund.deflate(inflationFactor))
                .build();
    }
}
