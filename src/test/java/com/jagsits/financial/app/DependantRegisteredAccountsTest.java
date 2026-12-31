package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.YearProjection;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Verifies Dependants Slice 4: TFSA and FHSA room accruing from age 18 (ITA ss. 207.01(1), 146.6), working teenagers
 * accruing RRSP room from earned income (s. 146(1)), adult child gifts carrying no attribution, dated RESP
 * contributions earning CESG within the $50,000 limit (CESR s. 4(1)(d)) with excess withdrawals under $4,000 spared
 * grant repayment (CESR ss. 4(3)(c), 11(2)), and statutory due dates for TFSA/FHSA/RRSP/RESP excess taxes (ITA ss.
 * 207.07(1), 204.3(1), 204.92).
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class DependantRegisteredAccountsTest {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    PlanNormalizer normalizer;

    @Autowired
    JsonMapper json;

    @Test
    void dependantTfsaAndFhsaAccrueRoomFromAge18AndFhsaDeductionLowersDependantTax() {
        var kid = PersonId.of("kid");

        // Kid born 2009-06-15: age 17 in 2026 (no TFSA/FHSA room), age 18 in 2027 ($7,000 TFSA + $8,000 FHSA room).
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 48
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2009-06-15"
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
                      "_type": "TFSA",
                      "id": "kid-tfsa",
                      "ownerId": "kid",
                      "holdings": { "_type": "SUMMARY", "balance": 0, "annualReturnRate": 0 }
                    },
                    {
                      "_type": "FHSA",
                      "id": "kid-fhsa",
                      "ownerId": "kid",
                      "holdings": { "_type": "SUMMARY", "balance": 0, "annualReturnRate": 0 }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "kid-job",
                      "personId": "kid",
                      "amount": { "_type": "FIXED", "value": 30000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "transfers": [
                      {
                        "id": "fund-kid-tfsa",
                        "amount": { "_type": "TFSA_ROOM" },
                        "frequency": "YEARLY",
                        "starts": { "_type": "DATE", "date": "2026-02-01" },
                        "fromAccountId": "cash",
                        "toAccountId": "kid-tfsa"
                      },
                      {
                        "id": "fund-kid-fhsa",
                        "amount": { "_type": "FHSA_ROOM" },
                        "frequency": "YEARLY",
                        "starts": { "_type": "DATE", "date": "2026-02-01" },
                        "fromAccountId": "cash",
                        "toAccountId": "kid-fhsa"
                      }
                    ]
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "annualReturnRate": 0
                  }
                }
                """;

        var proj = project(plan, false);
        var y2026 = year(proj, 2026);
        var y2027 = year(proj, 2027);

        // Age 17 (2026): zero TFSA and FHSA room, zero deposits.
        assertThat(y2026.household()
                        .accounts()
                        .get(AccountId.of("kid-tfsa"))
                        .nominal()
                        .closing())
                .isEqualTo(Money.ZERO);
        assertThat(y2026.household()
                        .accounts()
                        .get(AccountId.of("kid-fhsa"))
                        .nominal()
                        .closing())
                .isEqualTo(Money.ZERO);
        var kidTax2026 = y2026.household().dependantTaxes().get(kid).nominal();
        assertThat(kidTax2026.netIncome()).isEqualTo(Money.of(30_000));

        // Age 18 (2027): $7,500 TFSA room (2027's limit) and $8,000 FHSA room open and funded; FHSA deduction lowers
        // Kid's net income!
        assertThat(y2027.household()
                        .accounts()
                        .get(AccountId.of("kid-tfsa"))
                        .nominal()
                        .closing())
                .isEqualTo(Money.of(7_500));
        assertThat(y2027.household()
                        .accounts()
                        .get(AccountId.of("kid-fhsa"))
                        .nominal()
                        .closing())
                .isEqualTo(Money.of(8_000));
        var kidTax2027 = y2027.household().dependantTaxes().get(kid).nominal();
        assertThat(kidTax2027.netIncome()).isLessThan(Money.of(23_000));
        assertThat(kidTax2027.totalTax()).isLessThan(kidTax2026.totalTax());
    }

    @Test
    void workingTeenagerAccruesRrspRoomFromEarnedIncomeAndAdultChildGiftCarriesNoAttribution() {
        var alex = PersonId.of("alex");
        var kid = PersonId.of("kid");

        // Kid born 2009-06-15: earns $20,000 in 2026 at age 17 -> accrues $3,600 RRSP room in 2027 (18%).
        // Adult gift of $50,000 at age 18 in 2027 earns interest on Kid's own return, zero attribution to Alex.
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 48
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2009-06-15"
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
                      "_type": "RRSP",
                      "id": "kid-rrsp",
                      "ownerId": "kid",
                      "holdings": { "_type": "SUMMARY", "balance": 0, "annualReturnRate": 0 }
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
                      "id": "alex-sal",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 80000 },
                      "toAccountId": "cash"
                    },
                    {
                      "_type": "SALARY",
                      "id": "kid-sal",
                      "personId": "kid",
                      "amount": { "_type": "FIXED", "value": 20000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "transfers": [
                      {
                        "id": "kid-rrsp-contrib",
                        "amount": { "_type": "RRSP_ROOM" },
                        "frequency": "YEARLY",
                        "starts": { "_type": "DATE", "date": "2026-03-01" },
                        "fromAccountId": "cash",
                        "toAccountId": "kid-rrsp"
                      },
                      {
                        "id": "adult-gift",
                        "amount": { "_type": "FIXED", "value": 50000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2027-01-01" },
                        "fromAccountId": "cash",
                        "toAccountId": "kid-sav"
                      }
                    ]
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "savingsReturnRate": 0.05,
                    "annualReturnRate": 0
                  }
                }
                """;

        var proj = project(plan, false);
        var y2026 = year(proj, 2026);
        var y2027 = year(proj, 2027);

        // 2026: no opening RRSP room -> $0 contributed.
        assertThat(y2026.household()
                        .accounts()
                        .get(AccountId.of("kid-rrsp"))
                        .nominal()
                        .closing())
                .isEqualTo(Money.ZERO);
        // 2027: 18% of 2026's $20,000 earned income = $3,600 RRSP room accrued and contributed!
        assertThat(y2027.household()
                        .contributionRoom()
                        .get(kid)
                        .nominal()
                        .rrsp()
                        .newRoom())
                .isEqualTo(Money.of(3_600));
        assertThat(y2027.household()
                        .accounts()
                        .get(AccountId.of("kid-rrsp"))
                        .nominal()
                        .closing())
                .isEqualTo(Money.of(3_600));
        // Adult gift interest stays on Kid's return (none attributed to Alex, who has only their $80,000 salary).
        // $50,000 deposited 2027-01-01 at 5% for 364 days, net of Kid's own 2026 tax settled from kid-sav on
        // 2027-04-30, earns $2,490.42.
        assertThat(y2027.household().taxes().get(alex).nominal().totalIncome()).isEqualTo(Money.of(80_000));
        assertThat(y2027.household().dependantTaxes().get(kid).nominal().totalIncome())
                .isEqualTo(Money.of("22490.42"));
    }

    @Test
    void respDatedContributionEarnsCesgBeforeExcessAndExcessWithdrawalSparesGrantRepaymentAndPaysTaxWithin90Days() {
        // Prior lifetime contributions = $47,500 ($2,500 room left).
        // 2026-02-01: $2,500 contribution (within $50,000 limit) -> earns $500 basic CESG (CESR s. 4(1)(d)).
        // 2026-05-01: $1,500 contribution crosses $50,000 -> $1,500 excess for May (<= $4,000).
        // 2026-06-01: $1,500 refund withdraws the excess as EXCESS_WITHDRAWAL -> $0 grant repayment (CESR s. 11(2)).
        // Part X.4 tax for May ($15) is paid on 2027-03-31 (ITA s. 204.92), NOT 2026-12-31!
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 48
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2016-01-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "RESP",
                      "id": "resp",
                      "ownerId": "alex",
                      "beneficiaryIds": ["kid"],
                      "openedYear": 2016,
                      "holdings": { "_type": "SUMMARY", "balance": 10000, "annualReturnRate": 0 },
                      "grantBalance": 1000,
                      "assistedContributionsBalance": 4000,
                      "lifetimeContributionsByBeneficiary": { "kid": 47500 },
                      "lifetimeCesgByBeneficiary": { "kid": 5000 }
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
                    "ageBasisPersonId": "alex",
                    "transfers": [
                      {
                        "id": "c1",
                        "amount": { "_type": "FIXED", "value": 2500 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-02-01" },
                        "fromAccountId": "cash",
                        "toAccountId": "resp"
                      },
                      {
                        "id": "c2",
                        "amount": { "_type": "FIXED", "value": 1500 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-05-01" },
                        "fromAccountId": "cash",
                        "toAccountId": "resp"
                      },
                      {
                        "id": "refund-excess",
                        "amount": { "_type": "FIXED", "value": 1500 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-06-01" },
                        "fromAccountId": "resp",
                        "toAccountId": "cash"
                      }
                    ]
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "annualReturnRate": 0
                  }
                }
                """;

        var proj = project(plan, true);
        var y2026 = year(proj, 2026);
        var y2027 = year(proj, 2027);

        // Opening $10,000 + $2,500 + $1,500 - $1,500 refund + $500 CESG on Feb 1 contribution (and $0 grant repaid) =
        // $13,000!
        assertThat(y2026.household()
                        .accounts()
                        .get(AccountId.of("resp"))
                        .nominal()
                        .closing())
                .isEqualTo(Money.of(13_000));

        // 2026 Part X.4 excess tax ($15 for May) is paid on 2027-03-31 (within 90 days after year end, ITA s. 204.92).
        assertThat(traceFlows(y2026, "RespExcessTax")).isEmpty();
        var respTax2027 = traceFlows(y2027, "RespExcessTax");
        assertThat(respTax2027).hasSize(1);
        assertThat(respTax2027.getFirst().get("date").asString()).isEqualTo("2027-03-31");
        assertThat(Money.of(respTax2027.getFirst().get("amount").asString())).isEqualTo(Money.of(15));
    }

    @Test
    void tfsaAndRrspExcessTaxesArePaidOnStatutoryDueDatesJune30AndMarch31() {
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2028-01-01",
                      "lifeExpectancy": 48,
                      "opening": {
                        "tfsaRoom": -10000,
                        "rrspRoom": 0,
                        "undeductedRrspPremiums": 5000
                      }
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 50000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    }
                  ],
                  "budget": { "ageBasisPersonId": "alex" },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "annualReturnRate": 0
                  }
                }
                """;

        var proj = project(plan, true);
        var y2026 = year(proj, 2026);
        var y2027 = year(proj, 2027);

        // Neither excess tax is paid on 2026-12-31.
        assertThat(traceFlows(y2026, "TfsaExcessTax")).isEmpty();
        assertThat(traceFlows(y2026, "RrspExcessTax")).isEmpty();

        // 2026 RRSP excess tax ($3,000 past $2,000 buffer * 1% * 12 = $360) paid 2027-03-31 (ITA s. 204.3(1)).
        var rrspTaxes = traceFlows(y2027, "RrspExcessTax");
        assertThat(rrspTaxes).hasSize(1);
        assertThat(rrspTaxes.getFirst().get("date").asString()).isEqualTo("2027-03-31");
        assertThat(Money.of(rrspTaxes.getFirst().get("amount").asString())).isEqualTo(Money.of(360));

        // 2026 TFSA excess tax ($10,000 * 1% * 12 = $1,200) paid 2027-06-30 (ITA s. 207.07(1)).
        var tfsaTaxes = traceFlows(y2027, "TfsaExcessTax");
        assertThat(tfsaTaxes).hasSize(1);
        assertThat(tfsaTaxes.getFirst().get("date").asString()).isEqualTo("2027-06-30");
        assertThat(Money.of(tfsaTaxes.getFirst().get("amount").asString())).isEqualTo(Money.of(1_200));
    }

    private List<JsonNode> traceFlows(YearProjection y, String type) {
        var result = new ArrayList<JsonNode>();
        var flows = json.valueToTree(requireNonNull(y.trace())).get("household");
        if (flows == null) {
            return result;
        }
        for (var flow : flows) {
            if (type.equals(flow.get("_type").asString())) {
                result.add(flow);
            }
        }
        return result;
    }

    private ProjectionEngine.ProjectionResponse project(String planJson, boolean explain) {
        var req = json.readValue(planJson, ProjectionRequest.class);
        normalizer.validate(req);
        var normalized = normalizer.normalize(req);
        return engine.project(normalized.value(), explain);
    }

    private static YearProjection year(ProjectionEngine.ProjectionResponse proj, int y) {
        return proj.years().stream()
                .filter(row -> row.year().equals(Year.of(y)))
                .findFirst()
                .orElseThrow();
    }
}
