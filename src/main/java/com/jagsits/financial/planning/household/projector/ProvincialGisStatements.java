package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The province's own statements of estimated income for its top-up to the GIS (ProvincialGisSupplement.statement), as
 * a half's filing fills them: the events each person could file one for, and the statements filled on what they pay.
 */
final class ProvincialGisStatements {

    /** How many times the province's statements are filled again on what they pay, at most. */
    private static final int MOST_PASSES = 10;

    /**
     * A trial of the province's statements: the request the OAS Act statements were tried with, and the events each
     * person's statement is filed for (none: not filed); with {@code noneWhereNotGiven}, an event the province's Act
     * gives no statement for in the half files none, where otherwise the trial gives no response.
     */
    @Builder(toBuilder = true)
    record Filing(
            GisRequest asked,
            ProvincialGisSupplement province,
            PersonId applicant,
            @Nullable PersonId spouse,
            EstimatedIncomes.@Nullable ProvincialEvent own,
            EstimatedIncomes.@Nullable ProvincialEvent theirs,
            boolean noneWhereNotGiven) {
        Filing {
            requireNonNull(asked);
            requireNonNull(province);
            requireNonNull(applicant);
        }
    }

    /**
     * The response paying the statements filed for the events, none where either gives none. The province's Act may
     * count the top-up the statement pays in the half's months as income received in its part, so the statements are
     * filled from the response without them, then again on what each pass pays, until they no longer change. A $1 of
     * top-up moves the estimate by at most $12 and the top-up by at most 50 cents, so the passes settle on a fixed point
     * or, the steps being whole, swing between two statements a 50-cent step apart: then the one paying the lower
     * top-up is kept (a convention: the law gives no one figure there, docs/model/gis.md). Neither within {@value
     * #MOST_PASSES} passes is an error.
     */
    Optional<GisFiling> filled(
            BenefitSchedule.Inputs inputs, Filing filing, GisCalculator.GisResponse response, GisYear year) {
        var half = filing.asked().getMonth();
        var paying = response;
        var passes = new ArrayList<Pass>();
        for (int pass = 0; pass < MOST_PASSES; pass++) {
            var expected = new GisExpected(inputs, filing.applicant(), half, paying, year);
            var own = statement(inputs, filing, filing.applicant(), filing.own(), expected);
            var theirs = filing.spouse() == null
                    ? Optional.<GisRequest.ProvincialEstimatedIncome>empty()
                    : statement(inputs, filing, filing.spouse(), filing.theirs(), expected);
            boolean notGiven = (filing.own() != null && own.isEmpty()) || (filing.theirs() != null && theirs.isEmpty());
            if (notGiven && (!filing.noneWhereNotGiven() || (own.isEmpty() && theirs.isEmpty()))) {
                return Optional.empty();
            }
            int n = passes.size();
            if (n >= 1 && passes.get(n - 1).files(own.orElse(null), theirs.orElse(null))) {
                return Optional.of(passes.get(n - 1).filing());
            }
            if (n >= 2 && passes.get(n - 2).files(own.orElse(null), theirs.orElse(null))) {
                var one = passes.get(n - 2).filing();
                var other = passes.get(n - 1).filing();
                return Optional.of(topUp(other.response(), half).isLessThan(topUp(one.response(), half)) ? other : one);
            }
            var request = filing.asked()
                    .withProvincialEstimatedIncome(own.orElse(null))
                    .withSpouseProvincialEstimatedIncome(theirs.orElse(null));
            var filed = GisFiling.builder()
                    .request(request)
                    .response(year.answer(request))
                    .own(own.isEmpty() ? null : filing.own())
                    .theirs(theirs.isEmpty() ? null : filing.theirs())
                    .build();
            passes.add(Pass.builder()
                    .own(own.orElse(null))
                    .theirs(theirs.orElse(null))
                    .filing(filed)
                    .build());
            paying = filed.response();
        }
        throw new IllegalStateException("The province's statements settled on no figure in " + MOST_PASSES
                + " passes for " + filing.applicant() + "'s half from " + half);
    }

    /** A pass of the province's statements: the statements filled, and what filing them pays. */
    @Builder(toBuilder = true)
    private record Pass(
            GisRequest.@Nullable ProvincialEstimatedIncome own,
            GisRequest.@Nullable ProvincialEstimatedIncome theirs,
            GisFiling filing) {
        Pass {
            requireNonNull(filing);
        }

        boolean files(
                GisRequest.@Nullable ProvincialEstimatedIncome own,
                GisRequest.@Nullable ProvincialEstimatedIncome theirs) {
            return Objects.equals(own, this.own) && Objects.equals(theirs, this.theirs);
        }
    }

    private static Money topUp(GisCalculator.GisResponse response, YearMonth half) {
        return Stream.iterate(half, m -> m.isBefore(half.plusMonths(6)), m -> m.plusMonths(1))
                .map(m -> response.month(m).provincialSupplement())
                .collect(Money.summing());
    }

    private static Optional<GisRequest.ProvincialEstimatedIncome> statement(
            BenefitSchedule.Inputs inputs,
            Filing filing,
            PersonId id,
            EstimatedIncomes.@Nullable ProvincialEvent event,
            EstimatedIncomes.Expected expected) {
        if (event == null) {
            return Optional.empty();
        }
        return inputs.estimatedIncomes()
                .provincialStatement(id, filing.asked().getMonth(), event, inputs.year(), filing.province(), expected);
    }

    /**
     * None, then each event the person could file the province's statement for in the half, found once a half; where
     * the request filed one for the period in an earlier half, that one (GisStatements.Weighing); where it chose in this
     * one, what it filed.
     */
    static List<EstimatedIncomes.@Nullable ProvincialEvent> events(
            BenefitSchedule.Inputs inputs,
            @Nullable PersonId id,
            YearMonth half,
            GisYear year,
            boolean fixed,
            EstimatedIncomes.@Nullable ProvincialEvent filed) {
        if (fixed) {
            var only = new ArrayList<EstimatedIncomes.@Nullable ProvincialEvent>();
            only.add(filed);
            return only;
        }
        var events = new ArrayList<EstimatedIncomes.@Nullable ProvincialEvent>();
        events.add(null);
        if (id != null) {
            var incomes = inputs.estimatedIncomes();
            events.addAll(year.events.computeIfAbsent(
                    GisYear.PersonMonth.of(id, half), _ -> incomes.provincialEvents(id, half)));
        }
        return events;
    }
}
