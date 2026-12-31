package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The wind-up's figures the response doesn't show, read from the calculator. */
class WindingUpTest implements WithAssertions {

    /**
     * The payout's part of the year's refund is nil at least, though the refunds it is the difference of, each worked
     * from lines 460 and 465 in dollars, put the year's a dollar under the other dividends' alone (Found while building
     * F49, checked by hand before the engine ran: HoldCo opens with a $5,000 GRIP and $10,000 of non-eligible RDTOH, has
     * no income, pays a $92.74 non-eligible dividend and winds up with $965.50 of cash, its designation left to the
     * electing calculator. At a payout of $1,000.50, line 460 $1,093 and line 465 $1,001, the refund is 38 1/3% of $92,
     * $35, and $965.50 + $35 pays itself out; the $92.74 alone would bring $36, so the payout's part, $35 - $36 from the
     * lines' rounding alone, is nil: s. 129(1)(a)'s refund never falls as a dividend is added).
     */
    @Test
    void anEligiblePayoutTurningLine465AloneBringsNoRefundNotLessThanNone() {
        var request = CorporateTaxTestUtils.request("""
                {"id": "holdco", "name": "HoldCo",
                 "opening": {"notional": {"grip": 5000, "nonEligibleRdtoh": 10000}},
                 "dividendsPaid": {"nonEligible": 92.74},
                 "windUp": {"cash": 965.50}}
                """);
        var context = SpecificationContextEngine.context();
        var response = context.getBean(CorporateTaxCalculator.class)
                .calculate(context.getBean(CorporateTaxNormalizer.class).normalize(request));
        var windUp = Objects.requireNonNull(
                getRequired(response.corporations(), CorporationId.of("holdco")).windUp());
        assertThat(windUp.fundsDistributed()).isEqualTo(Money.of("1000.50"));
        assertThat(windUp.dividendRefund()).isEqualTo(Money.ZERO);
    }

    /**
     * T2054 line 100 cannot exceed the deemed dividend (s. 83(2) elects on the full amount of the dividend; s.
     * 88(2)(b)(i)).
     */
    @Test
    void capitalDividendElectedPastDeemedDividendIsRefused() {
        var request = CorporateTaxTestUtils.request("""
                {"id": "holdco", "name": "HoldCo",
                 "opening": {"notional": {"cda": 200000, "nonEligibleRdtoh": 10000}},
                 "dividendsPaid": {"nonEligible": 100000},
                 "windUp": {"cash": 50000, "investments": 100000, "investmentsCostBase": 0,
                  "capitalDividendElected": 155125, "eligibleDividendDesignated": 0,
                  "subsidiaries": [{"corporationId": "opco", "payoutShare": 1, "sharesAdjustedCostBase": 50000,
                   "shareholdings": {"corporationId": "opco",
                    "shareClasses": [{"id": "common", "voting": true, "common": true, "issuedShares": 100,
                     "fairMarketValuePerShare": 0}],
                    "shareholders": [{"holderId": "holdco", "shareClassId": "common", "shares": 100}]}}]}},
                {"id": "opco", "name": "OpCo", "windUp": {"cash": 0}}
                """);
        var corporations = new java.util.ArrayList<>(request.getCorporations());
        var corp = corporations.getFirst();
        corporations.set(0, corp.withWindUp(corp.getWindUp().withCapitalDividendElected(Money.of("200000"))));
        var invalid = request.withCorporations(corporations);
        var context = SpecificationContextEngine.context();
        var normalized = context.getBean(CorporateTaxNormalizer.class).normalize(invalid);
        assertThatThrownBy(() -> context.getBean(CorporateTaxCalculator.class).calculate(normalized))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("corporations[0].windUp.capitalDividendElected"));
    }

    /**
     * A parent owing a note on its wind-up ({@code cash} negative, {@code distributedOnWindingUp} false) distributes
     * only what its subsidiary pays beyond the note and its tax; where the subsidiary's payout and refund leave less
     * than the note, the parent distributes nothing.
     */
    @Test
    void negativeParentCashOffsetsSubsidiaryPayoutAndRdtohRefund() {
        var context = SpecificationContextEngine.context();
        var normalizer = context.getBean(CorporateTaxNormalizer.class);
        var calculator = context.getBean(CorporateTaxCalculator.class);
        var newcoId = CorporationId.of("newco");
        var opcoId = CorporationId.of("opco");
        var opco = CorporateTaxYear.builder()
                .id(opcoId)
                .name("OpCo")
                .opening(Opening.builder()
                        .notional(NotionalAccounts.NONE.toBuilder()
                                .nonEligibleRdtoh(Money.of("10000"))
                                .build())
                        .build())
                .windUp(WindUpYear.builder()
                        .cash(Money.of("100000"))
                        .paidUpCapital(Money.of("100"))
                        .shareholders(List.of(WindUpYear.Shareholder.builder()
                                .corporationId(newcoId)
                                .build()))
                        .build())
                .build();
        var newcoShort = CorporateTaxYear.builder()
                .id(newcoId)
                .name("NewCo")
                .windUp(WindUpYear.builder()
                        .cash(Money.of("-120000"))
                        .paidUpCapital(Money.of("100"))
                        .subsidiaries(List.of(Subsidiary.builder()
                                .corporationId(opcoId)
                                .payoutShare(Rate.ONE)
                                .sharesPaidUpCapital(Money.of("100"))
                                .sharesAdjustedCostBase(Money.of("100000"))
                                .controlNotAcquiredForLosses(true)
                                .build()))
                        .build())
                .build();
        var shortResult = calculator
                .optimized(normalizer.normalize(CorporateTaxRequest.builder()
                        .year(Year.of(2026))
                        .corporations(List.of(opco, newcoShort))
                        .build()))
                .result();
        var shortNewCo = getRequired(shortResult.corporations(), newcoId).getWindUp();
        assertThat(shortNewCo.fundsDistributed()).isEqualByComparingTo(Money.ZERO);
        var newcoSurplus = newcoShort.withWindUp(newcoShort.getWindUp().withCash(Money.of("-60000")));
        var surplusResult = calculator
                .optimized(normalizer.normalize(CorporateTaxRequest.builder()
                        .year(Year.of(2026))
                        .corporations(List.of(opco, newcoSurplus))
                        .build()))
                .result();
        var surplusNewCo = getRequired(surplusResult.corporations(), newcoId).getWindUp();
        var opcoPaid = getRequired(surplusResult.corporations(), opcoId).getWindUp();
        Money opcoTax = getRequired(surplusResult.corporations(), opcoId).unroundedNetTax();
        assertThat(opcoPaid.fundsDistributed())
                .isEqualByComparingTo(Money.of("100000").minus(opcoTax));
        assertThat(surplusNewCo.fundsDistributed())
                .isEqualByComparingTo(opcoPaid.fundsDistributed()
                        .minus(Money.of("60000"))
                        .minus(getRequired(surplusResult.corporations(), newcoId)
                                .unroundedNetTax()));
    }

    /**
     * In a post-mortem pipeline, s. 88(1)(d.3) deems control last acquired for the bump while s. 256(7)(a) deems no
     * acquisition of control for s. 88(1.1) and (1.2), so a subsidiary with non-capital losses still passes them to the
     * parent without triggering {@code lossesAfterControlAcquired}.
     */
    @Test
    void pipelineSubsidiaryWithNonCapitalLossesPassesLossesBesideLastAcquiredControl() throws Exception {
        var request = Json.mapper()
                .readValue(
                        Files.readString(Path.of("src/test/resources/scenarios/corporate-tax/"
                                + "invalid-wind-up-losses-after-control-acquired/request.json")),
                        CorporateTaxRequest.class);
        var corporations = new java.util.ArrayList<>(request.getCorporations());
        var holdco = corporations.getFirst();
        var sub = holdco.getWindUp().getSubsidiaries().getFirst().withControlNotAcquiredForLosses(true);
        corporations.set(0, holdco.withWindUp(holdco.getWindUp().withSubsidiaries(List.of(sub))));
        var allowed = request.withCorporations(corporations);
        var context = SpecificationContextEngine.context();
        var normalized = context.getBean(CorporateTaxNormalizer.class).normalize(allowed);
        var response = context.getBean(CorporateTaxCalculator.class)
                .optimized(normalized)
                .result();
        var passed = getRequired(response.corporations(), CorporationId.of("opco"))
                .getWindUp()
                .transferredToParent();
        assertThat(passed).isNotNull();
        assertThat(Objects.requireNonNull(passed).nonCapitalLosses())
                .anySatisfy(l -> assertThat(l.amount()).isEqualByComparingTo(Money.of("10000")));
    }

    /**
     * s. 88(1)(d)(i) is "the amount, if any, by which" the subsidiary's property cost amounts and money exceed its debts
     * and reserves (floored at zero, s. 257): when a subsidiary's year-end tax debt exceeds its cash plus property
     * cost amount, the s. 88(1)(d)(iii) bump ceiling stays capped at the parent's shares' adjusted cost base rather
     * than adding the shortfall.
     */
    @Test
    void bumpNetCostAmountFloorsAtZeroWhenSubsidiaryTaxExceedsCashAndPropertyCost() {
        var context = SpecificationContextEngine.context();
        var normalizer = context.getBean(CorporateTaxNormalizer.class);
        var calculator = context.getBean(CorporateTaxCalculator.class);
        var parentId = CorporationId.of("holdco");
        var subId = CorporationId.of("opco");
        var sub = CorporateTaxYear.builder()
                .id(subId)
                .name("OpCo")
                .investmentIncome(CorporateInvestmentIncome.builder()
                        .interest(Money.of("20000"))
                        .build())
                .windUp(WindUpYear.builder()
                        .cash(Money.of("100"))
                        .investments(Money.of("200000"))
                        .investmentsCostBase(Money.of("100"))
                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                .id(ShareClassId.of("common"))
                                .issuedShares(BigDecimal.ONE)
                                .paidUpCapital(Money.of("100"))
                                .remainingProperty(true)
                                .build()))
                        .shareholders(List.of(WindUpYear.Shareholder.builder()
                                .corporationId(parentId)
                                .holdings(List.of(WindUpYear.Holding.builder()
                                        .shareClassId(ShareClassId.of("common"))
                                        .shares(BigDecimal.ONE)
                                        .adjustedCostBase(Money.of("100000"))
                                        .build()))
                                .build()))
                        .build())
                .build();
        var parent = CorporateTaxYear.builder()
                .id(parentId)
                .name("HoldCo")
                .windUp(WindUpYear.builder()
                        .subsidiaries(List.of(Subsidiary.builder()
                                .corporationId(subId)
                                .payoutShare(Rate.ONE)
                                .propertyDistributed(true)
                                .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                        .investmentsFairMarketValue(Money.of("200000"))
                                        .investmentsCostAmount(Money.of("100"))
                                        .build())
                                .build()))
                        .build())
                .build();
        var response = calculator
                .optimized(normalizer.normalize(CorporateTaxRequest.builder()
                        .year(Year.of(2026))
                        .corporations(List.of(sub, parent))
                        .build()))
                .result();
        // s. 88(1)(d)(i) floors at $0 rather than -$9,833 (cash $100 + cost $100 - Part I tax ~$10,033), so the
        // designated bump cannot exceed HoldCo's $100,000 ACB of OpCo shares.
        assertThat(getRequired(response.corporations(), parentId).elections()).anySatisfy(e -> {
            assertThat(e.election()).isEqualTo("ITA s. 88(1)(d)");
            assertThat(e.amount()).isEqualByComparingTo(Money.of("100000.00"));
        });
    }

    /**
     * s. 88(1.2) deems a subsidiary's net capital loss the parent's "for its taxation year in which the particular
     * taxation year of the subsidiary ended". Worked by hand: HoldCo's year runs 2028-01-10 to 2028-06-30, its last
     * 2027-01-10 to 2028-01-09; OpCo, wound up into it (commenced 2027-12-01, before HoldCo's year), carries $1,000
     * from its year ending 2027-12-28, inside HoldCo's last year: HoldCo's net capital loss for the year ending
     * 2028-01-09, deductible in this one, carried forward under that day (no gains to take it). Under HoldCo's latest
     * year ending before 2028 (2027-01-09) it was a year too old, and ahead of HoldCo's own of 2027-01-09 in s.
     * 111(3)(b)(ii)'s order (Found while building F12).
     */
    @Test
    void aSubsidiarysNetCapitalLossIsTheParentsForItsYearInWhichTheLossYearEnded() throws Exception {
        var holdco = CorporationId.of("holdco");
        var response = windUpWithANetCapitalLoss("1000");
        assertThat(getRequired(response.corporations(), holdco).netCapitalLosses())
                .containsExactly(Map.entry(LocalDate.parse("2028-01-09"), Money.of("1000.00")));
    }

    /**
     * s. 88(1.2)(a) passes the net capital loss "to the extent that it was not deducted": the balance OpCo's return
     * carries forward, $1,000.25, not line 205's dollars ($2,000.50 in full, $2,001, $1,000.50 back at one half).
     * Worked by hand: HoldCo's for its year ending 2028-01-09, $1,000.25.
     */
    @Test
    void aSubsidiarysNetCapitalLossPassesToTheCent() throws Exception {
        var response = windUpWithANetCapitalLoss("1000.25");
        assertThat(getRequired(response.corporations(), CorporationId.of("holdco"))
                        .netCapitalLosses())
                .containsExactly(Map.entry(LocalDate.parse("2028-01-09"), Money.of("1000.25")));
    }

    /**
     * A subsidiary outside the request gives its net capital losses in full by its loss years; where its winding-up
     * commenced in the parent's year, none is deductible in it (s. 88(1.2): "for any taxation year commencing after the
     * commencement"), and the next opening's row carries each as the parent's for its year in which the loss year
     * ended, at the rate in force. Worked by hand: HoldCo's years end June 30, OpCo's $6,000 in full of its year ending
     * 2024-12-31 and $2,000 of 2026-12-31: $3,000 under 2025-06-30 and $1,000 under 2027-06-30, at 1/2.
     */
    @Test
    void anOutsideSubsidiarysNetCapitalLossesCarryByTheParentsYears() throws Exception {
        var request = Json.mapper().readValue("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "taxYearEnd": "2027-06-30",
                      "activeBusinessIncome": 50000,
                      "subsidiaryDistributions": [
                        {
                          "corporationId": "opco",
                          "distributionDate": "2027-03-31",
                          "windingUpCommenced": "2027-02-01",
                          "transferred": {
                            "capitalLosses": [
                              { "lossYearEnd": "2024-12-31", "amount": 6000 },
                              { "lossYearEnd": "2026-12-31", "amount": 2000 }
                            ],
                            "taxableIncome": 0,
                            "businessLimit": 0
                          }
                        }
                      ]
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var context = SpecificationContextEngine.context();
        var response = context.getBean(CorporateTaxCalculator.class)
                .optimized(context.getBean(CorporateTaxNormalizer.class).normalize(request))
                .result();

        var row = getRequired(response.corporations(), CorporationId.of("holdco"))
                .woundUpSubsidiaries()
                .getFirst();
        assertThat(row.getNetCapitalLosses())
                .isEqualTo(Map.of(
                        LocalDate.parse("2025-06-30"), Money.of("3000.00"),
                        LocalDate.parse("2027-06-30"), Money.of("1000.00")));
        assertThat(row.getNetCapitalLossInclusionRates()).isEmpty();
    }

    /**
     * A parent itself wound up in the year passes on the net capital losses its subsidiary passed it as its own (s.
     * 88(1.2): "deemed to be a net capital loss of the parent for its taxation year in which the particular taxation
     * year of the subsidiary ended"), so line 205 takes each in full at its own fraction for that year (s. 111(1.1)(a)
     * C: "in respect of the taxpayer for the loss year"), never the subsidiary's. Worked by hand: HoldCo's years end
     * June 30; OpCo, outside the request, gives $1,200 in full of its year ending 2025-12-31 at 3/4 (its return's
     * rate), a net capital loss of $900, HoldCo's for its year ending 2026-06-30, at one half there: $1,800 in full.
     * HoldCo, wound up into TopCo in the year with no losses of its own, writes $1,800 on the line it passes; at OpCo's
     * rate it wrote $1,200 (a 20,000-case comparison's difference). The balance passes at $900.
     */
    @Test
    void aParentWoundUpPassesItsSubsidiarysNetCapitalLossInFullAtItsOwnFraction() throws Exception {
        var request = Json.mapper().readValue("""
                {
                  "year": 2027,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "taxYearEnd": "2027-06-30",
                      "activeBusinessIncome": 0,
                      "subsidiaryDistributions": [
                        {
                          "corporationId": "opco",
                          "distributionDate": "2027-03-31",
                          "windingUpCommenced": "2027-02-01",
                          "transferred": {
                            "capitalLosses": [
                              { "lossYearEnd": "2025-12-31", "amount": 1200, "inclusionRate": 0.75 }
                            ],
                            "taxableIncome": 0,
                            "businessLimit": 0
                          }
                        }
                      ],
                      "windUp": {
                        "distributedOnWindingUp": true,
                        "shareClasses": [ { "id": "common", "paidUpCapital": 100 } ],
                        "shareholders": [
                          {
                            "corporationId": "topco",
                            "holdings": [ { "shareClassId": "common", "shares": 100, "adjustedCostBase": 100 } ]
                          }
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var context = SpecificationContextEngine.context();
        var response = context.getBean(CorporateTaxCalculator.class)
                .optimized(context.getBean(CorporateTaxNormalizer.class).normalize(request))
                .result();

        var windUp = Objects.requireNonNull(
                getRequired(response.corporations(), CorporationId.of("holdco")).windUp());
        var passed = Objects.requireNonNull(windUp.transferredToParent());
        assertThat(passed.capitalLosses()).isEqualTo(Money.of("1800"));
        assertThat(passed.netCapitalLosses()).singleElement().satisfies(loss -> {
            assertThat(loss.lossYearEnd()).isEqualTo(LocalDate.parse("2026-06-30"));
            assertThat(loss.net()).isEqualTo(Money.of("900.00"));
        });
    }

    /** HoldCo's year with OpCo wound up into it, OpCo carrying {@code balance} from its year ending 2027-12-28. */
    private static CorporateTaxResponse windUpWithANetCapitalLoss(String balance) throws Exception {
        var request = Json.mapper().readValue("""
                {
                  "year": 2028,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "taxYearStart": "2028-01-10",
                      "taxYearEnd": "2028-06-30",
                      "activeBusinessIncome": 50000,
                      "opening": { "taxYearStart": "2027-01-10", "precedingCalendarYear": {} },
                      "subsidiaryDistributions": [
                        {
                          "corporationId": "opco",
                          "distributionDate": "2028-03-31",
                          "windingUpCommenced": "2027-12-01",
                          "lossesToPrecedingYear": false
                        }
                      ]
                    },
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "taxYearStart": "2027-12-29",
                      "taxYearEnd": "2028-03-31",
                      "activeBusinessIncome": 0,
                      "opening": { "netCapitalLosses": { "2027-12-28": %s } },
                      "windUp": {
                        "distributedOnWindingUp": true,
                        "shareClasses": [ { "id": "common", "paidUpCapital": 100 } ],
                        "shareholders": [
                          {
                            "corporationId": "holdco",
                            "holdings": [ { "shareClassId": "common", "shares": 100, "adjustedCostBase": 100 } ]
                          }
                        ]
                      }
                    }
                  ]
                }
                """.formatted(balance), CorporateTaxRequest.class);
        var context = SpecificationContextEngine.context();
        return context.getBean(CorporateTaxCalculator.class)
                .optimized(context.getBean(CorporateTaxNormalizer.class).normalize(request))
                .result();
    }

    /**
     * The estate's cut of a carry-back worked on a run without it (ValueAtDeath) grants what Schedule 4 grants: a
     * subsidiary's loss deemed of the year reaches a preceding year that began after its winding-up commenced (s.
     * 88(1.1), s. 111(1)(a)). Worked by hand: June 30 years, commenced 2027-06-15,
     * the row's $5,000 of 2029-06-30 and an own loss of $2,000; $5,000 asked to the first preceding year and $2,000 to
     * the second: both granted (the deemed $5,000 to the first, which began 2027-07-01, the own $2,000 to the second).
     * Cut to the own loss alone it was $2,000 and nil.
     */
    @Test
    void aCarryBackWorkedWithoutItIsCutAsScheduleFourGrantsIt() throws Exception {
        var request = Json.mapper().readValue("""
                {
                  "year": 2029,
                  "corporations": [
                    {
                      "id": "holdco",
                      "name": "HoldCo",
                      "taxYearEnd": "2029-06-30",
                      "activeBusinessIncome": -2000,
                      "opening": {
                        "woundUpSubsidiaries": [
                          {
                            "taxableIncome": 0,
                            "businessLimit": 0,
                            "windingUpCommenced": "2027-06-15",
                            "nonCapitalLosses": { "2029-06-30": 5000 }
                          }
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var context = SpecificationContextEngine.context();
        var tax = getRequired(
                context.getBean(CorporateTaxCalculator.class)
                        .optimized(context.getBean(CorporateTaxNormalizer.class).normalize(request))
                        .result()
                        .corporations(),
                CorporationId.of("holdco"));
        var asked = CarryBack.ZERO.toBuilder()
                .nonCapitalLossToFirstYear(Money.of("5000"))
                .nonCapitalLossToSecondYear(Money.of("2000"))
                .build();

        var cut = tax.carryBackWithinTheLosses(asked);

        assertThat(cut.nonCapitalLosses()).containsExactly(Money.of("5000"), Money.of("2000"), Money.ZERO);
    }

    /**
     * ITR s. 5301(2), (6)(a)/(d), T7B-CORP Appendix 2 Footnote 2, Ontario TA 2007 s. 116(2): Year 1's
     * {@code nextOpening()} sets {@code secondInstalmentBase = payments.federalBase()} ($12k + $6k = $18k) and carries
     * {@code woundUpSubsidiaries}; Year 2 Option 3 must use $18k (1/12 = $1,500), not double-count to $24k ($2,000).
     */
    @Test
    void followingYearSecondInstalmentBaseDoesNotDoubleCountWoundUpSubsidiary() throws Exception {
        var year1 = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "parent", "name": "Parent",
                      "activeBusinessIncome": 200000,
                      "opening": { "federalTax": 12000, "provincialTax": 6000, "taxableIncome": 200000 },
                      "subsidiaryDistributions": [
                        { "corporationId": "sub", "distributionDate": "2026-07-31" }
                      ]
                    },
                    {
                      "id": "sub", "name": "Sub",
                      "taxYearEnd": "2026-07-31",
                      "activeBusinessIncome": 50000,
                      "opening": { "federalTax": 6000, "provincialTax": 3000, "taxableIncome": 50000 }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var year1Parent = CorporateTaxTestUtils.calculate(year1).corporations().get(CorporationId.of("parent"));
        assertThat(year1Parent.nextOpening().findSecondInstalmentBase()).contains(Money.of(18_000));
        assertThat(year1Parent.nextOpening().findProvincialSecondInstalmentBase())
                .contains(Money.of(9_000));

        var year2 = CorporateTaxRequest.builder()
                .year(Year.of(2027))
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(CorporationId.of("parent"))
                        .name("Parent")
                        .activeBusinessIncome(Money.of(200_000))
                        .opening(year1Parent.nextOpening())
                        .instalments(InstalmentFrequency.MONTHLY)
                        .instalmentOption(InstalmentOption.SECOND_AND_FIRST_INSTALMENT_BASES)
                        .provincialInstalments(OntarioInstalments.builder()
                                .instalmentOption(InstalmentOption.SECOND_AND_FIRST_INSTALMENT_BASES)
                                .build())
                        .build()))
                .build();
        var year2Parent = CorporateTaxTestUtils.calculate(year2).corporations().get(CorporationId.of("parent"));
        // First two monthly instalments: 1/12 of $18,000 federal ($1,500) + 1/12 of $9,000 provincial ($750) = $2,250.
        assertThat(year2Parent.payments().instalments().get(0).amount()).isEqualTo(Money.of("2250.00"));
        assertThat(year2Parent.payments().instalments().get(1).amount()).isEqualTo(Money.of("2250.00"));
    }

    /**
     * Continuing corporate shareholder listed in a winding-up subsidiary's {@code windUp.shareholders} receives:
     * connected Part IV (s. 186(1)(b)/(4), not 38 1/3% portfolio), {@code sharesGainOrLoss} on Schedule 6/statements
     * (including s. 88(1)(b)/(d)(i) policy cost amount when policies pass in kind), and winding-up capital dividend
     * dated on the subsidiary's year-end day in {@code capitalDividendAccountDays}.
     */
    @Test
    void continuingCorporateShareholderGetsConnectedPartIVSharesGainCdaDateAndPolicyCost() throws Exception {
        var req = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "parent", "name": "Parent",
                      "taxYearEnd": "2026-12-31",
                      "dividendsPaid": { "capital": 10000 },
                      "capitalDividendAccountDays": [
                        { "date": "2026-09-01", "capitalDividendsPaid": 10000 }
                      ],
                      "subsidiaryDistributions": [
                        { "corporationId": "sub", "distributionDate": "2026-06-30" }
                      ]
                    },
                    {
                      "id": "sub", "name": "Sub",
                      "taxYearEnd": "2026-06-30",
                      "opening": { "notional": { "cda": 10000, "cdaNetGains": 10000 } },
                      "windUp": {
                        "cash": 50000,
                        "lifeInsurancePolicies": [
                          { "cashSurrenderValue": 20000, "adjustedCostBasis": 15000, "fairMarketValue": 25000 }
                        ],
                        "shareClasses": [
                          { "id": "common", "paidUpCapital": 20000, "issuedShares": 100 }
                        ],
                        "shareholders": [
                          { "corporationId": "parent",
                            "holdings": [{ "shareClassId": "common", "shares": 100, "adjustedCostBase": 10000 }] }
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var response = CorporateTaxTestUtils.calculate(req);
        var parent = response.corporations().get(CorporationId.of("parent"));
        var sub = response.corporations().get(CorporationId.of("sub"));

        // Connected s. 186(4): sub has no RDTOH / no dividend refund, so parent's Part IV is $0 (not 38 1/3%
        // portfolio).
        assertThat(parent.partIVTax()).isEqualTo(Money.ZERO);
        // Sub returned $20k PUC on $10k ACB => $10k gain on shares, included on Parent's Schedule 6.
        assertThat(sub.getWindUp().shareholders().getFirst().sharesGainOrLoss()).isEqualTo(Money.of(10_000));
        assertThat(parent.schedule6().capitalGainsOrLosses()).isEqualTo(Money.of(10_000));
        // Sub's $10k capital dividend on 2026-06-30 enters Parent's CDA before Parent's 2026-09-01 capital dividend =>
        // $0 Part III.
        assertThat(parent.partIIITax()).isEqualTo(Money.ZERO);
        // Policy passed in kind to continuing parent beside cash payout => assets received on winding-up (s.
        // 88(1)(e.2)).
        assertThat(sub.getWindUp().transferredToParent()).isNotNull();
    }

    /**
     * When a life insurance policy passes in kind to a continuing parent beside a partial cash return of PUC,
     * {@code WoundUpClasses.heldAtTheWindingUp} includes {@code lifeInsurancePoliciesCostAmount()} in s. 88(1)(d)(i):
     * PUC $20k, cash returned $5k (PUC left $15k), ACB $8k (ACB left $3k), policy ACB $15k => gain = min($15k, $15k) -
     * $3k = $12k.
     */
    @Test
    void continuingParentSharesGainIncludesInKindPolicyCostAmount() throws Exception {
        var req = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "parent", "name": "Parent",
                      "subsidiaryDistributions": [
                        { "corporationId": "sub", "distributionDate": "2026-12-31" }
                      ]
                    },
                    {
                      "id": "sub", "name": "Sub",
                      "windUp": {
                        "cash": 5000,
                        "lifeInsurancePolicies": [
                          { "cashSurrenderValue": 20000, "adjustedCostBasis": 15000, "fairMarketValue": 25000 }
                        ],
                        "shareClasses": [
                          { "id": "common", "paidUpCapital": 20000, "issuedShares": 100 }
                        ],
                        "shareholders": [
                          { "corporationId": "parent",
                            "holdings": [{ "shareClassId": "common", "shares": 100, "adjustedCostBase": 8000 }] }
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var response = CorporateTaxTestUtils.calculate(req);
        var parent = response.corporations().get(CorporationId.of("parent"));
        var sub = response.corporations().get(CorporationId.of("sub"));

        assertThat(sub.getWindUp().shareholders().getFirst().sharesGainOrLoss()).isEqualTo(Money.of(12_000));
        assertThat(parent.schedule6().capitalGainsOrLosses()).isEqualTo(Money.of(12_000));
    }

    /**
     * s. 88(1) wind-up transferring in-kind {@code sharesDistributed} beside a cash payout: parent receives an asset on
     * the winding-up (ss. 88(1)(e.2)(iv)-(v) / 87(2)(aa)(i), 89(6)(a), 88(1)(e.9)), so RDTOH, GRIP, and s. 88(1)(e.9)
     * taxable income / business limit transfer to parent.
     */
    @Test
    void inKindSharesDistributedBesideCashPayoutTransfersRdtohGripAndE9Figures() throws Exception {
        var req = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "parent", "name": "Parent",
                      "subsidiaryDistributions": [
                        { "corporationId": "sub", "distributionDate": "2026-12-31" }
                      ]
                    },
                    {
                      "id": "sub", "name": "Sub",
                      "activeBusinessIncome": 100000,
                      "opening": {
                        "notional": { "grip": 40000, "eligibleRdtoh": 15000, "nonEligibleRdtoh": 10000 }
                      },
                      "windUp": {
                        "cash": 5000,
                        "fundsDistributed": 0,
                        "capitalDividendElected": 0,
                        "eligibleDividendDesignated": 0,
                        "separateDividend": false,
                        "sharesDistributed": [
                          { "corporationId": "held", "shares": 10, "adjustedCostBase": 1000, "fairMarketValue": 5000 }
                        ],
                        "shareClasses": [
                          { "id": "common", "paidUpCapital": 100, "issuedShares": 100 }
                        ],
                        "shareholders": [
                          { "corporationId": "parent",
                            "holdings": [{ "shareClassId": "common", "shares": 100, "adjustedCostBase": 100 }] }
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var response = CorporateTaxTestUtils.calculate(req);
        var parent = response.corporations().get(CorporationId.of("parent"));
        var sub = response.corporations().get(CorporationId.of("sub"));
        var transferred = sub.getWindUp().transferredToParent();

        assertThat(transferred.eligibleRdtoh()).isEqualTo(Money.of(15_000));
        assertThat(transferred.nonEligibleRdtoh()).isEqualTo(Money.of(10_000));
        assertThat(transferred.gripAddition()).isEqualTo(Money.of(40_000));
        assertThat(parent.nextOpening().getWoundUpSubsidiaries())
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.getTaxableIncome()).isEqualTo(Money.of(100_000));
                    assertThat(row.getBusinessLimit().isPositive()).isTrue();
                });
    }

    /**
     * {@code WindingUp.excessBefore} excludes winding-up excess entries ({@code onWindingUp == true}): with zero prior
     * capital dividends and {@code windUp.separateDividend = true}, {@code rooms.capitalDividendAccount} equals the
     * actual CDA (not inflated by a negative {@code cdaTaken}).
     */
    @Test
    void windingUpRoomsCdaNotInflatedWhenSeparateDividendElectedWithNoPriorDividends() throws Exception {
        var req = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "opco", "name": "OpCo",
                      "opening": { "notional": { "cda": 10000, "cdaNetGains": 10000 } },
                      "windUp": {
                        "cash": 50000,
                        "fundsDistributed": 50000,
                        "capitalDividendElected": 30000,
                        "eligibleDividendDesignated": 0,
                        "separateDividend": true,
                        "shareClasses": [
                          { "id": "common", "paidUpCapital": 0, "issuedShares": 100 }
                        ]
                      }
                    }
                  ]
                }
                """, CorporateTaxRequest.class);
        var normalized = CorporateTaxTestUtils.normalizer().normalize(req);
        var response = CorporateTaxTestUtils.calculator().calculate(normalized);
        var rooms = WindingUp.rooms(normalized, response).get(CorporationId.of("opco"));

        assertThat(rooms.capitalDividendAccount()).isEqualTo(Money.of(10_000));
    }
}
