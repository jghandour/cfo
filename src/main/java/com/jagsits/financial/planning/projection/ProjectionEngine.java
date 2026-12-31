package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.estate.EstateIncomeTaxRequest;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.hst.HstRequest;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import com.jagsits.financial.personal.benefit.cpp.CppEstimateRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.OasEstimateRequest;
import com.jagsits.financial.personal.registered.RrspRequest;
import com.jagsits.financial.personal.registered.WithdrawalLimitsRequest;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRates.FillTarget;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.projection.validation.KnownEventReferences;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

public interface ProjectionEngine {

    /**
     * A plan as it comes in (an endpoint's request), validated once.
     *
     * @throws InvalidRequestException if the request breaks any constraint
     */
    default ProjectionResponse project(ProjectionRequest request, boolean explain) {
        validate(request);
        return project(request, RunInputs.PLAN, explain);
    }

    /**
     * Checks a plan as it comes in, at its entry point (an endpoint's request, or the plan of a search's or the stress
     * cases'): the runs made from it, by {@link #project(ProjectionRequest, RunInputs, boolean)} and
     * {@link #outcome}, aren't checked again.
     *
     * @throws InvalidRequestException if it breaks any constraint
     */
    void validate(ProjectionRequest plan);

    /**
     * A validator for a request that holds parts of a plan (a search's variables name its people): a plan's own ids
     * are its validators' payload, which {@code @PlanReference} reads. The plan may be missing: it has no ids then.
     */
    Validator validator(@Nullable ProjectionRequest plan);

    ProjectionResponse project(ProjectionRequest request, RunInputs inputs, boolean explain);

    ProjectionOutcome outcome(ProjectionRequest request, RunInputs inputs);

    /**
     * The plan's calendar.
     *
     * @throws InvalidRequestException if the request breaks any constraint
     */
    default PlanCalendar calendar(ProjectionRequest request) {
        return calendar(request, RunInputs.PLAN);
    }

    PlanCalendar calendar(ProjectionRequest request, RunInputs inputs);

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @KnownEventReferences
    class BandChoicesRequest {

        /**
         * A projection request; the projection validates it (its errors under plan), so validation doesn't cascade into
         * it here.
         */
        @NotNull
        ProjectionRequest plan;

        @NotNull
        @Builder.Default
        List<@NotNull @Valid Band> bands = List.of();

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Band {

            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            PersonId personId;

            @Valid
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            PlanDate starts;

            public Optional<PersonId> findPersonId() {
                return Optional.ofNullable(personId);
            }

            public Optional<PlanDate> findStarts() {
                return Optional.ofNullable(starts);
            }
        }
    }

    @Builder(toBuilder = true)
    record BandChoices(Engine engine, List<Choices> bands, List<Warning> warnings) implements Warned<BandChoices> {

        @Override
        public BandChoices withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static BandChoicesBuilder builder() {
            return new BandChoicesBuilder().warnings(List.of());
        }

        public BandChoices {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            bands = List.copyOf(bands);
        }

        /**
         * A band's fill targets.
         *
         * @param fillTargets none when its people's differ (they live in different provinces, or are at ages taxed
         *                    differently)
         */
        @Builder(toBuilder = true)
        public record Choices(List<FillTarget> fillTargets) {

            public Choices {
                fillTargets = List.copyOf(fillTargets);
            }
        }
    }

    @Builder(toBuilder = true)
    record PlanCalendar(LocalDate startDate, Year lastYear, LifeEvents events, ProjectionRequest normalized) {

        public PlanCalendar {
            requireNonNull(startDate);
            requireNonNull(lastYear);
            requireNonNull(events);
            requireNonNull(normalized);
        }

        public boolean inPayAtStart(PersonId id, LifeEvent.Pension pension) {
            return events.getPensionStart(id, pension).isBefore(startDate);
        }
    }

    /**
     * What the plan says, as each calculator's request: for a year, nominal, the requests that give the year's tax as
     * the projection works it out; for the household, a person, an account or a corporation, theirs at the start. A
     * page loads what it has inputs for and keeps its own for the rest.
     *
     * @param personalTax             for a year, the household's returns (the people alive in it); for the household,
     *     who files them, without the year's amounts
     * @param corporateTax            for a year, the corporations' year after the settling rounds (none without
     *                                corporations); for a corporation, its identity, business income and last return
     * @param secondYearCorporateTax  for a year in which one or more corporations close a second taxation year ending in
     *     the same calendar year (ITA s. 125(5)(a), 249(1.1)), each second-in-year cohort's request; none otherwise
     * @param cpp                     the person's statement, start age and salaries until they end (future earnings)
     * @param payroll                 the person's first recurring salary as a year of pays (one of nothing without one)
     * @param probate                 what the person holds today, as their estate would pass it
     * @param propertyAtDeath         what the person holds today, as the projection disposes of it at their death
     * @param rrsp                    the person's RRSP year at the start, as their notice of assessment carries it in
     * @param withdrawalLimits        an RRSP's or locked-in account's fund today; none for another account
     * @param sharesAtDeath           for a year with shares taxed at a death, the request the projection asks (every
     *     deceased's holdings, their corporations as wound up the day after, the household's final returns); for a
     *     corporation, the first such request with its shares (none where no death taxes them)
     * @param estateIncomeTax         for a trust, its first year's T3 as the projection asks it
     * @param gis                     the person's GIS at the start: their spouse, province and residence, without the
     *                                incomes
     * @param childBenefits           the household's children, without the family's income
     * @param salesTaxCredits         the first taxpayer, their spouse and children, without the incomes
     */
    @Builder(toBuilder = true)
    record CalculatorRequests(
            @Nullable PersonalTaxRequest personalTax,
            @Nullable CorporateTaxRequest corporateTax,
            @Nullable List<CorporateTaxRequest> secondYearCorporateTax,
            @Nullable CppEstimateRequest cpp,
            @Nullable OasEstimateRequest oas,
            @Nullable GisRequest gis,
            @Nullable PayrollRequest payroll,
            @Nullable ProbateRequest probate,
            @Nullable PropertyAtDeathRequest propertyAtDeath,
            @Nullable RrspRequest rrsp,
            @Nullable WithdrawalLimitsRequest withdrawalLimits,
            @Nullable HstRequest hst,
            @Nullable SharesAtDeathRequest sharesAtDeath,
            @Nullable EstateIncomeTaxRequest estateIncomeTax,
            @Nullable ChildBenefitRequest childBenefits,
            @Nullable SalesTaxCreditsRequest salesTaxCredits,
            List<Warning> warnings)
            implements Warned<CalculatorRequests> {
        public static CalculatorRequestsBuilder builder() {
            return new CalculatorRequestsBuilder().warnings(List.of());
        }

        public CalculatorRequests {
            secondYearCorporateTax = secondYearCorporateTax == null || secondYearCorporateTax.isEmpty()
                    ? null
                    : List.copyOf(secondYearCorporateTax);
            warnings = List.copyOf(warnings);
        }

        @Override
        public CalculatorRequests withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }
    }

    /**
     * A plan and what in it a calculator is opened on (its subject): one of its years (the tax calculators), a person,
     * an account, a corporation or a trust; none, the household (personal tax, child benefits).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class FromPlanRequest {

        @NotNull
        ProjectionRequest plan;

        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Subject subject;

        public Optional<Subject> findSubject() {
            return Optional.ofNullable(subject);
        }

        @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
        @JsonSubTypes({
            @JsonSubTypes.Type(value = Subject.OfYear.class, name = "YEAR"),
            @JsonSubTypes.Type(value = Subject.OfPerson.class, name = "PERSON"),
            @JsonSubTypes.Type(value = Subject.OfAccount.class, name = "ACCOUNT"),
            @JsonSubTypes.Type(value = Subject.OfCorporation.class, name = "CORPORATION"),
            @JsonSubTypes.Type(value = Subject.OfTrust.class, name = "TRUST")
        })
        public sealed interface Subject {

            @Value
            @With
            @Builder(toBuilder = true)
            @Jacksonized
            class OfYear implements Subject {
                @NotNull
                Year year;
            }

            @Value
            @With
            @Builder(toBuilder = true)
            @Jacksonized
            class OfPerson implements Subject {
                @NotNull
                @NotBlank
                PersonId personId;
            }

            @Value
            @With
            @Builder(toBuilder = true)
            @Jacksonized
            class OfAccount implements Subject {
                @NotNull
                @NotBlank
                AccountId accountId;
            }

            @Value
            @With
            @Builder(toBuilder = true)
            @Jacksonized
            class OfCorporation implements Subject {
                @NotNull
                @NotBlank
                CorporationId corporationId;
            }

            @Value
            @With
            @Builder(toBuilder = true)
            @Jacksonized
            class OfTrust implements Subject {
                @NotNull
                @NotBlank
                TrustId trustId;

                @JsonProperty
                @Getter(AccessLevel.NONE)
                @Nullable
                Year year;

                public Optional<Year> findYear() {
                    return Optional.ofNullable(year);
                }
            }
        }
    }

    /**
     * Money is nominal CAD, unrounded; each year and the totals also carry a "real" block in startDate dollars.
     *
     * @param warnings about the run, its inputs as well as its outcome, whatever years it gives
     * @param years    every year, or those a caller asked for ({@link #within})
     */
    @With
    @Builder(toBuilder = true)
    record ProjectionResponse(
            Engine engine, List<NominalAndReal<Warning>> warnings, Summary summary, List<YearProjection> years)
            implements Warned<ProjectionResponse> {

        /** The amounts the request typed finer than their lines: no year, so the same in real dollars. */
        @Override
        public ProjectionResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder()
                    .warnings(Warned.plus(
                            warnings,
                            taken.stream()
                                    .map(w -> NominalAndReal.of(w, Factor.ONE))
                                    .toList()))
                    .build();
        }

        public ProjectionResponse {
            requireNonNull(engine);
            warnings = List.copyOf(warnings);
            requireNonNull(summary);
            years = List.copyOf(years);
        }

        /** The same projection, with only the years in the range: the run is the same, only less is written. */
        public ProjectionResponse within(YearRange range) {
            return withYears(
                    years.stream().filter(y -> range.includes(y.year())).toList());
        }

        /**
         * The plan's outcome as a whole.
         *
         * @param retirementStartDate when the first person retires (not before startDate); expenses without a
         *     startDate begin here
         * @param cashFlowAccountId   the household's cash-flow account: the one marked, else the one normalization
         *     picked or added
         * @param freezes             the estate freezes that took effect, as at the end of the plan (its real dollars)
         */
        @Builder(toBuilder = true)
        public record Summary(
                LocalDate startDate,
                LocalDate retirementStartDate,
                AccountId cashFlowAccountId,
                Year lastYear,
                List<Milestone> milestones,
                List<ProjectedEvent> events,
                List<NominalAndReal<Estate>> estates,
                List<NominalAndReal<EstateFreezeOutcome>> freezes,
                PlanTotals totals,
                @JsonIgnore @Nullable Year firstFailureYear,
                @Planner @JsonIgnore @Nullable NominalAndReal<Money> lowestReserve) {

            public Summary {
                requireNonNull(startDate);
                requireNonNull(retirementStartDate);
                requireNonNull(cashFlowAccountId);
                requireNonNull(lastYear);
                milestones = List.copyOf(milestones);
                events = List.copyOf(events);
                estates = List.copyOf(estates);
                freezes = List.copyOf(freezes);
                requireNonNull(totals);
            }
        }
    }
}
