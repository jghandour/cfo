package com.jagsits.financial.planning.optimization;

import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * A corporation's estate freeze on January 1 of a year listed, its new common shares to the holders given, its value
 * what the frozen shares would get on a wind-up the year before; how it pays the freezors after is its own
 * (FREEZE_PAYOUT).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class EstateFreeze implements DecisionVariable {

    static final int YEARS_OFFERED = 11;

    @NotNull
    @NotBlank
    CorporationId corporationId;

    @NotEmpty
    @Builder.Default
    List<@NotNull Year> years = List.of();

    @NotEmpty
    @Builder.Default
    List<Corporation.Freeze.@Valid @NotNull NewShares> shareholders = List.of();

    @Override
    public int size() {
        return years.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var freeze = Corporation.Freeze.builder()
                .freezes(PlanDate.of(years.get(choice - 1).atDay(1)))
                .shareholders(shareholders)
                .build();
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withCorporations(plan.getCorporations().stream()
                        .map(c -> c.getId().equals(corporationId) ? c.withFreeze(freeze) : c)
                        .toList()))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withYears(choice == 0 ? List.of() : List.of(years.get(choice - 1)));
    }

    /**
     * A corporation no taxpayer holds growth shares of; the plan's first year or one before (a freeze is valued on a
     * wind-up the year before), and one from the corporation's closing. New shares to a freezor's spouse or a child
     * under 18 bring in the corporate attribution rule, which the projection taxes.
     */
    @Override
    public List<ValidationError> closedChoices(Variant base, Function<Variant, PlanCalendar> calendar) {
        var dates = calendar.apply(base);
        if (noFreezor(base.plan(), corporationId)) {
            return List.of(
                    ValidationError.of("corporationId", "must name a corporation a taxpayer holds growth shares of"));
        }
        var errors = new ArrayList<ValidationError>();
        for (int i = 0; i < years.size(); i++) {
            String field = "years[" + i + "]";
            closedBecause(years.get(i), corporationId, dates)
                    .ifPresent(message -> errors.add(ValidationError.of(field, message)));
        }
        return errors;
    }

    /**
     * The years open from the first, the plan's freeze's holders (else each dependant's nominal shares); none without a
     * holder or an open year.
     */
    static Optional<Offer> open(Corporation corporation, ProjectionRequest plan, PlanCalendar dates) {
        var shareholders = corporation
                .findFreeze()
                .map(Corporation.Freeze::getShareholders)
                .orElseGet(() -> plan.getDependants().stream()
                        .filter(d -> d.getType() == Dependant.Type.CHILD)
                        .map(d -> Corporation.Freeze.nominalSubscription(d.getId()))
                        .toList());
        var years = Stream.iterate(Year.from(dates.startDate()), y -> !y.isAfter(dates.lastYear()), y -> y.plusYears(1))
                .filter(y -> closedBecause(y, corporation.getId(), dates).isEmpty())
                .limit(YEARS_OFFERED)
                .toList();
        if (shareholders.isEmpty() || years.isEmpty() || noFreezor(plan, corporation.getId())) {
            return Optional.empty();
        }
        var own = corporation.findFreeze().filter(f -> f.getFreezes().findDate().isPresent());
        return Optional.of(Offer.builder()
                .values(EstateFreeze.builder()
                        .corporationId(corporation.getId())
                        .years(years)
                        .shareholders(shareholders)
                        .build())
                .own(EstateFreeze.builder()
                        .corporationId(corporation.getId())
                        .years(own.map(f -> List.of(f.getYear())).orElse(List.of()))
                        .shareholders(shareholders)
                        .build())
                .build());
    }

    /** Common, discretionary, or preferred without a redemption value: no one to freeze them. */
    private static boolean noFreezor(ProjectionRequest plan, CorporationId corporationId) {
        return plan.getCorporations().stream()
                .filter(c -> c.getId().equals(corporationId))
                .noneMatch(c -> c.getShareholders().stream()
                        .anyMatch(h -> taxpayers(plan).contains(h.getHolderId().value())
                                && h.getHoldings().stream()
                                        .anyMatch(holding -> c.getShareClasses().stream()
                                                .filter(sc -> sc.getId().equals(holding.getShareClassId()))
                                                .anyMatch(sc ->
                                                        sc.findFixedValue().isEmpty()))));
    }

    /**
     * The taxpayers' ids as written, for a plan as sent (closedChoices' base, whose shareholders' ids aren't resolved).
     */
    private static Set<String> taxpayers(ProjectionRequest plan) {
        return plan.getTaxpayers().stream().map(t -> t.getId().value()).collect(toSet());
    }

    private static Optional<String> closedBecause(Year year, CorporationId corporationId, PlanCalendar dates) {
        if (!year.isAfter(Year.from(dates.startDate()))) {
            return Optional.of("must be after the plan's first year (a freeze is valued on a wind-up the year before)");
        }
        var closing = dates.events().findClosing(corporationId);
        if (closing.isPresent() && !year.atDay(1).isBefore(closing.get())) {
            return Optional.of("must be before the corporation closes");
        }
        return Optional.empty();
    }
}
