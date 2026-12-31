package com.jagsits.financial.personal.registered;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.List;
import lombok.Builder;

/**
 * The tax of 1% a month on a registered plan's excess (an RRSP's s. 204.1(2.1), an RESP's s. 204.91(1), a TFSA's s.
 * 207.02, an FHSA's s. 207.021): each month's excess, as the plan's own rule measures it (the month's highest, or its
 * end's), at the rate, each to the cent, and the year's as its return works it.
 *
 * @param excess      the twelve months' excesses, January first
 * @param tax         each month's at the rate, to the cent
 * @param totalExcess the months' excesses added
 * @param yearTax     the year's: the total excess at the rate once (T1-OVP, T1E-OVP, RC243), or the months' taxes
 *     added (RC728)
 */
@Builder
record MonthlyExcessTax(List<Money> excess, List<Money> tax, Money totalExcess, Money yearTax) {

    MonthlyExcessTax {
        excess = List.copyOf(excess);
        tax = List.copyOf(tax);
        requireNonNull(totalExcess);
        requireNonNull(yearTax);
    }

    /** How a plan's return works the year's tax from the months'. */
    enum YearTax {
        /** The months' excesses added, at the rate once. */
        ON_THE_TOTAL,
        /** The months' taxes added. */
        MONTHS_ADDED
    }

    static MonthlyExcessTax of(List<Money> excess, Rate rate, YearTax yearTax) {
        if (excess.size() != 12) {
            throw new IllegalArgumentException("twelve months' excesses, not " + excess.size());
        }
        var tax = excess.stream().map(e -> atRate(e, rate)).toList();
        Money totalExcess = Money.sum(excess);
        return MonthlyExcessTax.builder()
                .excess(excess)
                .tax(tax)
                .totalExcess(totalExcess)
                .yearTax(
                        switch (yearTax) {
                            case ON_THE_TOTAL -> atRate(totalExcess, rate);
                            case MONTHS_ADDED -> Money.sum(tax);
                        })
                .build();
    }

    private static Money atRate(Money amount, Rate rate) {
        return amount.toWorking().times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
