package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.funding.Retyped;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Runs the taxation years of a cohort, which end together, from their opening through their rounds to their
 * returns filed and their states closed.
 */
final class CohortClosing implements CohortRounds.Context {
    private final List<Corporation> corporations;
    private final Market market;
    private final LawChanges lawChanges;
    private final Timeline timeline;
    private final LifeEvents events;
    private final OwnershipGraph graph;
    private final Associations associations;
    private final Map<CorporationId, CorporationState> states;
    private final RequestCache<CorporateTaxRequest, CorporateTaxResponse> taxCache;
    private final RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache;
    private final CorporateReworks reworks;
    private final LastRunPools elections;
    private final InterCorporateLoanBook loanBook;
    private final TrustPayoutsToCorporations trustPayouts;
    private final CorporateHst hst;
    private final TaxationYears taxationYears;
    private final OpenYears yearsOpen;
    private final TrustPayoutsByDate payoutsByDate;
    private final AcrossYearEnds acrossYearEnds;
    private final ReassessmentsAcross reassessmentsAcross;
    private final DividendRoom room;
    private final CorporateTaxRequests.RequestBuilder requestBuilder;

    CohortClosing(
            SimulationBooks books,
            TaxationYears taxationYears,
            OpenYears yearsOpen,
            TrustPayoutsByDate payoutsByDate,
            AcrossYearEnds acrossYearEnds,
            ReassessmentsAcross reassessmentsAcross,
            DividendRoom room) {
        this.corporations = books.corporations();
        this.market = books.market();
        this.lawChanges = books.lawChanges();
        this.timeline = books.timeline();
        this.events = books.events();
        this.graph = books.graph();
        this.associations = books.associations();
        this.states = books.states();
        this.taxCache = books.taxCache();
        this.instalmentsCache = books.instalmentsCache();
        this.reworks = books.reworks();
        this.elections = books.elections();
        this.loanBook = books.loanBook();
        this.trustPayouts = books.trustPayouts();
        this.hst = books.hst();
        this.taxationYears = taxationYears;
        this.yearsOpen = yearsOpen;
        this.payoutsByDate = payoutsByDate;
        this.acrossYearEnds = acrossYearEnds;
        this.reassessmentsAcross = reassessmentsAcross;
        this.room = room;
        this.requestBuilder = new CorporateTaxRequests.RequestBuilder(
                books.graph(),
                books.events(),
                books.associations(),
                books.loanBook(),
                books.rules(),
                books.lawChanges());
    }

    /**
     * Where a cohort mixes corporations closing a second taxation year in {@code y} with corporations closing
     * their first, splits them into separate cohorts (a corporate tax request holds one taxation year per
     * corporation, and the second year reads the first year's group agreement as fixed outside associates):
     * second-in-year members run first if any is a payer to a first-in-year member, otherwise first-in-year
     * members run first.
     */
    List<Corporation> splitSecondInYear(List<Corporation> cohort, Year y) {
        if (cohort.size() <= 1) {
            return cohort;
        }
        var first = new ArrayList<Corporation>();
        var second = new ArrayList<Corporation>();
        for (var c : cohort) {
            if (reworks.hasFiled(y, c.getId())) {
                second.add(c);
            } else {
                first.add(c);
            }
        }
        if (first.isEmpty() || second.isEmpty()) {
            return cohort;
        }
        for (var s : second) {
            var holders = graph.holders(s.getId());
            for (var f : first) {
                if (holders.contains(f.getId())) {
                    return second;
                }
            }
        }
        return first;
    }

    /**
     * Inputs to {@link #closeCohort(CohortInputs)}.
     *
     * @param cohort the corporations, in the plan's order
     * @param payersFirst the same, payers first
     * @param flows the household year's flows, its pool dividends among them, each member taking those dated in its
     *     taxation year
     * @param paid each corporation's payroll of each calendar year its taxation year's days touch
     * @param endsOn a year past the plan's end that a wind-up ends: the run stops before that day, its taxation
     *     year's last
     */
    @Builder(toBuilder = true)
    record CohortInputs(
            Year year,

            @SharedMutable("transient read-once parameter record")
            List<Corporation> cohort,

            @SharedMutable("transient read-once parameter record")
            List<Corporation> payersFirst,

            @SharedMutable("transient read-once parameter record")
            List<CorporateFlow.Scheduled> flows,

            Function<CorporationId, Map<Year, CorporatePayrolls.Paid>> paid,
            boolean opened,
            LoansNotRepaid loansNotRepaid,
            @Nullable LocalDate endsOn) {
        CohortInputs {
            requireNonNull(year);
            requireNonNull(cohort);
            requireNonNull(payersFirst);
            requireNonNull(flows);
            requireNonNull(paid);
            requireNonNull(loansNotRepaid);
        }
    }

    /**
     * Runs the taxation years of the corporations given, which end together, from their opening (their open years
     * where {@code opened}, else from their start) through their rounds to their returns filed and their states
     * closed.
     */
    ClosedCohort closeCohort(CohortInputs inputs) {
        var y = inputs.year();
        var cohort = inputs.cohort();
        var payersFirst = inputs.payersFirst();
        var flows = inputs.flows();
        var paid = inputs.paid();
        var opened = inputs.opened();
        var loansNotRepaid = inputs.loansNotRepaid();
        var endsOn = inputs.endsOn();
        // A year starting after the wind-up's day has none of its days by then; one starting on the wind-up's day
        // itself is a one-day final taxation year (e.g. a June 30 corporation winding up July 1).
        var corporations = endsOn == null
                ? cohort
                : cohort.stream()
                        .filter(c -> !c.taxYearContaining(endsOn).start().isAfter(endsOn))
                        .toList();
        var order = endsOn == null
                ? payersFirst
                : payersFirst.stream().filter(corporations::contains).toList();
        var open = openYears(corporations, flows, paid, opened, endsOn);
        var ownCapital = withOwnCapital(corporations, open);
        var across = acrossYearEnds.across(y, corporations, open, flows);
        var counterparties = new CohortCounterparties(open, across);
        var settled = new CohortRounds(y, corporations, order, open, counterparties, endsOn, ownCapital, this).run();
        finalThroughYearEnd(y, corporations, order, open, counterparties);
        return new Filing(y, corporations, order, open, across, counterparties, settled, endsOn, loansNotRepaid)
                .close();
    }

    /**
     * Each member's year opened: its year open in step with the household where {@code opened}; else the one kept
     * open apart from it or begun early for a holder's close, or opened from its start.
     */
    private Map<CorporationId, OpenCorporateYear> openYears(
            List<Corporation> corporations,
            List<CorporateFlow.Scheduled> flows,
            Function<CorporationId, Map<Year, CorporatePayrolls.Paid>> paid,
            boolean opened,
            @Nullable LocalDate endsOn) {
        var open = new LinkedHashMap<CorporationId, OpenCorporateYear>();
        for (var c : corporations) {
            if (opened) {
                var year = yearsOpen.get(c.getId());
                yearsOpen.take(c.getId());
                var own = TaxationYears.datedIn(year.taxYear(), year.withCarried(flows));
                open.put(c.getId(), year.prepared().open(TrustPayoutsByDate.withoutTrustPayouts(own), year.advanced()));
                continue;
            }
            var taxYear = endsOn != null ? c.taxYearContaining(endsOn) : yearsOpen.apartYear(c.getId());
            var kept = endsOn == null ? yearsOpen.find(c.getId()) : null;
            if (kept != null && kept.taxYear().equals(taxYear)) {
                // Apart from the household, prepared as the calendar year before ended and valued then (one begun
                // before that for a holder closing earlier, runThrough, was kept from there).
                yearsOpen.take(c.getId());
                open.put(
                        c.getId(),
                        kept.prepared().open(TaxationYears.datedIn(taxYear, kept.withCarried(flows)), kept.advanced()));
                continue;
            }
            var begun = yearsOpen.takeBegun(c.getId());
            if (endsOn == null && begun != null && begun.taxYear().equals(taxYear)) {
                // Prepared before its close for a holder closing earlier (runThrough): opened from that, with the
                // payrolls decided since.
                paid.apply(c.getId()).values().forEach(begun.prepared()::paid);
                open.put(c.getId(), begun.prepared().open(TaxationYears.datedIn(taxYear, flows), null));
                continue;
            }
            open.put(
                    c.getId(),
                    getRequired(states, c.getId())
                            .prepare(CorporationState.PrepareInputs.builder()
                                    .taxYear(taxYear)
                                    .timeline(timeline)
                                    .market(market)
                                    .corporateHst(hst)
                                    .hstAssociates(threshold -> taxationYears.associatesInThreshold(c, threshold))
                                    .paid(paid.apply(c.getId()))
                                    .instalmentsCache(instalmentsCache)
                                    .endsOn(endsOn)
                                    .build())
                            .open(TaxationYears.datedIn(taxYear, flows), null));
        }
        return open;
    }

    /**
     * Those associated last year and not this year: each one's own taxable capital for this year grinds its business
     * limit (s. 125(5.1)(a)(ii)), the year end's, which the year's tax moves.
     */
    private Set<CorporationId> withOwnCapital(
            List<Corporation> corporations, Map<CorporationId, OpenCorporateYear> open) {
        var ownCapital = new HashSet<CorporationId>();
        for (var c : corporations) {
            var id = c.getId();
            if (associations.groupOf(id, getRequired(open, id).taxYear()).isEmpty()
                    && getRequired(open, id).balances().opening().isAssociated()) {
                ownCapital.add(id);
            }
        }
        return ownCapital;
    }

    /** What the loans and the trusts' payouts hold through the cohort's year end is final from here. */
    private void finalThroughYearEnd(
            Year y,
            List<Corporation> corporations,
            List<Corporation> order,
            Map<CorporationId, OpenCorporateYear> open,
            Counterparties counterparties) {
        var closingYears = new LinkedHashMap<CorporationId, TaxYear>(corporations.size());
        for (var c : corporations) {
            closingYears.put(c.getId(), getRequired(open, c.getId()).taxYear());
        }
        loanBook.closeYears(closingYears);
        yearsOpen.refreshOpenLoanFlows();
        if (trustPayouts.paysAny()) {
            payoutsByDate.closeTrustPayouts(y, order, open, counterparties);
        }
    }

    /**
     * A cohort's years as its rounds settled them, filed and closed: the request filed and its members' returns, which
     * each step moves (a loss carried back, the year-end balance sheets), and the rows the close makes of them.
     */
    private final class Filing {
        private final Year y;
        private final List<Corporation> corporations;
        private final List<Corporation> order;
        private final Map<CorporationId, OpenCorporateYear> open;
        private final CohortCounterparties.@Nullable Across across;
        private final Counterparties counterparties;
        private final Solved<CohortRounds.Computed> settled;
        private final @Nullable LocalDate endsOn;
        private final LoansNotRepaid loansNotRepaid;
        /** The calculator's answers as the rounds settled them, a closing's wind-up among them. */
        private final Map<CorporationId, CorporateTax> answered;
        /** Each member's return: as settled, then as its loss carried back files it. */
        private final Map<CorporationId, CorporateTax> taxes = new LinkedHashMap<>();
        /** The members closing a second taxation year in the calendar year, filed apart from the first's. */
        private final Set<CorporationId> secondInYearIds = new HashSet<>();

        private final boolean allSecondInYear;
        private CorporateTaxRequest request;
        private final Map<CorporationId, CorporationState.CarriedBack> carriedFrom = new HashMap<>();
        private final Map<CorporationId, CorporateYear> byId = new LinkedHashMap<>();
        private final Map<CorporationId, List<CorporateFlow>> booked = new LinkedHashMap<>();
        private final Map<CorporationId, List<CorporateFlow>> taxPayments = new LinkedHashMap<>();
        private final Map<CorporationId, List<Retyped>> retyped = new LinkedHashMap<>();
        private final List<Warning> warnings = new ArrayList<>();

        Filing(
                Year y,
                List<Corporation> corporations,
                List<Corporation> order,
                Map<CorporationId, OpenCorporateYear> open,
                CohortCounterparties.@Nullable Across across,
                Counterparties counterparties,
                Solved<CohortRounds.Computed> settled,
                @Nullable LocalDate endsOn,
                LoansNotRepaid loansNotRepaid) {
            this.y = y;
            this.corporations = corporations;
            this.order = order;
            this.open = open;
            this.across = across;
            this.counterparties = counterparties;
            this.settled = settled;
            this.endsOn = endsOn;
            this.loansNotRepaid = loansNotRepaid;
            // A closing corporation's row shows what it paid up among its dividends paid and capital returned.
            answered = settled.value().response().corporations();
            answered.forEach((id, tax) -> taxes.put(id, tax.withoutWindUp()));
            request = CorporateTaxRequests.filed(
                    settled.value().request(),
                    open,
                    counterparties,
                    settled.value().response());
            for (var c : corporations) {
                if (reworks.hasFiled(y, c.getId())) {
                    secondInYearIds.add(c.getId());
                }
            }
            allSecondInYear = !secondInYearIds.isEmpty() && secondInYearIds.size() == corporations.size();
        }

        ClosedCohort close() {
            if (!settled.convergence().settled()) {
                warnings.add(Solver.CORPORATE_TAX.notSettled(
                        y, corporations.stream().map(Corporation::getId).toList(), settled.convergence()));
            }
            refuseWithoutLastYearsTaxableIncome(request, taxes);
            fileAsSettled();
            carryLossesBack();
            keepForTheNextRun();
            closeStates();
            passLossesToParents();
            fileWithBalanceSheets();
            return reassessedAcross();
        }

        /**
         * The members' rows filed as settled: a second-in-year member's kept out of the calendar year's request, so
         * its first year's row stands while its loss is carried back, and filed apart in the plan's years.
         */
        private void fileAsSettled() {
            var taxYears = new LinkedHashMap<CorporationId, TaxYear>();
            open.forEach((id, o) -> taxYears.put(id, o.taxYear()));
            if (!allSecondInYear) {
                var toFile = secondInYearIds.isEmpty()
                        ? request
                        : request.withCorporations(request.getCorporations().stream()
                                .filter(r -> !secondInYearIds.contains(r.getId()))
                                .toList());
                reworks.file(y, toFile);
                if (secondInYearIds.isEmpty()) {
                    reworks.file(taxYears, settled.value().cdaDays());
                } else {
                    var daysToFile = new LinkedHashMap<CorporationId, CapitalDividendAccountDays>();
                    settled.value().cdaDays().forEach((id, d) -> {
                        if (!secondInYearIds.contains(id)) {
                            daysToFile.put(id, d);
                        }
                    });
                    reworks.file(taxYears, daysToFile);
                }
            }
            if (endsOn == null && !secondInYearIds.isEmpty()) {
                reworks.fileSecondYear(
                        y, secondInYearIds, request, taxYears, settled.value().cdaDays());
            }
        }

        /**
         * Each member's loss carried back (s. 111(1)(a), (b)), and its return filed again with it: the loss year's
         * Schedule 4 request, which its closing losses are after, and Schedule 53 Part 2 (its GRIP loses B, line 560,
         * and its eligible dividends are designated against what's left).
         */
        private void carryLossesBack() {
            var askedOverlay = settled.value().request();
            for (var c : corporations) {
                var id = c.getId();
                var lossTaxYear = getRequired(open, id).taxYear();
                var carried = reworks.carryBack(
                        lossTaxYear,
                        id,
                        getRequired(taxes, id),
                        askedOverlay,
                        (other, change) ->
                                reassessmentsAcross.onCarryBackOtherMoved(y, open, corporations, other, change));
                reworks.carriedBack(lossTaxYear, id, carried.notional());
                carriedFrom.put(id, carried);
            }
            var losingFirst = corporations.stream()
                    .map(Corporation::getId)
                    .filter(id -> !secondInYearIds.contains(id)
                            && reworks.carriedBack(getRequired(open, id).taxYear(), id))
                    .toList();
            var losingSecond = corporations.stream()
                    .map(Corporation::getId)
                    .filter(id -> secondInYearIds.contains(id)
                            && reworks.carriedBack(getRequired(open, id).taxYear(), id))
                    .toList();
            if (!losingFirst.isEmpty() || !losingSecond.isEmpty()) {
                request = reworks.withFutureTaxConsequences(y, request);
                var taxYears = new LinkedHashMap<CorporationId, TaxYear>();
                open.forEach((id, o) -> taxYears.put(id, o.taxYear()));
                if (!losingFirst.isEmpty()) {
                    var toFile = secondInYearIds.isEmpty()
                            ? request
                            : request.withCorporations(request.getCorporations().stream()
                                    .filter(r -> !secondInYearIds.contains(r.getId()))
                                    .toList());
                    reworks.file(y, toFile);
                }
                if (!losingSecond.isEmpty() && endsOn == null) {
                    reworks.fileSecondYear(
                            y,
                            secondInYearIds,
                            request,
                            taxYears,
                            settled.value().cdaDays());
                }
                var refilled = CorporateTaxRequests.withAcross(request, askedOverlay);
                var filed = taxCache.answer(refilled).corporations();
                losingFirst.forEach(id -> taxes.put(id, getRequired(filed, id).withoutWindUp()));
                losingSecond.forEach(id -> taxes.put(id, getRequired(filed, id).withoutWindUp()));
            }
        }

        /**
         * What only the year's end finds of each day's CDA, kept for the next run's quotes: the losses an acquisition
         * after a day denies, a reassessment's since among them, and the subsidiaries wound up into it.
         */
        private void keepForTheNextRun() {
            for (var c : corporations) {
                var id = c.getId();
                var openTaxYear = getRequired(open, id).taxYear();
                elections.filed(
                        id,
                        openTaxYear,
                        LastRunPools.FoundLater.builder()
                                .lossesDenied(getRequired(open, id).run().superficialLossesByDay())
                                .woundUp(request.getCorporations().stream()
                                        .filter(r -> r.getId().equals(id))
                                        .flatMap(r -> r.getReceivedOnWindingUp().stream())
                                        .toList())
                                .build());
                var prior = getRequired(states, id)
                        .closedContaining(openTaxYear.start().minusDays(1));
                if (prior != null) {
                    reworks.superficialGainsByDay(prior.taxYear(), id)
                            .ifPresent(more ->
                                    elections.reassessed(id, prior.taxYear().endsIn(), more));
                }
            }
        }

        /** Each member's state closed on its return, its row and what its year booked kept for the cohort. */
        private void closeStates() {
            for (var c : corporations) {
                var year = getRequired(open, c.getId());
                var carried = getRequired(carriedFrom, c.getId());
                var tax = getRequired(taxes, c.getId());
                var state = getRequired(states, c.getId());
                var windUp = getRequired(answered, c.getId()).windUp();
                byId.put(
                        c.getId(),
                        state.close(
                                y,
                                year,
                                tax,
                                windUp,
                                carried,
                                reassessmentsAcross.byPayers(year.taxYear(), c.getId())));
                if (endsOn == null && state.closes().isAfter(year.taxYear().end())) {
                    var regularNext = c.taxYearAfter(year.taxYear());
                    var next = taxationYears.filedTaxYear(c.getId(), regularNext);
                    elections.openedWith(c.getId(), next, DividendRoom.openingOf(c, state));
                }
                booked.put(c.getId(), year.booked());
                taxPayments.put(c.getId(), year.settledKey().taxPayments());
                if (!year.retyped().isEmpty()) {
                    retyped.put(c.getId(), year.retyped());
                }
                warnings.addAll(CorporateWarnings.of(y, c, year, tax, loansNotRepaid));
            }
        }

        /**
         * A subsidiary wound up into its parent (s. 88(1)) leaves it its losses carried forward (s. 88(1.1), (1.2)),
         * which the parent's next opening carries (its woundUpSubsidiaries): its row shows none left, and a rework of
         * its years moves the parent's.
         */
        private void passLossesToParents() {
            for (var c : order) {
                var taxYear = getRequired(open, c.getId()).taxYear();
                var closing = events.findClosing(c.getId()).filter(taxYear::contains);
                closing.ifPresent(day -> Optional.ofNullable(
                                getRequired(answered, c.getId()).getWindUp().parentId())
                        .ifPresent(parent -> {
                            var subsidiary = getRequired(states, c.getId());
                            subsidiary.passLosses(getRequired(states, parent), day);
                            byId.put(
                                    c.getId(),
                                    getRequired(byId, c.getId())
                                            .withNextOpening(
                                                    subsidiary.balances().requestOpening()));
                        }));
            }
        }

        /** The request filed again with the members' year-end balance sheets ({@link #withBalanceSheets}). */
        private void fileWithBalanceSheets() {
            request = withBalanceSheets(request, settled.value().request(), byId);
            var taxYears = new LinkedHashMap<CorporationId, TaxYear>();
            open.forEach((id, o) -> taxYears.put(id, o.taxYear()));
            // In post-plan runToFinalYear (endsOn != null), ShareValues reads ranTo.taxRequest() for each
            // corporation's wind-up-day taxation year, so after carry-backs complete the final wind-up cohort replaces
            // its earlier row on the post-plan clone.
            if (endsOn != null) {
                reworks.file(y, request);
                reworks.file(taxYears, settled.value().cdaDays());
            } else {
                if (!allSecondInYear) {
                    var toFile = secondInYearIds.isEmpty()
                            ? request
                            : request.withCorporations(request.getCorporations().stream()
                                    .filter(r -> !secondInYearIds.contains(r.getId()))
                                    .toList());
                    reworks.file(y, toFile);
                }
                if (!secondInYearIds.isEmpty()) {
                    reworks.fileSecondYear(
                            y,
                            secondInYearIds,
                            request,
                            taxYears,
                            settled.value().cdaDays());
                }
            }
        }

        /**
         * The cohort closed, with what its close reassesses across year ends: the group's agreement first (the earlier
         * members' returns as the calendar year's request now answers them), then each member closing as a payer: a
         * holder's reassessment for its figures is measured from the calendar year's request as the agreement left it,
         * so neither counts the other's change.
         */
        private ClosedCohort reassessedAcross() {
            var filedAcross = filedAcross(settled.value().request(), counterparties);
            var groupReassessment =
                    filedAcross.isEmpty() ? null : reassessmentsAcross.reassessGroupAcross(y, filedAcross, taxes);
            var reassessedAcross = groupReassessment == null
                    ? Map.<CorporationId, ClosedCohort.ReassessedAcross>of()
                    : groupReassessment.reassessed();
            var nextYearBusinessLimits = groupReassessment == null
                    ? Map.<CorporationId, Money>of()
                    : groupReassessment.nextYearBusinessLimits();
            var holderReassessed = new ArrayList<CorporationsYear.HolderReassessed>();
            if (groupReassessment != null) {
                holderReassessed.addAll(groupReassessment.holders());
            }
            if (across != null) {
                reassessmentsAcross.filedOnOpenPayers(across, open);
            }
            if (trustPayouts.paysAny()) {
                reassessmentsAcross.filedOnOpenTrustPayers(request, open);
            }
            holderReassessed.addAll(reassessmentsAcross.reassessHoldersAcross(y, corporations));
            var cohortFiled = allSecondInYear
                    ? CorporateTaxRequests.withAcross(request, settled.value().request())
                    : request;
            return ClosedCohort.builder()
                    .filedAcross(filedAcross)
                    .reassessedAcross(reassessedAcross)
                    .nextYearBusinessLimits(nextYearBusinessLimits)
                    .holderReassessedAcross(holderReassessed)
                    .corporations(byId)
                    .booked(booked)
                    .taxPayments(taxPayments)
                    .retyped(retyped)
                    .warnings(warnings)
                    .filedRequest(cohortFiled)
                    .askedRequest(CorporateTaxRequests.asAsked(
                            cohortFiled, settled.value().request()))
                    .capitalDividendsPastCda(settled.value().pastCda())
                    .beforeClosing(beforeClosing(open, counterparties))
                    .build();
        }
    }

    /**
     * At an associated group's last close of the calendar year, the rows of the cohort's request that are another
     * cohort's member's as it filed earlier in the calendar year (CorporateTaxRequests.filedAcross). None where
     * the request holds none: a group with a member still to close, or no group across year ends.
     *
     * @param asked the cohort's request as its rounds settled it
     */
    private static List<CorporateTaxYear> filedAcross(CorporateTaxRequest asked, Counterparties counterparties) {
        return asked.getCorporations().stream()
                .filter(row -> counterparties.filedRow(row.getId()).isPresent())
                .toList();
    }

    /**
     * Each corporation closing on the year's last day as it stood before its closing, with what it paid up to each
     * of the plan's corporations holding it and their gains on shares of the year (CorporationsYear.BeforeClosing).
     */
    private Map<CorporationId, CorporationsYear.BeforeClosing> beforeClosing(
            Map<CorporationId, OpenCorporateYear> open, Counterparties counterparties) {
        var stood = new LinkedHashMap<CorporationId, CorporationsYear.BeforeClosing>();
        var corporations = this.corporations.stream()
                .filter(c -> open.containsKey(c.getId()))
                .toList();
        for (var c : corporations) {
            var year = getRequired(open, c.getId());
            if (!year.run().closedAtItsEnd()) {
                continue;
            }
            var paidUp = new LinkedHashMap<CorporationId, List<CorporateFlow>>();
            for (var holder : corporations) {
                var notPaidUp = Collections.newSetFromMap(new IdentityHashMap<CorporateFlow, Boolean>());
                notPaidUp.addAll(year.paidButPaidUpTo(holder.getId()));
                var flows = year.paidTo(holder.getId()).stream()
                        .filter(f -> !notPaidUp.contains(f))
                        .toList();
                if (!flows.isEmpty()) {
                    paidUp.put(holder.getId(), flows);
                }
            }
            var holdersSharesGains = new LinkedHashMap<CorporationId, Money>();
            paidUp.keySet().forEach(holder -> holdersSharesGains.put(holder, counterparties.sharesGains(holder)));
            var before = year.run().beforeClosing(paidUp, holdersSharesGains);
            if (before != null) {
                stood.put(c.getId(), before);
            }
        }
        return stood;
    }

    /**
     * The year-end balance sheet, whose taxable capital (s. 181.2, Schedule 33) next year's limit is ground by (s.
     * 125(5.1)(a)), which the year's rounds settle: the calculator's next year's business limit on it, one more
     * call a year, and the year's row its Schedule 33. Where a year ends on another day than December 31, the call
     * holds the cohort's groups' members outside it as the rounds' request did ({@code asked}:
     * CorporateTaxRequests.withAcross), which the request filed leaves to their own closes: without them a
     * member's group is itself alone, and the payer of its s. 129(6) interest no associate the request holds.
     *
     * @param asked the request the cohort's last round asked
     */
    private CorporateTaxRequest withBalanceSheets(
            CorporateTaxRequest request, CorporateTaxRequest asked, Map<CorporationId, CorporateYear> rows) {
        var closed = request.withCorporations(request.getCorporations().stream()
                .map(c -> c.withBalanceSheet(
                        getRequired(states, c.getId()).balances().balanceSheet()))
                .toList());
        var atYearEnd =
                taxCache.answer(CorporateTaxRequests.withAcross(closed, asked)).corporations();
        rows.replaceAll((id, row) -> row.withTax(row.tax()
                .withNextYearBusinessLimit(getRequired(atYearEnd, id).nextYearBusinessLimit())
                .withSchedule33(getRequired(atYearEnd, id).schedule33())));
        return closed;
    }

    /**
     * A plan's corporation whose opening leaves out last year's taxable income where its first year's small-CCPC
     * test reads it (s. 157(1.2)(a)), as the calculator refuses it: the projection never reads it as not known.
     * Later years' openings are the returns', which give it.
     */
    private void refuseWithoutLastYearsTaxableIncome(
            CorporateTaxRequest request, Map<CorporationId, CorporateTax> taxes) {
        var errors = new ArrayList<ValidationError>();
        for (var c : request.getCorporations()) {
            var planned = corporations.stream()
                    .filter(p -> p.getId().equals(c.getId()))
                    .findFirst()
                    .orElseThrow();
            if (c.needsLastYearsTaxableIncome(
                    planned.findInstalments().orElse(null),
                    getRequired(taxes, c.getId()).payments())) {
                errors.add(ValidationError.of(
                        "corporations[" + corporations.indexOf(planned) + "].opening.taxableIncome",
                        "must be given: s. 157(1.2)(a) reads the preceding year's taxable income"));
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    @Override
    public Money receiveTrustPayouts(
            List<Corporation> order, Map<CorporationId, OpenCorporateYear> open, Counterparties counterparties) {
        return payoutsByDate.receiveTrustPayouts(order, open, counterparties);
    }

    @Override
    public boolean drawsOnGrip(CorporationId id, Year y) {
        return room.drawsOnGrip(id, y);
    }

    @Override
    public Money reassessedAcrossOwing(CorporationId id) {
        return reassessmentsAcross.reassessedAcrossOwing(id);
    }

    @Override
    public void holderReassessedAcross(
            CorporationId holderId, TaxYear holderTaxYear, CorporationState.ByPayers change) {
        reassessmentsAcross.holderReassessedAcross(holderId, holderTaxYear, change);
    }

    @Override
    public void reopenedAcross(CorporationId id, TaxYear taxYear) {
        reassessmentsAcross.reopenedAcross(id, taxYear);
    }

    @Override
    public Set<CorporationId> withAssociates(CorporationId id, Year y) {
        var group = associations.groupOf(id, taxationYears.taxYear(id, y));
        var with = new LinkedHashSet<CorporationId>();
        with.add(id);
        group.ifPresent(g -> corporations.stream()
                .map(Corporation::getId)
                .filter(other -> associations
                        .groupOf(other, taxationYears.taxYear(id, y))
                        .filter(g::equals)
                        .isPresent())
                .forEach(with::add));
        return with;
    }

    /**
     * Those whose losses carried back can move what one of these owes at the year's end: they and their payers
     * through any chain of holdings (s. 186(1)(b)). An associate's can't: the group's business limit is shared by
     * business income, which a loss deducted doesn't move, and its grinds read the openings (last year's adjusted
     * aggregate investment income and taxable capital, s. 125(5.1)), which the carry-back's rework leaves as they
     * are.
     */
    @Override
    public Set<CorporationId> reaching(Set<CorporationId> sheets) {
        var reach = new LinkedHashSet<>(sheets);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (var c : corporations) {
                if (!reach.contains(c.getId())
                        && graph.holders(c.getId()).stream().anyMatch(reach::contains)) {
                    grew |= reach.add(c.getId());
                }
            }
        }
        return reach;
    }

    @Override
    public CohortRounds.Computed computed(
            Year y, Map<CorporationId, OpenCorporateYear> open, Counterparties counterparties) {
        // The cohort's: every corporation of the year where its years all end December 31.
        var corporations = taxationYears.corporationsIn(y);
        if (corporations.size() != open.size()) {
            corporations = corporations.stream()
                    .filter(c -> open.containsKey(c.getId()))
                    .toList();
        }
        var cdaDays = CorporateTaxRequests.cdaDays(corporations, open, counterparties, graph);
        var request = requestBuilder
                .request(y, corporations, open, counterparties, cdaDays)
                .withLawChanges(lawChanges);
        var response = CorporateTaxRequests.cohortsOwn(taxCache.answer(request), open);
        var pastCda = new LinkedHashMap<CorporationId, Map<LocalDate, Money>>();
        response.corporations()
                .forEach((id, tax) ->
                        pastCda.put(id, CapitalDividendAccountDays.past(tax.excessCapitalDividendsByDay())));
        return CohortRounds.Computed.builder()
                .request(request)
                .response(response)
                .cdaDays(cdaDays)
                .pastCda(pastCda)
                .build();
    }

    @Override
    public Map<CorporationId, CorporateTax> closedWindUps() {
        var closed = new LinkedHashMap<CorporationId, CorporateTax>();
        states.forEach((id, state) -> {
            var last = state.lastClosed();
            if (last != null && last.windUp() != null) {
                closed.put(id, last.assessed().withWindUp(last.windUp()));
            }
        });
        return closed;
    }

    @Override
    public CorporationState state(CorporationId id) {
        return getRequired(states, id);
    }

    @Override
    public InterCorporateLoanBook loanBook() {
        return loanBook;
    }

    @Override
    public CorporateReworks reworks() {
        return reworks;
    }

    @Override
    public OwnershipGraph graph() {
        return graph;
    }
}
