package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

public interface ProjectionComparator {

    /**
     * Compares two plans side by side: projects both and computes nominal and real deltas for lifetime KPIs, estate
     * breakdown, and aligned year-by-year trajectories.
     *
     * @throws InvalidRequestException if either plan breaks any constraint (errors under baseline or comparison)
     */
    ProjectionComparison compare(CompareRequest request);

    /**
     * Compares two already-projected responses side by side (shared by plan comparison and stress comparison).
     */
    ProjectionComparison compare(ProjectionResponse baseline, ProjectionResponse comparison);

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class CompareRequest {

        /** The projection validates it (its errors under baseline). */
        @NotNull
        ProjectionRequest baseline;

        /** The projection validates it (its errors under comparison). */
        @NotNull
        ProjectionRequest comparison;
    }

    /** Whether a delta is favourable, unfavourable, or neutral for the comparison plan relative to the baseline. */
    enum Direction {
        FAVOURABLE,
        UNFAVOURABLE,
        NEUTRAL
    }

    /** Combined funding outcome of baseline and comparison plans (or of a single aligned calendar year). */
    enum FundingStatus {
        BOTH_FUNDED,
        COMPARISON_FUNDED,
        BASELINE_FUNDED,
        BOTH_SHORT
    }

    /**
     * Side-by-side comparison of two projections: lifetime summaries, server-computed deltas, and aligned calendar
     * years.
     */
    @Builder(toBuilder = true)
    record ProjectionComparison(
            Engine engine,
            PlanSummary baseline,
            PlanSummary comparison,
            FundingStatus fundingStatus,
            NominalAndReal<DeltaAmounts> deltas,
            List<ComparisonYear> years,
            List<Warning> warnings)
            implements Warned<ProjectionComparison> {

        @Override
        public ProjectionComparison withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static ProjectionComparisonBuilder builder() {
            return new ProjectionComparisonBuilder().warnings(List.of());
        }

        public ProjectionComparison {
            requireNonNull(engine);
            requireNonNull(baseline);
            requireNonNull(comparison);
            requireNonNull(fundingStatus);
            requireNonNull(deltas);
            years = List.copyOf(years);
            warnings = List.copyOf(warnings);
        }
    }

    /** Headline dates, funding status, warnings, and lifetime/estate figures for one side of the comparison. */
    @Builder(toBuilder = true)
    record PlanSummary(
            LocalDate startDate,
            LocalDate retirementStartDate,
            Year lastYear,
            boolean funded,
            @Nullable Year firstShortfallYear,
            NominalAndReal<SummaryAmounts> amounts,
            List<NominalAndReal<Warning>> warnings) {

        public static PlanSummaryBuilder builder() {
            return new PlanSummaryBuilder().warnings(List.of());
        }

        public PlanSummary {
            requireNonNull(startDate);
            requireNonNull(retirementStartDate);
            requireNonNull(lastYear);
            requireNonNull(amounts);
            warnings = List.copyOf(warnings);
        }
    }

    /** Lifetime, estate, tax, benefit, and reserve figures in either nominal or real dollars. */
    @Builder(toBuilder = true)
    record SummaryAmounts(
            @Planner Money toHeirs,
            @Planner Money afterTaxEstate,
            @Planner Money grossEstate,
            @Planner Money finalReturnTax,
            @Planner Money corporateWindUpTax,
            @Planner Money probate,
            @Planner Money lifetimeTax,
            @Planner Money personalTax,
            @Planner Money corporateTax,
            @Planner Money trustTax,
            @Planner Money deathTax,
            @Planner Money governmentBenefits,
            @Planner Money cpp,
            @Planner Money oas,
            @Planner Money gis,
            @Planner Money lifetimeSpending,
            @Planner Money shortfall,
            @Planner Money lowestReserve) {

        public SummaryAmounts {
            requireNonNull(toHeirs);
            requireNonNull(afterTaxEstate);
            requireNonNull(grossEstate);
            requireNonNull(finalReturnTax);
            requireNonNull(corporateWindUpTax);
            requireNonNull(probate);
            requireNonNull(lifetimeTax);
            requireNonNull(personalTax);
            requireNonNull(corporateTax);
            requireNonNull(trustTax);
            requireNonNull(deathTax);
            requireNonNull(governmentBenefits);
            requireNonNull(cpp);
            requireNonNull(oas);
            requireNonNull(gis);
            requireNonNull(lifetimeSpending);
            requireNonNull(shortfall);
            requireNonNull(lowestReserve);
        }
    }

    /**
     * Comparison minus baseline for a single figure.
     *
     * @param rate comparison minus baseline as a share of baseline's magnitude; empty when baseline is zero
     */
    @Builder(toBuilder = true)
    record Delta(@Planner Money amount, @Planner @Nullable Rate rate, Direction direction) {

        public Delta {
            requireNonNull(amount);
            requireNonNull(direction);
        }
    }

    /** Headline KPI deltas (comparison minus baseline) in either nominal or real dollars. */
    @Builder(toBuilder = true)
    record DeltaAmounts(
            Delta toHeirs,
            Delta afterTaxEstate,
            Delta grossEstate,
            Delta finalReturnTax,
            Delta corporateWindUpTax,
            Delta probate,
            Delta lifetimeTax,
            Delta personalTax,
            Delta corporateTax,
            Delta trustTax,
            Delta deathTax,
            Delta governmentBenefits,
            Delta cpp,
            Delta oas,
            Delta gis,
            Delta lifetimeSpending,
            Delta shortfall,
            Delta lowestReserve) {

        public DeltaAmounts {
            requireNonNull(toHeirs);
            requireNonNull(afterTaxEstate);
            requireNonNull(grossEstate);
            requireNonNull(finalReturnTax);
            requireNonNull(corporateWindUpTax);
            requireNonNull(probate);
            requireNonNull(lifetimeTax);
            requireNonNull(personalTax);
            requireNonNull(corporateTax);
            requireNonNull(trustTax);
            requireNonNull(deathTax);
            requireNonNull(governmentBenefits);
            requireNonNull(cpp);
            requireNonNull(oas);
            requireNonNull(gis);
            requireNonNull(lifetimeSpending);
            requireNonNull(shortfall);
            requireNonNull(lowestReserve);
        }
    }

    /**
     * One calendar year aligned across baseline and comparison projections.
     *
     * @param baseline   empty when the calendar year exists only in the comparison projection (e.g. longevity)
     * @param comparison empty when the calendar year exists only in the baseline projection (e.g. early death)
     */
    @Builder(toBuilder = true)
    record ComparisonYear(
            Year year,
            Map<PersonId, Integer> ages,
            FundingStatus fundingStatus,
            @Nullable NominalAndReal<YearSide> baseline,
            @Nullable NominalAndReal<YearSide> comparison,
            NominalAndReal<YearDeltas> deltas) {

        public ComparisonYear {
            requireNonNull(year);
            ages = unmodifiableMap(new LinkedHashMap<>(ages));
            requireNonNull(fundingStatus);
            requireNonNull(deltas);
        }
    }

    /** One plan's figures for a single calendar year in nominal or real dollars. */
    @Builder(toBuilder = true)
    record YearSide(
            @Planner Money netWorth,
            @Planner Money accountBalances,
            @Planner Money corporateNetWorth,
            @Planner Money totalTax,
            @Planner Money cumulativeTax,
            @Planner Money personalTax,
            @Planner Money corporateTax,
            @Planner Money trustTax,
            @Planner Money income,
            @Planner Money governmentBenefits,
            @Planner Money spending,
            @Planner Money shortfall,
            @Planner Money afterTaxEstate) {

        public YearSide {
            requireNonNull(netWorth);
            requireNonNull(accountBalances);
            requireNonNull(corporateNetWorth);
            requireNonNull(totalTax);
            requireNonNull(cumulativeTax);
            requireNonNull(personalTax);
            requireNonNull(corporateTax);
            requireNonNull(trustTax);
            requireNonNull(income);
            requireNonNull(governmentBenefits);
            requireNonNull(spending);
            requireNonNull(shortfall);
            requireNonNull(afterTaxEstate);
        }
    }

    /** Year-level deltas (comparison minus baseline) in nominal or real dollars. */
    @Builder(toBuilder = true)
    record YearDeltas(
            Delta netWorth,
            Delta accountBalances,
            Delta corporateNetWorth,
            Delta totalTax,
            Delta cumulativeTax,
            Delta personalTax,
            Delta corporateTax,
            Delta trustTax,
            Delta income,
            Delta governmentBenefits,
            Delta spending,
            Delta shortfall,
            Delta afterTaxEstate) {

        public YearDeltas {
            requireNonNull(netWorth);
            requireNonNull(accountBalances);
            requireNonNull(corporateNetWorth);
            requireNonNull(totalTax);
            requireNonNull(cumulativeTax);
            requireNonNull(personalTax);
            requireNonNull(corporateTax);
            requireNonNull(trustTax);
            requireNonNull(income);
            requireNonNull(governmentBenefits);
            requireNonNull(spending);
            requireNonNull(shortfall);
            requireNonNull(afterTaxEstate);
        }
    }
}
