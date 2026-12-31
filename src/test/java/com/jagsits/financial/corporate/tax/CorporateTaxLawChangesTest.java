package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.testing.FormPrecision;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A stress case's inclusion rate (LawChanges), which no request read from JSON carries: the lines stay at their
 * precision where the rate doesn't divide them evenly.
 */
class CorporateTaxLawChangesTest implements WithAssertions {

    private final CorporateTaxCalculator calculator = CorporateTaxTestUtils.calculator();
    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();

    /**
     * At 75%, a $10 gain is $7.50 taxable, line 332 $8 of the $500 carried at the law's half ($750 at the year's rate);
     * line 225 is the $8 in full, $10.67, written $11, and line 280 the $1,000 in full less it, $989.
     */
    @Test
    void schedule4LinesInWholeDollarsAtAnotherInclusionRate() {
        var request = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "corporations": [
                            {
                              "id": "holdco",
                              "name": "HoldCo",
                              "investmentIncome": {"capitalGains": 10},
                              "opening": {"netCapitalLosses": {"2024-12-31": 500}}
                            }
                          ]
                        }
                        """, CorporateTaxRequest.class).toBuilder()
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Year.of(2026))
                                .rate(Rate.of("0.75"))
                                .lowerRateUpTo(Money.ZERO)
                                .build())
                        .build())
                .build();
        var response = calculator.calculate(normalizer.normalize(request));
        var capital = response.corporations()
                .get(CorporationId.of("holdco"))
                .schedule4()
                .capital();

        assertThat(capital.applied()).isEqualTo(Money.of(11));
        assertThat(capital.closing()).isEqualTo(Money.of(989));
        assertThat(FormPrecision.offPrecision(response)).isEmpty();
    }

    /**
     * Under a higher general capital gains inclusion rate (75%), qualifying gifted securities (ITA s. 38(a.1)) remain
     * at a 0% inclusion rate (line 895 = $200, taxable capital gain on the gift = $0) and still add 100% ($200) to the
     * CDA alongside the 25% non-taxable share ($25) of a $100 ordinary capital gain.
     */
    @Test
    void giftedSecuritiesRemainZeroIncludedAndFullCdaAtAnotherInclusionRate() {
        var request = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "corporations": [
                            {
                              "id": "holdco",
                              "name": "HoldCo",
                              "investmentIncome": {
                                "capitalGains": 100,
                                "giftedSecuritiesCapitalGains": 200
                              }
                            }
                          ]
                        }
                        """, CorporateTaxRequest.class).toBuilder()
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Year.of(2026))
                                .rate(Rate.of("0.75"))
                                .lowerRateUpTo(Money.ZERO)
                                .build())
                        .build())
                .build();
        var response = calculator.calculate(normalizer.normalize(request));
        var tax = response.corporations().get(CorporationId.of("holdco"));

        assertThat(tax.schedule6().otherProperties()).isEqualTo(Money.of(300));
        assertThat(tax.schedule6().capitalGainsOrLosses()).isEqualTo(Money.of(300));
        assertThat(tax.schedule6().giftedSecuritiesCapitalGains()).isEqualTo(Money.of(200));
        assertThat(tax.schedule6().taxableCapitalGains()).isEqualTo(Money.of(75));
        assertThat(tax.aggregateInvestmentIncome()).isEqualTo(Money.of(75));
        assertThat(tax.cdaNetGains()).isEqualTo(Money.of(225));
        assertThat(FormPrecision.offPrecision(response)).isEmpty();
    }

    @Test
    void fiscalYearStraddlingInclusionChangeRatesEachDispositionByDate() throws Exception {
        var request = Json.mapper().readValue("""
                        {
                          "year": 2027,
                          "corporations": [
                            {
                              "id": "holdco",
                              "name": "HoldCo",
                              "taxYearStart": "2026-07-01",
                              "taxYearEnd": "2027-06-30",
                              "investmentIncome": {
                                "capitalGains": 300
                              },
                              "capitalDividendAccountDays": [
                                {
                                  "date": "2026-10-15",
                                  "capitalGains": 100
                                },
                                {
                                  "date": "2027-03-15",
                                  "capitalGains": 200
                                }
                              ]
                            }
                          ]
                        }
                        """, CorporateTaxRequest.class).toBuilder()
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Year.of(2027))
                                .rate(Rate.of("0.75"))
                                .lowerRateUpTo(Money.ZERO)
                                .build())
                        .build())
                .build();
        var response = calculator.calculate(normalizer.normalize(request));
        var tax = response.corporations().get(CorporationId.of("holdco"));

        // $100 in 2026 at 50% ($50 taxable, $50 CDA) + $200 in 2027 at 75% ($150 taxable, $50 CDA) = $200 taxable, $100
        // CDA; Schedule 7's adjusted gains (line 745's) the same.
        assertThat(tax.schedule6().taxableCapitalGains()).isEqualTo(Money.of(200));
        assertThat(tax.cdaNetGains()).isEqualTo(Money.of(100));
        assertThat(tax.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(200));
        assertThat(FormPrecision.offPrecision(response)).isEmpty();
    }

    /**
     * A capital gains dividend has no day of its own (s. 131(1)(b)): taken at the year end, after the change. $100
     * realized October 15 at 50% and box 18's $100 at 75%: $125 taxable, line 745's gains the same.
     */
    @Test
    void capitalGainsDividendInAStraddledYearAtTheYearEndsRate() {
        var tax = straddled("""
                "investmentIncome": {"capitalGains": 100},
                "t5Slips": [{"payerId": "fund", "capitalGainsDividends": 100}],
                "capitalDividendAccountDays": [{"date": "2026-10-15", "capitalGains": 100}]
                """);

        assertThat(tax.schedule6().capitalGainsDividends()).isEqualTo(Money.of(100));
        assertThat(tax.schedule6().taxableCapitalGains()).isEqualTo(Money.of(125));
        assertThat(tax.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(125));
    }

    /**
     * A $100 loss realized before the change offsets the $300 gain after it first: the net $200 at the gain's rate,
     * 75%, $150, in Schedule 6's R and line 745's gains alike.
     */
    @Test
    void lossBeforeTheChangeOffsetsTheGainAfterItAtTheGainsRate() {
        var tax = straddled("""
                "investmentIncome": {"capitalGains": 200},
                "capitalDividendAccountDays": [
                  {"date": "2026-10-15", "capitalGains": -100},
                  {"date": "2027-03-15", "capitalGains": 300}
                ]
                """);

        assertThat(tax.schedule6().taxableCapitalGains()).isEqualTo(Money.of(150));
        assertThat(tax.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(150));
    }

    /**
     * A $300 net loss, $400 of it realized before the change: the allowable capital loss at the loss's rate, the
     * law's half, $150.
     */
    @Test
    void netLossInAStraddledYearAtTheLossesRate() {
        var tax = straddled("""
                "investmentIncome": {"capitalGains": -300},
                "capitalDividendAccountDays": [
                  {"date": "2026-10-15", "capitalGains": -400},
                  {"date": "2027-03-15", "capitalGains": 100}
                ]
                """);

        assertThat(tax.schedule6().totalCapitalLosses()).isEqualTo(Money.of(300));
        assertThat(tax.schedule6().taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(tax.schedule7().allowableCapitalLosses()).isEqualTo(Money.of(150));
        assertThat(tax.schedule7().adjustedAllowableCapitalLosses()).isEqualTo(Money.of(150));
    }

    /**
     * An active asset's $100 gain realized October 15, before the change, and a passive $100 March 15 after it: R rates
     * them by day, $50 and $75, $125; line 745 leaves out the active asset's, taken as realized first, so the passive
     * $100 is the change's, $75.
     */
    @Test
    void activeAssetGainsTakenAsRealizedFirstInLine745() {
        var tax = straddled("""
                "investmentIncome": {"capitalGains": 200, "activeAssetCapitalGains": 100},
                "capitalDividendAccountDays": [
                  {"date": "2026-10-15", "capitalGains": 100},
                  {"date": "2027-03-15", "capitalGains": 100}
                ]
                """);

        assertThat(tax.schedule6().taxableCapitalGains()).isEqualTo(Money.of(125));
        assertThat(tax.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(75));
    }

    /**
     * $100 realized before the change at 50% and $200 after it at 75%: R is $200 on a $300 gain, so the year's rate is
     * two-thirds, blended, and Schedule 7's line 745 stays as each gain's day rates it ($200).
     */
    @Test
    void straddledYearsRateIsBlendedFromItsNetGain() {
        var tax = straddled("""
                "investmentIncome": {"capitalGains": 300},
                "capitalDividendAccountDays": [
                  {"date": "2026-10-15", "capitalGains": 100},
                  {"date": "2027-03-15", "capitalGains": 200}
                ]
                """);

        assertThat(tax.schedule6().taxableCapitalGains()).isEqualTo(Money.of(200));
        assertThat(tax.capitalGainsInclusionRate()).isEqualTo(Rate.of(Ratio.of(2, 3)));
        assertThat(tax.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(200));
    }

    /**
     * A $300 net loss, $100 of it before the change at 50% and $200 after at 75%: an allowable loss of $50 + $150 =
     * $200, the year's rate $200 / $300 = two-thirds, its own net capital loss $300 × 2/3 = $200, carried forward at
     * two-thirds, named beside the balance for next year's opening.
     */
    @Test
    void straddledYearsNetLossCarriedForwardAtItsBlendedRate() {
        var tax = straddled("""
                "investmentIncome": {"capitalGains": -300},
                "capitalDividendAccountDays": [
                  {"date": "2026-10-15", "capitalGains": -100},
                  {"date": "2027-03-15", "capitalGains": -200}
                ]
                """);

        assertThat(tax.schedule6().totalCapitalLosses()).isEqualTo(Money.of(300));
        assertThat(tax.capitalGainsInclusionRate()).isEqualTo(Rate.of(Ratio.of(2, 3)));
        assertThat(tax.netCapitalLoss()).isEqualTo(Money.of(200));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(LocalDate.parse("2027-06-30"), Money.of(200)));
        assertThat(tax.nextOpening().getNetCapitalLossInclusionRates())
                .isEqualTo(Map.of(LocalDate.parse("2027-06-30"), Rate.of(Ratio.of(2, 3))));
    }

    /**
     * That $200 claimed in the next year, July 2027 to June 2028, all at 75%, against $400 of gains ($300 taxable):
     * A × B/C = $200 × 0.75 / (2/3) = $225 deducted (line 332), the $300 lost in full (line 225); at the year's own
     * rate as C, as a loss year named nowhere reads, it would be $200.
     */
    @Test
    void blendedLossYearsBalanceConvertedAtItsOwnRateNextYear() {
        var tax = filed(
                2028, "2027-07-01", "2028-06-30", """
                "investmentIncome": {"capitalGains": 400},
                "opening": {"netCapitalLosses": {"2027-06-30": 200}}
                """, Map.of(LocalDate.parse("2027-06-30"), Rate.of(Ratio.of(2, 3))));

        assertThat(tax.schedule6().taxableCapitalGains()).isEqualTo(Money.of(300));
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of(225));
        assertThat(tax.schedule4().capital().applied()).isEqualTo(Money.of(300));
    }

    /**
     * s. 111(1.1)(a)'s A, worked by hand: a loss year at two-thirds with $30,000 left, claimed in a year at 75% with
     * $20,000 of gains ($15,000 taxable). The whole balance would deduct $30,000 × 0.75 / (2/3) = $33,750, so line 332
     * is the $15,000 of taxable gains; the loss year's balance gives up A = $15,000 × (2/3) / 0.75 = $13,333.33, leaving
     * $16,666.67 at its own rate; line 225, the loss in full, is $15,000 / 0.75 = $20,000 (A ÷ C).
     */
    @Test
    void whatALossYearsBalanceGivesUpIsAtItsOwnRate() {
        LocalDate lossYear = LocalDate.parse("2027-06-30");
        var tax = filed(2028, "2027-07-01", "2028-06-30", """
                "investmentIncome": {"capitalGains": 20000},
                "opening": {"netCapitalLosses": {"2027-06-30": 30000}}
                """, Map.of(lossYear, Rate.of(Ratio.of(2, 3))));

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of(15000));
        assertThat(tax.netCapitalLossesClaimed()).isEqualTo(Map.of(lossYear, Money.of("13333.33")));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(lossYear, Money.of("16666.67")));
        assertThat(tax.schedule4().capital().applied()).isEqualTo(Money.of(20000));
    }

    /**
     * A 2025 loss of $100 at the law's half claimed in the straddled year whose rate is two-thirds (the first test's):
     * A × B/C = $100 × (2/3) / (1/2) = $133.33, line 332 $133; at the year end's 75% it would be $150.
     */
    @Test
    void lossFromBeforeTheChangeAppliedAtTheStraddledYearsBlendedRate() {
        var tax = straddled("""
                "investmentIncome": {"capitalGains": 300},
                "capitalDividendAccountDays": [
                  {"date": "2026-10-15", "capitalGains": 100},
                  {"date": "2027-03-15", "capitalGains": 200}
                ],
                "opening": {"netCapitalLosses": {"2025-06-30": 100}}
                """);

        assertThat(tax.capitalGainsInclusionRate()).isEqualTo(Rate.of(Ratio.of(2, 3)));
        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of(133));
    }

    /**
     * The change on the year's first day (a calendar year from January 1, 2027) falls inside no year: one rate, 75%, a
     * $300 loss's $225 carried with no rate named, as before the blended rate.
     */
    @Test
    void changeOnTheYearsFirstDayLeavesTheRateUnblended() {
        var tax = filed(2027, "2027-01-01", "2027-12-31", """
                "investmentIncome": {"capitalGains": -300},
                "capitalDividendAccountDays": [{"date": "2027-03-15", "capitalGains": -300}]
                """, Map.of());

        assertThat(tax.capitalGainsInclusionRate()).isEqualTo(Rate.of("0.75"));
        assertThat(tax.netCapitalLoss()).isEqualTo(Money.of(225));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(LocalDate.parse("2027-12-31"), Money.of(225)));
        assertThat(tax.netCapitalLossInclusionRates()).isEmpty();
    }

    /**
     * The straddled year's $300 net loss (two-thirds, $200 net) carried back in full (line 951) to the June 30, 2026
     * year before the change, which had $1,000 of gains ($500 taxable at the law's half). A is $300 × 2/3 = $200, C the
     * loss year's two-thirds as filed, so the deduction is A × B/C = $200 × (1/2)/(2/3) = $150, the $300 at the earlier
     * year's half (s. 111(1.1)(a)); at the law's rate as A and the calendar year's 75% as C it was $100. Taxable income
     * $500 to $350: Part I 38% $190 to $133, the abatement $50 to $35, the refundable 10 2/3% $53.33 to $37.33 (lines
     * $53 and $37), Ontario's 11.5% $57.50 to $40.25 (lines $58 and $40): $251 to $175, $76 less. Non-eligible RDTOH
     * 30 2/3% of $500 to $350, $153.33 to $107.33 (lines $153 and $107): $46 less.
     */
    @Test
    void straddledYearsNetLossCarriedBackToAYearBeforeTheChangeAtItsBlendedRate() {
        var response = carriedBack(true, "2026-07-01", "2027-06-30", """
                "investmentIncome": {"capitalGains": -300},
                "capitalDividendAccountDays": [
                  {"date": "2026-10-15", "capitalGains": -100},
                  {"date": "2027-03-15", "capitalGains": -200}
                ],
                "claims": {"carryBack": {"capitalLossToFirstYear": 300}}
                """, "2025-07-01", "2026-06-30");

        var lossYear = response.corporations().get(CorporationId.of("holdco"));
        assertThat(lossYear.capitalGainsInclusionRate()).isEqualTo(Rate.of(Ratio.of(2, 3)));
        assertThat(lossYear.schedule4().capital().carryBackToFirstYear()).isEqualTo(Money.of(300));
        var reassessed = reassessed(response);
        assertThat(reassessed.netTax()).isEqualTo(Money.of(-76));
        assertThat(reassessed.nonEligibleRdtoh()).isEqualTo(Money.of(-46));
    }

    /**
     * A calendar 2027 loss, after the change, $400 at 75% ($300 net), carried back in full to 2026, before it, which
     * had $1,000 of gains ($500 taxable). A is $400 × 75% = $300 at the loss year's rate, C 75%: A × B/C = $300 ×
     * (1/2)/(3/4) = $200, the $400 at 2026's half; at the law's half as A it was $200 × (2/3) = $133. Taxable income
     * $500 to $300: Part I $190 to $114, the abatement $50 to $30, the refundable $53 to $32, Ontario $58 to $35 (11.5%
     * of $300, $34.50, half up): $251 to $151, $100 less. Non-eligible RDTOH $153 to $92: $61 less.
     */
    @Test
    void lossOfAYearAfterTheChangeCarriedBackToAYearBeforeItAtItsYearsRate() {
        var response = carriedBack(true, "2027-01-01", "2027-12-31", """
                "investmentIncome": {"capitalGains": -400},
                "claims": {"carryBack": {"capitalLossToFirstYear": 400}}
                """, "2026-01-01", "2026-12-31");

        var lossYear = response.corporations().get(CorporationId.of("holdco"));
        assertThat(lossYear.capitalGainsInclusionRate()).isEqualTo(Rate.of("0.75"));
        assertThat(lossYear.netCapitalLoss()).isEqualTo(Money.of(300));
        var reassessed = reassessed(response);
        assertThat(reassessed.netTax()).isEqualTo(Money.of(-100));
        assertThat(reassessed.nonEligibleRdtoh()).isEqualTo(Money.of(-61));
    }

    /**
     * With no change, the same $400 loss of 2027 at the law's half ($200 net) carried back to 2026: A × B/C = $200, as
     * before the loss year's rate was carried (each the law's), so the same $100 less tax and $61 less RDTOH.
     */
    @Test
    void lossCarriedBackWithNoChangeAsBefore() {
        var response = carriedBack(false, "2027-01-01", "2027-12-31", """
                "investmentIncome": {"capitalGains": -400},
                "claims": {"carryBack": {"capitalLossToFirstYear": 400}}
                """, "2026-01-01", "2026-12-31");

        var lossYear = response.corporations().get(CorporationId.of("holdco"));
        assertThat(lossYear.netCapitalLoss()).isEqualTo(Money.of(200));
        var reassessed = reassessed(response);
        assertThat(reassessed.netTax()).isEqualTo(Money.of(-100));
        assertThat(reassessed.nonEligibleRdtoh()).isEqualTo(Money.of(-61));
    }

    /**
     * The straddled year's $300 loss at its blended two-thirds carried back to a year before the change whose return
     * claims its capital losses (claims.capitalLosses, nil): the claim grows by the loss in full, A over the loss year's
     * named C, $200 ÷ 2/3 = $300 (s. 111(1.1)(a)), so line 225 is $300 and the deduction at the year's half $150: the
     * same $76 less tax and $46 less RDTOH as with no claim given.
     */
    @Test
    void straddledYearsLossCarriedBackToAnExplicitClaimInFullAtItsNamedRate() {
        var response = carriedBack(true, "2026-07-01", "2027-06-30", """
                "investmentIncome": {"capitalGains": -300},
                "capitalDividendAccountDays": [
                  {"date": "2026-10-15", "capitalGains": -100},
                  {"date": "2027-03-15", "capitalGains": -200}
                ],
                "claims": {"carryBack": {"capitalLossToFirstYear": 300}}
                """, "2025-07-01", "2026-06-30", EXPLICIT_CLAIM);

        var reassessed = reassessed(response);
        assertThat(reassessed.netTax()).isEqualTo(Money.of(-76));
        assertThat(reassessed.nonEligibleRdtoh()).isEqualTo(Money.of(-46));
    }

    /**
     * Calendar 2027's $400 loss at 75% ($300 net), no rate named (the year's is the one by it), carried back to 2026
     * whose return claims its capital losses (nil): the claim grows by A over the loss year's 75%, $300 ÷ 3/4 = $400,
     * the deduction at 2026's half $200: the same $100 less tax and $61 less RDTOH as with no claim given. C is the
     * loss year's rate, never the earlier year's (half: $600, a $300 deduction past the $200 the loss is worth there).
     */
    @Test
    void lossCarriedBackToAnExplicitClaimInFullAtTheLossYearsRate() {
        var response = carriedBack(true, "2027-01-01", "2027-12-31", """
                "investmentIncome": {"capitalGains": -400},
                "claims": {"carryBack": {"capitalLossToFirstYear": 400}}
                """, "2026-01-01", "2026-12-31", EXPLICIT_CLAIM);

        var reassessed = reassessed(response);
        assertThat(reassessed.netTax()).isEqualTo(Money.of(-100));
        assertThat(reassessed.nonEligibleRdtoh()).isEqualTo(Money.of(-61));
    }

    /** The preceding year's own capital loss claim given (nil), so the carry-back grows it. */
    private static final String EXPLICIT_CLAIM = """
            ,
            "claims": {"capitalLosses": 0}""";

    private CorporateTaxResponse carriedBack(
            boolean change, String start, String end, String fields, String earlierStart, String earlierEnd) {
        return carriedBack(change, start, end, fields, earlierStart, earlierEnd, "");
    }

    /**
     * HoldCo's loss year from {@code start} to {@code end} with {@code fields}, the year before it ({@code earlierStart}
     * to {@code earlierEnd}) given with $1,000 of capital gains; with a {@code change}, the change at 75% from January
     * 1, 2027; {@code earlierFields} added to the year before's.
     */
    private CorporateTaxResponse carriedBack(
            boolean change,
            String start,
            String end,
            String fields,
            String earlierStart,
            String earlierEnd,
            String earlierFields) {
        int year = Integer.parseInt(end.substring(0, 4));
        var read = Json.mapper()
                .readValue(
                        """
                        {
                          "year": %s,
                          "corporations": [
                            {
                              "id": "holdco",
                              "name": "HoldCo",
                              "taxYearStart": "%s",
                              "taxYearEnd": "%s",
                              %s
                            }
                          ],
                          "precedingYears": [
                            {
                              "year": %s,
                              "corporations": [
                                {
                                  "id": "holdco",
                                  "name": "HoldCo",
                                  "taxYearStart": "%s",
                                  "taxYearEnd": "%s",
                                  "investmentIncome": {"capitalGains": 1000}%s
                                }
                              ]
                            }
                          ]
                        }
                        """.formatted(year, start, end, fields, year - 1, earlierStart, earlierEnd, earlierFields),
                        CorporateTaxRequest.class);
        var request = !change
                ? read
                : read.toBuilder()
                        .lawChanges(LawChanges.builder()
                                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                        .from(Year.of(2027))
                                        .rate(Rate.of("0.75"))
                                        .lowerRateUpTo(Money.ZERO)
                                        .build())
                                .build())
                        .build();
        return calculator.calculate(normalizer.normalize(request));
    }

    /** HoldCo's change on the one preceding year reassessed. */
    private ReassessmentChange reassessed(CorporateTaxResponse response) {
        assertThat(response.precedingYears()).hasSize(1);
        return response.precedingYears().getFirst().corporations().get(CorporationId.of("holdco"));
    }

    /** A June 30 corporation's year ending in 2027, the change at 75% from January 1, 2027, with {@code fields}. */
    private CorporateTax straddled(String fields) {
        return filed(2027, "2026-07-01", "2027-06-30", fields, Map.of());
    }

    /**
     * HoldCo's year from {@code start} to {@code end} with {@code fields}, the change at 75% from January 1, 2027, its
     * opening naming {@code lossYearRates} (the projection's carry, never in JSON).
     */
    private CorporateTax filed(int year, String start, String end, String fields, Map<LocalDate, Rate> lossYearRates) {
        var read = Json.mapper().readValue("""
                        {
                          "year": %s,
                          "corporations": [
                            {
                              "id": "holdco",
                              "name": "HoldCo",
                              "taxYearStart": "%s",
                              "taxYearEnd": "%s",
                              %s
                            }
                          ]
                        }
                        """.formatted(year, start, end, fields), CorporateTaxRequest.class);
        var corporation = read.getCorporations().getFirst();
        var given = lossYearRates.isEmpty()
                ? read
                : read.withCorporations(List.of(corporation.withOpening(
                        corporation.getOpening().withNetCapitalLossInclusionRates(lossYearRates))));
        var request = given.toBuilder()
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Year.of(2027))
                                .rate(Rate.of("0.75"))
                                .lowerRateUpTo(Money.ZERO)
                                .build())
                        .build())
                .build();
        var response = calculator.calculate(normalizer.normalize(request));
        assertThat(FormPrecision.offPrecision(response)).isEmpty();
        return response.corporations().get(CorporationId.of("holdco"));
    }
}
