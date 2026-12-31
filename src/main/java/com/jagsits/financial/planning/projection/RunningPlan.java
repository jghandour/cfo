package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.household.funding.DividendSplit;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.shareholder.CorporateAttributions;
import com.jagsits.financial.planning.shareholder.FreezeRedemptionTracker;
import com.jagsits.financial.planning.shareholder.FrozenShares;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * One run's years as they're run: the household's, each added as it ends (and replaced when its end reworks it), the
 * corporations' as their run has them, from the household's start on, and the dividends to the trusts known as each
 * year starts.
 */
@RequiredArgsConstructor
final class RunningPlan implements RunSoFar {

    private final ProjectionRequest request;
    private final TradeRecord trades;
    private final @Nullable FreezeRedemptionTracker freezeRedemptions;
    private final List<AccountsYear> accountYears = new ArrayList<>();
    /** Each year's dividends to the trusts known as it starts, as paid: set before its funding is drawn. */
    private final Map<Year, List<TrustReceipt>> knownToTrusts = new HashMap<>();

    private @Nullable CorporateRun corporations;

    /** The household's run has started beside the corporations': what they paid it is read from here on. */
    void started(CorporateRun corporations) {
        this.corporations = corporations;
    }

    void add(AccountsYear year) {
        accountYears.add(year);
    }

    /** The last year's, as its end reworked it. */
    void replaceLast(AccountsYear year) {
        accountYears.set(accountYears.size() - 1, year);
    }

    /**
     * The year before the last's, its funding dividends as a retype at the last's end left them (corporationId → its
     * dividends; one not listed, as they were): a corporation's taxation year that began in it, closed in the last.
     */
    void retypedYearBefore(Map<CorporationId, DividendSplit> dividends) {
        int index = accountYears.size() - 2;
        var year = accountYears.get(index);
        var now = new LinkedHashMap<>(year.corporateDividends());
        now.putAll(dividends);
        accountYears.set(index, year.withCorporateDividends(now));
    }

    /** The year's dividends to the trusts known as it started, as paid: none before it starts. */
    List<TrustReceipt> knownToTrusts(Year year) {
        return knownToTrusts.getOrDefault(year, List.of());
    }

    void putKnownToTrusts(Year year, List<TrustReceipt> known) {
        knownToTrusts.put(year, known);
    }

    List<AccountsYear> accountYears() {
        return accountYears;
    }

    @Override
    public PlanRun run() {
        var corporations = requireNonNull(this.corporations, "The household's run hasn't started");
        return PlanRun.of(accountYears, corporations.years(), corporations.windUpLosses(), trades, redemptions());
    }

    @Override
    public Function<Year, Map<PersonId, Map<CorporationId, Money>>> paidByCorporations() {
        if (corporations == null) {
            return _ -> Map.of();
        }
        return run().paidByCorporations(request);
    }

    @Override
    public CorporateAttributions.SoFar attributions() {
        var run = run();
        return CorporateAttributions.SoFar.builder()
                .corporations(run.corporations())
                .paidByCorporations(run.paidByCorporations(request))
                .windUpLosses(run.windUpLosses())
                .freezeRedemptions(run.freezeRedemptions())
                .build();
    }

    /** The redeeming freezes' redemptions so far. */
    Map<CorporationId, SortedMap<Year, FrozenShares.Redemptions>> redemptions() {
        return freezeRedemptions == null ? Map.of() : freezeRedemptions.snapshots();
    }

    Snapshot snapshot() {
        return new Snapshot(List.copyOf(accountYears), new HashMap<>(knownToTrusts));
    }

    void restore(Snapshot snapshot) {
        accountYears.clear();
        accountYears.addAll(snapshot.accountYears);
        knownToTrusts.clear();
        knownToTrusts.putAll(snapshot.knownToTrusts);
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final List<AccountsYear> accountYears;
        private final Map<Year, List<TrustReceipt>> knownToTrusts;
    }
}
