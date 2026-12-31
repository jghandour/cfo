package com.jagsits.financial.common;

import com.jagsits.financial.common.NetCapitalLossBalances.InclusionRates;
import java.math.BigDecimal;
import java.time.Year;
import java.util.Map;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class NetCapitalLossesTest implements WithAssertions {

    private static final Year Y2024 = Year.of(2024);
    private static final Year Y2025 = Year.of(2025);
    private static final Year Y2026 = Year.of(2026);
    private static final Year Y2027 = Year.of(2027);

    @Test
    void atTheYearsRateAndInFullSumExactRatiosBeforeRounding() {
        var balances = NetCapitalLossBalances.of(Map.of(Y2024, Money.of("1.00"), Y2025, Money.of("1.00")));
        var losses = NetCapitalLosses.of(balances);
        // B = 1/2, C = 3/4 -> each balance at the year's rate is 2/3; exact total = 4/3 -> $1.3333333333 -> $1.33.
        var rates = InclusionRates.<Year>builder()
                .year(Y2026)
                .law(Rate.of("0.5"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.of("0.75"), Y2025, Rate.of("0.75")))
                .yearOf(Function.identity())
                .build();

        assertThat(balances.atTheYearsRate(rates)).isEqualTo(WorkingMoney.ofDollars(Ratio.of(4, 3)));
        assertThat(losses.atTheYearsRate(rates)).isEqualTo(Money.of("1.33"));

        // Three $0.01 balances at C = 0.60, B = 0.50: each is 0.0083333333... (truncates below 0.025 in 10 decimals),
        // summed exactly = 0.025 -> $0.03.
        var repeating = NetCapitalLossBalances.of(Map.of(Y2024, Money.CENT, Y2025, Money.CENT, Y2026, Money.CENT));
        var repeatingRates = InclusionRates.<Year>builder()
                .year(Y2027)
                .law(Rate.of("0.5"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.of("0.6"), Y2025, Rate.of("0.6"), Y2026, Rate.of("0.6")))
                .yearOf(Function.identity())
                .build();

        assertThat(repeating.atTheYearsRate(repeatingRates)).isEqualTo(WorkingMoney.of(new BigDecimal("0.025")));
        assertThat(NetCapitalLosses.of(repeating).atTheYearsRate(repeatingRates))
                .isEqualTo(Money.of("0.03"));

        // Three $0.01 balances at C = 1.0, B = 0.40: each is 0.004 (< half cent), summed = 0.012 -> $0.01.
        var small = NetCapitalLosses.of(Map.of(Y2024, Money.CENT, Y2025, Money.CENT, Y2026, Money.CENT));
        var roundUpRates = InclusionRates.<Year>builder()
                .year(Y2027)
                .law(Rate.of("0.4"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.ONE, Y2025, Rate.ONE, Y2026, Rate.ONE))
                .yearOf(Function.identity())
                .build();

        assertThat(small.atTheYearsRate(roundUpRates)).isEqualTo(Money.CENT);

        // In full at 100%: ($0.01 + $0.01 + $0.13) / 0.30 = $0.50 exactly (10-decimal quotients gave 0.4999999999 ->
        // $0), which rounds half up to $1.
        var inFullPool =
                NetCapitalLossBalances.of(Map.of(Y2024, Money.CENT, Y2025, Money.CENT, Y2026, Money.of("0.13")));
        var thirtyPercent = InclusionRates.<Year>builder()
                .year(Y2027)
                .law(Rate.of("0.5"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.of("0.3"), Y2025, Rate.of("0.3"), Y2026, Rate.of("0.3")))
                .yearOf(Function.identity())
                .build();
        assertThat(inFullPool.inFull(thirtyPercent)).isEqualTo(Money.DOLLAR);
    }

    @Test
    void partialApplyTracksExactRemainingClaimWithoutPrematureRoundingOrZeroTakenEntries() {
        // {2024: $1.00, 2025: $1.00, 2026: $5.00} at C = 0.75, B = 0.50, claim = $1.35:
        // exact remaining claim after 2024 and 2025 is 1.35 - 4/3 = 1/60; 1/60 * (0.75 / 0.50) = 0.025 -> $0.03.
        var pool = NetCapitalLossBalances.of(Map.of(Y2024, Money.DOLLAR, Y2025, Money.DOLLAR, Y2026, Money.of(5)));
        var rates = InclusionRates.<Year>builder()
                .year(Y2027)
                .law(Rate.of("0.5"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.of("0.75"), Y2025, Rate.of("0.75"), Y2026, Rate.of("0.75")))
                .yearOf(Function.identity())
                .build();

        var expectedTaken = Map.of(Y2024, Money.DOLLAR, Y2025, Money.DOLLAR, Y2026, Money.of("0.03"));
        var balancesApplied = pool.apply(Money.of("1.35"), rates);
        assertThat(balancesApplied.taken()).isEqualTo(expectedTaken);
        assertThat(balancesApplied.left().balances()).isEqualTo(Map.of(Y2026, Money.of("4.97")));

        var lossesApplied = NetCapitalLosses.of(pool).apply(Money.of("1.35"), rates);
        assertThat(lossesApplied.taken()).isEqualTo(expectedTaken);
        assertThat(lossesApplied.left().balances()).isEqualTo(Map.of(Y2026, Money.of("4.97")));

        // Mixed C < B (C = 0.50, B = 0.75): {2024: $1.00, 2025: $2.00}; partial claim stops cleanly at 2024 ($1.00 ->
        // $0.67) and spans 2024 + 2025 ($2.00 -> $1.00 + $0.33).
        var lowerLossRates = InclusionRates.<Year>builder()
                .year(Y2026)
                .law(Rate.of("0.75"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.of("0.5"), Y2025, Rate.of("0.5")))
                .yearOf(Function.identity())
                .build();
        var twoBalances = NetCapitalLossBalances.of(Map.of(Y2024, Money.DOLLAR, Y2025, Money.of(2)));
        var stopAtFirst = twoBalances.apply(Money.DOLLAR, lowerLossRates);
        assertThat(stopAtFirst.taken()).isEqualTo(Map.of(Y2024, Money.of("0.67")));
        assertThat(stopAtFirst.left().balances()).isEqualTo(Map.of(Y2024, Money.of("0.33"), Y2025, Money.of(2)));

        var spanTwo = NetCapitalLosses.of(twoBalances).apply(Money.of(2), lowerLossRates);
        assertThat(spanTwo.taken()).isEqualTo(Map.of(Y2024, Money.DOLLAR, Y2025, Money.of("0.33")));
        assertThat(spanTwo.left().balances()).isEqualTo(Map.of(Y2025, Money.of("1.67")));

        // Equal-rate partial claim (B == C = 0.50).
        var equalRates = InclusionRates.ofCalendarYears(Y2026, Rate.of("0.5"), LawChanges.NONE);
        var equalApplied = NetCapitalLosses.of(twoBalances).apply(Money.of("1.50"), equalRates);
        assertThat(equalApplied.taken()).isEqualTo(Map.of(Y2024, Money.DOLLAR, Y2025, Money.of("0.50")));
        assertThat(equalApplied.left().balances()).isEqualTo(Map.of(Y2025, Money.of("1.50")));

        // Zero-taken boundary: {2024: $0.05} at C = 0.30, B = 0.75, claim = $0.01 -> $0.01 * 0.30 / 0.75 = $0.004 ->
        // rounds to $0.00, so taken must omit 2024 and leave the balance intact.
        var tinyClaimPool = NetCapitalLossBalances.of(Map.of(Y2024, Money.of("0.05")));
        var tinyRates = InclusionRates.<Year>builder()
                .year(Y2026)
                .law(Rate.of("0.75"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.of("0.3")))
                .yearOf(Function.identity())
                .build();
        var tinyBalancesApplied = tinyClaimPool.apply(Money.CENT, tinyRates);
        assertThat(tinyBalancesApplied.taken()).isEmpty();
        assertThat(tinyBalancesApplied.left()).isSameAs(tinyClaimPool);

        var tinyLosses = NetCapitalLosses.of(tinyClaimPool);
        var tinyLossesApplied = tinyLosses.apply(Money.CENT, tinyRates);
        assertThat(tinyLossesApplied.taken()).isEmpty();
        assertThat(tinyLossesApplied.left()).isSameAs(tinyLosses);

        // Reaching claim = $0.05 after 2024 + 2025 ($0.054 -> $0.05) must still account for 2026 ($0.006 -> $0.06
        // total > $0.05), so it takes $0.05 + $0.03 and leaves 2025 $0.01 and 2026 $0.01 intact.
        var threeBalances =
                NetCapitalLosses.of(Map.of(Y2024, Money.of("0.05"), Y2025, Money.of("0.04"), Y2026, Money.CENT));
        var thirtyRates = InclusionRates.<Year>builder()
                .year(Y2027)
                .law(Rate.of("0.3"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.of("0.5"), Y2025, Rate.of("0.5"), Y2026, Rate.of("0.5")))
                .yearOf(Function.identity())
                .build();
        var threePartial = threeBalances.apply(Money.of("0.05"), thirtyRates);
        assertThat(threePartial.taken()).isEqualTo(Map.of(Y2024, Money.of("0.05"), Y2025, Money.of("0.03")));
        assertThat(threePartial.left().balances()).isEqualTo(Map.of(Y2025, Money.CENT, Y2026, Money.CENT));
    }

    @Test
    void claimingAtTheYearsRateExhaustsPoolWithoutStrandingRoundingCent() {
        // $0.11 at C = 0.75, B = 0.30 -> 0.11 * 0.40 = $0.044 -> atTheYearsRate rounds down to $0.04.
        // Without the full-exhaustion guard, pool.apply($0.04) takes $0.10 and strands $0.01.
        var losses = NetCapitalLosses.of(Map.of(Y2024, Money.of("0.11")));
        var rates = InclusionRates.<Year>builder()
                .year(Y2026)
                .law(Rate.of("0.3"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.of("0.75")))
                .yearOf(Function.identity())
                .build();

        assertThat(losses.atTheYearsRate(rates)).isEqualTo(Money.of("0.04"));
        var applied = losses.apply(Money.of("0.04"), rates);
        assertThat(applied.left().isNone()).isTrue();
        assertThat(applied.taken()).isEqualTo(Map.of(Y2024, Money.of("0.11")));

        assertThat(losses.mostAgainstAnyIncome(Money.of(100), rates)).isEqualTo(Money.of("0.04"));
        var deathApplied = losses.applyAgainstAnyIncome(Money.of("0.04"), Money.of(100), rates);
        assertThat(deathApplied.left().isNone()).isTrue();
        assertThat(deathApplied.taken()).isEqualTo(Map.of(Y2024, Money.of("0.11")));

        // Dying year with gains just below atTheYearsRate ($0.03 < $0.04): $0.03 takes $0.08 at B/C, remaining $0.03
        // deducts at face value for $0.06 total.
        assertThat(losses.mostAgainstAnyIncome(Money.of("0.03"), rates)).isEqualTo(Money.of("0.06"));
        var splitDeath = losses.applyAgainstAnyIncome(Money.of("0.06"), Money.of("0.03"), rates);
        assertThat(splitDeath.left().isNone()).isTrue();
        assertThat(splitDeath.taken()).isEqualTo(Map.of(Y2024, Money.of("0.11")));

        assertThat(losses.mostAgainstOtherIncome(Money.of(100), Money.of(2_000), rates))
                .isEqualTo(Money.of("0.04"));
        var otherApplied = losses.applyAgainstOtherIncome(Money.of("0.04"), Money.of(100), Money.of(2_000), rates);
        assertThat(otherApplied.applied().left().isNone()).isTrue();
        assertThat(otherApplied.againstGains()).isEqualTo(Money.of("0.04"));
        assertThat(otherApplied.againstOtherIncome()).isEqualTo(Money.ZERO);
    }

    @Test
    void zeroClaimDoesNotExhaustBalanceWhenAtTheYearsRateRoundsToZero() {
        // $0.01 at C = 1.0, B = 0.40 -> 0.004 rounds to $0.00. Claiming $0.00 must leave the balance intact;
        // in a death year it still deducts at face value ($0.01).
        var losses = NetCapitalLosses.of(Map.of(Y2024, Money.CENT));
        var rates = InclusionRates.<Year>builder()
                .year(Y2026)
                .law(Rate.of("0.4"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.ONE))
                .yearOf(Function.identity())
                .build();

        assertThat(losses.atTheYearsRate(rates)).isEqualTo(Money.ZERO);
        var zeroApplied = losses.apply(Money.ZERO, rates);
        assertThat(zeroApplied.left()).isEqualTo(losses);
        assertThat(zeroApplied.taken()).isEmpty();

        assertThat(losses.mostAgainstAnyIncome(Money.of(100), rates)).isEqualTo(Money.CENT);
        var deathApplied = losses.applyAgainstAnyIncome(Money.CENT, Money.of(100), rates);
        assertThat(deathApplied.left().isNone()).isTrue();
        assertThat(deathApplied.taken()).isEqualTo(Map.of(Y2024, Money.CENT));
    }

    @Test
    void deathYearAndPre1986HelpersCoverMixedRatesExcessClaimsAndFastPaths() {
        var halfRates = InclusionRates.ofCalendarYears(Y2026, Rate.of("0.5"), LawChanges.NONE);
        NetCapitalLosses<Year> empty = NetCapitalLosses.none();
        assertThat(empty.atTheYearsRate(halfRates)).isEqualTo(Money.ZERO);
        assertThat(empty.apply(Money.DOLLAR, halfRates).left()).isSameAs(empty);
        assertThat(empty.mostAgainstAnyIncome(Money.of(100), halfRates)).isEqualTo(Money.ZERO);
        assertThat(empty.mostAgainstOtherIncome(Money.of(100), Money.of(2_000), halfRates))
                .isEqualTo(Money.ZERO);
        var emptyAny = empty.applyAgainstAnyIncome(Money.DOLLAR, Money.of(100), halfRates);
        assertThat(emptyAny.taken()).isEmpty();
        assertThat(emptyAny.left()).isSameAs(empty);
        var emptyOther = empty.applyAgainstOtherIncome(Money.DOLLAR, Money.of(100), Money.of(2_000), halfRates);
        assertThat(emptyOther.applied().taken()).isEmpty();
        assertThat(emptyOther.againstGains()).isEqualTo(Money.ZERO);
        assertThat(emptyOther.againstOtherIncome()).isEqualTo(Money.ZERO);

        // Multi-balance mixed C < B (C = 0.50, B = 0.75) in a death year: gains = $2.00 take $1.00 + $0.33 = $1.33,
        // leaving $1.67 at face value -> $3.67 max.
        var mixed = NetCapitalLosses.of(Map.of(Y2024, Money.DOLLAR, Y2025, Money.of(2)));
        var mixedRates = InclusionRates.<Year>builder()
                .year(Y2026)
                .law(Rate.of("0.75"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.of("0.5"), Y2025, Rate.of("0.5")))
                .yearOf(Function.identity())
                .build();
        assertThat(mixed.mostAgainstAnyIncome(Money.of(2), mixedRates)).isEqualTo(Money.of("3.67"));
        assertThat(mixed.mostAgainstAnyIncome(Money.ZERO, mixedRates)).isEqualTo(Money.of(3));
        assertThat(mixed.mostAgainstAnyIncome(Money.of(-5), mixedRates)).isEqualTo(Money.of(3));
        assertThat(mixed.applyAgainstAnyIncome(Money.ZERO, Money.of(2), mixedRates)
                        .left())
                .isSameAs(mixed);
        var noGainsDeath = mixed.applyAgainstAnyIncome(Money.of("1.50"), Money.of(-5), mixedRates);
        assertThat(noGainsDeath.taken()).isEqualTo(Map.of(Y2024, Money.DOLLAR, Y2025, Money.of("0.50")));
        assertThat(noGainsDeath.left().balances()).isEqualTo(Map.of(Y2025, Money.of("1.50")));
        var mixedPartialDeath = mixed.applyAgainstAnyIncome(Money.of("2.50"), Money.of(2), mixedRates);
        assertThat(mixedPartialDeath.taken()).isEqualTo(Map.of(Y2024, Money.DOLLAR, Y2025, Money.of("0.83")));
        assertThat(mixedPartialDeath.left().balances()).isEqualTo(Map.of(Y2025, Money.of("1.17")));

        // Pre-1986 other-income application spanning (1.1)(a) gains, (1.1)(b) other income, and excess claim at B/C:
        // {2024: $1.00, 2025: $10.00} at C = 0.75, B = 0.50, gains = $1.00, otherIncome = $2.00, claim = $4.00.
        var pre1986 = NetCapitalLosses.of(Map.of(Y2024, Money.DOLLAR, Y2025, Money.of(10)));
        var pre1986Rates = InclusionRates.<Year>builder()
                .year(Y2026)
                .law(Rate.of("0.5"))
                .changes(LawChanges.NONE)
                .lossYears(Map.of(Y2024, Rate.of("0.75"), Y2025, Rate.of("0.75")))
                .yearOf(Function.identity())
                .build();
        assertThat(pre1986.mostAgainstOtherIncome(Money.ZERO, Money.of(2), pre1986Rates))
                .isEqualTo(Money.of(2));
        assertThat(pre1986.mostAgainstOtherIncome(Money.of(-1), Money.of(20), pre1986Rates))
                .isEqualTo(Money.of(11));
        assertThat(pre1986.applyAgainstOtherIncome(Money.ZERO, Money.DOLLAR, Money.of(2), pre1986Rates)
                        .applied()
                        .left())
                .isSameAs(pre1986);
        var threePart = pre1986.applyAgainstOtherIncome(Money.of(4), Money.DOLLAR, Money.of(2), pre1986Rates);
        assertThat(threePart.againstGains()).isEqualTo(Money.DOLLAR);
        assertThat(threePart.againstOtherIncome()).isEqualTo(Money.of(2));
        assertThat(threePart.applied().taken()).isEqualTo(Map.of(Y2024, Money.DOLLAR, Y2025, Money.of("4.00")));
        assertThat(threePart.applied().left().balances()).isEqualTo(Map.of(Y2025, Money.of("6.00")));
    }

    @Test
    void balanceHelpersAndEarlyReturnsPreserveValues() {
        NetCapitalLossBalances<Year> empty = NetCapitalLossBalances.none();
        assertThat(empty.isNone()).isTrue();
        assertThat(NetCapitalLossBalances.of(Map.of(Y2024, Money.ZERO)).isNone())
                .isTrue();
        assertThat(empty.of(Y2024)).isEqualTo(Money.ZERO);
        assertThat(empty.before(Y2025)).isSameAs(empty);
        assertThat(empty.plus(Y2024, Money.ZERO)).isSameAs(empty);
        assertThat(empty.plus(Map.of())).isSameAs(empty);
        assertThat(empty.minus(Map.of(Y2024, Money.DOLLAR))).isSameAs(empty);

        var halfRates = InclusionRates.ofCalendarYears(Y2026, Rate.of("0.5"), LawChanges.NONE);
        assertThat(empty.atTheYearsRate(halfRates)).isEqualTo(WorkingMoney.ZERO);
        assertThat(empty.inFull(halfRates)).isEqualTo(Money.ZERO);
        assertThat(empty.apply(Money.DOLLAR, halfRates).left()).isSameAs(empty);

        var balances = NetCapitalLossBalances.of(Map.of(Y2024, Money.of(100), Y2026, Money.of(200)));
        assertThat(balances.isNone()).isFalse();
        assertThat(balances.apply(Money.ZERO, halfRates).left()).isSameAs(balances);
        assertThat(balances.of(Y2024)).isEqualTo(Money.of(100));
        assertThat(balances.of(Y2025)).isEqualTo(Money.ZERO);
        assertThat(balances.before(Y2027)).isSameAs(balances);
        assertThat(balances.before(Y2026).balances()).isEqualTo(Map.of(Y2024, Money.of(100)));
        assertThat(balances.plus(Y2025, Money.ZERO)).isSameAs(balances);
        assertThat(balances.minus(Map.of())).isSameAs(balances);
        assertThat(balances.minus(Map.of(Y2024, Money.of(100), Y2026, Money.of(200)))
                        .isNone())
                .isTrue();
        assertThat(balances.inFull(halfRates)).isEqualTo(Money.of(600));

        var wrapped = NetCapitalLosses.of(balances);
        assertThat(wrapped.before(Y2027)).isSameAs(wrapped);
        assertThat(wrapped.plus(Y2024, Money.ZERO)).isSameAs(wrapped);
        assertThat(wrapped.plus(Map.of())).isSameAs(wrapped);
        assertThat(wrapped.plus(Map.of(Y2025, Money.of(50))).of(Y2025)).isEqualTo(Money.of(50));
        assertThat(wrapped.plus(Map.of(Y2024, Money.of(-100), Y2026, Money.of(-200)))
                        .isNone())
                .isTrue();
        assertThat(wrapped.minus(Map.of())).isSameAs(wrapped);
        assertThat(wrapped.minus(Map.of(Y2024, Money.of(100), Y2026, Money.of(200)))
                        .isNone())
                .isTrue();
        assertThat(wrapped.of(Y2026)).isEqualTo(Money.of(200));

        assertThat(NetCapitalLosses.applicable(Y2024, Y2024)).isFalse();
        assertThat(NetCapitalLosses.applicable(Y2024, Y2027)).isTrue();
    }
}
