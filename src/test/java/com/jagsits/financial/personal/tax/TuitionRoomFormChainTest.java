package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Schedule 11 line 11, Schedule 2 line 7, ON(S11) line 2, and ON(S2) tuition and spouse-transfer rooms: first
 * bracket takes line 26000 directly; above it, written bracket tax divided by the lowest rate to the cent; federal
 * split tax added separately and bounded by s. 120.4(3)'s floor; Ontario spouse transfer includes surtax and split tax.
 */
class TuitionRoomFormChainTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final InflationIndex FLAT = InflationIndex.of(YEAR, Rate.ZERO);

    private final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    @Test
    void federalFirstBracketTakesLine26000Directly() {
        // 2026 BPA $16,452; taxable income $20,000.01 <= $58,523 -> Schedule 11 line 11 = $20,000.01, room = $3,548.01.
        var tax = tax(TaxpayerIncome.builder()
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of("20000.01"))
                        .build())
                .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                        .fees(Money.of(10_000))
                        .build()));

        assertThat(tax.federalCredits().tuition()).isEqualByComparingTo(Money.of("3548.01"));
    }

    @Test
    void federalAboveFirstBracketDividesWrittenLine76ByLowestRate() {
        // 2026 taxable income $60,000: line 76 = $58,523 * 14% + $1,477 * 20.5% = $8,496.01;
        // line 11 = round($8,496.01 / 0.14) = $60,685.79; minus BPA $16,452 = $44,233.79.
        var tax = tax(TaxpayerIncome.builder()
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of(60_000))
                        .build())
                .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                        .carriedForward(Money.of(50_000))
                        .build()));

        assertThat(tax.federalTaxOnTaxableIncome()).isEqualByComparingTo(Money.of("8496.01"));
        assertThat(tax.federalCredits().tuition()).isEqualByComparingTo(Money.of("44233.79"));
    }

    @Test
    void federalTuitionRoomAddsT1206Line8DividedByLowestRate() {
        // $20,000.01 interest + $1,000 split other income (T1206 line 8 = $330.00, line 8A = round($330 / 0.14) =
        // $2,357.14): s. 118.61(2)(b) room = $20,000.01 + $2,357.14 - $16,452.00 = $5,905.15; s. 120.4(3) holds net
        // federal tax at $330.00.
        var tax = tax(TaxpayerIncome.builder()
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of("20000.01"))
                        .build())
                .splitIncome(
                        SplitDividends.NONE.toBuilder().other(Money.of(1_000)).build())
                .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                        .fees(Money.of(10_000))
                        .build()));

        assertThat(tax.federalSplitIncomeTax()).isEqualByComparingTo(Money.of("330.00"));
        assertThat(tax.federalCredits().tuition()).isEqualByComparingTo(Money.of("5905.15"));
        assertThat(tax.netFederalTax()).isEqualByComparingTo(Money.of("330.00"));
    }

    @Test
    void ontarioFirstBracketTakesLine26000Directly() {
        // 2026 Ontario BPA $12,989; taxable income $20,000.01 <= $53,891 -> ON(S11) line 2 = $20,000.01,
        // room = $20,000.01 - $12,989 = $7,011.01.
        var tax = tax(TaxpayerIncome.builder()
                .lines(T1Income.builder()
                        .interestAndInvestmentIncome(Money.of("20000.01"))
                        .build())
                .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                        .provincialCarriedForward(Money.of(10_000))
                        .build()));

        assertThat(tax.provincial().tuitionClaimed()).isEqualByComparingTo(Money.of("7011.01"));
    }

    @Test
    void schedule2UsesWrittenLine7AndOntarioSurtax() {
        // Spouse age 66 with $20,000.01 interest (age amount $9,208, BPA $16,452 -> excess over line 7 = $20,000.01
        // is $5,659.99 federally) transferring unused age amount to higher-income spouse.
        PersonId first = PersonId.of("p1");
        PersonId second = PersonId.of("p2");
        var household = engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                .year(YEAR)
                .couple(true)
                .inflation(FLAT)
                .incomes(Map.of(
                        first,
                        TaxpayerIncome.builder()
                                .province(Province.ON)
                                .age(66)
                                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                        .supportsSpouse(true)
                                        .build())
                                .lines(T1Income.builder()
                                        .interestAndInvestmentIncome(Money.of(100_000))
                                        .build())
                                .build(),
                        second,
                        TaxpayerIncome.builder()
                                .province(Province.ON)
                                .age(66)
                                .lines(T1Income.builder()
                                        .interestAndInvestmentIncome(Money.of("20000.01"))
                                        .build())
                                .build()))
                .build());

        var receiver = household.taxes().get(first);
        // Spouse's Schedule 2 line 7 = $20,000.01; unused age amount = $16,452 + $9,208 - $20,000.01 = $5,659.99.
        assertThat(receiver.federalCredits().transferFromSpouse()).isEqualByComparingTo(Money.of("5659.99"));
    }

    /**
     * s. 118.8 C(b) under s. 120.4(3)'s floor (survey seed 138140): the spouse, 66, has $20,000 interest, $1,000 split
     * income (tax $330.00, the floor), $10,000 tuition carried in and $10,000 of the year's fees. s. 118.61(2)(b): $3,130
     * − ($16,452 + $9,208) × 14% is under the floor, so the carried tuition takes $330 / 14% = $2,357.14. C(a): $3,130 −
     * ($16,452 + $2,357.14) × 14% = $496.72. C(b): the lesser of (i) the year's s. 118.5 amount, $10,000 × 14% = $1,400,
     * and (ii) the tax after the credits through s. 118.61, held at the floor, $330. C = $166.72, so B's age amount
     * transfers $9,208 × 14% − $166.72 = $1,122.40 of credit, $8,017.14 (before, C(b)(i) held to the room the carried
     * tuition had taken: $5,660.00).
     */
    @Test
    void schedule2ReadsTheYearsTuitionAgainstTheSplitIncomeFloor() {
        PersonId first = PersonId.of("p1");
        PersonId second = PersonId.of("p2");
        var household = engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                .year(YEAR)
                .couple(true)
                .inflation(FLAT)
                .incomes(Map.of(
                        first,
                        TaxpayerIncome.builder()
                                .province(Province.ON)
                                .age(66)
                                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                        .supportsSpouse(true)
                                        .build())
                                .lines(T1Income.builder()
                                        .interestAndInvestmentIncome(Money.of(100_000))
                                        .build())
                                .build(),
                        second,
                        TaxpayerIncome.builder()
                                .province(Province.ON)
                                .age(66)
                                .lines(T1Income.builder()
                                        .interestAndInvestmentIncome(Money.of(20_000))
                                        .build())
                                .splitIncome(SplitDividends.NONE.toBuilder()
                                        .other(Money.of(1_000))
                                        .build())
                                .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                                        .carriedForward(Money.of(10_000))
                                        .fees(Money.of(10_000))
                                        .build())
                                .build()))
                .build());

        assertThat(household.taxes().get(second).federalCredits().tuition()).isEqualByComparingTo(Money.of("2357.14"));
        assertThat(household.taxes().get(first).federalCredits().transferFromSpouse())
                .isEqualByComparingTo(Money.of("8017.14"));
    }

    /**
     * s. 118.8 with the transferor's own s. 118(1) claim for the receiver, worked by hand before the engine ran: Sam, 66,
     * has $30,000 interest, $3,000 tuition carried in, $5,000 of the year's fees, all designated, and claims for Alex,
     * 50, infirm, with $25,000 interest. (a) is $16,452 + $2,740 − $25,000, nil; (d) $8,773 − ($25,000 − $20,601) =
     * $4,374, all line 30425. s. 118.61(2)(b)'s "subsections 118(1) to (10)" take it in: $30,000 − ($16,452 + $9,208 +
     * $4,374) leaves no room, so no carried tuition. s. 118.81: A $5,000 × 14% = $700, B nil, so $5,000 transfers. s.
     * 118.8 C(a): ($30,000 − $16,452) × 14% = $1,896.72; C(b)(ii), after all of s. 118, nil. A + B − C = $700 +
     * $9,208 × 14% − $1,896.72 = $92.40, $660 (Schedule 2: $14,208 less line 7's $30,000 less $16,452). Without the
     * 30425 in the rooms, $4,340 of room took the $3,000 carried and C(a) fell to $1,289.12: $3,660.
     */
    @Test
    void schedule2ReadsTheTransferorsOwnSpouseClaimInItsRooms() {
        PersonId alex = PersonId.of("p1");
        PersonId sam = PersonId.of("p2");
        var household = engine.householdReturns(PersonalTaxEngine.HouseholdYear.builder()
                .year(YEAR)
                .couple(true)
                .inflation(FLAT)
                .incomes(Map.of(
                        alex,
                        TaxpayerIncome.builder()
                                .province(Province.ON)
                                .age(50)
                                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                        .infirm(true)
                                        .build())
                                .lines(T1Income.builder()
                                        .interestAndInvestmentIncome(Money.of(25_000))
                                        .build())
                                .build(),
                        sam,
                        TaxpayerIncome.builder()
                                .province(Province.ON)
                                .age(66)
                                .credits(TaxpayerIncome.Credits.NONE.toBuilder()
                                        .supportsSpouse(true)
                                        .build())
                                .elections(TaxpayerIncome.Elections.NONE.toBuilder()
                                        .claimsSpouseAmount(true)
                                        .build())
                                .lines(T1Income.builder()
                                        .interestAndInvestmentIncome(Money.of(30_000))
                                        .build())
                                .tuition(TaxpayerIncome.Tuition.NONE.toBuilder()
                                        .carriedForward(Money.of(3_000))
                                        .fees(Money.of(5_000))
                                        .designated(Money.of(5_000))
                                        .build())
                                .build()))
                .build());

        var samCredits = household.taxes().get(sam).federalCredits();
        assertThat(samCredits.caregiverEligibleDependant()).isEqualByComparingTo(Money.of(4_374));
        assertThat(samCredits.tuition()).isEqualByComparingTo(Money.ZERO);
        assertThat(household.taxes().get(alex).federalCredits().transferFromSpouse())
                .isEqualByComparingTo(Money.of(660));
    }

    private PersonalTax tax(TaxpayerIncome.TaxpayerIncomeBuilder income) {
        return engine.tax(YEAR, income.province(Province.ON).age(40).build(), FLAT);
    }
}
