package com.jagsits.financial.personal.benefit.child;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.benefit.child.ChildBenefitsTestUtils.calculate;
import static com.jagsits.financial.personal.benefit.child.ChildBenefitsTestUtils.months;
import static com.jagsits.financial.personal.benefit.child.ChildBenefitsTestUtils.monthsFrom;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.Child;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.MaritalStatusChange;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.MaritalStatusChange.Status;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.Spouse;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitResponse;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/**
 * The child benefits at whole cases worked by hand from the law before the engine ran, each with its working: the
 * Canada child benefit and the child disability benefit (ITA s. 122.61), the Ontario child benefit (Taxation Act, 2007 s.
 * 104), across residence, shared custody (s. 122.61(1.1)), the under-$20 lump sum (s. 122.61(2)), a child's death (s.
 * 122.62(9) to (12)) and a change of marital status (s. 122.62(5) to (8)). Each asserts the figures its working gives.
 * Ontario, no inflation; July 2026's amounts (benefits/child/2026) unless a case says otherwise. A month's payment is
 * the running total's twelfth at the cent less what was paid before it (docs/model/conventions.md, Splitting an amount
 * at the cent).
 */
class ChildBenefitWorkedExamplesTest implements WithAssertions {

    private static ChildBenefitRequest.ChildBenefitRequestBuilder benefitYear(int year, String netIncome) {
        return ChildBenefitRequest.builder()
                .benefitYear(BenefitYear.starting(Year.of(year)))
                .netIncome(money(netIncome));
    }

    private static Child.ChildBuilder child(String birthDate) {
        return Child.builder().birthDate(day(birthDate));
    }

    private static Spouse spouse(String netIncome) {
        return Spouse.builder().netIncome(money(netIncome)).build();
    }

    private static MaritalStatusChange change(Status status, String date) {
        return MaritalStatusChange.builder().status(status).date(day(date)).build();
    }

    private static ChildBenefits benefits(String canada, String disability, String provincial) {
        return ChildBenefits.builder()
                .canadaChildBenefit(money(canada))
                .childDisabilityBenefit(money(disability))
                .provincialChildBenefit(money(provincial))
                .build();
    }

    /** The year's Canada child benefit, child disability benefit and provincial child benefit. */
    private void assertAnnual(ChildBenefitResponse response, String canada, String disability, String provincial) {
        assertThat(response.annual()).isEqualTo(benefits(canada, disability, provincial));
    }

    /** What one month pays. */
    private void assertPaid(
            ChildBenefitResponse response, String month, String canada, String disability, String provincial) {
        var paid = response.months().stream()
                .filter(m -> m.month().equals(YearMonth.parse(month)))
                .findFirst()
                .orElseThrow()
                .monthly();
        assertThat(paid).as(month).isEqualTo(benefits(canada, disability, provincial));
    }

    /** Each month, July to June: the children counted and what it pays of each benefit. */
    private ListAssert<Tuple> assertMonths(ChildBenefitResponse response) {
        return assertThat(response.months().stream()
                .map(m -> tuple(
                        m.month(),
                        m.children(),
                        m.monthly().canadaChildBenefit(),
                        m.monthly().childDisabilityBenefit(),
                        m.monthly().provincialChildBenefit()))
                .toList());
    }

    private Tuple month(String month, int children, String canada, String disability, String provincial) {
        return tuple(YearMonth.parse(month), children, money(canada), money(disability), money(provincial));
    }

    // Residence: s. 122.6 "eligible individual" (c), at the month's beginning

    /**
     * One child of 6 to 17, income $30,000, the recipient abroad from 2026-10-15, back on 2027-03-01. Resident at the
     * beginning of July to October (October's first instant is before the 15th), not of November to March (back
     * during March 1, after its first instant), again of April to June. The months resident: Canada child benefit
     * (s. 122.61(1)), under the first threshold $38,237, $6,883 a year; Ontario (s. 104(5)) $1,760 − 8% × ($30,000 −
     * $26,865) = $1,509.20. November to March: no eligible individual, nothing, no child counted; Ontario's s. 104(4) 1
     * none either. The year: 7 × $6,883 / 12 = $4,015.08; 7 × $1,509.20 / 12 = $880.37 (over s. 104(6.2)'s $2.01). By
     * the running total, $573.5833 and $125.7667 a month: $573.58, $573.59, $573.58, $573.58, then April $573.59, $573.58,
     * $573.58; Ontario $125.77, $125.76, $125.77, $125.77, then $125.76, $125.77, $125.77.
     */
    @Test
    void nothingIsPaidForTheMonthsAbroadAtTheirBeginning() {
        var response = calculate(benefitYear(2026, "30000")
                .leftCanada(day("2026-10-15"))
                .returnedToCanada(day("2027-03-01"))
                .children(List.of(child("2016-05-10").build()))
                .build());

        assertAnnual(response, "4015.08", "0", "880.37");
        assertMonths(response)
                .containsExactly(
                        month("2026-07", 1, "573.58", "0", "125.77"),
                        month("2026-08", 1, "573.59", "0", "125.76"),
                        month("2026-09", 1, "573.58", "0", "125.77"),
                        month("2026-10", 1, "573.58", "0", "125.77"),
                        month("2026-11", 0, "0", "0", "0"),
                        month("2026-12", 0, "0", "0", "0"),
                        month("2027-01", 0, "0", "0", "0"),
                        month("2027-02", 0, "0", "0", "0"),
                        month("2027-03", 0, "0", "0", "0"),
                        month("2027-04", 1, "573.59", "0", "125.76"),
                        month("2027-05", 1, "573.58", "0", "125.77"),
                        month("2027-06", 1, "573.58", "0", "125.77"));
    }

    /**
     * One child of 6 to 17, no spouse, income $200,000; the recipient leaves Canada on 2026-09-15. s. 122.61(1) Q =
     * $3,123 + 3.2% × ($200,000 − $82,847) = $6,871.896; A = $6,883 − $6,871.896 = $11.104 a year. Ontario nil. July is
     * the first month under $20 with an overpayment (s. 122.61(2)): at its end the recipient is resident with the
     * child, the departure a later fact, so each of August to June is expected at $11.104 a year and arises in July:
     * $11.10. August and September have nothing over what was expected; October to June, abroad at their beginning,
     * less: nil. No child counted from October.
     */
    @Test
    void aLumpSumIsKeptByARecipientWhoLeavesLater() {
        var response = calculate(benefitYear(2026, "200000")
                .leftCanada(day("2026-09-15"))
                .children(List.of(child("2016-05-10").build()))
                .build());

        assertAnnual(response, "11.10", "0", "0");
        assertMonths(response)
                .containsExactly(
                        month("2026-07", 1, "11.10", "0", "0"),
                        month("2026-08", 1, "0", "0", "0"),
                        month("2026-09", 1, "0", "0", "0"),
                        month("2026-10", 0, "0", "0", "0"),
                        month("2026-11", 0, "0", "0", "0"),
                        month("2026-12", 0, "0", "0", "0"),
                        month("2027-01", 0, "0", "0", "0"),
                        month("2027-02", 0, "0", "0", "0"),
                        month("2027-03", 0, "0", "0", "0"),
                        month("2027-04", 0, "0", "0", "0"),
                        month("2027-05", 0, "0", "0", "0"),
                        month("2027-06", 0, "0", "0", "0"));
    }

    /**
     * Ontario's B counts the children "on the first day of the month" (Taxation Act, 2007 s. 104(5)), read at the 1st's
     * first instant as the federal "at the beginning of the month" (s. 1(6)). Income $30,000 (Q nil, C = 8% × $3,135 =
     * $250.80). Jamie, born 2020-01-15, 6 to 17 all year; Lee, born 2009-03-01, 18 from the first instant of 2027-03-01
     * (Interpretation Act s. 30): counted through February; Kim, born during 2026-09-01: counted from October, by both.
     * July to September: CCB $13,766, Ontario $3,520 − $250.80 = $3,269.20. October to February: $21,923 and $5,029.20.
     * March to June: $6,883 + $8,157 = $15,040 and $3,269.20. The year: $211,073 / 12 = $17,589.42; Ontario $48,030.40 /
     * 12 = $4,002.53. By the running total: July $1,147.17, August $1,147.16, September $1,147.17, October $1,826.92,
     * then $1,826.91, $1,826.92, $1,826.92, $1,826.91, March $1,253.34, then $1,253.33, $1,253.33, $1,253.34; Ontario
     * $272.43, $272.44, $272.43 (the day's reading would count Kim: $419.10), $419.10 to February, $272.43, $272.44,
     * $272.43, $272.43.
     */
    @Test
    void ontarioCountsTheChildrenAtTheFirstInstantOfTheFirst() {
        var response = calculate(benefitYear(2026, "30000")
                .children(List.of(
                        child("2020-01-15").build(),
                        child("2009-03-01").build(),
                        child("2026-09-01").build()))
                .build());

        assertAnnual(response, "17589.42", "0", "4002.53");
        assertMonths(response)
                .containsExactly(
                        month("2026-07", 2, "1147.17", "0", "272.43"),
                        month("2026-08", 2, "1147.16", "0", "272.44"),
                        month("2026-09", 2, "1147.17", "0", "272.43"),
                        month("2026-10", 3, "1826.92", "0", "419.10"),
                        month("2026-11", 3, "1826.91", "0", "419.10"),
                        month("2026-12", 3, "1826.92", "0", "419.10"),
                        month("2027-01", 3, "1826.92", "0", "419.10"),
                        month("2027-02", 3, "1826.91", "0", "419.10"),
                        month("2027-03", 2, "1253.34", "0", "272.43"),
                        month("2027-04", 2, "1253.33", "0", "272.44"),
                        month("2027-05", 2, "1253.33", "0", "272.43"),
                        month("2027-06", 2, "1253.34", "0", "272.43"));
    }

    // Shared custody: s. 122.61(1.1), Ontario s. 104(5.1)

    /**
     * One child of 6 to 17, income $30,000, the recipient its shared-custody parent every month. s. 122.61(1.1): half of
     * A, with the child, $6,883 (Q nil), and B, without it, nil: $3,441.50 a year, July $286.79. Ontario s. 104(5.1):
     * half of $1,760 − $250.80 = $1,509.20 and nil: $754.60, July $62.88.
     */
    @Test
    void aSharedCustodyParentIsPaidHalf() {
        var response = calculate(benefitYear(2026, "30000")
                .children(List.of(child("2016-05-10")
                        .sharedCustody(List.of(monthsFrom("2026-07")))
                        .build()))
                .build());

        assertAnnual(response, "3441.50", "0", "754.60");
        assertPaid(response, "2026-07", "286.79", "0", "62.88");
    }

    /**
     * Income $60,000; a child under 6 full time and one of 6 to 17, eligible for the disability tax credit, shared.
     * Canada child benefit (s. 122.61(1.1)): A, both, $15,040 − 13.5% × ($60,000 − $38,237) = $12,101.995; B, the
     * full-time child alone, $8,157 − 7% × $21,763 = $6,633.59; half, $9,367.7925 a year, $9,367.79, July $780.65. Child
     * disability benefit: with both N $3,480 (O nil under $82,847), without the shared child nil: $1,740, $145 a month.
     * Ontario (s. 104(5.1)): C = 8% × $33,135 = $2,650.80; A $3,520 − $2,650.80 = $869.20, B nil: $434.60, July $36.22.
     */
    @Test
    void theSharedChildsHalfCountsTheFullTimeChildInBoth() {
        var response = calculate(benefitYear(2026, "60000")
                .children(List.of(
                        child("2022-03-15").build(),
                        child("2016-05-10")
                                .disabilityTaxCredit(true)
                                .sharedCustody(List.of(monthsFrom("2026-07")))
                                .build()))
                .build());

        assertAnnual(response, "9367.79", "1740", "434.60");
        assertPaid(response, "2026-07", "780.65", "145", "36.22");
        assertThat(response.months().stream()
                        .map(m -> m.monthly().childDisabilityBenefit())
                        .toList())
                .containsOnly(money("145"));
    }

    /**
     * Income $189,097, one child of 6 to 17, shared to December 2026. Full time: Q = $3,123 + 3.2% × ($189,097 −
     * $82,847) = $6,523, A $360 a year, $30 a month; shared: $180 a year, $15 a month. July is the first month under $20
     * (s. 122.61(2)): at its end the recipient is a shared-custody parent, the end of it not yet known, so each of
     * August to June is expected at $15: July pays $180; August to December nothing; January to June, full time at $30,
     * keep what they have over the $15 expected: $15 each. The year $270. Ontario nil.
     */
    @Test
    void aSharedLumpSumLeavesTheLaterFullTimeMonthsTheirExcess() {
        var response = calculate(benefitYear(2026, "189097")
                .children(List.of(child("2016-05-10")
                        .sharedCustody(List.of(months("2026-07", "2026-12")))
                        .build()))
                .build());

        assertAnnual(response, "270", "0", "0");
        assertMonths(response)
                .containsExactly(
                        month("2026-07", 1, "180", "0", "0"),
                        month("2026-08", 1, "0", "0", "0"),
                        month("2026-09", 1, "0", "0", "0"),
                        month("2026-10", 1, "0", "0", "0"),
                        month("2026-11", 1, "0", "0", "0"),
                        month("2026-12", 1, "0", "0", "0"),
                        month("2027-01", 1, "15", "0", "0"),
                        month("2027-02", 1, "15", "0", "0"),
                        month("2027-03", 1, "15", "0", "0"),
                        month("2027-04", 1, "15", "0", "0"),
                        month("2027-05", 1, "15", "0", "0"),
                        month("2027-06", 1, "15", "0", "0"));
    }

    // A child's death: s. 122.62(9) to (12), Ontario s. 104(2.1)

    /**
     * Income $30,000; Sam, born 2022-03-10 (under 6 at every month's beginning), dies 2026-09-15. July to September:
     * an ordinary qualified dependant. October to March: deemed one, and the recipient its eligible individual, at each
     * beginning (s. 122.62(9), (10)), under 6 as if alive ((11)); Ontario's the same for a death after 2024 (s.
     * 104(2.1)). April on: nothing. CCB $8,157 a year, $679.75 a month for nine months, $6,117.75. Ontario $1,509.20 a
     * year, nine months $1,131.90, paid $125.77, $125.76, $125.77 in turn.
     */
    @Test
    void aChildIsDeemedForTheSixMonthsAfterItsDeath() {
        var response = calculate(benefitYear(2026, "30000")
                .children(List.of(child("2022-03-10").died(day("2026-09-15")).build()))
                .build());

        assertAnnual(response, "6117.75", "0", "1131.90");
        assertMonths(response)
                .containsExactly(
                        month("2026-07", 1, "679.75", "0", "125.77"),
                        month("2026-08", 1, "679.75", "0", "125.76"),
                        month("2026-09", 1, "679.75", "0", "125.77"),
                        month("2026-10", 1, "679.75", "0", "125.77"),
                        month("2026-11", 1, "679.75", "0", "125.76"),
                        month("2026-12", 1, "679.75", "0", "125.77"),
                        month("2027-01", 1, "679.75", "0", "125.77"),
                        month("2027-02", 1, "679.75", "0", "125.76"),
                        month("2027-03", 1, "679.75", "0", "125.77"),
                        month("2027-04", 0, "0", "0", "0"),
                        month("2027-05", 0, "0", "0", "0"),
                        month("2027-06", 0, "0", "0", "0"));
    }

    /**
     * Income $30,000; Sam, born 2022-03-10, dies on 2026-10-01: alive at October's first instant, so counted for
     * October (s. 122.61(1) E; Ontario's "first day of the month", s. 104(5) B, read at the same instant, s. 1(6));
     * November to April deemed. CCB 10 × $679.75 = $6,797.50; Ontario 10 × $1,509.20 / 12 = $1,257.67, by the running
     * total $125.77, $125.76, $125.77 in turn and April's $125.77.
     */
    @Test
    void aChildDyingOnTheFirstIsCountedThatMonth() {
        var response = calculate(benefitYear(2026, "30000")
                .children(List.of(child("2022-03-10").died(day("2026-10-01")).build()))
                .build());

        assertAnnual(response, "6797.50", "0", "1257.67");
        assertMonths(response)
                .containsExactly(
                        month("2026-07", 1, "679.75", "0", "125.77"),
                        month("2026-08", 1, "679.75", "0", "125.76"),
                        month("2026-09", 1, "679.75", "0", "125.77"),
                        month("2026-10", 1, "679.75", "0", "125.77"),
                        month("2026-11", 1, "679.75", "0", "125.76"),
                        month("2026-12", 1, "679.75", "0", "125.77"),
                        month("2027-01", 1, "679.75", "0", "125.77"),
                        month("2027-02", 1, "679.75", "0", "125.76"),
                        month("2027-03", 1, "679.75", "0", "125.77"),
                        month("2027-04", 1, "679.75", "0", "125.77"),
                        month("2027-05", 0, "0", "0", "0"),
                        month("2027-06", 0, "0", "0", "0"));
    }

    /**
     * Benefit year 2028, income nil, no inflation (the 2027 amounts: $8,369 under 6, the child disability benefit's
     * $3,570, Ontario's $1,797). Kim, eligible for the disability tax credit, is born and dies on 2028-08-02. August:
     * not born before its beginning, no qualified dependant. Kim was one immediately prior to the death (s.
     * 122.62(9)(c)) and the recipient its eligible individual ((10)(b)): September to February deemed, at the under-6
     * rate ((11)); died after July 1, so the credit is deemed deductible for 2029 too ((12)). Each deemed month: CCB
     * $697.4167 by the running total ($697.42, $697.41, $697.42, $697.42, $697.41, $697.42), CDB $297.50, Ontario
     * $149.75. The year: $4,184.50, $1,785.00, $898.50.
     */
    @Test
    void aChildBornAndDeadOnOneDayIsDeemedForTheSixMonthsAfter() {
        var response = calculate(benefitYear(2028, "0")
                .children(List.of(child("2028-08-02")
                        .died(day("2028-08-02"))
                        .disabilityTaxCredit(true)
                        .build()))
                .build());

        assertAnnual(response, "4184.50", "1785", "898.50");
        assertMonths(response)
                .containsExactly(
                        month("2028-07", 0, "0", "0", "0"),
                        month("2028-08", 0, "0", "0", "0"),
                        month("2028-09", 1, "697.42", "297.50", "149.75"),
                        month("2028-10", 1, "697.41", "297.50", "149.75"),
                        month("2028-11", 1, "697.42", "297.50", "149.75"),
                        month("2028-12", 1, "697.42", "297.50", "149.75"),
                        month("2029-01", 1, "697.41", "297.50", "149.75"),
                        month("2029-02", 1, "697.42", "297.50", "149.75"),
                        month("2029-03", 0, "0", "0", "0"),
                        month("2029-04", 0, "0", "0", "0"),
                        month("2029-05", 0, "0", "0", "0"),
                        month("2029-06", 0, "0", "0", "0"));
    }

    /**
     * Income $30,000; Sam, born 2022-03-10, lives with the recipient through September and with the other parent from
     * October's beginning; the recipient takes Sam back on October 5 and Sam dies on October 20, so the recipient "was
     * an eligible individual ... immediately before the ... death" (s. 122.62(10)(b)), which the runs at October's
     * beginning wouldn't give. July to September: $8,157 a year, Ontario $1,509.20. October: the other parent's, nothing.
     * November to April: deemed ((9), (10)). CCB 9 × $679.75 = $6,117.75. Ontario 9 × $1,509.20 / 12 = $1,131.90; by
     * the running total July $125.77, August $125.76, September $125.77, October nil, November $125.77, December
     * $125.76, January $125.77, February $125.77, March $125.76, April $125.77.
     */
    @Test
    void theRecipientImmediatelyBeforeTheDeathIsDeemedItsEligibleIndividual() {
        var response = calculate(benefitYear(2026, "30000")
                .children(List.of(child("2022-03-10")
                        .died(day("2026-10-20"))
                        .eligibleImmediatelyBeforeDeath(true)
                        .eligible(List.of(months("2026-07", "2026-09")))
                        .build()))
                .build());

        assertAnnual(response, "6117.75", "0", "1131.90");
        assertMonths(response)
                .containsExactly(
                        month("2026-07", 1, "679.75", "0", "125.77"),
                        month("2026-08", 1, "679.75", "0", "125.76"),
                        month("2026-09", 1, "679.75", "0", "125.77"),
                        month("2026-10", 0, "0", "0", "0"),
                        month("2026-11", 1, "679.75", "0", "125.77"),
                        month("2026-12", 1, "679.75", "0", "125.76"),
                        month("2027-01", 1, "679.75", "0", "125.77"),
                        month("2027-02", 1, "679.75", "0", "125.77"),
                        month("2027-03", 1, "679.75", "0", "125.76"),
                        month("2027-04", 1, "679.75", "0", "125.77"),
                        month("2027-05", 0, "0", "0", "0"),
                        month("2027-06", 0, "0", "0", "0"));
    }

    /**
     * Income $30,000; Sam, born 2022-03-10, in shared custody, dies 2026-09-15. July to September, shared (s.
     * 122.61(1.1)): $4,078.50 a year. October to March deemed ((9), (10)); no one resides with a child who has died, so
     * no one is its "shared-custody parent" (s. 122.6) and (1.1)'s half doesn't apply: $8,157 a year, $679.75 a month
     * (each parent paid it in full, an oddity of the text, kept). CCB (3 × $4,078.50 + 6 × $8,157) / 12 = $5,098.13: July
     * $339.88, August $339.87, September $339.88, then $679.75. Ontario (s. 104(2.1), its own s. 104(1) "shared-custody
     * parent"): $754.60 then $1,509.20 a year, $943.25: July $62.88, August $62.89, September $62.88, October $125.77,
     * November $125.76, December $125.77, January $125.77, February $125.76, March $125.77.
     */
    @Test
    void aSharedChildIsPaidInFullForTheMonthsAfterItsDeath() {
        var response = calculate(benefitYear(2026, "30000")
                .children(List.of(child("2022-03-10")
                        .died(day("2026-09-15"))
                        .sharedCustody(List.of(monthsFrom("2026-07")))
                        .build()))
                .build());

        assertAnnual(response, "5098.13", "0", "943.25");
        assertMonths(response)
                .containsExactly(
                        month("2026-07", 1, "339.88", "0", "62.88"),
                        month("2026-08", 1, "339.87", "0", "62.89"),
                        month("2026-09", 1, "339.88", "0", "62.88"),
                        month("2026-10", 1, "679.75", "0", "125.77"),
                        month("2026-11", 1, "679.75", "0", "125.76"),
                        month("2026-12", 1, "679.75", "0", "125.77"),
                        month("2027-01", 1, "679.75", "0", "125.77"),
                        month("2027-02", 1, "679.75", "0", "125.76"),
                        month("2027-03", 1, "679.75", "0", "125.77"),
                        month("2027-04", 0, "0", "0", "0"),
                        month("2027-05", 0, "0", "0", "0"),
                        month("2027-06", 0, "0", "0", "0"));
    }

    /**
     * Income $50,000 ($11,763 over the first threshold); Sam, born 2022-03-10, and Lee, born 2018-05-01, both shared all
     * year; Sam dies 2026-09-15. July to September (s. 122.61(1.1)): A, both, $15,040 − 13.5% × $11,763 = $13,451.995,
     * B nil: $6,725.9975 a year. October to March: Sam deemed and the recipient's through (10), not shared; Lee still
     * shared, so (1.1) applies: A $13,451.995, B, Lee left out, $8,157 − 7% × $11,763 = $7,333.59: $10,392.7925. April
     * to June, Lee alone, shared: half of $6,883 − $823.41 = $3,029.795. The year $91,624.1325 / 12 = $7,635.34: $560.50
     * July to September; $866.07, $866.06, $866.07, $866.06, $866.07, $866.07 to March; $252.48 April to June. Ontario,
     * C = 8% × $23,135 = $1,850.80: July to March half of $3,520 − $1,850.80 = $1,669.20 (B nil; from October B's Sam,
     * no shared-custody parent's, $1,760 − $1,850.80, nil): $834.60, $69.55 a month; April to June nil. $625.95.
     */
    @Test
    void aLivingSiblingStillSharedKeepsTheMonthHalved() {
        var response = calculate(benefitYear(2026, "50000")
                .children(List.of(
                        child("2022-03-10")
                                .died(day("2026-09-15"))
                                .sharedCustody(List.of(monthsFrom("2026-07")))
                                .build(),
                        child("2018-05-01")
                                .sharedCustody(List.of(monthsFrom("2026-07")))
                                .build()))
                .build());

        assertAnnual(response, "7635.34", "0", "625.95");
        assertMonths(response)
                .containsExactly(
                        month("2026-07", 2, "560.50", "0", "69.55"),
                        month("2026-08", 2, "560.50", "0", "69.55"),
                        month("2026-09", 2, "560.50", "0", "69.55"),
                        month("2026-10", 2, "866.07", "0", "69.55"),
                        month("2026-11", 2, "866.06", "0", "69.55"),
                        month("2026-12", 2, "866.07", "0", "69.55"),
                        month("2027-01", 2, "866.06", "0", "69.55"),
                        month("2027-02", 2, "866.07", "0", "69.55"),
                        month("2027-03", 2, "866.07", "0", "69.55"),
                        month("2027-04", 1, "252.48", "0", "0"),
                        month("2027-05", 1, "252.48", "0", "0"),
                        month("2027-06", 1, "252.48", "0", "0"));
    }

    /**
     * Income $30,000 (Q and O nil). The child disability benefit's N counts the children for whom an amount may be
     * deducted under s. 118.3 "for the taxation year that includes the month" (s. 122.61(1) N (a)). Jamie, born
     * 2015-04-10, the credit for 2027 only: N from January. Kim, born 2020-02-02 (6 by July), the credit for 2026, dies
     * 2026-11-10: deemed December to May (s. 122.62(9), (10)), and died after July 1, so deemed deductible for 2027 too
     * ((12)). CCB (11 × $13,766 + $6,883) / 12 = $13,192.42. CDB (7 × $3,480 + 5 × $6,960) / 12 = $4,930.00: $290 a
     * month but $580 January to May. Ontario (11 × $3,269.20 + $1,509.20) / 12 = $3,122.53. By the running total CCB
     * $1,147.17, $1,147.16, $1,147.17 in turn, June $573.59; Ontario $272.43, $272.44, $272.43, $272.43, $272.44,
     * $272.43 in turn, June $125.76.
     */
    @Test
    void theDisabilityAmountIsTheTaxationYearsOfTheMonth() {
        var response = calculate(benefitYear(2026, "30000")
                .children(List.of(
                        child("2015-04-10")
                                .disabilityTaxCreditYears(List.of(Year.of(2027)))
                                .build(),
                        child("2020-02-02")
                                .died(day("2026-11-10"))
                                .disabilityTaxCreditYears(List.of(Year.of(2026)))
                                .build()))
                .build());

        assertAnnual(response, "13192.42", "4930", "3122.53");
        assertMonths(response)
                .containsExactly(
                        month("2026-07", 2, "1147.17", "290", "272.43"),
                        month("2026-08", 2, "1147.16", "290", "272.44"),
                        month("2026-09", 2, "1147.17", "290", "272.43"),
                        month("2026-10", 2, "1147.17", "290", "272.43"),
                        month("2026-11", 2, "1147.16", "290", "272.44"),
                        month("2026-12", 2, "1147.17", "290", "272.43"),
                        month("2027-01", 2, "1147.17", "580", "272.43"),
                        month("2027-02", 2, "1147.16", "580", "272.44"),
                        month("2027-03", 2, "1147.17", "580", "272.43"),
                        month("2027-04", 2, "1147.17", "580", "272.43"),
                        month("2027-05", 2, "1147.16", "580", "272.44"),
                        month("2027-06", 1, "573.59", "290", "125.76"));
    }

    /**
     * Benefit year 2025 (its amounts: $6,748 a child of 6 to 17, the second threshold $81,222, $3,061 and 3.2% over it),
     * income $190,000; Sam, born 2012-01-15, dies 2025-07-20. A = $6,748 − ($3,061 + 3.2% × $108,778) = $206.104 a year,
     * $17.1753 a month; Ontario nil. July, Sam alive at its beginning, is the first month under $20 (s. 122.61(2)): at
     * its end Sam has died, so August to January are expected deemed ((9), (10), (11)) at $206.104, February to June
     * nothing. July pays 7 × $206.104 / 12 = $120.23; the rest nil. Children 1 to January.
     */
    @Test
    void aLumpSumForeseesADeathByTheMonthsEnd() {
        var response = calculate(benefitYear(2025, "190000")
                .children(List.of(child("2012-01-15").died(day("2025-07-20")).build()))
                .build());

        assertAnnual(response, "120.23", "0", "0");
        assertMonths(response)
                .containsExactly(
                        month("2025-07", 1, "120.23", "0", "0"),
                        month("2025-08", 1, "0", "0", "0"),
                        month("2025-09", 1, "0", "0", "0"),
                        month("2025-10", 1, "0", "0", "0"),
                        month("2025-11", 1, "0", "0", "0"),
                        month("2025-12", 1, "0", "0", "0"),
                        month("2026-01", 1, "0", "0", "0"),
                        month("2026-02", 0, "0", "0", "0"),
                        month("2026-03", 0, "0", "0", "0"),
                        month("2026-04", 0, "0", "0", "0"),
                        month("2026-05", 0, "0", "0", "0"),
                        month("2026-06", 0, "0", "0", "0"));
    }

    /**
     * Benefit year 2025, income $190,000 ($206.104 a year, as above); Sam, born 2012-01-15, dies 2025-05-20, the
     * recipient resident that day; they leave Canada on 2025-07-15. Sam is deemed for June to November ((9)); the
     * recipient its eligible individual ((10)(a), (b)), from September only while resident at the month's beginning
     * ((10)(c), months beginning after August 31, 2025, S.C. 2026, c. 3, s. 44(2)). July, resident, is the first month
     * under $20 (s. 122.61(2)): at its end the recipient is abroad, so August, before (10)(c), is expected at $206.104
     * and September to June at nothing. July pays 2 × $206.104 / 12 = $34.35; the rest nil. Children 1 in July and
     * August.
     */
    @Test
    void aLumpSumAbroadForeseesTheResidenceTestOfTheDeemedMonths() {
        var response = calculate(benefitYear(2025, "190000")
                .leftCanada(day("2025-07-15"))
                .children(List.of(child("2012-01-15").died(day("2025-05-20")).build()))
                .build());

        assertAnnual(response, "34.35", "0", "0");
        assertMonths(response)
                .containsExactly(
                        month("2025-07", 1, "34.35", "0", "0"),
                        month("2025-08", 1, "0", "0", "0"),
                        month("2025-09", 0, "0", "0", "0"),
                        month("2025-10", 0, "0", "0", "0"),
                        month("2025-11", 0, "0", "0", "0"),
                        month("2025-12", 0, "0", "0", "0"),
                        month("2026-01", 0, "0", "0", "0"),
                        month("2026-02", 0, "0", "0", "0"),
                        month("2026-03", 0, "0", "0", "0"),
                        month("2026-04", 0, "0", "0", "0"),
                        month("2026-05", 0, "0", "0", "0"),
                        month("2026-06", 0, "0", "0", "0"));
    }

    /**
     * Benefit year 2025 ($7,997 under 6, Q nil at $30,000); Sam, born 2022-03-10, dies 2025-05-20, the recipient
     * resident that day; they leave Canada on 2025-06-10. Deemed June to November ((9), (10)(a), (b)); (10)(c)'s
     * residence at the month's beginning applies only to months beginning after August 31, 2025 (S.C. 2026, c. 3, s.
     * 44(2)): July and August, abroad, still deemed, $666.4167 a month; September to November not. CCB $1,332.83: July
     * $666.42, August $666.41. Ontario (s. 104(4) para. 2, residence in Ontario on the first day): nil.
     */
    @Test
    void aRecipientAbroadIsPaidTheDeemedMonthsBeforeSeptember2025() {
        var response = calculate(benefitYear(2025, "30000")
                .leftCanada(day("2025-06-10"))
                .children(List.of(child("2022-03-10").died(day("2025-05-20")).build()))
                .build());

        assertAnnual(response, "1332.83", "0", "0");
        assertMonths(response)
                .containsExactly(
                        month("2025-07", 1, "666.42", "0", "0"),
                        month("2025-08", 1, "666.41", "0", "0"),
                        month("2025-09", 0, "0", "0", "0"),
                        month("2025-10", 0, "0", "0", "0"),
                        month("2025-11", 0, "0", "0", "0"),
                        month("2025-12", 0, "0", "0", "0"),
                        month("2026-01", 0, "0", "0", "0"),
                        month("2026-02", 0, "0", "0", "0"),
                        month("2026-03", 0, "0", "0", "0"),
                        month("2026-04", 0, "0", "0", "0"),
                        month("2026-05", 0, "0", "0", "0"),
                        month("2026-06", 0, "0", "0", "0"));
    }

    // A change of marital status: s. 122.62(5) to (8), Ontario s. 104(2)

    /**
     * One child of 6 to 17; the recipient's income $30,000, the spouse's $50,000; the spouse dies 2026-10-15. July to
     * October: $80,000, CCB $6,883 − 7% × $41,763 = $3,959.59, July $329.97; Ontario nil. From November (s.
     * 122.62(5)(a)), the recipient's income alone ((5)(b)): $6,883, Ontario $1,509.20. The year (4 × $3,959.59 + 8 ×
     * $6,883) / 12 = $5,908.53; Ontario 8 × $1,509.20 / 12 = $1,006.13.
     */
    @Test
    void aSpousesDeathLeavesTheRecipientsIncomeFromTheNextMonth() {
        var response = calculate(benefitYear(2026, "30000")
                .spouse(spouse("50000"))
                .maritalStatusChanges(List.of(change(Status.WIDOWED, "2026-10-15")))
                .children(List.of(child("2016-05-10").build()))
                .build());

        assertAnnual(response, "5908.53", "0", "1006.13");
        assertPaid(response, "2026-07", "329.97", "0", "0");
    }

    /**
     * One child of 6 to 17; net income $40,000, adjusted $42,000 (a s. 20(1)(ww) deduction added back), the spouse's
     * $30,000; separated from 2027-01-01, so the first month that begins after it is February. July to January: $72,000,
     * CCB $6,883 − 7% × $33,763 = $4,519.59, July $376.63; Ontario nil. February to June: the net income, $40,000, not
     * the $42,000 (s. 122.62(6)(b)): $6,883 − 7% × $1,763 = $6,759.59; Ontario $1,760 − 8% × $13,135 = $709.20, $59.10
     * a month. The year (7 × $4,519.59 + 5 × $6,759.59) / 12 = $5,452.92; Ontario $295.50.
     */
    @Test
    void aSeparationLeavesTheRecipientsNetIncome() {
        var response = calculate(benefitYear(2026, "40000")
                .adjustedIncome(money("42000"))
                .spouse(spouse("30000"))
                .maritalStatusChanges(List.of(change(Status.SEPARATED, "2027-01-01")))
                .children(List.of(child("2016-05-10").build()))
                .build());

        assertAnnual(response, "5452.92", "0", "295.50");
        assertPaid(response, "2026-07", "376.63", "0", "0");
        assertThat(response.months().stream()
                        .map(m -> m.monthly().provincialChildBenefit())
                        .toList())
                .containsExactly(
                        money("0"),
                        money("0"),
                        money("0"),
                        money("0"),
                        money("0"),
                        money("0"),
                        money("0"),
                        money("59.10"),
                        money("59.10"),
                        money("59.10"),
                        money("59.10"),
                        money("59.10"));
    }

    /**
     * One child of 6 to 17; income $30,000, no spouse at 2025's end; married on 2026-12-31 to a spouse with net income
     * $60,000 and adjusted $55,000. July to December: $6,883, July $573.58; Ontario $1,509.20, July $125.77. From
     * January (s. 122.62(7)(b)): $85,000, Q $3,123 + 3.2% × $2,153 = $3,191.896, $3,691.104; Ontario nil. The year
     * (6 × $6,883 + 6 × $3,691.104) / 12 = $5,287.05; Ontario $754.60.
     */
    @Test
    void aUnionAddsTheNewSpousesAdjustedIncome() {
        var response = calculate(benefitYear(2026, "30000")
                .maritalStatusChanges(List.of(MaritalStatusChange.builder()
                        .status(Status.MARRIED)
                        .date(day("2026-12-31"))
                        .spouse(Spouse.builder()
                                .netIncome(money("60000"))
                                .adjustedIncome(money("55000"))
                                .build())
                        .build()))
                .children(List.of(child("2016-05-10").build()))
                .build());

        assertAnnual(response, "5287.05", "0", "754.60");
        assertPaid(response, "2026-07", "573.58", "0", "125.77");
    }

    /**
     * One child of 6 to 17; net income $45,000, adjusted $47,000, the spouse's at 2025's end $20,000; separated from
     * 2026-03-15, married on 2026-09-10 to a spouse with $30,000. The separation's first month, April 2026, is on base
     * year 2024, so (6)(b) deems nothing for the months on 2025: July to September $67,000, $6,883 − 7% × $28,763 =
     * $4,869.59, July $405.80. October to June (s. 122.62(7)(b)): $47,000 + $30,000, $4,169.59. Ontario nil. The year
     * (3 × $4,869.59 + 9 × $4,169.59) / 12 = $4,344.59.
     */
    @Test
    void aChangeBeforeJulyChangesNothingOfTheBenefitYear() {
        var response = calculate(benefitYear(2026, "45000")
                .adjustedIncome(money("47000"))
                .spouse(spouse("20000"))
                .maritalStatusChanges(List.of(
                        change(Status.SEPARATED, "2026-03-15"),
                        MaritalStatusChange.builder()
                                .status(Status.MARRIED)
                                .date(day("2026-09-10"))
                                .spouse(spouse("30000"))
                                .build()))
                .children(List.of(child("2016-05-10").build()))
                .build());

        assertAnnual(response, "4344.59", "0", "0");
        assertPaid(response, "2026-07", "405.80", "0", "0");
    }

    /**
     * One child of 6 to 17; net income $45,000, adjusted $47,000, the spouse's $20,000; separated from 2026-08-20, then
     * common-law from 2027-02-10 with a partner with $40,000. July and August: $67,000, $4,869.59, July $405.80.
     * September to February ((6)(b)): the net income $45,000, $6,409.59; Ontario $1,760 − 8% × $18,135 = $309.20. March
     * to June: (7)(b)'s deeming governs from its own first month, so the adjusted income is s. 122.6's again, $47,000 +
     * $40,000 = $87,000 (not (6)(b)'s $85,000 carried on): $6,883 − ($3,123 + 3.2% × $4,153) = $3,627.104; Ontario nil.
     * The year (2 × $4,869.59 + 6 × $6,409.59 + 4 × $3,627.104) / 12 = $5,225.43; Ontario 6 × $309.20 / 12 = $154.60.
     */
    @Test
    void aUnionAfterASeparationEndsItsDeeming() {
        var response = calculate(benefitYear(2026, "45000")
                .adjustedIncome(money("47000"))
                .spouse(spouse("20000"))
                .maritalStatusChanges(List.of(
                        change(Status.SEPARATED, "2026-08-20"),
                        MaritalStatusChange.builder()
                                .status(Status.LIVING_COMMON_LAW)
                                .date(day("2027-02-10"))
                                .spouse(spouse("40000"))
                                .build()))
                .children(List.of(child("2016-05-10").build()))
                .build());

        assertAnnual(response, "5225.43", "0", "154.60");
        assertPaid(response, "2026-07", "405.80", "0", "0");
    }
}
