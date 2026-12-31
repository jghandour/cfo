package com.jagsits.financial.app;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.YearProjection;
import java.time.Year;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/** End-to-end projection tests for Real estate Slice 2: mortgages, renewals, prepayments, sale payoff, and death. */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class MortgageProjectionTest implements WithAssertions {

    @Autowired
    ProjectionEngine engine;

    @Autowired
    PlanNormalizer normalizer;

    @Autowired
    JsonMapper json;

    @Test
    void amortizedMortgageWithRenewalPrepaymentAndPayoffAtSale() {
        var projection = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1975-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 55
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {
                      "id": "cash",
                      "_type": "CHEQUING",
                      "name": "Cash",
                      "ownerId": "alex",
                      "balance": 200000,
                      "annualReturnRate": 0
                    }
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "alex",
                      "value": 800000,
                      "adjustedCostBase": 500000,
                      "growth": {"_type": "NONE"},
                      "sold": {"_type": "DATE", "date": "2028-06-15"},
                      "sale": {
                        "proceedsToAccountId": "cash"
                      }
                    }
                  ],
                  "debts": [
                    {
                      "id": "mtg",
                      "name": "Home Mortgage",
                      "type": "MORTGAGE",
                      "ownerId": "alex",
                      "securedByPropertyId": "home",
                      "balance": 400000,
                      "interestRate": 0.05,
                      "amortizationYears": 25,
                      "annualPrepayment": 10000,
                      "renewals": [
                        {"date": "2027-01-01", "interestRate": 0.06}
                      ]
                    }
                  ]
                }
                """);

        var y2026 = year(projection, 2026);
        var y2027 = year(projection, 2027);
        var y2028 = year(projection, 2028);

        var mtg2026 = y2026.household().debts().get(DebtId.of("mtg")).nominal();
        var mtg2027 = y2027.household().debts().get(DebtId.of("mtg")).nominal();
        var mtg2028 = y2028.household().debts().get(DebtId.of("mtg")).nominal();

        // 2026: semi-annual 5% over 25y -> monthly payment ~$2,326.42; principal paid > $7,000
        assertThat(mtg2026.closingBalance()).isLessThan(Money.of(393_000));
        // 2027: renewed at 6% + $10,000 anniversary prepayment on 2027-01-01
        assertThat(mtg2027.principalPaid()).isGreaterThan(Money.of(15_000));
        assertThat(mtg2027.closingBalance()).isLessThan(mtg2026.closingBalance());
        // 2028: sold 2028-06-15 -> remaining mortgage paid off from sale proceeds, closing balance = $0
        assertThat(mtg2028.closingBalance()).isEqualTo(Money.ZERO);
        assertThat(y2028.nominal().netWorth().property()).isEqualTo(Money.ZERO);
        // Net sale proceeds = $800,000 - mortgage payoff (~$360k), so cash jumps by ~$425k+ (less 2028 payments)
        Money cashJump = y2028.nominal().cashBalance().minus(y2027.nominal().cashBalance());
        assertThat(cashJump).isBetween(Money.of(400_000), Money.of(460_000));
    }

    @Test
    void mortgageContinuesOnSurvivorshipAndEncumbersEstateAtLastDeath() {
        var projection = project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "id": "alex",
                      "_type": "TAXPAYER",
                      "name": "Alex",
                      "birthDate": "1960-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 66
                    },
                    {
                      "id": "sam",
                      "_type": "TAXPAYER",
                      "name": "Sam",
                      "birthDate": "1962-01-01",
                      "retirementDate": "2025-01-01",
                      "lifeExpectancy": 66
                    }
                  ],
                  "supporterIds": [],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {
                      "id": "cash",
                      "_type": "CHEQUING",
                      "name": "Cash",
                      "ownerId": "sam",
                      "balance": 200000,
                      "annualReturnRate": 0
                    }
                  ],
                  "properties": [
                    {
                      "id": "home",
                      "name": "Home",
                      "type": "HOME",
                      "principalResidence": true,
                      "ownerId": "alex",
                      "coOwnerId": "sam",
                      "value": 800000,
                      "growth": {"_type": "NONE"}
                    }
                  ],
                  "debts": [
                    {
                      "id": "mtg",
                      "name": "Joint Mortgage",
                      "type": "MORTGAGE",
                      "ownerId": "alex",
                      "coOwnerId": "sam",
                      "securedByPropertyId": "home",
                      "balance": 300000,
                      "interestRate": 0.05,
                      "amortizationYears": 25
                    }
                  ]
                }
                """);

        // Alex dies 2026 (joint survivorship to Sam) -> mortgage continues through 2027 & 2028
        var mtg2027 =
                year(projection, 2027).household().debts().get(DebtId.of("mtg")).nominal();
        var mtg2028 =
                year(projection, 2028).household().debts().get(DebtId.of("mtg")).nominal();
        assertThat(mtg2027.totalPaid()).isGreaterThan(Money.ZERO);
        assertThat(mtg2028.totalPaid()).isGreaterThan(Money.ZERO);
        assertThat(mtg2028.closingBalance()).isGreaterThan(Money.ZERO);
    }

    @Test
    void validationRefusesMortgageWithoutSecuredPropertyOrConflictingDeductibility() {
        assertThatThrownBy(() -> project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"id": "alex", "_type": "TAXPAYER", "name": "Alex", "birthDate": "1975-01-01", "retirementDate": "2025-01-01", "lifeExpectancy": 55}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "debts": [
                    {
                      "id": "mtg",
                      "name": "Unsecured Mortgage",
                      "type": "MORTGAGE",
                      "ownerId": "alex",
                      "balance": 300000,
                      "interestRate": 0.05,
                      "amortizationYears": 25
                    }
                  ]
                }
                """))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("securedByPropertyId");

        assertThatThrownBy(() -> project("""
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {"id": "alex", "_type": "TAXPAYER", "name": "Alex", "birthDate": "1975-01-01", "retirementDate": "2025-01-01", "lifeExpectancy": 55}
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "alex"},
                  "accounts": [
                    {"id": "cash", "_type": "CHEQUING", "name": "Cash", "ownerId": "alex", "balance": 50000}
                  ],
                  "properties": [
                    {"id": "rental", "name": "Rental", "type": "RENTAL", "ownerId": "alex", "value": 500000}
                  ],
                  "debts": [
                    {
                      "id": "mtg",
                      "name": "Rental Mortgage",
                      "type": "MORTGAGE",
                      "ownerId": "alex",
                      "securedByPropertyId": "rental",
                      "borrowedToAcquirePropertyId": "rental",
                      "interestDeductible": true,
                      "balance": 300000,
                      "interestRate": 0.05,
                      "amortizationYears": 25
                    }
                  ]
                }
                """))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("borrowedToAcquirePropertyId");
    }

    private static YearProjection year(ProjectionEngine.ProjectionResponse projection, int y) {
        return projection.years().stream()
                .filter(yr -> yr.year().equals(Year.of(y)))
                .findFirst()
                .orElseThrow();
    }

    private ProjectionEngine.ProjectionResponse project(String body) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(body, ProjectionRequest.class))
                        .value(),
                false);
    }
}
