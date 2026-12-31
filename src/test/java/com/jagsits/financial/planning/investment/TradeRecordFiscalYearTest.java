package com.jagsits.financial.planning.investment;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.capital.CapitalPropertyTestUtils;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.planning.common.RequestCache;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A corporation whose taxation years end June 30 (s. 249(1)(a)): its trades fall in the year holding their day, each
 * filed with the calendar year it ends in (s. 249(1.1)), and the 30 days around a disposition (s. 40(3.3)(b)) reach
 * across its year end.
 */
class TradeRecordFiscalYearTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final AccountId ACCOUNT = AccountId.of("holdco-investments");
    private static final MonthDay JUNE_30 = MonthDay.parse("--06-30");

    private final CapitalPropertyCalculator calculator = CapitalPropertyTestUtils.calculator();

    /**
     * XEQT worth $1,500 at a $1,000 cost base sold whole: a $500 gain (s. 39(1)(a)). Sold June 30, 2026, it is the
     * year ending June 30, 2026's (Schedule 6 line 061 2026-06-30), and the year ending June 30, 2027 has none of it;
     * sold July 1, 2026, the year ending June 30, 2027's (line 061 2027-06-30), and the year ending June 30, 2026 none.
     * Worked from the Act before the engine ran (2026-12-10).
     */
    @Test
    void aSaleOnJune30AndOneOnJuly1FallInDifferentYears() {
        var june30 = sold(LocalDate.parse("2026-06-30"));
        var july1 = sold(LocalDate.parse("2026-07-01"));

        assertThat(record().corporationSchedule6(HOLDCO, Year.of(2026), june30)).hasValueSatisfying(s -> {
            assertThat(s.taxYearEnd()).isEqualTo(LocalDate.parse("2026-06-30"));
            assertThat(s.capitalGainsOrLosses()).isEqualTo(Money.of(500));
        });
        assertThat(record().corporationSchedule6(HOLDCO, Year.of(2027), june30)).isEmpty();

        assertThat(record().corporationSchedule6(HOLDCO, Year.of(2027), july1)).hasValueSatisfying(s -> {
            assertThat(s.taxYearEnd()).isEqualTo(LocalDate.parse("2027-06-30"));
            assertThat(s.capitalGainsOrLosses()).isEqualTo(Money.of(500));
        });
        assertThat(record().corporationSchedule6(HOLDCO, Year.of(2026), july1)).isEmpty();
    }

    /**
     * XEQT worth $1,000 at a $1,500 cost base sold whole on June 30, 2027, the last day of the year ending then: a $500
     * loss (s. 40(1)(b)). Bought back for $1,000 on July 10, 2027, ten days later and in the next taxation year, and
     * still held at the 30 days' end (July 30): the corporation is the transferor, so s. 40(3.3) applies and s. 40(3.4)
     * deems the loss nil and suspends it, $500 ((a), (b)); s. 54 "superficial loss" does not, its (h) excepting a
     * disposition s. 40(3.4) applies to. Bought back August 5, 36 days later, outside the period: no loss suspended.
     * Worked from the Act before the engine ran (2026-12-10).
     */
    @Test
    void aLossBoughtBackWithin30DaysAcrossTheYearEndIsSuspended() {
        assertThat(suspendedWithPurchaseOn(LocalDate.parse("2027-07-10")))
                .extracting(PropertyTrades.Suspended::loss)
                .containsExactly(Money.of(500));
        assertThat(suspendedWithPurchaseOn(LocalDate.parse("2027-08-05"))).isEmpty();
    }

    /**
     * A carried-in suspended loss covered by the corporation's own sole-owned holding yields a tight quote floor: a
     * trial sale leaving the position at or above the floor satisfies {@link PropertyTrades#holdsAtLeast} (and leaves
     * {@code byDay} empty), while a trial sale dropping below the floor fails the floor check so the quote recomputes
     * and catches the realization on that day. Duplicate same-day disposals of the same security across two accounts
     * fail closed ({@code safeFloorsValid == false}).
     */
    @Test
    void quoteSafeFloorsAcceptAboveFloorRejectBelowAndFailClosedOnDuplicates() {
        var portfolio = portfolio(Money.of(5_000), Money.of(6_000));
        var year2026 = trades();
        year2026.opened(ACCOUNT, portfolio, LocalDate.parse("2025-07-01"));
        var before = PropertyTrades.positions(ACCOUNT, portfolio);
        portfolio.deposit(Money.of(1_000));
        year2026.traded(ACCOUNT, portfolio, before, LocalDate.parse("2026-01-10"), true);
        before = PropertyTrades.positions(ACCOUNT, portfolio);
        portfolio.withdraw(Money.of(1_000));
        year2026.traded(ACCOUNT, portfolio, before, LocalDate.parse("2026-01-15"), true);

        var year2027 = trades();
        year2027.opened(ACCOUNT, portfolio, LocalDate.parse("2026-07-01"));

        var record = record();
        record.publishCorporation(HOLDCO, Year.of(2026), year2026);
        record.corporationFiled(HOLDCO, Year.of(2026), year2026);
        record.publishCorporation(HOLDCO, Year.of(2027), year2027);
        record.corporationFiled(HOLDCO, Year.of(2027), year2027);

        LocalDate quoteDay = LocalDate.parse("2027-09-15");
        var taxYear2028 = TaxYear.builder()
                .start(LocalDate.parse("2027-07-01"))
                .end(LocalDate.parse("2028-06-30"))
                .build();
        var base = trades();
        base.opened(ACCOUNT, portfolio, LocalDate.parse("2027-07-01"));

        var quoted = record.corporationRealizedByDayForQuote(HOLDCO, taxYear2028, base, quoteDay);
        assertThat(quoted.hasPending()).isTrue();
        assertThat(quoted.safeFloorsValid()).isTrue();
        assertThat(quoted.safeFloorsRequireSameBought()).isFalse();
        assertThat(quoted.yearSafeValid()).isTrue();
        assertThat(quoted.byDay()).isEmpty();

        // Trial sale leaving $3,000 (>= $1,000 floor): stays above floor and realizes nothing.
        var abovePortfolio = portfolio(Money.of(5_000), Money.of("5833.33"));
        var above = base.copy();
        var aboveBefore = PropertyTrades.positions(ACCOUNT, abovePortfolio);
        abovePortfolio.withdraw(Money.of(2_000));
        above.traded(ACCOUNT, abovePortfolio, aboveBefore, quoteDay, true);
        assertThat(above.sameMetadataForQuote(base)).isTrue();
        assertThat(above.holdsAtLeast(quoted.safeFloors(), quoteDay)).isTrue();
        assertThat(above.holdsAtLeastBetween(quoted.safeFloors(), taxYear2028.start(), quoteDay))
                .isTrue();
        assertThat(above.sameLossesBefore(quoteDay, base, quoteDay)).isTrue();
        // On a later day, the loss booked on quoteDay must fail sameLossesBefore so cross-day reuse recomputes.
        assertThat(above.sameLossesBefore(quoteDay.plusDays(1), base, quoteDay)).isFalse();
        assertThat(record.corporationRealizedByDayForQuote(HOLDCO, taxYear2028, above, quoteDay)
                        .byDay())
                .isEqualTo(quoted.byDay());

        // Trial sale liquidating the whole position ($0 < floor): fails floor check and realizes on quoteDay.
        var belowPortfolio = portfolio(Money.of(5_000), Money.of("5833.33"));
        var below = base.copy();
        var belowBefore = PropertyTrades.positions(ACCOUNT, belowPortfolio);
        belowPortfolio.withdraw(Money.of(5_000));
        below.traded(ACCOUNT, belowPortfolio, belowBefore, quoteDay, true);
        assertThat(below.holdsAtLeast(quoted.safeFloors(), quoteDay)).isFalse();
        assertThat(below.holdsAtLeastBetween(quoted.safeFloors(), taxYear2028.start(), quoteDay))
                .isFalse();
        assertThat(record.corporationRealizedByDayForQuote(HOLDCO, taxYear2028, below, quoteDay)
                        .byDay())
                .containsKey(quoteDay);

        // Same-day sell + buy dipping below the floor intraday (positions stays $5,000, pre-day - sold = $500 <
        // $1,000):
        // must fail both holdsAtLeast and holdsAtLeastBetween because CapitalPropertyRequests orders sells before buys.
        var intradayPortfolio = portfolio(Money.of(5_000), Money.of("5833.33"));
        var intraday = base.copy();
        var intradayBefore = PropertyTrades.positions(ACCOUNT, intradayPortfolio);
        intradayPortfolio.withdraw(Money.of(4_500));
        intraday.traded(ACCOUNT, intradayPortfolio, intradayBefore, quoteDay, true);
        intradayBefore = PropertyTrades.positions(ACCOUNT, intradayPortfolio);
        intradayPortfolio.deposit(Money.of(4_500));
        intraday.traded(ACCOUNT, intradayPortfolio, intradayBefore, quoteDay, true);
        assertThat(intraday.holdsAtLeast(quoted.safeFloors(), quoteDay)).isFalse();
        assertThat(intraday.holdsAtLeastBetween(quoted.safeFloors(), taxYear2028.start(), quoteDay))
                .isFalse();

        // An unsuspended loss inside [quoteDay - 30, quoteDay - 1] keeps its 30-day window open: yearSafeValid is
        // false.
        var recentLossPortfolio = portfolio(Money.of(5_000), Money.of(6_000));
        var recentLoss = trades();
        recentLoss.opened(ACCOUNT, recentLossPortfolio, LocalDate.parse("2027-07-01"));
        var recentBefore = PropertyTrades.positions(ACCOUNT, recentLossPortfolio);
        recentLossPortfolio.withdraw(Money.of(1_000));
        recentLoss.traded(ACCOUNT, recentLossPortfolio, recentBefore, quoteDay.minusDays(5), true);
        var cleanRecord = record();
        var cleanQuoted = cleanRecord.corporationRealizedByDayForQuote(HOLDCO, taxYear2028, recentLoss, quoteDay);
        assertThat(cleanQuoted.hasPending()).isFalse();
        assertThat(cleanQuoted.yearSafeValid()).isFalse();

        // With no recent losses and no pending losses, yearSafeValid is true; publishing/filing bumps publishedVersion.
        var cleanNoLoss = trades();
        cleanNoLoss.opened(ACCOUNT, portfolio(Money.of(5_000), Money.of(5_000)), LocalDate.parse("2027-07-01"));
        int v0 = cleanRecord.publishedVersion();
        assertThat(cleanRecord
                        .corporationRealizedByDayForQuote(HOLDCO, taxYear2028, cleanNoLoss, quoteDay)
                        .yearSafeValid())
                .isTrue();
        cleanRecord.publishCorporation(HOLDCO, Year.of(2027), year2027);
        int v1 = cleanRecord.publishedVersion();
        assertThat(v1).isGreaterThan(v0);
        cleanRecord.corporationFiled(HOLDCO, Year.of(2027), year2027);
        assertThat(cleanRecord.publishedVersion()).isGreaterThan(v1);

        // Two sole-owned accounts disposing of the same security on the same day: fail closed.
        var account2 = AccountId.of("holdco-investments-2");
        var dup2027 = new PropertyTrades(Map.of(ACCOUNT, Set.of(HOLDCO), account2, Set.of(HOLDCO)), Set.of());
        var p1 = portfolio(Money.of(10_000), Money.of(11_000));
        var p2 = portfolio(Money.of(2_000), Money.of(3_000));
        dup2027.opened(ACCOUNT, p1, LocalDate.parse("2026-07-01"));
        dup2027.opened(account2, p2, LocalDate.parse("2026-07-01"));
        var b1 = PropertyTrades.positions(ACCOUNT, p1);
        p1.deposit(Money.of(1_000));
        dup2027.traded(ACCOUNT, p1, b1, LocalDate.parse("2027-01-10"), true);
        b1 = PropertyTrades.positions(ACCOUNT, p1);
        p1.withdraw(Money.of(1_000));
        dup2027.traded(ACCOUNT, p1, b1, LocalDate.parse("2027-01-15"), true);
        var b2 = PropertyTrades.positions(account2, p2);
        p2.deposit(Money.of(1_000));
        dup2027.traded(account2, p2, b2, LocalDate.parse("2027-01-10"), true);
        b2 = PropertyTrades.positions(account2, p2);
        p2.withdraw(Money.of(1_000));
        dup2027.traded(account2, p2, b2, LocalDate.parse("2027-01-15"), true);

        var dupRecord = record();
        dupRecord.publishCorporation(HOLDCO, Year.of(2027), dup2027);
        dupRecord.corporationFiled(HOLDCO, Year.of(2027), dup2027);
        var dup2028 = new PropertyTrades(Map.of(ACCOUNT, Set.of(HOLDCO), account2, Set.of(HOLDCO)), Set.of());
        dup2028.opened(ACCOUNT, p1, LocalDate.parse("2027-07-01"));
        dup2028.opened(account2, p2, LocalDate.parse("2027-07-01"));
        var dupQuoted = dupRecord.corporationRealizedByDayForQuote(HOLDCO, taxYear2028, dup2028, quoteDay);
        assertThat(dupQuoted.hasPending()).isTrue();
        assertThat(dupQuoted.safeFloorsValid()).isFalse();
    }

    /**
     * When a new loss occurs in a year after a checkpoint cut, slicing through {@code PropertyTrades.inPropertyFrom}
     * with carried-in dividend lots produces the exact same denied/reduced losses as replaying from the full history.
     */
    @Test
    void inPropertyFromWithPostCutLossMatchesFullHistory() {
        var portfolio = new Portfolio(List.of(Investment.builder()
                .id(InvestmentId.of("xeqt"))
                .security("XEQT")
                .balance(Money.of(5_000))
                .adjustedCostBase(Money.of(6_000))
                .annualReturnRate(Rate.ZERO)
                .moreThanFivePercentOfAClassOwned(true)
                .taxableDividendsReceivedBefore(Money.of(300))
                .build()));
        var year2026 = trades();
        year2026.opened(ACCOUNT, portfolio, LocalDate.parse("2025-07-01"));
        var before = PropertyTrades.positions(ACCOUNT, portfolio);
        portfolio.deposit(Money.of(1_000));
        year2026.traded(ACCOUNT, portfolio, before, LocalDate.parse("2026-03-01"), true);
        before = PropertyTrades.positions(ACCOUNT, portfolio);
        portfolio.withdraw(Money.of(1_000));
        year2026.traded(ACCOUNT, portfolio, before, LocalDate.parse("2026-03-10"), true);

        var year2027 = trades();
        year2027.opened(ACCOUNT, portfolio, LocalDate.parse("2026-07-01"));

        var year2028 = trades();
        year2028.opened(ACCOUNT, portfolio, LocalDate.parse("2027-07-01"));
        before = PropertyTrades.positions(ACCOUNT, portfolio);
        portfolio.withdraw(Money.of(1_000));
        year2028.traded(ACCOUNT, portfolio, before, LocalDate.parse("2027-08-10"), true);

        // Warm checkpoints through 2026 and 2027 so 2028 slices via inPropertyFrom with carried-in dividend lots.
        var withCheckpoint = record();
        withCheckpoint.publishCorporation(HOLDCO, Year.of(2026), year2026);
        withCheckpoint.corporationFiled(HOLDCO, Year.of(2026), year2026);
        withCheckpoint.publishCorporation(HOLDCO, Year.of(2027), year2027);
        withCheckpoint.corporationFiled(HOLDCO, Year.of(2027), year2027);
        var slicedDenied = withCheckpoint.corporationDenied(HOLDCO, Year.of(2028), year2028);

        // Fresh record with no prior checkpoint queries (only published + filed via a clean record).
        var fresh = record();
        fresh.publishCorporation(HOLDCO, Year.of(2026), year2026);
        fresh.publishCorporation(HOLDCO, Year.of(2027), year2027);
        fresh.corporationFiled(HOLDCO, Year.of(2026), year2026);
        var fullDenied = fresh.corporationDenied(HOLDCO, Year.of(2028), year2028);

        assertThat(slicedDenied.lessDividendsReceived().isPositive()).isTrue();
        assertThat(slicedDenied.lessDividendsReceived()).isEqualTo(fullDenied.lessDividendsReceived());
        assertThat(slicedDenied.losses()).isEqualTo(fullDenied.losses());
        assertThat(slicedDenied.byDay()).isEqualTo(fullDenied.byDay());
    }

    /** The year ending June 30, 2027's losses suspended, the next year's purchase on {@code day} published. */
    private List<PropertyTrades.Suspended> suspendedWithPurchaseOn(LocalDate day) {
        var portfolio = portfolio(Money.of(1_000), Money.of(1_500));
        var yearEndingIn2027 = trades();
        yearEndingIn2027.opened(ACCOUNT, portfolio, LocalDate.parse("2026-07-01"));
        var before = PropertyTrades.positions(ACCOUNT, portfolio);
        portfolio.withdraw(Money.of(1_000));
        yearEndingIn2027.traded(ACCOUNT, portfolio, before, LocalDate.parse("2027-06-30"), true);

        var yearEndingIn2028 = trades();
        yearEndingIn2028.opened(ACCOUNT, portfolio, LocalDate.parse("2027-07-01"));
        before = PropertyTrades.positions(ACCOUNT, portfolio);
        portfolio.deposit(Money.of(1_000));
        yearEndingIn2028.traded(ACCOUNT, portfolio, before, day, true);

        var record = record();
        record.publishCorporation(HOLDCO, Year.of(2028), yearEndingIn2028);
        return record.corporationDenied(HOLDCO, Year.of(2027), yearEndingIn2027).suspended();
    }

    /**
     * Its year's trades: XEQT worth $1,500 at a $1,000 cost base, held from the year's start and sold on {@code day}.
     */
    private static PropertyTrades sold(LocalDate day) {
        var portfolio = portfolio(Money.of(1_500), Money.of(1_000));
        var trades = trades();
        var yearStart = LocalDate.of(day.getMonthValue() > 6 ? day.getYear() : day.getYear() - 1, 7, 1);
        trades.opened(ACCOUNT, portfolio, yearStart);
        var before = PropertyTrades.positions(ACCOUNT, portfolio);
        portfolio.withdraw(Money.of(1_500));
        trades.traded(ACCOUNT, portfolio, before, day, true);
        return trades;
    }

    private static PropertyTrades trades() {
        return new PropertyTrades(Map.of(ACCOUNT, Set.of(HOLDCO)), Set.of());
    }

    private static Portfolio portfolio(Money value, Money costBase) {
        return new Portfolio(List.of(Investment.builder()
                .id(InvestmentId.of("xeqt"))
                .security("XEQT")
                .balance(value)
                .adjustedCostBase(costBase)
                .annualReturnRate(Rate.ZERO)
                .build()));
    }

    private TradeRecord record() {
        return new TradeRecord(
                new Affiliation() {
                    @Override
                    public Set<PartyId> of(PartyId party, Year year) {
                        return Set.of(party);
                    }

                    @Override
                    public CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
                        return CapitalPropertyRequest.YearAffiliations.builder()
                                .year(year)
                                .build();
                    }

                    @Override
                    public Optional<MonthDay> findTaxYearEnd(CorporationId corporation) {
                        return corporation.equals(HOLDCO) ? Optional.of(JUNE_30) : Optional.empty();
                    }
                },
                Map.of(),
                new RequestCache<CapitalPropertyRequest, CapitalPropertyResponse>(calculator::calculate, 4),
                CapitalPropertyBeanConfig.capitalPropertyRules(ReferenceDataTestUtils.of())
                        .file()
                        .getSuperficialLossPeriodDays());
    }
}
