package com.jagsits.financial.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.projection.Milestone;
import com.jagsits.financial.planning.projection.NetWorth;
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
 * Verifies Slice 3 in-trust dependant accounts: ownership, minor attribution (ITA s. 74.1(2)), capital gains staying on
 * the child's return (s. 9(3)), second-generation income, stopping at age 18, revocable trust attribution (s. 75(2)),
 * {@code CHILD_BENEFITS} transfers exempt from attribution (s. 122.61), bare trust warnings, and heirs / estate
 * accounting.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class InTrustDependantAccountsTest {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    PlanNormalizer normalizer;

    @Autowired
    JsonMapper json;

    @Test
    void minorInTrustAccountAttributesInterestAndDividendsToParentWhileCapitalGainsStayWithChildAndStopsAt18() {
        var alex = PersonId.of("alex");
        var kid = PersonId.of("kid");

        // Child born 2009-06-15: age 17 at end of 2026 (under 18 -> s. 74.1(2) applies),
        // age 18 at end of 2027 (attains 18 in 2027 -> s. 74.1(2) does NOT apply).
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
                      "balance": 200000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "NON_REGISTERED",
                      "id": "kid-inv",
                      "ownerId": "kid",
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 0,
                        "annualReturnRate": 0.14,
                        "yields": { "interestRate": 0.04 }
                      }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "sal",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 80000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "transfers": [
                      {
                        "id": "gift-to-kid",
                        "amount": { "_type": "FIXED", "value": 100000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-01-01" },
                        "fromAccountId": "cash",
                        "toAccountId": "kid-inv"
                      },
                      {
                        "id": "kid-sell-2026",
                        "amount": { "_type": "FIXED", "value": 20000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-12-15" },
                        "fromAccountId": "kid-inv",
                        "toAccountId": "cash"
                      }
                    ]
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "savingsReturnRate": 0,
                    "annualReturnRate": 0.14
                  }
                }
                """;

        var proj = project(plan);
        var y2026 = year(proj, 2026);
        var y2027 = year(proj, 2027);

        // In 2026 (kid turns 17): interest on the $100k parent gift attributes to Alex (s. 74.1(2)),
        // while the capital gain realized on the Dec 15 sale stays on Kid's own T1 (s. 9(3)).
        var alex2026 = y2026.household().taxes().get(alex).nominal();
        var kid2026 = y2026.household().dependantTaxes().get(kid).nominal();
        assertThat(alex2026.totalIncome()).isGreaterThan(Money.of(83_500));
        assertThat(alex2026.taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(kid2026.taxableCapitalGains()).isGreaterThan(Money.ZERO);
        assertThat(kid2026.totalIncome()).isLessThan(Money.of(2_000));

        // Bare trust reporting warning emitted in 2026 (minor in-trust account, year >= 2026),
        // NOT emitted in 2027 once Kid attains 18 (irrevocable).
        assertThat(proj.warnings()).anySatisfy(w -> {
            assertThat(w.nominal().code()).isEqualTo("BARE_TRUST_REPORTING");
            assertThat(w.nominal().year()).isEqualTo(Year.of(2026));
        });
        assertThat(proj.warnings()).noneSatisfy(w -> {
            assertThat(w.nominal().code()).isEqualTo("BARE_TRUST_REPORTING");
            assertThat(w.nominal().year()).isEqualTo(Year.of(2027));
        });

        // In 2027 (kid turns 18): attribution stops cleanly; all interest stays on Kid's return,
        // and Alex has only their $80,000 salary (no attributed interest, no deemed disposition at 18).
        var alex2027 = y2027.household().taxes().get(alex).nominal();
        var kid2027 = y2027.household().dependantTaxes().get(kid).nominal();
        assertThat(alex2027.totalIncome()).isEqualTo(Money.of(80_000));
        assertThat(kid2027.totalIncome()).isGreaterThan(Money.of(3_000));
        assertThat(kid2027.taxableCapitalGains()).isEqualTo(Money.ZERO);
    }

    @Test
    void revocableInTrustAccountAttributesIncomeAndCapitalGainsEvenPastAge18() {
        var alex = PersonId.of("alex");
        var kid = PersonId.of("kid");

        // Child born 2008-06-15: attains 18 in 2026, yet revocable: true (s. 75(2)) keeps
        // attributing BOTH interest and capital gains to Alex!
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2027-01-01",
                      "lifeExpectancy": 47
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2008-06-15"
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
                      "_type": "NON_REGISTERED",
                      "id": "kid-rev",
                      "ownerId": "kid",
                      "revocable": true,
                      "holdings": {
                        "_type": "SUMMARY",
                        "balance": 0,
                        "annualReturnRate": 0.14,
                        "yields": { "interestRate": 0.04 }
                      }
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "sal",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 80000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "transfers": [
                      {
                        "id": "fund-rev",
                        "amount": { "_type": "FIXED", "value": 100000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-01-01" },
                        "fromAccountId": "cash",
                        "toAccountId": "kid-rev"
                      },
                      {
                        "id": "sell-rev",
                        "amount": { "_type": "FIXED", "value": 20000 },
                        "frequency": "SINGLE",
                        "starts": { "_type": "DATE", "date": "2026-12-15" },
                        "fromAccountId": "kid-rev",
                        "toAccountId": "cash"
                      }
                    ]
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "savingsReturnRate": 0,
                    "annualReturnRate": 0.14
                  }
                }
                """;

        var proj = project(plan);
        var y2026 = year(proj, 2026);
        var alex2026 = y2026.household().taxes().get(alex).nominal();

        // Both interest (~$4k) and >95% of the capital gain on the sale attribute to Alex even though Kid is 18;
        // only the small second-generation reinvested-interest share stays on Kid's return (s. 75(2)).
        assertThat(alex2026.totalIncome()).isGreaterThan(Money.of(84_000));
        assertThat(alex2026.taxableCapitalGains()).isGreaterThan(Money.of(700));
        // Bare trust reporting warning still applies past 18 when revocable.
        assertThat(proj.warnings()).anySatisfy(w -> {
            assertThat(w.nominal().code()).isEqualTo("BARE_TRUST_REPORTING");
            assertThat(w.nominal().year()).isEqualTo(Year.of(2026));
        });
        assertThat(y2026.household().dependantTaxes().get(kid).nominal().taxableCapitalGains())
                .isLessThan(Money.of(50));
    }

    @Test
    void childBenefitsTransferIsExemptFromMinorAttribution() {
        var alex = PersonId.of("alex");
        var kid = PersonId.of("kid");

        // Child benefits start July 2027 (based on 2026 base year return).
        // Transferring CHILD_BENEFITS into kid's savings account funds it by kid (s. 122.61),
        // so interest earned in 2028 is taxed to Kid, NOT attributed to Alex!
        String plan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2029-01-01",
                      "lifeExpectancy": 39
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2020-01-15"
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
                      "_type": "SAVINGS",
                      "id": "kid-ccb",
                      "ownerId": "kid",
                      "balance": 0,
                      "annualReturnRate": 0.10
                    }
                  ],
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "sal",
                      "personId": "alex",
                      "amount": { "_type": "FIXED", "value": 40000 },
                      "toAccountId": "cash"
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "transfers": [
                      {
                        "id": "ccb-to-kid",
                        "amount": { "_type": "CHILD_BENEFITS" },
                        "frequency": "MONTHLY",
                        "starts": { "_type": "DATE", "date": "2026-01-25" },
                        "fromAccountId": "cash",
                        "toAccountId": "kid-ccb"
                      }
                    ]
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "savingsReturnRate": 0.10
                  }
                }
                """;

        var proj = project(plan);
        var y2028 = year(proj, 2028);

        // Child benefits flowed into kid-ccb.
        assertThat(y2028.household()
                        .accounts()
                        .get(AccountId.of("kid-ccb"))
                        .nominal()
                        .closing())
                .isGreaterThan(Money.of(5_000));
        // Interest earned in kid-ccb stays on Kid's return (NOT attributed to Alex).
        var alex2028 = y2028.household().taxes().get(alex).nominal();
        assertThat(alex2028.totalIncome()).isEqualTo(Money.of(40_000));
        assertThat(y2028.household().dependantTaxes()).containsKey(kid);
        assertThat(y2028.household().dependantTaxes().get(kid).nominal().totalIncome())
                .isGreaterThan(Money.of(400));
    }

    @Test
    void giftToDependantAccountReducesParentsEstateAndProbateWhileIncreasingToHeirs() {
        String basePlan = """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "alex",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 66
                    },
                    {
                      "_type": "DEPENDANT",
                      "id": "kid",
                      "name": "Kid",
                      "birthDate": "2000-01-01"
                    }
                  ],
                  "accounts": [
                    {
                      "_type": "CHEQUING",
                      "id": "cash",
                      "ownerId": "alex",
                      "balance": 500000,
                      "annualReturnRate": 0,
                      "cashFlowAccount": true
                    },
                    {
                      "_type": "SAVINGS",
                      "id": "kid-sav",
                      "ownerId": "kid",
                      "balance": 0,
                      "annualReturnRate": 0
                    }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "transfers": [%s]
                  },
                  "assumptions": {
                    "inflationRate": 0,
                    "chequingReturnRate": 0,
                    "savingsReturnRate": 0
                  }
                }
                """;

        var noGift = project(basePlan.formatted(""));
        var withGift = project(basePlan.formatted("""
                {
                  "id": "gift-200k",
                  "amount": { "_type": "FIXED", "value": 200000 },
                  "frequency": "SINGLE",
                  "starts": { "_type": "DATE", "date": "2026-01-01" },
                  "fromAccountId": "cash",
                  "toAccountId": "kid-sav"
                }
                """));

        var endNoGift = endOfPlan(noGift);
        var endWithGift = endOfPlan(withGift);

        // Gifting $200k into kid's account reduces Alex's household net worth and probate,
        // places $200k in familyShares (outside the estate), and increases total toHeirs by the probate saved ($3,000).
        assertThat(endWithGift.household()).isEqualTo(Money.of(300_000));
        assertThat(endWithGift.familyShares()).isEqualTo(Money.of(200_000));
        assertThat(endWithGift.toHeirs()).isEqualTo(endWithGift.afterTaxEstate().plus(Money.of(200_000)));
        assertThat(endWithGift.toHeirs().minus(endNoGift.toHeirs())).isEqualTo(Money.of(3_000));
        Money probateWithGift = Money.of(
                json.valueToTree(withGift.summary().estates().getFirst().nominal())
                        .get("probate")
                        .get("tax")
                        .asString());
        Money probateNoGift =
                Money.of(json.valueToTree(noGift.summary().estates().getFirst().nominal())
                        .get("probate")
                        .get("tax")
                        .asString());
        assertThat(probateWithGift).isEqualTo(probateNoGift.minus(Money.of(3_000)));
    }

    @Test
    void validationRefusesInvalidDependantAccountConfigurations() {
        // 1. Co-owner on dependant account
        assertInvalid("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "alex", "name": "Alex", "birthDate": "1980-01-01", "retirementDate": "2045-01-01", "lifeExpectancy": 80 },
                    { "_type": "DEPENDANT", "id": "kid", "name": "Kid", "birthDate": "2015-01-01" }
                  ],
                  "accounts": [
                    { "_type": "CHEQUING", "id": "cash", "ownerId": "alex", "balance": 1000, "cashFlowAccount": true },
                    { "_type": "SAVINGS", "id": "kid-sav", "ownerId": "kid", "coOwnerId": "alex", "balance": 100 }
                  ],
                  "budget": { "ageBasisPersonId": "alex" },
                  "assumptions": { "inflationRate": 0.02, "chequingReturnRate": 0, "savingsReturnRate": 0 }
                }
                """, "coOwnerId");

        // 2. Dependant account flagged as cashFlowAccount
        assertInvalid("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "alex", "name": "Alex", "birthDate": "1980-01-01", "retirementDate": "2045-01-01", "lifeExpectancy": 80 },
                    { "_type": "DEPENDANT", "id": "kid", "name": "Kid", "birthDate": "2015-01-01" }
                  ],
                  "accounts": [
                    { "_type": "CHEQUING", "id": "kid-cash", "ownerId": "kid", "balance": 100, "cashFlowAccount": true }
                  ],
                  "budget": { "ageBasisPersonId": "alex" },
                  "assumptions": { "inflationRate": 0.02, "chequingReturnRate": 0 }
                }
                """, "cashFlowAccount");

        // 3. revocable: true on taxpayer account
        assertInvalid("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "alex", "name": "Alex", "birthDate": "1980-01-01", "retirementDate": "2045-01-01", "lifeExpectancy": 80 }
                  ],
                  "accounts": [
                    { "_type": "SAVINGS", "id": "sav", "ownerId": "alex", "balance": 100, "revocable": true }
                  ],
                  "budget": { "ageBasisPersonId": "alex" },
                  "assumptions": { "inflationRate": 0.02, "savingsReturnRate": 0 }
                }
                """, "revocable");

        // 4. CHILD_BENEFITS transfer into a taxpayer account
        assertInvalid("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    { "_type": "TAXPAYER", "id": "alex", "name": "Alex", "birthDate": "1980-01-01", "retirementDate": "2045-01-01", "lifeExpectancy": 80 }
                  ],
                  "accounts": [
                    { "_type": "CHEQUING", "id": "cash", "ownerId": "alex", "balance": 1000, "cashFlowAccount": true },
                    { "_type": "SAVINGS", "id": "sav", "ownerId": "alex", "balance": 0 }
                  ],
                  "budget": {
                    "ageBasisPersonId": "alex",
                    "transfers": [
                      { "id": "bad-ccb", "amount": { "_type": "CHILD_BENEFITS" }, "fromAccountId": "cash", "toAccountId": "sav" }
                    ]
                  },
                  "assumptions": { "inflationRate": 0.02, "chequingReturnRate": 0, "savingsReturnRate": 0 }
                }
                """, "_type");
    }

    private ProjectionEngine.ProjectionResponse project(String planJson) {
        var req = json.readValue(planJson, ProjectionRequest.class);
        normalizer.validate(req);
        var normalized = normalizer.normalize(req);
        return engine.project(normalized.value(), false);
    }

    private void assertInvalid(String planJson, String field) {
        var req = json.readValue(planJson, ProjectionRequest.class);
        assertThatThrownBy(() -> normalizer.validate(req))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(field);
    }

    private static YearProjection year(ProjectionEngine.ProjectionResponse proj, int y) {
        return proj.years().stream()
                .filter(row -> row.year().equals(Year.of(y)))
                .findFirst()
                .orElseThrow();
    }

    private static NetWorth endOfPlan(ProjectionEngine.ProjectionResponse proj) {
        return proj.summary().milestones().stream()
                .filter(m -> m.type() == Milestone.Type.END_OF_PLAN)
                .findFirst()
                .orElseThrow()
                .nominal();
    }
}
