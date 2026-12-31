package com.jagsits.financial.planning.household.drawdown;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Identifiable;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * The floor: each December 31, before tax, the sources that top up are drawn until their taxable income reaches it. The
 * ceiling: when a shortfall is covered, their RRSPs and RRIFs are drawn only up to it and other sources cover the rest;
 * forced RRIF minimums still apply, and the income it counts is salary, dividends, CPP, OAS and RRSP/RRIF withdrawals
 * (not interest), so it's approximate. The request's form: the funding side's {@code IncomeFill} and {@code PersonBound} are
 * what it resolves to, against account ids.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidIncomeBand
public class IncomeTarget implements Identifiable<IncomeTargetId> {

    @NotNull
    @NotBlank
    IncomeTargetId id;

    /**
     * Empty: each person.
     */
    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a person id")
    @Nullable
    PersonId personId;

    /**
     * It applies in each year whose December 31 falls from starts to ends (e.g. a person's AGE); empty bounds are open.
     */
    @Valid
    @Nullable
    PlanDate starts;

    @Valid
    @Nullable
    PlanDate ends;

    /**
     * The income it tops up to: FIXED in startDate dollars grown by its growth (empty: with inflation), or a table's
     * figure for the year (the OAS recovery threshold, the top of a federal bracket or of a bracket in the person's
     * province); none if empty.
     */
    @Valid
    @AllowedAmountTypes({
        PlanAmount.Fixed.class,
        PlanAmount.OasRecoveryThreshold.class,
        PlanAmount.FederalBracket.class,
        PlanAmount.ProvincialBracket.class
    })
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    PlanAmount floor;

    @Valid
    @AllowedAmountTypes({
        PlanAmount.Fixed.class,
        PlanAmount.OasRecoveryThreshold.class,
        PlanAmount.FederalBracket.class,
        PlanAmount.ProvincialBracket.class
    })
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    PlanAmount ceiling;

    /**
     * Where a top-up to the floor goes (a TFSA only within its room); empty: the cash-flow account.
     */
    @Nullable
    AccountId depositToId;

    /**
     * In order: the person's RRSPs, RRIFs and LIFs, and corporations paying them taxable dividends (for a band without
     * a person, each person's own). Absent: their RRSPs, RRIFs and LIFs in listed order; empty: nothing.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    List<@NotNull @Valid FundingEntry> sources;

    public Optional<List<FundingEntry>> findSources() {
        return Optional.ofNullable(sources);
    }

    @JsonIgnore
    public List<FundingEntry> getSources() {
        return findSources()
                .orElseThrow(() -> new IllegalStateException("No sources until the drawdown is normalized"));
    }

    /** Drawn up to what its own pools hold for top-ups. */
    @JsonIgnore
    public List<FundingSourceId> getSourceIds() {
        return FundingRuns.of(getSources()).stream().map(FundingRuns.Run::id).toList();
    }

    public List<List<DividendPool>> pools(CorporationId corporationId) {
        return FundingRuns.dividends(getSources(), corporationId).stream()
                .map(run -> run.stream().map(FundingEntry.Dividends::getPool).toList())
                .toList();
    }

    public Optional<PlanAmount.ForPerson> findFloor() {
        return findGivenFloor().map(bound -> bound.as(PlanAmount.ForPerson.class));
    }

    public Optional<PlanAmount.ForPerson> findCeiling() {
        return findGivenCeiling().map(bound -> bound.as(PlanAmount.ForPerson.class));
    }

    /** Any type, as validation reads it. */
    public Optional<PlanAmount> findGivenFloor() {
        return Optional.ofNullable(floor);
    }

    /** Any type, as validation reads it. */
    public Optional<PlanAmount> findGivenCeiling() {
        return Optional.ofNullable(ceiling);
    }

    /** Growing as it did (a new one, or one in place of a table's figure, with inflation). */
    public IncomeTarget withFloorValue(Money value) {
        return withFloor(withValue(floor, value));
    }

    public IncomeTarget withCeilingValue(Money value) {
        return withCeiling(withValue(ceiling, value));
    }

    private static PlanAmount.Fixed withValue(@Nullable PlanAmount bound, Money value) {
        return bound == null ? PlanAmount.Fixed.builder().value(value).build() : bound.withFixedValue(value);
    }

    /**
     * Its floor's value, in startDate dollars; none without one or for a table's figure.
     */
    public Optional<Money> findFloorValue() {
        return findGivenFloor().flatMap(PlanAmount::findValue);
    }

    public Optional<Money> findCeilingValue() {
        return findGivenCeiling().flatMap(PlanAmount::findValue);
    }
}
