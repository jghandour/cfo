package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import java.time.Year;
import java.time.YearMonth;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** ITA s. 122.72, worked by hand. */
class WorkersBenefitAdvancesTest implements WithAssertions {

    private static final Year YEAR = Year.of(2027);

    @Test
    void aSixthInEachMonthSpecified() {
        var advances = WorkersBenefitAdvances.of(YEAR, Money.of(1665), Money.ZERO, false, Money.of(33));

        // s. 122.72(1), (4): $1,665 / 6 = $277.50 in July and October 2027 and January 2028.
        assertThat(advances.payments())
                .isEqualTo(Map.of(
                        YearMonth.parse("2027-07"), Money.of("277.5"),
                        YearMonth.parse("2027-10"), Money.of("277.5"),
                        YearMonth.parse("2028-01"), Money.of("277.5")));
        assertThat(advances.total()).isEqualTo(Money.of("832.5"));
    }

    @Test
    void allInJulyWhereEachWouldBeUnder33() {
        // s. 122.72(2), (3): $162 / 6 = $27 < $33, so the three, $81, in July.
        var advances = WorkersBenefitAdvances.of(YEAR, Money.of(162), Money.ZERO, false, Money.of(33));

        assertThat(advances.payments()).isEqualTo(Map.of(YearMonth.parse("2027-07"), Money.of(81)));
    }

    @Test
    void noneForOneWhoDiesBeforeJuly() {
        // s. 122.72(5)(a).
        assertThat(WorkersBenefitAdvances.of(YEAR, Money.of(1665), Money.ZERO, true, Money.of(33))
                        .payments())
                .isEmpty();
    }

    @Test
    void theSupplementsAdvancesAreTheSupplementAlone() {
        // s. 117(2.1)(b)(ii): $1,200 basic and $465 supplement pay $1,665 / 6 = $277.50 a month, $832.50; read without
        // s. 122.7(2), the supplement alone, $465 / 6 = $77.50 a month, $232.50 (box 11); the rest, $600, box 10.
        var advances = WorkersBenefitAdvances.of(YEAR, Money.of(1200), Money.of(465), false, Money.of(33));

        assertThat(advances.total()).isEqualTo(Money.of("832.5"));
        assertThat(advances.paid())
                .isEqualTo(WorkersBenefitAdvancesPaid.builder()
                        .basic(Money.of(600))
                        .disabilitySupplement(Money.of("232.5"))
                        .build());
    }

    @Test
    void noneWithoutABenefit() {
        assertThat(WorkersBenefitAdvances.of(YEAR, Money.ZERO, Money.ZERO, false, Money.of(33))
                        .total())
                .isEqualTo(Money.ZERO);
    }

    @Test
    void aMonthAfterARedeterminationIsASixthOfTheBenefitThenDetermined() {
        // s. 122.72(1): redetermined to $1,384.05 before January 2028, that month's is a sixth, $230.675, paid as
        // $230.68; July's and October's stay as paid.
        var advances = WorkersBenefitAdvances.of(YEAR, Money.of(1665), Money.ZERO, false, Money.of(33))
                .redeterminedFrom(YearMonth.parse("2028-01"), Money.of("1384.05"), Money.ZERO, false);

        assertThat(advances.payments())
                .isEqualTo(Map.of(
                        YearMonth.parse("2027-07"), Money.of("277.5"),
                        YearMonth.parse("2027-10"), Money.of("277.5"),
                        YearMonth.parse("2028-01"), Money.of("230.68")));
    }

    @Test
    void afterSingleAdvanceSubsequentMonthPaysOnlyExcessOverAmountIncluded() {
        // s. 122.72(3)(b): the $81 paid in July included $27 for January. A lower/equal redetermination pays nothing
        // in January; an upward redetermination to $1,665 ($277.50/month) pays only the $250.50 excess over $27.
        var initial = WorkersBenefitAdvances.of(YEAR, Money.of(162), Money.ZERO, false, Money.of(33));
        assertThat(initial.redeterminedFrom(YearMonth.parse("2028-01"), Money.of(120), Money.ZERO, false)
                        .payments())
                .isEqualTo(Map.of(YearMonth.parse("2027-07"), Money.of(81)));
        assertThat(initial.redeterminedFrom(YearMonth.parse("2028-01"), Money.of(1665), Money.ZERO, false)
                        .payments())
                .isEqualTo(Map.of(
                        YearMonth.parse("2027-07"), Money.of(81),
                        YearMonth.parse("2028-01"), Money.of("250.5")));
    }

    @Test
    void redeterminationBelowSinglePaymentThresholdAggregatesRemainingMonths() {
        // s. 122.72(2)-(3): initial $1,665 pays $277.50 in July; redetermined before October to $162 ($27/month < $33),
        // October pays both remaining months ($54) and January pays nothing on equal/lower benefit, or only the
        // $250.50 excess over the $27 prepaid for January if redetermined upward to $1,665 before January.
        var afterOct = WorkersBenefitAdvances.of(YEAR, Money.of(1665), Money.ZERO, false, Money.of(33))
                .redeterminedFrom(YearMonth.parse("2027-10"), Money.of(162), Money.ZERO, false);
        assertThat(afterOct.payments())
                .isEqualTo(Map.of(
                        YearMonth.parse("2027-07"), Money.of("277.5"),
                        YearMonth.parse("2027-10"), Money.of(54)));

        var afterJanDown = afterOct.redeterminedFrom(YearMonth.parse("2028-01"), Money.of(120), Money.ZERO, false);
        assertThat(afterJanDown.payments())
                .isEqualTo(Map.of(
                        YearMonth.parse("2027-07"), Money.of("277.5"),
                        YearMonth.parse("2027-10"), Money.of(54)));

        var afterJanUp = afterOct.redeterminedFrom(YearMonth.parse("2028-01"), Money.of(1665), Money.ZERO, false);
        assertThat(afterJanUp.payments())
                .isEqualTo(Map.of(
                        YearMonth.parse("2027-07"), Money.of("277.5"),
                        YearMonth.parse("2027-10"), Money.of(54),
                        YearMonth.parse("2028-01"), Money.of("250.5")));

        // Contrast: redetermined to $0 before October does NOT aggregate; a later upward redetermination before Jan
        // still pays January's full sixth.
        var zeroThenUp = WorkersBenefitAdvances.of(YEAR, Money.of(1665), Money.ZERO, false, Money.of(33))
                .redeterminedFrom(YearMonth.parse("2027-10"), Money.ZERO, Money.ZERO, false)
                .redeterminedFrom(YearMonth.parse("2028-01"), Money.of(1665), Money.ZERO, false);
        assertThat(zeroThenUp.payments())
                .isEqualTo(Map.of(
                        YearMonth.parse("2027-07"), Money.of("277.5"),
                        YearMonth.parse("2028-01"), Money.of("277.5")));

        // Tiny positive benefit whose sixth rounds to $0.00 neither pays nor aggregates.
        var tiny = WorkersBenefitAdvances.of(YEAR, Money.of("0.02"), Money.ZERO, false, Money.of(33));
        assertThat(tiny.payments()).isEmpty();
        assertThat(tiny.redeterminedFrom(YearMonth.parse("2027-10"), Money.of(1665), Money.ZERO, false)
                        .payments())
                .isEqualTo(Map.of(
                        YearMonth.parse("2027-10"), Money.of("277.5"),
                        YearMonth.parse("2028-01"), Money.of("277.5")));
    }
}
