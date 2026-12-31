package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.planning.account.AccountKinds;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.projection.PlanInputSummarizer.PlanInputSummary;
import com.jagsits.financial.planning.projection.PlanInputSummarizer.PlanInputSummaryRequest;
import com.jagsits.financial.planning.projection.ProjectionComparator.CompareRequest;
import com.jagsits.financial.planning.projection.ProjectionComparator.ProjectionComparison;
import com.jagsits.financial.planning.projection.ProjectionEngine.BandChoices;
import com.jagsits.financial.planning.projection.ProjectionEngine.BandChoicesRequest;
import com.jagsits.financial.planning.projection.ProjectionEngine.CalculatorRequests;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import io.swagger.v3.oas.annotations.Operation;
import java.util.Arrays;
import java.util.List;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/projections")
@RequiredArgsConstructor
class ProjectionController {

    private final ProjectionEngine engine;
    private final ProjectionComparator comparator;
    private final FromPlan fromPlan;
    private final PlanProvinces provinces;
    private final PlanInputSummarizer inputSummarizer;
    private final TopUps topUps = TopUps.builder()
            .accountTypes(AccountKinds.taxedOnWithdrawal())
            .pools(Arrays.stream(DividendPool.values())
                    .filter(pool -> pool.type() != DividendType.CAPITAL)
                    .toList())
            .build();

    @Operation(
            summary = "Projection",
            description = "A household's plan projected year by year to its end: the summary of its outcome"
                    + " (its milestones, lifetime totals, events, estates and freezes) and its"
                    + " warnings.")
    @PostMapping
    public ProjectionResponse project(
            @RequestBody ProjectionRequest request,
            @RequestParam(defaultValue = "false") boolean explain,
            @RequestParam(defaultValue = "all") String years) {
        var range = YearRange.parse(years, "years");
        return engine.project(request, explain).within(range);
    }

    @Operation(
            summary = "Plan provinces",
            description = "The provinces a plan's people and corporations can be in (those every area that"
                    + " works out their year has rules for), and the default.")
    @GetMapping("/provinces")
    public PlanProvinces.Offered provinces() {
        return provinces.offered();
    }

    @Operation(
            summary = "Income target top-ups",
            description = "What can top an income target's taxable income up: the account types whose"
                    + " withdrawals are taxable income, and the corporations' dividend pools that pay"
                    + " taxable dividends.")
    @GetMapping("/top-ups")
    public TopUps topUps() {
        return topUps;
    }

    @Operation(
            summary = "Calculator requests from a plan",
            description = "The requests the calculators take, filled in from a plan's first year, for a"
                    + " calculator's page to start from the plan.")
    @PostMapping("/calculator-requests")
    public CalculatorRequests calculatorRequests(@RequestBody FromPlanRequest request) {
        return fromPlan.calculatorRequests(request);
    }

    @Operation(
            summary = "Band fill targets",
            description = "A plan's income bands' fill targets: each band's marginal rates for its person"
                    + " where they live and at their age on the day it starts, in the plan's first"
                    + " year; a band is each taxpayer's from the plan's start where none is given.")
    @PostMapping("/band-choices")
    public BandChoices bandChoices(@RequestBody BandChoicesRequest request) {
        return fromPlan.bandChoices(request);
    }

    @Operation(
            summary = "Compare two plans",
            description = "Two plans projected side by side with nominal and real deltas for lifetime totals,"
                    + " estate breakdown, government benefits, and aligned calendar years.")
    @PostMapping("/compare")
    public ProjectionComparison compare(@RequestBody CompareRequest request) {
        return comparator.compare(request);
    }

    @Operation(
            summary = "Plan input summary",
            description = "Opening and start-year totals of a plan's incomes, accounts, debts, properties,"
                    + " and life insurance, without running a full projection.")
    @PostMapping("/input-summary")
    public PlanInputSummary inputSummary(@RequestBody PlanInputSummaryRequest request) {
        return inputSummarizer.summarize(request);
    }

    /**
     * What can top an income target's taxable income up (`@ValidTopUps`): the accounts of these types, and a
     * corporation's dividends from these pools (a capital dividend adds no income).
     */
    @Builder(toBuilder = true)
    public record TopUps(List<AccountType> accountTypes, List<DividendPool> pools) {

        public TopUps {
            accountTypes = List.copyOf(accountTypes);
            pools = List.copyOf(pools);
        }
    }
}
