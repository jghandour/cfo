package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.PayerYear;
import com.jagsits.financial.corporate.tax.SafeIncome;
import com.jagsits.financial.corporate.tax.SubsidiaryDistributions;
import com.jagsits.financial.corporate.tax.SubsidiaryPropertyDistributed;
import com.jagsits.financial.corporate.tax.TransferredFromSubsidiary;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a cohort's request reads of the corporations outside it whose taxation years end in the calendar year
 * on another day: their returns, what they paid the cohort's members and what they distributed to them.
 */
final class AcrossYearEnds {
    private final List<Corporation> corporations;
    private final Market market;
    private final Timeline timeline;
    private final LifeEvents events;
    private final OwnershipGraph graph;
    private final Associations associations;
    private final Map<CorporationId, CorporationState> states;
    private final CorporateReworks reworks;
    private final LastRunPools elections;
    private final TrustPayoutsToCorporations trustPayouts;
    private final CorporateTaxRules rules;
    private final TaxationYears taxationYears;
    private final OpenYears yearsOpen;
    private final TrustPayoutsByDate payoutsByDate;

    AcrossYearEnds(
            SimulationBooks books, TaxationYears taxationYears, OpenYears yearsOpen, TrustPayoutsByDate payoutsByDate) {
        this.corporations = books.corporations();
        this.market = books.market();
        this.timeline = books.timeline();
        this.events = books.events();
        this.graph = books.graph();
        this.associations = books.associations();
        this.states = books.states();
        this.reworks = books.reworks();
        this.elections = books.elections();
        this.trustPayouts = books.trustPayouts();
        this.rules = books.rules();
        this.taxationYears = taxationYears;
        this.yearsOpen = yearsOpen;
        this.payoutsByDate = payoutsByDate;
    }

    /**
     * Where the cohort's groups reach corporations whose taxation years end in the calendar year on another day,
     * what the cohort's request reads of each of those (Schedule 23's one agreement for the calendar year, s.
     * 125(3); s. 249(1.1)): its return as filed where it closed earlier in the calendar year, else as the plan's
     * last run filed it, else (the first run) a stand-in row from a copy of its open year finished with the flows
     * known so far. Also gathers cross-year-end payer figures and external trust receipts when trusts pay
     * corporations (P1, M7b). None where none of those applies.
     */
    CohortCounterparties.@Nullable Across across(
            Year y,
            List<Corporation> cohort,
            Map<CorporationId, OpenCorporateYear> open,
            List<CorporateFlow.Scheduled> flows) {
        var others = new ArrayList<Corporation>();
        for (var c : corporations) {
            if (!cohort.contains(c) && taxationYears.endsIn(c, y)) {
                others.add(c);
            }
        }
        var paid = new LinkedHashMap<CorporationId, List<PaidAcross>>();
        var distributed = new LinkedHashMap<CorporationId, List<SubsidiaryPropertyDistributed>>();
        for (var c : cohort) {
            var holderYear = getRequired(open, c.getId()).taxYear();
            var parts = paidAcross(c, holderYear, cohort, flows);
            if (!parts.isEmpty()) {
                paid.put(c.getId(), parts);
            }
            var subs = distributedAcross(c, holderYear, cohort);
            if (!subs.isEmpty()) {
                distributed.put(c.getId(), subs);
            }
        }
        var trustPayers = new LinkedHashMap<CorporationId, Map<TaxYear, Counterparties.TrustPayer>>();
        var externalTrustReceipts = new LinkedHashMap<TaxYear, List<TrustReceipt>>();
        if (trustPayouts.paysAny()) {
            payoutsByDate.gatherTrustAcross(y, cohort, open, flows, trustPayers, externalTrustReceipts);
        }
        if (others.isEmpty()
                && paid.isEmpty()
                && distributed.isEmpty()
                && trustPayers.isEmpty()
                && externalTrustReceipts.isEmpty()) {
            return null;
        }
        var own = new LinkedHashMap<CorporationId, TaxYear>();
        var cohortIds = new HashSet<CorporationId>();
        for (var c : corporations) {
            if (cohort.contains(c)) {
                own.put(c.getId(), getRequired(open, c.getId()).taxYear());
                cohortIds.add(c.getId());
            } else if (taxationYears.endsIn(c, y)) {
                var closed = TaxationYears.firstClosedIn(getRequired(states, c.getId()), y);
                own.put(c.getId(), closed != null ? closed.taxYear() : c.taxYearEndingIn(y));
            }
        }
        boolean secondInYear = open.values().stream().anyMatch(OpenCorporateYear::isLaterInCalendarYear);
        var groups = CorporateTaxRequests.groups(own, cohortIds, associations);
        var members = new HashMap<CorporationId, CohortCounterparties.Outside>();
        for (var c : others) {
            members.put(c.getId(), outsideTheCohort(c, y, secondInYear));
        }
        return CohortCounterparties.Across.builder()
                .groups(groups)
                .members(members)
                .paid(paid)
                .trustPayers(trustPayers)
                .externalTrustReceipts(externalTrustReceipts)
                .distributedAcross(distributed)
                .build();
    }

    /**
     * Subsidiaries outside {@code cohort} that already closed on a s. 88(1) wind-up into {@code parent} on a day
     * inside {@code parentYear}: built as {@link SubsidiaryPropertyDistributed} entries carrying
     * {@link TransferredFromSubsidiary} so the corporate tax calculator transfers their accounts, losses (mapped
     * to {@code parent}'s taxation years under s. 88(1.1)(c), (d) and (1.2)) and instalment bases (Reg. 5301(6)).
     */
    private List<SubsidiaryPropertyDistributed> distributedAcross(
            Corporation parent, TaxYear parentYear, List<Corporation> cohort) {
        var list = new ArrayList<SubsidiaryPropertyDistributed>();
        for (var sub : corporations) {
            if (cohort.contains(sub)) {
                continue;
            }
            var subState = getRequired(states, sub.getId());
            for (var closed : subState.closedYears()) {
                var windUp = closed.windUp();
                if (windUp == null
                        || !parent.getId().equals(windUp.parentId())
                        || windUp.transferredToParent() == null) {
                    continue;
                }
                LocalDate day = closed.taxYear().end();
                if (!parentYear.contains(day)) {
                    continue;
                }
                var passed = windUp.transferredToParent();
                var subTax = closed.assessed();
                boolean onTheWindingUp = sub.isDistributedOnWindingUp();
                boolean substantiallyAll = SubsidiaryDistributions.isSubstantiallyAll(
                        onTheWindingUp, windUp, parent.getId(), rules.substantiallyAllPropertyShare(Year.from(day)));
                Year parentCalendarYear = Year.from(parentYear.end());
                var sameCalendarYearTaxes = subState.closedYears().stream()
                        .filter(c -> Year.from(c.taxYear().end()).equals(parentCalendarYear))
                        .map(CorporationState.ClosedYear::assessed)
                        .toList();
                var transferred =
                        TransferredFromSubsidiary.fromClosing(TransferredFromSubsidiary.ClosingInputs.builder()
                                .passed(passed)
                                .closingTax(subTax)
                                .sameCalendarYearTaxes(sameCalendarYearTaxes)
                                .subsidiaryProvince(sub.getProvince())
                                .parentProvince(parent.getProvince())
                                .onTheWindingUp(onTheWindingUp)
                                .substantiallyAll(substantiallyAll)
                                .build());
                list.add(SubsidiaryPropertyDistributed.builder()
                        .corporationId(sub.getId())
                        .distributionDate(day)
                        .transferred(transferred)
                        .build());
            }
        }
        return list;
    }

    /**
     * What the corporations outside the cohort that a member holds paid it in its taxation year, by payer in the
     * plan's order and by the payer's taxation year (s. 186(1)(b): the holder's Part IV on a connected payer's
     * dividend is its share of the payer's dividend refund "for its taxation year in which it paid the dividend").
     * A holder's year touches at most two of a payer's: the one the payer closed last, whose booked flows and
     * return are final; and the one it has open, read from a copy of its run through the holder's year end, with
     * its figures as the plan's last run filed that year, and before any run has, its dividends paid so far with no
     * refund (the holder's Part IV on them nil until the payer's close reassesses it: closeCohort).
     */
    private List<PaidAcross> paidAcross(
            Corporation holder, TaxYear holderYear, List<Corporation> cohort, List<CorporateFlow.Scheduled> flows) {
        var parts = new ArrayList<PaidAcross>();
        for (var payer : corporations) {
            var payerId = payer.getId();
            if (cohort.contains(payer) || !graph.holders(payerId).contains(holder.getId())) {
                continue;
            }
            var closing = events.findClosing(payerId);
            if (closing.isPresent() && closing.get().isBefore(holderYear.start())) {
                continue;
            }
            var state = getRequired(states, payerId);
            boolean gone = false;
            for (var closed : state.closedYears()) {
                if (closed.taxYear().end().isBefore(holderYear.start())
                        || closed.taxYear().start().isAfter(holderYear.end())) {
                    continue;
                }
                if (closing.filter(closed.taxYear()::contains).isPresent()) {
                    gone = true;
                }
                var paid = paidTo(closed.booked(), payerId, holder.getId(), holderYear);
                if (!paid.isEmpty()) {
                    var figures = PayerYear.of(closed.assessed());
                    var safeByDay = closed.assessed().safeIncomeOnHand() == null
                            ? null
                            : safeIncomeByDay(SafeIncomeInputs.builder()
                                    .opening(
                                            closed.assessed().safeIncomeOnHand().opening())
                                    .payerBooked(closed.booked())
                                    .payerTaxableDividendsPaid(figures.getTaxableDividendsPaid())
                                    .payerId(payerId)
                                    .holderId(holder.getId())
                                    .payerYear(closed.taxYear())
                                    .holderYear(holderYear)
                                    .build());
                    parts.add(PaidAcross.builder()
                            .payerId(payerId)
                            .payerYear(closed.taxYear())
                            .flows(paid)
                            .figures(figures)
                            .closed(true)
                            .safeIncomeByDay(safeByDay)
                            .build());
                }
            }
            var lastClosed = state.lastClosed();
            if (!gone
                    && lastClosed != null
                    && closing.filter(lastClosed.taxYear()::contains).isPresent()) {
                gone = true;
            }
            var openYear = taxationYears.filedTaxYear(
                    payerId,
                    lastClosed == null
                            ? payer.taxYearContaining(timeline.startDate())
                            : payer.taxYearAfter(lastClosed.taxYear()));
            var settledPaid = elections.paidAcross(payerId, holder.getId(), openYear);
            if (gone
                    || openYear.start().isAfter(holderYear.end())
                    || (settledPaid == null && !declaredTo(payerId, holder.getId(), openYear, holderYear, flows))) {
                continue;
            }
            List<CorporateFlow> paid;
            List<CorporateFlow> payersFlows;
            Money taxablePaidSoFar;
            Money eligiblePaidSoFar;
            if (settledPaid != null) {
                paid = paidTo(settledPaid.flows(), payerId, holder.getId(), holderYear);
                payersFlows = settledPaid.flows();
                taxablePaidSoFar = taxableDividendsOf(settledPaid.flows(), payerId);
                eligiblePaidSoFar = eligibleDividendsOf(settledPaid.flows(), payerId);
            } else {
                var run = yearsOpen.runThrough(payer, openYear, holderYear.end(), flows);
                payersFlows = run.booked().flows();
                paid = paidTo(payersFlows, payerId, holder.getId(), holderYear);
                var soFar = run.booked().paid();
                taxablePaidSoFar = soFar.taxable();
                eligiblePaidSoFar = soFar.eligible();
            }
            if (paid.isEmpty()) {
                if (settledPaid != null) {
                    elections.assumedPaidAcross(payerId, holder.getId(), openYear, List.of());
                }
                continue;
            }
            elections.assumedPaidAcross(payerId, holder.getId(), openYear, paid);
            var lastRun = elections.tax(payerId, openYear);
            PayerYear figures;
            if (lastRun == null) {
                figures = PayerYear.builder()
                        .taxableDividendsPaid(taxablePaidSoFar)
                        .eligibleDividendsPaid(eligiblePaidSoFar)
                        .build();
            } else {
                // Never less paid than this run has it paying already: the holder's share is of what it paid.
                var filed = PayerYear.of(lastRun);
                figures = filed.withTaxableDividendsPaid(
                                filed.getTaxableDividendsPaid().max(taxablePaidSoFar))
                        .withEligibleDividendsPaid(
                                filed.getEligibleDividendsPaid().max(eligiblePaidSoFar));
            }
            var safeOpening = state.safeIncomeOnHand();
            Map<LocalDate, Money> safeByDay;
            if (safeOpening == null) {
                safeByDay = null;
            } else if (settledPaid != null && settledPaid.safeIncomeByDay() != null) {
                safeByDay = settledPaid.safeIncomeByDay();
            } else {
                safeByDay = safeIncomeByDay(SafeIncomeInputs.builder()
                        .opening(safeOpening)
                        .payerBooked(payersFlows)
                        .payerTaxableDividendsPaid(figures.getTaxableDividendsPaid())
                        .payerId(payerId)
                        .holderId(holder.getId())
                        .payerYear(openYear)
                        .holderYear(holderYear)
                        .build());
            }
            parts.add(PaidAcross.builder()
                    .payerId(payerId)
                    .payerYear(openYear)
                    .flows(paid)
                    .figures(figures)
                    .closed(false)
                    .safeIncomeByDay(safeByDay)
                    .build());
        }
        return parts;
    }

    /**
     * Whether the flows known give the payer's open year anything to pay the holder on a day of the holder's
     * year: its run pays a holder only what a flow asks (a payer closing on or before the holder's year end is
     * already closed or in the cohort), so with none its year isn't run for the holder's close.
     */
    private boolean declaredTo(
            CorporationId payerId,
            CorporationId holderId,
            TaxYear openYear,
            TaxYear holderYear,
            List<CorporateFlow.Scheduled> flows) {
        var open = yearsOpen.find(payerId);
        var known = open != null && open.taxYear().equals(openYear) ? open.withCarried(flows) : flows;
        for (var f : known) {
            if (payerId.equals(f.corporationId())
                    && openYear.contains(f.date())
                    && holderYear.contains(f.date())
                    && f.findRecipient().filter(holderId::equals).isPresent()) {
                return true;
            }
        }
        return false;
    }

    @Builder(toBuilder = true)
    record SafeIncomeInputs(
            Money opening,

            @SharedMutable("transient read-once parameter record")
            List<CorporateFlow> payerBooked,

            Money payerTaxableDividendsPaid,
            CorporationId payerId,
            CorporationId holderId,
            TaxYear payerYear,
            TaxYear holderYear) {
        SafeIncomeInputs {
            requireNonNull(opening);
            requireNonNull(payerBooked);
            requireNonNull(payerTaxableDividendsPaid);
            requireNonNull(payerId);
            requireNonNull(holderId);
            requireNonNull(payerYear);
            requireNonNull(holderYear);
        }
    }

    /**
     * Safe income on hand attributable to {@code holderId}'s taxable dividends from {@code payerId} in
     * {@code payerYear}, by day for the days falling in {@code holderYear} (s. 55(2.1)(c), (5)(f)(i)(B)): follows
     * {@code SafeIncome.attributed}'s convention, sharing the payer's opening safe income in proportion to the
     * holder's taxable dividends over the payer's year and consuming it in ascending date order.
     */
    static Map<LocalDate, Money> safeIncomeByDay(SafeIncomeInputs inputs) {
        var payerId = inputs.payerId();
        var holderId = inputs.holderId();
        var payerYear = inputs.payerYear();
        var toHolderByDay = new TreeMap<LocalDate, Money>();
        Money bookedTaxable = Money.ZERO;
        for (var flow : inputs.payerBooked()) {
            if (flow instanceof CorporateFlow.Dividend d
                    && payerId.equals(d.corporationId())
                    && d.type() != DividendType.CAPITAL
                    && payerYear.contains(d.date())) {
                bookedTaxable = bookedTaxable.plus(d.amount());
                if (d.findRecipient().filter(holderId::equals).isPresent()) {
                    toHolderByDay.merge(d.date(), d.amount(), Money::plus);
                }
            }
        }
        Money totalPaid = bookedTaxable.max(inputs.payerTaxableDividendsPaid());
        return SafeIncome.attributedByDay(inputs.opening(), toHolderByDay, totalPaid, inputs.holderYear());
    }

    static Money taxableDividendsOf(List<CorporateFlow> flows, CorporationId payerId) {
        Money total = Money.ZERO;
        for (var flow : flows) {
            if (flow instanceof CorporateFlow.Dividend d
                    && payerId.equals(d.corporationId())
                    && d.type() != DividendType.CAPITAL) {
                total = total.plus(d.amount());
            }
        }
        return total;
    }

    static Money eligibleDividendsOf(List<CorporateFlow> flows, CorporationId payerId) {
        Money total = Money.ZERO;
        for (var flow : flows) {
            if (flow instanceof CorporateFlow.Dividend d
                    && payerId.equals(d.corporationId())
                    && d.type() == DividendType.ELIGIBLE) {
                total = total.plus(d.amount());
            }
        }
        return total;
    }

    /** Of the flows a payer's year booked, what it paid the holder on days of the holder's taxation year. */
    static List<CorporateFlow> paidTo(
            List<CorporateFlow> booked, CorporationId payerId, CorporationId holderId, TaxYear holderYear) {
        return booked.stream()
                .filter(f -> payerId.equals(f.corporationId()))
                .filter(f -> f.findRecipient().filter(holderId::equals).isPresent())
                .filter(f -> holderYear.contains(f.date()))
                .toList();
    }

    /**
     * A corporation outside the cohort, its taxation year ending in the calendar year (across). Where the cohort
     * is closing a second taxation year in {@code y}, an associate that already closed in {@code y} is passed as a
     * fixed outside associate ({@code filedRow = null}) so its return isn't reassessed.
     */
    private CohortCounterparties.Outside outsideTheCohort(Corporation c, Year y, boolean secondInYear) {
        var id = c.getId();
        var state = getRequired(states, id);
        var closedInY = TaxationYears.firstClosedIn(state, y);
        if (closedInY != null) {
            var opened = closedInY.openedFrom();
            return CohortCounterparties.Outside.builder()
                    .filed(secondInYear ? closedInY.assessed() : closedInY.tax())
                    .openedFrom(() -> opened)
                    .filedRow(secondInYear ? null : reworks.findFiled(y, id).orElseThrow())
                    .build();
        }
        var taxYear = c.taxYearEndingIn(y);
        if (taxYear.end().isBefore(timeline.startDate())) {
            var openInPlan = taxationYears.filedTaxYear(id, c.taxYearContaining(timeline.startDate()));
            if (!Year.from(openInPlan.end()).equals(y)) {
                return prePlanOutside(c, state);
            }
            taxYear = openInPlan;
        }
        var lastRun = elections.tax(id, taxYear);
        return CohortCounterparties.Outside.builder()
                .filed(lastRun)
                .openedFrom(state::balances)
                .standIn(lastRun == null ? standIn(c, taxYear, state) : null)
                .build();
    }

    /**
     * A corporation whose taxation year ending in the plan's start calendar year ended before the plan's start:
     * without an opening it had no taxation year then (0% share, nil grinds); with one, its filed Schedule 23
     * percentage ({@code openingBusinessLimitShare}) and its preceding calendar year figures
     * ({@code opening.precedingCalendarYear}).
     */
    static CohortCounterparties.Outside prePlanOutside(Corporation c, CorporationState state) {
        var opened = state.balances();
        if (!opened.precedingYear()) {
            return CohortCounterparties.Outside.builder()
                    .openedFrom(() -> opened)
                    .prePlan(true)
                    .prePlanShare(Rate.ZERO)
                    .build();
        }
        return CohortCounterparties.Outside.builder()
                .openedFrom(() -> opened)
                .prePlan(true)
                .prePlanShare(c.getOpening().findBusinessLimitShare().orElse(null))
                .prePlanPreceding(c.getOpening().findPrecedingCalendarYear().orElse(null))
                .build();
    }

    /**
     * Its row for the group's agreement before a run has filed its year: its active business income as a copy of
     * its open year's first round finished with the flows known so far books it; where no round is open (apart
     * from the household, or a year that can't go day by day), its business income as it accrues over the year's
     * days. Its opening as its year opened. The copy writes nothing the run shares: its ledgers, booked flows and
     * property trades are its own copies (CorporateYearRun's copy constructor), and finishing it (its days left,
     * its closing's sale, its growth to its end) books into those alone, the trade record read and never written
     * (only publish and filed write it, which a copy never reaches), as a day's quote's copy does.
     */
    private CorporateTaxYear standIn(Corporation c, TaxYear taxYear, CorporationState state) {
        var open = yearsOpen.find(c.getId());
        var advanced = open != null && open.taxYear().equals(taxYear) ? open.advanced() : null;
        Money business;
        if (advanced != null) {
            var copy = advanced.copy();
            copy.finish();
            business = copy.booked().activeBusinessIncome();
        } else {
            var closes = events.findClosing(c.getId()).filter(taxYear::contains).orElse(taxYear.end());
            business = BusinessAccruals.income(c, closes, taxYear, timeline, market);
        }
        return CorporateTaxYear.builder()
                .id(c.getId())
                .name(c.getName())
                .province(c.getProvince())
                .taxYearStart(taxYear.start())
                .taxYearEnd(taxYear.end())
                .activeBusinessIncome(business)
                .opening(state.balances().taxRequestOpening())
                .build();
    }
}
