package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.funding.DividendCapacity;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * What a corporation can pay as its taxation year starts: its dividend capacity by pool, its class
 * dividends out of pools and what its shareholder loans still owe.
 */
final class DividendRoom {
    /** The pools the year's end measures (PoolAdditions): the CDA is measured by day, net assets by none. */
    private static final Set<DividendPool> YEAR_END_POOLS =
            EnumSet.of(DividendPool.GENERAL_RATE_INCOME_POOL, DividendPool.ERDTOH, DividendPool.NERDTOH);

    private final List<Corporation> corporations;
    private final Timeline timeline;
    private final LifeEvents events;
    private final Shareholders shareholders;
    private final FundingDividendPools dividendPools;
    private final Map<CorporationId, CorporationState> states;
    private final LastRunPools elections;
    private final CorporateTaxRules rules;
    private final TaxationYears taxationYears;

    DividendRoom(SimulationBooks books, TaxationYears taxationYears) {
        this.corporations = books.corporations();
        this.timeline = books.timeline();
        this.events = books.events();
        this.shareholders = books.shareholders();
        this.dividendPools = books.dividendPools();
        this.states = books.states();
        this.elections = books.elections();
        this.rules = books.rules();
        this.taxationYears = taxationYears;
    }

    DividendCapacity dividendCapacity(
            CorporationId corporationId, TaxYear taxYear, List<CorporateFlow.Scheduled> flows) {
        var year = Year.from(taxYear.end());
        var all = balances(corporationId, taxYear);
        var c = taxationYears.getCorporation(corporationId);
        var pooled = paysFromPools(c) ? all.less(poolDividends(c, all, taxYear)) : all;
        var declared = flows.stream()
                .filter(f -> f.corporationId().equals(corporationId)
                        && taxYear.contains(f.date())
                        && f.character().findDividendType().isPresent())
                .toList();
        var balances = pooled.lessDeclared(declared);
        var builtTranches = new ArrayList<DividendCapacity.Tranche>();
        var runs = dividendPools.of(corporationId, year);
        var tranches = new DividendTranches(balances);
        for (int run = 0; run < runs.size(); run++) {
            for (var pool : runs.get(run)) {
                builtTranches.add(tranches.next(pool, run));
            }
        }
        var builtTopUpTranches = new ArrayList<DividendCapacity.Tranche>();
        var topUps = new DividendTranches(balances);
        var topUpRuns = dividendPools.topUps(corporationId);
        for (int run = 0; run < topUpRuns.size(); run++) {
            for (var pool : topUpRuns.get(run)) {
                builtTopUpTranches.add(topUps.next(pool, run));
            }
        }
        return DividendCapacity.builder()
                .maximum(balances.assets())
                .eligibleElected(elections.eligibleElected(corporationId, year))
                .tranches(builtTranches)
                .topUpTranches(builtTopUpTranches)
                .build();
    }

    List<CorporateSimulation.DividendToPerson> dividendsToPeople(Year year) {
        return taxationYears.corporationsIn(year).stream()
                .filter(DividendRoom::paysFromPools)
                .flatMap(c -> poolDividendsInCalendarYear(c, year).toPeople().stream())
                .toList();
    }

    List<CorporateFlow.Scheduled> dividendsToTrusts(Year year) {
        return taxationYears.corporationsIn(year).stream()
                .filter(DividendRoom::paysFromPools)
                .flatMap(c -> poolDividendsInCalendarYear(c, year).flows().stream())
                .filter(f -> f.findTrust().isPresent())
                .toList();
    }

    /**
     * Class dividends out of pools dated in calendar year {@code y}: those of each of its taxation years holding days of
     * {@code y} through its closing (the one, where its years end December 31), each sized from its real opening or
     * from {@link LastRunPools#openingOf} ahead of close (M8).
     */
    PoolDividends poolDividendsInCalendarYear(Corporation c, Year y) {
        var firstDay = y.atDay(1).isBefore(timeline.startDate()) ? timeline.startDate() : y.atDay(1);
        var lastDay = Years.lastDay(y);
        if (firstDay.isAfter(lastDay)) {
            return PoolDividends.builder()
                    .flows(List.of())
                    .toPeople(List.of())
                    .taken(Map.of())
                    .build();
        }
        var closing = events.findClosing(c.getId()).orElse(LocalDate.MAX);
        var flows = new ArrayList<CorporateFlow.Scheduled>();
        var toPeople = new ArrayList<CorporateSimulation.DividendToPerson>();
        var taken = new EnumMap<DividendPool, Money>(DividendPool.class);
        for (var taxYear = c.taxYearContaining(firstDay);
                !taxYear.start().isAfter(lastDay) && !taxYear.start().isAfter(closing);
                taxYear = c.taxYearAfter(taxYear)) {
            var part = poolDividendsInYear(c, taxYear, y);
            flows.addAll(part.flows());
            toPeople.addAll(part.toPeople());
            part.taken().forEach((pool, amount) -> taken.merge(pool, amount, Money::plus));
        }
        return PoolDividends.builder()
                .flows(flows)
                .toPeople(toPeople)
                .taken(taken)
                .build();
    }

    /** The corporation's pool dividends for {@code taxYear}, filtered to payments dated in calendar year {@code y}. */
    PoolDividends poolDividendsInYear(Corporation c, TaxYear taxYear, Year y) {
        var full = poolDividends(c, balances(c.getId(), taxYear), taxYear);
        return full.toBuilder()
                .flows(full.flows().stream()
                        .filter(f -> Year.from(f.date()).equals(y))
                        .toList())
                .toPeople(full.toPeople().stream()
                        .filter(d -> Year.from(d.date()).equals(y))
                        .toList())
                .build();
    }

    /** Whether the household's draws on it take eligible dividends out of its GRIP: its funding lists the pool. */
    boolean drawsOnGrip(CorporationId id, Year year) {
        return Stream.concat(dividendPools.of(id, year).stream(), dividendPools.topUps(id).stream())
                .flatMap(List::stream)
                .anyMatch(pool -> pool.type() == DividendType.ELIGIBLE);
    }

    static boolean paysFromPools(Corporation c) {
        return c.getDividends().stream().anyMatch(d -> d.getAmount().findPool().isPresent());
    }

    private PoolDividends poolDividends(Corporation c, DividendTranches.Balances balances, TaxYear taxYear) {
        var year = Year.from(taxYear.end());
        return PoolDividends.of(PoolDividends.Inputs.builder()
                .corporation(c)
                .shareholders(shareholders)
                .balances(balances)
                .taxYear(taxYear)
                .from(timeline.startDate())
                .to(events.findClosing(c.getId()).orElse(LocalDate.MAX))
                .eligibleElected(elections.eligibleElected(c.getId(), year))
                .build());
    }

    private DividendTranches.Balances balances(CorporationId corporationId, TaxYear taxYear) {
        var year = Year.from(taxYear.end());
        var c = taxationYears.getCorporation(corporationId);
        var state = getRequired(states, corporationId);
        var ahead = openingAheadOfClose(c, state, taxYear);
        var notional = ahead != null ? ahead.notional() : state.balances().notional();
        Money netAssets = ahead != null ? ahead.netAssets() : state.solvencyNetAssets(openingAsOf(state));
        Money cda = notional.cda().atLeastZero();
        var capital = DividendCapacity.Tranche.of(DividendType.CAPITAL, cda);
        // By a day, the account immediately before its dividends, as the last run found it (s. 83(2)(a): the year's
        // gains and capital dividends received add to it from their day, a loss lowers it): every capital dividend
        // it decides within the CDA then, last year's additions and this year's alike, none waiting for a return.
        var below = new TreeMap<LocalDate, Money>();
        elections
                .cdaBeforeDividends(corporationId, year)
                .forEach((day, balance) -> below.put(day, cda.minus(balance.atLeastZero())));
        capital = capital.withBelow(below);
        // The GRIP and each RDTOH at the year's end, which the year's dividends are measured against (s. 89(1)
        // "excessive eligible dividend designation" (a) B, s. 129(1)(a)): the opening and the year's additions as
        // the last run's return worked them, its opening where no run has.
        var added = PoolAdditions.of(elections.tax(corporationId, taxYear));
        var sized = sizedByYearEnd(c, year);
        if (!sized.isEmpty()) {
            elections.sizedByYearEnd(corporationId, taxYear, sized);
        }
        return DividendTranches.Balances.builder()
                .assets(netAssets)
                .capital(capital)
                .grip(notional.grip().plus(added.grip()).atLeastZero())
                .recovery(rules.dividendsToRecoverRdtoh(
                        taxYear,
                        notional.eligibleRdtoh().plus(added.eligibleRdtoh()),
                        notional.nonEligibleRdtoh().plus(added.nonEligibleRdtoh())))
                .build();
    }

    /**
     * Returns the opening balances to use when {@code taxYear} starts ahead of the currently open year's close
     * (from {@link LastRunPools#openingOf}, falling back to the live state on the first run and recording the
     * assumption so {@code PaymentRounds} reruns if the real close differs); {@code null} when live {@code state}
     * already holds {@code taxYear}'s opening (always {@code null} for December 31 plans).
     */
    private LastRunPools.@Nullable OpeningOf openingAheadOfClose(
            Corporation c, CorporationState state, TaxYear taxYear) {
        var open = taxationYears.filedTaxYear(
                c.getId(),
                state.findLastClosedYear()
                        .map(c::taxYearAfter)
                        .orElseGet(() -> c.taxYearContaining(timeline.startDate())));
        if (open.equals(taxYear) || state.closes().isBefore(taxYear.start())) {
            return null;
        }
        var fromLastRun = elections.openingOf(c.getId(), taxYear);
        var assumed = fromLastRun != null ? fromLastRun : openingOf(c, state);
        elections.assumedOpening(c.getId(), taxYear, assumed);
        return assumed;
    }

    static LastRunPools.OpeningOf openingOf(Corporation c, CorporationState state) {
        var loans = new LinkedHashMap<AccountId, Money>();
        for (var loan : c.shareholderLoans()) {
            loans.put(loan.getId(), state.loanOwed(loan.getId()));
        }
        return LastRunPools.OpeningOf.builder()
                .notional(state.balances().notional())
                .netAssets(state.solvencyNetAssets(openingAsOf(state)))
                .loanOwed(loans)
                .build();
    }

    private static LocalDate openingAsOf(CorporationState state) {
        return state.findLastClosedYear().map(TaxYear::end).orElse(state.planStart());
    }

    /**
     * The pools its funding and class dividends draw on that the year's end measures (the GRIP, an RDTOH), as far
     * as their room types a dividend.
     */
    private YearEndSizing sizedByYearEnd(Corporation c, Year year) {
        var draws = EnumSet.noneOf(DividendPool.class);
        for (var order : List.of(dividendPools.of(c.getId(), year), dividendPools.topUps(c.getId()))) {
            var pools = order.stream().flatMap(List::stream).toList();
            for (int i = 0; i < pools.size(); i++) {
                var pool = pools.get(i);
                var type = pool.type();
                boolean typesPast = pool != DividendPool.NERDTOH
                        || pools.subList(i + 1, pools.size()).stream().anyMatch(p -> p.type() != type);
                if (YEAR_END_POOLS.contains(pool) && typesPast) {
                    draws.add(pool);
                }
            }
        }
        return YearEndSizing.builder()
                .draws(draws)
                .classes(c.getDividends().stream()
                        .flatMap(d -> d.getAmount().findPool().stream())
                        .filter(YEAR_END_POOLS::contains)
                        .collect(Collectors.toCollection(() -> EnumSet.noneOf(DividendPool.class))))
                .build();
    }

    Money loanRepaymentCapacity(CorporationId corporationId, TaxYear taxYear) {
        return taxationYears.getCorporation(corporationId).shareholderLoans().stream()
                .map(loan -> loanOwed(loan.getId(), taxYear))
                .reduce(dividendCapacity(corporationId, taxYear, List.of()).maximum(), Money::plus)
                .atLeastZero();
    }

    Money loanOwed(AccountId loanAccountId, Year year) {
        for (var c : corporations) {
            for (var account : c.getAccounts()) {
                if (account.getId().equals(loanAccountId)) {
                    return getRequired(states, c.getId()).loanOwed(loanAccountId);
                }
            }
        }
        throw new NoSuchElementException("No corporation has the account " + loanAccountId);
    }

    Money loanOwed(AccountId loanAccountId, TaxYear taxYear) {
        for (var c : corporations) {
            for (var account : c.getAccounts()) {
                if (account.getId().equals(loanAccountId)) {
                    var state = getRequired(states, c.getId());
                    var ahead = openingAheadOfClose(c, state, taxYear);
                    return ahead != null
                            ? ahead.loanOwed().getOrDefault(loanAccountId, Money.ZERO)
                            : state.loanOwed(loanAccountId);
                }
            }
        }
        throw new NoSuchElementException("No corporation has the account " + loanAccountId);
    }

    Money dividendSolvencyStatedCapitalFloor(CorporationId corporationId, Year year) {
        var state = getRequired(states, corporationId);
        Money capital = statedCapitalLeft(corporationId, year);
        return state.corporation()
                .findProvince()
                .map(p -> com.jagsits.financial.common.CorporationsStatute.of(p)
                        .dividendSolvencyFloor(Money.ZERO, capital))
                .orElse(capital);
    }

    Money statedCapitalLeft(CorporationId corporationId, Year year) {
        var state = getRequired(states, corporationId);
        return state.closes().isAfter(state.taxYearEndingIn(year).end()) ? state.remainingStatedCapital() : Money.ZERO;
    }
}
