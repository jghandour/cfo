package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * A year reworked at its very end for the next January's workers benefit advance (ITA s. 122.72(1)) reports Step 6's
 * total payable as its returns are now filed: under CREDIT_FIRST the line 41500 it moves (s. 117(2.1)) moves the s.
 * 20(12) deduction through s. 120.4(3)'s B, so line 43500 moves by more than line 41500 alone, and Step 6 reads it from
 * the refiled returns, not the line's change added to it. Each year is held to its own returns as its run filed them
 * (its accounts' return amounts), not as a later rework leaves them: a later rework's extra amounts settle with the next
 * tax balance (docs/model/projection.md, Post-year-end reworks), so Step 6 as filed stays as filed. Against the code
 * before the fix it fails: 2027's Step 6 $1,369.00, its refiled returns' $1,373.91.
 */
class ReworkedStepSixTest implements WithAssertions {

    private static final Path PLAN = Path.of(
            "src/test/resources/scenarios/projections/accounts/superficial-loss-reworked-workers-benefit-foreign-tax/request.json");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();

    @Test
    void stepSixTotalPayableIsTheRefiledReturnsTax() throws Exception {
        var json = Json.mapper();
        var request = json.treeToValue(json.readTree(Files.readString(PLAN)), ProjectionRequest.class);
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        var projected = projection.projected(request, RunInputs.PLAN);
        var householdTax = projected.householdTax();
        var reported = new LinkedHashMap<String, Money>();
        var refiled = new LinkedHashMap<String, Money>();
        projected.plan().timeline().years().forEach(year -> {
            var accounts = projected.run().accountsIn(year);
            var payable = householdTax.byPerson(year, accounts.returnAmounts());
            accounts.step6().forEach((id, step6) -> {
                reported.put(id + " " + year, step6.totalPayable());
                refiled.put(id + " " + year, payable.getOrDefault(id, Money.ZERO));
            });
        });

        assertThat(reported).isEqualTo(refiled);
    }
}
