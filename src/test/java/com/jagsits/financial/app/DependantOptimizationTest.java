package com.jagsits.financial.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.optimization.OptimizationEngine;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptimizationRequest;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsRequest;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verifies Dependants Slice 5 optimizer decisions: {@code RESP_CONTRIBUTION} (none, regular annual CESG, CESG
 * catch-up), {@code RESP_EAP_DRAWDOWN} (MANUAL, LOW_INCOME, FULL_ROOM), and {@code CHILD_GIFT} (annual parental gifts
 * to a child dependant's account), plus {@code KnownDecisionReferences} validation.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class DependantOptimizationTest {

    @Autowired
    OptimizationEngine optimizer;

    @Autowired
    JsonMapper json;

    @Test
    void optionsOffersRespContributionRespEapDrawdownAndChildGift() {
        var plan = json.readValue(familyPlanJson(), ProjectionRequest.class);
        var options = json.valueToTree(
                optimizer.options(OptionsRequest.builder().plan(plan).build()));

        var respContribOffer = findOffer(options, "RESP_CONTRIBUTION");
        assertThat(respContribOffer.get("values").get("accountId").asString()).isEqualTo("resp");
        assertThat(strings(respContribOffer.get("values").get("modes")))
                .containsExactly("ANNUAL_CESG", "CESG_CATCH_UP");
        assertThat(strings(respContribOffer.get("own").get("modes"))).containsExactly("NONE");

        var respEapOffer = findOffer(options, "RESP_EAP_DRAWDOWN");
        assertThat(respEapOffer.get("values").get("accountId").asString()).isEqualTo("resp");
        assertThat(strings(respEapOffer.get("values").get("policies"))).containsExactly("LOW_INCOME", "FULL_ROOM");
        assertThat(strings(respEapOffer.get("own").get("policies"))).containsExactly("MANUAL");

        var childGiftOffer = findOffer(options, "CHILD_GIFT");
        assertThat(childGiftOffer.get("values").get("accountId").asString()).isEqualTo("kid-sav");
        assertThat(monies(childGiftOffer.get("values").get("amounts")))
                .containsExactly(Money.of(2_500), Money.of(5_000), Money.of(10_000), Money.of(25_000));
        assertThat(monies(childGiftOffer.get("own").get("amounts"))).containsExactly(Money.ZERO);
    }

    @Test
    void respContributionSearchPrefersCesgCatchUpOverAnnualAndNone() {
        var request = optimizationRequest(
                familyPlanJson().replace("\"eapDrawdown\": \"MANUAL\"", "\"eapDrawdown\": \"FULL_ROOM\""), """
                [
                  { "_type": "RESP_CONTRIBUTION", "accountId": "resp", "modes": ["ANNUAL_CESG", "CESG_CATCH_UP"] }
                ]
                """);

        var response = json.valueToTree(optimizer.optimize(request));

        // Kid born 2016 has unused CESG carry-forward room in 2026: CESG_CATCH_UP earns $1,000/yr grant vs $500/yr
        // under ANNUAL_CESG and $0 under NONE.
        assertThat(response.get("runs").asInt()).isEqualTo(3);
        var chosen = response.get("best").get("choices").get(0);
        assertThat(strings(chosen.get("modes"))).containsExactly("CESG_CATCH_UP");
        assertThat(Money.of(response.get("best").get("amount").asString()))
                .isGreaterThan(Money.of(response.get("plan").get("amount").asString()));
    }

    @Test
    void respEapDrawdownSearchComparesSchoolYearDrawdownPolicies() {
        var request = optimizationRequest(schoolRespPlanJson(), """
                [
                  { "_type": "RESP_EAP_DRAWDOWN", "accountId": "resp", "policies": ["LOW_INCOME", "FULL_ROOM"] }
                ]
                """);

        var response = json.valueToTree(optimizer.optimize(request));

        // Drawing EAPs while Kid is a low-income student avoids AIP 20% penalty / higher parent tax vs MANUAL.
        assertThat(response.get("runs").asInt()).isEqualTo(3);
        assertThat(Money.of(response.get("best").get("amount").asString()))
                .isGreaterThan(Money.of(response.get("plan").get("amount").asString()));
    }

    @Test
    void childGiftSearchSplitsInvestmentIncomeToAdultChildInLowerBracket() {
        var request = optimizationRequest(adultChildGiftPlanJson(), """
                [
                  { "_type": "CHILD_GIFT", "accountId": "kid-sav", "amounts": [10000, 25000] }
                ]
                """);

        var response = json.valueToTree(optimizer.optimize(request));

        // Adult child pays 0% tax on savings interest under BPA (no attribution); high-bracket parent saves tax by
        // gifting $25,000/yr into kid-sav.
        assertThat(response.get("runs").asInt()).isEqualTo(3);
        var chosen = response.get("best").get("choices").get(0);
        assertThat(monies(chosen.get("amounts"))).containsExactly(Money.of(25_000));
        assertThat(Money.of(response.get("best").get("amount").asString()))
                .isGreaterThan(Money.of(response.get("plan").get("amount").asString()));
    }

    @Test
    void validationRejectsNonRespForRespDecisionsAndTaxpayerAccountForChildGift() {
        assertThatThrownBy(() -> optimizer.optimize(optimizationRequest(familyPlanJson(), """
                        [ { "_type": "RESP_CONTRIBUTION", "accountId": "cash", "modes": ["ANNUAL_CESG"] } ]
                        """)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("must name an RESP in the plan");

        assertThatThrownBy(() -> optimizer.optimize(optimizationRequest(familyPlanJson(), """
                        [ { "_type": "RESP_EAP_DRAWDOWN", "accountId": "cash", "policies": ["LOW_INCOME"] } ]
                        """)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("must name an RESP in the plan");

        assertThatThrownBy(() -> optimizer.optimize(optimizationRequest(familyPlanJson(), """
                        [ { "_type": "CHILD_GIFT", "accountId": "cash", "amounts": [5000] } ]
                        """)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("must name a child dependant's account in the plan");
    }

    private OptimizationRequest optimizationRequest(String planJson, String variablesJson) {
        String body = """
                {
                  "plan": %s,
                  "variables": %s,
                  "goal": "MOST_TO_HEIRS"
                }
                """.formatted(planJson, variablesJson);
        return json.readValue(body, OptimizationRequest.class);
    }

    private static JsonNode findOffer(JsonNode options, String type) {
        for (var offer : options.get("variables")) {
            if (type.equals(offer.get("values").get("_type").asString())) {
                return offer;
            }
        }
        throw new AssertionError("No offer of type " + type);
    }

    private static List<String> strings(JsonNode array) {
        var result = new ArrayList<String>();
        for (var node : array) {
            result.add(node.asString());
        }
        return result;
    }

    private static List<Money> monies(JsonNode array) {
        var result = new ArrayList<Money>();
        for (var node : array) {
            result.add(Money.of(node.asString()));
        }
        return result;
    }

    private static String familyPlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2036-01-01",
                      "lifeExpectancy": 58
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2016-05-01",
                      "school": [
                        { "from": "2034-09", "to": "2035-04", "attendance": "FULL_TIME", "tuition": 8000 },
                        { "from": "2035-09", "to": "2036-04", "attendance": "FULL_TIME", "tuition": 8000 }
                      ]
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 200000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RESP",
                      "id": "resp",
                      "ownerId": "alex",
                      "beneficiaryIds": ["kid"],
                      "eapDrawdown": "MANUAL",
                      "unusedCesgRoomByBeneficiary": { "kid": 2000 },
                      "holdings": { "_type": "SUMMARY", "balance": 0, "annualReturnRate": 0.05 }
                    },
                    {
                      "_type": "SAVINGS",
                      "id": "kid-sav",
                      "ownerId": "kid",
                      "balance": 0,
                      "annualReturnRate": 0.05
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "sal",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 150000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex"
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "savingsReturnRate": 0.05,
                    "annualReturnRate": 0.05
                  }
                }
                """;
    }

    private static String schoolRespPlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1975-01-01",
                      "retirementDate": "2031-01-01",
                      "lifeExpectancy": 56
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2008-05-01",
                      "school": [
                        { "from": "2026-09", "to": "2027-04", "attendance": "FULL_TIME", "tuition": 6000 },
                        { "from": "2027-09", "to": "2028-04", "attendance": "FULL_TIME", "tuition": 6000 },
                        { "from": "2028-09", "to": "2029-04", "attendance": "FULL_TIME", "tuition": 6000 },
                        { "from": "2029-09", "to": "2030-04", "attendance": "FULL_TIME", "tuition": 6000 }
                      ]
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 100000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RESP",
                      "id": "resp",
                      "ownerId": "alex",
                      "beneficiaryIds": ["kid"],
                      "openedYear": 1996,
                      "eapDrawdown": "MANUAL",
                      "grantBalance": 7200,
                      "accumulatedIncomeBalance": 25000,
                      "lifetimeContributionsByBeneficiary": { "kid": 36000 },
                      "holdings": { "_type": "SUMMARY", "balance": 68200, "annualReturnRate": 0.05 }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "sal",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 200000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex"
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "annualReturnRate": 0.05
                  }
                }
                """;
    }

    private static String adultChildGiftPlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1975-01-01",
                      "retirementDate": "2031-01-01",
                      "lifeExpectancy": 56
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2006-05-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "SAVINGS",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 200000,
                      "annualReturnRate": 0.05,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "SAVINGS",
                      "id": "kid-sav",
                      "ownerId": "kid",
                      "balance": 0,
                      "annualReturnRate": 0.05
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "sal",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 250000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex"
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "savingsReturnRate": 0.05,
                    "annualReturnRate": 0.05
                  }
                }
                """;
    }
}
