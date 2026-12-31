package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Corporate net capital losses per loss year at each loss year's own inclusion rate (s. 111(1.1)(a), (3)(b)(ii);
 * T4037 ch. 5), and loss-year validation ({@link CorporateNetCapitalLossYears}).
 */
class CorporateNetCapitalLossesTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");

    private final CorporateTaxCalculator calculator = CorporateTaxTestUtils.calculator();
    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();

    /**
     * Under a 3/4 inclusion rate from 2027, a 2025 loss ($1,000 at 1/2 -> $1,500 at 3/4, $2,000 full) is exhausted
     * before a 2027 loss ($1,500 at 3/4, $2,000 full). Claiming $3,000 full ($2,250 deduction) in 2028 leaves $750 of
     * 2027's balance untouched.
     */
    @Test
    void appliedOldestFirstAtEachLossYearsRateUnderRateChange() {
        var threeQuartersFrom2027 = LawChanges.builder()
                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                        .from(Year.of(2027))
                        .rate(Rate.of("0.75"))
                        .lowerRateUpTo(Money.ZERO)
                        .build())
                .build();
        var request = CorporateTaxRequest.builder()
                .year(Year.of(2028))
                .lawChanges(threeQuartersFrom2027)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .province(Province.ON)
                        .opening(Opening.builder()
                                .netCapitalLosses(Map.of(
                                        LocalDate.parse("2025-12-31"), Money.of(1_000),
                                        LocalDate.parse("2027-12-31"), Money.of(1_500)))
                                .build())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(10_000))
                                .build())
                        .claims(Claims.builder().capitalLosses(Money.of(3_000)).build())
                        .build()))
                .build();

        var tax =
                getRequired(calculator.calculate(normalizer.normalize(request)).corporations(), OPCO);

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of(2_250));
        assertThat(tax.schedule4().capital().opening()).isEqualTo(Money.of(4_000));
        assertThat(tax.schedule4().capital().closing()).isEqualTo(Money.of(1_000));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(LocalDate.parse("2027-12-31"), Money.of(750)));
    }

    /**
     * A subsidiary's net capital losses wound up into the corporation are its own for its years in which their loss
     * years ended (s. 88(1.2)), each at its loss year's rate (s. 111(1.1)(a) C), oldest first beside its own (s.
     * 111(3)(b)(ii)). Worked by hand: years ending June 30, 3/4 from 2027; the subsidiary's $500 of the year ending
     * 2025-06-30 (1/2, the rate in force) and $600 of 2027-06-30 at its loss year's 1/2 (named: 3/4 is in force for 2027),
     * the corporation's own $1,000 of 2026-06-30 at 1/2. At 2028's 3/4: $750, $1,500 and $900, $3,150 carried in; line
     * 205 $2,200 in full. $4,000 claimed in full is $3,000 (line 332): 2025's and 2026's whole, then $750 of 2027's at
     * the year's rate, A = $750 × (1/2)/(3/4) = $500, leaving $100 at 1/2.
     */
    @Test
    void aWoundUpSubsidiarysBalancesAreTakenByTheirYearsAtTheirRates() {
        var request = CorporateTaxRequest.builder()
                .year(Year.of(2028))
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Year.of(2027))
                                .rate(Rate.of("0.75"))
                                .lowerRateUpTo(Money.ZERO)
                                .build())
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .province(Province.ON)
                        .taxYearEnd(LocalDate.parse("2028-06-30"))
                        .opening(Opening.builder()
                                .netCapitalLosses(Map.of(LocalDate.parse("2026-06-30"), Money.of(1_000)))
                                .woundUpSubsidiaries(List.of(Opening.WoundUpSubsidiary.builder()
                                        .taxableIncome(Money.ZERO)
                                        .businessLimit(Money.ZERO)
                                        .netCapitalLosses(Map.of(
                                                LocalDate.parse("2025-06-30"), Money.of(500),
                                                LocalDate.parse("2027-06-30"), Money.of(600)))
                                        .netCapitalLossInclusionRates(
                                                Map.of(LocalDate.parse("2027-06-30"), Rate.of("0.5")))
                                        .build()))
                                .build())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(10_000))
                                .build())
                        .claims(Claims.builder().capitalLosses(Money.of(4_000)).build())
                        .build()))
                .build();

        var tax =
                getRequired(calculator.calculate(normalizer.normalize(request)).corporations(), OPCO);

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of(3_000));
        assertThat(tax.schedule4().capital().transferred()).isEqualTo(Money.of(2_200));
        assertThat(tax.netCapitalLossesClaimed())
                .isEqualTo(Map.of(
                        LocalDate.parse("2025-06-30"), Money.of(500),
                        LocalDate.parse("2026-06-30"), Money.of(1_000),
                        LocalDate.parse("2027-06-30"), Money.of(500)));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(LocalDate.parse("2027-06-30"), Money.of(100)));
        assertThat(tax.netCapitalLossInclusionRates()).isEqualTo(Map.of(LocalDate.parse("2027-06-30"), Rate.of("0.5")));
    }

    /**
     * A subsidiary's balance of a year the corporation has its own of, at another fraction. s. 88(1.2) deems "any net
     * capital loss of the subsidiary" to be "a net capital loss of the parent for its taxation year in which the
     * particular taxation year of the subsidiary ended": the amount itself, not the subsidiary's loss in full netted
     * again. s. 111(1.1)(a)'s C is "the fraction required to be used under section 38 in respect of the taxpayer for the
     * loss year", the corporation's for its year. Worked by hand from the Act: years ending June 30, 3/4 in force from
     * 2027 (a stress case); the corporation's own $300 of the year ending 2027-06-30 at its 1/2 (named), the
     * subsidiary's $600 deemed of the same year, at 3/4 in its own. One net capital loss of $900 for that year at 1/2;
     * line 200 $600 and line 205 $600 / (1/2) = $1,200 in full. 2028's B is 3/4: $900 × (3/4)/(1/2) = $1,350 carried
     * in. $1,500 claimed in full is $1,125 (line 332, under the $7,500 of taxable gains): A = $1,125 × (1/2)/(3/4) =
     * $750, the corporation's $300 and $450 of the subsidiary's, $150 left at 1/2. Netting the subsidiary's again at
     * 1/2 made it $400, $1,050 carried in, all of it deducted.
     */
    @Test
    void aSubsidiarysBalanceOfTheCorporationsOwnYearKeepsItsAmountAtTheCorporationsFraction() {
        LocalDate year = LocalDate.parse("2027-06-30");
        var request = CorporateTaxRequest.builder()
                .year(Year.of(2028))
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Year.of(2027))
                                .rate(Rate.of("0.75"))
                                .lowerRateUpTo(Money.ZERO)
                                .build())
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .province(Province.ON)
                        .taxYearEnd(LocalDate.parse("2028-06-30"))
                        .opening(Opening.builder()
                                .netCapitalLosses(Map.of(year, Money.of(300)))
                                .netCapitalLossInclusionRates(Map.of(year, Rate.of("0.5")))
                                .woundUpSubsidiaries(List.of(Opening.WoundUpSubsidiary.builder()
                                        .taxableIncome(Money.ZERO)
                                        .businessLimit(Money.ZERO)
                                        .netCapitalLosses(Map.of(year, Money.of(600)))
                                        .build()))
                                .build())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(10_000))
                                .build())
                        .claims(Claims.builder().capitalLosses(Money.of(1_500)).build())
                        .build()))
                .build();

        var tax =
                getRequired(calculator.calculate(normalizer.normalize(request)).corporations(), OPCO);

        assertThat(tax.schedule4().capital().opening()).isEqualTo(Money.of(600));
        assertThat(tax.schedule4().capital().transferred()).isEqualTo(Money.of(1_200));
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of(1_125));
        assertThat(tax.netCapitalLossesClaimed()).isEqualTo(Map.of(year, Money.of(750)));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(year, Money.of(150)));
        assertThat(tax.netCapitalLossInclusionRates()).isEqualTo(Map.of(year, Rate.of("0.5")));
    }

    /**
     * A calendar-year subsidiary outside the request wound up into a corporation whose years end June 30, 3/4 in force
     * from 2027 (a stress case): its capital loss of $30,000 in full of its year ending 2026-12-31 is its net capital
     * loss at its own fraction for that year, 1/2: $15,000 (s. 88(1.2): "any net capital loss of the subsidiary"),
     * whether its row names the 1/2 or leaves it to the year's. The winding-up commenced 2027-02-01, before the
     * corporation's year (2027-07-01 to 2028-06-30) began, so the loss is the corporation's for its year ending
     * 2027-06-30, in which the subsidiary's ended, and deductible in this one. s. 111(1.1)(a)'s C is "the fraction
     * required to be used under section 38 in respect of the taxpayer for the loss year": the corporation's for its year
     * ending 2027-06-30, 3/4 (in force for 2027, nothing named), never the subsidiary's 1/2. B is 2028's 3/4: $15,000 ×
     * (3/4)/(3/4) = $15,000 carried in; line 205 $15,000 / (3/4) = $20,000 in full. Its $40,000 of gains give $30,000
     * of taxable gains; $40,000 claimed in full is $30,000, so line 332 is the $15,000. Worked by hand from the Act
     * before the engine ran. The engine before netted the row at the corporation's 3/4 ($22,500 carried in, line 205
     * $30,000) and, where the row named the 1/2, took that as C ($15,000 × (3/4)/(1/2) = $22,500).
     */
    @Test
    void aSubsidiarysLossIsNettedAtItsOwnRateAndDeductedAtTheCorporationsFraction() {
        for (Rate named : new Rate[] {null, Rate.of("0.5")}) {
            var loss = WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear.builder()
                    .lossYearEnd(LocalDate.parse("2026-12-31"))
                    .amount(Money.of(30_000))
                    .inclusionRate(named)
                    .build();
            var request = CorporateTaxRequest.builder()
                    .year(Year.of(2028))
                    .lawChanges(LawChanges.builder()
                            .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                    .from(Year.of(2027))
                                    .rate(Rate.of("0.75"))
                                    .lowerRateUpTo(Money.ZERO)
                                    .build())
                            .build())
                    .corporations(List.of(CorporateTaxYear.builder()
                            .id(OPCO)
                            .province(Province.ON)
                            .taxYearEnd(LocalDate.parse("2028-06-30"))
                            .subsidiaryDistributions(List.of(SubsidiaryPropertyDistributed.builder()
                                    .corporationId(CorporationId.of("subco"))
                                    .distributionDate(LocalDate.parse("2027-09-01"))
                                    .windingUpCommenced(LocalDate.parse("2027-02-01"))
                                    .transferred(TransferredFromSubsidiary.builder()
                                            .capitalLosses(List.of(loss))
                                            .build())
                                    .build()))
                            .investmentIncome(CorporateInvestmentIncome.builder()
                                    .capitalGains(Money.of(40_000))
                                    .build())
                            .claims(Claims.builder()
                                    .capitalLosses(Money.of(40_000))
                                    .build())
                            .build()))
                    .build();

            var tax = getRequired(
                    calculator.calculate(normalizer.normalize(request)).corporations(), OPCO);

            assertThat(tax.schedule4().capital().transferred()).isEqualTo(Money.of(20_000));
            assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of(15_000));
            assertThat(tax.netCapitalLossesClaimed())
                    .isEqualTo(Map.of(LocalDate.parse("2027-06-30"), Money.of(15_000)));
            assertThat(tax.netCapitalLosses()).isEmpty();
        }
    }

    /**
     * s. 111(1.1)(a) deducts the total of A × B/C, and no provision rounds a part of it: only line 332 is written, in
     * dollars. 2028's rate B is 1/2; 2025's balance $5,246.81 is at 1/2, 2027's $22.03 at a stress case's 3/4. At the
     * year's rate they give $5,246.81 + $22.03 × (1/2)/(3/4) = $5,246.81 + $14.6867 = $5,261.4967, so line 332 is
     * $5,261 (rounding 2027's part to $14.69 first gave $5,261.50 and $5,262). Taken oldest first: 2025's whole, then
     * $14.19 of 2027's at the year's rate, A = $14.19 × (3/4)/(1/2) = $21.285, $21.29 at the cent, leaving $0.74.
     */
    @Test
    void eachBalancesPartAtTheYearsRateIsUnrounded() {
        var request = CorporateTaxRequest.builder()
                .year(Year.of(2028))
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .province(Province.ON)
                        .opening(Opening.builder()
                                .netCapitalLosses(Map.of(
                                        LocalDate.parse("2025-12-31"), Money.of("5246.81"),
                                        LocalDate.parse("2027-12-31"), Money.of("22.03")))
                                .netCapitalLossInclusionRates(Map.of(LocalDate.parse("2027-12-31"), Rate.of("0.75")))
                                .build())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(20_000))
                                .build())
                        .claims(Claims.builder().capitalLosses(Money.of(20_000)).build())
                        .build()))
                .build();

        var tax =
                getRequired(calculator.calculate(normalizer.normalize(request)).corporations(), OPCO);

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of(5_261));
        assertThat(tax.netCapitalLossesClaimed())
                .isEqualTo(Map.of(
                        LocalDate.parse("2025-12-31"), Money.of("5246.81"),
                        LocalDate.parse("2027-12-31"), Money.of("21.29")));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(LocalDate.parse("2027-12-31"), Money.of("0.74")));
    }

    /**
     * s. 111(8): a net capital loss is a taxation year's own. The corporation's taxation year runs 2028-01-10 to
     * 2028-12-31, after a year that ended 2028-01-09 with $26,025 of net capital loss at 1/2; this year's capital loss
     * of $10,000 is $5,000 at 1/2, with no gain to deduct either from. Each is carried under its own last day: $26,025
     * under 2028-01-09 and $5,000 under 2028-12-31 (not $31,025 under 2028-12-31, as when the two were merged).
     */
    @Test
    void eachTaxationYearEndingInTheCalendarYearKeepsItsOwnBalance() {
        var request = CorporateTaxRequest.builder()
                .year(Year.of(2028))
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .province(Province.ON)
                        .taxYearStart(LocalDate.parse("2028-01-10"))
                        .opening(Opening.builder()
                                .netCapitalLosses(Map.of(LocalDate.parse("2028-01-09"), Money.of(26_025)))
                                .precedingCalendarYear(
                                        Opening.PrecedingCalendarYear.builder().build())
                                .build())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(-10_000))
                                .build())
                        .build()))
                .build();

        var tax =
                getRequired(calculator.calculate(normalizer.normalize(request)).corporations(), OPCO);

        assertThat(tax.netCapitalLosses())
                .isEqualTo(Map.of(
                        LocalDate.parse("2028-01-09"), Money.of(26_025),
                        LocalDate.parse("2028-12-31"), Money.of(5_000)));
    }

    @Test
    void refusesInapplicableLossYears() {
        var request = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .province(Province.ON)
                        .opening(Opening.builder()
                                .netCapitalLosses(Map.of(LocalDate.parse("1995-12-31"), Money.of(1_000)))
                                .build())
                        .build()))
                .build();

        assertThatThrownBy(() -> normalizer.normalize(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("corporations[0].opening.netCapitalLosses");
    }

    /**
     * Whole-dollar rounding of Schedule 4 lines 205 ($1.50 -> $2), 225 ($1.00 deduction at 1/2 -> $2) and 951 ($0.50 ->
     * $1) can leave amount 2G less line 951 at -$1; line 280 floors at nil rather than carrying a negative closing balance.
     */
    @Test
    void schedule4Line280FloorsAtNilWhenWholeDollarRoundingLeavesNegative() {
        var request = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .province(Province.ON)
                        .opening(Opening.builder()
                                .woundUpSubsidiaries(List.of(Opening.WoundUpSubsidiary.builder()
                                        .taxableIncome(Money.ZERO)
                                        .businessLimit(Money.ZERO)
                                        .windingUpCommenced(LocalDate.parse("2024-05-10"))
                                        .netCapitalLosses(Map.of(
                                                LocalDate.parse("2025-12-31"), Money.of("0.50"),
                                                LocalDate.parse("2026-12-31"), Money.of("0.25")))
                                        .build()))
                                .build())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .capitalGains(Money.of(100))
                                .build())
                        .claims(Claims.builder()
                                .capitalLosses(Money.of(100))
                                .carryBack(CarryBack.builder()
                                        .capitalLossToFirstYear(Money.of(100))
                                        .build())
                                .build())
                        .build()))
                .build();

        var tax =
                getRequired(calculator.calculate(normalizer.normalize(request)).corporations(), OPCO);

        assertThat(tax.schedule4().capital().transferred()).isEqualTo(Money.of(2));
        assertThat(tax.schedule4().capital().applied()).isEqualTo(Money.of(2));
        assertThat(tax.schedule4().capital().beforeCarryBack()).isEqualTo(Money.ZERO);
        assertThat(tax.schedule4().capital().carryBackToFirstYear()).isEqualTo(Money.DOLLAR);
        assertThat(tax.schedule4().capital().closing()).isEqualTo(Money.ZERO);
        assertThat(tax.netCapitalLosses()).isEmpty();
    }
}
