package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.common.RoundChange;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.LastRunPools.FoundLater;
import com.jagsits.financial.planning.corporation.projector.PoolAdditions;
import com.jagsits.financial.planning.corporation.projector.YearEndSizing;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The s. 185.1(2) share of each day's eligible dividends is their excessive designation as the calculator worked it
 * over them, each run (s. 89(1) "excessive eligible dividend designation" (a)): a later run with less designated or
 * more GRIP elects less, never past the excess (s. 185.1(2)(a)(ii)).
 */
class DividendElectionsTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final Year YEAR = Year.of(2027);
    private static final LocalDate JUNE = LocalDate.parse("2027-06-30");
    private static final LocalDate DECEMBER = LocalDate.parse("2027-12-31");

    @Test
    void eachDaysShareIsItsOwnExcess() {
        var elections = new DividendElections();
        // $100,000 designated, a $50,000 GRIP at the year end: $33,333.33 of June's $66,666.67 and $16,666.67 of
        // December's $33,333.33, each at the cent.
        elections.electEligible(
                HOLDCO,
                YEAR,
                days(Money.of("66666.67"), Money.of("33333.33")),
                days(Money.of("33333.33"), Money.of("16666.67")));
        assertThat(elections.of(HOLDCO, JUNE, DividendType.ELIGIBLE))
                .isEqualByComparingTo(Ratio.of(Money.of("33333.33"), Money.of("66666.67")));
        assertThat(elections.of(HOLDCO, DECEMBER, DividendType.ELIGIBLE))
                .isEqualByComparingTo(Ratio.of(Money.of("16666.67"), Money.of("33333.33")));
        assertThat(elections.of(HOLDCO, LocalDate.parse("2027-03-31"), DividendType.ELIGIBLE))
                .isEqualByComparingTo(Ratio.ZERO);
        assertThat(elections.warnings(_ -> "HoldCo"))
                .singleElement()
                .extracting(Warning::amount)
                .isEqualTo(Money.of(50_000));
    }

    @Test
    void aLaterRunWithMoreGripElectsLess() {
        var elections = new DividendElections();
        elections.electEligible(
                HOLDCO, YEAR, days(Money.of(50_000), Money.of(50_000)), days(Money.of(25_000), Money.of(25_000)));
        // The same $100,000, now a $70,000 GRIP: the excess is $30,000, 0.3 of each.
        elections.electEligible(
                HOLDCO, YEAR, days(Money.of(50_000), Money.of(50_000)), days(Money.of(15_000), Money.of(15_000)));
        assertThat(elections.eligibleElected(HOLDCO, YEAR))
                .containsEntry(JUNE, Ratio.of(3, 10))
                .containsEntry(DECEMBER, Ratio.of(3, 10));
        // A GRIP of $100,000 or more: no excess, nothing elected and no warning.
        elections.electEligible(HOLDCO, YEAR, days(Money.of(50_000), Money.of(50_000)), days(Money.ZERO, Money.ZERO));
        assertThat(elections.eligibleElected(HOLDCO, YEAR)).isEmpty();
        assertThat(elections.warnings(_ -> "HoldCo")).isEmpty();
    }

    /**
     * Exact half-cent check: $10 excess on $120 designated is 1/12 exactly, so a $0.06 dividend elects $0.005 and
     * rounds up to $0.01 (a 16-digit {@link com.jagsits.financial.common.Rate} would cut it under half a cent to $0).
     */
    @Test
    void anExactHalfCentElectedDividendRoundsUp() {
        var elections = new DividendElections();
        elections.electEligible(HOLDCO, YEAR, days(Money.of(120), Money.ZERO), days(Money.of(10), Money.ZERO));
        assertThat(elections.of(HOLDCO, JUNE, DividendType.ELIGIBLE)).isEqualByComparingTo(Ratio.of(1, 12));
        assertThat(Money.of("0.06").times(elections.of(HOLDCO, JUNE, DividendType.ELIGIBLE)))
                .isEqualTo(Money.of("0.01"));
    }

    private static SortedMap<LocalDate, Money> days(Money june, Money december) {
        var days = new TreeMap<LocalDate, Money>();
        days.put(JUNE, june);
        days.put(DECEMBER, december);
        return days;
    }

    /**
     * The rounds ran out with the last run's capital dividends of March 31 $12,000 past the CDA and June 30's $3,000
     * (s. 83(2)(a)), neither yet elected (s. 184(3)): the year's one warning gives what Part III taxes (s. 184(2)), both
     * days' together; a payer with none past its account has none.
     */
    @Test
    void roundsRunningOutBeforeTheElectionWarnOfThePartIIITax() {
        var otherCo = CorporationId.of("otherco");
        var year = CorporationsYear.builder()
                .year(YEAR)
                .corporations(Map.of())
                .booked(Map.of())
                .warnings(List.of())
                .netTaxAsFiled(Money.ZERO)
                .capitalDividendsPastCda(Map.of(
                        HOLDCO,
                        Map.of(
                                LocalDate.parse("2027-03-31"),
                                Money.of(12_000),
                                LocalDate.parse("2027-06-30"),
                                Money.of(3_000)),
                        otherCo,
                        Map.of()))
                .notAtArmsLength(Map.of())
                .nextYearNotAtArmsLength(Map.of())
                .taxPayments(Map.of())
                .retyped(Map.of())
                .dividendsOnShares(Map.of())
                .beforeClosing(Map.of())
                .build();
        assertThat(DividendElections.pastCdaUnelected(List.of(year), _ -> "HoldCo"))
                .singleElement()
                .satisfies(warning -> {
                    assertThat(warning.code()).isEqualTo("CAPITAL_DIVIDENDS_PAST_CDA_NOT_ELECTED");
                    assertThat(warning.year()).isEqualTo(YEAR);
                    assertThat(warning.about()).containsExactly(HOLDCO);
                    assertThat(warning.amount()).isEqualTo(Money.of(15_000));
                });
    }

    /**
     * The roadmap's case: a $10,000 opening GRIP and $20,000 of general-rate income. The first run sizes the draws by
     * the opening ($10,000), takes it all and draws the rest non-eligible, and its return adds $14,400: the plan runs
     * again with that rise.
     */
    @Test
    void aRiseTheDrawsTookAllOfRunsAgain() {
        var after = additions(Money.of(14_400), Money.ZERO, Money.ZERO);
        // $24,400 at the year end less the $10,000 of eligible dividends.
        assertThat(DividendElections.yearEndMoved(
                        YEAR,
                        draws(DividendPool.GENERAL_RATE_INCOME_POOL),
                        PoolAdditions.NONE,
                        after,
                        left(Money.of(14_400), Money.ZERO, Money.ZERO),
                        Set.of(DividendType.ELIGIBLE, DividendType.NON_ELIGIBLE)))
                .isEqualTo(RoundChange.of(YEAR, Money.of(14_400)));
        // Sized by those additions, the next run takes $24,400 and nothing moves.
        assertThat(DividendElections.yearEndMoved(
                        YEAR,
                        draws(DividendPool.GENERAL_RATE_INCOME_POOL),
                        after,
                        after,
                        left(Money.ZERO, Money.ZERO, Money.ZERO),
                        Set.of(DividendType.ELIGIBLE, DividendType.NON_ELIGIBLE)))
                .isEqualTo(RoundChange.NONE);
    }

    /**
     * A rise in a pool the draws took none past: a nil room no draw was typed past (the year's draws all capital), or a
     * room the draws left part of.
     */
    @Test
    void aRiseNoDrawWasTypedPastDoesNotRunAgain() {
        var after = additions(Money.of(14_400), Money.ZERO, Money.of(5_000));
        assertThat(DividendElections.yearEndMoved(
                        YEAR,
                        draws(DividendPool.GENERAL_RATE_INCOME_POOL),
                        PoolAdditions.NONE,
                        after,
                        left(Money.of(14_400), Money.ZERO, Money.ZERO),
                        Set.of(DividendType.CAPITAL)))
                .isEqualTo(RoundChange.NONE);
        // $6,000 of the $10,000 the run was sized by left unpaid; the NERDTOH's refund left $2,000 of its $5,000 rise.
        assertThat(DividendElections.yearEndMoved(
                        YEAR,
                        draws(DividendPool.GENERAL_RATE_INCOME_POOL, DividendPool.NERDTOH),
                        PoolAdditions.NONE,
                        after,
                        left(Money.of(20_400), Money.ZERO, Money.of(7_000)),
                        Set.of(DividendType.ELIGIBLE, DividendType.NON_ELIGIBLE)))
                .isEqualTo(RoundChange.NONE);
    }

    /**
     * A class dividend out of the GRIP pays its room whole: a fall below what it paid runs again, as a rise does with no
     * draw at all.
     */
    @Test
    void aClassDividendOutOfThePoolMovesWithIt() {
        // $72,000 paid out of the opening's room, the year-end pool $36,000.
        assertThat(DividendElections.yearEndMoved(
                        YEAR,
                        classes(DividendPool.GENERAL_RATE_INCOME_POOL),
                        PoolAdditions.NONE,
                        additions(Money.of(-36_000), Money.ZERO, Money.ZERO),
                        left(Money.of(-36_000), Money.ZERO, Money.ZERO),
                        Set.of()))
                .isEqualTo(RoundChange.of(YEAR, Money.of(36_000)));
        assertThat(DividendElections.yearEndMoved(
                        YEAR,
                        classes(DividendPool.GENERAL_RATE_INCOME_POOL),
                        PoolAdditions.NONE,
                        additions(Money.of(14_400), Money.ZERO, Money.ZERO),
                        left(Money.of(14_400), Money.ZERO, Money.ZERO),
                        Set.of()))
                .isEqualTo(RoundChange.of(YEAR, Money.of(14_400)));
    }

    /**
     * An RDTOH's fall the refund caps types no draw: the calculator refunds what the law gives. A NERDTOH drawn on
     * before a pool of another type moves the draws with its rise only where some were paid in that type.
     */
    @Test
    void anRdtohMovesTheNextRunOnlyWhereItTypesADraw() {
        var before = additions(Money.ZERO, Money.of(3_000), Money.of(3_000));
        var after = additions(Money.ZERO, Money.of(1_000), Money.of(5_000));
        assertThat(DividendElections.yearEndMoved(
                        YEAR,
                        draws(DividendPool.ERDTOH),
                        before,
                        after,
                        left(Money.of(5_000), Money.ZERO, Money.ZERO),
                        Set.of(DividendType.ELIGIBLE)))
                .isEqualTo(RoundChange.NONE);
        assertThat(DividendElections.yearEndMoved(
                        YEAR,
                        draws(DividendPool.NERDTOH),
                        before,
                        after,
                        left(Money.ZERO, Money.ZERO, Money.of(2_000)),
                        Set.of(DividendType.NON_ELIGIBLE, DividendType.ELIGIBLE)))
                .isEqualTo(RoundChange.of(YEAR, Money.of(2_000)));
        assertThat(DividendElections.yearEndMoved(
                        YEAR,
                        draws(DividendPool.NERDTOH),
                        before,
                        after,
                        left(Money.ZERO, Money.ZERO, Money.of(2_000)),
                        Set.of(DividendType.NON_ELIGIBLE)))
                .isEqualTo(RoundChange.NONE);
    }

    /** The lines are whole dollars: a move of a dollar or less, or more than a dollar left, is none. */
    @Test
    void aDollarIsWithinTheLines() {
        assertThat(DividendElections.bound(Money.DOLLAR, Money.ZERO, true, true))
                .isEqualTo(Money.ZERO);
        assertThat(DividendElections.bound(Money.of("1.01"), Money.ZERO, true, true))
                .isEqualTo(Money.of("1.01"));
        // A $50 rise, $51 left: the run left a dollar of what it was sized by, so it took it all.
        assertThat(DividendElections.bound(Money.of(50), Money.of(51), true, true))
                .isEqualTo(Money.of(50));
        assertThat(DividendElections.bound(Money.of(50), Money.of("51.01"), true, true))
                .isEqualTo(Money.ZERO);
        // A $50 fall, the year's dividends a dollar past the new room: within the lines.
        assertThat(DividendElections.bound(Money.of(-50), Money.of(-1), true, true))
                .isEqualTo(Money.ZERO);
        assertThat(DividendElections.bound(Money.of(-50), Money.of("-1.01"), true, true))
                .isEqualTo(Money.of(50));
        assertThat(DividendElections.bound(Money.of(-50), Money.of(-50), true, false))
                .isEqualTo(Money.ZERO);
    }

    /**
     * Restoring a pre-retirement prefix snapshot on Round 2+ preserves later years' {@code foundLater} state while
     * resetting prefix years, and {@link DividendElections#hasFoundLaterBefore} checks both {@code foundLater} and
     * {@code foundLaterByTaxYear} strictly before {@code cutYear} (ignoring {@link FoundLater#NONE}).
     */
    @Test
    void restorePrefixPreservesLaterYearStateAndTracksFoundLaterBefore() {
        var elections = new DividendElections();
        var laterYear = Year.of(2028);
        var prefix = elections.prefixSnapshot();

        var laterDenied = new TreeMap<LocalDate, Money>();
        laterDenied.put(LocalDate.parse("2028-03-15"), Money.of(1_000));
        elections.filed(
                HOLDCO,
                laterYear,
                FoundLater.NONE.toBuilder().lossesDenied(laterDenied).build());
        // NONE in an earlier year must not trip hasFoundLaterBefore.
        elections.filed(HOLDCO, Year.of(2027), FoundLater.NONE);
        elections.elect(List.of(emptyYear(Year.of(2027)), emptyYear(laterYear)), List.of());
        elections.restorePrefix(prefix);

        assertThat(elections.foundLater(HOLDCO, laterYear).lossesDenied()).isEqualTo(laterDenied);
        assertThat(elections.hasFoundLaterBefore(laterYear)).isFalse();
        assertThat(elections.hasFoundLaterBefore(Year.of(2029))).isTrue();

        // A non-empty FoundLater strictly before cutYear (cutYear - 1) trips hasFoundLaterBefore.
        var earlierYear = Year.of(2027);
        var earlierDenied = new TreeMap<LocalDate, Money>();
        earlierDenied.put(LocalDate.parse("2027-09-15"), Money.of(500));
        elections.filed(
                HOLDCO,
                earlierYear,
                FoundLater.NONE.toBuilder().lossesDenied(earlierDenied).build());
        elections.elect(List.of(emptyYear(earlierYear)), List.of());
        assertThat(elections.hasFoundLaterBefore(laterYear)).isTrue();

        // Also check the foundLaterByTaxYear path.
        var byTaxYear = new DividendElections();
        var fy2027 = TaxYear.builder()
                .start(LocalDate.parse("2026-07-01"))
                .end(LocalDate.parse("2027-06-30"))
                .build();
        byTaxYear.filed(
                HOLDCO,
                fy2027,
                FoundLater.NONE.toBuilder().lossesDenied(earlierDenied).build());
        byTaxYear.elect(List.of(emptyYear(earlierYear)), List.of());
        assertThat(byTaxYear.hasFoundLaterBefore(earlierYear)).isFalse();
        assertThat(byTaxYear.hasFoundLaterBefore(laterYear)).isTrue();
    }

    private static CorporationsYear emptyYear(Year year) {
        return CorporationsYear.builder()
                .year(year)
                .corporations(Map.of())
                .booked(Map.of())
                .warnings(List.of())
                .netTaxAsFiled(Money.ZERO)
                .capitalDividendsPastCda(Map.of())
                .notAtArmsLength(Map.of())
                .nextYearNotAtArmsLength(Map.of())
                .taxPayments(Map.of())
                .retyped(Map.of())
                .dividendsOnShares(Map.of())
                .beforeClosing(Map.of())
                .build();
    }

    private static YearEndSizing draws(DividendPool... pools) {
        return YearEndSizing.builder().draws(Set.of(pools)).classes(Set.of()).build();
    }

    private static YearEndSizing classes(DividendPool... pools) {
        return YearEndSizing.builder().draws(Set.of()).classes(Set.of(pools)).build();
    }

    private static PoolAdditions additions(Money grip, Money eligibleRdtoh, Money nonEligibleRdtoh) {
        return PoolAdditions.builder()
                .grip(grip)
                .eligibleRdtoh(eligibleRdtoh)
                .nonEligibleRdtoh(nonEligibleRdtoh)
                .build();
    }

    private static DividendElections.Left left(Money grip, Money eligibleRdtoh, Money nonEligibleRdtoh) {
        return DividendElections.Left.builder()
                .grip(grip)
                .eligibleRdtoh(eligibleRdtoh)
                .nonEligibleRdtoh(nonEligibleRdtoh)
                .build();
    }
}
