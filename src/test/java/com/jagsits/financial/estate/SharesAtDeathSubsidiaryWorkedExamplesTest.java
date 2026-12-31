package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.calculate;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.deceased;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.holdingOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.sharesAtDeath;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.sharesOf;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.LifeInsurancePolicy;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SubsidiaryWoundUp;
import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Subsidiary s. 88(1) wind-up worked examples from ITA ss. 70(5), (5.3), 88(1)(a)–(e.2), 148(1), (7), and 248(1) "cost
 * amount" (f): bumped subsidiary with a policy, 95%-held subsidiary paid out (both given and route omitted),
 * subsidiary's policy distributed in kind at its adjusted cost basis, and choosing the s. 88(1)(a) in-kind route.
 */
class SharesAtDeathSubsidiaryWorkedExamplesTest implements WithAssertions {

    private static final PersonId P1 = PersonId.of("p1");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final ShareClassId COMMON = ShareClassId.of("common");

    private static SharesAtDeath.Holding holdcoHolding(SharesAtDeath response) {
        return requireNonNull(
                requireNonNull(response.deceased().get(P1)).holdings().get(HOLDCO));
    }

    private static SharesAtDeathRequest.SharesAtDeathRequestBuilder ninetyFivePercentBase(SubsidiaryWoundUp opcoRoute) {
        return sharesAtDeath(deceased("p1", "Alex", 50, "2026-12-31").build())
                .windUpYear(Year.of(2027))
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .name("HoldCo")
                                .windUp(WindUpYear.builder()
                                        .investments(money("100000"))
                                        .investmentsCostBase(money("40000"))
                                        .subsidiaries(List.of(Subsidiary.builder()
                                                .corporationId(OPCO)
                                                .build()))
                                        .build())
                                .build(),
                        CorporateTaxYear.builder()
                                .id(OPCO)
                                .name("OpCo")
                                .windUp(WindUpYear.builder()
                                        .investments(money("40000"))
                                        .investmentsCostBase(money("100000"))
                                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                .id(COMMON)
                                                .paidUpCapital(money("0"))
                                                .build()))
                                        .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                .corporationId(HOLDCO)
                                                .holdings(List.of(WindUpYear.Holding.builder()
                                                        .shareClassId(COMMON)
                                                        .shares(new BigDecimal("19"))
                                                        .adjustedCostBase(money("0"))
                                                        .build()))
                                                .build()))
                                        .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                                .holderId(PartyId.of("sam"))
                                                .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                                .holdings(List.of(sharesOf("common", "1")))
                                                .build()))
                                        .build())
                                .build()))
                .subsidiariesWoundUp(List.of(opcoRoute))
                .holdings(List.of(holdingOf("p1", "holdco")
                        .sharesAdjustedCostBase(money("140000"))
                        .build()))
                .otherHoldings(List.of(OtherHolding.builder()
                        .corporationId(OPCO)
                        .holderCorporationId(HOLDCO)
                        .payoutShare(Rate.of("0.95"))
                        .build()));
    }

    /**
     * HoldCo owns all of OpCo (cost $60,000; $50,000 cash, $30,000 PUC), bumping $5,000 under s. 88(1)(d), with a term
     * policy on Alex (CSV nil, ACB nil): the route-free death valuation strips the bump on the paid-out route while the
     * request's own in-kind wind-up keeps it; HoldCo's value at death is $50,000 (all gain).
     */
    @Test
    void bumpedSubsidiaryWithPolicyStripsBumpOnAlternateRoute() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(
                                CorporateTaxYear.builder()
                                        .id(HOLDCO)
                                        .name("HoldCo")
                                        .windUp(WindUpYear.builder()
                                                .subsidiaries(List.of(Subsidiary.builder()
                                                        .corporationId(OPCO)
                                                        .payoutShare(Rate.of("1"))
                                                        .propertyDistributed(true)
                                                        .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                                                .investmentsFairMarketValue(money("80000"))
                                                                .investmentsCostAmount(money("60000"))
                                                                .build())
                                                        .bumpDesignated(money("5000"))
                                                        .build()))
                                                .build())
                                        .build(),
                                CorporateTaxYear.builder()
                                        .id(OPCO)
                                        .name("OpCo")
                                        .windUp(WindUpYear.builder()
                                                .cash(money("50000"))
                                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                        .id(COMMON)
                                                        .paidUpCapital(money("30000"))
                                                        .build()))
                                                .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                        .corporationId(HOLDCO)
                                                        .holdings(List.of(WindUpYear.Holding.builder()
                                                                .shareClassId(COMMON)
                                                                .shares(new BigDecimal("100"))
                                                                .adjustedCostBase(money("60000"))
                                                                .build()))
                                                        .build()))
                                                .build())
                                        .build()))
                        .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                .corporationId(HOLDCO)
                                .insuredId(P1)
                                .adjustedCostBasis(money("0"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("0"))
                                .build()))
                        .otherHoldings(List.of(OtherHolding.builder()
                                .corporationId(OPCO)
                                .holderCorporationId(HOLDCO)
                                .payoutShare(Rate.of("1"))
                                .build())));

        assertThat(holdcoHolding(response).proceedsOfDisposition()).isEqualTo(money("50000"));
        assertThat(holdcoHolding(response).capitalGain()).isEqualTo(money("50000"));
    }

    /**
     * HoldCo owns 19 of OpCo's 20 common shares (95%) and Sam owns 1: OpCo pays out $40,000 ($38,000 to HoldCo, $2,000
     * to Sam) on the paid-out route ({@code propertyDistributed = false}); HoldCo realizes its $60,000 investment gain
     * ($15,050 tax less $9,200 refund) while OpCo's −$30,000 CDA nets HoldCo's +$30,000, paying out $132,150
     * non-eligible.
     */
    @Test
    void ninetyFivePercentSubsidiaryPaidOutPaysMinorityAndDistributesRemainder() {
        var response = calculate(ninetyFivePercentBase(SubsidiaryWoundUp.builder()
                .corporationId(OPCO)
                .propertyDistributed(false)
                .build()));

        var wu = requireNonNull(holdcoHolding(response).distributions().windUp());
        assertThat(wu.paidOut()).isEqualTo(money("132150"));
        assertThat(wu.nonEligible()).isEqualTo(money("132150"));
    }

    /**
     * As {@link #ninetyFivePercentSubsidiaryPaidOutPaysMinorityAndDistributesRemainder}, with OpCo's route omitted:
     * because Sam holds 5%, in-kind distribution is unavailable, so the policy chooses {@code propertyDistributed =
     * false} ({@code ITA s. 88(1)(a)}, {@code MOST_TO_HEIRS}) and pays out $132,150.
     */
    @Test
    void ninetyFivePercentSubsidiaryWithRouteOmittedChoosesPaidOut() {
        var response = calculate(ninetyFivePercentBase(
                SubsidiaryWoundUp.builder().corporationId(OPCO).build()));

        assertThat(requireNonNull(holdcoHolding(response).distributions().windUp())
                        .paidOut())
                .isEqualTo(money("132150"));
        var opco = requireNonNull(response.corporations().get(OPCO));
        assertThat(opco.elections()).anySatisfy(e -> {
            assertThat(e.election()).isEqualTo("ITA s. 88(1)(a)");
            assertThat(e.option()).isEqualTo("false");
            assertThat(e.policy()).isEqualTo("MOST_TO_HEIRS");
        });
    }

    /**
     * OpCo holds $30,000 investments (ACB $10,000) and a policy on Alex's life (CSV $10,000, ACB $4,000, proceeds
     * $50,000). Immediately before death, distributing OpCo's policy to HoldCo under s. 88(1)(a)(iii) transfers it at
     * its $4,000 cost amount (s. 248(1) "cost amount" (f)), leaving net cost amount $14,000 and full $16,000 bump on
     * investments (ACB $26,000); HoldCo's wind-up pays $38,440.00 (more than paid-out's $36,880.00), so death value is
     * $38,440.00. Actual wind-up with $50,000 proceeds pays $78,050.00 ($56,000 capital, $22,050 non-eligible).
     */
    @Test
    void subsidiaryPolicyDistributedInKindAtAdjustedCostBasisPreservesBump() {
        var policy = PolicyId.of("policy-on-alex");
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(
                                CorporateTaxYear.builder()
                                        .id(HOLDCO)
                                        .name("HoldCo")
                                        .windUp(WindUpYear.builder()
                                                .subsidiaries(List.of(Subsidiary.builder()
                                                        .corporationId(OPCO)
                                                        .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                                                .investmentsFairMarketValue(money("30000"))
                                                                .investmentsCostAmount(money("10000"))
                                                                .build())
                                                        .build()))
                                                .build())
                                        .build(),
                                CorporateTaxYear.builder()
                                        .id(OPCO)
                                        .name("OpCo")
                                        .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                                .id(policy)
                                                .date(day("2026-06-15"))
                                                .proceeds(money("50000"))
                                                .adjustedCostBasis(money("4000"))
                                                .build()))
                                        .windUp(WindUpYear.builder()
                                                .cash(money("50000"))
                                                .investments(money("30000"))
                                                .investmentsCostBase(money("10000"))
                                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                        .id(COMMON)
                                                        .paidUpCapital(money("0"))
                                                        .build()))
                                                .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                        .corporationId(HOLDCO)
                                                        .holdings(List.of(WindUpYear.Holding.builder()
                                                                .shareClassId(COMMON)
                                                                .shares(new BigDecimal("100"))
                                                                .adjustedCostBase(money("30000"))
                                                                .build()))
                                                        .build()))
                                                .build())
                                        .build()))
                        .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                .corporationId(OPCO)
                                .insuredId(P1)
                                .cashSurrenderValue(money("10000"))
                                .adjustedCostBasis(money("4000"))
                                .lifeInsuranceId(policy)
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("0"))
                                .build()))
                        .otherHoldings(List.of(OtherHolding.builder()
                                .corporationId(OPCO)
                                .holderCorporationId(HOLDCO)
                                .payoutShare(Rate.of("1"))
                                .build())));

        var h = holdcoHolding(response);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("38020"));
        assertThat(h.capitalGain()).isEqualTo(money("38020"));
        var wu = requireNonNull(h.distributions().windUp());
        assertThat(wu.paidOut()).isEqualTo(money("78050"));
        assertThat(wu.capital()).isEqualTo(money("56000"));
        assertThat(wu.nonEligible()).isEqualTo(money("22050"));
        assertThat(requireNonNull(response.deceased().get(P1)).way()).isEqualTo(Way.DOUBLE_TAX);
    }

    /**
     * Wholly-owned OpCo holds bonds worth $40,000 (ACB $100,000) and HoldCo holds investments worth $100,000 (ACB
     * $40,000), route omitted: in-kind (s. 88(1)(a)) nets the $60,000 loss against the $60,000 gain for nil corporate
     * tax and $140,000 payout (vs $134,150 paid out), so {@code MOST_TO_HEIRS} chooses {@code propertyDistributed =
     * true}; value at death is $140,000 (nil gain), and {@code DOUBLE_TAX} wins the tie.
     */
    @Test
    void subsidiaryRouteOmittedChoosesInKindWhenItNetsLossesAgainstParentGains() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 50, "2026-12-31").build())
                        .windUpYear(Year.of(2027))
                        .corporations(List.of(
                                CorporateTaxYear.builder()
                                        .id(HOLDCO)
                                        .name("HoldCo")
                                        .windUp(WindUpYear.builder()
                                                .investments(money("100000"))
                                                .investmentsCostBase(money("40000"))
                                                .subsidiaries(List.of(Subsidiary.builder()
                                                        .corporationId(OPCO)
                                                        .build()))
                                                .build())
                                        .build(),
                                CorporateTaxYear.builder()
                                        .id(OPCO)
                                        .name("OpCo")
                                        .windUp(WindUpYear.builder()
                                                .investments(money("40000"))
                                                .investmentsCostBase(money("100000"))
                                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                        .id(COMMON)
                                                        .paidUpCapital(money("0"))
                                                        .build()))
                                                .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                        .corporationId(HOLDCO)
                                                        .holdings(List.of(WindUpYear.Holding.builder()
                                                                .shareClassId(COMMON)
                                                                .shares(new BigDecimal("1"))
                                                                .adjustedCostBase(money("0"))
                                                                .build()))
                                                        .build()))
                                                .build())
                                        .build()))
                        .subsidiariesWoundUp(List.of(
                                SubsidiaryWoundUp.builder().corporationId(OPCO).build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("140000"))
                                .build()))
                        .otherHoldings(List.of(OtherHolding.builder()
                                .corporationId(OPCO)
                                .holderCorporationId(HOLDCO)
                                .payoutShare(Rate.of("1"))
                                .build())));

        var h = holdcoHolding(response);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("140000"));
        assertThat(h.capitalGain()).isEqualTo(money("0"));
        assertThat(requireNonNull(h.distributions().windUp()).paidOut()).isEqualTo(money("140000"));
        assertThat(requireNonNull(response.deceased().get(P1)).way()).isEqualTo(Way.DOUBLE_TAX);
        var opco = requireNonNull(response.corporations().get(OPCO));
        assertThat(opco.elections()).anySatisfy(e -> {
            assertThat(e.election()).isEqualTo("ITA s. 88(1)(a)");
            assertThat(e.option()).isEqualTo("true");
            assertThat(e.policy()).isEqualTo("MOST_TO_HEIRS");
        });
    }
}
