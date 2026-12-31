package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanId;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanYear;
import com.jagsits.financial.planning.funding.Retyped;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * A year's corporations as projected: their rows, flows and the requests they were worked from.
 *
 * @param booked each row's taxation year's flows, its last settlement round's (calendarBooked: those dated in the year)
 * @param taxRequest the year as filed, the reworks' (its closing corporations' wind-ups gone, what they passed given
 *     on each parent); none without corporations
 * @param askedRequest the year as asked, its wind-ups in it: the one a caller can send; none without corporations
 * @param secondYearTaxRequests each second-in-year cohort's request as filed when a corporation closes a second
 *     taxation year ending in this calendar year (ITA s. 125(5)(a), 249(1.1)); empty otherwise
 * @param secondYearAskedRequests each second-in-year cohort's request as asked, with its wind-ups; empty otherwise
 * @param netTaxAsFiled the corporations' net tax as their returns were filed (a row may show its return reworked since)
 * @param capitalDividendsPastCda corporationId → the day its capital dividends became payable → what of them was past
 *     its CDA then (ITA s. 83(2)(a)); empty for a corporation with none past it
 * @param asClosed the rows as the year closed, where they show its returns reassessed since (null: they're those)
 * @param notAtArmsLength each corporation's persons it doesn't deal with at arm's length in the year
 *     (Associations.notAtArmsLengthPersons)
 * @param nextYearNotAtArmsLength each corporation's persons it doesn't deal with at arm's length in the next year, the
 *     year of a wind-up the day after this one (s. 88(1), s. 186(4): the holdings after the year's deaths)
 * @param dividendsOnShares payer → each corporate holder → what s. 112(3)(b) counts against its loss on the payer's
 *     shares, were they disposed of the next day
 * @param beforeClosing each corporation closing on the year's last day, as it stood before its closing sold what it
 *     held and paid it up (a death that day values its shares as they stood immediately before it, s. 70(5)(a))
 * @param taxPayments each corporation's tax payments as its year settled them
 * @param retyped corporationId → what of the household's capital dividends drawn each day its rounds paid taxable
 *     instead, the CDA immediately before them being less (s. 83(2)(a)), by holder; none for one with none
 * @param interCorporateLoans each inter-corporate loan's calendar-year activity and balances
 * @param reassessedAcross corporationId → what its return for its taxation year ending in the year, filed at its own
 *     year end, changed by as reassessed on the associated group's agreement as the calendar year's last member filed
 *     it (s. 125(3); CorporateReworks.reassessGroupAcross): its row shows the return as reassessed; none where it filed
 *     on that agreement already, and none while every year ends December 31
 * @param holderReassessedAcross provisional holder returns filed on a payer's open year or provisional group agreement
 *     across year ends that were reassessed when the payer's year closed in this calendar year (s. 186(1)(b)), keyed
 *     by each holder's reassessed taxation year; empty while every year ends December 31
 * @param valued each corporation whose taxation year is open at the year's December 31 (a year ending on another day),
 *     valued as it stood that day ({@link Valued}); none while every taxation year ends December 31
 * @param notValued each such corporation the run doesn't value yet, with why (the slice that builds it): reading the
 *     year's December 31 ({@link #atYearEnd}, {@link #calendarBooked}) throws it
 * @param filedClosing closing rows as originally filed before a post-close adjustment, where any differed (null: same)
 */
@With
@Builder(toBuilder = true)
public record CorporationsYear(
        Year year,
        Map<CorporationId, CorporateYear> corporations,
        Map<CorporationId, List<CorporateFlow>> booked,
        List<Warning> warnings,
        @Nullable CorporateTaxRequest taxRequest,
        @Nullable CorporateTaxRequest askedRequest,
        List<CorporateTaxRequest> secondYearTaxRequests,
        List<CorporateTaxRequest> secondYearAskedRequests,
        Money netTaxAsFiled,
        Map<CorporationId, Map<LocalDate, Money>> capitalDividendsPastCda,
        @Nullable Map<CorporationId, CorporateYear> asClosed,
        Map<CorporationId, List<PartyId>> notAtArmsLength,
        Map<CorporationId, List<PartyId>> nextYearNotAtArmsLength,
        Map<CorporationId, Map<CorporationId, OnShares>> dividendsOnShares,
        Map<CorporationId, BeforeClosing> beforeClosing,
        Map<CorporationId, List<CorporateFlow>> taxPayments,
        Map<CorporationId, List<Retyped>> retyped,
        Map<InterCorporateLoanId, InterCorporateLoanYear> interCorporateLoans,
        Map<CorporationId, ReassessmentChange> reassessedAcross,
        List<HolderReassessed> holderReassessedAcross,
        Map<CorporationId, Valued> valued,
        Map<CorporationId, String> notValued,
        @Nullable Map<CorporationId, CorporateYear> filedClosing) {

    public CorporationsYear {
        requireNonNull(year);
        corporations = unmodifiableMap(new LinkedHashMap<>(corporations));
        booked = unmodifiableMap(new LinkedHashMap<>(booked));
        warnings = List.copyOf(warnings);
        secondYearTaxRequests = secondYearTaxRequests == null ? List.of() : List.copyOf(secondYearTaxRequests);
        secondYearAskedRequests = secondYearAskedRequests == null ? List.of() : List.copyOf(secondYearAskedRequests);
        requireNonNull(netTaxAsFiled);
        capitalDividendsPastCda = unmodifiableMap(new LinkedHashMap<>(capitalDividendsPastCda));
        asClosed = asClosed == null ? null : unmodifiableMap(new LinkedHashMap<>(asClosed));
        dividendsOnShares = unmodifiableMap(new LinkedHashMap<>(dividendsOnShares));
        notAtArmsLength = unmodifiableMap(new LinkedHashMap<>(notAtArmsLength));
        nextYearNotAtArmsLength = unmodifiableMap(new LinkedHashMap<>(nextYearNotAtArmsLength));
        beforeClosing = unmodifiableMap(new LinkedHashMap<>(beforeClosing));
        taxPayments = unmodifiableMap(new LinkedHashMap<>(taxPayments));
        var copied = new LinkedHashMap<CorporationId, List<Retyped>>();
        retyped.forEach((id, parts) -> copied.put(id, List.copyOf(parts)));
        retyped = unmodifiableMap(copied);
        interCorporateLoans =
                interCorporateLoans == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(interCorporateLoans));
        reassessedAcross = reassessedAcross == null || reassessedAcross.isEmpty()
                ? Map.of()
                : unmodifiableMap(new LinkedHashMap<>(reassessedAcross));
        holderReassessedAcross = holderReassessedAcross == null || holderReassessedAcross.isEmpty()
                ? List.of()
                : List.copyOf(holderReassessedAcross);
        valued = valued == null || valued.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(valued));
        notValued =
                notValued == null || notValued.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(notValued));
        filedClosing = filedClosing == null ? null : unmodifiableMap(new LinkedHashMap<>(filedClosing));
    }

    /**
     * A holder's return provisionally filed on a payer's open year or provisional group agreement across year ends,
     * reassessed when the payer's year closed in this calendar year (s. 186(1)(b)).
     *
     * @param corporationId the holder whose return was reassessed
     * @param taxYear the holder's reassessed taxation year
     * @param change what the reassessment moved of that return
     */
    @Builder(toBuilder = true)
    public record HolderReassessed(CorporationId corporationId, TaxYear taxYear, ReassessmentChange change) {
        public HolderReassessed {
            requireNonNull(corporationId);
            requireNonNull(taxYear);
            requireNonNull(change);
        }
    }

    /**
     * A corporation whose taxation year is open at the calendar year's December 31, valued as it stood at the end of
     * that day (Owner's question 2, docs/model/corporations.md): its run through the day, less the tax its open year
     * owes on it as the corporate tax calculator works a year ending that day. A valuation, never filed.
     *
     * @param row its row as a close that day would give it: lines 060 and 061 the open year's first day and December
     *     31, its net assets after that tax, its next opening a return for those days would leave
     * @param asked its row of the request the calculator was asked, the year's days through December 31
     * @param booked what its run booked through December 31, the open year's flows so far
     * @param lastYearsTaxOwing what of the row's tax owing and instalments owing is its last year's, not yet paid on
     *     December 31 (a year ending in the months before it), the rest the open year's own; negative, a refund of last
     *     year's not yet received
     */
    @Builder(toBuilder = true)
    public record Valued(
            CorporateYear row, CorporateTaxYear asked, List<CorporateFlow> booked, Money lastYearsTaxOwing) {

        public Valued {
            requireNonNull(row);
            requireNonNull(asked);
            requireNonNull(lastYearsTaxOwing);
            booked = List.copyOf(booked);
        }
    }

    /** Throws for a corporation open at the year's December 31 that the run doesn't value yet. */
    private void requireValued() {
        if (!notValued.isEmpty()) {
            var first = notValued.entrySet().iterator().next();
            throw new IllegalStateException(first.getKey() + " isn't valued on December 31, " + year
                    + ", its taxation year open then: " + first.getValue());
        }
    }

    /** Whether the holder doesn't deal at arm's length with the corporation in the year (s. 251(1)(a), (b)). */
    public boolean notAtArmsLength(PartyId holder, CorporationId corporation) {
        return notAtArmsLengthPersons(corporation).contains(holder);
    }

    /** Those not dealing at arm's length with the corporation in the year (s. 251(1)(a), (b)). */
    public List<PartyId> notAtArmsLengthPersons(CorporationId corporation) {
        return notAtArmsLength.getOrDefault(corporation, List.of());
    }

    /** Those not dealing at arm's length with the corporation in the next year (s. 251(1)(a), (b)). */
    public List<PartyId> nextYearNotAtArmsLengthPersons(CorporationId corporation) {
        return nextYearNotAtArmsLength.getOrDefault(corporation, List.of());
    }

    /**
     * The corporations' flows dated in the calendar year, by corporation: what the household's books read of them (its
     * spending, a trust's receipts, capital returned), where {@link #booked()} is each row's own taxation year's flows
     * (its return's, a payer's elections). The same lists while every taxation year is the calendar year. A corporation
     * whose year is open at December 31: of the year it closed in the calendar year, the flows dated in it, then those
     * its open year's run booked through December 31 ({@link Valued#booked}); one not valued throws.
     */
    public Map<CorporationId, List<CorporateFlow>> calendarBooked() {
        if (valued.isEmpty() && notValued.isEmpty() && allStartInYear()) {
            return booked;
        }
        requireValued();
        var dated = new LinkedHashMap<CorporationId, List<CorporateFlow>>();
        var firstDay = year.atDay(1);
        booked.forEach((id, flows) -> {
            if (!valued.containsKey(id)) {
                var row = corporations.get(id);
                if (row != null
                        && row.earlierYear() == null
                        && !row.taxYearStart().isBefore(firstDay)) {
                    dated.put(id, flows);
                } else {
                    dated.put(
                            id,
                            flows.stream()
                                    .filter(f -> Year.from(f.date()).equals(year))
                                    .toList());
                }
            }
        });
        valued.forEach((id, open) -> {
            var flows = new ArrayList<CorporateFlow>();
            Stream.concat(booked.getOrDefault(id, List.of()).stream(), open.booked().stream())
                    .filter(f -> Year.from(f.date()).equals(year))
                    .forEach(flows::add);
            dated.put(id, List.copyOf(flows));
        });
        return unmodifiableMap(dated);
    }

    private boolean allStartInYear() {
        var firstDay = year.atDay(1);
        for (var row : corporations.values()) {
            if (row.earlierYear() != null || row.taxYearStart().isBefore(firstDay)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Every taxation-year row ending in this calendar year, each corporation's {@code earlierYear} (when two taxation
     * years end in one calendar year) before its later row.
     */
    public Stream<CorporateYear> allRows() {
        return corporations.values().stream()
                .flatMap(c -> c.earlierYear() == null ? Stream.of(c) : Stream.of(c.earlierYear(), c));
    }

    /**
     * The corporations as they stood at the calendar year's December 31, each row its own as of that day (net worth, an
     * estate, share values, freezes, TOSI by value, attribution), where {@link #corporations()} are the taxation years
     * that ended in the year (the returns' figures, the response's rows), and its other parts are the year's. This year
     * itself while every taxation year is the calendar year: each row is its year's, ended that day. A corporation
     * whose year is open that day has its row as valued then ({@link Valued#row}), in place of the year it closed in
     * the calendar year where it closed one; one not valued throws. The view keeps {@link #valued}, so a reader that
     * winds a corporation up from its row (ShareValues) knows the row is of a year still open, and reads its request's
     * row there ({@link Valued#asked}), not the year's.
     */
    public CorporationsYear atYearEnd() {
        if (valued.isEmpty() && notValued.isEmpty()) {
            return this;
        }
        requireValued();
        var rows = new LinkedHashMap<>(corporations);
        valued.forEach((id, open) -> rows.put(id, open.row()));
        Map<CorporationId, CorporateYear> closed = null;
        if (asClosed != null) {
            closed = new LinkedHashMap<>(asClosed);
            for (var open : valued.entrySet()) {
                closed.put(open.getKey(), open.getValue().row());
            }
        }
        return toBuilder()
                .corporations(rows)
                .asClosed(closed)
                .filedClosing(closing())
                .build();
    }

    /** Not a reassessment for a superficial loss a purchase in the 30 days after its year end found (s. 40(3.3)). */
    public Map<CorporationId, CorporateYear> closing() {
        return asClosed == null ? corporations : asClosed;
    }

    /**
     * The rows as closed for the taxation years that actually ended in this calendar year (not overlaid with an open
     * year's December 31 valuation by {@link #atYearEnd}): what a day-after wind-up's associates read under s.
     * 125(5.1)(a)(iii) and (b) E.
     */
    @Override
    public Map<CorporationId, CorporateYear> filedClosing() {
        return filedClosing == null ? closing() : filedClosing;
    }

    public Map<LocalDate, Money> capitalDividendsPastCda(CorporationId id) {
        return capitalDividendsPastCda.getOrDefault(id, Map.of());
    }

    public OnShares dividendsOnShares(CorporationId payer, CorporationId holder) {
        return dividendsOnShares.getOrDefault(payer, Map.of()).getOrDefault(holder, OnShares.NONE);
    }

    /**
     * What s. 112(3)(b) reads against a corporate holder's loss on a payer's shares: its holdings of them by the day it
     * last acquired them (the plan's start, or a closing holder's day: s. 112(3.01)(b), share by share), each with the
     * dividends it received on them in the plan's years through this one and their day's facts for s. 112(3.01); the
     * calculator decides which count. None: none established.
     */
    @Builder(toBuilder = true)
    public record OnShares(List<Subsidiary.Holding> holdings, List<WindUpYear.Holding> byClass) {

        static final OnShares NONE =
                OnShares.builder().holdings(List.of()).byClass(List.of()).build();

        /**
         * @param holdings its holdings by the day it last acquired them, with the dividends on each
         * @param byClass  the same holdings by class, as the payer's wind-up lists them: each with its class, shares,
         *                 cost, the dividends received on them before the plan and the plan's own
         */
        public OnShares {
            holdings = List.copyOf(holdings);
            byClass = List.copyOf(byClass);
        }
    }

    /**
     * A corporation closing on the year's last day as it stood at the end of that day before its closing: what its
     * closing sold (its investments, their cost) and the year's capital gains without that sale (Schedule 6 line 890
     * outside T5 box 18 and its parts, in the year's request as asked), its gain on the sale (a capital dividend
     * account day's), and what it paid up to each corporate holder on its winding-up, as booked (its dividends, capital
     * returned and the holder's shares disposed of), with each such holder's gains on shares disposed of in the year as
     * booked, the row of Schedule 6 Part 1 its return writes them on in dollars (this closing's among them).
     */
    @Builder(toBuilder = true)
    public record BeforeClosing(
            LocalDate day,
            Money investments,
            Money investmentsCostBase,
            Money capitalGains,
            T2Schedule6Parts schedule6,
            Money gainOnSale,
            Map<CorporationId, List<CorporateFlow>> paidUp,
            Map<CorporationId, Money> holdersSharesGains) {

        public BeforeClosing {
            requireNonNull(day);
            requireNonNull(investments);
            requireNonNull(investmentsCostBase);
            requireNonNull(capitalGains);
            requireNonNull(schedule6);
            requireNonNull(gainOnSale);
            paidUp = unmodifiableMap(new LinkedHashMap<>(paidUp));
            holdersSharesGains = unmodifiableMap(new LinkedHashMap<>(holdersSharesGains));
        }
    }

    /**
     * The holder's gains on shares disposed of in the year as booked, the Schedule 6 Part 1 row its return writes in
     * dollars, where a corporation closing on the year's last day paid it up; none: none did.
     */
    public Optional<Money> sharesGainsOf(CorporationId holder) {
        return beforeClosing.values().stream()
                .flatMap(closing ->
                        Optional.ofNullable(closing.holdersSharesGains().get(holder)).stream())
                .findFirst();
    }

    /** What the corporations closing on the year's last day paid up to the holder on their winding-up, as booked. */
    public List<CorporateFlow> paidUpTo(CorporationId holder) {
        return beforeClosing.values().stream()
                .flatMap(closing -> closing.paidUp().getOrDefault(holder, List.of()).stream())
                .toList();
    }

    public CorporateYear getCorporation(CorporationId id) {
        return getRequired(corporations, id);
    }
}
