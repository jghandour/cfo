package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.Assignment;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.CppEstimate;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.Death;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.DisabilityPension;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.EachAge;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.EachAgeResponse;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.NonContributingSpouse;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.OneStart;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord.Disability;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord.EarningsDivision;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Unit tests for CPP calculator request options and schedules not covered by published examples alone. */
class CppCalculatorTest implements WithAssertions {

    private static YearMonth month(String ym) {
        return YearMonth.parse(ym);
    }

    /**
     * OneStart.postRetirementBenefitsInPay: $1,000.00 yearly in 2026 rounds to $83.33 monthly (HALF_UP), then indexes
     * year-by-year by the Pension Index (2027 published ratio 1.027 -> $85.58; 2028 at 2% -> $87.29) through
     * scheduleUntil (or the year of death when earlier); zero yields an empty map.
     */
    @Test
    void postRetirementBenefitsInPayIndexesMonthlyAmountOrIsEmptyWhenZero() {
        var base = CppEstimateRequest.builder()
                .birthDate(day("1960-05-10"))
                .source(CppServiceCanadaEstimate.builder()
                        .annualAt65(money("12000"))
                        .build())
                .inflationRate(Rate.of("0.02"))
                .asOfYear(Year.of(2026));

        var positive = (CppOneStartResponse) CppTestUtils.calculate(base.starts(OneStart.builder()
                        .firstPayment(month("2025-06"))
                        .scheduleUntil(month("2028-12"))
                        .postRetirementBenefitsInPay(money("1000"))
                        .build())
                .build());
        assertThat(positive.postRetirementBenefitsInPay())
                .isEqualTo(Map.of(
                        month("2026-01"), money("83.33"),
                        month("2027-01"), money("85.58"),
                        month("2028-01"), money("87.29")));

        var withDeath = (CppOneStartResponse) CppTestUtils.calculate(base.starts(OneStart.builder()
                        .firstPayment(month("2025-06"))
                        .scheduleUntil(month("2028-12"))
                        .death(Death.builder().date(day("2027-04-15")).build())
                        .postRetirementBenefitsInPay(money("1000"))
                        .build())
                .build());
        assertThat(withDeath.postRetirementBenefitsInPay())
                .isEqualTo(Map.of(
                        month("2026-01"), money("83.33"),
                        month("2027-01"), money("85.58")));

        var zero = (CppOneStartResponse) CppTestUtils.calculate(base.starts(OneStart.builder()
                        .firstPayment(month("2025-06"))
                        .scheduleUntil(month("2028-12"))
                        .build())
                .build());
        assertThat(zero.postRetirementBenefitsInPay()).isEmpty();
    }

    /**
     * EachAge.detailStartAge: returns year-by-year contributory period detail only for the requested start age
     * (defaulting to the standard age, 65).
     */
    @Test
    void eachAgeDetailStartAgeReturnsYearsOnlyForTheRequestedStartAge() {
        var record = CppEarningsRecord.builder()
                .earnings(Map.of(
                        Year.of(2020), money("58700"),
                        Year.of(2021), money("61600"),
                        Year.of(2022), money("64900")))
                .build();
        var base = CppEstimateRequest.builder()
                .birthDate(day("1966-01-15"))
                .source(record)
                .inflationRate(Rate.ZERO)
                .asOfYear(Year.of(2026));

        for (Integer asked : new Integer[] {null, 60, 70}) {
            int expectedAge = asked == null ? 65 : asked;
            var response = (EachAgeResponse) CppTestUtils.calculate(
                    base.starts(EachAge.builder().detailStartAge(asked).build()).build());
            for (var ageEstimate : response.estimates()) {
                var fromEarnings = (CppEstimate.FromEarnings) ageEstimate.pension();
                if (fromEarnings.startAge() == expectedAge) {
                    assertThat(fromEarnings.years())
                            .as("detailStartAge=%s, startAge=%d", asked, fromEarnings.startAge())
                            .isNotEmpty();
                } else {
                    assertThat(fromEarnings.years())
                            .as("detailStartAge=%s, startAge=%d", asked, fromEarnings.startAge())
                            .isEmpty();
                }
            }
        }
    }

    /**
     * A post-start division taking effect after an assignment has ceased must not insert a stale post-cessation key
     * into assignment.inPay().
     */
    @Test
    void assignmentInPayHasNoStaleKeyAfterCessationWhenDivisionTakesPlaceLater() {
        var record = CppEarningsRecord.builder()
                .earnings(Map.of(
                        Year.of(2020), money("58700"),
                        Year.of(2021), money("61600"),
                        Year.of(2022), money("64900")))
                .divisions(List.of(EarningsDivision.builder()
                        .from(Year.of(2020))
                        .to(Year.of(2022))
                        .tookPlace(month("2028-06"))
                        .spouseBirthDate(day("1962-03-01"))
                        .build()))
                .build();
        var response = (CppOneStartResponse) CppTestUtils.calculate(CppEstimateRequest.builder()
                .birthDate(day("1961-05-10"))
                .source(record)
                .inflationRate(Rate.ZERO)
                .asOfYear(Year.of(2026))
                .starts(OneStart.builder()
                        .firstPayment(month("2026-06"))
                        .scheduleUntil(month("2030-12"))
                        .assignment(Assignment.builder()
                                .approved(month("2026-06"))
                                .spouse(NonContributingSpouse.builder()
                                        .birthDate(day("1963-08-02"))
                                        .build())
                                .divorced(month("2027-06"))
                                .build())
                        .build())
                .build());
        var assignment = response.findAssignment().orElseThrow();
        assertThat(assignment.ceases()).isEqualTo(month("2027-06"));
        assertThat(assignment.inPay().keySet()).containsExactly(month("2026-07"), month("2027-01"));
    }

    /**
     * Onset-year mixed-earner disability MQP (CPP Act ss. 44(2)(a), 44(2)(b)(ii), 13(1)(a), 17(a), 19(a), 53(1)):
     * Alex, born 1976-05-22, contributes in 2023-2025 (3 years), earns $2,000 employment ($500/mo Jan-Apr) + $6,000
     * self-employment (prorated 4/12 to $2,000) in 2026, and is deemed disabled in 2026-04. Excluding months after
     * 2026-04 in Schedule 8 prorates the YBE to $1,166.67, giving base UPE of $4,000 >= $2,466.67 so 2026 counts as
     * the 4th year of the last 6 and Alex qualifies for a disability pension from 2026-08.
     */
    @Test
    void onsetYearMixedEarnerDisabilityMqpExcludesMonthsAfterDeemedMonth() {
        var record = CppEarningsRecord.builder()
                .earnings(Map.of(
                        Year.of(2023), money("30000"),
                        Year.of(2024), money("30000"),
                        Year.of(2025), money("30000")))
                .incomeReceived(Map.of(
                        month("2026-01"), money("500"),
                        month("2026-02"), money("500"),
                        month("2026-03"), money("500"),
                        month("2026-04"), money("500")))
                .selfEmployedEarnings(Map.of(Year.of(2026), money("6000")))
                .disabilities(
                        List.of(Disability.builder().from(month("2026-04")).build()))
                .build();
        var response = (CppOneStartResponse) CppTestUtils.calculate(CppEstimateRequest.builder()
                .birthDate(day("1976-05-22"))
                .source(record)
                .inflationRate(Rate.ZERO)
                .asOfYear(Year.of(2026))
                .starts(OneStart.builder()
                        .firstPayment(month("2041-06"))
                        .scheduleUntil(month("2046-06"))
                        .build())
                .build());
        assertThat(response.disabilities()).singleElement().isInstanceOfSatisfying(DisabilityPension.class, benefit -> {
            var qualification = benefit.findQualification().orElseThrow();
            assertThat(qualification.qualifies()).isTrue();
            assertThat(qualification.contributedOfLastYears()).isEqualTo(4);
            assertThat(benefit.firstPayment()).isEqualTo(month("2026-08"));
        });
    }
}
