package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.json.JsonMapper;

/**
 * Each account's withdrawal limits request from a plan (WithdrawalLimitsRequests, what the RRIF and LIF page fills from
 * the plan) is one the calculator takes, and for a fund that is a RRIF or LIF when the plan starts, the minimum it
 * gives and its maximum, where it has one, are the projection's for the first year: the mapping against the projector's
 * own use of the calculator.
 */
final class WithdrawalLimitsRequestsChecks implements WithAssertions {

    private static final Set<String> FUNDS = Set.of("RRIF", "SPOUSAL_RRIF", "LIF");

    @Autowired
    WithdrawalLimitsCalculator calculator;

    final JsonMapper json = Json.mapper();

    void theMappedRequestGivesTheProjectionsMinimum(PlanCase plan) {
        var request = plan.request();
        var first = plan.projectionTree().path("years").path(0);
        var differences = new ArrayList<String>();
        for (var account : request.getAccounts()) {
            AccountId id = account.getId();
            var limits = plan.calculatorRequests(FromPlanRequest.Subject.OfAccount.builder()
                            .accountId(id)
                            .build())
                    .withdrawalLimits();
            if (limits == null) {
                continue;
            }
            var calculated = calculator.calculate(limits);
            var minimum = calculated.minimum().amount().amount();
            var row = first.path("household").path("accounts").path(id.value()).path("nominal");
            if (!FUNDS.contains(row.path("type").asString())
                    || row.path("personal").has("unlocked")) {
                continue;
            }
            var projected = row.path("personal").path("minimumWithdrawal");
            var expected = projected.isMissingNode() ? BigDecimal.ZERO : projected.decimalValue();
            if (minimum.compareTo(expected) != 0) {
                differences.add(id.value() + ": the calculator " + minimum + ", the projection " + expected);
            }
            var maximum = calculated.findMaximumWithdrawal().map(Money::amount).orElse(BigDecimal.ZERO);
            var projectedMaximum = row.path("personal").path("maximumWithdrawal");
            var expectedMaximum = projectedMaximum.isMissingNode() ? BigDecimal.ZERO : projectedMaximum.decimalValue();
            if (maximum.compareTo(expectedMaximum) != 0) {
                differences.add(
                        id.value() + ": the calculator's maximum " + maximum + ", the projection " + expectedMaximum);
            }
        }
        assertThat(differences).isEmpty();
    }
}
