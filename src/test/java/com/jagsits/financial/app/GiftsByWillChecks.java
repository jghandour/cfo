package com.jagsits.financial.app;

import com.jagsits.financial.common.Money;
import java.math.BigDecimal;
import org.assertj.core.api.WithAssertions;
import tools.jackson.databind.JsonNode;

/**
 * A will's gifts to charities at the last death with shares (docs/model/estates.md), on the scenario's one run with the
 * other checks: the plan is the suite's slowest, so it isn't projected again for this ({@code GiftsByWillTest} holds
 * the other deaths' figures, each a projection of its own).
 */
final class GiftsByWillChecks implements WithAssertions {

    static final String LAST_DEATH_WITH_SHARES = "estates/gifts-by-will-last-death-with-shares";

    private static final Money GIFT = Money.of(100_000);

    /**
     * Alex dies at the end of 2027, the plan's last year, with HoldCo: the estate pays the gift from what it holds (no
     * account of the household's), and its T3, the shares at death calculator's, claims what the final return and the
     * year before leave.
     */
    void atTheLastDeathTheEstatePaysTheGiftAndItsT3ClaimsWhatTheReturnsLeave(PlanCase plan) {
        var response = plan.projectionWithExplanationTree();

        for (var year : response.path("years")) {
            assertThat(year.path("trace").path("household"))
                    .noneMatch(flow -> flow.path("_type").asString().equals("GiftByWill"));
        }
        var estate = estate(response);
        assertThat(money(estate, "charitableGiftsByWill")).isEqualTo(GIFT);
        var lastYear = year(response, 2027).path("household");
        Money finalReturn = money(lastYear.path("taxes").path("p1").path("nominal"), "allowableDonations");
        Money yearBefore = money(lastYear.path("giftCarryBacks").path("p1").path("nominal"), "gifts");
        Money t3 = money(estate.path("estateReturn"), "donationsClaimed");
        Money left = money(estate.path("estateReturn"), "donationsCarriedForward");
        assertThat(yearBefore).isEqualTo(Money.of(new BigDecimal("45323.26")));
        // Line 100 at the class's breakpoint, $30,000.00 (the line 100 convention): the final return as without the
        // shares, the T3 claiming what it leaves (the scenario's checked.md).
        assertThat(finalReturn).isEqualTo(Money.of(new BigDecimal("45096.11")));
        assertThat(t3).isEqualTo(Money.of(new BigDecimal("9580.61")));
        assertThat(finalReturn.plus(yearBefore).plus(t3).plus(left)).isEqualTo(GIFT);
    }

    private static JsonNode estate(JsonNode response) {
        for (var estate : response.path("summary").path("estates")) {
            if (estate.path("nominal").path("personId").asString().equals("p1")) {
                return estate.path("nominal");
            }
        }
        throw new AssertionError("No estate of p1");
    }

    private static JsonNode year(JsonNode response, int year) {
        for (var y : response.path("years")) {
            if (y.path("year").asInt() == year) {
                return y;
            }
        }
        throw new AssertionError("No year " + year);
    }

    private static Money money(JsonNode node, String field) {
        var value = node.path(field);
        return value.isMissingNode() || value.isNull() ? Money.ZERO : Money.of(value.decimalValue());
    }
}
