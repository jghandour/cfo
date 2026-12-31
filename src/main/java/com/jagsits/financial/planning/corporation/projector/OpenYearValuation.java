package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.PayerYear;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Values each corporation's taxation year still open at a calendar year's December 31, never filed.
 */
final class OpenYearValuation {
    private final List<Corporation> corporations;
    private final List<Corporation> order;
    private final Timeline timeline;
    private final LifeEvents events;
    private final OwnershipGraph graph;
    private final Associations associations;
    private final Map<CorporationId, CorporationState> states;
    private final InterCorporateLoanBook loanBook;
    private final TrustPayoutsToCorporations trustPayouts;
    private final TaxationYears taxationYears;
    private final OpenYears yearsOpen;
    private final TrustPayoutsByDate payoutsByDate;
    private final CohortClosing cohortClosing;

    OpenYearValuation(
            SimulationBooks books,
            TaxationYears taxationYears,
            TrustPayoutsByDate payoutsByDate,
            CohortClosing cohortClosing,
            OpenYears yearsOpen) {
        this.corporations = books.corporations();
        this.order = books.order();
        this.timeline = books.timeline();
        this.events = books.events();
        this.graph = books.graph();
        this.associations = books.associations();
        this.states = books.states();
        this.loanBook = books.loanBook();
        this.trustPayouts = books.trustPayouts();
        this.taxationYears = taxationYears;
        this.yearsOpen = yearsOpen;
        this.payoutsByDate = payoutsByDate;
        this.cohortClosing = cohortClosing;
    }

    /**
     * Values each corporation's taxation year still open at the household year's December 31, in step (design,
     * "December 31"; Owner's question 2): its run through that day (a copy of its first round advanced, the year's
     * flows given it, never the run itself, which goes on to the year's close) and one request of the calculator
     * for the years valued, each a year from its first day through December 31, never filed: nothing is filed with
     * the reworks or the last run's pools, no state is closed and no loss carried back. A corporation whose year
     * ended December 31 isn't here: its close is its valuation, with no call more. What a valuation doesn't work
     * out yet isn't valued, with why ({@code notValued}): reading the year's December 31 throws it.
     *
     * @param flows the household year's flows, its pool dividends among them
     */
    void valueOpenYears(
            Year y,
            List<CorporateFlow.Scheduled> flows,
            Map<CorporationId, CorporationsYear.Valued> valued,
            Map<CorporationId, String> notValued) {
        var lastDay = Years.lastDay(y);
        var valuedInOrder = new LinkedHashMap<CorporationId, OpenCorporateYear>();
        var paidAcross = new LinkedHashMap<CorporationId, List<PaidAcross>>();
        var paidByOpenPayer = new LinkedHashMap<CorporationId, Set<CorporationId>>();
        var carriedTrust = trustPayouts.paysAny()
                ? payoutsByDate.trustPayoutsCarried(y, flows)
                : List.<CorporateFlow.Scheduled>of();
        // Payers first so a subsidiary's valued run is ready before its parent's reads the dividends it paid.
        for (var c : order) {
            var id = c.getId();
            var year = yearsOpen.find(id);
            if (year == null) {
                continue;
            }
            var why = notValuedYet(c);
            if (why != null) {
                notValued.put(id, why);
                continue;
            }
            var valuedTaxYear = year.taxYear().toBuilder().end(lastDay).build();
            var given = new ArrayList<>(TrustPayoutsByDate.withoutTrustPayouts(OpenYears.flowsIn(year, flows)));
            String missingTrustPayer = null;
            for (var tp : carriedTrust) {
                if (id.equals(tp.corporationId()) && valuedTaxYear.contains(tp.date())) {
                    if (tp instanceof CorporateFlow.FromTrust ft && ft.income().isPositive()) {
                        var payerId = ft.payerId();
                        if (getRequired(states, payerId).closedContaining(ft.paidDate()) == null) {
                            if (valuedInOrder.get(payerId) == null) {
                                missingTrustPayer =
                                        "received a trust dividend from a payer whose open year isn't valued: V1b";
                                break;
                            }
                            paidByOpenPayer
                                    .computeIfAbsent(id, _ -> new LinkedHashSet<>())
                                    .add(payerId);
                        }
                    }
                    given.add(tp);
                }
            }
            if (missingTrustPayer != null) {
                notValued.put(id, missingTrustPayer);
                continue;
            }
            addAccruedShareholderInterest(c, year.taxYear().start(), lastDay, given);
            var received = new ArrayList<CorporateFlow>();
            var acrossParts = new ArrayList<PaidAcross>();
            for (var payer : corporations) {
                var payerId = payer.getId();
                if (!graph.holders(payerId).contains(id)) {
                    continue;
                }
                var closed = getRequired(states, payerId).lastClosed();
                if (closed != null && !closed.taxYear().end().isBefore(valuedTaxYear.start())) {
                    var paid = AcrossYearEnds.paidTo(closed.booked(), payerId, id, valuedTaxYear);
                    if (!paid.isEmpty()) {
                        received.addAll(paid);
                        var figures = PayerYear.of(closed.assessed());
                        var safeByDay = closed.assessed().safeIncomeOnHand() == null
                                ? null
                                : AcrossYearEnds.safeIncomeByDay(AcrossYearEnds.SafeIncomeInputs.builder()
                                        .opening(closed.assessed()
                                                .safeIncomeOnHand()
                                                .opening())
                                        .payerBooked(closed.booked())
                                        .payerTaxableDividendsPaid(figures.getTaxableDividendsPaid())
                                        .payerId(payerId)
                                        .holderId(id)
                                        .payerYear(closed.taxYear())
                                        .holderYear(valuedTaxYear)
                                        .build());
                        acrossParts.add(PaidAcross.builder()
                                .payerId(payerId)
                                .payerYear(closed.taxYear())
                                .flows(paid)
                                .figures(figures)
                                .closed(true)
                                .safeIncomeByDay(safeByDay)
                                .build());
                    }
                }
                var openPayer = valuedInOrder.get(payerId);
                if (openPayer != null) {
                    var fromOpen = AcrossYearEnds.paidTo(openPayer.paidTo(id), payerId, id, valuedTaxYear);
                    if (!fromOpen.isEmpty()) {
                        received.addAll(fromOpen);
                        paidByOpenPayer
                                .computeIfAbsent(id, _ -> new LinkedHashSet<>())
                                .add(payerId);
                    }
                }
            }
            if (!acrossParts.isEmpty()) {
                paidAcross.put(id, acrossParts);
            }
            var prepared = year.prepared();
            var baseKey = year.key();
            OpenCorporateYear.RunKey valuedKey;
            if (baseKey == null && received.isEmpty() && loanBook.isEmpty()) {
                valuedKey = null;
            } else {
                var key = baseKey != null
                        ? baseKey
                        : OpenCorporateYear.firstKey(
                                prepared.taxPayments(prepared.inputs(given)),
                                loanBook.flowsFor(id, valuedTaxYear),
                                loanBook.closingOwedByBorrower(id));
                valuedKey = key.toBuilder()
                        .paidUpToIt(received)
                        .loanFlows(loanBook.isEmpty() ? key.loanFlows() : loanBook.flowsFor(id, valuedTaxYear))
                        .build();
            }
            valuedInOrder.put(id, prepared.valued(given, year.advanced(), valuedKey, lastDay));
        }
        // Keep the plan's corporation order for the valuation request.
        var open = new LinkedHashMap<CorporationId, OpenCorporateYear>();
        for (var c : corporations) {
            var valuedYear = valuedInOrder.get(c.getId());
            if (valuedYear != null) {
                open.put(c.getId(), valuedYear);
            }
        }
        var across = acrossValued(y, open, paidAcross, paidByOpenPayer, notValued);
        if (open.isEmpty()) {
            return;
        }
        var answered = cohortClosing.computed(y, open, new CohortCounterparties(open, across));
        open.forEach((id, year) -> {
            var tax = getRequired(answered.response().corporations(), id).withoutWindUp();
            var asked = answered.request().getCorporations().stream()
                    .filter(r -> r.getId().equals(id))
                    .findFirst()
                    .orElseThrow();
            valued.put(
                    id,
                    CorporationsYear.Valued.builder()
                            .row(getRequired(states, id)
                                    .valued(y, year, tax)
                                    .withSuspendedAtYearEnd(year.run().suspendedLosses())
                                    .withPassedOnLosses(List.of()))
                            .asked(asked)
                            .booked(year.booked())
                            .lastYearsTaxOwing(getRequired(states, id).lastYearsTaxUnpaid(year))
                            .build());
        });
    }

    /**
     * Adds s. 12(3) interest accrued through {@code lastDay} on shareholder debts whose payment day is after
     * {@code lastDay} (not yet booked by {@code ShareholderDebtFlows}), so the December 31 valuation includes it in
     * income and receivables. Matches {@code DebtCall.counts} so payments after the plan's last day on an uncalled
     * debt aren't accrued.
     */
    private void addAccruedShareholderInterest(
            Corporation c, LocalDate openStart, LocalDate lastDay, List<CorporateFlow.Scheduled> given) {
        if (c.dueFromShareholders().isEmpty()) {
            return;
        }
        LocalDate planLast = Years.lastDay(timeline.getLastYear());
        LocalDate closing = events.findLastDay(c.getId()).orElse(null);
        LocalDate beforeStart = openStart.minusDays(1);
        for (var account : c.dueFromShareholders()) {
            LocalDate death = events.getDeath(account.getShareholderId());
            LocalDate called = closing == null || death.isBefore(closing) ? death : closing;
            boolean calledInPlan = !called.isAfter(planLast);
            for (var p : account.getInterestPaid()) {
                LocalDate date = p.getDate();
                if (!date.isAfter(lastDay)) {
                    continue;
                }
                if (date.isAfter(planLast) && !calledInPlan) {
                    continue;
                }
                if (calledInPlan && date.isAfter(called)) {
                    Year deathYear = Year.from(death);
                    boolean estateGrace = called.equals(death)
                            && p.getYear().equals(deathYear)
                            && !date.isAfter(Years.lastDay(deathYear).plusDays(30))
                            && (closing == null || !date.isAfter(closing));
                    if (!estateGrace) {
                        continue;
                    }
                }
                Money accrued = p.includedBy(lastDay).minus(p.includedBy(beforeStart));
                if (accrued.isPositive()) {
                    given.add(CorporateFlow.InterestFromShareholder.builder()
                            .date(lastDay)
                            .amount(Money.ZERO)
                            .income(accrued)
                            .corporationId(c.getId())
                            .debtAccountId(account.getId())
                            .build());
                }
            }
        }
    }

    /**
     * The groups of the years valued, each associated as its open year has it (the values known as it started, what
     * its close will ask), and what the request reads of their members that aren't valued: a corporation whose
     * year ending in the calendar year has closed (or ended before the plan's start), at the percentage of the
     * business limit that return filed (Schedule 23, the calendar year's agreement, the last one filed: the open
     * year's own, the next calendar year's, isn't yet; the return as it stands, reassessed on the group's last
     * agreement where it was) and with its figures for the grinds as that year opened with them: the valuation is
     * asked as a year ending December 31, so s. 125(5.1) reads each associate's years that ended in the calendar
     * year before, the return the closed year opened from, as a valued year's own opening gives its own
     * (OpenCorporateYear.taxRequestOpening). The members valued share what those percentages leave, by the
     * request's policy, each no more than its year closed in the calendar year was allocated where it was
     * associated then with one it is now (s. 125(5)(a)); one associated in its open year alone has the other
     * outside at nil (CorporateTaxRequests.groups). A year valued whose group reaches a corporation with no return
     * filed for a year ending in the calendar year isn't valued (taken out of {@code open}, with why).
     */
    private CohortCounterparties.Across acrossValued(
            Year y,
            Map<CorporationId, OpenCorporateYear> open,
            Map<CorporationId, List<PaidAcross>> paidAcross,
            Map<CorporationId, Set<CorporationId>> paidByOpenPayer,
            Map<CorporationId, String> notValued) {
        while (true) {
            var own = new LinkedHashMap<CorporationId, TaxYear>();
            var valued = new HashSet<CorporationId>();
            for (var c : corporations) {
                if (open.containsKey(c.getId())) {
                    own.put(c.getId(), getRequired(open, c.getId()).taxYear());
                    valued.add(c.getId());
                } else if (taxationYears.endsIn(c, y)) {
                    var closed = getRequired(states, c.getId()).lastClosed();
                    own.put(
                            c.getId(),
                            closed != null && Year.from(closed.taxYear().end()).equals(y)
                                    ? closed.taxYear()
                                    : c.taxYearEndingIn(y));
                }
            }
            var groups = CorporateTaxRequests.groups(own, valued, associations);
            var members = new HashMap<CorporationId, CohortCounterparties.Outside>();
            var notFiled = new HashSet<String>();
            Stream.concat(groups.across().entrySet().stream(), groups.outside().entrySet().stream())
                    .forEach(group -> {
                        for (var other : group.getValue()) {
                            var state = getRequired(states, other);
                            var closed = state.lastClosed();
                            if (closed != null
                                    && Year.from(closed.taxYear().end()).equals(y)) {
                                var opened = closed.openedFrom();
                                members.put(
                                        other,
                                        CohortCounterparties.Outside.builder()
                                                .filed(closed.assessed())
                                                .openedFrom(() -> opened)
                                                .build());
                                continue;
                            }
                            var otherCorp = taxationYears.getCorporation(other);
                            if (otherCorp.taxYearEndingIn(y).end().isBefore(timeline.startDate())) {
                                members.put(other, AcrossYearEnds.prePlanOutside(otherCorp, state));
                                continue;
                            }
                            notFiled.add(group.getKey());
                        }
                    });
            var dropped = new ArrayList<CorporationId>();
            groups.names().forEach((id, name) -> {
                if (notFiled.contains(name)) {
                    dropped.add(id);
                }
            });
            if (!dropped.isEmpty()) {
                for (var id : dropped) {
                    open.remove(id);
                    notValued.put(
                            id,
                            "associated in that year with a corporation whose year ending in the calendar year"
                                    + " isn't filed, its percentage of the business limit not known: V1b");
                }
                // Any open holder that received a dividend from a dropped open payer can't price its Part IV
                // without that payer in the valuation request.
                boolean cascaded = true;
                while (cascaded) {
                    cascaded = false;
                    for (var id : List.copyOf(open.keySet())) {
                        var payers = paidByOpenPayer.get(id);
                        if (payers != null && payers.stream().anyMatch(p -> !open.containsKey(p))) {
                            open.remove(id);
                            notValued.put(
                                    id,
                                    "received a dividend from a connected corporation whose open year isn't"
                                            + " valued: V1b");
                            cascaded = true;
                        }
                    }
                }
                continue;
            }
            var filteredPaid = new LinkedHashMap<CorporationId, List<PaidAcross>>();
            paidAcross.forEach((id, parts) -> {
                if (open.containsKey(id)) {
                    filteredPaid.put(id, parts);
                }
            });
            return CohortCounterparties.Across.builder()
                    .groups(groups)
                    .members(members)
                    .paid(filteredPaid)
                    .trustPayers(trustPayouts.paysAny() ? payoutsByDate.closedTrustPayers() : Map.of())
                    .build();
        }
    }

    /**
     * Why a corporation's year open at December 31 isn't valued yet, from what the plan gives of it; none: its
     * run is valued.
     */
    private @Nullable String notValuedYet(Corporation c) {
        var id = c.getId();
        var state = getRequired(states, id);
        if (state.balances().precedingYear()
                && state.lastClosed() == null
                && state.balances().lastReturn().findPrecedingCalendarYear().isEmpty()) {
            // Asked as a year ending that day, its last year (the plan's opening's) ended in the same calendar
            // year: the request must give its years that ended in the calendar year before (s. 125(5.1)).
            // Plan validation requires opening.precedingCalendarYear then; guarded here for tests below validation.
            return "its first taxation year in the plan, opened from a return for a year that ended in the same"
                    + " calendar year: its years that ended in the calendar year before, which the business"
                    + " limit's reductions read (ITA s. 125(5.1)), aren't the opening's; V1c: the year before the"
                    + " opening's";
        }
        return null;
    }
}
