package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.common.RoundChange;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanId;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.LastRunPools;
import com.jagsits.financial.planning.corporation.projector.LastRunPools.FoundLater;
import com.jagsits.financial.planning.corporation.projector.LastRunPools.LoanPaymentKey;
import com.jagsits.financial.planning.corporation.projector.LastRunPools.OpeningOf;
import com.jagsits.financial.planning.corporation.projector.LastRunPools.SettledPaidAcross;
import com.jagsits.financial.planning.corporation.projector.PoolAdditions;
import com.jagsits.financial.planning.corporation.projector.YearEndSizing;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts.NonEligibleShares;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What running the plan finds of each payer's dividends past its pools, and what the plan does about it, the plan run
 * again with it: an eligible dividend past the payer's GRIP at the year end, or a capital dividend past its CDA
 * immediately before it became payable, is taxed under Part III.1 or Part III unless the payer elects to treat the
 * excess as a non-eligible dividend (ITA s. 185.1(2)) or a separate taxable one (s. 184(3)), which a corporation would.
 * An eligible excess is the same share of every eligible dividend the payer paid that year, each electing its own (s.
 * 89(1) "excessive eligible dividend designation" (a), s. 185.1(2)(a)(ii)): those it declared and those out of a pool
 * (PoolDividends) and those drawn (DividendCapacity.elected). A capital one is first the capital dividends' the plan
 * decides that day, its draws' and those out of the pool, which the next run pays no more than the CDA immediately
 * before each day's dividends as this run's calculator found it (LastRunPools: the rest from the next source in the
 * funding order); only what's past the account of the capital dividends the plan declares is elected, shared across
 * them. A capital share only goes up; the eligible share is worked out again each run, so falls where a run's
 * designations or GRIP leave less past it (s. 185.1(2)(a)(ii) caps the election at the excess). Every {@code Year} a
 * payer's store is keyed by is the calendar year its taxation year ends in (s. 249(1.1)); a day is found in the year
 * whose days hold it, never by its own calendar year.
 */
final class DividendElections implements NonEligibleShares, LastRunPools {

    /** payer → year → day → the share of the eligible dividends it designated that day it elects (s. 185.1(2)). */
    private final Map<CorporationId, Map<Year, SortedMap<LocalDate, Ratio>>> eligible = new HashMap<>();

    private final Map<CorporationId, Map<Year, Money>> eligibleElected = new HashMap<>();
    private final Map<CorporationId, Map<LocalDate, Ratio>> capital = new HashMap<>();
    /** payer → year → day → its capital dividends elected taxable that day (s. 184(3)). */
    private final Map<CorporationId, Map<Year, Map<LocalDate, Money>>> capitalElected = new HashMap<>();
    /**
     * payer → year → its CDA immediately before each day's capital dividends, as the last run's calculator found it.
     */
    private final Map<CorporationId, Map<Year, SortedMap<LocalDate, Money>>> cdaBeforeDividends = new HashMap<>();

    /** payer → calendar year → the first taxation year's return in that calendar year as last worked. */
    private final Map<CorporationId, Map<Year, CorporateTax>> taxes = new HashMap<>();
    /** payer → taxation year → the second taxation year's return where two end in one calendar year (s. 125(5)(a)). */
    private final Map<CorporationId, Map<TaxYear, CorporateTax>> secondYearTaxes = new HashMap<>();
    /** payer → day → the tax payments this run quoted its CDA with that day, and whether they were the last run's. */
    private final Map<CorporationId, Map<LocalDate, Quoted>> quoted = new HashMap<>();

    @Builder
    private record Quoted(List<CorporateFlow> taxPayments, boolean lastRunsKey) {
        private Quoted {
            taxPayments = List.copyOf(taxPayments);
        }
    }
    /** payer → the years this run ran day by day as the household's, its capital dividends typed against quotes. */
    private final Map<CorporationId, Set<Year>> quotable = new HashMap<>();
    /**
     * payer → year → the pools at the year's end this run sized its dividends by: the GRIP, an RDTOH (PoolAdditions).
     */
    private final Map<CorporationId, Map<Year, YearEndSizing>> sizedByYearEnd = new HashMap<>();
    /** payer → taxation year → the pools at the taxation year's end this run sized its dividends by. */
    private final Map<CorporationId, Map<TaxYear, YearEndSizing>> sizedByTaxYear = new HashMap<>();
    /** payer → the years a capital dividend of which this run typed against the last run's CDA, unquoted. */
    private final Map<CorporationId, Set<Year>> unquoted = new HashMap<>();
    /** payer → year → what only the year's end found of its CDA through its days, as this run filed it. */
    private final Map<CorporationId, Map<Year, FoundLater>> filed = new HashMap<>();
    /** payer → taxation year → what only the taxation year's end found of its CDA, as this run filed it. */
    private final Map<CorporationId, Map<TaxYear, FoundLater>> filedByTaxYear = new HashMap<>();
    /** payer → year → the losses its reassessment since found deemed nil, by day, this run. */
    private final Map<CorporationId, Map<Year, SortedMap<LocalDate, Money>>> reassessed = new HashMap<>();
    /** payer → year → what the last run found only at the year's end: this run's quotes read it. */
    private Map<CorporationId, Map<Year, FoundLater>> foundLater = new HashMap<>();
    /** payer → taxation year → what the last run found only at the taxation year's end: this run's quotes read it. */
    private Map<CorporationId, Map<TaxYear, FoundLater>> foundLaterByTaxYear = new HashMap<>();
    /** payer → taxation year → opening balances as the last run's prior close left them (M8). */
    private Map<CorporationId, Map<TaxYear, OpeningOf>> openings = new HashMap<>();
    /** payer → taxation year → opening balances assumed ahead of its start this run (M8). */
    private final Map<CorporationId, Map<TaxYear, OpeningOf>> assumedOpenings = new HashMap<>();
    /** payer → taxation year → opening balances it actually opened with this run (M8). */
    private final Map<CorporationId, Map<TaxYear, OpeningOf>> openedWith = new HashMap<>();
    /** (payer, holder, payerYear) → flows and safe income the payer's close settled in the last run (P3, s. 55(2)). */
    private Map<PaidAcrossKey, SettledPaidAcross> paidAcross = new HashMap<>();
    /** (payer, holder, payerYear) → flows the holder's close assumed the open payer paid this run (P3). */
    private final Map<PaidAcrossKey, List<CorporateFlow>> assumedPaidAcross = new HashMap<>();
    /** (payer, holder, payerYear) → flows and safe income the payer's close settled this run (P3, s. 55(2)). */
    private final Map<PaidAcrossKey, SettledPaidAcross> settledPaidAcross = new HashMap<>();
    /** (loan, calendarYear) → settled loan payments from the last run (M6d). */
    private final Map<LoanYearKey, Map<LoanPaymentKey, Money>> loanPayments = new HashMap<>();
    /** (loan, calendarYear) → settled loan payments recorded during this run (M6d). */
    private final Map<LoanYearKey, Map<LoanPaymentKey, Money>> settledLoanPayments = new HashMap<>();
    /** Shortfall moves across closed/committed loan years recorded during this run (M6d). */
    private RoundChange loanShortfallChange = RoundChange.NONE;
    /** trust calendar year → full-year trust receipts settled in the last run (M7b). */
    private final Map<Year, List<TrustReceipt>> trustReceipts = new HashMap<>();
    /** trust calendar year → full-year trust receipts settled during this run (M7b). */
    private final Map<Year, List<TrustReceipt>> settledTrustReceipts = new HashMap<>();
    /** Trust payout changes across closed years recorded during this run (M7b). */
    private RoundChange trustPayoutChange = RoundChange.NONE;

    @Builder
    private record LoanYearKey(InterCorporateLoanId loanId, Year year) {
        private LoanYearKey {
            requireNonNull(loanId);
            requireNonNull(year);
        }
    }

    @Builder
    private record PaidAcrossKey(CorporationId payer, CorporationId holder, TaxYear payerYear) {
        private PaidAcrossKey {
            requireNonNull(payer);
            requireNonNull(holder);
            requireNonNull(payerYear);
        }
    }
    /** The agreement check's reruns, by cause. */
    private final Map<Disagreement, Integer> disagreements = new EnumMap<>(Disagreement.class);
    /** payer → year → the excess on its days the agreement check found of no named cause. */
    private final Map<CorporationId, Map<Year, Money>> unnamed = new HashMap<>();

    /**
     * Why a day's capital dividends typed against its quoted CDA were still past the account the year's return found,
     * once the corporation's rounds retyped the household's (OpenCorporateYear.retype).
     */
    enum Disagreement {
        /** None of the named causes: the quote and the return disagree. */
        UNNAMED
    }

    @Override
    public @Nullable CorporateTax tax(CorporationId payer, Year year) {
        return taxes.getOrDefault(payer, Map.of()).get(year);
    }

    @Override
    public @Nullable CorporateTax tax(CorporationId payer, TaxYear taxYear) {
        var second = secondYearTaxes.get(payer);
        if (second != null) {
            var found = second.get(taxYear);
            if (found != null) {
                return found;
            }
        }
        return tax(payer, Year.from(taxYear.end()));
    }

    @Override
    public void quotable(CorporationId payer, Year year) {
        quotable.computeIfAbsent(payer, _ -> new HashSet<>()).add(year);
    }

    @Override
    public void sizedByYearEnd(CorporationId payer, Year year, YearEndSizing sizing) {
        sizedByYearEnd.computeIfAbsent(payer, _ -> new HashMap<>()).merge(year, sizing, YearEndSizing::plus);
    }

    @Override
    public void sizedByYearEnd(CorporationId payer, TaxYear taxYear, YearEndSizing sizing) {
        sizedByTaxYear.computeIfAbsent(payer, _ -> new HashMap<>()).merge(taxYear, sizing, YearEndSizing::plus);
    }

    @Override
    public void unquoted(CorporationId payer, Year year) {
        unquoted.computeIfAbsent(payer, _ -> new HashSet<>()).add(year);
    }

    @Override
    public void quoted(CorporationId payer, LocalDate day, List<CorporateFlow> taxPayments, boolean lastRunsKey) {
        quoted.computeIfAbsent(payer, _ -> new HashMap<>())
                .put(
                        day,
                        Quoted.builder()
                                .taxPayments(taxPayments)
                                .lastRunsKey(lastRunsKey)
                                .build());
    }

    @Override
    public FoundLater foundLater(CorporationId payer, Year year) {
        return foundLater.getOrDefault(payer, Map.of()).getOrDefault(year, FoundLater.NONE);
    }

    @Override
    public FoundLater foundLater(CorporationId payer, TaxYear taxYear) {
        var byTaxYear = foundLaterByTaxYear.get(payer);
        if (byTaxYear != null) {
            var found = byTaxYear.get(taxYear);
            if (found != null) {
                return found;
            }
        }
        return foundLater(payer, Year.from(taxYear.end()));
    }

    @Override
    public void filed(CorporationId payer, Year year, FoundLater found) {
        filed.computeIfAbsent(payer, _ -> new HashMap<>()).put(year, found);
    }

    @Override
    public void filed(CorporationId payer, TaxYear taxYear, FoundLater found) {
        filedByTaxYear.computeIfAbsent(payer, _ -> new HashMap<>()).put(taxYear, found);
    }

    @Override
    public void reassessed(CorporationId payer, Year year, SortedMap<LocalDate, Money> moreDenied) {
        reassessed.computeIfAbsent(payer, _ -> new HashMap<>()).put(year, moreDenied);
    }

    @Override
    public @Nullable OpeningOf openingOf(CorporationId payer, TaxYear taxYear) {
        return openings.getOrDefault(payer, Map.of()).get(taxYear);
    }

    @Override
    public void assumedOpening(CorporationId payer, TaxYear taxYear, OpeningOf assumed) {
        assumedOpenings.computeIfAbsent(payer, _ -> new HashMap<>()).putIfAbsent(taxYear, assumed);
    }

    @Override
    public void openedWith(CorporationId payer, TaxYear taxYear, OpeningOf opened) {
        openedWith.computeIfAbsent(payer, _ -> new HashMap<>()).put(taxYear, opened);
    }

    @Override
    public @Nullable SettledPaidAcross paidAcross(CorporationId payer, CorporationId holder, TaxYear payerYear) {
        return paidAcross.get(PaidAcrossKey.builder()
                .payer(payer)
                .holder(holder)
                .payerYear(payerYear)
                .build());
    }

    @Override
    public void assumedPaidAcross(
            CorporationId payer, CorporationId holder, TaxYear payerYear, List<CorporateFlow> flows) {
        assumedPaidAcross.put(
                PaidAcrossKey.builder()
                        .payer(payer)
                        .holder(holder)
                        .payerYear(payerYear)
                        .build(),
                List.copyOf(flows));
    }

    @Override
    public void settledPaidAcross(
            CorporationId payer, CorporationId holder, TaxYear payerYear, SettledPaidAcross settled) {
        settledPaidAcross.put(
                PaidAcrossKey.builder()
                        .payer(payer)
                        .holder(holder)
                        .payerYear(payerYear)
                        .build(),
                settled);
    }

    @Override
    public Map<LoanPaymentKey, Money> loanPayments(InterCorporateLoanId loanId, Year calendarYear) {
        return loanPayments.getOrDefault(
                LoanYearKey.builder().loanId(loanId).year(calendarYear).build(), Map.of());
    }

    @Override
    public void settledLoanPayments(
            InterCorporateLoanId loanId, Year calendarYear, Map<LoanPaymentKey, Money> settled) {
        settledLoanPayments.put(
                LoanYearKey.builder().loanId(loanId).year(calendarYear).build(),
                Collections.unmodifiableMap(new LinkedHashMap<>(settled)));
    }

    @Override
    public void loanShortfallMoved(InterCorporateLoanId loanId, Year calendarYear, Money moved) {
        loanShortfallChange = loanShortfallChange.plus(RoundChange.of(calendarYear, moved.max(Money.CENT)));
    }

    @Override
    public List<TrustReceipt> trustReceipts(Year trustYear) {
        return trustReceipts.getOrDefault(trustYear, List.of());
    }

    @Override
    public void settledTrustReceipts(Year trustYear, List<TrustReceipt> receipts) {
        settledTrustReceipts.put(trustYear, List.copyOf(receipts));
    }

    @Override
    public void trustPayoutsMoved(Year trustYear, Money moved) {
        trustPayoutChange = trustPayoutChange.plus(RoundChange.of(trustYear, moved.max(Money.CENT)));
    }

    /** How many times the agreement check ran the plan again, by cause. */
    Map<Disagreement, Integer> disagreements() {
        return Collections.unmodifiableMap(disagreements);
    }

    @Override
    public Ratio of(CorporationId payer, LocalDate date, DividendType type) {
        return switch (type) {
            case ELIGIBLE -> eligibleElectedOn(payer, date);
            case CAPITAL -> capital.getOrDefault(payer, Map.of()).getOrDefault(date, Ratio.ZERO);
            case NON_ELIGIBLE -> Ratio.ZERO;
        };
    }

    /**
     * The share elected of its eligible dividends that day, in whichever of its years holds it: one ending in the day's
     * calendar year or the next: a full year ends on its month and day within a year of the day.
     */
    private Ratio eligibleElectedOn(CorporationId payer, LocalDate date) {
        var years = eligible.getOrDefault(payer, Map.of());
        Year y = Year.from(date);
        for (var endingIn : List.of(y, y.plusYears(1))) {
            var share =
                    years.getOrDefault(endingIn, Collections.emptySortedMap()).get(date);
            if (share != null) {
                return share;
            }
        }
        return Ratio.ZERO;
    }

    @Override
    public SortedMap<LocalDate, Ratio> eligibleElected(CorporationId payer, Year year) {
        return eligible.getOrDefault(payer, Map.of()).getOrDefault(year, Collections.emptySortedMap());
    }

    @Override
    public SortedMap<LocalDate, Money> cdaBeforeDividends(CorporationId payer, Year year) {
        return Collections.unmodifiableSortedMap(
                cdaBeforeDividends.getOrDefault(payer, Map.of()).getOrDefault(year, Collections.emptySortedMap()));
    }

    DividendElections copy() {
        var out = new DividendElections();
        out.eligible.putAll(copyNestedSortedMap(eligible));
        out.eligibleElected.putAll(copyNestedMap(eligibleElected));
        out.capital.putAll(copyNestedMap(capital));
        capitalElected.forEach((c, byYear) -> {
            var yCopy = new HashMap<Year, Map<LocalDate, Money>>(byYear.size());
            byYear.forEach((y, byDay) -> yCopy.put(y, new HashMap<>(byDay)));
            out.capitalElected.put(c, yCopy);
        });
        out.cdaBeforeDividends.putAll(copyNestedSortedMap(cdaBeforeDividends));
        out.taxes.putAll(copyNestedMap(taxes));
        out.secondYearTaxes.putAll(copyNestedMap(secondYearTaxes));
        out.quoted.putAll(copyNestedMap(quoted));
        out.quotable.putAll(copyNestedSet(quotable));
        out.sizedByYearEnd.putAll(copyNestedMap(sizedByYearEnd));
        out.sizedByTaxYear.putAll(copyNestedMap(sizedByTaxYear));
        out.unquoted.putAll(copyNestedSet(unquoted));
        out.filed.putAll(copyNestedMap(filed));
        out.filedByTaxYear.putAll(copyNestedMap(filedByTaxYear));
        out.reassessed.putAll(copyNestedSortedMap(reassessed));
        out.foundLater = copyNestedMap(foundLater);
        out.foundLaterByTaxYear = copyNestedMap(foundLaterByTaxYear);
        out.openings = copyNestedMap(openings);
        out.assumedOpenings.putAll(copyNestedMap(assumedOpenings));
        out.openedWith.putAll(copyNestedMap(openedWith));
        out.paidAcross = new HashMap<>(paidAcross);
        out.assumedPaidAcross.putAll(assumedPaidAcross);
        out.settledPaidAcross.putAll(settledPaidAcross);
        loanPayments.forEach((k, v) -> out.loanPayments.put(k, new HashMap<>(v)));
        settledLoanPayments.forEach((k, v) -> out.settledLoanPayments.put(k, new HashMap<>(v)));
        out.loanShortfallChange = loanShortfallChange;
        out.trustReceipts.putAll(trustReceipts);
        out.settledTrustReceipts.putAll(settledTrustReceipts);
        out.trustPayoutChange = trustPayoutChange;
        out.disagreements.putAll(disagreements);
        out.unnamed.putAll(copyNestedMap(unnamed));
        return out;
    }

    @Override
    public Snapshot snapshot() {
        return new ElectionsSnapshot(
                copyNestedMap(sizedByYearEnd),
                copyNestedMap(sizedByTaxYear),
                copyNestedMap(quoted),
                copyNestedSet(unquoted),
                copyNestedSet(quotable),
                copyNestedMap(filed),
                copyNestedMap(filedByTaxYear),
                copyNestedSortedMap(reassessed),
                copyNestedMap(assumedOpenings),
                copyNestedMap(openedWith),
                new HashMap<>(assumedPaidAcross),
                new HashMap<>(settledPaidAcross),
                new HashMap<>(settledLoanPayments),
                loanShortfallChange,
                new HashMap<>(settledTrustReceipts),
                trustPayoutChange,
                null);
    }

    @Override
    public Snapshot prefixSnapshot() {
        return new ElectionsSnapshot(
                copyNestedMap(sizedByYearEnd),
                copyNestedMap(sizedByTaxYear),
                copyNestedMap(quoted),
                copyNestedSet(unquoted),
                copyNestedSet(quotable),
                copyNestedMap(filed),
                copyNestedMap(filedByTaxYear),
                copyNestedSortedMap(reassessed),
                copyNestedMap(assumedOpenings),
                copyNestedMap(openedWith),
                new HashMap<>(assumedPaidAcross),
                new HashMap<>(settledPaidAcross),
                new HashMap<>(settledLoanPayments),
                loanShortfallChange,
                new HashMap<>(settledTrustReceipts),
                trustPayoutChange,
                copyNestedMap(taxes));
    }

    @Override
    public void restorePrefix(Snapshot snapshot) {
        var s = (ElectionsSnapshot) snapshot;
        restorePerRun(s);
        if (s.taxes != null) {
            s.taxes.forEach((corp, byYear) ->
                    taxes.computeIfAbsent(corp, _ -> new HashMap<>()).putAll(byYear));
        }
    }

    /** Snapshot of {@code foundLater} entries strictly before {@code cutYear}, for detecting new pre-cut changes. */
    Map<Object, FoundLater> foundLaterBefore(Year cutYear) {
        var out = new HashMap<Object, FoundLater>();
        foundLater.forEach((corp, byYear) -> byYear.forEach((year, fl) -> {
            if (year.isBefore(cutYear) && !fl.equals(FoundLater.NONE)) {
                out.put(List.of(corp, year), fl);
            }
        }));
        foundLaterByTaxYear.forEach((corp, byTaxYear) -> byTaxYear.forEach((ty, fl) -> {
            if (Year.from(ty.end()).isBefore(cutYear) && !fl.equals(FoundLater.NONE)) {
                out.put(List.of(corp, ty), fl);
            }
        }));
        return out;
    }

    boolean hasNonEligibleElections() {
        return !eligible.isEmpty() || !capital.isEmpty();
    }

    /** Whether any post-year-end {@code foundLater} adjustment exists for a year strictly before {@code cutYear}. */
    boolean hasFoundLaterBefore(Year cutYear) {
        for (var byYear : foundLater.values()) {
            for (var entry : byYear.entrySet()) {
                if (entry.getKey().isBefore(cutYear) && !entry.getValue().equals(FoundLater.NONE)) {
                    return true;
                }
            }
        }
        for (var byTaxYear : foundLaterByTaxYear.values()) {
            for (var entry : byTaxYear.entrySet()) {
                if (Year.from(entry.getKey().end()).isBefore(cutYear)
                        && !entry.getValue().equals(FoundLater.NONE)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void restorePerRun(ElectionsSnapshot s) {
        restoreNestedMap(sizedByYearEnd, s.sizedByYearEnd);
        restoreNestedMap(sizedByTaxYear, s.sizedByTaxYear);
        restoreNestedMap(quoted, s.quoted);
        restoreNestedSet(unquoted, s.unquoted);
        restoreNestedSet(quotable, s.quotable);
        restoreNestedMap(filed, s.filed);
        restoreNestedMap(filedByTaxYear, s.filedByTaxYear);
        restoreReassessed(reassessed, s.reassessed);
        restoreNestedMap(assumedOpenings, s.assumedOpenings);
        restoreNestedMap(openedWith, s.openedWith);
        assumedPaidAcross.clear();
        assumedPaidAcross.putAll(s.assumedPaidAcross);
        settledPaidAcross.clear();
        settledPaidAcross.putAll(s.settledPaidAcross);
        settledLoanPayments.clear();
        settledLoanPayments.putAll(s.settledLoanPayments);
        loanShortfallChange = s.loanShortfallChange;
        settledTrustReceipts.clear();
        settledTrustReceipts.putAll(s.settledTrustReceipts);
        trustPayoutChange = s.trustPayoutChange;
    }

    private static <K1, K2, V> Map<K1, Map<K2, V>> copyNestedMap(Map<K1, Map<K2, V>> source) {
        var copy = new HashMap<K1, Map<K2, V>>(source.size());
        source.forEach((k, inner) -> copy.put(k, new HashMap<>(inner)));
        return copy;
    }

    private static <K1, K2, V> void restoreNestedMap(Map<K1, Map<K2, V>> target, Map<K1, Map<K2, V>> source) {
        target.clear();
        source.forEach((k, inner) -> target.put(k, new HashMap<>(inner)));
    }

    private static <K, V> Map<K, Set<V>> copyNestedSet(Map<K, Set<V>> source) {
        var copy = new HashMap<K, Set<V>>(source.size());
        source.forEach((k, inner) -> copy.put(k, new HashSet<>(inner)));
        return copy;
    }

    private static <K, V> void restoreNestedSet(Map<K, Set<V>> target, Map<K, Set<V>> source) {
        target.clear();
        source.forEach((k, inner) -> target.put(k, new HashSet<>(inner)));
    }

    private static <V> Map<CorporationId, Map<Year, SortedMap<LocalDate, V>>> copyNestedSortedMap(
            Map<CorporationId, Map<Year, SortedMap<LocalDate, V>>> source) {
        var copy = new HashMap<CorporationId, Map<Year, SortedMap<LocalDate, V>>>(source.size());
        source.forEach((corp, byYear) -> {
            var yearCopy = new HashMap<Year, SortedMap<LocalDate, V>>(byYear.size());
            byYear.forEach((y, byDay) -> yearCopy.put(y, new TreeMap<>(byDay)));
            copy.put(corp, yearCopy);
        });
        return copy;
    }

    private static void restoreReassessed(
            Map<CorporationId, Map<Year, SortedMap<LocalDate, Money>>> target,
            Map<CorporationId, Map<Year, SortedMap<LocalDate, Money>>> source) {
        target.clear();
        source.forEach((corp, byYear) -> {
            var yearCopy = new HashMap<Year, SortedMap<LocalDate, Money>>(byYear.size());
            byYear.forEach((y, byDay) -> yearCopy.put(y, new TreeMap<>(byDay)));
            target.put(corp, yearCopy);
        });
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class ElectionsSnapshot implements Snapshot {
        private final Map<CorporationId, Map<Year, YearEndSizing>> sizedByYearEnd;
        private final Map<CorporationId, Map<TaxYear, YearEndSizing>> sizedByTaxYear;
        private final Map<CorporationId, Map<LocalDate, Quoted>> quoted;
        private final Map<CorporationId, Set<Year>> unquoted;
        private final Map<CorporationId, Set<Year>> quotable;
        private final Map<CorporationId, Map<Year, FoundLater>> filed;
        private final Map<CorporationId, Map<TaxYear, FoundLater>> filedByTaxYear;
        private final Map<CorporationId, Map<Year, SortedMap<LocalDate, Money>>> reassessed;
        private final Map<CorporationId, Map<TaxYear, OpeningOf>> assumedOpenings;
        private final Map<CorporationId, Map<TaxYear, OpeningOf>> openedWith;
        private final Map<PaidAcrossKey, List<CorporateFlow>> assumedPaidAcross;
        private final Map<PaidAcrossKey, SettledPaidAcross> settledPaidAcross;
        private final Map<LoanYearKey, Map<LoanPaymentKey, Money>> settledLoanPayments;
        private final RoundChange loanShortfallChange;
        private final Map<Year, List<TrustReceipt>> settledTrustReceipts;
        private final RoundChange trustPayoutChange;
        private final @Nullable Map<CorporationId, Map<Year, CorporateTax>> taxes;
    }

    @Override
    public boolean settleInYear(CorporationsYear year, Snapshot beforeYear) {
        if (!(beforeYear instanceof ElectionsSnapshot snap)
                || year.corporations().isEmpty()) {
            return false;
        }
        Year calendarYear = year.year();
        boolean anyMoved = false;
        for (var entry : year.corporations().entrySet()) {
            var payer = entry.getKey();
            var row = entry.getValue();
            if (row.earlierYear() != null || !Year.from(row.taxYearStart()).equals(calendarYear)) {
                return false;
            }
            if (!year.capitalDividendsPastCda(payer).isEmpty()) {
                return false;
            }
            for (var room : row.paymentRooms()) {
                if (room.affordableShare().compareTo(Rate.ONE) < 0) {
                    return false;
                }
            }
            var booked = year.booked().getOrDefault(payer, List.of());
            var tax = row.tax();
            boolean hasExcessEligible = !tax.artificialEligibleDesignation()
                    && tax.schedule55().originalDividends().stream()
                            .anyMatch(d -> d.excessiveDesignation().isPositive());
            if (hasExcessEligible && hasNonStrategyEligible(booked, payer)) {
                return false;
            }
            var taxYear = TaxYear.builder()
                    .start(row.taxYearStart())
                    .end(row.taxYearEnd())
                    .build();
            if (quotable.getOrDefault(payer, Set.of()).contains(calendarYear)) {
                var is = filedByTaxYear.getOrDefault(payer, Map.of()).get(taxYear);
                if (is == null) {
                    is = filed.getOrDefault(payer, Map.of()).getOrDefault(calendarYear, FoundLater.NONE);
                }
                if (!is.equals(foundLater(payer, taxYear))) {
                    return false;
                }
            }
            var was = taxes.getOrDefault(payer, Map.of()).get(calendarYear);
            var drawn = drawnTypes(booked, payer);
            var sized = sizedByTaxYear.getOrDefault(payer, Map.of()).get(taxYear);
            if (sized == null) {
                sized = sizedByYearEnd.getOrDefault(payer, Map.of()).get(calendarYear);
            }
            if (sized != null
                    && !yearEndMoved(calendarYear, sized, was, tax, drawn)
                            .largest()
                            .isZero()) {
                anyMoved = true;
            }
        }
        if (!anyMoved) {
            return false;
        }
        restorePerRun(snap);
        for (var entry : year.corporations().entrySet()) {
            taxes.computeIfAbsent(entry.getKey(), _ -> new HashMap<>())
                    .put(calendarYear, entry.getValue().tax());
        }
        return true;
    }

    private static boolean hasNonStrategyEligible(List<CorporateFlow> booked, CorporationId payer) {
        for (var flow : booked) {
            if (flow instanceof CorporateFlow.EstateRedemption r
                    && r.corporationId().equals(payer)
                    && r.eligibleDividend().isPositive()) {
                return true;
            }
            if (flow instanceof CorporateFlow.Dividend d
                    && d.corporationId().equals(payer)
                    && d.type() == DividendType.ELIGIBLE
                    && d.origin() != FlowOrigin.STRATEGY
                    && d.amount().isPositive()) {
                return true;
            }
        }
        return false;
    }

    /**
     * A run's share of the eligible dividends designated in the year past the GRIP at its end (Schedule 55), its CDA
     * immediately before each day's capital dividends (the next run's draws pay within it), and its excess capital
     * dividends against what it paid as capital dividends that day: past those it decided, elected of those it declared
     * (the shares elected so far already paid as taxable); what each figure and share that moved moved.
     */
    RoundChange elect(List<CorporationsYear> years, List<CorporateFlow.Scheduled> declared) {
        // Only the last run's disagreements are the projection's.
        unnamed.clear();
        var raised = RoundChange.NONE;
        for (var year : years) {
            var gripDropped = new HashMap<CorporationId, Money>();
            raised = raised.plus(agree(year, gripDropped));
            for (var entry : year.corporations().entrySet()) {
                var payer = entry.getKey();
                var row = entry.getValue();
                var earlier = row.earlierYear();
                var tax = row.tax();
                var booked = year.booked().getOrDefault(payer, List.of());
                if (earlier == null) {
                    Money gripDrop = gripDropped.getOrDefault(payer, Money.ZERO);
                    Money drawnEligible = drawnEligible(booked, payer);
                    raised = raised.plus(electEligible(payer, year.year(), tax, gripDrop, drawnEligible));
                    raised = raised.plus(cdaBeforeDividends(payer, year.year(), tax, booked));
                } else {
                    raised = raised.plus(electEligible(payer, year.year(), earlier.tax(), tax, Money.ZERO, Money.ZERO));
                    raised = raised.plus(
                            cdaBeforeDividends(payer, year.year(), earlier.tax(), tax, row.taxYearStart(), booked));
                }
                for (var day : year.capitalDividendsPastCda(payer).entrySet()) {
                    Money paid = paidCapital(year.booked().getOrDefault(payer, List.of()), payer, day.getKey());
                    Money own = declaredCapital(declared, payer, day.getKey()).min(paid);
                    // The excess is the decided ones' first: the next run pays them within the account.
                    Money elected =
                            day.getValue().minus(paid.minus(own)).atLeastZero().min(own);
                    var change = elect(capital, payer, day.getKey(), year.year(), elected, own);
                    // What's elected that day: what the run paid separate, and the excess it now elects.
                    if (!change.years().isEmpty()) {
                        capitalElected
                                .computeIfAbsent(payer, _ -> new HashMap<>())
                                .computeIfAbsent(year.year(), _ -> new HashMap<>())
                                .put(
                                        day.getKey(),
                                        paidSeparate(year.booked().getOrDefault(payer, List.of()), payer, day.getKey())
                                                .plus(elected));
                    }
                    raised = raised.plus(change);
                }
            }
        }
        raised = raised.plus(foundLater(years));
        raised = raised.plus(openingsMoved());
        raised = raised.plus(paidAcrossMoved());
        raised = raised.plus(loanPaymentsMoved());
        raised = raised.plus(trustPayoutsMoved());
        // The next run quotes its own days.
        quoted.clear();
        unquoted.clear();
        quotable.clear();
        sizedByYearEnd.clear();
        sizedByTaxYear.clear();
        return raised;
    }

    /**
     * The agreement check: a day's capital dividends typed against the CDA quoted as the year ran to it (CdaRoom) and
     * still past the account the year's return found that day (s. 83(2)(a)) once the corporation's rounds retyped the
     * drawn ones (every holder's part of a class's): a declared or pool capital dividend's excess is {@link #elect}'s
     * (s. 184(3)); any other is a disagreement of no named cause, run again and warned of.
     */
    private RoundChange agree(CorporationsYear year, Map<CorporationId, Money> gripDropped) {
        var change = RoundChange.NONE;
        for (var payer : year.taxPayments().keySet()) {
            var corporation = year.corporations().get(payer);
            if (corporation != null) {
                var earlier = corporation.earlierYear();
                var firstRow = earlier != null ? earlier : corporation;
                var firstTax = firstRow.tax();
                var firstTaxYear = TaxYear.builder()
                        .start(firstRow.taxYearStart())
                        .end(firstRow.taxYearEnd())
                        .build();
                var was = taxes.computeIfAbsent(payer, _ -> new HashMap<>()).put(year.year(), firstTax);
                var drawn = drawnTypes(year.booked().getOrDefault(payer, List.of()), payer);
                var firstSized = sizedByTaxYear.getOrDefault(payer, Map.of()).get(firstTaxYear);
                if (firstSized == null) {
                    firstSized = sizedByYearEnd.getOrDefault(payer, Map.of()).get(year.year());
                }
                if (firstSized != null) {
                    change = change.plus(yearEndMoved(year.year(), firstSized, was, firstTax, drawn));
                    if (earlier == null
                            && !firstTax.artificialEligibleDesignation()
                            && (firstSized.reads(DividendPool.GENERAL_RATE_INCOME_POOL)
                                    || firstSized.reads(DividendPool.ERDTOH))) {
                        Money drop = PoolAdditions.of(was)
                                .grip()
                                .minus(PoolAdditions.of(firstTax).grip())
                                .atLeastZero();
                        if (drop.isPositive()) {
                            gripDropped.merge(payer, drop, Money::plus);
                        }
                    }
                }
                if (earlier != null) {
                    var secondTaxYear = TaxYear.builder()
                            .start(corporation.taxYearStart())
                            .end(corporation.taxYearEnd())
                            .build();
                    var wasSecond = secondYearTaxes
                            .computeIfAbsent(payer, _ -> new HashMap<>())
                            .put(secondTaxYear, corporation.tax());
                    var secondSized =
                            sizedByTaxYear.getOrDefault(payer, Map.of()).get(secondTaxYear);
                    if (secondSized != null) {
                        change = change.plus(
                                yearEndMoved(year.year(), secondSized, wasSecond, corporation.tax(), drawn));
                    }
                }
            }
            var days = quoted.getOrDefault(payer, Map.of());
            var booked = year.booked().getOrDefault(payer, List.of());
            for (var day : year.capitalDividendsPastCda(payer).entrySet()) {
                if (!days.containsKey(day.getKey()) || !day.getValue().isPositive()) {
                    continue;
                }
                var cause = capitalOn(booked, payer, day.getKey(), FlowOrigin.SCHEDULED) ? null : Disagreement.UNNAMED;
                if (cause == null) {
                    continue;
                }
                disagreements.merge(cause, 1, Integer::sum);
                if (cause == Disagreement.UNNAMED) {
                    unnamed.computeIfAbsent(payer, _ -> new HashMap<>())
                            .merge(year.year(), day.getValue(), Money::plus);
                }
                change = change.plus(RoundChange.of(year.year(), day.getValue()));
            }
        }
        return change;
    }

    /**
     * How far the GRIP and each RDTOH at the year's end moved from what the run sized the year's dividends by (the
     * last run's additions, {@code was}'s, none before a run), where the next run, sized by this one's, would type a
     * dividend differently ({@link #bound}).
     */
    static RoundChange yearEndMoved(
            Year year, YearEndSizing sized, @Nullable CorporateTax was, CorporateTax now, Set<DividendType> drawn) {
        return yearEndMoved(
                year,
                sized,
                PoolAdditions.of(was),
                PoolAdditions.of(now),
                Left.builder()
                        .grip(now.schedule55().grip().minus(now.schedule55().eligibleDividendsPaid()))
                        .eligibleRdtoh(now.eligibleRdtoh().closing())
                        .nonEligibleRdtoh(now.nonEligibleRdtoh().closing())
                        .build(),
                drawn);
    }

    /**
     * {@link #yearEndMoved(Year, YearEndSizing, CorporateTax, CorporateTax, Set)}, the additions and what's left given.
     * The GRIP's room types eligible what the draws and class dividends out of the GRIP or the ERDTOH take of it (the
     * ERDTOH's dividends are eligible, within the GRIP), the rest non-eligible; each RDTOH's room types what a draw or
     * a class dividend out of it takes, a draw past it typed by the pools after it: past the ERDTOH, eligible still
     * where the GRIP is drawn on too.
     *
     * @param drawn the types the run's draws on the payer were paid in
     */
    static RoundChange yearEndMoved(
            Year year,
            YearEndSizing sized,
            PoolAdditions before,
            PoolAdditions after,
            Left left,
            Set<DividendType> drawn) {
        Money moved = Money.ZERO;
        if (sized.reads(DividendPool.GENERAL_RATE_INCOME_POOL) || sized.reads(DividendPool.ERDTOH)) {
            boolean whole = sized.classes().contains(DividendPool.GENERAL_RATE_INCOME_POOL)
                    || sized.classes().contains(DividendPool.ERDTOH);
            // An eligible dividend past the year-end GRIP is excessive: a fall below what was paid moves the next run.
            moved = moved.plus(bound(
                    after.grip().minus(before.grip()),
                    left.grip(),
                    whole || drawn.contains(DividendType.NON_ELIGIBLE),
                    true));
        }
        if (sized.reads(DividendPool.ERDTOH)) {
            moved = moved.plus(bound(
                    after.eligibleRdtoh().minus(before.eligibleRdtoh()),
                    left.eligibleRdtoh(),
                    sized.classes().contains(DividendPool.ERDTOH)
                            || (!sized.draws().contains(DividendPool.GENERAL_RATE_INCOME_POOL)
                                    && drawn.contains(DividendType.NON_ELIGIBLE)),
                    sized.classes().contains(DividendPool.ERDTOH)));
        }
        if (sized.reads(DividendPool.NERDTOH)) {
            boolean whole = sized.classes().contains(DividendPool.NERDTOH);
            moved = moved.plus(bound(
                    after.nonEligibleRdtoh().minus(before.nonEligibleRdtoh()),
                    left.nonEligibleRdtoh(),
                    whole
                            || (sized.draws().contains(DividendPool.NERDTOH)
                                    && (drawn.contains(DividendType.ELIGIBLE) || drawn.contains(DividendType.CAPITAL))),
                    whole));
        }
        return moved.isZero() ? RoundChange.NONE : RoundChange.of(year, moved);
    }

    /**
     * What the year's dividends left of each pool at the year's end.
     *
     * @param grip           the GRIP's past the year's eligible dividends (Schedule 55 line 160 less line 150),
     *     negative where they're past it
     * @param eligibleRdtoh  the eligible RDTOH's past the year's refund out of it (its closing)
     * @param nonEligibleRdtoh the non-eligible RDTOH's past the year's refund out of it (its closing)
     */
    @Builder(toBuilder = true)
    record Left(Money grip, Money eligibleRdtoh, Money nonEligibleRdtoh) {
        Left {
            requireNonNull(grip);
            requireNonNull(eligibleRdtoh);
            requireNonNull(nonEligibleRdtoh);
        }
    }

    /**
     * The move, where the next run's dividends would be typed differently by it, more than a dollar either way (the
     * forms' lines are whole dollars): a rise where the year's dividends took all the room they were sized by ({@code
     * left} less the rise within a dollar of none) and one was typed past it ({@code typedPast}: a class dividend out
     * of it takes it whole, a draw past it was paid in another type); a fall, where {@code fallsMove}, below what the
     * year's dividends paid ({@code left} past a dollar below none). Where the account caps the year's refund and no
     * dividend is typed by its room, a fall moves nothing: the calculator refunds what the law gives (s. 129(1)(a)).
     */
    static Money bound(Money move, Money left, boolean typedPast, boolean fallsMove) {
        if (move.isGreaterThan(Money.DOLLAR)) {
            return typedPast && !left.minus(move).isGreaterThan(Money.DOLLAR) ? move : Money.ZERO;
        }
        if (move.negate().isGreaterThan(Money.DOLLAR)) {
            return fallsMove && left.negate().isGreaterThan(Money.DOLLAR) ? move.negate() : Money.ZERO;
        }
        return Money.ZERO;
    }

    private static Money drawnEligible(List<CorporateFlow> booked, CorporationId payer) {
        Money total = Money.ZERO;
        for (var flow : booked) {
            if (flow instanceof CorporateFlow.EstateRedemption r
                    && r.corporationId().equals(payer)
                    && r.eligibleDividend().isPositive()) {
                return Money.ZERO;
            }
            if (flow instanceof CorporateFlow.Dividend d
                    && d.corporationId().equals(payer)
                    && d.origin() == FlowOrigin.STRATEGY
                    && d.type() == DividendType.ELIGIBLE
                    && d.amount().isPositive()) {
                total = total.plus(d.amount());
            }
        }
        return total;
    }

    /** The types the run's draws on the payer were paid in: the household's dividends it decided. */
    private static Set<DividendType> drawnTypes(List<CorporateFlow> booked, CorporationId payer) {
        var types = EnumSet.noneOf(DividendType.class);
        for (var flow : booked) {
            if (flow instanceof CorporateFlow.Dividend d
                    && d.corporationId().equals(payer)
                    && d.origin() == FlowOrigin.STRATEGY
                    && d.amount().isPositive()) {
                types.add(d.type());
            }
        }
        return types;
    }

    /**
     * Whether the payer paid a capital dividend of the origin on the day.
     */
    private static boolean capitalOn(
            List<CorporateFlow> booked, CorporationId payer, LocalDate day, FlowOrigin origin) {
        return booked.stream()
                .anyMatch(f -> f instanceof CorporateFlow.Dividend d
                        && d.corporationId().equals(payer)
                        && d.date().equals(day)
                        && d.type() == DividendType.CAPITAL
                        && d.origin() == origin);
    }

    /**
     * Keeps what this run found only at each year's end of its CDA through its days for the next run's quotes (the
     * losses an acquisition after a day denies, a reassessment's since among them; the subsidiaries wound up into it);
     * what moved from the last run's, where the payer's capital dividends typed against quotes from the first day it
     * moved on read it: those days' room moves with it (a rise left unused, a fall retyped within the year), so the
     * plan runs again.
     */
    private RoundChange foundLater(List<CorporationsYear> years) {
        var now = new HashMap<CorporationId, Map<Year, FoundLater>>();
        filed.forEach((payer, byYear) -> byYear.forEach((year, found) -> {
            var more = reassessed.getOrDefault(payer, Map.of()).getOrDefault(year, Collections.emptySortedMap());
            var denied = new TreeMap<>(found.lossesDenied());
            more.forEach((day, loss) -> denied.merge(day, loss, Money::plus));
            now.computeIfAbsent(payer, _ -> new HashMap<>())
                    .put(year, found.toBuilder().lossesDenied(denied).build());
        }));
        var nowByTaxYear = new HashMap<CorporationId, Map<TaxYear, FoundLater>>();
        filedByTaxYear.forEach((payer, byTaxYear) -> byTaxYear.forEach((taxYear, found) -> {
            var more = reassessed
                    .getOrDefault(payer, Map.of())
                    .getOrDefault(Year.from(taxYear.end()), Collections.emptySortedMap());
            var denied = new TreeMap<>(found.lossesDenied());
            more.forEach((day, loss) -> {
                if (taxYear.contains(day)) {
                    denied.merge(day, loss, Money::plus);
                }
            });
            nowByTaxYear
                    .computeIfAbsent(payer, _ -> new HashMap<>())
                    .put(taxYear, found.toBuilder().lossesDenied(denied).build());
        }));
        var change = RoundChange.NONE;
        for (var year : years) {
            for (var entry : year.corporations().entrySet()) {
                var payer = entry.getKey();
                if (!quotable.getOrDefault(payer, Set.of()).contains(year.year())) {
                    continue;
                }
                var row = entry.getValue();
                var booked = year.booked().getOrDefault(payer, List.of());
                var rows = row.earlierYear() == null ? List.of(row) : List.of(row.earlierYear(), row);
                for (var tyRow : rows) {
                    var ty = TaxYear.builder()
                            .start(tyRow.taxYearStart())
                            .end(tyRow.taxYearEnd())
                            .build();
                    var is = nowByTaxYear.getOrDefault(payer, Map.of()).get(ty);
                    if (is == null) {
                        is = now.getOrDefault(payer, Map.of()).getOrDefault(year.year(), FoundLater.NONE);
                    }
                    var was = foundLater(payer, ty);
                    if (is.equals(was)) {
                        continue;
                    }
                    var from = firstMoved(is, was);
                    boolean read = booked.stream()
                            .anyMatch(f -> f instanceof CorporateFlow.Dividend d
                                    && d.corporationId().equals(payer)
                                    && d.type() == DividendType.CAPITAL
                                    && d.origin() == FlowOrigin.STRATEGY
                                    && ty.contains(d.date())
                                    && !d.date().isBefore(from));
                    if (read) {
                        change = change.plus(
                                RoundChange.of(year.year(), moved(is, was).max(Money.CENT)));
                    }
                }
            }
        }
        foundLater = now;
        foundLaterByTaxYear = nowByTaxYear;
        filed.clear();
        filedByTaxYear.clear();
        reassessed.clear();
        return change;
    }

    /**
     * Keeps each fiscal taxation year's actual opening balances for the next run's year-start decisions (M8), and
     * flags a rerun where a decision made ahead of a close assumed a different opening than the close left.
     */
    private RoundChange openingsMoved() {
        if (assumedOpenings.isEmpty() && openedWith.isEmpty()) {
            return RoundChange.NONE;
        }
        var change = RoundChange.NONE;
        for (var entry : assumedOpenings.entrySet()) {
            var payer = entry.getKey();
            for (var byYear : entry.getValue().entrySet()) {
                var taxYear = byYear.getKey();
                var actual = openedWith.getOrDefault(payer, Map.of()).get(taxYear);
                if (actual != null && !actual.equals(byYear.getValue())) {
                    change = change.plus(RoundChange.of(
                            Year.from(taxYear.start()),
                            openingMove(actual, byYear.getValue()).max(Money.CENT)));
                }
            }
        }
        openings = new HashMap<>(openedWith);
        assumedOpenings.clear();
        openedWith.clear();
        return change;
    }

    private static Money openingMove(OpeningOf actual, OpeningOf assumed) {
        Money moved = actual.netAssets().minus(assumed.netAssets()).abs();
        var a = actual.notional();
        var b = assumed.notional();
        moved = moved.max(a.cda().minus(b.cda()).abs())
                .max(a.grip().minus(b.grip()).abs())
                .max(a.eligibleRdtoh().minus(b.eligibleRdtoh()).abs())
                .max(a.nonEligibleRdtoh().minus(b.nonEligibleRdtoh()).abs());
        var loans = new HashSet<AccountId>(actual.loanOwed().keySet());
        loans.addAll(assumed.loanOwed().keySet());
        for (var loan : loans) {
            moved = moved.max(actual.loanOwed()
                    .getOrDefault(loan, Money.ZERO)
                    .minus(assumed.loanOwed().getOrDefault(loan, Money.ZERO))
                    .abs());
        }
        return moved;
    }

    /**
     * Keeps each payer's settled cross-year-end flows to a holder that closed earlier (P3), and flags a rerun where
     * the payer's close paid a different cash or capital dividend than the holder's close received.
     */
    private RoundChange paidAcrossMoved() {
        if (assumedPaidAcross.isEmpty() && settledPaidAcross.isEmpty()) {
            return RoundChange.NONE;
        }
        var change = RoundChange.NONE;
        for (var entry : assumedPaidAcross.entrySet()) {
            var key = entry.getKey();
            var settled = settledPaidAcross.get(key);
            if (settled != null && !sameCashAndCapital(entry.getValue(), settled.flows())) {
                Money moved = paidAcrossDelta(entry.getValue(), settled.flows()).max(Money.CENT);
                // Emit the payer year's start year so any holder that closed before the payer's year-end (and before
                // a prefix cutYear) is invalidated and re-run rather than restoring stale assumedPaidAcross.
                change = change.plus(RoundChange.of(Year.from(key.payerYear().start()), moved));
            }
        }
        paidAcross = new HashMap<>(settledPaidAcross);
        assumedPaidAcross.clear();
        settledPaidAcross.clear();
        return change;
    }

    /**
     * Merges settled inter-corporate loan payments for the next run and returns any shortfall moves across closed or
     * committed years (M6d).
     */
    private RoundChange loanPaymentsMoved() {
        var change = loanShortfallChange;
        if (!settledLoanPayments.isEmpty()) {
            loanPayments.putAll(settledLoanPayments);
            settledLoanPayments.clear();
        }
        loanShortfallChange = RoundChange.NONE;
        return change;
    }

    /**
     * Merges settled calendar-year trust receipts for the next run and returns any trust payout moves across closed
     * taxation years (M7b).
     */
    private RoundChange trustPayoutsMoved() {
        var change = trustPayoutChange;
        if (!settledTrustReceipts.isEmpty()) {
            trustReceipts.putAll(settledTrustReceipts);
            settledTrustReceipts.clear();
        }
        trustPayoutChange = RoundChange.NONE;
        return change;
    }

    private static boolean sameCashAndCapital(List<CorporateFlow> assumed, List<CorporateFlow> settled) {
        return cashAndCapital(assumed).equals(cashAndCapital(settled));
    }

    private static Money paidAcrossDelta(List<CorporateFlow> assumed, List<CorporateFlow> settled) {
        var a = cashAndCapital(assumed);
        var b = cashAndCapital(settled);
        var days = new TreeSet<LocalDate>(a.keySet());
        days.addAll(b.keySet());
        Money moved = Money.ZERO;
        for (var day : days) {
            var da = a.getOrDefault(day, List.of(Money.ZERO, Money.ZERO));
            var db = b.getOrDefault(day, List.of(Money.ZERO, Money.ZERO));
            moved = moved.plus(da.get(0).minus(db.get(0)).abs())
                    .plus(da.get(1).minus(db.get(1)).abs());
        }
        return moved;
    }

    private static Map<LocalDate, List<Money>> cashAndCapital(List<CorporateFlow> flows) {
        var byDay = new TreeMap<LocalDate, List<Money>>();
        for (var flow : flows) {
            var day = byDay.computeIfAbsent(flow.date(), _ -> new ArrayList<>(List.of(Money.ZERO, Money.ZERO)));
            day.set(0, day.get(0).plus(flow.amount()));
            if (flow instanceof CorporateFlow.Dividend d && d.type() == DividendType.CAPITAL) {
                day.set(1, day.get(1).plus(flow.amount()));
            }
        }
        return byDay;
    }

    /** The first day the two differ on. */
    private static LocalDate firstMoved(FoundLater is, FoundLater was) {
        var days = new TreeSet<LocalDate>();
        var denied = new TreeSet<>(is.lossesDenied().keySet());
        denied.addAll(was.lossesDenied().keySet());
        for (var day : denied) {
            if (!Objects.equals(is.lossesDenied().get(day), was.lossesDenied().get(day))) {
                days.add(day);
            }
        }
        if (!is.woundUp().equals(was.woundUp())) {
            is.woundUp().forEach(w -> days.add(w.day()));
            was.woundUp().forEach(w -> days.add(w.day()));
        }
        return days.isEmpty() ? LocalDate.MIN : days.first();
    }

    /** How far the CDA's parts the two give moved, day by day and part by part. */
    private static Money moved(FoundLater is, FoundLater was) {
        Money moved = Money.ZERO;
        var days = new TreeSet<>(is.lossesDenied().keySet());
        days.addAll(was.lossesDenied().keySet());
        for (var day : days) {
            moved = moved.plus(is.lossesDenied()
                    .getOrDefault(day, Money.ZERO)
                    .minus(was.lossesDenied().getOrDefault(day, Money.ZERO))
                    .abs());
        }
        return moved.plus(parts(is).minus(parts(was)).abs());
    }

    /**
     * The subsidiaries' parts the parent's account takes on: their gains, receipts and insurance less what they paid.
     */
    private static Money parts(FoundLater found) {
        return found.woundUp().stream()
                .map(w -> w.transferred()
                        .capitalGains()
                        .plus(w.transferred().capitalDividendsReceived())
                        .plus(w.transferred().lifeInsurance())
                        .minus(w.transferred().capitalDividendsPayable()))
                .collect(Money.summing());
    }

    /** Keeps the run's CDA before each day's dividends for the next run; what it moved from the last run's. */
    private RoundChange cdaBeforeDividends(
            CorporationId payer, Year year, CorporateTax tax, List<CorporateFlow> booked) {
        return cdaBeforeDividends(payer, year, tax, null, null, booked);
    }

    /**
     * As {@link #cdaBeforeDividends(CorporationId, Year, CorporateTax, List)}, merging two taxation years in one
     * calendar year.
     */
    private RoundChange cdaBeforeDividends(
            CorporationId payer,
            Year year,
            CorporateTax first,
            @Nullable CorporateTax second,
            @Nullable LocalDate secondStart,
            List<CorporateFlow> booked) {
        var now = new TreeMap<LocalDate, Money>();
        first.cdaBeforeDividends().forEach(d -> now.put(d.date(), d.balance()));
        if (second != null) {
            second.cdaBeforeDividends().forEach(d -> now.put(d.date(), d.balance()));
        }
        var byYear = cdaBeforeDividends.computeIfAbsent(payer, _ -> new HashMap<>());
        var last = byYear.getOrDefault(year, Collections.emptySortedMap());
        if (now.equals(last)) {
            return RoundChange.NONE;
        }
        byYear.put(year, now);
        // Typed against the day's own quotes, a draw past the account was retyped within the year (its corporation's
        // rounds), and one the account rose past since leaves room unused: lawful, and kept in the CDA for later
        // dividends (the owner's decision 4). Neither runs the plan again.
        if (typedAgainstQuotes(payer, year, booked)) {
            return RoundChange.NONE;
        }
        var days = new TreeSet<>(now.keySet());
        days.addAll(last.keySet());
        Money moved = Money.ZERO;
        for (var day : days) {
            boolean inSecond = second != null && secondStart != null && !day.isBefore(secondStart);
            CorporateTax active = inSecond ? requireNonNull(second) : first;
            SortedMap<LocalDate, Money> activeLast =
                    secondStart == null ? last : inSecond ? last.tailMap(secondStart) : last.headMap(secondStart);
            SortedMap<LocalDate, Money> activeNow =
                    secondStart == null ? now : inSecond ? now.tailMap(secondStart) : now.headMap(secondStart);
            Money opening = active.cda().opening().atLeastZero();
            Money was = on(activeLast, day, opening);
            Money change = on(activeNow, day, opening).minus(was);
            // A fall can leave a capital dividend past the account; a rise matters only where the run's capital
            // dividends through the day took all it let them, the rest of the room unused either way.
            Money paid = paidThrough(active, day);
            if (change.isNegative() || (change.isPositive() && !paid.isLessThan(was))) {
                moved = moved.plus(change.abs());
            }
        }
        return moved.isZero() ? RoundChange.NONE : RoundChange.of(year, moved);
    }

    /**
     * Whether every capital dividend the payer paid in the year was typed against the CDA quoted on its day, the year
     * run day by day as the household's: none typed against the last run's figure (a day unquoted, a capital dividend
     * it declares or pays out of a pool); a year with none typed among them. Then a fall
     * past the account is the agreement check's, and the last run's figure moving needs no other run but where the
     * quotes' tax payments weren't the return's.
     */
    private boolean typedAgainstQuotes(CorporationId payer, Year year, List<CorporateFlow> booked) {
        return quotable.getOrDefault(payer, Set.of()).contains(year)
                && !unquoted.getOrDefault(payer, Set.of()).contains(year)
                && booked.stream()
                        .noneMatch(f -> f instanceof CorporateFlow.Dividend d
                                && d.corporationId().equals(payer)
                                && d.type() == DividendType.CAPITAL
                                && d.origin() == FlowOrigin.SCHEDULED);
    }

    /** The capital dividends that became payable through the day. */
    private static Money paidThrough(CorporateTax tax, LocalDate day) {
        Money paid = Money.ZERO;
        for (var election : tax.capitalDividendElections()) {
            if (!election.payable().isAfter(day)) {
                paid = paid.plus(election.dividend());
            }
        }
        return paid;
    }

    /** The account immediately before the dividends of the last of its days through the day; its opening before. */
    private static Money on(SortedMap<LocalDate, Money> days, LocalDate day, Money opening) {
        var through = days.headMap(day.plusDays(1));
        return through.isEmpty() ? opening : getRequired(through, through.lastKey());
    }

    /**
     * Each day's share of the eligible dividends it designated that day past the GRIP at the year end: their excessive
     * designation as the calculator worked it for each (Schedule 55, s. 89(1) "excessive eligible dividend designation"
     * (a): (A − B) × C / A at the cent, A all the year's eligible dividends designated, those paid as non-eligible by
     * the share elected so far included) over the dividends. An artificial designation (s. 89(1) "excessive eligible
     * dividend designation" (c), s. 185.1(1)(b)) takes no election: s. 185.1(2)'s opening words exclude it.
     */
    private RoundChange electEligible(
            CorporationId payer, Year year, CorporateTax tax, Money gripDrop, Money drawnEligible) {
        return electEligible(payer, year, tax, null, gripDrop, drawnEligible);
    }

    /**
     * As {@link #electEligible(CorporationId, Year, CorporateTax, Money, Money)}, merging two taxation years in one calendar year.
     */
    private RoundChange electEligible(
            CorporationId payer,
            Year year,
            CorporateTax first,
            @Nullable CorporateTax second,
            Money gripDrop,
            Money drawnEligible) {
        if (first.artificialEligibleDesignation() && (second == null || second.artificialEligibleDesignation())) {
            return RoundChange.NONE;
        }
        var designated = new TreeMap<LocalDate, Money>();
        var excess = new TreeMap<LocalDate, Money>();
        if (!first.artificialEligibleDesignation()) {
            for (var dividend : first.schedule55().originalDividends()) {
                designated.merge(dividend.date(), dividend.eligibleDividend(), Money::plus);
                excess.merge(dividend.date(), dividend.excessiveDesignation(), Money::plus);
            }
        }
        if (second != null && !second.artificialEligibleDesignation()) {
            for (var dividend : second.schedule55().originalDividends()) {
                designated.merge(dividend.date(), dividend.eligibleDividend(), Money::plus);
                excess.merge(dividend.date(), dividend.excessiveDesignation(), Money::plus);
            }
        }
        return electEligible(payer, year, designated, excess, gripDrop, drawnEligible);
    }

    /**
     * @param designated day → the eligible dividends designated that day (C)
     * @param excess     day → their excessive designation
     */
    RoundChange electEligible(
            CorporationId payer,
            Year year,
            SortedMap<LocalDate, Money> designated,
            SortedMap<LocalDate, Money> excess) {
        return electEligible(payer, year, designated, excess, Money.ZERO, Money.ZERO);
    }

    private RoundChange electEligible(
            CorporationId payer,
            Year year,
            SortedMap<LocalDate, Money> designated,
            SortedMap<LocalDate, Money> excess,
            Money gripDrop,
            Money drawnEligible) {
        var byYear = eligible.computeIfAbsent(payer, _ -> new HashMap<>());
        SortedMap<LocalDate, Ratio> old = byYear.getOrDefault(year, Collections.emptySortedMap());
        Money elected = Money.sum(excess.values());
        if (old.isEmpty() && !elected.isPositive()) {
            return RoundChange.NONE;
        }
        // When the excess is solely from drawn eligible dividends sized by the previous run's higher GRIP, updating
        // LastRunPools.tax already reduces next round's drawn eligible dividends by gripDrop; electing s. 185.1(2) on
        // top would double-count the reduction and force an extra ping-pong round to clear the election.
        if (old.isEmpty() && !elected.isGreaterThan(drawnEligible) && !elected.isGreaterThan(gripDrop)) {
            return RoundChange.of(year, elected);
        }
        // What's elected is the run's, for the warning, even where the shares don't move.
        eligibleElected.computeIfAbsent(payer, _ -> new HashMap<>()).put(year, elected);
        var shares = new TreeMap<LocalDate, Ratio>();
        Money moved = Money.ZERO;
        for (var day : designated.entrySet()) {
            Money dividend = day.getValue();
            Money now = excess.getOrDefault(day.getKey(), Money.ZERO);
            if (now.isPositive() && dividend.isPositive()) {
                shares.put(day.getKey(), Ratio.of(now, dividend));
            }
            moved = moved.plus(now.minus(dividend.times(old.getOrDefault(day.getKey(), Ratio.ZERO)))
                    .abs());
        }
        if (moved.isZero()) {
            return RoundChange.NONE;
        }
        byYear.put(year, Collections.unmodifiableSortedMap(shares));
        return RoundChange.of(year, moved);
    }

    private static <K> RoundChange elect(
            Map<CorporationId, Map<K, Ratio>> shares,
            CorporationId payer,
            K key,
            Year year,
            Money excess,
            Money total) {
        if (!excess.isPositive() || !total.isPositive()) {
            return RoundChange.NONE;
        }
        var byKey = shares.computeIfAbsent(payer, _ -> new HashMap<>());
        Ratio old = byKey.getOrDefault(key, Ratio.ZERO);
        // What's still paid as capital is the share not yet elected (total): the excess among it raises the share by
        // its part, what the share moves electing that much more.
        Money moved = excess.min(total);
        byKey.put(key, old.plus(Ratio.ONE.minus(old).times(Ratio.of(moved, total))));
        return moved.isZero() ? RoundChange.NONE : RoundChange.of(year, moved);
    }

    private static Money paidCapital(List<CorporateFlow> booked, CorporationId payer, LocalDate day) {
        return booked.stream()
                .filter(f -> f.corporationId().equals(payer)
                        && f.character() == TaxCharacter.CAPITAL_DIVIDEND
                        && f.date().equals(day))
                .map(CorporateFlow::amount)
                .collect(Money.summing());
    }

    private static Money paidSeparate(List<CorporateFlow> booked, CorporationId payer, LocalDate day) {
        return booked.stream()
                .filter(f -> f.corporationId().equals(payer)
                        && f instanceof CorporateFlow.Dividend d
                        && d.separate()
                        && f.date().equals(day))
                .map(CorporateFlow::amount)
                .collect(Money.summing());
    }

    private static Money declaredCapital(List<CorporateFlow.Scheduled> declared, CorporationId payer, LocalDate day) {
        return declared.stream()
                .filter(f -> f.corporationId().equals(payer)
                        && f.character() == TaxCharacter.CAPITAL_DIVIDEND
                        && f.date().equals(day))
                .map(CorporateFlow::amount)
                .collect(Money.summing());
    }

    /**
     * Where the rounds ran out before another run elected it: each payer's capital dividends the last run paid past its
     * CDA, on which the calculator charges Part III tax at 3/5 (s. 184(2)), as the law does on an excess no s. 184(3)
     * election covers. The draws' part of an excess is paid within the account by the next run rather than elected
     * (elect), so only running out of rounds leaves it.
     */
    static List<Warning> pastCdaUnelected(List<CorporationsYear> years, Function<CorporationId, String> name) {
        var warnings = new ArrayList<Warning>();
        for (var year : years) {
            year.capitalDividendsPastCda().forEach((payer, days) -> {
                Money past = Money.sum(days.values());
                if (past.isPositive()) {
                    warnings.add(Warning.builder()
                            .year(year.year())
                            .code("CAPITAL_DIVIDENDS_PAST_CDA_NOT_ELECTED")
                            .about(List.of(payer))
                            .amount(past)
                            .message(String.format(
                                    "%s's capital dividends past its CDA are taxed under Part III (ITA s. 184(2)): the"
                                            + " plan's rounds ran out before it elected (s. 184(3)) or paid them within"
                                            + " the account.",
                                    name.apply(payer)))
                            .build());
                }
            });
        }
        return warnings;
    }

    List<Warning> warnings(Function<CorporationId, String> name) {
        var paid = new LinkedHashMap<CorporationId, Map<Year, Map<DividendType, Money>>>();
        eligibleElected.forEach((payer, years) ->
                years.forEach((year, elected) -> add(paid, payer, year, DividendType.ELIGIBLE, elected)));
        capitalElected.forEach((payer, years) -> years.forEach((year, days) ->
                days.values().forEach(elected -> add(paid, payer, year, DividendType.CAPITAL, elected))));
        var warnings = new ArrayList<Warning>();
        unnamed.forEach((payer, years) -> years.forEach((year, excess) -> warnings.add(Warning.builder()
                .year(year)
                .code("CDA_QUOTE_DISAGREED")
                .about(List.of(payer))
                .amount(excess)
                .message(String.format(
                        "%s's capital dividends were typed against a CDA the year's return doesn't find (ITA s. 83(2)),"
                                + " for no cause the plan knows of: a fault in the projection.",
                        name.apply(payer)))
                .build())));
        paid.forEach((payer, years) -> years.forEach((year, types) -> types.forEach((type, amount) -> {
            if (amount.isPositive()) {
                warnings.add(Warning.builder()
                        .year(year)
                        .code(
                                type == DividendType.ELIGIBLE
                                        ? "ELIGIBLE_DIVIDENDS_ELECTED_NON_ELIGIBLE"
                                        : "CAPITAL_DIVIDENDS_ELECTED_TAXABLE")
                        .about(List.of(payer))
                        .amount(amount)
                        .message(
                                type == DividendType.ELIGIBLE
                                        ? String.format(
                                                "%s's eligible dividends past its GRIP are paid as non-eligible: it elects so (ITA"
                                                        + " s. 185.1(2)) rather than pay Part III.1 tax on them.",
                                                name.apply(payer))
                                        : String.format(
                                                "%s's capital dividends past its CDA are paid as non-eligible: it elects so (ITA"
                                                        + " s. 184(3)) rather than pay Part III tax on them.",
                                                name.apply(payer)))
                        .build());
            }
        })));
        return warnings;
    }

    private static void add(
            Map<CorporationId, Map<Year, Map<DividendType, Money>>> paid,
            CorporationId payer,
            Year year,
            DividendType type,
            Money amount) {
        paid.computeIfAbsent(payer, _ -> new TreeMap<>())
                .computeIfAbsent(year, _ -> new EnumMap<>(DividendType.class))
                .merge(type, amount, Money::plus);
    }
}
