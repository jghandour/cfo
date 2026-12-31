package com.jagsits.financial.planning.investment;

import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;

/**
 * Read-only view of {@link TradeRecord} for quoting, valuation, and copied {@code CorporateYearRun}s that must never
 * publish trades or mutate shared cross-owner loss state.
 */
public interface TradeQueries {

    int superficialLossPeriodDays();

    int publishedVersion();

    boolean hasWindingUpOn(CorporationId corporation, LocalDate day);

    TradeRecord.Valued corporationValued(CorporationId corporation, TaxYear valuedYear, PropertyTrades trades);

    PropertyTrades.Denied corporationDenied(CorporationId corporation, Year year, PropertyTrades live);

    PropertyTrades.Denied corporationDenied(CorporationId corporation, TaxYear taxYear, PropertyTrades live);

    TradeRecord.QuoteRealized corporationRealizedByDayForQuote(
            CorporationId corporation, TaxYear taxYear, PropertyTrades live, LocalDate throughDay);

    SortedMap<LocalDate, Money> corporationDeniedByDayWithRealized(
            CorporationId corporation, TaxYear taxYear, PropertyTrades live, SortedMap<LocalDate, Money> realizedByDay);

    SortedMap<LocalDate, Money> corporationDeniedByDayForQuote(
            CorporationId corporation, TaxYear taxYear, PropertyTrades live);

    Money corporationSchedule6Gains(CorporationId corporation, Year year, PropertyTrades trades);

    Money corporationSchedule6Gains(CorporationId corporation, TaxYear taxYear, PropertyTrades trades);

    Optional<CapitalPropertyResponse.Schedule6> corporationSchedule6(
            CorporationId corporation, Year year, PropertyTrades trades);

    Optional<CapitalPropertyResponse.Schedule6> corporationSchedule6(
            CorporationId corporation, TaxYear taxYear, PropertyTrades trades);

    List<SuspendedLoss> suspendedAtEnd(CorporationId corporation, Year year);

    List<SuspendedLoss> suspendedAtEnd(CorporationId corporation, TaxYear taxYear);

    List<SuspendedLoss> passedOn(CorporationId corporation, Year year);

    List<SuspendedLoss> passedOn(CorporationId corporation, TaxYear taxYear);
}
