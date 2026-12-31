package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.benefit.oas.OasTestUtils.calculate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.personal.benefit.oas.OasCalculator.AgeEstimate;
import com.jagsits.financial.personal.benefit.oas.OasCalculator.EachAgeResponse;
import java.time.YearMonth;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/**
 * The OAS estimate at whole cases worked by hand from the law before the engine ran, each with its working, asserting
 * the figures its working gives.
 */
class OasEstimateWorkedExamplesTest implements WithAssertions {

    /**
     * Each start's age, first payment, real monthly pension and first full year's, nominal monthly pension and first full
     * year's, and the months its payment is suspended from.
     */
    private List<Tuple> estimates(EachAgeResponse response) {
        return response.estimates().stream()
                .map(AgeEstimate::estimate)
                .map(e -> tuple(
                        e.startAge(),
                        e.firstPayment(),
                        e.real().monthly(),
                        e.real().annual().gross(),
                        e.nominal().monthly(),
                        e.nominal().annual().gross(),
                        e.suspensions().stream()
                                .map(OasEstimate.Suspension::from)
                                .toList()))
                .toList();
    }

    private Tuple estimate(
            int age,
            String firstPayment,
            String realMonthly,
            String realYear,
            String nominalMonthly,
            String nominalYear,
            String suspendedFrom) {
        return tuple(
                age,
                YearMonth.parse(firstPayment),
                money(realMonthly),
                money(realYear),
                money(nominalMonthly),
                money(nominalYear),
                List.of(YearMonth.parse(suspendedFrom)));
    }

    /**
     * Born May 15, 1961, 15 years of residence at 65, living in Canada after 65 until leaving on August 20, 2027, no
     * inflation, no other income. s. 9(3): one who ceases to reside in Canada is paid until six months after the end of
     * that month, unless they had resided there twenty years after 18 (s. 9(4)); s. 3(2)(b): under twenty years, a
     * partial pension only to one resident the day before approval. At leaving 16 years, so payment stops after
     * February 2028.
     *
     * <p>65 (approved May 15, 2026): $765.55 × 15/40 = $287.08125, $287.08 real; nominal, June 2026's quarter, $743.05 ×
     * 15/40 = $278.64. Its first full year, 2027: twelve payments of January 2027's $765.55 held at 0% (November 2026's
     * stored 169.3 is below Q1 2027's 170.1, so s. 7(4) holds it flat), $3,444.96 real and nominal.
     *
     * <p>66 (approved May 15, 2027, still resident): the 15 years increased 12 × 0.6% = 7.2%, $287.08125 × 1.072 =
     * $307.75 real and nominal, from June 2027. 2028 pays January and February only: $615.50.
     *
     * <p>67 to 70: approved after leaving, with 16 years: nothing, no increase.
     */
    @Test
    void aPartialPensionUnderTwentyYearsStopsSixMonthsAfterLeaving() {
        var response = (EachAgeResponse) calculate(OasEstimateRequest.builder()
                .birthDate(day("1961-05-15"))
                .residencyYears(15)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                        .from(day("2027-08-20"))
                        .build()))
                .inflationRate(Rate.ZERO)
                .otherNetIncome(Money.ZERO)
                .starts(OasCalculator.EachAge.builder().build())
                .build());

        assertThat(estimates(response).subList(0, 2))
                .containsExactly(
                        estimate(65, "2026-06", "287.08", "3444.96", "278.64", "3444.96", "2028-03"),
                        estimate(66, "2027-06", "307.75", "615.50", "307.75", "615.50", "2028-03"));
        assertThat(response.estimates().getFirst().estimate().real().monthlyFrom75())
                .isEqualTo(Money.ZERO);
        assertThat(response.estimates().get(1).estimate().deferralIncreaseRate())
                .isEqualByComparingTo(Rate.of("0.072"));
        assertThat(response.estimates().stream()
                        .skip(2)
                        .map(AgeEstimate::estimate)
                        .map(e -> tuple(e.startAge(), e.payable(), e.real().monthly()))
                        .toList())
                .containsExactly(
                        tuple(67, false, Money.ZERO),
                        tuple(68, false, Money.ZERO),
                        tuple(69, false, Money.ZERO),
                        tuple(70, false, Money.ZERO));
    }
}
