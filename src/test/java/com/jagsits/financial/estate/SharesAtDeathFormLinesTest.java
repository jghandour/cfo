package com.jagsits.financial.estate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormAmount;
import com.jagsits.financial.common.form.FormAmounts;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.testing.FormPrecision;
import com.jagsits.financial.personal.tax.PersonalTax;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The lines the shares at death response gives add up as the forms add them, for each request stored as the
 * calculator's fixtures ({@link SharesAtDeathTestUtils#fixtures}): the final return's Schedule 3 row for each holding,
 * the estate's T3 Schedule 1 row for the shares and its line 1646, and what they bring to the final return's line 19700
 * (with the rows passing to the spouse deemed sold at value) and the T3's line 1.
 */
class SharesAtDeathFormLinesTest implements WithAssertions {

    static List<String> fixtures() {
        return SharesAtDeathTestUtils.fixtures();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    void linesAddUp(String name) {
        var normalized = SharesAtDeathTestUtils.normalizer().normalize(SharesAtDeathTestUtils.fixture(name));
        assertThat(FormPrecision.offPrecision(normalized)).isEmpty();
        var response = SharesAtDeathTestUtils.calculator().calculate(normalized);
        assertThat(FormPrecision.offPrecision(response)).isEmpty();
        response.deceased().forEach((person, deceased) -> {
            deceased.holdings()
                    .forEach((corporation, holding) -> assertThat(holding.capitalGain())
                            .as("%s Schedule 3 column 5, s. 112(3)(a)'s reduction added back", corporation)
                            .isEqualByComparingTo(holding.proceedsOfDisposition()
                                    .minus(holding.adjustedCostBase())
                                    .plus(holding.lessDividendsReceived())));
            Money without = schedule3Total(response.withoutShares().get(person));
            // The rows passing to the spouse deemed sold at value are on the same final return (s. 70(5), 70(6.2)).
            Money rowsGain = response.rolledOver().getOrDefault(person, List.of()).stream()
                    .map(r -> Optional.ofNullable(r.capitalGain()).orElse(Money.ZERO))
                    .collect(Money.summing());
            for (var way : SharesAtDeath.Way.values()) {
                var maybe = deceased.findOutcome(way);
                if (maybe.isEmpty()) {
                    continue;
                }
                var outcome = maybe.get();
                var disposition = outcome.estateDisposition();
                Money outlays =
                        disposition.outlaysAndExpenses() == null ? Money.ZERO : disposition.outlaysAndExpenses();
                assertThat(disposition.capitalGain())
                        .as("%s T3 Schedule 1 line 1032", way)
                        .isEqualByComparingTo(disposition
                                .proceedsOfDisposition()
                                .minus(disposition.adjustedCostBase())
                                .minus(outlays)
                                .plus(disposition.stopLossReduction()));
                assertThat(outcome.capitalGain())
                        .as("%s the gain at death the way files", way)
                        .isEqualByComparingTo(deceased.capitalGain());
                // Line 19700 is written at the cent, the gain on the shares to Money's places: a cent apart at most.
                assertThat(schedule3Total(outcome.finalReturn())
                                .minus(without)
                                .minus(outcome.capitalGain())
                                .plus(outcome.capitalLossesTransferred())
                                .minus(rowsGain)
                                .abs()
                                .isGreaterThan(Money.CENT))
                        .as("%s the final return's 19700 with the shares", way)
                        .isFalse();
                assertThat(outcome.estate().taxableCapitalGains())
                        .as("%s T3 line 1", way)
                        .isEqualByComparingTo(disposition
                                .capitalGain()
                                .plus(outcome.capitalLossesTransferred())
                                // What's transferred from the pipeline's sale's own, earlier, year isn't this one's.
                                .minus(Optional.ofNullable(outcome.saleCapitalLossesTransferred())
                                        .orElse(Money.ZERO))
                                .atLeastZero()
                                .dividedBy(2)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            }
        });
        response.schedule3().forEach((person, lines) -> {
            if (response.deceased().containsKey(person)) {
                return;
            }
            // Only shares passing to the spouse: the final return's 19700 with them is line 13200's more than without.
            assertThat(schedule3Total(
                                    response.finalReturns().people().get(person).tax())
                            .minus(schedule3Total(response.withoutShares().get(person)))
                            .minus(lines.sharesGainOrLoss())
                            .abs()
                            .isGreaterThan(Money.CENT))
                    .as("%s line 13200 in the final return's 19700", person)
                    .isFalse();
            assertThat(lines.sharesProceeds())
                    .as("%s line 13199", person)
                    .isEqualByComparingTo(response.rolledOver().get(person).stream()
                            .map(r -> Optional.ofNullable(r.proceedsOfDisposition())
                                    .orElse(Money.ZERO))
                            .collect(Money.summing()));
        });
    }

    private static Money schedule3Total(PersonalTax tax) {
        return FormAmounts.of(tax).stream()
                .filter(a -> a.form() == Form.T1_SCHEDULE_3 && a.line().equals("19700"))
                .map(FormAmount::amount)
                .collect(Money.summing());
    }
}
