package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.BalanceSheet;
import com.jagsits.financial.corporate.tax.CdaDay;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.corporate.tax.DividendOnShares;
import com.jagsits.financial.corporate.tax.ExcessiveDesignationClaim;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.T2Schedule33;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.planning.account.AccountLedger;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.funding.Retyped;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Its state opens it ({@link CorporationState.Prepared#open}) and closes it ({@link CorporationState#close}); the latest run is
 * run again with the round's tax payments until what it depends on agrees with the round before.
 */
final class OpenCorporateYear {
    private final CorporationState state;
    private final Corporation corporation;
    private final CorporateYearInputs inputs;
    private final TablesUsed checked;

    /** A round's costs of the shares a closed holder passed its parent move it (CorporationState.holdersReceiving). */
    private CorporateHolders holders;

    private Ran latest;
    /** The tax payments each of the year's rounds' returns required, in turn, until they came back to one ({@link #paying}). */
    private final List<List<CorporateFlow>> returned = new ArrayList<>();
    /**
     * Once the rounds' returns came back to tax payments an earlier round's required, those it pays: each instalment
     * the most any return required since ({@link #atLeast}); none before.
     */
    private @Nullable List<CorporateFlow> required;
    /** day → what of its drawn capital dividends the rounds moved to taxable ({@link #retype}): only ever more. */
    private final TreeMap<LocalDate, Dividends> retyped = new TreeMap<>();
    /** The latest run's {@link #retyped}. */
    private List<Retyped> retypedParts = List.of();
    /**
     * Whether the latest run is the one a retype asked for, on the tax payments and pay-ups of the run whose return it
     * read ({@link #settle}).
     */
    private boolean ranForRetype;
    /**
     * Its balance sheet at the year end against the latest round's tax, where its taxable capital grinds this year's
     * business limit (s. 125(5.1)(a)(ii)); else none, the opening's standing for it.
     */
    private @Nullable BalanceSheet balanceSheet;

    OpenCorporateYear(
            CorporationState state,
            Corporation corporation,
            CorporateYearInputs inputs,
            TablesUsed checked,
            CorporateHolders holders,
            List<CorporateFlow> taxPayments,
            @Nullable CorporateYearRun advanced) {
        this.state = state;
        this.corporation = corporation;
        this.inputs = inputs;
        this.checked = checked;
        this.holders = holders;
        var key = firstKey(
                taxPayments,
                state.loanBook().flowsFor(corporation.getId(), inputs.taxYear()),
                state.loanBook().closingOwedByBorrower(corporation.getId()));
        latest = advanced != null && advanced.replan(flows(inputs, corporation.getId(), key))
                ? finishRun(key, advanced)
                : runYear(key);
    }

    /**
     * A year still open valued as though it ended on a day (CorporateYearInputs.valuedOn, the household's December 31
     * inside it): {@code run}, a run of the whole year no other reader holds (a copy of the one advanced day by day, or
     * one begun for this), is applied through that day and grown to its end, and stands as this year's run: the
     * request's row and the report read what it booked by then, over the year's days through that day. None of a year
     * end's own steps is taken (no gains realized on purpose, nothing paid up, nothing published to the trade record:
     * the run's trades are read, never written), and the tax payments are those the run paid by the day.
     *
     * @param inputs the year's inputs, valued on the day
     * @param key the key {@code run} runs with
     */
    OpenCorporateYear(
            CorporationState state,
            Corporation corporation,
            CorporateYearInputs inputs,
            TablesUsed checked,
            CorporateHolders holders,
            RunKey key,
            CorporateYearRun run) {
        this.state = state;
        this.corporation = corporation;
        this.inputs = inputs;
        this.checked = checked;
        this.holders = holders;
        requireNonNull(inputs.valuedOn(), "A year valued while open is valued on a day");
        run.valueOn(inputs.valuedOn());
        LocalDate dayAfter = inputs.runEnds();
        run.advanceTo(dayAfter);
        run.growTo(dayAfter);
        latest = Ran.builder()
                .run(run)
                .key(key.toBuilder()
                        .taxPayments(key.taxPayments().stream()
                                .filter(f -> f.date().isBefore(dayAfter))
                                .toList())
                        .build())
                .payable(Money.ZERO)
                .capitalReturned(Money.ZERO)
                .distributed(Money.ZERO)
                .paidUp(Dividends.NONE)
                .paidUpFlows(List.of())
                .closingPayouts(List.of())
                .closingLoans(List.of())
                .build();
    }

    /** The first round's run key: the year's tax payments, nothing paid up to it yet. */
    static RunKey firstKey(List<CorporateFlow> taxPayments) {
        return firstKey(taxPayments, List.of(), Map.of());
    }

    /** The first round's run key: the year's tax payments and scheduled loan flows, nothing paid up to it yet. */
    static RunKey firstKey(
            List<CorporateFlow> taxPayments,
            List<CorporateFlow> loanFlows,
            Map<InterCorporateLoanId, InterCorporateLoanBook.ClosingOwed> loanClosingOwed) {
        return RunKey.NONE.toBuilder()
                .taxPayments(taxPayments)
                .loanFlows(loanFlows)
                .loanClosingOwed(loanClosingOwed)
                .build();
    }

    /**
     * Its first round's run, started and none of it applied, for the year to be run day by day as its flows become
     * known (CorporateYearRun.replan): as {@link #runYear} starts it, none of its declared dividends limited yet.
     */
    static CorporateYearRun begin(CorporationState state, CorporateYearInputs inputs, CorporationId id, RunKey key) {
        var next = begun(state, inputs, key);
        next.start(flows(inputs, id, key));
        return next;
    }

    /**
     * The year's CDA days through {@code day} (CapitalDividendAccountDays) as its first round's run books them with the
     * inputs' flows, a payment on the day among them where one is quoted: replayed from the year's start on a run of
     * its own, so nothing the year's run holds or the plan shares is written (a run writes the shared trades only as
     * it publishes and files, at its end). {@code received}: the capital dividends and shares disposed of it received
     * from the plan's corporations through the day.
     */
    static List<CdaDay> cdaDaysThrough(
            CorporationState state,
            CorporateYearInputs inputs,
            CorporationId id,
            RunKey key,
            LocalDate day,
            List<CorporateFlow> received) {
        return daysThrough(throughDay(state, inputs, id, key, day), day, received, LastRunPools.FoundLater.NONE);
    }

    /**
     * Inputs to {@link #cdaBeforeDividends} and {@link #cdaBeforeDividendsOn}.
     *
     * @param received the capital dividends and shares disposed of it received from the plan's corporations through the
     *     day, none of them in place of a separate dividend (s. 184(3)): those the year's end finds
     * @param later what only the year's end can find of the days through it, as the last run's return found it: the
     *     losses deemed nil by an acquisition after the day (s. 40(3.4)(a)), and the subsidiaries wound up into it (s.
     *     88(1)(e.2), s. 87(2)(z.1))
     */
    @Builder(toBuilder = true)
    record CdaQuery(
            CorporationState state,
            LocalDate day,

            @SharedMutable("transient read-once parameter record")
            List<CorporateFlow> received,

            LastRunPools.FoundLater later,
            CorporateTaxRules rules,
            LawChanges law,

            @SharedMutable("transient read-once parameter record") @Nullable
            SortedMap<LocalDate, Money> cachedRealizedByDay) {
        CdaQuery {
            requireNonNull(state);
            requireNonNull(day);
            requireNonNull(received);
            requireNonNull(later);
            requireNonNull(rules);
            requireNonNull(law);
        }
    }

    /**
     * The year's CDA immediately before {@code day}'s dividends (s. 83(2)(a)), as the corporate tax calculator works it
     * ({@link CorporateTaxRules#cdaBeforeLastDividends}) on the days its first round's run books through the day with
     * the inputs' flows ({@link #cdaDaysThrough}), replayed from the year's start. What {@link #cdaBeforeDividendsOn}
     * reads off a run copied part way.
     */
    static Money cdaBeforeDividends(CorporateYearInputs inputs, RunKey key, CdaQuery query) {
        var state = query.state();
        return cdaBeforeDividendsOn(
                throughDay(state, inputs, state.corporation().getId(), key, query.day()), query);
    }

    /** The year's CDA immediately before {@code query.day()}'s dividends off a run applied through the day. */
    static Money cdaBeforeDividendsOn(CorporateYearRun throughDay, CdaQuery query) {
        var day = query.day();
        var later = query.later();
        var life = throughDay.booked().lifeInsurance();
        var lifeOnOrBefore = life.isEmpty()
                ? life
                : life.stream().filter(p -> !p.getDate().isAfter(day)).toList();
        var woundUp = later.woundUp();
        var woundUpOnOrBefore = woundUp.isEmpty()
                ? woundUp
                : woundUp.stream().filter(w -> !w.day().isAfter(day)).toList();
        return query.rules()
                .cdaBeforeLastDividends(
                        throughDay.taxYear(),
                        query.law(),
                        query.state().balances().lastReturn(),
                        CorporateTaxRules.CdaEvents.builder()
                                .days(daysThrough(
                                        throughDay, day, query.received(), later, query.cachedRealizedByDay()))
                                .separateReceived(Collections.emptySortedMap())
                                .lifeInsurance(lifeOnOrBefore)
                                .woundUp(woundUpOnOrBefore)
                                .build());
    }

    private static CorporateYearRun throughDay(
            CorporationState state, CorporateYearInputs inputs, CorporationId id, RunKey key, LocalDate day) {
        var run = begin(state, inputs, id, key);
        run.advanceTo(day.plusDays(1));
        return run;
    }

    /**
     * The run's CDA days through the day, each day's losses deemed nil the more of what the run knows and what the last
     * run's return found ({@code later}).
     */
    private static List<CdaDay> daysThrough(
            CorporateYearRun run, LocalDate day, List<CorporateFlow> received, LastRunPools.FoundLater later) {
        return daysThrough(run, day, received, later, null);
    }

    private static List<CdaDay> daysThrough(
            CorporateYearRun run,
            LocalDate day,
            List<CorporateFlow> received,
            LastRunPools.FoundLater later,
            @Nullable SortedMap<LocalDate, Money> cachedRealizedByDay) {
        SortedMap<LocalDate, Money> baseDenied = cachedRealizedByDay != null
                ? run.superficialLossesByDayWithRealized(cachedRealizedByDay)
                : run.superficialLossesByDayForQuote();
        SortedMap<LocalDate, Money> denied;
        if (later.lossesDenied().isEmpty()) {
            denied = baseDenied;
        } else {
            var merged = new TreeMap<>(baseDenied);
            later.lossesDenied().headMap(day.plusDays(1)).forEach((d, loss) -> merged.merge(d, loss, Money::max));
            denied = merged;
        }
        return CapitalDividendAccountDays.of(run.booked().cdaDays(), received, denied, run.gainsBeforeStart())
                .daysThrough(day);
    }

    /**
     * A run as each of its rounds begins it: its held back (closing, what it owes the Crown for the year, as the key's
     * settlement has it) and what was paid and earned before the plan's start.
     */
    private static CorporateYearRun begun(CorporationState state, CorporateYearInputs inputs, RunKey key) {
        LocalDate lastRunDay = inputs.endsOn() != null
                ? inputs.endsOn().minusDays(1)
                : inputs.taxYear().end();
        LocalDate closingDay =
                inputs.closing() ? (state.closes().isAfter(lastRunDay) ? lastRunDay : state.closes()) : null;
        Money interCorporateClosingOwed = inputs.closing()
                ? key.loanClosingOwed().values().stream()
                        .map(InterCorporateLoanBook.ClosingOwed::total)
                        .collect(Money.summing())
                : Money.ZERO;
        var next = state.startRun(
                inputs,
                CorporateYearRun.Holds.builder()
                        .declared(key.declaredLimit())
                        .inTrust(state.balances().remittancesOwing())
                        .forTheCrown(
                                inputs.closing()
                                        ? key.settled()
                                                .atLeastZero()
                                                .plus(inputs.payrollTaxOwing().atLeastZero())
                                        : Money.ZERO)
                        .crownShare(inputs.closing() ? key.crownShare() : Rate.ZERO)
                        .statute(state.corporation()
                                .findProvince()
                                .map(CorporationsStatute::of)
                                .orElse(null))
                        .closingDay(closingDay)
                        .interCorporateClosingOwed(interCorporateClosingOwed)
                        .build());
        next.paidBeforeStart(inputs.paidBeforeStart());
        next.beforeStart(inputs.beforeStart());
        next.slipsBeforeStart(inputs.slipsBeforeStart(), inputs.opened().minusDays(1));
        return next;
    }

    /** The year's flows a run with the key applies, in the order it applies them. */
    static List<CorporateFlow> flows(CorporateYearInputs inputs, CorporationId id, RunKey key) {
        var planned = inputs.planned();
        var loanFlows = key.loanFlows();
        var trustPayouts = key.trustPayouts();
        var taxPayments = key.taxPayments();
        var paidUpToIt = key.paidUpToIt();
        List<CorporateFlow> flows = new ArrayList<>(
                planned.size() + loanFlows.size() + trustPayouts.size() + taxPayments.size() + paidUpToIt.size());
        flows.addAll(planned);
        flows.addAll(loanFlows);
        flows.addAll(trustPayouts);
        flows.addAll(taxPayments);
        flows.addAll(paidUpToIt);
        var endsOn = inputs.endsOn();
        if (endsOn != null) {
            flows = endedBy(flows, inputs.opened(), endsOn);
        }
        flows.sort(CorporateFlow.onTheDay(id));
        return flows;
    }

    /** The key its settled run ran with: the tax payments its return requires among them. */
    RunKey settledKey() {
        return latest.key();
    }

    CorporateYearInputs inputs() {
        return inputs;
    }

    TablesUsed checked() {
        return checked;
    }

    CorporateYearRun run() {
        return latest.run();
    }

    CorporateBalances balances() {
        return state.balances();
    }

    /**
     * The tax request's opening: its last return's, none in its first taxation year. A year ending in the same
     * calendar year its last year ended in (valued on December 31 inside it, or a second taxation year ending in the
     * calendar year on a wind-up) says what its last return can't: its taxation years that ended in the calendar year
     * before, which the business limit's reductions and its group's balance-due day read
     * ({@code opening.precedingCalendarYear}; s. 125(5.1)(a)(iii), (b) E), from the year it closed last (or from the
     * plan's opening in its first plan year). Every other year strips {@code precedingCalendarYear} so a plan opening's
     * is never carried into a year whose last year ended in the preceding calendar year.
     */
    @Nullable
    Opening taxRequestOpening() {
        var opening = balances().taxRequestOpening();
        if (opening == null) {
            return null;
        }
        if (isLaterInCalendarYear()) {
            return findYearBeforeLaterInCalendarYear()
                    .map(closed -> opening.withPrecedingCalendarYear(closed.precedingCalendarYear()))
                    .orElse(opening);
        }
        return opening.findPrecedingCalendarYear().isPresent() ? opening.withPrecedingCalendarYear(null) : opening;
    }

    /**
     * Its taxation years that ended in the calendar year before the one this later-in-calendar-year taxation year ends
     * in; none for a year that isn't such a one, or in its first taxation year.
     */
    Optional<Opening.PrecedingCalendarYear> findPrecedingCalendarYear() {
        if (!balances().precedingYear() || !isLaterInCalendarYear()) {
            return Optional.empty();
        }
        return findYearBeforeLaterInCalendarYear()
                .map(CorporationState.ClosedYear::precedingCalendarYear)
                .or(() -> balances().lastReturn().findPrecedingCalendarYear());
    }

    /**
     * Its business limit for its first taxation year ending in the calendar year, for a later taxation year ending in
     * the same calendar year (valued on December 31 or wound up after its regular year end; s. 125(5)(a): "the lesser
     * of" that year's limit under s. 125(3) and this one's): what the agreement of the year it closed last allocated it
     * (Schedule 23, column 6, the return as it stands), or in the plan's first year its {@code openingBusinessLimitShare}
     * of the federal business limit, where it was associated in that year with a corporation it is associated with in
     * this one. None otherwise.
     */
    Optional<Money> findFirstYearBusinessLimit(
            Associations associations,
            Predicate<CorporationId> hasYearEndingIn,
            Function<Year, Money> federalBusinessLimit) {
        if (!balances().precedingYear() || !isLaterInCalendarYear()) {
            return Optional.empty();
        }
        var id = corporation.getId();
        var closed = findYearBeforeLaterInCalendarYear();
        if (closed.isPresent()) {
            var then = associations.associatesOf(id, closed.get().taxYear());
            boolean shared = associations.associatesOf(id, inputs.filedTaxYear()).stream()
                    .filter(hasYearEndingIn)
                    .anyMatch(then::contains);
            if (!shared) {
                return Optional.empty();
            }
            var columns = closed.get()
                    .assessed()
                    .smallBusinessDeduction()
                    .businessLimit()
                    .schedule23();
            return columns == null ? Optional.empty() : Optional.of(columns.allocated());
        }
        if (!balances().opening().isAssociated()) {
            return Optional.empty();
        }
        var share = corporation.getOpening().findBusinessLimitShare();
        if (share.isEmpty()) {
            return Optional.empty();
        }
        Year calendarYear = Year.from(inputs.filedTaxYear().end());
        var earlierYear = corporation.taxYearEndingIn(calendarYear);
        var then = associations.associatesOf(id, earlierYear);
        boolean shared = associations.associatesOf(id, inputs.filedTaxYear()).stream()
                .filter(hasYearEndingIn)
                .anyMatch(then::contains);
        if (!shared) {
            return Optional.empty();
        }
        return Optional.of(federalBusinessLimit
                .apply(calendarYear)
                .times(share.get())
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP));
    }

    /** Whether this year starts after January 1 of the calendar year it ends in (its last year ended in that year). */
    boolean isLaterInCalendarYear() {
        var filed = inputs.filedTaxYear();
        return filed.start().getYear() == filed.end().getYear() && filed.start().getDayOfYear() > 1;
    }

    /**
     * For a later taxation year ending in the same calendar year as the last ({@link #isLaterInCalendarYear}): the year
     * it closed last, if the plan closed it. None for the plan's first taxation year (whose last return was the plan's
     * opening).
     */
    private Optional<CorporationState.ClosedYear> findYearBeforeLaterInCalendarYear() {
        if (!isLaterInCalendarYear()) {
            return Optional.empty();
        }
        var start = inputs.taxYear().start();
        var closed = state.lastClosed();
        if (closed == null) {
            return Optional.empty();
        }
        if (!closed.taxYear().end().plusDays(1).equals(start)) {
            throw new IllegalStateException(corporation.getId() + "'s year ending "
                    + inputs.filedTaxYear().end() + " starts " + start + ", not the day after the year it closed last ("
                    + closed.taxYear() + ")");
        }
        return Optional.of(closed);
    }

    @Nullable
    Money safeIncomeOnHand() {
        return state.safeIncomeOnHand();
    }

    List<CorporateFlow> booked() {
        return run().booked().flows();
    }

    Dividends dividendsPaid() {
        return run().booked().paid();
    }

    /**
     * Its dividends paid as designated: the eligible all it designated (Schedule 55 line 150), the parts it elects under
     * s. 185.1(2) and pays as non-eligible among them.
     */
    Dividends dividendsDesignated() {
        var paid = dividendsPaid();
        Money elected = eligibleElected();
        return paid.toBuilder()
                .eligible(paid.eligible().plus(elected))
                .nonEligible(paid.nonEligible().minus(elected))
                .build();
    }

    /** Closing, all it designated but what it pays up, which the calculator's wind-up works out. */
    Dividends dividendsDeclared() {
        var up = latest.paidUp();
        var designated = dividendsDesignated();
        return Dividends.builder()
                .capital(designated.capital().minus(up.capital()))
                .eligible(designated.eligible().minus(up.eligible()))
                .nonEligible(designated.nonEligible().minus(up.nonEligible()))
                .build();
    }

    /** What it elects under s. 185.1(2) of the eligible dividends it designated (Schedule 55 line 180). */
    Money eligibleElected() {
        return booked().stream()
                .filter(f -> f instanceof CorporateFlow.Dividend d
                        && d.elected()
                        && d.corporationId().equals(corporation.getId()))
                .map(CorporateFlow::amount)
                .collect(Money.summing());
    }

    /**
     * Its election under s. 185.1(2) by original dividend: each day's eligible dividends it designated but what it pays
     * up (the wind-up's, designated within the GRIP, are no original dividend of it), and the parts it elects of them,
     * paid as non-eligible (s. 185.1(2)(a)).
     */
    List<ExcessiveDesignationClaim> excessiveDesignationClaims() {
        var designated = new TreeMap<LocalDate, Money>();
        var claimed = new TreeMap<LocalDate, Money>();
        for (var flow : bookedButPaidUp()) {
            if (flow instanceof CorporateFlow.Dividend d && d.corporationId().equals(corporation.getId())) {
                if (d.elected()) {
                    designated.merge(d.date(), d.amount(), Money::plus);
                    claimed.merge(d.date(), d.amount(), Money::plus);
                } else if (d.type() == DividendType.ELIGIBLE) {
                    designated.merge(d.date(), d.amount(), Money::plus);
                }
            }
        }
        var claims = new ArrayList<ExcessiveDesignationClaim>();
        designated.forEach((day, dividend) -> claims.add(ExcessiveDesignationClaim.builder()
                .date(day)
                .eligibleDividend(dividend)
                .claimed(claimed.getOrDefault(day, Money.ZERO))
                .build()));
        return claims;
    }

    /**
     * Closing, what it has to pay up before its last year's tax (paid by its instalments and settled at the close), and
     * its shares' paid-up capital, returned first (s. 84(2)); else none.
     */
    @Nullable
    WindUpYear windUp() {
        if (!inputs.closing()) {
            return null;
        }
        return WindUpYear.builder()
                .cash(latest.payable().plus(latest.key().settled()))
                .taxPaid(latest.key().instalments())
                .shareClasses(holders.shareClasses())
                .shareholders(shareholders())
                .otherShareholders(holders.otherShareholders())
                .distributedOnWindingUp(corporation.isDistributedOnWindingUp())
                .sharesDistributed(holders.sharesDistributed())
                .lifeInsurancePolicies(state.closingPolicies())
                .build();
    }

    /**
     * Its holders as its wind-up takes them, with the dividends they received on its shares, each with its day's facts
     * for s. 112(3.01): the plan's earlier years' and the latest run's before it paid up.
     */
    private List<WindUpYear.Shareholder> shareholders() {
        var paidUp = Collections.newSetFromMap(new IdentityHashMap<CorporateFlow, Boolean>());
        paidUp.addAll(latest.paidUpFlows());
        var booked = run().booked();
        return holders.shareholders(
                holder -> joined(state.dividendsOnShares(holder), received(booked, holder, paidUp)), holder -> {
                    var byClass = new HashMap<>(state.dividendsOnClasses(holder));
                    booked.dividendsTo(holder).stream()
                            .filter(d -> !paidUp.contains(d))
                            .forEach(d -> d.findShareClassId()
                                    .ifPresent(k -> byClass.merge(
                                            k,
                                            List.of(holders.facts().dividend(holder, d.date(), d.amount())),
                                            OpenCorporateYear::joined)));
                    return byClass;
                });
    }

    /** The year's dividends to the holder but those it paid up, each with its day's facts. */
    private List<DividendOnShares> received(
            CorporateBookedFlows booked, CorporationId holder, Set<CorporateFlow> paidUp) {
        return booked.dividendsTo(holder).stream()
                .filter(d -> !paidUp.contains(d))
                .map(d -> holders.facts().dividend(holder, d.date(), d.amount()))
                .toList();
    }

    private static List<DividendOnShares> joined(List<DividendOnShares> a, List<DividendOnShares> b) {
        if (b.isEmpty()) {
            return a;
        }
        var all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }

    /**
     * What each person received on its shares in the plan's years before its winding-up, the run's among them, by the
     * class they hold at the closing (s. 112(3)(a)).
     */
    private CorporateHolders.PlanDividends personsReceived(CorporateBookedFlows booked, LocalDate closing) {
        var tracked = state.personsDividends();
        var received = tracked.through(inputs.taxYear(), booked, retypedParts);
        return tracked.onClasses(received, holders.classesHeld(), holders.freeze(), closing);
    }

    /**
     * Its holders as a round's answers give them (CorporationState.holdersReceiving); returns how far their costs moved
     * from those the latest request was made with.
     */
    Money receive(CorporateHolders next) {
        if (next.equals(holders)) {
            return Money.ZERO;
        }
        Money moved = Money.ZERO;
        for (var holder : next.holders()) {
            moved = moved.max(next.costBases()
                    .getOrDefault(holder, Money.ZERO)
                    .minus(holders.costBases().getOrDefault(holder, Money.ZERO))
                    .abs());
        }
        holders = next;
        return moved.isZero() ? Money.CENT : moved;
    }

    /**
     * Closing, whether at least {@code substantiallyAll} (90%, Income Tax Regulations s. 5301(6)) of its winding-up
     * payout goes to {@code holder}.
     */
    boolean distributedSubstantiallyAllTo(CorporationId holder, Ratio substantiallyAll) {
        var windUp = latest.key().windUp();
        return windUp != null && windUp.partRatioOf(holder).compareTo(substantiallyAll) >= 0;
    }

    /**
     * Closing, what it pays up to the holder on its winding-up, its dividends as {@link #designated} takes them: the
     * holder's part of the calculator's payout, which the year as filed gives among the holder's dividends received.
     */
    Dividends paidUpTo(CorporationId holder) {
        return designated(paidUpDividendsTo(holder));
    }

    /** Closing, the day it pays up to the holder; none, it pays up nothing to it. */
    Optional<LocalDate> paidUpDayTo(CorporationId holder) {
        return paidUpDividendsTo(holder).stream()
                .map(CorporateFlow.Dividend::date)
                .max(LocalDate::compareTo);
    }

    private List<CorporateFlow.Dividend> paidUpDividendsTo(CorporationId holder) {
        return latest.paidUpFlows().stream()
                .filter(f -> f.findRecipient().filter(holder::equals).isPresent())
                .filter(CorporateFlow.Dividend.class::isInstance)
                .map(CorporateFlow.Dividend.class::cast)
                .toList();
    }

    /** As {@link #booked()}, but for what it pays up. */
    List<CorporateFlow> bookedButPaidUp() {
        var paidUp = Collections.newSetFromMap(new IdentityHashMap<CorporateFlow, Boolean>());
        paidUp.addAll(latest.paidUpFlows());
        return booked().stream().filter(f -> !paidUp.contains(f)).toList();
    }

    /**
     * Its dividends paid to a corporate holder as designated, the parts it elects under s. 185.1(2) eligible among them:
     * the holder's return takes its pro rata portion of the separate dividend (s. 185.1(2)(c)) from this one's.
     */
    Dividends dividendsDesignatedTo(CorporationId holder) {
        var paid = run().booked().paidTo(holder);
        Money elected = booked().stream()
                .filter(f -> f instanceof CorporateFlow.Dividend d
                        && d.elected()
                        && d.corporationId().equals(corporation.getId())
                        && d.findRecipient().filter(holder::equals).isPresent())
                .map(CorporateFlow::amount)
                .collect(Money.summing());
        return paid.toBuilder()
                .eligible(paid.eligible().plus(elected))
                .nonEligible(paid.nonEligible().minus(elected))
                .build();
    }

    /**
     * Those of its dividends as designated, as {@link #dividendsDesignatedTo} takes them: the parts it elects under s.
     * 185.1(2) eligible.
     */
    static Dividends designated(List<CorporateFlow.Dividend> dividends) {
        Money capital = Money.ZERO;
        Money eligible = Money.ZERO;
        Money nonEligible = Money.ZERO;
        for (var d : dividends) {
            switch (d.character()) {
                case CAPITAL_DIVIDEND -> capital = capital.plus(d.amount());
                case ELIGIBLE_DIVIDEND -> eligible = eligible.plus(d.amount());
                case NON_ELIGIBLE_DIVIDEND -> nonEligible = nonEligible.plus(d.amount());
                default -> {}
            }
            if (d.elected()) {
                eligible = eligible.plus(d.amount());
                nonEligible = nonEligible.minus(d.amount());
            }
        }
        return Dividends.builder()
                .capital(capital)
                .eligible(eligible)
                .nonEligible(nonEligible)
                .build();
    }

    /**
     * As {@link #dividendsDesignatedTo}, but for what it pays up on its winding-up, which the calculator gives the
     * holder from its own payout.
     */
    Dividends dividendsDesignatedButPaidUpTo(CorporationId holder) {
        var all = dividendsDesignatedTo(holder);
        var up = paidUpTo(holder);
        return all.toBuilder()
                .capital(all.capital().minus(up.capital()))
                .eligible(all.eligible().minus(up.eligible()))
                .nonEligible(all.nonEligible().minus(up.nonEligible()))
                .build();
    }

    /** As {@link #paidTo}, but for what it pays up. */
    List<CorporateFlow> paidButPaidUpTo(CorporationId holder) {
        var paidUp = Collections.newSetFromMap(new IdentityHashMap<CorporateFlow, Boolean>());
        paidUp.addAll(latest.paidUpFlows());
        return paidTo(holder).stream().filter(f -> !paidUp.contains(f)).toList();
    }

    /** The holder receives these (paidUpToIt), never what was declared and not paid. */
    List<CorporateFlow> paidTo(CorporationId holder) {
        return booked().stream()
                .filter(f -> corporation.getId().equals(f.corporationId()))
                .filter(f -> f.findRecipient().filter(holder::equals).isPresent())
                .toList();
    }

    Money unpaidDividends() {
        return run().unpaidDividends();
    }

    Money shortfall() {
        return run().shortfall();
    }

    /** By the earlier estates whose shares it redeemed, what it couldn't pay of the price (part of its shortfall). */
    Map<PersonId, Money> estateRedemptionsShort() {
        return run().estateRedemptionsShort();
    }

    TaxableAmounts taxable() {
        return run().taxable();
    }

    /**
     * The tax payments the run pays against a round's return: what it requires, until the rounds' returns come back to
     * payments an earlier round's required; from then on, no instalment less than the most any return since required
     * on its day. A year's own dividend refund lowers its instalments (s. 157(3)(b), (3.1)(b)) and moves with what they
     * leave the corporation to pay, so its rounds can turn between figures a cent's rounding apart; an instalment that
     * then only rises ends them. Paying at least what the return requires is lawful, less draws instalment interest (s.
     * 161(2)): the owner's choice (2026-11-30). Only a return the rounds came back to sets it off, so what's paid past
     * the return is the turn's few cents, never what an earlier round's return asked on its way to the year's figure.
     */
    private List<CorporateFlow> paying(List<CorporateFlow> returns) {
        if (required == null) {
            int back = -1;
            for (int i = returned.size() - 2; i >= 0 && back < 0; i--) {
                if (RunKey.change(returns, returned.get(i)).isZero()) {
                    back = i;
                }
            }
            if (back < 0) {
                returned.add(returns);
                return returns;
            }
            var payments = returns;
            for (var since : returned.subList(back, returned.size())) {
                payments = atLeast(payments, since);
            }
            returned.clear();
            required = payments;
            return payments;
        }
        required = atLeast(returns, required);
        return required;
    }

    /**
     * The tax payments a return requires, no instalment less than {@code before} paid on the same day (one on a day it
     * didn't, a schedule changed with the frequency or none required, as it is).
     */
    private static List<CorporateFlow> atLeast(List<CorporateFlow> now, List<CorporateFlow> before) {
        var earlier = new HashMap<LocalDate, CorporateFlow.TaxInstalment>();
        before.forEach(f -> {
            if (f instanceof CorporateFlow.TaxInstalment i && !i.lastYear()) {
                earlier.put(i.date(), i);
            }
        });
        var payments = new ArrayList<CorporateFlow>();
        for (var flow : now) {
            if (flow instanceof CorporateFlow.TaxInstalment i && !i.lastYear()) {
                var was = earlier.remove(i.date());
                payments.add(
                        was != null && was.amount().isGreaterThan(i.amount())
                                ? i.toBuilder().amount(was.amount()).build()
                                : i);
            } else {
                payments.add(flow);
            }
        }
        return payments;
    }

    /**
     * What the run's instalments paid past those the year's return requires ({@link #atLeast}): a payment on account of
     * the year's tax, so it comes off the balance (s. 157(1)(b)), next year's to pay; negative never.
     */
    Money instalmentsOverpaid(CorporateTax tax) {
        return thisYearsInstalments(latest.key().taxPayments())
                .minus(thisYearsInstalments(CorporateTaxPayments.of(tax, corporation.getId(), balances(), inputs)));
    }

    private static List<CorporateFlow> withoutPartIII(List<CorporateFlow> flows) {
        for (var flow : flows) {
            if (flow instanceof CorporateFlow.PartIIITax) {
                return flows.stream()
                        .filter(f -> !(f instanceof CorporateFlow.PartIIITax))
                        .toList();
            }
        }
        return flows;
    }

    /** This year's instalments among tax payments, last year's balance and instalments left out. */
    private static Money thisYearsInstalments(List<CorporateFlow> payments) {
        Money sum = Money.ZERO;
        for (var flow : payments) {
            if (flow instanceof CorporateFlow.TaxInstalment i && !i.lastYear()) {
                sum = sum.plus(i.amount());
            }
        }
        return sum;
    }

    /**
     * What of its drawn capital dividends its latest run paid taxable instead, by day and holder (the taxpayers', a
     * dependant's): what its rounds moved.
     */
    List<Retyped> retyped() {
        return retypedParts;
    }

    /**
     * Where the round's return finds the household's capital dividends of a day past the CDA immediately before them
     * (s. 83(2)(a)), moves that much of them to taxable, the year to run again: a capital dividend past the account
     * would bear Part III tax (s. 184(2)), and its type moves none of its cash. The excess is the drawn ones' first, as
     * far as they're drawn: the household's, a plan corporation's or a trust's part of a class's (declared ones stay).
     * Eligible as far as the GRIP at the year end (Schedule 55's, which s. 89(1) "excessive eligible dividend
     * designation" tests the year's eligible dividends against) has room past those within it, at the cent (none where
     * (c) makes the year's designations excessive whole), where the corporation's funding draws on the GRIP
     * ({@code eligiblePools}); the rest non-eligible. Where a round's return still finds an excessive designation (the
     * GRIP moved with the round), what was retyped eligible is paid non-eligible instead, the latest days first, as far
     * as it reaches. While the run's key stands a day's capital only moves to taxable and its eligible part only to
     * non-eligible, at least a cent each time; where the key moves the retype starts again from none (settle), but for
     * the move its own run makes (a closing's tax settled at the close, less the Part III tax it took away), the keys
     * ending as the instalments only rise: so the rounds end. Only a return of a run with the tax payments and pay-ups
     * it requires reads the year's account: one of another round's (the first round's estimated instalments) sold a
     * different amount to pay them, so its gains, and its excess, aren't the year's. Returns what it moved.
     */
    private Money retype(CorporateTax tax, boolean eligiblePools) {
        Money undone = undoEligible(tax.excessEligibleDividends());
        // Those elected separate taxable dividends (s. 184(3)) aren't past it.
        var past = CapitalDividendAccountDays.past(tax.excessCapitalDividendsByDay().stream()
                .filter(e -> !e.separateDividend())
                .toList());
        if (past.isEmpty()) {
            return undone;
        }
        var flows = retyped(flows(inputs, corporation.getId(), latest.key()), retyped, new ArrayList<>());
        // The pool at the year end past the year's eligible dividends within it, at the cent: in whole dollars, so
        // dividends within it round within it. Where (c) makes the year's designations excessive whole, any more would
        // be too.
        Money gripRoom = eligiblePools && !tax.artificialEligibleDesignation()
                ? tax.schedule55()
                        .grip()
                        .minus(tax.eligibleDividendsWithinGrip())
                        .atLeastZero()
                : Money.ZERO;
        Money moved = Money.ZERO;
        for (var day : new TreeMap<>(past).entrySet()) {
            Money drawn = flows.stream()
                    .filter(f -> f.date().equals(day.getKey()) && drawnCapital(f))
                    .map(CorporateFlow::amount)
                    .collect(Money.summing());
            Money move = day.getValue().min(drawn);
            if (!move.isPositive()) {
                continue;
            }
            Money eligible = move.min(gripRoom);
            gripRoom = gripRoom.minus(eligible);
            retyped.merge(
                    day.getKey(),
                    Dividends.NONE.toBuilder()
                            .eligible(eligible)
                            .nonEligible(move.minus(eligible))
                            .build(),
                    Dividends::plus);
            moved = moved.plus(move);
        }
        return moved.plus(undone);
    }

    /**
     * Pays non-eligible as much as {@code excess} of what was retyped eligible, the latest days first; returns how much.
     */
    private Money undoEligible(Money excess) {
        Money left = excess;
        for (var day : new ArrayList<>(retyped.descendingMap().keySet())) {
            if (!left.isPositive()) {
                break;
            }
            var types = getRequired(retyped, day);
            Money undo = left.min(types.eligible());
            if (undo.isPositive()) {
                retyped.put(
                        day,
                        types.toBuilder()
                                .eligible(types.eligible().minus(undo))
                                .nonEligible(types.nonEligible().plus(undo))
                                .build());
                left = left.minus(undo);
            }
        }
        return excess.minus(left);
    }

    /**
     * What of the year's solvency gap its declared dividends bear: a dividend is tested when it's declared and paid
     * (the corporations statute's solvency test), when a dividend declared later isn't yet a liability, so the gap comes off the year's dividends
     * from the latest back, the household's draws among them (cut in turn by its own rounds, the draw limits).
     */
    private Money offDeclared(Money gap) {
        var dividends = run().booked().flows().stream()
                .filter(f -> f instanceof CorporateFlow.Dividend d
                        && d.corporationId().equals(corporation.getId())
                        && (d.origin() == FlowOrigin.STRATEGY || d.incomeId() != null || d.recipientId() != null))
                .map(CorporateFlow.Dividend.class::cast)
                .toList();
        Money left = gap;
        Money declared = Money.ZERO;
        for (var d : dividends.reversed()) {
            if (!left.isPositive()) {
                break;
            }
            Money taken = left.min(d.amount());
            if (d.origin() != FlowOrigin.STRATEGY) {
                declared = declared.plus(taken);
            }
            left = left.minus(taken);
        }
        return declared.plus(left.atLeastZero());
    }

    /**
     * One of the household's capital dividends drawn on the corporation: the taxpayers' and the other holders' parts of
     * a class's, a plan corporation's and a trust's among them (each one's return reads what it received as this one
     * booked it).
     */
    private boolean drawnCapital(CorporateFlow flow) {
        return flow instanceof CorporateFlow.Dividend d
                && d.corporationId().equals(corporation.getId())
                && d.type() == DividendType.CAPITAL
                && d.origin() == FlowOrigin.STRATEGY;
    }

    /**
     * The flows with each day's retyped part of its drawn capital dividends paid taxable instead, shared among the day's
     * drawn capital dividends by their amounts, each one's eligible share of the day's by what it moved; what moved of
     * each holder's (the taxpayers', a dependant's, a plan corporation's, a trust's) added to {@code parts}.
     */
    private List<CorporateFlow> retyped(
            List<CorporateFlow> flows, SortedMap<LocalDate, Dividends> byDay, List<Retyped> parts) {
        if (byDay.isEmpty()) {
            return flows;
        }
        var drawn = new TreeMap<LocalDate, List<CorporateFlow.Dividend>>();
        for (var flow : flows) {
            if (byDay.containsKey(flow.date()) && drawnCapital(flow)) {
                drawn.computeIfAbsent(flow.date(), _ -> new ArrayList<>()).add((CorporateFlow.Dividend) flow);
            }
        }
        var replaced = new IdentityHashMap<CorporateFlow, List<CorporateFlow>>();
        drawn.forEach((day, dividends) -> {
            var types = getRequired(byDay, day);
            var weights = new LinkedHashMap<CorporateFlow.Dividend, WorkingMoney>();
            dividends.forEach(d -> weights.put(d, d.amount().toWorking()));
            // A retype kept from an earlier run (settle) moves no more than this run drew that day: a draw cut since
            // (the solvency limit) leaves less to retype, the eligible part first within it.
            Money drawnTotal =
                    Money.sum(dividends.stream().map(CorporateFlow::amount).toList());
            Money total = types.total().min(drawnTotal);
            var moved = total.sharedAtTheCentByFigures(weights);
            var movedWeights = new LinkedHashMap<CorporateFlow.Dividend, WorkingMoney>();
            moved.forEach((d, out) -> movedWeights.put(d, out.toWorking()));
            var eligible = types.eligible().min(total).sharedAtTheCentByFigures(movedWeights);
            var byHolder = new LinkedHashMap<Optional<PartyId>, Dividends>();
            dividends.forEach(d -> {
                Money out = getRequired(moved, d);
                Money asEligible = getRequired(eligible, d);
                var asTaxable = Dividends.NONE.toBuilder()
                        .eligible(asEligible)
                        .nonEligible(out.minus(asEligible))
                        .build();
                byHolder.merge(
                        Optional.ofNullable(d.holderId()).or(() -> Optional.ofNullable(d.recipientId())),
                        asTaxable,
                        Dividends::plus);
                var split = new ArrayList<CorporateFlow>();
                for (var part : List.of(
                        Map.entry(DividendType.CAPITAL, d.amount().minus(out)),
                        Map.entry(DividendType.ELIGIBLE, asTaxable.eligible()),
                        Map.entry(DividendType.NON_ELIGIBLE, asTaxable.nonEligible()))) {
                    if (part.getValue().isPositive()) {
                        split.add(d.toBuilder()
                                .type(part.getKey())
                                .amount(part.getValue())
                                .build());
                    }
                }
                replaced.put(d, split);
            });
            byHolder.forEach((holder, asTaxable) -> {
                if (asTaxable.total().isPositive()) {
                    parts.add(Retyped.builder()
                            .date(day)
                            .holderId(holder.orElse(null))
                            .moved(asTaxable)
                            .build());
                }
            });
        });
        var result = new ArrayList<CorporateFlow>();
        for (var flow : flows) {
            var split = replaced.get(flow);
            if (split == null) {
                result.add(flow);
            } else {
                result.addAll(split);
            }
        }
        result.sort(CorporateFlow.onTheDay(corporation.getId()));
        return result;
    }

    /**
     * When what the year's run depends on (its tax payments, what closing subsidiaries paid up to it, and closing, its
     * own last tax and what the calculator's wind-up pays up of each kind) is what the latest run used, the round
     * agrees, and the household's capital dividends its return finds past the CDA are retyped ({@link #retype});
     * otherwise the year is run again, as it is after a retype. Returns the largest change from the latest run
     * (negligible: it agreed).
     */
    Money settle(CorporateTax tax, List<CorporateFlow> paidUpToIt, boolean eligiblePools) {
        var returns = CorporateTaxPayments.of(tax, corporation.getId(), balances(), inputs);
        var payments = paying(returns);
        var key = RunKey.builder()
                .taxPayments(payments)
                .paidUpToIt(paidUpToIt)
                .loanFlows(latest.key().loanFlows())
                .trustPayouts(latest.key().trustPayouts())
                .loanClosingOwed(latest.key().loanClosingOwed())
                .declaredLimit(latest.key().declaredLimit())
                // Closing, what its instalments paid past the return's comes off the balance settled at the close.
                .settled(
                        inputs.closing()
                                ? CorporateTaxPayments.settledAtClose(tax, inputs)
                                        .minus(thisYearsInstalments(payments).minus(thisYearsInstalments(returns)))
                                : Money.ZERO)
                .instalments(inputs.closing() ? CorporateTaxPayments.instalments(tax, inputs) : Money.ZERO)
                .windUp(inputs.closing() ? tax.getWindUp() : null)
                .crownShare(crownShare(tax))
                .build();
        Money changed = key.changeFrom(latest.key());
        boolean nonPartIIISame = RunKey.change(
                                withoutPartIII(payments),
                                withoutPartIII(latest.key().taxPayments()))
                        .isZero()
                && RunKey.change(paidUpToIt, latest.key().paidUpToIt()).isZero();
        boolean retypesOwn = ranForRetype && nonPartIIISame;
        boolean retyping = false;
        if (changed.isZero() || (nonPartIIISame && tax.partIIITax().isPositive())) {
            Money retypedMove = retype(tax, eligiblePools);
            if (!retypedMove.isZero()) {
                changed = changed.max(retypedMove);
                retyping = true;
                // Don't pay Part III tax in the retype run that the retype just removed; if any remains, the next
                // round's return emits it.
                key = key.toBuilder().taxPayments(withoutPartIII(payments)).build();
            } else if (!changed.isZero() && !retypesOwn) {
                retyped.clear();
            }
        } else if (!retypesOwn) {
            // A round on other payments sold another amount: what its return found past the account isn't the year's.
            // A move its own run makes after its days is kept with it, the account it read the same: a closing's tax
            // settled at the close moves with the Part III tax a retype takes away (s. 184(2)), so starting again from
            // none would bring that tax back, and the retype with it, for good.
            retyped.clear();
        }
        if (!changed.isZero()) {
            latest = runYear(key);
            ranForRetype = retyping;
        }
        // A corporation can't pay a dividend when it then couldn't pay its liabilities as they come due, or its assets
        // would be worth less than its liabilities (its corporations statute's solvency test): what its declared
        // dividends paid beyond that comes off them, and the year runs again. Within a year's rounds the limit only
        // falls: room a later round found, given back, moves the year's tax and cash and can take the room away again,
        // so the rounds could turn between two limits for good. Holding the dividends to what an earlier round found
        // solvent pays less than the plan declared, which is lawful (the instalments' convention, 2026-11-30).
        Money gap = offDeclared(solvencyGap(tax));
        Money declared = run().declaredPaid();
        if (gap.isPositive() && declared.isPositive()) {
            // Below what it paid, so below any limit before: each such round lowers it by a cent at least.
            Money limit = declared.minus(gap).atLeastZero();
            var before = key.declaredLimit();
            changed = changed.max(before == null ? gap : before.minus(limit));
            key = key.toBuilder().declaredLimit(limit).build();
            latest = runYear(key);
        }
        return changed;
    }

    /**
     * Replaces this year's reconciled inter-corporate loan flows or closing payoffs; returns how far they moved and
     * re-runs the year when non-zero.
     */
    Money receiveLoanFlows(
            List<CorporateFlow> loanFlows,
            Map<InterCorporateLoanId, InterCorporateLoanBook.ClosingOwed> loanClosingOwed) {
        Money changed = loanFlowsChange(latest.key().loanFlows(), loanFlows)
                .max(closingOwedChange(latest.key().loanClosingOwed(), loanClosingOwed));
        if (changed.isZero()) {
            return Money.ZERO;
        }
        retyped.clear();
        latest = runYear(latest.key().toBuilder()
                .loanFlows(loanFlows)
                .loanClosingOwed(loanClosingOwed)
                .build());
        return changed;
    }

    /**
     * Replaces what the plan's trusts pay it this year (CorporateFlow.FromTrust, in their order), as the round's payers'
     * runs paid the trusts; returns how far they moved and runs the year again when they did.
     */
    Money receiveTrustPayouts(List<CorporateFlow> payouts) {
        Money changed = RunKey.change(latest.key().trustPayouts(), payouts);
        if (changed.isZero()) {
            return Money.ZERO;
        }
        retyped.clear();
        latest = runYear(latest.key().toBuilder().trustPayouts(payouts).build());
        return changed;
    }

    /**
     * Closing, its year's tax for each dollar of its taxable income, at most a half (a round's step on it kept from
     * overshooting far); else none.
     */
    private Rate crownShare(CorporateTax tax) {
        if (!inputs.closing()
                || !tax.taxableIncome().isPositive()
                || !tax.netTax().isPositive()) {
            return Rate.ZERO;
        }
        return tax.netTax().shareOf(tax.taxableIncome()).min(Rate.of("0.5"));
    }

    Optional<BalanceSheet> findBalanceSheet() {
        return Optional.ofNullable(balanceSheet);
    }

    /**
     * As its close will carry it ({@link CorporateBalances#balanceSheet()}), what it owes moved by the losses the year
     * carries back ({@code carryBackOwing}: their refund off, a connected payer's moving its Part IV). Returns how far
     * its taxable capital moved from the latest round's.
     */
    Money settleBalanceSheet(CorporateTax tax, Money carryBackOwing) {
        var done = run();
        var booked = done.booked();
        var interCorporate = state.loanBook().balanceSheetValuesAt(corporation.getId(), taxYearEnd());
        Money loans = state.loansAtYearEnd(booked);
        Money assets = done.cashLedgers().stream()
                .map(AccountLedger::balance)
                .collect(Money.summing())
                .plus(done.investmentLedgers().stream()
                        .map(l -> l.portfolio().value())
                        .collect(Money.summing()))
                .plus(state.owedAtYearEnd(booked))
                .plus(interCorporate.receivableTotal())
                .minus(tax.netTax()
                        .minus(CorporateTaxPayments.instalments(tax, inputs))
                        .minus(CorporateTaxPayments.settledAtClose(tax, inputs))
                        .plus(carryBackOwing))
                .minus(inputs.remittancesOwing())
                .minus(inputs.payrollTaxOwing())
                .minus(booked.salariesOwing());
        LocalDate endDay = taxYearEnd();
        var propertySummary = state.realPropertySummaryOn(endDay);
        var sheet = balances()
                .withStatedCapitalRemoved(balances().statedCapitalRemoved().plus(booked.statedCapitalRemoved()))
                .withDebtRepaid(state.netDebtRepaidOn(endDay, done, balances(), booked))
                .withCapitalIssued(balances().capitalIssued().plus(booked.capitalIssued()))
                .balanceSheet(
                        assets.minus(loans).minus(interCorporate.payableTotal()),
                        loans,
                        AllowanceAssets.of(done.investmentLedgers()),
                        interCorporate,
                        propertySummary.carryingValue());
        Money moved = taxableCapital(sheet)
                .minus(taxableCapital(
                        findBalanceSheet().orElseGet(() -> balances().balanceSheet())))
                .abs();
        balanceSheet = sheet;
        return moved;
    }

    private static Money taxableCapital(BalanceSheet sheet) {
        return T2Schedule33.of(sheet).taxableCapitalEmployedInCanada();
    }

    /**
     * Negative: the room it has. What it couldn't pay during the year (cash-flow solvency test), or at the year end,
     * what it owes (the year's tax still owing against this round's tax, its remittances and payroll tax, its
     * shareholder loans) and — where its {@link CorporationsStatute} includes it — its stated capital beyond its cash,
     * investments and what people owe it (balance-sheet solvency test); closing, before what it pays up, which is
     * what's left once its dividends are paid (its stated capital returned in it). The Part III.1 and Part III tax on
     * the dividends past its pools aren't among its liabilities: the plan elects them away (ITA ss. 185.1(2), 184(3)),
     * or the rework takes them back (a capital dividend past the CDA only as first filed), all but an artificial
     * designation's, which no election takes (s. 185.1(2)'s opening words).
     */
    private Money solvencyGap(CorporateTax tax) {
        var done = run();
        var booked = done.booked();
        var interCorporate = state.loanBook().balanceSheetValuesAt(corporation.getId(), taxYearEnd());
        Money solvencyInterCorporatePayable = state.loanBook().solvencyPayableAt(corporation.getId(), taxYearEnd());
        Money electedAway =
                (tax.artificialEligibleDesignation() ? Money.ZERO : tax.partIII1Tax()).plus(tax.partIIITax());
        Money liabilities = tax.netTax()
                .minus(electedAway)
                .minus(CorporateTaxPayments.instalments(tax, inputs))
                .minus(CorporateTaxPayments.settledAtClose(tax, inputs))
                .plus(inputs.remittancesOwing())
                .plus(inputs.payrollTaxOwing())
                .plus(state.loansAtYearEnd(booked))
                .plus(solvencyInterCorporatePayable)
                .plus(state.staticBankDebtOn(taxYearEnd()))
                .plus(done.debtBook().totalBalance())
                .plus(booked.salariesOwing());
        Money statedCapital = state.remainingStatedCapital(booked);
        Money owing = corporation
                .findProvince()
                .map(p -> CorporationsStatute.of(p).dividendSolvencyFloor(liabilities, statedCapital))
                .orElseGet(() -> liabilities.plus(statedCapital));
        Money assets = done.cashLeft()
                .atLeastZero()
                .plus(done.partIIIPaid())
                .plus(done.investmentsLeft())
                .plus(state.realPropertyValueOn(taxYearEnd()))
                .plus(state.owedAtYearEnd(booked))
                .plus(interCorporate.receivableTotal())
                .plus(latest.paidUpTotal());
        Money shortfall = done.shortfall().minus(done.partIIIShortfall()).atLeastZero();
        return shortfall.isPositive() ? shortfall.max(owing.minus(assets)) : owing.minus(assets);
    }

    /** Its taxation year (T2 lines 060 and 061). */
    TaxYear taxYear() {
        return inputs.filedTaxYear();
    }

    /** Its taxation year's last day (T2 line 061). */
    LocalDate taxYearEnd() {
        return inputs.filedTaxYear().end();
    }

    /** Its taxation year's first day (T2 line 060). */
    LocalDate taxYearStart() {
        return inputs.filedTaxYear().start();
    }

    /**
     * A wind-up's short year: what falls due on its day or after is paid the day before (last year's balance and
     * instalments, a remittance), what accrues in its month booked then, and none of its own instalments is due past
     * its taxation year.
     */
    private static List<CorporateFlow> endedBy(List<CorporateFlow> flows, LocalDate opened, LocalDate endsOn) {
        LocalDate last = endsOn.isAfter(opened) ? endsOn.minusDays(1) : opened;
        var ended = new ArrayList<CorporateFlow>();
        for (var flow : flows) {
            if (flow.date().isBefore(endsOn)) {
                ended.add(flow);
                continue;
            }
            switch (flow) {
                case CorporateFlow.TaxInstalment f
                when f.lastYear() -> ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.TaxInstalment _ -> {}
                case CorporateFlow.TaxBalance f ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.PartIIITax f ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.BusinessIncome f ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.HstKept f ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.RunningCost f ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.PayrollRemittance f ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.PayrollTax f ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.InterCorporateLoanAdvance f ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.InterCorporateLoanRepayment f ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.InterCorporateLoanInterest f ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.DeathBenefit f
                when f.date().equals(endsOn) ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.RealEstateSaleProceeds f
                when f.date().equals(endsOn) ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.RealEstateSaleGain f
                when f.date().equals(endsOn) ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.RealEstateRentalCash f
                when f.date().equals(endsOn) ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.RealEstateRentalIncome f
                when f.date().equals(endsOn) ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.RealEstateFlippedBusinessIncome f
                when f.date().equals(endsOn) ->
                    ended.add(f.toBuilder().date(last).build());
                case CorporateFlow.DebtPayment f
                when f.date().equals(endsOn) ->
                    ended.add(f.toBuilder().date(last).build());
                default ->
                    throw new IllegalStateException("No flow after the plan's end is dated past a wind-up: " + flow);
            }
        }
        return ended;
    }

    void rerun() {
        latest = runYear(latest.key());
    }

    private Ran runYear(RunKey key) {
        ranForRetype = false;
        var next = begun(state, inputs, key);
        var parts = new ArrayList<Retyped>();
        next.start(retyped(flows(inputs, corporation.getId(), key), retyped, parts));
        retypedParts = List.copyOf(parts);
        return finishRun(key, next);
    }

    /** The rest of a round once its run's days are given: their rest applied, and its year-end. */
    private Ran finishRun(RunKey key, CorporateYearRun next) {
        next.finish();
        next.realizeGains(inputs.yearFactor(), state.lossHarvesting());
        var paidUp = new ArrayList<CorporateFlow>();
        var closingPayouts = new ArrayList<CorporateYear.ClosingPayout>();
        var closingLoans = new ArrayList<CorporateYear.ClosingLoan>();
        Money payable = Money.ZERO;
        Money returned = Money.ZERO;
        Money distributed = Money.ZERO;
        Dividends up = Dividends.NONE;
        if (inputs.closing()) {
            next.close(key.settled());
            LocalDate yearEnd = inputs.taxYear().end();
            LocalDate lastRunDay = inputs.endsOn() != null ? inputs.endsOn().minusDays(1) : yearEnd;
            LocalDate closingDate = state.closes().isAfter(lastRunDay) ? lastRunDay : state.closes();
            // What it still owes after closing stays to pay it: the year's remittances, their withholdings held
            // in trust (ITA s. 227(4)), and its payroll tax; paying them out would leave it unable to (its corporations
            // statute's solvency test). Shareholder loans and inter-corporate loans are repaid before wind-up
            // distributions on the actual closing day.
            Money available = next.cashLeft()
                    .minus(inputs.remittancesOwing())
                    .minus(inputs.payrollTaxOwing())
                    .atLeastZero();
            var loanRepayments = closingLoanRepayments(available, closingDate, next.booked(), closingLoans);
            if (!loanRepayments.isEmpty()) {
                next.repayLoansAtClosing(loanRepayments);
                Money repaid =
                        loanRepayments.stream().map(f -> f.cashMoved().negate()).collect(Money.summing());
                available = available.minus(repaid).atLeastZero();
            }
            payable = available;
            // As the calculator's wind-up pays it, as it writes it (s. 84(2), 83(2), 89(14), 88(1)): nothing before
            // its first answer.
            var windUp = key.windUp();
            if (windUp != null) {
                if (corporation.isDistributedOnWindingUp()) {
                    holders.distributeOnWindingUp(paidUp, yearEnd, windUp);
                    distributed = windUp.fundsDistributed();
                } else {
                    var requestWindUp = WindUpYear.builder()
                            .shareClasses(holders.shareClasses())
                            .shareholders(holders.shareholders(_ -> List.of(), _ -> Map.of()))
                            .otherShareholders(holders.otherShareholders())
                            .build();
                    closingPayouts.addAll(holders.payUp(
                            paidUp, yearEnd, windUp, requestWindUp, personsReceived(next.booked(), yearEnd)));
                }
                CorporateHolders.sharesDisposed(paidUp, yearEnd, corporation.getId(), windUp.shareholders());
                next.payUp(paidUp);
                returned = windUp.paidUpCapitalReturned();
                up = Dividends.builder()
                        .capital(windUp.capitalDividend())
                        .eligible(windUp.eligibleDividend())
                        .nonEligible(windUp.nonEligibleDividend())
                        .build();
            }
        }
        next.publish();
        return Ran.builder()
                .run(next)
                .key(key)
                .payable(payable)
                .capitalReturned(returned)
                .distributed(distributed)
                .paidUp(up)
                .paidUpFlows(paidUp)
                .closingPayouts(closingPayouts)
                .closingLoans(closingLoans)
                .build();
    }

    List<CorporateYear.ClosingPayout> closingPayouts() {
        return latest.closingPayouts();
    }

    List<CorporateYear.ClosingLoan> closingLoans() {
        return latest.closingLoans();
    }

    @Builder(toBuilder = true)
    private record ClosingCreditor(
            @Nullable AccountId shareholderLoanId, @Nullable InterCorporateLoanId interCorporateLoanId) {}

    private List<CorporateFlow> closingLoanRepayments(
            Money available,
            LocalDate date,
            CorporateBookedFlows booked,
            List<CorporateYear.ClosingLoan> closingLoans) {
        if (!available.isPositive()) {
            return List.of();
        }
        var shOwed = state.loansOwedAtClosing(booked);
        var icOwed = state.loanBook().closingOwedByBorrower(corporation.getId());
        if (shOwed.isEmpty() && icOwed.isEmpty()) {
            return List.of();
        }
        var owedByCreditor = new LinkedHashMap<ClosingCreditor, Money>();
        shOwed.forEach((id, amount) -> owedByCreditor.put(
                ClosingCreditor.builder().shareholderLoanId(id).build(), amount));
        icOwed.forEach((id, owed) -> owedByCreditor.put(
                ClosingCreditor.builder().interCorporateLoanId(id).build(), owed.total()));
        Money totalOwed = owedByCreditor.values().stream().collect(Money.summing());
        Map<ClosingCreditor, Money> repayments;
        if (available.isLessThan(totalOwed)) {
            var weights = new LinkedHashMap<ClosingCreditor, WorkingMoney>();
            owedByCreditor.forEach((creditor, amount) -> weights.put(creditor, amount.toWorking()));
            repayments = available.sharedAmongByFigures(weights);
        } else {
            repayments = owedByCreditor;
        }
        var flows = new ArrayList<CorporateFlow>();
        repayments.forEach((creditor, amount) -> {
            if (!amount.isPositive()) {
                return;
            }
            if (creditor.shareholderLoanId() != null) {
                AccountId accountId = creditor.shareholderLoanId();
                flows.add(CorporateFlow.LoanRepayment.builder()
                        .date(date)
                        .amount(amount)
                        .corporationId(corporation.getId())
                        .loanAccountId(accountId)
                        .build());
                closingLoans.add(CorporateYear.ClosingLoan.builder()
                        .date(date)
                        .corporationId(corporation.getId())
                        .loanAccountId(accountId)
                        .shareholderId(state.loanShareholder(accountId))
                        .amount(amount)
                        .build());
            } else if (creditor.interCorporateLoanId() != null) {
                InterCorporateLoanId loanId = creditor.interCorporateLoanId();
                var owed = getRequired(icOwed, loanId);
                Money paidInterest = amount.min(owed.interestOwed());
                Money paidPrincipal = amount.minus(paidInterest).min(owed.principalOwed());
                if (paidInterest.isPositive()) {
                    flows.add(CorporateFlow.InterCorporateLoanInterest.builder()
                            .date(date)
                            .amount(paidInterest)
                            .corporationId(corporation.getId())
                            .lenderId(owed.lenderId())
                            .loanId(loanId)
                            .origin(FlowOrigin.MANDATORY)
                            .build());
                }
                if (paidPrincipal.isPositive()) {
                    flows.add(CorporateFlow.InterCorporateLoanRepayment.builder()
                            .date(date)
                            .amount(paidPrincipal)
                            .corporationId(corporation.getId())
                            .lenderId(owed.lenderId())
                            .loanId(loanId)
                            .origin(FlowOrigin.MANDATORY)
                            .build());
                }
            }
        });
        return flows;
    }

    /**
     * @param payable         closing: what it had to pay up, its last tax settled
     * @param capitalReturned closing: the paid-up capital it paid back
     * @param paidUp          closing: the dividends it paid up, by type
     * @param paidUpFlows     closing: what it paid up, as booked
     */
    @Builder(toBuilder = true)
    private record Ran(
            CorporateYearRun run,
            RunKey key,
            Money payable,
            Money capitalReturned,
            Money distributed,
            Dividends paidUp,
            List<CorporateFlow> paidUpFlows,
            List<CorporateYear.ClosingPayout> closingPayouts,
            List<CorporateYear.ClosingLoan> closingLoans) {

        Ran {
            requireNonNull(run);
            requireNonNull(key);
            requireNonNull(payable);
            requireNonNull(capitalReturned);
            requireNonNull(distributed);
            requireNonNull(paidUp);
            paidUpFlows = List.copyOf(paidUpFlows);
            closingPayouts = List.copyOf(closingPayouts);
            closingLoans = List.copyOf(closingLoans);
        }

        Money paidUpTotal() {
            return capitalReturned.plus(distributed).plus(paidUp.total());
        }
    }

    /**
     * How far the calculator's wind-up {@code a} moved from {@code b}: its payout, each kind and each holder's lines and
     * gain or loss on its shares; the first given is a change, a cent at least.
     */
    private static Money windUpChange(@Nullable WindUpPaidOut a, @Nullable WindUpPaidOut b) {
        if (a == null || b == null) {
            var given = a == null ? b : a;
            return given == null
                    ? Money.ZERO
                    : windUpChange(given, ZERO_WIND_UP).max(Money.CENT);
        }
        Money changed = a.fundsDistributed()
                .minus(b.fundsDistributed())
                .abs()
                .max(a.paidUpCapitalReturned().minus(b.paidUpCapitalReturned()).abs())
                .max(a.capitalDividend().minus(b.capitalDividend()).abs())
                .max(a.eligibleDividend().minus(b.eligibleDividend()).abs())
                .max(a.nonEligibleDividend().minus(b.nonEligibleDividend()).abs());
        if (a.shareholders().size() != b.shareholders().size()) {
            var given = a.shareholders().size() > b.shareholders().size() ? a : b;
            for (var part : given.shareholders()) {
                changed = changed.max(part.paidUpCapitalReturned().abs())
                        .max(part.capitalDividend().abs())
                        .max(part.eligibleDividend().abs())
                        .max(part.nonEligibleDividend().abs())
                        .max(part.sharesGainOrLoss().abs());
            }
            return changed.max(Money.CENT);
        }
        for (int i = 0; i < a.shareholders().size(); i++) {
            var x = a.shareholders().get(i);
            var y = b.shareholders().get(i);
            changed = changed.max(x.paidUpCapitalReturned()
                            .minus(y.paidUpCapitalReturned())
                            .abs())
                    .max(x.capitalDividend().minus(y.capitalDividend()).abs())
                    .max(x.eligibleDividend().minus(y.eligibleDividend()).abs())
                    .max(x.nonEligibleDividend().minus(y.nonEligibleDividend()).abs())
                    .max(x.sharesGainOrLoss().minus(y.sharesGainOrLoss()).abs());
        }
        return changed;
    }

    private static final WindUpPaidOut ZERO_WIND_UP = WindUpPaidOut.builder()
            .capitalGain(Money.ZERO)
            .fundsDistributed(Money.ZERO)
            .paidUpCapitalReturned(Money.ZERO)
            .capitalDividend(Money.ZERO)
            .eligibleDividend(Money.ZERO)
            .nonEligibleDividend(Money.ZERO)
            .dividendRefund(Money.ZERO)
            .build();

    @Builder(toBuilder = true)
    private record LoanFlowKey(Class<?> kind, LocalDate date, InterCorporateLoanId loanId) {}

    private static Money loanFlowsChange(List<CorporateFlow> a, List<CorporateFlow> b) {
        if (a.isEmpty() && b.isEmpty()) {
            return Money.ZERO;
        }
        var mapA = byLoanFlowKey(a);
        var mapB = byLoanFlowKey(b);
        var keys = new LinkedHashSet<LoanFlowKey>(mapA.keySet());
        keys.addAll(mapB.keySet());
        Money largest = Money.ZERO;
        for (var key : keys) {
            Money amtA = mapA.get(key);
            Money amtB = mapB.get(key);
            if (amtA == null || amtB == null) {
                Money present = amtA != null ? amtA : requireNonNull(amtB);
                largest = largest.max(present.abs().max(Money.CENT));
            } else {
                largest = largest.max(amtA.minus(amtB).abs());
            }
        }
        return largest;
    }

    private static Map<LoanFlowKey, Money> byLoanFlowKey(List<CorporateFlow> flows) {
        var map = new LinkedHashMap<LoanFlowKey, Money>();
        for (var flow : flows) {
            InterCorporateLoanId loanId = switch (flow) {
                case CorporateFlow.InterCorporateLoanAdvance a -> a.loanId();
                case CorporateFlow.InterCorporateLoanRepayment r -> r.loanId();
                case CorporateFlow.InterCorporateLoanInterest i -> i.loanId();
                default -> throw new IllegalStateException("Unexpected loan flow: " + flow);
            };
            map.merge(
                    LoanFlowKey.builder()
                            .kind(flow.getClass())
                            .date(flow.date())
                            .loanId(loanId)
                            .build(),
                    flow.amount(),
                    Money::plus);
        }
        return map;
    }

    private static Money closingOwedChange(
            Map<InterCorporateLoanId, InterCorporateLoanBook.ClosingOwed> a,
            Map<InterCorporateLoanId, InterCorporateLoanBook.ClosingOwed> b) {
        if (a.isEmpty() && b.isEmpty()) {
            return Money.ZERO;
        }
        var keys = new LinkedHashSet<InterCorporateLoanId>(a.keySet());
        keys.addAll(b.keySet());
        Money largest = Money.ZERO;
        for (var key : keys) {
            var owedA = a.get(key);
            var owedB = b.get(key);
            if (owedA == null || owedB == null) {
                Money present =
                        owedA != null ? owedA.total() : requireNonNull(owedB).total();
                largest = largest.max(present.abs().max(Money.CENT));
            } else if (!owedA.equals(owedB)) {
                largest = largest.max(owedA.total().minus(owedB.total()).abs().max(Money.CENT));
            }
        }
        return largest;
    }

    /**
     * @param settled     closing: its last year's tax less its instalments (negative: a refund), settled on its last day
     * @param instalments closing: the year's instalments, against its tax
     * @param windUp      closing: the calculator's latest wind-up, what it pays up as it writes it; none before its
     *     first answer
     * @param crownShare  closing: its year's tax for each dollar of its taxable income, what a dollar more it deducts
     *     frees of what it holds for the Crown; it shapes only how far a round moves a payment to a person after its
     *     closing day, not where the rounds settle
     * @param declaredLimit the most its declared dividends may pay this year: a round found more would leave it unable
     *     to pay what it owes (its corporations statute's solvency test); none until one does. It only falls within
     *     the year's rounds, and {@link #changeFrom} leaves it to the round that lowers it
     */
    @Builder(toBuilder = true)
    record RunKey(
            List<CorporateFlow> taxPayments,
            List<CorporateFlow> paidUpToIt,
            List<CorporateFlow> loanFlows,
            List<CorporateFlow> trustPayouts,
            Map<InterCorporateLoanId, InterCorporateLoanBook.ClosingOwed> loanClosingOwed,
            Money settled,
            Money instalments,
            @Nullable WindUpPaidOut windUp,
            Rate crownShare,
            @Nullable Money declaredLimit) {

        static final RunKey NONE = RunKey.builder()
                .taxPayments(List.of())
                .paidUpToIt(List.of())
                .loanFlows(List.of())
                .trustPayouts(List.of())
                .loanClosingOwed(Map.of())
                .settled(Money.ZERO)
                .instalments(Money.ZERO)
                .crownShare(Rate.ZERO)
                .build();

        RunKey {
            taxPayments = List.copyOf(taxPayments);
            paidUpToIt = List.copyOf(paidUpToIt);
            loanFlows = loanFlows == null ? List.of() : List.copyOf(loanFlows);
            trustPayouts = trustPayouts == null ? List.of() : List.copyOf(trustPayouts);
            loanClosingOwed = loanClosingOwed == null
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(loanClosingOwed));
            requireNonNull(settled);
            requireNonNull(instalments);
            requireNonNull(crownShare);
        }

        Money changeFrom(RunKey other) {
            return change(taxPayments, other.taxPayments)
                    .max(change(paidUpToIt, other.paidUpToIt))
                    .max(loanFlowsChange(loanFlows, other.loanFlows))
                    .max(change(trustPayouts, other.trustPayouts))
                    .max(closingOwedChange(loanClosingOwed, other.loanClosingOwed))
                    .max(settled.minus(other.settled).abs())
                    .max(instalments.minus(other.instalments).abs())
                    .max(windUpChange(windUp, other.windUp));
        }

        static Money change(List<CorporateFlow> a, List<CorporateFlow> b) {
            Money largest = Money.ZERO;
            for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
                var x = i < a.size() ? a.get(i) : null;
                var y = i < b.size() ? b.get(i) : null;
                largest = largest.max(
                        x != null
                                        && y != null
                                        && x.getClass() == y.getClass()
                                        && x.date().equals(y.date())
                                        && x.character().equals(y.character())
                                ? x.amount().minus(y.amount()).abs()
                                // A flow added, dropped or moved is a change, a cent at least.
                                : amount(x).max(amount(y)).max(Money.CENT));
            }
            return largest;
        }

        private static Money amount(@Nullable CorporateFlow flow) {
            return flow == null ? Money.ZERO : flow.amount().abs();
        }
    }
}
