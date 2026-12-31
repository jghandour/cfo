package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A wind-up's policies disposed of once, by the first corporation up the chain not distributing its property to its
 * parent under s. 88(1). Worked by hand: a $10,000 cash surrender value on a $4,000 basis, so $6,000 of s. 148(1)
 * income for whichever disposes of it.
 */
class PoliciesOnTheWindingUpTest implements WithAssertions {

    /** Low and Mid each distribute their property in kind to their parent; Top winds up to its holders (s. 84(2)). */
    private static final String CHAIN = """
            {"year": 2026, "corporations": [
              {"id": "top", "name": "Top", "windUp": {"cash": 1000,
                "subsidiaries": [{"corporationId": "mid", "payoutShare": 1, "propertyDistributed": true}]}},
              {"id": "mid", "name": "Mid", "windUp": {"cash": 2000,
                "subsidiaries": [{"corporationId": "low", "payoutShare": 1, "propertyDistributed": true}],
                "shareholders": [{"corporationId": "top", "holdings": [{"shares": 1}]}]}},
              {"id": "low", "name": "Low", "investmentIncome": {"interest": 100}, "windUp": {"cash": 3000,
                "lifeInsurancePolicies": [{"cashSurrenderValue": 10000, "adjustedCostBasis": 4000}],
                "shareholders": [{"corporationId": "mid", "holdings": [{"shares": 1}]}]}}
            ]}
            """;

    /** OpCo sells what it has and distributes the money on its winding-up into HoldCo (s. 88(1), not in kind). */
    private static final String SOLD = """
            {"year": 2026, "corporations": [
              {"id": "holdco", "name": "HoldCo", "windUp": {
                "subsidiaries": [{"corporationId": "opco", "payoutShare": 1}]}},
              {"id": "opco", "name": "OpCo", "windUp": {"distributedOnWindingUp": true,
                "lifeInsurancePolicies": [{"cashSurrenderValue": 10000, "adjustedCostBasis": 4000,
                  "fairMarketValue": 50000}],
                "shareholders": [{"corporationId": "holdco", "holdings": [{"shares": 1}]}]}}
            ]}
            """;

    @Test
    void upAChainOfParentsTakingItsPropertyItPassesAtItsValueCountedAtItsBasisAndTheFirstThatDoesntDisposesOfIt()
            throws Exception {
        var request = request(CHAIN);
        var all = request.getCorporations();
        var withIncome = PoliciesOnTheWindingUp.withIncome(request);

        // Low distributes it to Mid at its $10,000 value, its net cost amount counting it at its $4,000 basis; Mid
        // passes it on with Low's payout; Top distributes it to its holders at its value, its $6,000 excess its income.
        assertThat(PoliciesOnTheWindingUp.distributed(year(request, "low"), all))
                .isEqualTo(Money.of(10000));
        assertThat(PoliciesOnTheWindingUp.excessHeld(year(request, "low"), all)).isEqualTo(Money.of(6000));
        assertThat(PoliciesOnTheWindingUp.distributed(year(request, "mid"), all))
                .isEqualTo(Money.ZERO);
        assertThat(PoliciesOnTheWindingUp.excessHeld(year(request, "mid"), all)).isEqualTo(Money.of(6000));
        assertThat(PoliciesOnTheWindingUp.distributed(year(request, "top"), all))
                .isEqualTo(Money.ZERO);
        assertThat(income(withIncome, "low")).isEqualTo(Money.ZERO);
        assertThat(income(withIncome, "mid")).isEqualTo(Money.ZERO);
        assertThat(income(withIncome, "top")).isEqualTo(Money.of(6000));
    }

    @Test
    void woundUpIntoItsParentNotInKindItSurrendersItForItsCashSurrenderValueNotItsFairMarketValue() throws Exception {
        var request = request(SOLD);
        var all = request.getCorporations();

        // OpCo turns its property into money (s. 88(1)(a) reaches only the money distributed): the policy's surrender
        // pays its $10,000 cash surrender value (s. 148(9) "proceeds of the disposition" (a)), whatever it's worth.
        assertThat(PoliciesOnTheWindingUp.distributed(year(request, "opco"), all))
                .isEqualTo(Money.of(10000));
        assertThat(income(PoliciesOnTheWindingUp.withIncome(request), "opco")).isEqualTo(Money.of(6000));
        assertThat(income(PoliciesOnTheWindingUp.withIncome(request), "holdco")).isEqualTo(Money.ZERO);
    }

    @Test
    void distributedToItsHoldersUnderSection84ItIsItsFairMarketValueAndNoLossBelowItsBasis() throws Exception {
        var request = request(CHAIN.replace(
                "\"cashSurrenderValue\": 10000, \"adjustedCostBasis\": 4000",
                "\"cashSurrenderValue\": 3000, \"adjustedCostBasis\": 4000, \"fairMarketValue\": 5000"));
        var all = request.getCorporations();

        // Passed up at its $5,000 value; Top distributes it at that value (s. 84(2)(a)); s. 148(7)'s proceeds are at
        // least the basis, so no income and no loss.
        assertThat(PoliciesOnTheWindingUp.distributed(year(request, "low"), all))
                .isEqualTo(Money.of(5000));
        assertThat(PoliciesOnTheWindingUp.excessHeld(year(request, "low"), all)).isEqualTo(Money.of(1000));
        assertThat(PoliciesOnTheWindingUp.distributed(year(request, "top"), all))
                .isEqualTo(Money.ZERO);
        assertThat(income(PoliciesOnTheWindingUp.withIncome(request), "top")).isEqualTo(Money.ZERO);
    }

    @Test
    void distributedToAContinuingParentPassedAtCostAmountWithoutIncome() throws Exception {
        var request = request("""
                {"year": 2026, "corporations": [
                  {"id": "holdco", "name": "HoldCo",
                    "subsidiaryDistributions": [{"corporationId": "opco", "distributionDate": "2026-12-31"}]},
                  {"id": "opco", "name": "OpCo", "windUp": {"cash": 50000,
                    "lifeInsurancePolicies": [{"cashSurrenderValue": 10000, "adjustedCostBasis": 4000,
                      "fairMarketValue": 50000}],
                    "shareClasses": [{"id": "common", "issuedShares": 100}],
                    "shareholders": [{"corporationId": "holdco", "holdings": [{"shareClassId": "common", "shares": 100}]}]}}
                ]}
                """);
        var all = request.getCorporations();
        var opco = year(request, "opco");

        assertThat(PoliciesOnTheWindingUp.passesToParent(opco, all)).isTrue();
        assertThat(PoliciesOnTheWindingUp.distributed(opco, all)).isEqualTo(Money.ZERO);
        assertThat(income(PoliciesOnTheWindingUp.withIncome(request), "opco")).isEqualTo(Money.ZERO);
    }

    @Test
    void subsidiaryDistributionFromNonParentStillDisposesPoliciesUnderSection84() throws Exception {
        var request = request("""
                {"year": 2026, "corporations": [
                  {"id": "other", "name": "OtherCo",
                    "subsidiaryDistributions": [{"corporationId": "opco", "distributionDate": "2026-12-30"}]},
                  {"id": "opco", "name": "OpCo", "windUp": {"cash": 1000,
                    "lifeInsurancePolicies": [{"cashSurrenderValue": 10000, "adjustedCostBasis": 4000,
                      "fairMarketValue": 50000}]}}
                ]}
                """);
        var all = request.getCorporations();
        var opco = year(request, "opco");

        assertThat(PoliciesOnTheWindingUp.passesToParent(opco, all)).isFalse();
        assertThat(PoliciesOnTheWindingUp.distributed(opco, all)).isEqualTo(Money.of(50000));
        assertThat(income(PoliciesOnTheWindingUp.withIncome(request), "opco")).isEqualTo(Money.of(6000));
    }

    /**
     * ITA s. 148(1) / s. 56(1)(j): life insurance policy disposition gains are Subdivision d other income, excluded from
     * s. 129(4) aggregate investment income (Schedule 7 lines 032/092; no 10 2/3% ART or 30 2/3% NERDTOH, receiving 13%
     * GRR and 72% GRIP addition — 26.5% combined in Ontario), included in s. 125(7)(c)(ii) AAII (line 715/745) and
     * Schedule 7 Part 6 line 520 (without being taxed as PSB income on T2 line 432).
     */
    @Test
    void lifeInsurancePolicyIncomeIsExcludedFromAiiIncludedInAaiiAndTaxedAtGeneralRate() throws Exception {
        var req = request("""
                {"year": 2026, "corporations": [
                  {"id": "opco", "name": "OpCo",
                   "investmentIncome": {"lifeInsurancePolicyIncome": 100000}}
                ]}
                """);
        var tax = CorporateTaxTestUtils.calculate(req).corporations().get(CorporationId.of("opco"));

        assertThat(tax.schedule7().propertyIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.schedule7().aggregateInvestmentIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.schedule7().adjustedPropertyIncome()).isEqualTo(Money.of(100_000));
        assertThat(tax.schedule7().adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(100_000));
        assertThat(tax.schedule7().personalServicesBusinessIncome()).isEqualTo(Money.of(100_000));
        assertThat(tax.federal().personalServicesBusinessIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.federal().refundableInvestmentTax()).isEqualTo(Money.ZERO);
        assertThat(tax.federal().generalTaxReduction()).isEqualTo(Money.of(13_000));
        assertThat(tax.federal().total()).isEqualTo(Money.of(15_000));
        assertThat(tax.provincial().total()).isEqualTo(Money.of(11_500));
        assertThat(tax.nonEligibleRdtoh().additions()).isEqualTo(Money.ZERO);
        assertThat(tax.grip().additions()).isEqualTo(Money.of(72_000));
    }

    private static CorporateTaxRequest request(String json) throws Exception {
        return Json.mapper().readValue(json, CorporateTaxRequest.class);
    }

    private static CorporateTaxYear year(CorporateTaxRequest request, String id) {
        return CorporateTaxYear.get(request.getCorporations(), CorporationId.of(id));
    }

    /** Its s. 148(1) income, a property source of its own. */
    private static Money income(CorporateTaxRequest request, String id) {
        return year(request, id).getInvestmentIncome().getLifeInsurancePolicyIncome();
    }
}
