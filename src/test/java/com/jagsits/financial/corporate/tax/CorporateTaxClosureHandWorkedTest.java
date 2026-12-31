package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Hand-worked verification checks for Stage 2D.2a corporate tax closure: quarterly small-CCPC instalments with a
 * dividend refund in a short year whose last period is under three months (s. 157(1.1), (3.1); TA 2007 s. 116), a
 * 53-week (371-day) year and refusal of a 372-day span (s. 249.1(1)(a)), a business-limit assignment past an
 * associated member's LEAST_TAX share (s. 125(3.2)), two subsidiaries with different winding-up commencements and line
 * 135 plus carry-back (s. 88(1.1)), a deemed non-capital loss reaching its 21st year (s. 111(1)(a)), Part IV
 * carry-backs from deemed and s. 88(1.1)(f)-elected losses (s. 186(1)(d)), Ontario's business limit floor at nil (TA
 * 2007 s. 31(1), (5.6)), and a connected payer's carry-back shifting a holder's preceding-year GRIP into the loss year
 * (s. 89(1), s. 248(1), s. 161(7)(a)).
 */
class CorporateTaxClosureHandWorkedTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");

    private static CorporateTaxCalculator calculator() {
        return SpecificationContextEngine.context().getBean(CorporateTaxCalculator.class);
    }

    private static CorporateTaxNormalizer normalizer() {
        return SpecificationContextEngine.context().getBean(CorporateTaxNormalizer.class);
    }

    private static CorporateTaxRequest read(String json) {
        return normalizer().normalize(Json.mapper().readValue(json, CorporateTaxRequest.class));
    }

    /**
     * Small CCPC in a short year (2026-01-01 to 2026-07-31, 212 days: two full 3-month quarters ending 2026-03-31 and
     * 2026-06-30, plus a 31-day final period ending 2026-07-31): eligible for quarterly instalments (s. 157(1.2)),
     * paying under s. 157(1.1)(a) (current year) with a dividend refund (s. 157(3.1)):
     *
     * <p>Active business income $100,000 + interest $20,000 = $120,000 taxable income. Short-year SBD limit = $500,000
     * × 212/365 = $290,411 (covers all $100,000 ABI).
     *
     * <p>Federal Part I: basic 38% × $120,000 = $45,600; abatement -10% × $120,000 = -$12,000; SBD -19% × $100,000 =
     * -$19,000; ART +10 2/3% × $20,000 = +$2,133 -> Part I = $16,733. NERDTOH addition = 30 2/3% × $20,000 = $6,133.
     * Paying $10,000 non-eligible dividends gives dividend refund = min(38 1/3% × $10,000 = $3,833, $6,133) = $3,833.
     *
     * <p>Federal quarterly instalments under s. 157(1.1)(a) and (3.1): each period in the year (the two 3-month
     * quarters ending 2026-03-31 and 2026-06-30 and the final 31-day partial period ending 2026-07-31) pays 1/4 of
     * ($16,733 - $3,833) = $3,225.00.
     *
     * <p>Ontario (TA 2007 s. 31, s. 116): basic 11.5% × $120,000 = $13,800; SBD on $100,000 weighted 181/212 at 8.3%
     * and 31/212 at 9.3% -> 100,000 × (181×0.083 + 31×0.093)/212 = $8,446 -> Ontario tax = $5,354. Quarterly
     * provincial instalment under TA 2007 s. 116(1.1) is 1/4 of $5,354 = $1,338.50 per period, so each combined
     * instalment is $3,225.00 + $1,338.50 = $4,563.50 (total paid $13,690.50, total credits $17,523.50, balance
     * $4,563.50).
     */
    @Test
    void quarterlySmallCcpcInstalmentsWithDividendRefundInShortYear() {
        var request = read("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "taxYearStart": "2026-01-01",
                      "taxYearEnd": "2026-07-31",
                      "activeBusinessIncome": 100000,
                      "investmentIncome": {"interest": 20000},
                      "dividendsPaid": {"nonEligible": 10000},
                      "opening": {
                        "federalTax": 18000,
                        "provincialTax": 6000,
                        "taxableIncome": 100000,
                        "businessLimit": 500000,
                        "smallBusinessDeductionClaimed": true
                      },
                      "instalmentOption": "ESTIMATED_TAX",
                      "estimatedTax": 16733,
                      "provincialInstalments": {
                        "_type": "ON",
                        "instalmentOption": "ESTIMATED_TAX",
                        "estimatedTax": 5354
                      },
                      "instalments": "QUARTERLY"
                    }
                  ]
                }
                """);

        var tax = getRequired(calculator().calculate(request).corporations(), HOLDCO);

        assertThat(tax.federal().total()).isEqualTo(Money.of(16_733));
        assertThat(tax.dividendRefund().total()).isEqualTo(Money.of(3_833));
        // Ontario SBD: 181/212 at 8.3% + 31/212 at 9.3% on $100,000 = $8,446; 11.5% of $120,000 = $13,800 -> $5,354.
        assertThat(tax.provincial().total()).isEqualTo(Money.of(5_354));
        var payments = tax.payments();
        assertThat(payments.qualifiesForQuarterly()).isTrue();
        assertThat(payments.frequency()).isEqualTo(InstalmentFrequency.QUARTERLY);
        assertThat(payments.instalments())
                .extracting(Instalment::dueDate, Instalment::amount)
                .containsExactly(
                        tuple(LocalDate.parse("2026-03-31"), Money.of("4563.50")),
                        tuple(LocalDate.parse("2026-06-30"), Money.of("4563.50")),
                        tuple(LocalDate.parse("2026-07-31"), Money.of("4563.50")));
        assertThat(payments.instalmentsPaid()).isEqualTo(Money.of("13690.50"));
        assertThat(payments.totalCredits()).isEqualTo(Money.of("17523.50"));
        assertThat(payments.balance()).isEqualTo(Money.of("4563.50"));
    }

    /**
     * A 53-week fiscal period (2025-12-29 to 2027-01-03 = 371 days, s. 249.1(1)(a)) is valid and not short (no s.
     * 125(5)(b) proration: full $500,000 business limit). On {@code opening.taxationYearEnds}, a 371-day span
     * (2024-12-28 to 2026-01-03) is accepted, while a 372-day span (2024-12-28 to 2026-01-04) is refused.
     */
    @Test
    void fiftyThreeWeekYearNotShortAnd372DaySpanRefused() {
        var valid = read("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "taxYearStart": "2025-12-29",
                      "taxYearEnd": "2027-01-03",
                      "activeBusinessIncome": 500000,
                      "opening": {
                        "taxationYearEnds": ["2024-12-22", "2025-12-28"]
                      }
                    }
                  ]
                }
                """);

        var tax = getRequired(calculator().calculate(valid).corporations(), HOLDCO);
        assertThat(tax.smallBusinessDeduction().businessLimit().businessLimitAfterAssignment())
                .isEqualTo(Money.of(500_000));

        // 2024-12-28 -> 2026-01-03 is 371 days (valid); 2024-12-28 -> 2026-01-04 is 372 days (refused).
        var accepted371 = read("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "taxYearStart": "2026-01-04",
                      "taxYearEnd": "2027-01-02",
                      "activeBusinessIncome": 100000,
                      "opening": {
                        "taxationYearEnds": ["2024-12-28", "2026-01-03"]
                      }
                    }
                  ]
                }
                """);
        assertThat(calculator().calculate(accepted371).corporations()).containsKey(HOLDCO);

        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> read("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "taxYearStart": "2026-01-05",
                      "taxYearEnd": "2027-01-02",
                      "activeBusinessIncome": 100000,
                      "opening": {
                        "taxationYearEnds": ["2024-12-28", "2026-01-04"]
                      }
                    }
                  ]
                }
                """))
                .satisfies(e -> assertThat(e.getErrors())
                        .anySatisfy(err ->
                                assertThat(err.field()).isEqualTo("corporations[0].opening.taxationYearEnds[1]")));
    }

    /**
     * Associated group allocated by LEAST_TAX (no explicit businessLimitShare): when HoldCo assigns $400,000 (80% of
     * the $500,000 limit) and OpCo assigns $150,000 (30%), no s. 125(3) agreement can cover both (110% > 100%), so
     * both members' assignments are refused. Within 100% (OpCo assigns $150,000 alone), LEAST_TAX honors OpCo's 30%
     * floor and gives HoldCo the remaining 70% ($350,000).
     */
    @Test
    void assignmentPastLimitRefusedForLeastTaxAssociatedMember() {
        var withinAgreement = read("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "associatedGroup": "grp",
                      "activeBusinessIncome": 400000
                    },
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "grp",
                      "activeBusinessIncome": 100000,
                      "businessLimitAssignments": {
                        "other": {
                          "incomePaid": 150000,
                          "incomeProvidedDirectly": 150000,
                          "amount": 150000,
                          "taxYearStart": "2026-01-01",
                          "taxYearEnd": "2026-12-31"
                        }
                      }
                    }
                  ]
                }
                """);
        var resp = calculator().calculate(withinAgreement);
        assertThat(getRequired(resp.corporations(), OPCO)
                        .smallBusinessDeduction()
                        .businessLimit()
                        .businessLimit())
                .isEqualTo(Money.of(150_000));
        assertThat(getRequired(resp.corporations(), HOLDCO)
                        .smallBusinessDeduction()
                        .businessLimit()
                        .businessLimitAfterAssignment())
                .isEqualTo(Money.of(350_000));

        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> read("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "associatedGroup": "grp",
                      "activeBusinessIncome": 400000,
                      "businessLimitAssignments": {
                        "other2": {
                          "incomePaid": 400000,
                          "incomeProvidedDirectly": 400000,
                          "amount": 400000,
                          "taxYearStart": "2026-01-01",
                          "taxYearEnd": "2026-12-31"
                        }
                      }
                    },
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "grp",
                      "activeBusinessIncome": 100000,
                      "businessLimitAssignments": {
                        "other": {
                          "incomePaid": 150000,
                          "incomeProvidedDirectly": 150000,
                          "amount": 150000,
                          "taxYearStart": "2026-01-01",
                          "taxYearEnd": "2026-12-31"
                        }
                      }
                    }
                  ]
                }
                """))
                .satisfies(e -> assertThat(e.getErrors())
                        .extracting(err -> err.field())
                        .containsExactlyInAnyOrder(
                                "corporations[0].businessLimitAssignments",
                                "corporations[1].businessLimitAssignments"));
    }

    /**
     * Two wound-up subsidiaries with different commencements, both passing a loss deemed of 2028:
     *
     * <ul>
     *   <li>Sub1 commenced 2026-06-01: its $4,000 loss deemed of 2028 reaches 2027 (began 2027-01-01) only, NOT 2026.
     *   <li>Sub2 commenced 2025-06-01: its $6,000 loss deemed of 2028 reaches BOTH 2027 and 2026 (began 2026-01-01).
     * </ul>
     *
     * <p>Line 135 claims $5,000 against Part IV in 2028: in {@code leastReachFirst} order it takes all $4,000 of Sub1
     * first and $1,000 of Sub2, leaving $5,000 of Sub2. Carrying $5,000 back on line 902 to 2026 succeeds (Sub2
     * reaches 2026), leaving closing non-capital loss = $0. Asking $6,000 on line 902 cuts to $5,000.
     */
    @Test
    void twoSubsidiariesWithDifferentCommencementsLine135AndCarryBack() {
        var request = read("""
                {
                  "year": 2028,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "dividendsReceived": [
                        {"fromCorporationId": "pubco", "dividends": {"eligible": 30000}}
                      ],
                      "opening": {
                        "woundUpSubsidiaries": [
                          {
                            "taxableIncome": 0,
                            "businessLimit": 0,
                            "windingUpCommenced": "2026-06-01",
                            "nonCapitalLosses": {"2028-12-31": 4000}
                          },
                          {
                            "taxableIncome": 0,
                            "businessLimit": 0,
                            "windingUpCommenced": "2025-06-01",
                            "nonCapitalLosses": {"2028-12-31": 6000}
                          }
                        ]
                      },
                      "claims": {
                        "nonCapitalLossesForPartIV": 5000,
                        "carryBack": {
                          "nonCapitalLossToFirstYear": 0,
                          "nonCapitalLossToSecondYear": 5000,
                          "nonCapitalLossToThirdYear": 0,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      }
                    }
                  ]
                }
                """);

        var tax = getRequired(calculator().calculate(request).corporations(), HOLDCO);
        var s4 = tax.schedule4().nonCapital();
        assertThat(s4.transferred()).isEqualTo(Money.of(10_000));
        assertThat(s4.appliedForPartIV()).isEqualTo(Money.of(5_000));
        assertThat(s4.carryBackToSecondYear()).isEqualTo(Money.of(5_000));
        assertThat(s4.closing()).isEqualTo(Money.ZERO);
        assertThat(tax.warnings()).isEmpty();
    }

    /**
     * A subsidiary's non-capital loss deemed of the parent's 2006 taxation year (s. 88(1.1)(c), (d)) is deductible in
     * the parent's 2026 year (20th following year: line 105 = $12,000, line 130 = $12,000) and expires when it reaches
     * its 21st year in 2027 (line 105 = $0, line 130 = $0).
     */
    @Test
    void deemedNonCapitalLossReachesTwentyFirstYearCountedFromParentsYear() {
        var year20 = read("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "activeBusinessIncome": 50000,
                      "opening": {
                        "woundUpSubsidiaries": [
                          {
                            "taxableIncome": 0,
                            "businessLimit": 0,
                            "nonCapitalLosses": {"2006-12-31": 12000}
                          }
                        ]
                      }
                    }
                  ]
                }
                """);
        var tax20 = getRequired(calculator().calculate(year20).corporations(), HOLDCO);
        assertThat(tax20.schedule4().nonCapital().transferred()).isEqualTo(Money.of(12_000));
        assertThat(tax20.schedule4().nonCapital().applied()).isEqualTo(Money.of(12_000));

        var year21 = read("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "activeBusinessIncome": 50000,
                      "opening": {
                        "woundUpSubsidiaries": [
                          {
                            "taxableIncome": 0,
                            "businessLimit": 0,
                            "nonCapitalLosses": {"2006-12-31": 12000}
                          }
                        ]
                      }
                    }
                  ]
                }
                """);
        var tax21 = getRequired(calculator().calculate(year21).corporations(), HOLDCO);
        assertThat(tax21.schedule4().nonCapital().transferred()).isEqualTo(Money.ZERO);
        assertThat(tax21.schedule4().nonCapital().applied()).isEqualTo(Money.ZERO);
    }

    /**
     * Part IV carry-back (lines 911–913) from a subsidiary's deemed loss:
     *
     * <ol>
     *   <li>Not elected under s. 88(1.1)(f) (commenced 2026-06-01, loss deemed of 2028): carried back on line 911 to
     *       2027, reducing 2027 Part IV tax and ERDTOH by 38 1/3% × $6,000 = $2,300.
     *   <li>Elected under s. 88(1.1)(f) (commenced 2025-06-01, subsidiary loss year ended 2028-12-31, deemed 2027 for
     *       taxable income but still 2028 for Part IV):
     *       <ul>
     *         <li>Line 911 (2027): REFUSED — s. 186(1)(d) caps at s. 111 deductibility in 2027, which is nil for a 2027
     *             loss.
     *         <li>Line 902 (2026 Part I): REFUSED — for Part I it is a 2027 loss, not a 2028 loss.
     *         <li>Line 912 (2026 Part IV): GRANTED — for Part IV it is a 2028 loss (2 years after 2026) and for s. 111
     *             it is a 2027 loss (1 year after 2026, deductible under s. 111 in 2026 which began after 2025-06-01),
     *             reducing 2026 Part IV by 38 1/3% × $6,000 = $2,300 and leaving $4,000 under 2027-12-31.
     *       </ul>
     * </ol>
     */
    @Test
    void partIVCarryBackFromDeemedPartNonElectedAndSection88_1_1_fElected() {
        var nonElected = read("""
                {
                  "year": 2028,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "subsidiaryDistributions": [
                        {
                          "corporationId": "sub1",
                          "distributionDate": "2028-06-01",
                          "windingUpCommenced": "2026-06-01",
                          "lossesToPrecedingYear": false,
                          "transferred": {
                            "nonCapitalLosses": [{"lossYearEnd": "2028-05-31", "amount": 10000}]
                          }
                        }
                      ],
                      "claims": {
                        "carryBack": {
                          "nonCapitalLossToFirstYear": 0,
                          "nonCapitalLossToSecondYear": 0,
                          "nonCapitalLossToThirdYear": 0,
                          "nonCapitalLossForPartIVToFirstYear": 6000,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      }
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2027,
                      "corporations": [
                        {
                          "id": "holdco",
                          "name": "HoldCo",
                          "dividendsReceived": [
                            {"fromCorporationId": "pubco", "dividends": {"eligible": 30000}}
                          ]
                        }
                      ]
                    }
                  ]
                }
                """);
        var nonElectedResp = calculator().calculate(nonElected);
        var notice2027 = getRequired(nonElectedResp.precedingYears().getFirst().corporations(), HOLDCO);
        assertThat(notice2027.netTax()).isEqualTo(Money.of(-2_300));
        assertThat(notice2027.eligibleRdtoh()).isEqualTo(Money.of(-2_300));
        var lossYearNonElected = getRequired(nonElectedResp.corporations(), HOLDCO);
        assertThat(lossYearNonElected.schedule4().nonCapital().carryBackForPartIVToFirstYear())
                .isEqualTo(Money.of(6_000));
        assertThat(lossYearNonElected.nonCapitalLossesByYear())
                .containsEntry(LocalDate.parse("2028-12-31"), Money.of(4_000));

        // Now with lossesToPrecedingYear = true (s. 88(1.1)(f)): line 911 (2027) is refused; line 912 (2026) succeeds!
        var electedLine911Refused = read("""
                {
                  "year": 2028,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "subsidiaryDistributions": [
                        {
                          "corporationId": "sub1",
                          "distributionDate": "2028-06-01",
                          "windingUpCommenced": "2025-06-01",
                          "lossesToPrecedingYear": true,
                          "transferred": {
                            "nonCapitalLosses": [{"lossYearEnd": "2028-05-31", "amount": 10000}]
                          }
                        }
                      ],
                      "claims": {
                        "carryBack": {
                          "nonCapitalLossToFirstYear": 0,
                          "nonCapitalLossToSecondYear": 0,
                          "nonCapitalLossToThirdYear": 0,
                          "nonCapitalLossForPartIVToFirstYear": 6000,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      }
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2027,
                      "corporations": [
                        {
                          "id": "holdco",
                          "name": "HoldCo",
                          "dividendsReceived": [
                            {"fromCorporationId": "pubco", "dividends": {"eligible": 30000}}
                          ]
                        }
                      ]
                    }
                  ]
                }
                """);
        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> calculator().calculate(electedLine911Refused))
                .satisfies(e -> assertThat(e.getErrors())
                        .anySatisfy(err -> assertThat(err.field()).isEqualTo("corporations[0].claims.carryBack")));

        var electedLine902Refused = read("""
                {
                  "year": 2028,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "subsidiaryDistributions": [
                        {
                          "corporationId": "sub1",
                          "distributionDate": "2028-06-01",
                          "windingUpCommenced": "2025-06-01",
                          "lossesToPrecedingYear": true,
                          "transferred": {
                            "nonCapitalLosses": [{"lossYearEnd": "2028-05-31", "amount": 10000}]
                          }
                        }
                      ],
                      "claims": {
                        "carryBack": {
                          "nonCapitalLossToFirstYear": 0,
                          "nonCapitalLossToSecondYear": 6000,
                          "nonCapitalLossToThirdYear": 0,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      }
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [
                        {
                          "id": "holdco",
                          "name": "HoldCo",
                          "activeBusinessIncome": 30000
                        }
                      ]
                    }
                  ]
                }
                """);
        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> calculator().calculate(electedLine902Refused))
                .satisfies(e -> assertThat(e.getErrors())
                        .anySatisfy(err -> assertThat(err.field()).isEqualTo("corporations[0].claims.carryBack")));

        var electedLine912Granted = read("""
                {
                  "year": 2028,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "subsidiaryDistributions": [
                        {
                          "corporationId": "sub1",
                          "distributionDate": "2028-06-01",
                          "windingUpCommenced": "2025-06-01",
                          "lossesToPrecedingYear": true,
                          "transferred": {
                            "nonCapitalLosses": [{"lossYearEnd": "2028-05-31", "amount": 10000}]
                          }
                        }
                      ],
                      "claims": {
                        "carryBack": {
                          "nonCapitalLossToFirstYear": 0,
                          "nonCapitalLossToSecondYear": 0,
                          "nonCapitalLossToThirdYear": 0,
                          "nonCapitalLossForPartIVToSecondYear": 6000,
                          "capitalLossToFirstYear": 0,
                          "capitalLossToSecondYear": 0,
                          "capitalLossToThirdYear": 0
                        }
                      }
                    }
                  ],
                  "precedingYears": [
                    {
                      "year": 2026,
                      "corporations": [
                        {
                          "id": "holdco",
                          "name": "HoldCo",
                          "dividendsReceived": [
                            {"fromCorporationId": "pubco", "dividends": {"eligible": 30000}}
                          ]
                        }
                      ]
                    }
                  ]
                }
                """);
        var electedResp = calculator().calculate(electedLine912Granted);
        var notice2026 = getRequired(electedResp.precedingYears().getFirst().corporations(), HOLDCO);
        assertThat(notice2026.netTax()).isEqualTo(Money.of(-2_300));
        assertThat(notice2026.eligibleRdtoh()).isEqualTo(Money.of(-2_300));
        var lossYearElected = getRequired(electedResp.corporations(), HOLDCO);
        assertThat(lossYearElected.schedule4().nonCapital().carryBackForPartIVToSecondYear())
                .isEqualTo(Money.of(6_000));
        assertThat(lossYearElected.schedule4().nonCapital().closing()).isEqualTo(Money.of(4_000));
        assertThat(lossYearElected.nonCapitalLossesByYear())
                .containsExactly(entry(LocalDate.parse("2027-12-31"), Money.of(4_000)));
    }

    /**
     * Ontario Taxation Act, 2007 s. 31(1) ("A corporation may ... deduct"), (2), (5.5.1), (5.6): taxable capital of
     * $35,000,000 grinds Ontario's business limit by 62.5% (from $500,000 to $187,500 under s. 31(5.5.1)). Assigning
     * $300,000 under s. 125(3.2) is within the $500,000 pre-grind limit and pushes s. 31(5.6) below nil; Ontario's SBD
     * floors at $0 (never a negative deduction adding to Ontario tax).
     */
    @Test
    void ontarioBusinessLimitFloorsAtNilWhenAssignmentExceedsPostCapitalGrindLimit() {
        var request = read("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "activeBusinessIncome": 200000,
                      "opening": {
                        "taxableCapital": 35000000
                      },
                      "businessLimitAssignments": {
                        "other": {
                          "incomePaid": 300000,
                          "incomeProvidedDirectly": 300000,
                          "amount": 300000,
                          "taxYearStart": "2026-01-01",
                          "taxYearEnd": "2026-12-31"
                        }
                      }
                    }
                  ]
                }
                """);

        var tax = getRequired(calculator().calculate(request).corporations(), HOLDCO);
        var ontario = (OntarioCorporateTaxAmounts) tax.provincial();
        assertThat(ontario.smallBusinessDeduction()).isEqualTo(Money.ZERO);
        // Basic Ontario tax = 11.5% × $200,000 = $23,000, with no negative SBD adding to it.
        assertThat(ontario.total()).isEqualTo(Money.of(23_000));
    }

    /**
     * Connected payer's Part IV carry-back (line 911) from 2028 to 2027 wipes out payer's 2027 Part IV, ERDTOH, and
     * eligible dividend refund ($11,500 -> $0) -> wipes out connected holder's 2027 Part IV (s. 186(1)(b)) ->
     * recharacterizes holder's $30,000 eligible dividend as a s. 55(2) capital gain -> drops holder's 2027 GRIP from
     * $30,000 to $0 (delta -$30,000) and raises excessive eligible dividend designations on its $20,000 eligible
     * dividends paid from $0 to $20,000 (delta +$20,000) -> carries gripAfterDividends (-$10,000) forward into
     * holder's 2028 opening GRIP (from $10,000 to $0, s. 89(1) C − G, since payer's carry-back is not a specified
     * future tax consequence of the holder under s. 248(1) / s. 161(7)(a)).
     */
    @Test
    void connectedPayerCarryBackMovesHoldersPrecedingYearGripIntoLossYear() {
        var year2027 = read("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "associatedGroup": "grp",
                      "dividendsReceived": [
                        {"fromCorporationId": "pubco", "dividends": {"eligible": 30000}}
                      ],
                      "dividendsPaid": {"eligible": 30000}
                    },
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "associatedGroup": "grp",
                      "dividendsReceived": [
                        {
                          "fromCorporationId": "opco",
                          "dividends": {"eligible": 30000},
                          "payerShareholdings": {
                            "corporationId": "opco",
                            "shareClasses": [{"id": "common", "voting": true, "issuedShares": 100}],
                            "shareholders": [{"holderId": "holdco", "shareClassId": "common", "shares": 100}]
                          },
                          "safeIncome": 0
                        }
                      ],
                      "dividendsPaid": {"eligible": 20000}
                    }
                  ]
                }
                """);
        var resp2027 = calculator().calculate(year2027);
        var opco2027 = getRequired(resp2027.corporations(), OPCO);
        var holdco2027 = getRequired(resp2027.corporations(), HOLDCO);
        // Before reassessment: OpCo gets $11,500 ERDTOH refund -> HoldCo pays $11,500 Part IV -> $0 s. 55(2) gain ->
        // HoldCo 2027 GRIP = $30,000, paid $20,000 eligible within GRIP -> 2028 opening GRIP (C - G) = $10,000.
        assertThat(holdco2027.grip().closing()).isEqualTo(Money.of(30_000));
        assertThat(holdco2027.excessEligibleDividends()).isEqualTo(Money.ZERO);
        assertThat(holdco2027.nextOpening().getNotionalAtStart().grip()).isEqualTo(Money.of(10_000));

        var req2028 = CorporateTaxRequest.builder()
                .year(Year.of(2028))
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .name("OpCo")
                                .associatedGroup("grp")
                                .activeBusinessIncome(Money.of(-30_000))
                                .opening(opco2027.nextOpening())
                                .claims(Claims.builder()
                                        .carryBack(CarryBack.builder()
                                                .nonCapitalLossToFirstYear(Money.ZERO)
                                                .nonCapitalLossToSecondYear(Money.ZERO)
                                                .nonCapitalLossToThirdYear(Money.ZERO)
                                                .nonCapitalLossForPartIVToFirstYear(Money.of(30_000))
                                                .capitalLossToFirstYear(Money.ZERO)
                                                .capitalLossToSecondYear(Money.ZERO)
                                                .capitalLossToThirdYear(Money.ZERO)
                                                .build())
                                        .build())
                                .build(),
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .name("HoldCo")
                                .associatedGroup("grp")
                                .opening(holdco2027.nextOpening())
                                .claims(Claims.builder()
                                        .carryBack(CarryBack.builder()
                                                .nonCapitalLossToFirstYear(Money.ZERO)
                                                .nonCapitalLossToSecondYear(Money.ZERO)
                                                .nonCapitalLossToThirdYear(Money.ZERO)
                                                .capitalLossToFirstYear(Money.ZERO)
                                                .capitalLossToSecondYear(Money.ZERO)
                                                .capitalLossToThirdYear(Money.ZERO)
                                                .build())
                                        .build())
                                .build()))
                .precedingYears(List.of(year2027))
                .build();

        var resp2028 = calculator().calculate(normalizer().normalize(req2028));
        var reassessed2027 = resp2028.precedingYears().getFirst();
        var holdcoChange = getRequired(reassessed2027.corporations(), HOLDCO);
        assertThat(holdcoChange.grip()).isEqualTo(Money.of(-30_000));
        assertThat(holdcoChange.excessiveEligibleDividends()).isEqualTo(Money.of(20_000));
        assertThat(holdcoChange.gripAfterDividends()).isEqualTo(Money.of(-10_000));

        var holdco2028 = getRequired(resp2028.corporations(), HOLDCO);
        assertThat(holdco2028.grip().closing()).isEqualTo(Money.ZERO);
        assertThat(holdco2028
                        .schedule53()
                        .gripAtPreviousYearEnd()
                        .minus(holdco2028.schedule53().eligibleDividendsPaidLastYear())
                        .plus(holdco2028.schedule53().excessiveDesignationsLastYear()))
                .isEqualTo(Money.ZERO);
    }
}
