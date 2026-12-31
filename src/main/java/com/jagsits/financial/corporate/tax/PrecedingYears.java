package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CarryBackFilings;
import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.LossesCarriedBack;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.PrecedingFilings.Entry;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Reassessment of a request's {@code precedingYears} for non-capital losses (s. 111(1)(a)) and net capital losses
 * (s. 111(1)(b)) carried back, under s. 152(6)(c): each year carried to and each year after it through the year before
 * the loss year is filed again with its carried-back losses, claims before specified future tax consequences (s. 89(1)
 * "general rate income pool" A, s. 248(1)) and opening RDTOH changes (s. 129(4)).
 */
final class PrecedingYears {

    private PrecedingYears() {}

    /**
     * One run's filings of a request's preceding years, shared between {@code CARRY_BACK}'s search and the pure path's
     * reassessment so a preceding year filed during search is reused on the final pass.
     */
    static final class Session {

        private final Year lossYear;

        /** Each corporation's loss year's last day, which keys the net capital losses it carries back. */
        private final Map<CorporationId, LocalDate> lossYearEnds = new HashMap<>();

        /** Each corporation's taxation years, counted back from its loss year. */
        private final Map<CorporationId, TaxationYears> lossYearsYears = new HashMap<>();

        /** The loss year's inclusion rate by its year (s. 38(a)), its stress case's change read. */
        private final Rate lossYearsRateByYear;

        private final PrecedingFilings<Filing> filings;

        /** By entry, whether its request as last assessed is its request without the losses carried back. */
        private final Map<Entry, Boolean> carriesNothingBack = new HashMap<>();

        Session(
                CorporateTaxRequest request,
                Function<CorporateTaxRequest, CorporateTaxResponse> filer,
                Function<Year, Rate> lawInclusionRate) {
            this.lossYear = request.getYear();
            request.getCorporations().forEach(c -> {
                lossYearEnds.put(c.getId(), c.taxYear(lossYear).end());
                lossYearsYears.put(c.getId(), TaxationYears.of(c, lossYear));
            });
            this.lossYearsRateByYear =
                    request.getLawChanges().capitalGainsInclusionRate(lossYear, lawInclusionRate.apply(lossYear));
            this.filings = new PrecedingFilings<>(request.getPrecedingYears(), request.getLawChanges(), filer);
            filings.asAssessed()
                    .forEach((entry, asAssessed) -> carriesNothingBack.put(
                            entry,
                            asAssessed.getCorporations().stream()
                                    .allMatch(c ->
                                            c.getNonCapitalLossesCarriedBack().isZero()
                                                    && c.getNonCapitalLossesCarriedBackForPartIV()
                                                            .isZero()
                                                    && !c.hasNetCapitalLossesCarriedBack()
                                                    && c.findClaimsBeforeFutureTaxConsequences()
                                                            .isEmpty()
                                                    && c.findAsAssessed().isEmpty())));
        }

        boolean isEmpty() {
            return filings.isEmpty();
        }

        /**
         * Of the loss year's corporations with a net capital loss, the inclusion rate each filed its year at where it
         * isn't the one in force by the year (a year a stress case's change falls inside, at its blended rate): the
         * rate of the loss, C of s. 111(1.1)(a) where it is carried back. None where no change falls inside the year.
         */
        Map<CorporationId, Rate> lossYearsRates(CorporateTaxResponse response) {
            var named = new LinkedHashMap<CorporationId, Rate>();
            response.corporations().forEach((id, tax) -> {
                if (tax.netCapitalLoss().isPositive()
                        && !tax.capitalGainsInclusionRate().equals(lossYearsRateByYear)) {
                    named.put(id, tax.capitalGainsInclusionRate());
                }
            });
            return named;
        }

        /** The inclusion rate of {@code id}'s net capital loss: the one {@code named} gives, else the year's. */
        private Rate lossYearsRate(CorporationId id, Map<CorporationId, Rate> named) {
            return named.getOrDefault(id, lossYearsRateByYear);
        }

        /**
         * The entries filing {@code id}'s three taxation years before its loss year, oldest first, those the request
         * gives: the years its lines 901 to 903 (911 to 913, 951 to 953) reach, third to first (s. 111(1)(a), (b), s.
         * 186(1)(d): "the 3 taxation years immediately preceding"), each counted by its own years.
         */
        List<Entry> precedingYears(CorporationId id) {
            var preceding = new ArrayList<Entry>();
            for (int offset = CarryBackWindow.YEARS; offset >= 1; offset--) {
                target(id, offset).ifPresent(preceding::add);
            }
            return preceding;
        }

        /** Which of {@code id}'s preceding taxation years (1 to 3) {@code earlier} files. */
        int offset(CorporationId id, Entry earlier) {
            var years = getRequired(lossYearsYears, id);
            LocalDate end = filings.yearEnd(earlier, id);
            for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
                if (years.end(offset).equals(end)) {
                    return offset;
                }
            }
            throw new IllegalArgumentException(earlier + " is none of " + id + "'s three preceding taxation years");
        }

        /** The entry filing {@code id}'s preceding taxation year {@code offset} (1 to 3): none where none does. */
        Optional<Entry> target(CorporationId id, int offset) {
            return filings.holding(id, getRequired(lossYearsYears, id).end(offset));
        }

        /** Whether {@code id} filed in any preceding year of this request. */
        boolean filedAny(CorporationId id) {
            return filings.asAssessed().values().stream().anyMatch(py -> files(py, id));
        }

        private static boolean files(CorporateTaxRequest year, CorporationId id) {
            return year.getCorporations().stream().anyMatch(c -> c.getId().equals(id));
        }

        /**
         * Rework {@code earlier} through {@code lossYear - 1} adding {@code loss} of {@code type} carried back for
         * {@code id} on top of {@code state}, returning what {@code earlier} deducted and what the reworked years changed.
         */
        TrialRework reworkThrough(
                Entry earlier, CorporationId id, LossesCarriedBack.Type type, Money loss, State state) {
            var beforeFiled = filing(earlier, state, Map.of(), Map.of(), null);
            var before = filed(beforeFiled).corporations();
            var after = filed(
                            filing(earlier, state, Map.of(id, LossesCarriedBack.of(type, loss)), Map.of(), beforeFiled))
                    .corporations();
            var taxChanges = new LinkedHashMap<CorporationId, Money>();
            Map<CorporationId, ReassessmentChange> change = booked(before, after, taxChanges);
            var openings = new LinkedHashMap<Entry, Map<CorporationId, ReassessmentChange>>();
            for (Entry later : filings.after(earlier)) {
                var opening = change;
                if (filings.get(later).getCorporations().stream().noneMatch(c -> opening.containsKey(c.getId()))) {
                    continue;
                }
                var laterBeforeFiled = filing(later, state, Map.of(), Map.of(), null);
                var laterBefore = filed(laterBeforeFiled).corporations();
                var laterAfter = filed(filing(later, state, Map.of(), opening, laterBeforeFiled))
                        .corporations();
                openings.put(later, CarryBackFilings.reaching(opening, laterBefore.keySet()));
                change = CarryBackFilings.passedOn(
                        opening, laterBefore.keySet(), booked(laterBefore, laterAfter, taxChanges));
            }
            Money used = used(getRequired(before, id), getRequired(after, id), type, getRequired(lossYearEnds, id))
                    .min(loss);
            return TrialRework.builder()
                    .used(used)
                    .saving(taxChanges.getOrDefault(id, Money.ZERO).negate())
                    .openings(openings)
                    .build();
        }

        /**
         * Reassess all preceding years chronologically for the capital carry-backs present on {@code request} (given
         * or chosen), returning the combined tax changes, opening RDTOH changes into {@code lossYear}, Schedule 53 Part
         * 2 prior-year rows, reassessed year summaries (latest first), and tables read.
         */
        Applied reassess(CorporateTaxRequest request, Map<CorporationId, Rate> lossYearsRates) {
            var lossCorporations = new HashMap<CorporationId, CorporateTaxYear>();
            request.getCorporations().forEach(c -> lossCorporations.put(c.getId(), c));
            var byYearAndCorp = new TreeMap<Entry, Map<CorporationId, LossesCarriedBack>>();
            var byYearAndCorpPartIV = new TreeMap<Entry, Map<CorporationId, Money>>();
            for (var c : request.getCorporations()) {
                var cb = c.getClaims().getCarryBack();
                for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
                    var back = LossesCarriedBack.builder()
                            .nonCapital(cb.nonCapitalLosses().get(offset - 1).roundedToDollar())
                            .netCapital(cb.netCapitalLoss(offset, lossYearsRate(c.getId(), lossYearsRates)))
                            .build();
                    var target = target(c.getId(), offset);
                    if (target.isEmpty()) {
                        continue;
                    }
                    if (!back.isNone()) {
                        byYearAndCorp
                                .computeIfAbsent(target.get(), _ -> new LinkedHashMap<>())
                                .put(c.getId(), back);
                    }
                    Money forPartIV =
                            cb.nonCapitalLossesForPartIV().get(offset - 1).roundedToDollar();
                    if (forPartIV.isPositive()) {
                        byYearAndCorpPartIV
                                .computeIfAbsent(target.get(), _ -> new LinkedHashMap<>())
                                .put(c.getId(), forPartIV);
                    }
                }
            }
            if (byYearAndCorp.isEmpty() && byYearAndCorpPartIV.isEmpty()) {
                return Applied.NONE;
            }
            Entry earliest = byYearAndCorp.isEmpty()
                    ? byYearAndCorpPartIV.firstKey()
                    : byYearAndCorpPartIV.isEmpty()
                            ? byYearAndCorp.firstKey()
                            : byYearAndCorp.firstKey().compareTo(byYearAndCorpPartIV.firstKey()) < 0
                                    ? byYearAndCorp.firstKey()
                                    : byYearAndCorpPartIV.firstKey();
            var taxChanges = new LinkedHashMap<CorporationId, Money>();
            var priorYearsByCorp = new LinkedHashMap<CorporationId, List<T2Schedule53PriorYear>>();
            var reassessedYears = new ArrayList<CorporateTaxResponse.ReassessedYear>();
            Map<CorporationId, ReassessmentChange> opening = Map.of();
            TablesUsed tables = TablesUsed.NONE;
            for (Entry y : filings.reworkedFrom(earliest)) {
                var carried = byYearAndCorp.getOrDefault(y, Map.<CorporationId, LossesCarriedBack>of());
                var partIVCarried = byYearAndCorpPartIV.getOrDefault(y, Map.<CorporationId, Money>of());
                var currentOpening = opening;
                boolean anyIncoming =
                        filings.get(y).getCorporations().stream().anyMatch(c -> currentOpening.containsKey(c.getId()));
                if (carried.isEmpty() && partIVCarried.isEmpty() && !anyIncoming) {
                    continue;
                }
                var asAssessed = Filing.Reworked.asAssessed(y);
                var beforeResp = filed(asAssessed);
                var before = beforeResp.corporations();
                var afterResp = filed(filing(y, State.of(lossYearsRates), carried, partIVCarried, opening, asAssessed));
                var after = afterResp.corporations();
                tables = tables.plus(TablesUsed.of(beforeResp.engine().tables()))
                        .plus(TablesUsed.of(afterResp.engine().tables()));
                var yearReassessed = new LinkedHashMap<CorporationId, ReassessmentChange>();
                var yearPrior = new LinkedHashMap<CorporationId, T2Schedule53PriorYear>();
                var yearOpening = new LinkedHashMap<CorporationId, ReassessmentChange>();
                var yearTaxChanges = new LinkedHashMap<CorporationId, CorporateTaxResponse.TaxChange>();
                var yearEnds = new LinkedHashMap<CorporationId, LocalDate>();
                for (var entry : before.entrySet()) {
                    var id = entry.getKey();
                    var filedTax = entry.getValue();
                    var reworked = getRequired(after, id);
                    var reassessed = requireNonNull(reworked.reassessed());
                    taxChanges.merge(id, reassessed.netTax(), Money::plus);
                    if (!reassessed.netTax().isZero()
                            || !reassessed.leavesPools()
                            || !reassessed.grip().isZero()
                            || carried.containsKey(id)
                            || partIVCarried.containsKey(id)) {
                        yearReassessed.put(id, reassessed);
                    }
                    if (!reassessed.leavesPools()) {
                        yearOpening.put(id, reassessed);
                    }
                    var tc = CorporateTaxResponse.TaxChange.between(filedTax, reworked);
                    if (tc.isAny()) {
                        yearTaxChanges.put(id, tc);
                    }
                    if (yearReassessed.containsKey(id)) {
                        yearEnds.put(id, filings.yearEnd(y, id));
                    }
                    if (carried.containsKey(id)) {
                        // Its n-th preceding taxation year (Schedule 53 Part 2's first to third), counted by its own
                        // years from the year's last day: its start may be earlier than the loss year's own count
                        // has it, where the loss year's request doesn't give the year before it ends.
                        int yearsBefore = TaxationYears.of(getRequired(lossCorporations, id), lossYear)
                                .back(filings.yearEnd(y, id));
                        var py = priorYear(filedTax, reworked, yearsBefore);
                        yearPrior.put(id, py);
                        priorYearsByCorp
                                .computeIfAbsent(id, _ -> new ArrayList<>())
                                .add(py);
                    }
                }
                if (!yearReassessed.isEmpty() || !yearTaxChanges.isEmpty()) {
                    reassessedYears.add(CorporateTaxResponse.ReassessedYear.builder()
                            .year(y.year())
                            .taxYearEnds(yearEnds)
                            .corporations(yearReassessed)
                            .priorYears(yearPrior)
                            .openingChanges(CarryBackFilings.reaching(opening, before.keySet()))
                            .taxChanges(yearTaxChanges)
                            .build());
                }
                opening = CarryBackFilings.passedOn(opening, before.keySet(), yearOpening);
            }
            // Latest first: the order the entries were reworked in, reversed.
            Collections.reverse(reassessedYears);
            return Applied.builder()
                    .taxChanges(taxChanges)
                    .openingChanges(opening)
                    .priorYears(priorYearsByCorp)
                    .reassessedYears(reassessedYears)
                    .tables(tables)
                    .build();
        }

        /**
         * Build an initial mutable {@link State} seeded with any capital carry-backs already given on {@code request}
         * so a subsequent search for other corporations sees their effects on the preceding years.
         */
        State seedGiven(CorporateTaxRequest request, Map<CorporationId, Rate> lossYearsRates) {
            var state = State.of(lossYearsRates);
            for (var c : request.getCorporations()) {
                var cb = c.getClaims().getCarryBack();
                for (var type : LossesCarriedBack.Type.values()) {
                    if (type == LossesCarriedBack.Type.NET_CAPITAL ? !cb.isCapitalGiven() : !cb.isNonCapitalGiven()) {
                        continue;
                    }
                    for (int offset = CarryBackWindow.YEARS; offset >= 1; offset--) {
                        Money loss = type == LossesCarriedBack.Type.NET_CAPITAL
                                ? cb.netCapitalLoss(offset, lossYearsRate(c.getId(), lossYearsRates))
                                : cb.nonCapitalLosses().get(offset - 1).roundedToDollar();
                        var target = target(c.getId(), offset);
                        if (loss.isPositive() && target.isPresent()) {
                            var rework = reworkThrough(target.get(), c.getId(), type, loss, state);
                            state.addCarryBack(target.get(), c.getId(), type, loss);
                            state.addOpenings(rework.openings());
                        }
                    }
                }
                for (int offset = CarryBackWindow.YEARS; offset >= 1; offset--) {
                    Money forPartIV =
                            cb.nonCapitalLossesForPartIV().get(offset - 1).roundedToDollar();
                    var found = target(c.getId(), offset);
                    if (forPartIV.isPositive() && found.isPresent()) {
                        Entry target = found.get();
                        var beforeFiled = filing(target, state, Map.of(), Map.of(), Map.of(), null);
                        var before = filed(beforeFiled).corporations();
                        var after = filed(filing(
                                        target, state, Map.of(), Map.of(c.getId(), forPartIV), Map.of(), beforeFiled))
                                .corporations();
                        var taxChanges = new LinkedHashMap<CorporationId, Money>();
                        var change = booked(before, after, taxChanges);
                        var openings = new LinkedHashMap<Entry, Map<CorporationId, ReassessmentChange>>();
                        for (Entry later : filings.after(target)) {
                            var opening = change;
                            if (filings.get(later).getCorporations().stream()
                                    .noneMatch(corp -> opening.containsKey(corp.getId()))) {
                                continue;
                            }
                            var laterBeforeFiled = filing(later, state, Map.of(), Map.of(), Map.of(), null);
                            var laterBefore = filed(laterBeforeFiled).corporations();
                            var laterAfter = filed(filing(later, state, Map.of(), Map.of(), opening, laterBeforeFiled))
                                    .corporations();
                            openings.put(later, CarryBackFilings.reaching(opening, laterBefore.keySet()));
                            change = CarryBackFilings.passedOn(
                                    opening, laterBefore.keySet(), booked(laterBefore, laterAfter, taxChanges));
                        }
                        state.addPartIVCarryBack(target, c.getId(), forPartIV);
                        state.addOpenings(openings);
                    }
                }
            }
            return state;
        }

        private Filing.Reworked filing(
                Entry year,
                State state,
                Map<CorporationId, LossesCarriedBack> extraBack,
                Map<CorporationId, ReassessmentChange> extraOpening,
                Filing.@Nullable Reworked assessed) {
            return filing(year, state, extraBack, Map.of(), extraOpening, assessed);
        }

        /**
         * What a filing of a preceding year adds to the year as last assessed: the losses carried back and the opening
         * RDTOH changes, each corporation's ({@code state}'s and the extras), and the filing it is reassessed from.
         */
        private Filing.Reworked filing(
                Entry year,
                State state,
                Map<CorporationId, LossesCarriedBack> extraBack,
                Map<CorporationId, Money> extraPartIVBack,
                Map<CorporationId, ReassessmentChange> extraOpening,
                Filing.@Nullable Reworked assessed) {
            var back = new HashMap<CorporationId, LossesCarriedBack>();
            var rates = new HashMap<CorporationId, Rate>();
            var partIVBack = new HashMap<CorporationId, Money>();
            var opening = new HashMap<CorporationId, ReassessmentChange>();
            for (var c : filings.get(year).getCorporations()) {
                var id = c.getId();
                var addedBack = state.carriedBack(year, id).plus(extraBack.getOrDefault(id, LossesCarriedBack.NONE));
                if (!addedBack.isNone()) {
                    back.put(id, addedBack);
                }
                var rate = state.lossYearsRates().get(id);
                if (rate != null && addedBack.netCapital().isPositive()) {
                    rates.put(id, rate);
                }
                Money addedPartIV =
                        state.carriedBackForPartIV(year, id).plus(extraPartIVBack.getOrDefault(id, Money.ZERO));
                if (addedPartIV.isPositive()) {
                    partIVBack.put(id, addedPartIV);
                }
                var openingChange =
                        state.openingChange(year, id).plus(extraOpening.getOrDefault(id, ReassessmentChange.NONE));
                if (!openingChange.leavesPools()) {
                    opening.put(id, openingChange);
                }
            }
            return Filing.Reworked.builder()
                    .year(year)
                    .back(back)
                    .lossYearsRates(rates)
                    .partIVBack(partIVBack)
                    .opening(opening)
                    .assessed(assessed)
                    .build();
        }

        private CorporateTaxResponse filed(Filing.Reworked filing) {
            return filings.filed(filing.year(), filing, () -> reworked(filing));
        }

        /** The year as last assessed with what {@code filing} adds to it. */
        private CorporateTaxRequest reworked(Filing.Reworked filing) {
            Entry year = filing.year();
            var base = filings.get(year);
            var assessed =
                    filing.findAssessed().map(a -> filed(a).corporations()).orElse(Map.of());
            var corporations =
                    new ArrayList<CorporateTaxYear>(base.getCorporations().size());
            for (var c : base.getCorporations()) {
                var id = c.getId();
                var addedBack = filing.back().getOrDefault(id, LossesCarriedBack.NONE);
                Money addedPartIV = filing.partIVBack().getOrDefault(id, Money.ZERO);
                var openingChange = filing.opening().getOrDefault(id, ReassessmentChange.NONE);
                var now = c;
                if (!openingChange.leavesPools()) {
                    now = now.withOpeningChanged(o -> rdtohMoved(o, openingChange));
                }
                if (addedPartIV.isPositive()) {
                    now = now.withNonCapitalLossesCarriedBackForPartIV(
                            now.getNonCapitalLossesCarriedBackForPartIV().plus(addedPartIV));
                }
                if (addedBack.nonCapital().isPositive()) {
                    now = now.withNonCapitalLossesCarriedBack(
                            now.getNonCapitalLossesCarriedBack().plus(addedBack.nonCapital()));
                    // On a preceding year with an explicit claims.nonCapitalLosses, the claim grows by the carried-back
                    // loss in full where s. 111(3)(b)(i) allows it (the losses of earlier years than the loss year,
                    // lines 102 and 105, are deducted in full already): the loss year's request is the claim, and s.
                    // 111(1)(a) deducts "such portion as the taxpayer may claim" with no limit at the year's income,
                    // past which s. 111(8) E(b) makes no loss of it.
                    var explicitClaim = now.getClaims().findNonCapitalLosses();
                    if (explicitClaim.isPresent()) {
                        var baseTax = getRequired(
                                filed(Filing.Reworked.asAssessed(year)).corporations(), id);
                        var lines = baseTax.schedule4().nonCapital();
                        boolean earlierDeducted = !lines.beginning()
                                .plus(lines.transferred())
                                .isGreaterThan(baseTax.nonCapitalLossDeduction());
                        if (earlierDeducted) {
                            now = now.withClaims(now.getClaims()
                                    .withNonCapitalLosses(explicitClaim.get().plus(addedBack.nonCapital())));
                        }
                    }
                }
                if (addedBack.netCapital().isPositive()) {
                    // C of s. 111(1.1)(a) for it: the loss year's rate as filed, named beside it where it isn't the
                    // rate in force by its year.
                    var named = filing.lossYearsRates().get(id);
                    LocalDate lossYearEnd = getRequired(lossYearEnds, id);
                    var netCapitalBack = new LinkedHashMap<>(now.getNetCapitalLossesCarriedBack());
                    netCapitalBack.put(
                            lossYearEnd,
                            netCapitalBack.getOrDefault(lossYearEnd, Money.ZERO).plus(addedBack.netCapital()));
                    var withLoss = now.toBuilder().netCapitalLossesCarriedBack(netCapitalBack);
                    if (named != null) {
                        var rates = new LinkedHashMap<>(now.getNetCapitalLossCarriedBackInclusionRates());
                        rates.put(lossYearEnd, named);
                        withLoss.netCapitalLossCarriedBackInclusionRates(rates);
                    }
                    now = withLoss.build();
                    // On a preceding year with an explicit claims.capitalLosses (pure-path / model draw), increase the
                    // claim by the carried-back capital loss in full so Schedule 4 deducts it unless earlier-year net
                    // capital losses remain undeducted (s. 111(3)(b)). Read from the year as last assessed and compare
                    // at the whole dollar (matching T2 line 332). In full, A at the year's rate B over the loss year's
                    // C (s. 111(1.1)(a)), divided by B: A over C.
                    var explicitClaim = now.getClaims().findCapitalLosses();
                    if (explicitClaim.isPresent()) {
                        var baseTax = getRequired(
                                filed(Filing.Reworked.asAssessed(year)).corporations(), id);
                        boolean earlierExhausted = !baseTax.netCapitalLossesDeductible()
                                .roundedToDollar()
                                .isGreaterThan(baseTax.netCapitalLossDeduction());
                        if (earlierExhausted) {
                            // C: the loss year's rate, named where the year blended it, else the one by the loss year.
                            Rate rate = named != null ? named : lossYearsRateByYear;
                            Money fullAdded = addedBack
                                    .netCapital()
                                    .dividedBy(rate)
                                    .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
                            now = now.withClaims(now.getClaims()
                                    .withCapitalLosses(explicitClaim.get().plus(fullAdded)));
                        }
                    }
                }
                var was = assessed.get(id);
                if (was != null) {
                    now = now.withAsAssessed(AsAssessed.of(was));
                }
                corporations.add(now);
            }
            return withClaimsBefore(filing, base.withCorporations(corporations));
        }

        /**
         * Each corporation receiving losses carried back without caller-supplied
         * {@code claimsBeforeFutureTaxConsequences} gets its claims as determined before specified future tax
         * consequences (s. 89(1) "general rate income pool" A, s. 248(1)): those of the year without the losses.
         */
        private CorporateTaxRequest withClaimsBefore(Filing.Reworked filing, CorporateTaxRequest request) {
            if (request.getCorporations().stream().noneMatch(PrecedingYears::needsClaimsBefore)) {
                return request;
            }
            var before = filings.filed(
                            filing.year(),
                            withoutBack(filing, request),
                            () -> request.withCorporations(request.getCorporations().stream()
                                    .map(c -> c.toBuilder()
                                            .nonCapitalLossesCarriedBack(Money.ZERO)
                                            .netCapitalLossesCarriedBack(Map.of())
                                            .claimsBeforeFutureTaxConsequences(null)
                                            .asAssessed(null)
                                            .build())
                                    .toList()))
                    .corporations();
            return request.withCorporations(request.getCorporations().stream()
                    .map(c -> needsClaimsBefore(c)
                            ? c.withClaimsBeforeFutureTaxConsequences(claimsOf(getRequired(before, c.getId())))
                            : c)
                    .toList());
        }

        /**
         * What the year without the losses carried back adds to the year as last assessed: the opening changes, and
         * the claims the losses raised. Where it raised none and the year as last assessed carries nothing back, that
         * request is the year as last assessed with the opening changes, filed once as that.
         */
        private Filing withoutBack(Filing.Reworked filing, CorporateTaxRequest request) {
            var base = filings.get(filing.year());
            var claims = new HashMap<CorporationId, Filing.ClaimsRaised>();
            boolean raisedNone = true;
            for (int i = 0; i < request.getCorporations().size(); i++) {
                var raised =
                        Filing.ClaimsRaised.of(request.getCorporations().get(i).getClaims());
                claims.put(request.getCorporations().get(i).getId(), raised);
                raisedNone &= raised.equals(
                        Filing.ClaimsRaised.of(base.getCorporations().get(i).getClaims()));
            }
            if (raisedNone && getRequired(carriesNothingBack, filing.year())) {
                return Filing.Reworked.builder()
                        .year(filing.year())
                        .back(Map.of())
                        .opening(filing.opening())
                        .build();
            }
            return Filing.WithoutBack.builder()
                    .year(filing.year())
                    .opening(filing.opening())
                    .claims(claims)
                    .build();
        }
    }

    /** What a filing of a preceding year adds to the year as last assessed: the request it files is a function of it. */
    private sealed interface Filing {

        /**
         * The year with losses carried back and its opening RDTOH changed, each by corporation (none where nil), and
         * the filing it is reassessed from ({@code AsAssessed}); none: the year as last assessed.
         */
        @Builder
        record Reworked(
                Entry year,
                Map<CorporationId, LossesCarriedBack> back,
                Map<CorporationId, Rate> lossYearsRates,
                Map<CorporationId, Money> partIVBack,
                Map<CorporationId, ReassessmentChange> opening,
                @Nullable Reworked assessed)
                implements Filing {

            // A record's canonical constructor is as accessible as the record, an interface's member public (JLS
            // 8.10.4): the modifier Error Prone would drop is required.
            @SuppressWarnings("EffectivelyPrivate")
            public Reworked {
                requireNonNull(year);
                back = back == null ? Map.of() : Map.copyOf(back);
                lossYearsRates = lossYearsRates == null ? Map.of() : Map.copyOf(lossYearsRates);
                partIVBack = partIVBack == null ? Map.of() : Map.copyOf(partIVBack);
                opening = opening == null ? Map.of() : Map.copyOf(opening);
            }

            static Reworked asAssessed(Entry year) {
                return Reworked.builder()
                        .year(year)
                        .back(Map.of())
                        .partIVBack(Map.of())
                        .opening(Map.of())
                        .build();
            }

            Optional<Reworked> findAssessed() {
                return Optional.ofNullable(assessed);
            }
        }

        /** A reworked year without its losses carried back: the opening changes, and each corporation's claims. */
        @Builder
        record WithoutBack(
                Entry year, Map<CorporationId, ReassessmentChange> opening, Map<CorporationId, ClaimsRaised> claims)
                implements Filing {

            // As Reworked's: an interface's member record's canonical constructor is public (JLS 8.10.4).
            @SuppressWarnings("EffectivelyPrivate")
            public WithoutBack {
                requireNonNull(year);
                opening = Map.copyOf(opening);
                claims = Map.copyOf(claims);
            }
        }

        /** The claims a carry-back raises (s. 111(3)(b)): the rest of a corporation's claims are the year's own. */
        @Builder
        record ClaimsRaised(
                @Nullable Money nonCapitalLosses, @Nullable Money capitalLosses) {

            static ClaimsRaised of(Claims claims) {
                return ClaimsRaised.builder()
                        .nonCapitalLosses(claims.findNonCapitalLosses().orElse(null))
                        .capitalLosses(claims.findCapitalLosses().orElse(null))
                        .build();
            }
        }
    }

    /**
     * Shift {@code opening}'s RDTOH and GRIP by {@code change}: each shifted RDTOH pool's starting balance (after last
     * year's dividend refund) is clamped at nil (s. 129(4) "the amount, if any, by which"), while GRIP (s. 89(1) "C",
     * signed) shifts by any non-s. 161(7)(a) change (such as a connected payer's carry-back changing Part IV and s.
     * 55(2) gains). Untouched pools stay as given.
     */
    static Opening rdtohMoved(Opening opening, ReassessmentChange change) {
        if (change.leavesPools()) {
            return opening;
        }
        var notional = opening.getNotional();
        var updated = notional.toBuilder();
        if (!change.eligibleRdtohAfterRefund().isZero()) {
            Money eligibleRefund = opening.getDividendRefundFromEligibleRdtoh();
            Money eligibleStart = notional.eligibleRdtoh()
                    .minus(eligibleRefund)
                    .plus(change.eligibleRdtohAfterRefund())
                    .atLeastZero();
            updated.eligibleRdtoh(eligibleStart.plus(eligibleRefund));
        }
        if (!change.nonEligibleRdtohAfterRefund().isZero()) {
            Money nonEligibleRefund = opening.getDividendRefundFromNonEligibleRdtoh();
            Money nonEligibleStart = notional.nonEligibleRdtoh()
                    .minus(nonEligibleRefund)
                    .plus(change.nonEligibleRdtohAfterRefund())
                    .atLeastZero();
            updated.nonEligibleRdtoh(nonEligibleStart.plus(nonEligibleRefund));
        }
        if (!change.gripAfterDividends().isZero()) {
            updated.grip(notional.grip().plus(change.gripAfterDividends()));
        }
        return opening.withNotional(updated.build());
    }

    /** Apply {@code applied}'s opening RDTOH changes, Schedule 53 Part 2 rows, and wind-up cash refund changes. */
    static CorporateTaxRequest applyToLossYear(CorporateTaxRequest request, Applied applied) {
        if (applied.reassessedYears().isEmpty()) {
            return request;
        }
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> applyToCorporation(
                        c,
                        applied.openingChanges().getOrDefault(c.getId(), ReassessmentChange.NONE),
                        applied.priorYears().getOrDefault(c.getId(), List.of()),
                        applied.taxChanges().getOrDefault(c.getId(), Money.ZERO)))
                .toList());
    }

    /** Apply one corporation's reassessed preceding-year effects to its loss-year input. */
    static CorporateTaxYear applyToCorporation(
            CorporateTaxYear c, ReassessmentChange openingChange, List<T2Schedule53PriorYear> priors, Money taxChange) {
        var updated = c;
        if (!openingChange.leavesPools()) {
            updated = updated.withOpeningChanged(o -> rdtohMoved(o, openingChange));
        }
        if (!priors.isEmpty()) {
            updated = updated.withFutureTaxConsequences(priors);
        }
        if (!taxChange.isZero() && updated.findWindUp().isPresent()) {
            var windUp = updated.getWindUp();
            updated = updated.withWindUp(windUp.withCash(windUp.getCash().minus(taxChange)));
        }
        return updated;
    }

    /**
     * Worked refusals for capital carry-backs when {@code precedingYears} is given: carrying back to a year the
     * corporation did not file in, or carrying back more than the year's own capital loss (Schedule 4 Part 2).
     */
    static List<ValidationError> refused(CorporateTaxRequest request, CorporateTaxResponse response) {
        if (request.getPrecedingYears().isEmpty()) {
            return List.of();
        }
        // Each corporation's taxation years the entries file, by their last days.
        var filed = new HashMap<CorporationId, Set<LocalDate>>();
        for (var py : request.getPrecedingYears()) {
            py.getCorporations()
                    .forEach(c -> filed.computeIfAbsent(c.getId(), _ -> new HashSet<>())
                            .add(c.taxYear(py.getYear()).end()));
        }
        var errors = new ArrayList<ValidationError>();
        Year year = request.getYear();
        var all = request.getCorporations();
        for (int i = 0; i < all.size(); i++) {
            var c = all.get(i);
            var cb = c.getClaims().getCarryBack();
            var tax = getRequired(response.corporations(), c.getId());
            var askedFull = cb.capitalLosses(tax.capitalGainsInclusionRate());
            for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
                if (askedFull.get(offset - 1).isPositive()) {
                    LocalDate target = TaxationYears.of(c, year).end(offset);
                    if (!filed.getOrDefault(c.getId(), Set.of()).contains(target)) {
                        errors.add(ValidationError.of(
                                "corporations[" + i + "].claims.carryBack." + cb.capitalFieldName(offset),
                                "must carry back only to a preceding year the corporation filed in"));
                    }
                }
            }
            // What Schedule 4 grants: the year's own capital loss (line 210), and a subsidiary's deemed of the year to
            // a
            // preceding year that began after its winding-up commenced (s. 88(1.2)).
            Money totalAsked = Money.sum(askedFull);
            var capital = tax.schedule4().capital();
            Money capitalGranted = capital.carryBackToFirstYear()
                    .plus(capital.carryBackToSecondYear())
                    .plus(capital.carryBackToThirdYear());
            if (totalAsked.isGreaterThan(capitalGranted)) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].claims.carryBack",
                        "must not exceed the year's current-year capital loss (Schedule 4 line 210), with a"
                                + " subsidiary's deemed of the year to a preceding year that began after its"
                                + " winding-up commenced"));
            }
            var askedNonCapital = cb.nonCapitalLosses();
            for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
                if (askedNonCapital.get(offset - 1).roundedToDollar().isPositive()) {
                    LocalDate target = TaxationYears.of(c, year).end(offset);
                    if (!filed.getOrDefault(c.getId(), Set.of()).contains(target)) {
                        errors.add(ValidationError.of(
                                "corporations[" + i + "].claims.carryBack." + cb.nonCapitalFieldName(offset),
                                "must carry back only to a preceding year the corporation filed in"));
                    }
                }
            }
            var askedForPartIV = cb.nonCapitalLossesForPartIV();
            for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
                if (askedForPartIV.get(offset - 1).roundedToDollar().isPositive()) {
                    LocalDate target = TaxationYears.of(c, year).end(offset);
                    if (!filed.getOrDefault(c.getId(), Set.of()).contains(target)) {
                        errors.add(ValidationError.of(
                                "corporations[" + i + "].claims.carryBack." + cb.partIVFieldName(offset),
                                "must carry back only to a preceding year the corporation filed in"));
                    }
                }
            }
            var lines = tax.schedule4().nonCapital();
            // What Schedule 4 grants on lines 901 to 903 and 911 to 913, which share one pool: the year's own loss left
            // (line 110 less what line 135 took of it), and a subsidiary's deemed of the year to a preceding year that
            // began after its winding-up commenced (s. 88(1.1)).
            Money totalNonCapitalAsked = Money.sum(
                            askedNonCapital.stream().map(Money::roundedToDollar).toList())
                    .plus(Money.sum(
                            askedForPartIV.stream().map(Money::roundedToDollar).toList()));
            Money nonCapitalGranted = Money.sum(List.of(
                    lines.carryBackToFirstYear(),
                    lines.carryBackToSecondYear(),
                    lines.carryBackToThirdYear(),
                    lines.carryBackForPartIVToFirstYear(),
                    lines.carryBackForPartIVToSecondYear(),
                    lines.carryBackForPartIVToThirdYear()));
            if (totalNonCapitalAsked.isGreaterThan(nonCapitalGranted)) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].claims.carryBack",
                        "must not exceed the year's non-capital loss left for carrying back (Schedule 4 line 110"
                                + " less the lines before line 901), with a subsidiary's deemed of the year to a"
                                + " preceding year that began after its winding-up commenced"));
            }
        }
        return errors;
    }

    /** Whether any corporation in {@code request} has a positive carry-back, capital or non-capital (incl. Part IV). */
    static boolean hasCarryBack(CorporateTaxRequest request) {
        return request.getCorporations().stream()
                .map(c -> c.getClaims().getCarryBack())
                .anyMatch(CarryBack::hasPositive);
    }

    /**
     * What a year took of a loss carried back to it, at the loss year's inclusion rate (ITA s. 111(1.1)(a) A): for a
     * net capital loss, how much of that loss year's net capital loss balance was claimed in the earlier year (not the
     * adjusted deduction at the earlier year's inclusion rate).
     */
    private static Money used(
            CorporateTax before, CorporateTax after, LossesCarriedBack.Type type, LocalDate lossYearEnd) {
        return switch (type) {
            case NON_CAPITAL -> after.nonCapitalLossTakenSince(before);
            case NET_CAPITAL ->
                after.netCapitalLossesClaimed()
                        .getOrDefault(lossYearEnd, Money.ZERO)
                        .minus(before.netCapitalLossesClaimed().getOrDefault(lossYearEnd, Money.ZERO));
        };
    }

    private static boolean needsClaimsBefore(CorporateTaxYear c) {
        return (c.getNonCapitalLossesCarriedBack().isPositive() || c.hasNetCapitalLossesCarriedBack())
                && c.findClaimsBeforeFutureTaxConsequences().isEmpty();
    }

    private static ClaimsBeforeFutureTaxConsequences claimsOf(CorporateTax tax) {
        return ClaimsBeforeFutureTaxConsequences.builder()
                .donations(tax.schedule2().applied())
                .nonCapitalLosses(tax.schedule4().nonCapital().applied())
                .capitalLosses(tax.schedule4().capital().applied())
                .build();
    }

    /**
     * The earlier year as the loss year's Schedule 53 Part 2 has it: its taxable income, T2 lines 400 to 428's least and
     * line 440 as filed before the carry-back (B1, C1) and as reworked after it (G1, H1). The reworked return's own
     * Schedule 53 isn't read: its line 130 is the amount before specified future tax consequences (s. 89(1) "general
     * rate income pool" A), the carry-back undone.
     */
    private static T2Schedule53PriorYear priorYear(CorporateTax before, CorporateTax after, int yearsBefore) {
        return T2Schedule53PriorYear.builder()
                .yearsBefore(yearsBefore)
                .taxableIncomeBefore(before.taxableIncome())
                .smallBusinessIncomeBefore(before.federal().smallBusinessIncome())
                .aggregateInvestmentIncomeBefore(before.aggregateInvestmentIncome())
                .taxableIncomeAfter(after.taxableIncome())
                .smallBusinessIncomeAfter(after.federal().smallBusinessIncome())
                .aggregateInvestmentIncomeAfter(after.aggregateInvestmentIncome())
                .build();
    }

    /** Each corporation's tax change booked to {@code taxChanges}, and the opening changes the year passes on. */
    private static Map<CorporationId, ReassessmentChange> booked(
            Map<CorporationId, CorporateTax> before,
            Map<CorporationId, CorporateTax> after,
            Map<CorporationId, Money> taxChanges) {
        var changes = new LinkedHashMap<CorporationId, ReassessmentChange>();
        before.forEach((c, _) -> {
            var reassessed = requireNonNull(getRequired(after, c).reassessed());
            taxChanges.merge(c, reassessed.netTax(), Money::plus);
            if (!reassessed.leavesPools()) {
                changes.put(c, reassessed);
            }
        });
        return changes;
    }

    /** Mutable carry-back and opening-change accumulation used during {@code CARRY_BACK}'s search. */
    static final class State {
        private final Map<Entry, Map<CorporationId, LossesCarriedBack>> back = new HashMap<>();
        private final Map<Entry, Map<CorporationId, Money>> partIVBack = new HashMap<>();
        private final Map<Entry, Map<CorporationId, ReassessmentChange>> openings = new HashMap<>();

        /** The loss year's rates its net capital losses are carried back at, where named ({@link Session#lossYearsRates}). */
        private final Map<CorporationId, Rate> lossYearsRates;

        private State(Map<CorporationId, Rate> lossYearsRates) {
            this.lossYearsRates = Map.copyOf(lossYearsRates);
        }

        static State of(Map<CorporationId, Rate> lossYearsRates) {
            return new State(lossYearsRates);
        }

        Map<CorporationId, Rate> lossYearsRates() {
            return lossYearsRates;
        }

        LossesCarriedBack carriedBack(Entry year, CorporationId id) {
            return back.getOrDefault(year, Map.of()).getOrDefault(id, LossesCarriedBack.NONE);
        }

        Money carriedBackForPartIV(Entry year, CorporationId id) {
            return partIVBack.getOrDefault(year, Map.of()).getOrDefault(id, Money.ZERO);
        }

        ReassessmentChange openingChange(Entry year, CorporationId id) {
            return openings.getOrDefault(year, Map.of()).getOrDefault(id, ReassessmentChange.NONE);
        }

        void addCarryBack(Entry year, CorporationId id, LossesCarriedBack.Type type, Money loss) {
            back.computeIfAbsent(year, _ -> new HashMap<>())
                    .merge(id, LossesCarriedBack.of(type, loss), LossesCarriedBack::plus);
        }

        void addPartIVCarryBack(Entry year, CorporationId id, Money loss) {
            partIVBack.computeIfAbsent(year, _ -> new HashMap<>()).merge(id, loss, Money::plus);
        }

        void addOpenings(Map<Entry, Map<CorporationId, ReassessmentChange>> changes) {
            changes.forEach((year, byCorp) -> byCorp.forEach((id, change) ->
                    openings.computeIfAbsent(year, _ -> new HashMap<>()).merge(id, change, ReassessmentChange::plus)));
        }
    }

    @Builder(toBuilder = true)
    record TrialRework(Money used, Money saving, Map<Entry, Map<CorporationId, ReassessmentChange>> openings) {

        TrialRework {
            requireNonNull(used);
            requireNonNull(saving);
            var copied = new LinkedHashMap<Entry, Map<CorporationId, ReassessmentChange>>();
            openings.forEach((y, m) -> copied.put(y, Map.copyOf(m)));
            openings = Map.copyOf(copied);
        }
    }

    @Builder(toBuilder = true)
    record Applied(
            Map<CorporationId, Money> taxChanges,
            Map<CorporationId, ReassessmentChange> openingChanges,
            Map<CorporationId, List<T2Schedule53PriorYear>> priorYears,
            List<CorporateTaxResponse.ReassessedYear> reassessedYears,
            TablesUsed tables) {

        static final Applied NONE = Applied.builder()
                .taxChanges(Map.of())
                .openingChanges(Map.of())
                .priorYears(Map.of())
                .reassessedYears(List.of())
                .tables(TablesUsed.NONE)
                .build();

        Applied {
            taxChanges = Map.copyOf(taxChanges);
            openingChanges = Map.copyOf(openingChanges);
            var copied = new LinkedHashMap<CorporationId, List<T2Schedule53PriorYear>>();
            priorYears.forEach((id, list) -> copied.put(id, List.copyOf(list)));
            priorYears = Map.copyOf(copied);
            reassessedYears = List.copyOf(reassessedYears);
            requireNonNull(tables);
        }
    }
}
