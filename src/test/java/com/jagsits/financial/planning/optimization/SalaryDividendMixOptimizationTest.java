package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.projection.Decisions;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class SalaryDividendMixOptimizationTest implements WithAssertions {

    private final OptimizationEngine optimizer = PlanningTestUtils.optimizationEngine();
    private final JsonMapper json = Json.mapper();

    @Test
    void searchesSalaryVersusDividendMixWithSteppedRefinementAndSynthesizesDividend() {
        var plan = json.readValue(ccpcPlanJson(false), ProjectionRequest.class);
        var mix = SalaryDividendMix.builder()
                .salaryIncomeId(IncomeId.of("opco-salary"))
                .dividendType(DividendType.NON_ELIGIBLE)
                .salaryShares(List.of(Rate.ZERO, Rate.of("0.5"), Rate.ONE))
                .stepShare(Rate.of("0.1"))
                .build();

        var response = optimizer.optimize(OptimizationEngine.OptimizationRequest.builder()
                .plan(plan)
                .variables(List.of(mix))
                .goal(Goal.MOST_TO_HEIRS)
                .build());

        assertThat(response.best()).isNotNull();
        // Base (100% salary) + 0%, 50% listed + Fibonacci probes between best's neighbours at 10% step
        assertThat(response.runs()).isGreaterThanOrEqualTo(4);
        assertThat(response.best().choices()).hasSize(1);
        var chosen = (SalaryDividendMix) response.best().choices().getFirst();
        assertThat(chosen.getSalaryIncomeId()).isEqualTo(IncomeId.of("opco-salary"));
    }

    @Test
    void shiftsCompensationBetweenPairedSalaryAndDividendKeepingTotalConstant() {
        var plan = json.readValue(ccpcPlanJson(true), ProjectionRequest.class);
        var mix = SalaryDividendMix.builder()
                .salaryIncomeId(IncomeId.of("opco-salary"))
                .dividendIncomeId(IncomeId.of("opco-div"))
                .salaryShares(List.of(Rate.ZERO, Rate.of("0.4"), Rate.ONE))
                .build();

        var base = DecisionVariable.Variant.builder()
                .plan(plan)
                .decisions(Decisions.PLAN)
                .startYear(Year.of(2026))
                .lastYear(Year.of(2028))
                .build();

        // Total compensation is $100,000 salary + $50,000 dividend = $150,000.
        // Choice 2 (40% salary) -> $60,000 salary + $90,000 dividend.
        var shifted = mix.apply(base, 2).plan();
        var sal = shifted.getIncomes().stream()
                .filter(i -> i.getId().equals(IncomeId.of("opco-salary")))
                .findFirst()
                .orElseThrow();
        var div = shifted.getIncomes().stream()
                .filter(i -> i.getId().equals(IncomeId.of("opco-div")))
                .findFirst()
                .orElseThrow();
        assertThat(sal.getAmount().findValue()).contains(Money.of("60000"));
        assertThat(div.getAmount().findValue()).contains(Money.of("90000"));

        // Choice 1 (0% salary) -> $0 salary + $150,000 dividend.
        var allDiv = mix.apply(base, 1).plan();
        assertThat(allDiv.getIncomes().stream()
                        .filter(i -> i.getId().equals(IncomeId.of("opco-salary")))
                        .findFirst()
                        .orElseThrow()
                        .getAmount()
                        .findValue())
                .contains(Money.ZERO);
        assertThat(allDiv.getIncomes().stream()
                        .filter(i -> i.getId().equals(IncomeId.of("opco-div")))
                        .findFirst()
                        .orElseThrow()
                        .getAmount()
                        .findValue())
                .contains(Money.of("150000"));
        assertThat(allDiv.getIncomes().stream().filter(i -> i.getType() == Income.Type.DIVIDEND))
                .hasSize(1);
    }

    @Test
    void validationRefusesNonCorporateSalaryAndMismatchedDividend() {
        var plan = json.readValue(ccpcPlanJson(false), ProjectionRequest.class);
        var badSalary = SalaryDividendMix.builder()
                .salaryIncomeId(IncomeId.of("missing"))
                .salaryShares(List.of(Rate.ZERO, Rate.ONE))
                .build();
        assertThatThrownBy(() -> optimizer.optimize(OptimizationEngine.OptimizationRequest.builder()
                        .plan(plan)
                        .variables(List.of(badSalary))
                        .goal(Goal.MOST_TO_HEIRS)
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("must name a corporate salary in the plan");

        var badDividend = SalaryDividendMix.builder()
                .salaryIncomeId(IncomeId.of("opco-salary"))
                .dividendIncomeId(IncomeId.of("missing-div"))
                .salaryShares(List.of(Rate.ZERO, Rate.ONE))
                .build();
        assertThatThrownBy(() -> optimizer.optimize(OptimizationEngine.OptimizationRequest.builder()
                        .plan(plan)
                        .variables(List.of(badDividend))
                        .goal(Goal.MOST_TO_HEIRS)
                        .build()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("must name a dividend income from the same corporation to the same person");
    }

    private static String ccpcPlanJson(boolean withPairedDividend) {
        String paired = withPairedDividend ? """
                    ,
                    {
                      "_type": "DIVIDEND",
                      "id": "opco-div",
                      "name": "OpCo dividend",
                      "personId": "p1",
                      "payerId": "opco",
                      "dividendType": "NON_ELIGIBLE",
                      "amount": { "_type": "FIXED", "value": 50000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "ends": { "_type": "DATE", "date": "2028-12-31" },
                      "toAccountId": "chequing"
                    }
                """ : "";
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1980-01-01",
                      "retirementDate": "2028-12-31",
                      "lifeExpectancy": 48
                    }
                  ],
                  "assumptions": {
                    "inflationRate": 0,
                    "wageGrowthRate": 0,
                    "shelterRate": 0,
                    "annualReturnRate": 0.05
                  },
                  "incomes": [
                    {
                      "_type": "SALARY",
                      "id": "opco-salary",
                      "name": "OpCo salary",
                      "personId": "p1",
                      "payerId": "opco",
                      "amount": { "_type": "FIXED", "value": 100000 },
                      "frequency": "YEARLY",
                      "starts": { "_type": "DATE", "date": "2026-01-01" },
                      "ends": { "_type": "DATE", "date": "2028-12-31" },
                      "toAccountId": "chequing"
                    }%s
                  ],
                  "budget": {
                    "ageBasisPersonId": "p1",
                    "expenses": [
                      {
                        "id": "living",
                        "name": "Living",
                        "amount": { "_type": "FIXED", "value": 60000 },
                        "frequency": "YEARLY",
                        "starts": { "_type": "DATE", "date": "2026-01-01" },
                        "fromAccountId": "chequing"
                      }
                    ]
                  },
                  "accounts": [
                    {
                      "id": "chequing",
                      "name": "Chequing",
                      "_type": "CHEQUING",
                      "ownerId": "p1",
                      "balance": 50000,
                      "annualReturnRate": 0
                    }
                  ],
                  "corporations": [
                    {
                      "id": "opco",
                      "name": "OpCo",
                      "shareholders": [{ "holderId": "p1", "activeInBusiness": true }],
                      "businessIncome": {
                        "amount": { "_type": "FIXED", "value": 250000 },
                        "starts": { "_type": "DATE", "date": "2026-01-01" },
                        "ends": { "_type": "DATE", "date": "2028-12-31" }
                      },
                      "accounts": [
                        {
                          "id": "opco-cheq",
                          "name": "OpCo Chequing",
                          "_type": "CHEQUING",
                          "balance": 300000,
                          "annualReturnRate": 0
                        }
                      ]
                    }
                  ]
                }
                """.formatted(paired);
    }
}
