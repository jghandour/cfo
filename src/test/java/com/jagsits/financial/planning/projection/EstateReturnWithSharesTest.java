package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.planning.projection.trust.EstateIncomeTaxRequests;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.node.ObjectNode;

/**
 * The estate's T3 is one filing counted once (docs/model/shares-at-death.md, In the projection): where the estate keeps
 * the CPP death benefit and the wind-up falls in its first taxation year, the benefit and the wind-up's dividends are
 * on the shares at death calculator's T3 for the way taken, which the estate reports whole and takes off once; where
 * the wind-up is later, the projection files the first year's T3 on the benefit alone. Alex, alone, dies with OpCo's
 * shares (projections/estates/shares-at-death-fifty-percent-refund-cpp and its wound-up-later twin).
 */
class EstateReturnWithSharesTest implements WithAssertions {

    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios/projections/estates");
    private static final Path LEAVING = Path.of(
            "src/test/resources/scenarios/projections/estates/separated-spouse-will-revoked-superficial-loss/request.json");
    private static final PersonId ALEX = PersonId.of("p1");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final EstateIncomeTaxCalculator estateIncomeTax = PlanningTestUtils.estateIncomeTaxCalculator();

    @Test
    void theCalculatorsT3IsTheEstatesWholeAndTakenOffOnce() throws Exception {
        var projected = projected("shares-at-death-fifty-percent-refund-cpp");
        var estate = estateOf(projected);
        var held = requireNonNull(projected.shares().shares().get(ALEX));
        var whole = requireNonNull(estate.estateReturn());

        assertThat(estate.estateReturnWithShares()).isTrue();
        assertThat(whole).isEqualTo(held.estateReturn());
        // The shares' estateTax is the dividends' part, the rest the benefit's own T3 as the projection would file it.
        assertThat(whole.totalTax().minus(estate.sharesEstateTax()))
                .isEqualTo(benefitAlone(projected).totalTax());
        assertThat(estate.sharesAndDeathBenefitAfterTax())
                .isEqualTo(estate.shares()
                        .minus(estate.sharesFinalReturnTax())
                        .plus(requireNonNull(estate.cppDeathBenefit()))
                        .minus(whole.totalTax()));
    }

    @Test
    void aLaterWindUpLeavesTheFirstYearsT3TheProjections() throws Exception {
        var projected = projected("shares-at-death-fifty-percent-refund-cpp-wound-up-later");
        var estate = estateOf(projected);

        assertThat(estate.estateReturnWithShares()).isFalse();
        assertThat(estate.estateReturn()).isEqualTo(benefitAlone(projected));
        assertThat(estate.sharesAndDeathBenefitAfterTax())
                .isEqualTo(estate.shares().minus(estate.taxOnShares()).plus(estate.cppDeathBenefitAfterTax()));
    }

    /**
     * An earlier death whose estate leaves the household (Alex's gifts to Sam, separated, revoked: Sam outlives the
     * year), Alex's HoldCo shares no one's to inherit, taxed then (s. 70(5)), and the estate keeping Alex's CPP death
     * benefit, wound up the day after the year ends, in its first year: one T3, the calculator's, taken off once in the
     * row's afterTaxEstate. Against the same plan without the benefit: what the benefit adds is the benefit less what
     * the whole T3 takes past the dividends' own T3, never that and sharesEstateTax again.
     */
    @Test
    void anEarlierDeathsEstateLeavingTakesTheWholeT3OffOnce() throws Exception {
        var mapper = Json.mapper();
        var base = (ObjectNode) mapper.readTree(Files.readString(LEAVING));
        var withBenefit = base.deepCopy();
        ((ObjectNode) withBenefit.path("people").get(0))
                .set(
                        "cpp",
                        mapper.readTree(
                                "{\"_type\": \"ESTIMATE\", \"annualAt65\": 12000, \"starts\": {\"_type\": \"AGE\", \"personId\": \"p1\", \"age\": 65}}"));
        var with = projected(mapper.treeToValue(withBenefit, ProjectionRequest.class));
        var without = projected(mapper.treeToValue(base, ProjectionRequest.class));
        var estate = estateOf(with);
        var alone = estateOf(without);
        var held = with.earlierShares().values().stream()
                .map(r -> r.shares().get(ALEX))
                .filter(Objects::nonNull)
                .findFirst()
                .orElseThrow();
        var whole = requireNonNull(estate.estateReturn());

        assertThat(estate.afterTaxEstate()).isNotNull();
        assertThat(estate.estateReturnWithShares()).isTrue();
        assertThat(whole).isEqualTo(held.estateReturn());
        assertThat(alone.estateReturn()).isNull();
        assertThat(requireNonNull(estate.afterTaxEstate()).minus(requireNonNull(alone.afterTaxEstate())))
                .isEqualTo(requireNonNull(estate.cppDeathBenefit())
                        .minus(whole.totalTax())
                        .plus(alone.sharesEstateTax()));
    }

    private ProjectedPlan projected(String scenario) throws Exception {
        var request = Json.mapper()
                .readValue(
                        Files.readString(SCENARIOS.resolve(scenario).resolve("request.json")), ProjectionRequest.class);
        return projected(request);
    }

    private ProjectedPlan projected(ProjectionRequest request) {
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        return projection.projected(request, RunInputs.PLAN);
    }

    private static Estate estateOf(ProjectedPlan projected) {
        return projected.estates().stream()
                .filter(e -> e.personId().equals(ALEX))
                .findFirst()
                .orElseThrow();
    }

    /** The T3 the projection files on the CPP death benefit alone (EstateIncomeTaxRequests). */
    private GraduatedRateEstateTax benefitAlone(ProjectedPlan projected) {
        var benefit = projected.incomeYears().stream()
                .flatMap(y -> y.deathBenefits().entrySet().stream())
                .filter(e -> e.getKey().equals(ALEX))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElseThrow();
        assertThat(benefit.paidTo()).isEmpty();
        return estateIncomeTax
                .calculate(EstateIncomeTaxRequests.graduatedRateEstate(
                        projected.plan(), ALEX, benefit, Money.ZERO, Money.ZERO, Money.ZERO))
                .tax();
    }
}
