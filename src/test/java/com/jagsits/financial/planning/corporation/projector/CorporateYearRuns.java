package com.jagsits.financial.planning.corporation.projector;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.PersonsExcludedDividends;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The smallest way to a corporation's year run in a test: its state from the corporation's JSON (its accounts as given,
 * nothing else of the plan: no holders, no other owners' trades or gains, prices and returns flat), and its year's
 * inputs with the flows a test gives, nothing before the plan's start.
 */
final class CorporateYearRuns {

    static final Year YEAR = Year.of(2026);

    private CorporateYearRuns() {}

    /** Its state at the year's start, as the projection builds it for a corporation alone in its plan. */
    static CorporationState state(String corporationJson) {
        return state(Json.mapper().readValue(corporationJson, Corporation.class), YEAR.atDay(1));
    }

    /** Its state at the plan's start, {@code planStart}, the corporation alone in its plan. */
    static CorporationState state(Corporation corporation, LocalDate planStart) {
        var trades = mock(TradeRecord.class);
        when(trades.corporationDenied(any(), any(TaxYear.class), any())).thenReturn(PropertyTrades.Denied.NONE);
        when(trades.corporationSchedule6Gains(any(), any(TaxYear.class), any())).thenReturn(Money.ZERO);
        return new CorporationState(
                facts(corporation, planStart),
                policies(LossHarvesting.OFF),
                market(),
                trades,
                new InterCorporateLoanBook(
                        List.of(),
                        Timeline.of(planStart, List.of()),
                        mock(LifeEvents.class),
                        mock(Associations.class),
                        List.of(corporation)));
    }

    /** The corporation of this JSON with its taxation years ending June 30 (T2 line 061). */
    static Corporation endingJune30(String corporationJson) {
        return Json.mapper().readValue(corporationJson, Corporation.class).withTaxYearEnd(MonthDay.parse("--06-30"));
    }

    /** Prices and returns flat. */
    static Market market() {
        return Market.constant(
                Assumptions.builder()
                        .inflationRate(Rate.ZERO)
                        .wageGrowthRate(Rate.ZERO)
                        .shelterRate(Rate.ZERO)
                        .indexationRate(Rate.ZERO)
                        .build(),
                YEAR);
    }

    /** A corporation's facts alone in its plan: no holders, nothing passed on, it doesn't close. */
    static CorporationState.Facts facts(Corporation corporation, LocalDate planStart) {
        return CorporationState.Facts.builder()
                .holders(CorporateHolders.Facts.builder()
                        .corporation(corporation)
                        .holders(List.of())
                        .notAtArmsLength(Map.of())
                        .atTheDistribution(Map.of())
                        .dividendFacts(mock(DividendFacts.class))
                        .planStart(planStart)
                        .passedTo(Map.of())
                        .acquiredOn(Map.of())
                        .shareholdersOnDay(Shareholders.AS_ENTERED)
                        .events(mock(LifeEvents.class))
                        .build())
                .excluded(mock(PersonsExcludedDividends.class))
                .deliveries(Map.of())
                .distributed(List.of())
                .closingPolicies(List.of())
                .build();
    }

    /** No funding rule of the plan's (its funding order), class dividends from no pools. */
    static CorporatePolicies policies(LossHarvesting lossHarvesting) {
        return CorporatePolicies.builder()
                .funding(Map.of())
                .dividendPools(mock(FundingDividendPools.class))
                .lossHarvesting(lossHarvesting)
                .build();
    }

    /** The year's inputs with these flows planned, opened on January 1, nothing owed or paid before. */
    static CorporateYearInputs inputs(List<CorporateFlow> planned) {
        return CorporateYearInputs.builder()
                .taxYear(TaxYear.calendar(YEAR))
                .opened(YEAR.atDay(1))
                .openingCash(Money.ZERO)
                .planned(planned)
                .paidBeforeStart(List.of())
                .beforeStart(BusinessAccruals.BeforeStart.NONE)
                .slipsBeforeStart(Map.of())
                .remittancesDue(new TreeMap<>())
                .payrollTaxOwing(Money.ZERO)
                .payrollTaxInstalmentsBeforeStart(Money.ZERO)
                .hstIneligible(false)
                .index(Factor.ONE)
                .yearFactor(Factor.ONE)
                .closes(LocalDate.MAX)
                .build();
    }

    /** Its year's first round's run, begun with no tax payments, none of its days applied. */
    static CorporateYearRun begin(CorporationState state, CorporateYearInputs inputs, CorporationId id) {
        return OpenCorporateYear.begin(state, inputs, id, OpenCorporateYear.firstKey(List.of()));
    }
}
