package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.registered.RrspTestUtils.calculate;
import static com.jagsits.financial.personal.registered.RrspTestUtils.employment;
import static com.jagsits.financial.personal.registered.RrspTestUtils.excesses;
import static com.jagsits.financial.personal.registered.RrspTestUtils.groupPlan;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.testing.TestUtils;
import com.jagsits.financial.personal.registered.RrspCalculator.ExcessMonth;
import com.jagsits.financial.personal.registered.RrspCalculator.RrspResponse;
import java.time.Year;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The RRSP calculator at whole cases worked by hand from the Act before the engine ran, each with its working: a
 * deduction limit and an excess whose formulas fall below nil (ITA s. 146(1), 204.2(1.1) to (1.31), s. 257). Alex,
 * born May 1, 1980, in Ontario in 2026; each asserts the figures its working gives.
 */
class RrspWorkedExamplesTest implements WithAssertions {

    private static RrspRequest.RrspRequestBuilder alex() {
        return RrspRequest.builder().year(Year.of(2026)).province(Province.ON).birthDate(day("1980-05-01"));
    }

    private static List<Money> months(String... amounts) {
        return Stream.of(amounts).map(TestUtils::money).toList();
    }

    private static List<Money> each(RrspResponse response, Function<ExcessMonth, Money> figure) {
        return response.excess().months().stream().map(figure).toList();
    }

    /**
     * Written for a defect found: the engine floored the deduction limit, and took the unused room from it.
     *
     * <p>Alex's unused RRSP deduction room at the end of 2025 is −$3,000 (a net past service pension adjustment: s.
     * 146(1) "unused RRSP deduction room", "the amount, which can be positive or negative"); $10,000 of employment
     * income in 2025, $5,000 in 2026, no pension adjustment, no contributions. 2026's limit (s. 146(1) "RRSP deduction
     * limit", A + B + R − C): A = −$3,000; B = the lesser of $33,810 and 18% of $10,000, $1,800; −$1,200, nil by s.
     * 257 (the definition has no "positive or negative"). No deduction. The unused room at the end of 2026 from its own
     * formula, A + B + R − (C + D): −$1,200, not from the floored limit. 2027's limit: A = −$1,200; B = the lesser of
     * $35,390 and 18% of $5,000, $900; −$300, nil. The excess (s. 204.2(1.1)): no undeducted premiums, nil each month;
     * the allowed −$3,000 + $1,800 + $0 + $2,000 = $800.
     */
    @Test
    void aDeductionLimitBelowNilIsNilAndTheUnusedRoomKeepsItsOwnFormula() {
        var response = calculate(alex().unusedRoom(money("-3000"))
                .lastYearEarnedIncome(employment(10_000))
                .earnedIncome(employment(5_000))
                .build());

        assertThat(response.deductionLimit().newRoom()).isEqualTo(money("1800"));
        assertThat(response.deductionLimit().limit()).isEqualTo(money("0"));
        assertThat(response.deduction().deduction()).isEqualTo(money("0"));
        assertThat(response.deduction().unusedRoom()).isEqualTo(money("-1200"));
        assertThat(response.nextYearDeductionLimit().newRoom()).isEqualTo(money("900"));
        assertThat(response.nextYearDeductionLimit().limit()).isEqualTo(money("0"));
        assertThat(excesses(response)).containsOnly(money("0"));
        assertThat(each(response, ExcessMonth::allowed)).containsOnly(money("800"));
    }

    /**
     * Written for a defect found: the engine took s. 204.2(1.1)(b) unfloored ($5,500 every month, $66,000, $660.00).
     *
     * <p>Alex's unused room at the end of 2025 is −$5,000, with $2,500 of contributions paid before 2026 and never
     * deducted, no earned income in 2025 and no pension adjustment. On March 10, 2026 the employer pays $1,000 of
     * Alex's pay into a group RRSP Alex couldn't have stopped (a qualifying group plan amount, s. 204.2(1.31)). The
     * deduction limit −$5,000 is nil (s. 257): nothing deducted, the unused room −$5,000. (1.1)(b), A + B + R + C + D
     * + E: A = −$5,000; B, R and E nil; C = $2,000; A + B + R + C = −$3,000 (each month's allowed). D (s. 204.2(1.3)),
     * from March: F = the lesser of $1,000 and 2027's dollar limit, $1,000; G = (1.1)(b) with C, D and E nil, −$5,000,
     * nil; K nil; F − (G − K) = $1,000; the cumulative excess with D nil, $3,500 − nil: D = $1,000. The undeducted
     * premiums (s. 204.2(1.2)): $2,500 in January and February, $3,500 from March. (1.1)(b) with D: −$3,000 and from
     * March −$2,000, nil both, (b) as a whole floored, not D alone. The cumulative excess: $2,500 in January and
     * February, $3,500 from March. T1-OVP line 4: 2 × $2,500 + 10 × $3,500 = $40,000; the tax at 1%, $400.00 ($25 a
     * month in January and February, $35 from March).
     */
    @Test
    void anExcessWhereTheUnusedRoomIsBelowNilFloorsTheAllowedAsAWhole() {
        var response = calculate(alex().unusedRoom(money("-5000"))
                .unusedContributions(money("2500"))
                .contributions(List.of(groupPlan("2026-03-10", "1000")))
                .build());

        assertThat(response.deductionLimit().limit()).isEqualTo(money("0"));
        assertThat(response.deduction().deduction()).isEqualTo(money("0"));
        assertThat(response.deduction().unusedRoom()).isEqualTo(money("-5000"));
        assertThat(each(response, ExcessMonth::allowed)).containsOnly(money("-3000"));
        assertThat(each(response, ExcessMonth::groupPlanAmount))
                .containsExactlyElementsOf(months(
                        "0", "0", "1000", "1000", "1000", "1000", "1000", "1000", "1000", "1000", "1000", "1000"));
        assertThat(each(response, ExcessMonth::undeductedPremiums))
                .containsExactlyElementsOf(months(
                        "2500", "2500", "3500", "3500", "3500", "3500", "3500", "3500", "3500", "3500", "3500",
                        "3500"));
        assertThat(excesses(response))
                .containsExactlyElementsOf(months(
                        "2500", "2500", "3500", "3500", "3500", "3500", "3500", "3500", "3500", "3500", "3500",
                        "3500"));
        assertThat(each(response, ExcessMonth::tax))
                .containsExactlyElementsOf(
                        months("25", "25", "35", "35", "35", "35", "35", "35", "35", "35", "35", "35"));
        assertThat(response.excess().subjectToTax()).isEqualTo(money("40000"));
        assertThat(response.excess().tax()).isEqualTo(money("400.00"));
    }
}
