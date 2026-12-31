package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;

/**
 * Corporate dividends, closing capital gains, and non-attributed investment income/gains from a dependant's own
 * accounts booked during a year.
 */
@Builder(toBuilder = true)
public record DependantBookedIncome(List<DividendPaid> dividends, Money sharesGainOrLoss, ReturnAmounts accountIncome) {

    public static final DependantBookedIncome NONE = DependantBookedIncome.builder()
            .dividends(List.of())
            .sharesGainOrLoss(Money.ZERO)
            .accountIncome(ReturnAmounts.NONE)
            .build();

    public DependantBookedIncome {
        dividends = List.copyOf(dividends);
        requireNonNull(sharesGainOrLoss);
        accountIncome = accountIncome == null ? ReturnAmounts.NONE : accountIncome;
    }

    public boolean isEmpty() {
        return dividends.isEmpty() && sharesGainOrLoss.isZero() && accountIncome.equals(ReturnAmounts.NONE);
    }

    @Builder(toBuilder = true)
    public record DividendPaid(CorporationId payerId, LocalDate date, Dividends dividends) {

        public DividendPaid {
            requireNonNull(payerId);
            requireNonNull(date);
            requireNonNull(dividends);
        }
    }
}
