package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.jagsits.financial.common.Futures;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import jakarta.validation.Validator;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.core.task.AsyncTaskExecutor;

@RequiredArgsConstructor
class DefaultProjectionComparator implements ProjectionComparator {

    private final Validator validator;
    private final ProjectionEngine projections;
    private final String engineVersion;
    private final AsyncTaskExecutor parallelRuns;

    @Override
    public ProjectionComparison compare(CompareRequest request) {
        InvalidRequestException.throwIfInvalid(validator, request);
        var errors = new ArrayList<ValidationError>();
        collectPlanErrors("baseline.", request.getBaseline(), errors);
        collectPlanErrors("comparison.", request.getComparison(), errors);
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        var baselineFuture =
                parallelRuns.submitCompletable(() -> projections.project(request.getBaseline(), RunInputs.PLAN, false));
        var comparisonFuture = parallelRuns.submitCompletable(
                () -> projections.project(request.getComparison(), RunInputs.PLAN, false));
        try {
            var baseline = Futures.join(baselineFuture);
            var comparison = Futures.join(comparisonFuture);
            return compare(baseline, comparison);
        } catch (RuntimeException e) {
            baselineFuture.cancel(true);
            comparisonFuture.cancel(true);
            throw e;
        }
    }

    @Override
    public ProjectionComparison compare(ProjectionResponse baseline, ProjectionResponse comparison) {
        var baselineSummary = summarize(baseline);
        var comparisonSummary = summarize(comparison);
        var tables = baseline.engine().tablesUsed().plus(comparison.engine().tablesUsed());
        return ProjectionComparison.builder()
                .engine(Engine.of(engineVersion, tables))
                .baseline(baselineSummary)
                .comparison(comparisonSummary)
                .fundingStatus(fundingStatus(baselineSummary.funded(), comparisonSummary.funded()))
                .deltas(NominalAndReal.<DeltaAmounts>builder()
                        .nominal(deltaAmounts(
                                baselineSummary.amounts().nominal(),
                                comparisonSummary.amounts().nominal()))
                        .real(deltaAmounts(
                                baselineSummary.amounts().real(),
                                comparisonSummary.amounts().real()))
                        .build())
                .years(alignYears(baseline, comparison))
                .build();
    }

    private void collectPlanErrors(String prefix, ProjectionRequest plan, List<ValidationError> errors) {
        try {
            projections.validate(plan);
        } catch (InvalidRequestException e) {
            errors.addAll(e.under(prefix).getErrors());
        }
    }

    private static PlanSummary summarize(ProjectionResponse response) {
        var summary = response.summary();
        var firstFailure = summary.firstFailureYear() != null
                ? summary.firstFailureYear()
                : summary.totals().firstShortfallYear();
        return PlanSummary.builder()
                .startDate(summary.startDate())
                .retirementStartDate(summary.retirementStartDate())
                .lastYear(summary.lastYear())
                .funded(firstFailure == null)
                .firstShortfallYear(firstFailure)
                .amounts(NominalAndReal.<SummaryAmounts>builder()
                        .nominal(summaryAmounts(response, true))
                        .real(summaryAmounts(response, false))
                        .build())
                .warnings(response.warnings())
                .build();
    }

    private static SummaryAmounts summaryAmounts(ProjectionResponse response, boolean nominal) {
        var summary = response.summary();
        var flows = nominal ? summary.totals().nominal() : summary.totals().real();
        var endMilestone = summary.milestones().stream()
                .filter(m -> m.type() == Milestone.Type.END_OF_PLAN)
                .findFirst()
                .orElse(
                        summary.milestones().isEmpty()
                                ? null
                                : summary.milestones().getLast());
        var endNetWorth = endMilestone == null ? null : (nominal ? endMilestone.nominal() : endMilestone.real());
        Money afterTaxEstate = endNetWorth == null
                ? Money.ZERO
                : requireNonNullElse(endNetWorth.afterTaxEstate(), endNetWorth.total());
        Money toHeirs = endNetWorth == null ? Money.ZERO : requireNonNullElse(endNetWorth.toHeirs(), afterTaxEstate);

        var lastYear = summary.lastYear();
        var allEstates = summary.estates().stream()
                .map(nr -> nominal ? nr.nominal() : nr.real())
                .toList();
        Money grossEstate = allEstates.stream()
                .filter(e -> Year.from(e.date()).equals(lastYear))
                .map(Estate::grossAssets)
                .collect(Money.summing());
        Money unpaidProbate = allEstates.stream()
                .filter(e -> Year.from(e.date()).equals(lastYear) || e.afterTaxEstate() != null)
                .map(e -> e.probate().tax())
                .collect(Money.summing());
        Money finalReturnTax = flows.sharesFinalReturnTax().plus(flows.realEstateFinalReturnTax());
        Money corporateWindUpTax = flows.sharesEstateTax();
        Money totalProbate = flows.probate().plus(unpaidProbate);
        Money personalTax = flows.personalTax().plus(flows.reassessedTax());
        Money corporateTax = flows.corporateTax().plus(flows.corporateReassessedTax());
        Money trustTax = flows.trustTax();
        Money deathTax = totalProbate
                .plus(finalReturnTax)
                .plus(corporateWindUpTax)
                .plus(requireNonNullElse(flows.estateTax(), Money.ZERO));
        Money lifetimeTax = flows.totalTax().plus(unpaidProbate);

        var pensions = flows.governmentPensions();
        Money cpp = pensions.cpp().total();
        Money oas = pensions.oas().net();
        Money gis = pensions.gis().total();
        Money governmentBenefits = pensions.total();

        var reserve = summary.lowestReserve();
        Money lowestReserve = reserve == null ? Money.ZERO : (nominal ? reserve.nominal() : reserve.real());

        return SummaryAmounts.builder()
                .toHeirs(toHeirs)
                .afterTaxEstate(afterTaxEstate)
                .grossEstate(grossEstate)
                .finalReturnTax(finalReturnTax)
                .corporateWindUpTax(corporateWindUpTax)
                .probate(totalProbate)
                .lifetimeTax(lifetimeTax)
                .personalTax(personalTax)
                .corporateTax(corporateTax)
                .trustTax(trustTax)
                .deathTax(deathTax)
                .governmentBenefits(governmentBenefits)
                .cpp(cpp)
                .oas(oas)
                .gis(gis)
                .lifetimeSpending(flows.spending())
                .shortfall(flows.shortfall())
                .lowestReserve(lowestReserve)
                .build();
    }

    private static DeltaAmounts deltaAmounts(SummaryAmounts base, SummaryAmounts cmp) {
        return DeltaAmounts.builder()
                .toHeirs(higherIsBetter(base.toHeirs(), cmp.toHeirs()))
                .afterTaxEstate(higherIsBetter(base.afterTaxEstate(), cmp.afterTaxEstate()))
                .grossEstate(higherIsBetter(base.grossEstate(), cmp.grossEstate()))
                .finalReturnTax(lowerIsBetter(base.finalReturnTax(), cmp.finalReturnTax()))
                .corporateWindUpTax(lowerIsBetter(base.corporateWindUpTax(), cmp.corporateWindUpTax()))
                .probate(lowerIsBetter(base.probate(), cmp.probate()))
                .lifetimeTax(lowerIsBetter(base.lifetimeTax(), cmp.lifetimeTax()))
                .personalTax(lowerIsBetter(base.personalTax(), cmp.personalTax()))
                .corporateTax(lowerIsBetter(base.corporateTax(), cmp.corporateTax()))
                .trustTax(lowerIsBetter(base.trustTax(), cmp.trustTax()))
                .deathTax(lowerIsBetter(base.deathTax(), cmp.deathTax()))
                .governmentBenefits(higherIsBetter(base.governmentBenefits(), cmp.governmentBenefits()))
                .cpp(higherIsBetter(base.cpp(), cmp.cpp()))
                .oas(higherIsBetter(base.oas(), cmp.oas()))
                .gis(higherIsBetter(base.gis(), cmp.gis()))
                .lifetimeSpending(neutral(base.lifetimeSpending(), cmp.lifetimeSpending()))
                .shortfall(lowerIsBetter(base.shortfall(), cmp.shortfall()))
                .lowestReserve(higherIsBetter(base.lowestReserve(), cmp.lowestReserve()))
                .build();
    }

    private static Map<Year, Money> unpaidProbateByYear(ProjectionResponse response, boolean nominal) {
        var lastYear = response.summary().lastYear();
        var map = new LinkedHashMap<Year, Money>();
        for (var nr : response.summary().estates()) {
            var estate = nominal ? nr.nominal() : nr.real();
            var year = Year.from(estate.date());
            if (year.equals(lastYear) || estate.afterTaxEstate() != null) {
                map.merge(year, estate.probate().tax(), Money::plus);
            }
        }
        return map;
    }

    private static List<ComparisonYear> alignYears(ProjectionResponse baseline, ProjectionResponse comparison) {
        var baseByYear = new LinkedHashMap<Year, YearProjection>();
        baseline.years().forEach(y -> baseByYear.put(y.year(), y));
        var cmpByYear = new LinkedHashMap<Year, YearProjection>();
        comparison.years().forEach(y -> cmpByYear.put(y.year(), y));

        var baseProbateNom = unpaidProbateByYear(baseline, true);
        var baseProbateReal = unpaidProbateByYear(baseline, false);
        var cmpProbateNom = unpaidProbateByYear(comparison, true);
        var cmpProbateReal = unpaidProbateByYear(comparison, false);

        var allYears = new TreeSet<Year>();
        allYears.addAll(baseByYear.keySet());
        allYears.addAll(cmpByYear.keySet());

        Money baseCumNom = Money.ZERO;
        Money baseCumReal = Money.ZERO;
        Money cmpCumNom = Money.ZERO;
        Money cmpCumReal = Money.ZERO;

        var rows = new ArrayList<ComparisonYear>(allYears.size());
        for (var year : allYears) {
            var baseY = baseByYear.get(year);
            var cmpY = cmpByYear.get(year);

            NominalAndReal<YearSide> baseSide = null;
            if (baseY != null) {
                Money addProbateNom = baseProbateNom.getOrDefault(year, Money.ZERO);
                Money addProbateReal = baseProbateReal.getOrDefault(year, Money.ZERO);
                baseCumNom = baseCumNom.plus(baseY.nominal().flows().totalTax()).plus(addProbateNom);
                baseCumReal = baseCumReal.plus(baseY.real().flows().totalTax()).plus(addProbateReal);
                baseSide = NominalAndReal.<YearSide>builder()
                        .nominal(yearSide(baseY, baseline, true, addProbateNom, baseCumNom))
                        .real(yearSide(baseY, baseline, false, addProbateReal, baseCumReal))
                        .build();
            }

            NominalAndReal<YearSide> cmpSide = null;
            if (cmpY != null) {
                Money addProbateNom = cmpProbateNom.getOrDefault(year, Money.ZERO);
                Money addProbateReal = cmpProbateReal.getOrDefault(year, Money.ZERO);
                cmpCumNom = cmpCumNom.plus(cmpY.nominal().flows().totalTax()).plus(addProbateNom);
                cmpCumReal = cmpCumReal.plus(cmpY.real().flows().totalTax()).plus(addProbateReal);
                cmpSide = NominalAndReal.<YearSide>builder()
                        .nominal(yearSide(cmpY, comparison, true, addProbateNom, cmpCumNom))
                        .real(yearSide(cmpY, comparison, false, addProbateReal, cmpCumReal))
                        .build();
            }

            var ages = cmpY != null ? cmpY.ages() : requireNonNull(baseY).ages();
            boolean baseFunded = baseY == null || isYearFunded(baseY, baseline);
            boolean cmpFunded = cmpY == null || isYearFunded(cmpY, comparison);
            var baseNom = baseSide != null ? baseSide.nominal() : zeroYearSide(baseCumNom);
            var baseReal = baseSide != null ? baseSide.real() : zeroYearSide(baseCumReal);
            var cmpNom = cmpSide != null ? cmpSide.nominal() : zeroYearSide(cmpCumNom);
            var cmpReal = cmpSide != null ? cmpSide.real() : zeroYearSide(cmpCumReal);

            rows.add(ComparisonYear.builder()
                    .year(year)
                    .ages(ages)
                    .fundingStatus(fundingStatus(baseFunded, cmpFunded))
                    .baseline(baseSide)
                    .comparison(cmpSide)
                    .deltas(NominalAndReal.<YearDeltas>builder()
                            .nominal(yearDeltas(baseNom, cmpNom))
                            .real(yearDeltas(baseReal, cmpReal))
                            .build())
                    .build());
        }
        return rows;
    }

    private static boolean isYearFunded(YearProjection year, ProjectionResponse response) {
        if (!year.isFunded()) {
            return false;
        }
        for (var nr : year.corporations().values()) {
            for (var cur = nr.nominal(); cur != null; cur = cur.earlierYear()) {
                if (!cur.shortfall().isZero()) {
                    return false;
                }
            }
        }
        for (var w : response.warnings()) {
            var nominal = w.nominal();
            if (year.year().equals(nominal.year())
                    && (Solver.leavesBooksApproximate(nominal) || "SALARY_NOT_PAID".equals(nominal.code()))) {
                return false;
            }
        }
        return true;
    }

    private static YearSide yearSide(
            YearProjection year,
            ProjectionResponse response,
            boolean nominal,
            Money unpaidProbate,
            Money cumulativeTax) {
        var amounts = nominal ? year.nominal() : year.real();
        var flows = amounts.flows();
        Money afterTaxEstate = amounts.netWorth().afterTaxEstate();
        if (afterTaxEstate == null && year.year().equals(response.summary().lastYear())) {
            afterTaxEstate = response.summary().milestones().stream()
                    .filter(m -> m.type() == Milestone.Type.END_OF_PLAN)
                    .findFirst()
                    .map(m -> nominal ? m.nominal().afterTaxEstate() : m.real().afterTaxEstate())
                    .orElse(null);
        }
        return YearSide.builder()
                .netWorth(amounts.netWorth().total())
                .accountBalances(amounts.accountBalances())
                .corporateNetWorth(amounts.netWorth().corporations())
                .totalTax(flows.totalTax().plus(unpaidProbate))
                .cumulativeTax(cumulativeTax)
                .personalTax(flows.personalTax().plus(flows.reassessedTax()))
                .corporateTax(flows.corporateTax().plus(flows.corporateReassessedTax()))
                .trustTax(flows.trustTax())
                .income(flows.income())
                .governmentBenefits(flows.governmentPensions().total())
                .spending(flows.spending())
                .shortfall(flows.shortfall())
                .afterTaxEstate(requireNonNullElse(afterTaxEstate, Money.ZERO))
                .build();
    }

    private static YearSide zeroYearSide(Money cumulativeTax) {
        return YearSide.builder()
                .netWorth(Money.ZERO)
                .accountBalances(Money.ZERO)
                .corporateNetWorth(Money.ZERO)
                .totalTax(Money.ZERO)
                .cumulativeTax(cumulativeTax)
                .personalTax(Money.ZERO)
                .corporateTax(Money.ZERO)
                .trustTax(Money.ZERO)
                .income(Money.ZERO)
                .governmentBenefits(Money.ZERO)
                .spending(Money.ZERO)
                .shortfall(Money.ZERO)
                .afterTaxEstate(Money.ZERO)
                .build();
    }

    private static YearDeltas yearDeltas(YearSide base, YearSide cmp) {
        return YearDeltas.builder()
                .netWorth(higherIsBetter(base.netWorth(), cmp.netWorth()))
                .accountBalances(higherIsBetter(base.accountBalances(), cmp.accountBalances()))
                .corporateNetWorth(higherIsBetter(base.corporateNetWorth(), cmp.corporateNetWorth()))
                .totalTax(lowerIsBetter(base.totalTax(), cmp.totalTax()))
                .cumulativeTax(lowerIsBetter(base.cumulativeTax(), cmp.cumulativeTax()))
                .personalTax(lowerIsBetter(base.personalTax(), cmp.personalTax()))
                .corporateTax(lowerIsBetter(base.corporateTax(), cmp.corporateTax()))
                .trustTax(lowerIsBetter(base.trustTax(), cmp.trustTax()))
                .income(neutral(base.income(), cmp.income()))
                .governmentBenefits(higherIsBetter(base.governmentBenefits(), cmp.governmentBenefits()))
                .spending(neutral(base.spending(), cmp.spending()))
                .shortfall(lowerIsBetter(base.shortfall(), cmp.shortfall()))
                .afterTaxEstate(higherIsBetter(base.afterTaxEstate(), cmp.afterTaxEstate()))
                .build();
    }

    private static FundingStatus fundingStatus(boolean baseFunded, boolean cmpFunded) {
        if (baseFunded && cmpFunded) {
            return FundingStatus.BOTH_FUNDED;
        }
        if (cmpFunded) {
            return FundingStatus.COMPARISON_FUNDED;
        }
        if (baseFunded) {
            return FundingStatus.BASELINE_FUNDED;
        }
        return FundingStatus.BOTH_SHORT;
    }

    private static Delta higherIsBetter(Money base, Money cmp) {
        Money diff = cmp.minus(base);
        Direction dir =
                diff.isZero() ? Direction.NEUTRAL : diff.isPositive() ? Direction.FAVOURABLE : Direction.UNFAVOURABLE;
        return Delta.builder()
                .amount(diff)
                .rate(shareOf(diff, base))
                .direction(dir)
                .build();
    }

    private static Delta lowerIsBetter(Money base, Money cmp) {
        Money diff = cmp.minus(base);
        Direction dir =
                diff.isZero() ? Direction.NEUTRAL : diff.isNegative() ? Direction.FAVOURABLE : Direction.UNFAVOURABLE;
        return Delta.builder()
                .amount(diff)
                .rate(shareOf(diff, base))
                .direction(dir)
                .build();
    }

    private static Delta neutral(Money base, Money cmp) {
        Money diff = cmp.minus(base);
        return Delta.builder()
                .amount(diff)
                .rate(shareOf(diff, base))
                .direction(Direction.NEUTRAL)
                .build();
    }

    private static @Nullable Rate shareOf(Money diff, Money base) {
        return base.isZero() ? null : diff.shareOf(base.abs());
    }
}
