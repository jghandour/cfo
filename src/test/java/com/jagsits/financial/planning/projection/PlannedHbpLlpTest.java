package com.jagsits.financial.planning.projection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PlannedHbpLlpTest {

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();
    private final JsonMapper json = Json.mapper();

    @Test
    void plannedHomeBuyersPlanWithdrawsTaxFreeAndStartsRepaymentsAfterGracePeriod() {
        var result = project(hbpPlanJson());
        var p1 = PersonId.of("p1");
        var chequing = AccountId.of("chequing");

        // 2026: $45,000 withdrawn from RRSP under HBP -> arrives in chequing tax-free, zero RRSP income.
        var y2026 = result.years().get(0).household();
        assertThat(y2026.taxes().get(p1).nominal().income().rrspIncome()).isEqualTo(Money.ZERO);
        assertThat(y2026.accounts().get(AccountId.of("rrsp")).nominal().closing())
                .isEqualTo(Money.of(15_000));
        assertThat(y2026.accounts().get(chequing).nominal().closing()).isGreaterThanOrEqualTo(Money.of(45_000));

        // 2027-2030: completion date is Oct 1, 2027; s. 146.01(4.1) defers repayments 3 extra years (through 2030).
        for (int i = 1; i <= 4; i++) {
            assertThat(result.years()
                            .get(i)
                            .household()
                            .taxes()
                            .get(p1)
                            .nominal()
                            .income()
                            .rrspIncome())
                    .isEqualTo(Money.ZERO);
        }

        // 2031: first repayment year (s. 146.01(4), (4.1): $45,000 / 15 = $3,000). With no RRSP contribution, $3,000
        // is included in RRSP income.
        var y2031 = result.years().get(5).household();
        assertThat(y2031.taxes().get(p1).nominal().income().rrspIncome()).isEqualTo(Money.of(3_000));
    }

    @Test
    void plannedLifelongLearningPlanWithdrawsTaxFreeOverTwoYearsAndDesignatesRepayment() {
        var result = project(llpPlanJson());
        var p1 = PersonId.of("p1");
        var chequing = AccountId.of("chequing");

        // 2026 & 2027: $10,000/yr withdrawn under LLP -> tax-free, zero RRSP income.
        assertThat(result.years()
                        .get(0)
                        .household()
                        .taxes()
                        .get(p1)
                        .nominal()
                        .income()
                        .rrspIncome())
                .isEqualTo(Money.ZERO);
        assertThat(result.years()
                        .get(1)
                        .household()
                        .taxes()
                        .get(p1)
                        .nominal()
                        .income()
                        .rrspIncome())
                .isEqualTo(Money.ZERO);
        assertThat(result.years()
                        .get(1)
                        .household()
                        .accounts()
                        .get(AccountId.of("rrsp"))
                        .nominal()
                        .closing())
                .isEqualTo(Money.of(10_000));
        assertThat(result.years()
                        .get(1)
                        .household()
                        .accounts()
                        .get(chequing)
                        .nominal()
                        .closing())
                .isGreaterThanOrEqualTo(Money.of(20_000));

        // 2028: 2027 was a qualifying student year, so repayment period does not start yet.
        assertThat(result.years()
                        .get(2)
                        .household()
                        .taxes()
                        .get(p1)
                        .nominal()
                        .income()
                        .rrspIncome())
                .isEqualTo(Money.ZERO);

        // 2029: neither 2029 nor 2028 is a qualifying student year -> repayment period begins ($20,000 / 10 = $2,000).
        // A $2,000 contribution in 2029 is designated as LLP repayment -> zero shortfall!
        assertThat(result.years()
                        .get(3)
                        .household()
                        .taxes()
                        .get(p1)
                        .nominal()
                        .income()
                        .rrspIncome())
                .isEqualTo(Money.ZERO);

        // 2030: no contribution -> $2,000 shortfall included in RRSP income.
        assertThat(result.years()
                        .get(4)
                        .household()
                        .taxes()
                        .get(p1)
                        .nominal()
                        .income()
                        .rrspIncome())
                .isEqualTo(Money.of(2_000));
    }

    @Test
    void rrspWithdrawalFromNonRrspAccountIsRefused() {
        assertThatThrownBy(() -> project(invalidFromChequingJson()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("RRSP");
    }

    private ProjectionEngine.ProjectionResponse project(String requestJson) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(requestJson, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static String hbpPlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2028-12-31",
                      "lifeExpectancy": 45
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "hbp",
                        "name": "Home purchase",
                        "amount": {"_type": "FIXED", "value": 45000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "fromAccountId": "rrsp",
                        "toAccountId": "chequing",
                        "rrspWithdrawal": {"_type": "HOME_BUYERS_PLAN"}
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0},
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {"_type": "SUMMARY", "balance": 60000, "annualReturnRate": 0}
                    }
                  ]
                }
                """;
    }

    private static String llpPlanJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2030-12-31",
                      "lifeExpectancy": 45
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "llp",
                        "name": "Graduate study",
                        "amount": {"_type": "FIXED", "value": 10000},
                        "frequency": "YEARLY",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "ends": {"_type": "DATE", "date": "2027-12-31"},
                        "fromAccountId": "rrsp",
                        "toAccountId": "chequing",
                        "rrspWithdrawal": {"_type": "LIFELONG_LEARNING_PLAN"}
                      },
                      {
                        "id": "repay-2029",
                        "name": "LLP repayment 2029",
                        "amount": {"_type": "FIXED", "value": 2000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2029-06-01"},
                        "fromAccountId": "chequing",
                        "toAccountId": "rrsp"
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 0},
                    {
                      "id": "rrsp",
                      "name": "RRSP",
                      "_type": "RRSP",
                      "ownerId": "p1",
                      "holdings": {"_type": "SUMMARY", "balance": 30000, "annualReturnRate": 0}
                    }
                  ]
                }
                """;
    }

    private static String invalidFromChequingJson() {
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1990-01-01",
                      "retirementDate": "2026-12-31",
                      "lifeExpectancy": 36
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0
                  },
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "transfers": [
                      {
                        "id": "hbp",
                        "name": "Bad HBP",
                        "amount": {"_type": "FIXED", "value": 10000},
                        "frequency": "SINGLE",
                        "starts": {"_type": "DATE", "date": "2026-06-01"},
                        "fromAccountId": "chequing",
                        "toAccountId": "savings",
                        "rrspWithdrawal": {"_type": "HOME_BUYERS_PLAN"}
                      }
                    ]
                  },
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 20000},
                    {"id": "savings", "name": "Savings", "_type": "SAVINGS", "ownerId": "p1", "balance": 0}
                  ]
                }
                """;
    }
}
