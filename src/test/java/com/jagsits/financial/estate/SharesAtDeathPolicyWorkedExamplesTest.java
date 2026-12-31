package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.calculate;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.deceased;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.holdingOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.sharesAtDeath;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.windingUp;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.AtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.LifeInsurancePolicy;
import com.jagsits.financial.estate.SharesAtDeathCalculator.PolicyAtDeath;
import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Corporate-owned life insurance at death worked examples from ITA ss. 70(5), (5.3), 84(2), 89(1) "capital dividend
 * account" (d), 129(1), (4), and 148(1), (7), (9): valuation at cash surrender value immediately before death, policy
 * gain on distribution in the value wind-up, policy still in force at wind-up, proceeds invested or spent past cash,
 * per-death policy figures and receipts, and a policy of a corporation closed between two deaths.
 */
class SharesAtDeathPolicyWorkedExamplesTest implements WithAssertions {

    private static final PersonId P1 = PersonId.of("p1");
    private static final PersonId P2 = PersonId.of("p2");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final PolicyId POLICY_ON_ALEX = PolicyId.of("policy-on-alex");

    private static SharesAtDeath.Holding holding(SharesAtDeath response, PersonId person, CorporationId corp) {
        return requireNonNull(
                requireNonNull(response.deceased().get(person)).holdings().get(corp));
    }

    private static CorporateLifeInsurance alexClaim() {
        return CorporateLifeInsurance.builder()
                .id(POLICY_ON_ALEX)
                .date(day("2026-06-15"))
                .proceeds(money("200000"))
                .adjustedCostBasis(money("20000"))
                .build();
    }

    /**
     * HoldCo ($250,000 cash at wind-up, $50,000 PUC) receives $200,000 proceeds on Alex's life (ACB $20,000 -> $180,000
     * CDA credit, CSV $12,000). Immediately before death (s. 70(5.3)), HoldCo held $50,000 cash + $12,000 CSV = $62,000
     * value ($61,000 gain over $1,000 ACB). Wind-up pays $250,000 ($50,000 PUC, $180,000 capital dividend, $20,000
     * non-eligible).
     */
    @Test
    void policyValuedAtCashSurrenderValueImmediatelyBeforeDeath() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(windingUp("holdco", "HoldCo", "250000", "50000")
                                .lifeInsurance(List.of(alexClaim()))
                                .build()))
                        .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                .corporationId(HOLDCO)
                                .insuredId(P1)
                                .cashSurrenderValue(money("12000"))
                                .adjustedCostBasis(money("20000"))
                                .lifeInsuranceId(POLICY_ON_ALEX)
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("1000"))
                                .build())));

        var h = holding(response, P1, HOLDCO);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("62000"));
        assertThat(h.capitalGain()).isEqualTo(money("61000"));
        var wu = requireNonNull(h.distributions().windUp());
        assertThat(wu.paidUpCapital()).isEqualTo(money("50000"));
        assertThat(wu.capital()).isEqualTo(money("180000"));
        assertThat(wu.nonEligible()).isEqualTo(money("20000"));
    }

    /**
     * As {@link #policyValuedAtCashSurrenderValueImmediatelyBeforeDeath}, with CSV $30,000 > ACB $20,000: distributing
     * the policy in the value wind-up realizes $10,000 of s. 148(1) property income (s. 148(7)), causing $5,016.67
     * corporate tax and $3,066.67 NERDTOH refunded in full -> value at death $80,000 − $5,016.67 + $3,066.67 =
     * $78,050.00 ($77,050.00 gain).
     */
    @Test
    void policyGainOnDistributionReducesValueAtDeath() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(windingUp("holdco", "HoldCo", "250000", "50000")
                                .lifeInsurance(List.of(alexClaim()))
                                .build()))
                        .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                .corporationId(HOLDCO)
                                .insuredId(P1)
                                .cashSurrenderValue(money("30000"))
                                .adjustedCostBasis(money("20000"))
                                .lifeInsuranceId(POLICY_ON_ALEX)
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("1000"))
                                .build())));

        var h = holding(response, P1, HOLDCO);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("77350"));
        assertThat(h.capitalGain()).isEqualTo(money("76350"));
    }

    /**
     * Policy on Alex's sister (not at arm's length, s. 251(2)(a)) still in force at wind-up: CSV $30,000 at death (ACB
     * $20,000) -> value at death $78,050 ($77,050 gain); CSV $32,000 at wind-up -> $12,000 s. 148(1) income, $6,020 tax,
     * $3,680 refund -> wind-up pays $79,660 ($50,000 PUC, $29,660 non-eligible). Estate loss $28,050 carries back in
     * full ({@code LOSS_CARRY_BACK}), cutting 2026 final return tax from $3,220.39 to $270.00.
     */
    @Test
    void policyStillInForceAtWindUpUsesDeathCsvForValueAndWindUpCsvForPayout() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .name("HoldCo")
                                .windUp(WindUpYear.builder()
                                        .cash(money("50000"))
                                        .paidUpCapital(money("50000"))
                                        .lifeInsurancePolicies(List.of(WindUpYear.LifeInsurancePolicy.builder()
                                                .cashSurrenderValue(money("32000"))
                                                .adjustedCostBasis(money("20000"))
                                                .build()))
                                        .build())
                                .build()))
                        .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                .corporationId(HOLDCO)
                                .insuredId(P2)
                                .notAtArmsLengthWith(List.of(P1))
                                .cashSurrenderValue(money("30000"))
                                .adjustedCostBasis(money("20000"))
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("1000"))
                                .build())));

        var h = holding(response, P1, HOLDCO);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("77350"));
        assertThat(h.capitalGain()).isEqualTo(money("76350"));
        var wu = requireNonNull(h.distributions().windUp());
        assertThat(wu.paidUpCapital()).isEqualTo(money("50000"));
        assertThat(wu.eligible()).isEqualTo(money("8640"));
        assertThat(wu.nonEligible()).isEqualTo(money("20180"));
        var alex = requireNonNull(response.deceased().get(P1));
        assertThat(alex.way()).isEqualTo(Way.LOSS_CARRY_BACK);
        assertThat(alex.lossCarryBack().capitalLossesTransferred()).isEqualTo(money("27350"));
        assertThat(alex.finalReturnTax()).isEqualTo(money("270"));
    }

    /**
     * $100,000 of the $200,000 proceeds invested at cost ($150,000 cash + $100,000 investments at $100,000 ACB): taking
     * the $200,000 out of cash leaves $38,000 short, taken out of investments at cost ($62,000 investments, $62,000
     * ACB) -> value at death $62,000 ($61,000 gain); wind-up pays $250,000.
     */
    @Test
    void proceedsInvestedAtCostAreBackedOutOfInvestmentsForDeathValue() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .name("HoldCo")
                                .windUp(WindUpYear.builder()
                                        .cash(money("150000"))
                                        .investments(money("100000"))
                                        .investmentsCostBase(money("100000"))
                                        .paidUpCapital(money("50000"))
                                        .build())
                                .lifeInsurance(List.of(alexClaim()))
                                .build()))
                        .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                .corporationId(HOLDCO)
                                .insuredId(P1)
                                .cashSurrenderValue(money("12000"))
                                .adjustedCostBasis(money("20000"))
                                .lifeInsuranceId(POLICY_ON_ALEX)
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("1000"))
                                .build())));

        var h = holding(response, P1, HOLDCO);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("62000"));
        assertThat(h.capitalGain()).isEqualTo(money("61000"));
        assertThat(requireNonNull(h.distributions().windUp()).paidOut()).isEqualTo(money("250000"));
    }

    /**
     * $7,000 of the $200,000 proceeds spent before wind-up ($190,000 cash + $3,000 investments at $3,000 ACB): backing
     * out $200,000 leaves −$10,000 cash + $3,000 investments + $12,000 CSV = $5,000 value at death ($4,000 gain).
     * Wind-up pays $193,000 ($50,000 PUC, $143,000 capital dividend), giving the estate a $45,000 capital gain over its
     * $5,000 cost.
     */
    @Test
    void proceedsExceedingCashAndInvestmentsLeaveNetValueAtDeath() {
        var response =
                calculate(sharesAtDeath(deceased("p1", "Alex", 80, "2026-06-15").build())
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .name("HoldCo")
                                .windUp(WindUpYear.builder()
                                        .cash(money("190000"))
                                        .investments(money("3000"))
                                        .investmentsCostBase(money("3000"))
                                        .paidUpCapital(money("50000"))
                                        .build())
                                .lifeInsurance(List.of(alexClaim()))
                                .build()))
                        .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                                .corporationId(HOLDCO)
                                .insuredId(P1)
                                .cashSurrenderValue(money("12000"))
                                .adjustedCostBasis(money("20000"))
                                .lifeInsuranceId(POLICY_ON_ALEX)
                                .build()))
                        .holdings(List.of(holdingOf("p1", "holdco")
                                .sharesAdjustedCostBase(money("1000"))
                                .build())));

        var h = holding(response, P1, HOLDCO);
        assertThat(h.proceedsOfDisposition()).isEqualTo(money("5000"));
        assertThat(h.capitalGain()).isEqualTo(money("4000"));
        var wu = requireNonNull(h.distributions().windUp());
        assertThat(wu.paidUpCapital()).isEqualTo(money("50000"));
        assertThat(wu.capital()).isEqualTo(money("143000"));
        assertThat(requireNonNull(response.deceased().get(P1))
                        .doubleTax()
                        .estateDisposition()
                        .capitalGain())
                .isEqualTo(money("45000"));
    }

    /**
     * Policy on child's life (not at arm's length with Alex and Sam) with per-death figures: CSV/ACB $10,000 before
     * Alex's death -> HoldCo $110,000, Alex's half $55,000 ($54,950 gain); CSV/ACB $11,000 before Sam's death ->
     * HoldCo $111,000, Sam's half $55,500 ($55,450 gain).
     */
    @Test
    void policyFiguresPerDeathValueEachDeceasedAtTheirOwnDate() {
        var response = calculate(sharesAtDeath(
                        deceased("p1", "Alex", 80, "2026-06-15")
                                .supportsSpouse(true)
                                .build(),
                        deceased("p2", "Sam", 78, "2026-09-15")
                                .supportsSpouse(true)
                                .build())
                .corporations(
                        List.of(windingUp("holdco", "HoldCo", "100000", "100").build()))
                .holdings(List.of(
                        holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build(),
                        holdingOf("p2", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build()))
                .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                        .corporationId(HOLDCO)
                        .insuredId(PersonId.of("c1"))
                        .cashSurrenderValue(money("10000"))
                        .adjustedCostBasis(money("10000"))
                        .notAtArmsLengthWith(List.of(P1, P2))
                        .atDeaths(List.of(PolicyAtDeath.builder()
                                .deceasedId(P2)
                                .cashSurrenderValue(money("11000"))
                                .adjustedCostBasis(money("11000"))
                                .build()))
                        .build())));

        assertThat(holding(response, P1, HOLDCO).proceedsOfDisposition()).isEqualTo(money("55000"));
        assertThat(holding(response, P1, HOLDCO).capitalGain()).isEqualTo(money("54950"));
        assertThat(holding(response, P2, HOLDCO).proceedsOfDisposition()).isEqualTo(money("55500"));
        assertThat(holding(response, P2, HOLDCO).capitalGain()).isEqualTo(money("55450"));
    }

    /**
     * Term policy on Sam's life ($50,000 proceeds received on Sam's Sept 15 death, in HoldCo's $100,000 wind-up cash):
     * Alex's {@code atDeaths} entry has $90,000 cash and no claim row -> Alex's half $45,000 ($44,950 gain). Sam's
     * value reads {@code corporations} and backs out the $50,000 claim -> $50,000, Sam's half $25,000 ($24,950 gain).
     */
    @Test
    void policyReceiptPerDeathBacksOutProceedsOnlyForTheDeathThatReceivedThem() {
        var samPolicy = PolicyId.of("policy-on-sam");
        var response = calculate(sharesAtDeath(
                        deceased("p1", "Alex", 80, "2026-06-15")
                                .supportsSpouse(true)
                                .build(),
                        deceased("p2", "Sam", 78, "2026-09-15")
                                .supportsSpouse(true)
                                .build())
                .corporations(List.of(windingUp("holdco", "HoldCo", "100000", "100")
                        .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                .id(samPolicy)
                                .date(day("2026-09-15"))
                                .proceeds(money("50000"))
                                .adjustedCostBasis(money("0"))
                                .build()))
                        .build()))
                .holdings(List.of(
                        holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build(),
                        holdingOf("p2", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build()))
                .atDeaths(List.of(AtDeath.builder()
                        .deceasedId(P1)
                        .windUpYear(Year.of(2026))
                        .corporations(List.of(
                                windingUp("holdco", "HoldCo", "90000", "100").build()))
                        .build()))
                .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                        .corporationId(HOLDCO)
                        .insuredId(P2)
                        .notAtArmsLengthWith(List.of(P1))
                        .lifeInsuranceId(samPolicy)
                        .adjustedCostBasis(money("0"))
                        .build())));

        assertThat(holding(response, P1, HOLDCO).proceedsOfDisposition()).isEqualTo(money("45000"));
        assertThat(holding(response, P1, HOLDCO).capitalGain()).isEqualTo(money("44950"));
        assertThat(holding(response, P2, HOLDCO).proceedsOfDisposition()).isEqualTo(money("25000"));
        assertThat(holding(response, P2, HOLDCO).capitalGain()).isEqualTo(money("24950"));
    }

    /**
     * OpCo (wound up into HoldCo between Alex's Feb 1 death and Sam's Oct 1 death, so given only on Alex's
     * {@code atDeaths} entry) owns a policy on Alex's life ($5,000 CSV/ACB, $50,000 proceeds in OpCo's $80,000 cash):
     * before Alex's death OpCo held $35,000 + HoldCo's $60,000 = $95,000 -> Alex's half $47,500 ($47,450 gain). Before
     * Sam's death HoldCo alone holds $100,000 -> Sam's half $50,000 ($49,950 gain).
     */
    @Test
    void policyOfCorporationClosedBetweenDeathsValuesOnlyTheFirstDeath() {
        var response = calculate(sharesAtDeath(
                        deceased("p1", "Alex", 80, "2026-02-01")
                                .supportsSpouse(true)
                                .build(),
                        deceased("p2", "Sam", 78, "2026-10-01")
                                .supportsSpouse(true)
                                .build())
                .corporations(
                        List.of(windingUp("holdco", "HoldCo", "100000", "100").build()))
                .holdings(List.of(
                        holdingOf("p1", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build(),
                        holdingOf("p2", "holdco")
                                .payoutShare(Rate.of("0.5"))
                                .sharesAdjustedCostBase(money("50"))
                                .build()))
                .atDeaths(List.of(AtDeath.builder()
                        .deceasedId(P1)
                        .windUpYear(Year.of(2026))
                        .corporations(List.of(
                                CorporateTaxYear.builder()
                                        .id(OPCO)
                                        .name("OpCo")
                                        .windUp(WindUpYear.builder()
                                                .cash(money("80000"))
                                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                                        .id(ShareClassId.of("common"))
                                                        .paidUpCapital(money("100"))
                                                        .build()))
                                                .shareholders(List.of(WindUpYear.Shareholder.builder()
                                                        .corporationId(HOLDCO)
                                                        .holdings(List.of(WindUpYear.Holding.builder()
                                                                .shareClassId(ShareClassId.of("common"))
                                                                .shares(new BigDecimal("100"))
                                                                .adjustedCostBase(money("100"))
                                                                .build()))
                                                        .build()))
                                                .build())
                                        .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                                .id(POLICY_ON_ALEX)
                                                .date(day("2026-02-01"))
                                                .proceeds(money("50000"))
                                                .adjustedCostBasis(money("5000"))
                                                .build()))
                                        .build(),
                                CorporateTaxYear.builder()
                                        .id(HOLDCO)
                                        .name("HoldCo")
                                        .windUp(WindUpYear.builder()
                                                .cash(money("60000"))
                                                .paidUpCapital(money("100"))
                                                .subsidiaries(List.of(Subsidiary.builder()
                                                        .corporationId(OPCO)
                                                        .build()))
                                                .build())
                                        .build()))
                        .build()))
                .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                        .corporationId(OPCO)
                        .insuredId(P1)
                        .cashSurrenderValue(money("5000"))
                        .adjustedCostBasis(money("5000"))
                        .lifeInsuranceId(POLICY_ON_ALEX)
                        .build())));

        assertThat(holding(response, P1, HOLDCO).proceedsOfDisposition()).isEqualTo(money("47500"));
        assertThat(holding(response, P1, HOLDCO).capitalGain()).isEqualTo(money("47450"));
        assertThat(holding(response, P2, HOLDCO).proceedsOfDisposition()).isEqualTo(money("50000"));
        assertThat(holding(response, P2, HOLDCO).capitalGain()).isEqualTo(money("49950"));
    }
}
