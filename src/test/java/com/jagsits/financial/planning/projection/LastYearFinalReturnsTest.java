package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import com.jagsits.financial.planning.shareholder.SharesAtLastDeath;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The last death's year reads the household's returns from the shares at death calculator's finalReturns, filed once
 * on the year's incomes as reworked with the real estate's gains (docs/model/shares-at-death.md, In the projection):
 * each of ProjectedPlan's sites that filed them again. The plan is calculator-requests/wire-contract-corporation': Alex
 * dies first, Sam last in 2050 with OpCo's shares and a cottage's gain at the death.
 */
class LastYearFinalReturnsTest implements WithAssertions {

    private static final Path PLAN =
            Path.of("src/test/resources/scenarios/calculator-requests/wire-contract-corporation/request.json");

    private final ProjectionEngine engine = PlanningTestUtils.projectionEngine();
    private final PersonalTaxCalculator personalTax = PlanningTestUtils.personalTaxCalculator();

    private ProjectedPlan projected;
    private Year last;
    private PersonalTaxResponse finalReturns;
    private YearResults.Inputs inputs;
    private Map<PersonId, ReturnAmounts> incomes;

    @BeforeEach
    void project() throws Exception {
        var json = Json.mapper();
        var request = json.treeToValue(json.readTree(Files.readString(PLAN)).path("plan"), ProjectionRequest.class);
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        projected = projection.projected(request, RunInputs.PLAN);
        last = projected.plan().timeline().getLastYear();
        finalReturns = projected.shares().findFinalReturns().orElseThrow();
        inputs = projected.inputs(last, false);
        incomes = projected.run().accountsIn(last).returnAmounts();
    }

    /** The calculator's finalReturns request is the year's as the projection files it, without the shares. */
    @Test
    void theFinalReturnsAreFiledOnTheYearsReworkedIncomesWithTheRealEstatesGains() {
        var householdTax = projected.householdTax();
        var asked = projected.shares().findRequest().orElseThrow().getFinalReturns();
        var accounts = projected.run().accountsIn(last);

        assertThat(asked)
                .isEqualTo(householdTax.request(
                        last,
                        SharesAtLastDeath.withRealEstateGains(
                                householdTax.asReworked(last, incomes), projected.lastRealEstateGains()),
                        accounts.step6(),
                        accounts.workersBenefitAdvances()));
        assertThat(projected.lastRealEstateGains()).isNotEmpty();
    }

    /** householdTax, reportedTax and settledTax (which benefitTakenAway subtracts on): the response's returns. */
    @Test
    void theYearsReturnsAreTheResponses() {
        var expected = new LinkedHashMap<PersonId, PersonalTax>();
        finalReturns.people().forEach((id, person) -> expected.put(id, person.tax()));

        assertThat(inputs.householdTax().apply(last, incomes)).containsAllEntriesOf(expected);
        assertThat(inputs.reportedTax().apply(last, incomes)).containsAllEntriesOf(expected);
        assertThat(inputs.settledTax().apply(last, incomes)).containsAllEntriesOf(expected);
        assertThat(expected.values())
                .allSatisfy(tax -> assertThat(tax.marginalRate()).isNotNull());
    }

    /** Alex, dead before the year, whom the request leaves out: a nil return filed alone, as before. */
    @Test
    void oneWhoDiedBeforeTheYearKeepsANilReturn() {
        var alex = PersonId.of("p1");

        assertThat(finalReturns.people()).doesNotContainKey(alex);
        assertThat(inputs.householdTax().apply(last, incomes)).containsKey(alex);
        assertThat(inputs.householdTax().apply(last, incomes).get(alex).totalTax())
                .isEqualTo(Money.ZERO);
    }

    /** The response answers the year's own incomes alone. */
    @Test
    void otherIncomesAreRefused() {
        var other = new LinkedHashMap<>(incomes);
        other.put(PersonId.of("p2"), ReturnAmounts.NONE);

        assertThatIllegalStateException().isThrownBy(() -> inputs.householdTax().apply(last, other));
        assertThatIllegalStateException().isThrownBy(() -> inputs.settledTax().apply(last.minusYears(1), incomes));
    }

    /**
     * personalTaxRequest: the finalReturns request with Sam's gain at death on the shares as the response gives it, the
     * losses the estate transfers apart.
     */
    @Test
    void theYearsPersonalTaxRequestIsTheOneFinalReturnsAnswers() {
        var request = projected.personalTaxRequest(last);
        var sam = PersonId.of("p2");
        var asked = projected.shares().findRequest().orElseThrow().getFinalReturns();
        Money before = asked.getPeople().stream()
                .filter(p -> p.getId().equals(sam))
                .findFirst()
                .orElseThrow()
                .getSharesGainOrLoss();

        assertThat(request)
                .isEqualTo(projected.shares().findFinalReturnsRequest().orElseThrow());
        assertThat(request.getPeople().stream()
                        .filter(p -> p.getId().equals(sam))
                        .findFirst()
                        .orElseThrow()
                        .getSharesGainOrLoss())
                .isEqualTo(before.plus(projected.shares().shares().get(sam).gain()));
        assertThat(personalTax.calculate(request).totalTax()).isEqualTo(finalReturns.totalTax());
    }

    /**
     * A last year its returns were reworked in (projections/tax/superficial-loss-final-year: a loss found superficial
     * once later purchases were known, s. 54): the request's base is the year's incomes as reworked, not the accounts'
     * amounts, and the rows' tax, the response's, is what the projection filed on them with the gains before.
     */
    @Test
    void aReworkedLastYearIsFiledAsReworked() throws Exception {
        var reworked = projected(
                Path.of("src/test/resources/scenarios/projections/tax/superficial-loss-final-year/request.json"));
        var householdTax = reworked.householdTax();
        var year = reworked.plan().timeline().getLastYear();
        var accounts = reworked.run().accountsIn(year);
        var own = accounts.returnAmounts();
        var asReworked = SharesAtLastDeath.withRealEstateGains(
                householdTax.asReworked(year, own), reworked.lastRealEstateGains());
        var response = reworked.shares().findFinalReturns().orElseThrow();
        var rows = reworked.inputs(year, false).householdTax().apply(year, own);

        assertThat(householdTax.asReworked(year, own)).isNotEqualTo(own);
        assertThat(reworked.shares().findRequest().orElseThrow().getFinalReturns())
                .isEqualTo(householdTax.request(year, asReworked, accounts.step6(), accounts.workersBenefitAdvances()))
                .isNotEqualTo(householdTax.request(year, own, accounts.step6(), accounts.workersBenefitAdvances()));
        response.people().forEach((id, person) -> {
            assertThat(rows.get(id)).isEqualTo(person.tax());
            assertThat(person.tax().totalTax())
                    .isEqualTo(householdTax
                            .of(year, reworked.shares().withGains(asReworked))
                            .get(id)
                            .totalTax());
        });
    }

    private ProjectedPlan projected(Path request) throws Exception {
        var projection = (PlanProjection) requireNonNull(ReflectionTestUtils.getField(engine, "projection"));
        return projection.projected(
                Json.mapper().readValue(Files.readString(request), ProjectionRequest.class), RunInputs.PLAN);
    }
}
