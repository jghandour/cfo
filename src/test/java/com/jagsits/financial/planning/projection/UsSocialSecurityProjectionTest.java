package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * A plan's U.S. social security benefit, worked by hand from the law before the engine ran. Alex (born 1956, on the OAS
 * pension, no other income, no inflation) receives $500 a month of it from January 2026 to June 2027, since before 1996
 * (s. 110(1)(h)(i)):
 *
 * <ul>
 *   <li>2026's line 11500 holds the $6,000, line 25600 deducts 15% (s. 110(1)(f)(i), Canada-U.S. Tax Convention Art.
 *       XVIII(5)(a)) and 35% (s. 110(1)(h)): $900 + $2,100 = $3,000, the (h) part $2,100.
 *   <li>The GIS from July 2027 reads the base year 2026, whose income holds the $6,000. The benefit's end in July 2027
 *       is a loss of pension income (OAS Regulations s. 14(f), s. 13(b)) in the payment period: a statement of
 *       estimated income (OAS Act s. 14(4)) gives 2027's income as the pension income from July, nil, plus 2026's
 *       income without employment or pension income, nil too, the U.S. benefit being pension income. From July 2027
 *       Alex is paid the GIS on no income, as without the benefit at all; then 2027, the base year from July 2028, an
 *       event in it (s. 14(6)(a)), the estimate 2028's, nil again. Read as the return's whole net income, the
 *       statement's 2026 part would have held the $6,000 and paid no more than the base year.
 * </ul>
 */
class UsSocialSecurityProjectionTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PlanNormalizer normalizer = PlanningTestUtils.planNormalizer();
    private final JsonMapper json = Json.mapper();

    @Test
    void theBenefitIsDeductedAndTheGisStatementLeavesItOut() {
        var with = project(plan(true));
        var without = project(plan(false));

        var tax2026 = with.years().get(0).household().taxes().get(ALEX).nominal();
        assertThat(tax2026.additionalDeductions()).isEqualTo(Money.of(3_000));
        assertThat(tax2026.usSocialSecurityDeduction()).isEqualTo(Money.of(2_100));
        for (int year = 1; year <= 2; year++) {
            assertThat(gis(with, year)).as("%s", 2026 + year).isEqualTo(gis(without, year));
        }
        assertThat(gis(with, 1)).isGreaterThan(Money.ZERO);
    }

    private static Money gis(ProjectionEngine.ProjectionResponse projection, int year) {
        return projection
                .years()
                .get(year)
                .household()
                .governmentPensions()
                .get(ALEX)
                .nominal()
                .gis()
                .total();
    }

    private ProjectionEngine.ProjectionResponse project(String plan) {
        return engine.project(
                normalizer
                        .normalize(json.readValue(plan, ProjectionRequest.class))
                        .value(),
                false);
    }

    private static String plan(boolean withBenefit) {
        String incomes = withBenefit ? """
                ,
                "incomes": [
                  {
                    "id": "ssa",
                    "personId": "p1",
                    "_type": "US_SOCIAL_SECURITY",
                    "amount": {"_type": "FIXED", "value": 500},
                    "frequency": "MONTHLY",
                    "ends": {"_type": "DATE", "date": "2027-06-30"}
                  }
                ]
                """ : "";
        return """
                {
                  "startDate": "2026-01-01",
                  "people": [
                    {
                      "_type": "TAXPAYER",
                      "id": "p1",
                      "name": "Alex",
                      "birthDate": "1956-01-01",
                      "retirementDate": "2015-01-01",
                      "lifeExpectancy": 75,
                      "usSocialSecurityBenefitsSinceBefore1996": true,
                      "oas": {"starts": {"_type": "AGE", "personId": "p1", "age": 65}}
                    }
                  ],
                  "assumptions": {"inflationRate": 0, "wageGrowthRate": 0, "shelterRate": 0},
                  "budget": {"ageBasisPersonId": "p1"},
                  "accounts": [
                    {"id": "chequing", "name": "Chequing", "_type": "CHEQUING", "ownerId": "p1", "balance": 1000}
                  ]%s
                }
                """.formatted(incomes);
    }
}
