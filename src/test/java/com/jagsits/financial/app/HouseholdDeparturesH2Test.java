package com.jagsits.financial.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.YearProjection;
import java.time.Year;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verifies Household Departures H2: household debts passing with property or repaid by a leaving estate (ITA s.
 * 20(1)(c)(i)), FHSA non-spouse beneficiary distributions taxed on the beneficiary's T1 line 12906 or estate T3 line 12
 * (ITA s. 146.6(14)), and RRSP/RRIF transfers to financially dependent children (ITA ss. 146(1), 146(8.9), 60(l)).
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class HouseholdDeparturesH2Test {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    PlanNormalizer normalizer;

    @Autowired
    JsonMapper json;

    @Test
    void securedDebtPassesWithPropertyToSurvivingSpouseAndCarryingChargesFollow() {
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 66
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "sam",
                      "name": "Sam",
                      "birthDate": "1962-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 66
                    }
                  ],
                  "relationships": [
                    { "_type": "UNION", "type": "MARRIED", "personIds": ["alex", "sam"], "startDate": "1990-01-01" }
                  ],
                  "supporterIds": [],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "coOwnerId": "sam",
                      "balance": 100000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    }
                  ],
                  "properties": [
                    {
                      "id": "rental",
                      "name": "Rental",
                      "type": "RENTAL",
                      "ownerId": "alex",
                      "value": 400000,
                      "adjustedCostBase": 400000
                    }
                  ],
                  "debts": [
                    {
                      "id": "heloc",
                      "type": "HELOC",
                      "ownerId": "alex",
                      "securedByPropertyId": "rental",
                      "balance": 100000,
                      "interestRate": 0.06,
                      "frequency": "MONTHLY",
                      "interestDeductible": true
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "OTHER",
                      "id": "sam-inc",
                      "personId": "sam",
                      "amount": { "_type": "FIXED", "value": 80000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": { "ageBasisPersonId": "sam" },
                  "assumptions": { "inflationRate": 0, "chequingReturnRate": 0, "annualReturnRate": 0 }
                }
                """;

        var proj = project(plan);
        var y2027 = json.valueToTree(year(proj, 2027));
        // Alex died in 2026; Sam inherited the rental property and HELOC, so Sam deducts the full $6,000 of 2027
        // deductible interest on line 22100 (carryingCharges) instead of it being lost on Alex's dead return.
        var samTax2027 = y2027.get("household").get("taxes").get("sam").get("nominal");
        assertThat(Money.of(samTax2027.get("carryingCharges").asString())).isEqualTo(Money.of(6_000));
    }

    @Test
    void unsecuredDebtAtLeavingEstateComesOffAfterTaxEstate() {
        String base = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 66
                    },
                    {
                      "_type": "TAXPAYER",
                      "id": "sam",
                      "name": "Sam",
                      "birthDate": "1962-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 66
                    }
                  ],
                  "relationships": [
                    {
                      "_type": "UNION",
                      "type": "MARRIED",
                      "personIds": ["alex", "sam"],
                      "startDate": "1990-01-01",
                      "endDate": "2022-06-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "sam-cash",
                      "ownerId": "sam",
                      "balance": 50000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "SAVINGS",
                      "id": "alex-sav",
                      "ownerId": "alex",
                      "balance": 100000,
                      "annualReturnRate": 0
                    }
                  ],
                  "debts": %s,
                  "budget": { "ageBasisPersonId": "sam" },
                  "assumptions": { "inflationRate": 0, "chequingReturnRate": 0, "annualReturnRate": 0 }
                }
                """;

        var withoutDebt = project(String.format(base, "[]"));
        var withDebt = project(String.format(base, """
                [
                  {
                    "id": "loan",
                    "type": "LOAN",
                    "ownerId": "alex",
                    "balance": 40000,
                    "interestRate": 0,
                    "frequency": "YEARLY"
                  }
                ]
                """));

        var estateWithout = json.valueToTree(withoutDebt)
                .get("summary")
                .get("estates")
                .get(0)
                .get("nominal");
        var estateWith =
                json.valueToTree(withDebt).get("summary").get("estates").get(0).get("nominal");
        Money afterWithout = Money.of(estateWithout.get("afterTaxEstate").asString());
        Money afterWith = Money.of(estateWith.get("afterTaxEstate").asString());
        assertThat(afterWithout.minus(afterWith)).isEqualTo(Money.of(40_000));

        // The loan left with Alex's estate and is zero on Sam's surviving household books in 2026 and 2027.
        var y2026 = json.valueToTree(year(withDebt, 2026));
        var y2027 = json.valueToTree(year(withDebt, 2027));
        assertThat(Money.of(y2026.get("nominal").get("debts").asString())).isEqualTo(Money.ZERO);
        assertThat(Money.of(y2027.get("nominal").get("debts").asString())).isEqualTo(Money.ZERO);
    }

    @Test
    void fhsaPassingToEstateIsTaxedOnEstateT3AndReducesAfterTaxEstate() {
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 36
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 20000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "FHSA",
                      "id": "fhsa",
                      "ownerId": "alex",
                      "holdings": { "_type": "SUMMARY", "balance": 30000, "annualReturnRate": 0 }
                    }
                  ],
                  "budget": { "ageBasisPersonId": "alex" },
                  "assumptions": { "inflationRate": 0, "chequingReturnRate": 0, "annualReturnRate": 0 }
                }
                """;

        var proj = project(plan);
        var tree = json.valueToTree(proj);
        var alexTax = json.valueToTree(year(proj, 2026))
                .get("household")
                .get("taxes")
                .get("alex")
                .get("nominal");
        assertThat(alexTax.get("income").get("fhsaIncome")).isNull();
        assertThat(alexTax.get("income").get("fhsaOtherIncome")).isNull();

        var estate = tree.get("summary").get("estates").get(0).get("nominal");
        var estateReturn = estate.get("estateReturn");
        assertThat(estateReturn).isNotNull();
        Money estateTax = Money.of(estateReturn.get("totalTax").asString());
        assertThat(estateTax).isGreaterThan(Money.of(5_000));

        // End-of-plan afterTaxEstate reflects the estate T3 tax on the $30,000 FHSA without double-counting principal.
        var milestones = tree.get("summary").get("milestones");
        var end = milestones.get(milestones.size() - 1).get("nominal");
        Money total = Money.of(end.get("total").asString());
        Money probate = Money.of(estate.get("probate").get("tax").asString());
        Money afterTaxEstate = Money.of(end.get("afterTaxEstate").asString());
        assertThat(afterTaxEstate).isEqualTo(total.minus(probate).minus(estateTax));
    }

    @Test
    void fhsaWithNamedChildBeneficiaryIsTaxedOnChildsReturnLine12906() {
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1985-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 41
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2012-06-01"
                    }
                  ],
                  "relationships": [
                    { "_type": "PARENT", "parentId": "alex", "childId": "kid" }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 20000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "FHSA",
                      "id": "fhsa",
                      "ownerId": "alex",
                      "beneficiaryId": "kid",
                      "holdings": { "_type": "SUMMARY", "balance": 25000, "annualReturnRate": 0 }
                    }
                  ],
                  "budget": { "ageBasisPersonId": "alex" },
                  "assumptions": { "inflationRate": 0, "chequingReturnRate": 0, "annualReturnRate": 0 }
                }
                """;

        var proj = project(plan);
        var tree = json.valueToTree(proj);
        var y2026 = json.valueToTree(year(proj, 2026));
        var alexTax = y2026.get("household").get("taxes").get("alex").get("nominal");
        assertThat(alexTax.get("income").get("fhsaOtherIncome")).isNull();
        assertThat(tree.get("summary").get("estates").get(0).get("nominal").get("estateReturn"))
                .isNull();

        var kidTax = y2026.get("household").get("dependantTaxes").get("kid").get("nominal");
        assertThat(Money.of(kidTax.get("income").get("fhsaOtherIncome").asString()))
                .isEqualTo(Money.of(25_000));
        assertThat(Money.of(kidTax.get("totalTax").asString())).isGreaterThan(Money.ZERO);
    }

    @Test
    void rrspLeftToDependentChildTaxesChildAndRollsOverTaxFreeForInfirmChild() {
        String nonInfirm = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 46
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2014-03-01"
                    }
                  ],
                  "relationships": [
                    { "_type": "PARENT", "parentId": "alex", "childId": "kid" }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 20000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RRSP",
                      "id": "rrsp",
                      "ownerId": "alex",
                      "beneficiaryId": "kid",
                      "holdings": { "_type": "SUMMARY", "balance": 40000, "annualReturnRate": 0 }
                    }
                  ],
                  "budget": { "ageBasisPersonId": "alex" },
                  "assumptions": { "inflationRate": 0, "chequingReturnRate": 0, "annualReturnRate": 0 }
                }
                """;

        var projNonInfirm = project(nonInfirm);
        var y2026 = json.valueToTree(year(projNonInfirm, 2026));
        var alexTax = y2026.get("household").get("taxes").get("alex").get("nominal");
        assertThat(Money.of(alexTax.get("income").get("rrspIncome").asString())).isEqualTo(Money.ZERO);
        var kidTax = y2026.get("household").get("dependantTaxes").get("kid").get("nominal");
        assertThat(Money.of(kidTax.get("income").get("rrspIncome").asString())).isEqualTo(Money.of(40_000));
        assertThat(Money.of(kidTax.get("totalTax").asString())).isGreaterThan(Money.ZERO);

        String infirmWithRrsp = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1975-01-01",
                      "retirementDate": "2026-01-01",
                      "lifeExpectancy": 51
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2000-03-01",
                      "infirm": true
                    }
                  ],
                  "relationships": [
                    { "_type": "PARENT", "parentId": "alex", "childId": "kid" }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 20000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RRSP",
                      "id": "rrsp",
                      "ownerId": "alex",
                      "beneficiaryId": "kid",
                      "holdings": { "_type": "SUMMARY", "balance": 40000, "annualReturnRate": 0 }
                    },
                    {
                      "_type": "RRSP",
                      "id": "kid-rrsp",
                      "ownerId": "kid",
                      "holdings": { "_type": "SUMMARY", "balance": 0, "annualReturnRate": 0 }
                    }
                  ],
                  "budget": { "ageBasisPersonId": "alex" },
                  "assumptions": { "inflationRate": 0, "chequingReturnRate": 0, "annualReturnRate": 0 }
                }
                """;

        var projInfirm = project(infirmWithRrsp);
        var y2026Infirm = json.valueToTree(year(projInfirm, 2026));
        var alexTaxInfirm =
                y2026Infirm.get("household").get("taxes").get("alex").get("nominal");
        assertThat(Money.of(alexTaxInfirm.get("income").get("rrspIncome").asString()))
                .isEqualTo(Money.ZERO);
        // Under s. 60(l), the $40,000 transfers tax-free directly into the infirm child's RRSP.
        var kidRrsp =
                y2026Infirm.get("household").get("accounts").get("kid-rrsp").get("nominal");
        assertThat(Money.of(kidRrsp.get("closing").asString())).isEqualTo(Money.of(40_000));
        assertThat(y2026Infirm.get("household").get("dependantTaxes")).isNull();
    }

    private ProjectionEngine.ProjectionResponse project(String planJson) {
        var raw = json.readValue(planJson, ProjectionRequest.class);
        normalizer.validate(raw);
        return engine.project(normalizer.normalize(raw).value(), false);
    }

    private static YearProjection year(ProjectionEngine.ProjectionResponse response, int year) {
        return response.years().stream()
                .filter(y -> y.year().equals(Year.of(year)))
                .findFirst()
                .orElseThrow();
    }
}
