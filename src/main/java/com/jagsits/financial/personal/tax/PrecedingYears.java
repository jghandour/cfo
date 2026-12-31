package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CarryBack;
import com.jagsits.financial.common.CarryBackFilings;
import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.LossesCarriedBack;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLossBalances.InclusionRates;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Solver;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The years before a request's year, each as last assessed, reassessed for the losses the year carries back to them
 * (ITA s. 111(1)(a), (b), s. 152(6)(c)): a year is filed again with the losses added to the person's pools, and to
 * the claim where the request gives one and what the year could deduct of the losses carried in it deducted (s.
 * 111(3)(b): the earlier years' first). A carry-back is a Division C deduction, so it moves no figure the other
 * spouse's return reads of net income, only of tax. A final return's gifts go back to the year before too ({@link
 * GiftsBack}), which is reassessed with the claim the request gives.
 */
final class PrecedingYears {

    private PrecedingYears() {}

    /** Whether {@code id} filed in the year {@code offset} years before the request's. */
    static boolean filed(PersonalTaxRequest request, int offset, PersonId id) {
        Year earlier = request.getYear().minusYears(offset);
        return request.getPrecedingYears().stream()
                .anyMatch(py -> py.getYear().equals(earlier)
                        && py.getPeople().stream().anyMatch(p -> p.getId().equals(id)));
    }

    /** Whether {@code id} filed in any of the request's preceding years. */
    static boolean filedAny(PersonalTaxRequest request, PersonId id) {
        return request.getPrecedingYears().stream()
                .anyMatch(py -> py.getPeople().stream().anyMatch(p -> p.getId().equals(id)));
    }

    /** Whether {@code id} died in one of the request's preceding years. */
    static boolean diedBefore(PersonalTaxRequest request, PersonId id) {
        return request.getPrecedingYears().stream()
                .flatMap(py -> py.getPeople().stream())
                .anyMatch(p -> p.getId().equals(id) && p.findDateOfDeath().isPresent());
    }

    /**
     * A final return's gifts of the year of death carried back to the year before (s. 118.1(1) "total charitable gifts"
     * (c)(i)(B): made "by the individual in the year in which the individual dies"), reassessed under s. 152(6)(c).
     *
     * @param ownGifts   the person's own gifts of the year of death
     * @param madeByThem of the household's gifts of the year, those they made
     * @param estateGifts their estate's gifts (s. 118.1(1) "total charitable gifts" (c)(i)(C))
     * @param claim      the year before's Schedule 9 line 34000 as reassessed (s. 118.1(3)); none: chosen by the
     *     year's filer, as much as its federal tax can use ({@link Session#yearBeforeChosen})
     */
    @Builder
    record GiftsBack(
            Money ownGifts,
            Money madeByThem,
            Money estateGifts,
            @Nullable Money claim) {

        GiftsBack {
            requireNonNull(ownGifts);
            requireNonNull(madeByThem);
            requireNonNull(estateGifts);
        }

        static GiftsBackBuilder builder() {
            return new GiftsBackBuilder().estateGifts(Money.ZERO);
        }

        /** The person's gifts of the year of death the year before's pool takes. */
        Money gifts() {
            return ownGifts.plus(madeByThem);
        }
    }

    /** The losses carried back so far, by year and person: what a search has chosen, and what the request gave. */
    static final class State {

        private final Map<Year, Map<PersonId, LossesCarriedBack>> back = new HashMap<>();

        Map<PersonId, LossesCarriedBack> added(Year year) {
            return Map.copyOf(back.getOrDefault(year, Map.of()));
        }

        void add(Year year, PersonId id, LossesCarriedBack.Type type, Money amount) {
            var byPerson = back.computeIfAbsent(year, _ -> new HashMap<>());
            byPerson.put(id, byPerson.getOrDefault(id, LossesCarriedBack.NONE).plus(type, amount));
        }
    }

    /**
     * The years reassessed, latest first, the tables their returns read, what the last of them passes on to the loss
     * year ({@code carriedOn}), the final returns' gifts carried back to the year before ({@code gifts}; none
     * where none are), and how the searches of the years' filings, as last assessed and again, ended where they
     * stopped short ({@code unsettled}, {@link Solver}), each once.
     */
    @Builder(toBuilder = true)
    record Applied(
            List<PersonalTaxResponse.ReassessedYear> reassessedYears,
            TablesUsed tables,
            CarriedOn carriedOn,
            YearBeforeGifts.@Nullable Plan gifts,
            List<Warning> unsettled) {

        static final Applied NONE = Applied.builder()
                .reassessedYears(List.of())
                .tables(TablesUsed.NONE)
                .carriedOn(CarriedOn.NONE)
                .unsettled(List.of())
                .build();

        Applied {
            reassessedYears = List.copyOf(reassessedYears);
            unsettled = List.copyOf(unsettled);
            requireNonNull(tables);
            requireNonNull(carriedOn);
        }
    }

    /** A preceding year reworked: as last assessed, and filed again with what reached it. */
    @Builder
    private record Rework(Year year, PersonalTaxResponse before, PersonalTaxResponse after) {

        Rework {
            requireNonNull(year);
            requireNonNull(before);
            requireNonNull(after);
        }
    }

    /**
     * The preceding years as a reworking files them.
     *
     * @param years those it reached, oldest first
     * @param filed every preceding year, as reworked or, where nothing reached it, as last assessed
     * @param carriedOn what the years reworked change of what the loss year carries in
     * @param yearBefore the year before the loss year as the reworked years before it leave its request, before the
     *     gifts carried back to it; none where it wasn't filed
     */
    @Builder
    private record Reworks(
            List<Rework> years,
            Map<TaxYear, PersonalTaxResponse> filed,
            CarriedOn carriedOn,
            @Nullable PersonalTaxRequest yearBefore) {

        Reworks {
            years = List.copyOf(years);
            filed = unmodifiableMap(new LinkedHashMap<>(filed));
            requireNonNull(carriedOn);
        }

        PersonalTaxResponse filed(Year year) {
            return getRequired(filed, TaxYear.calendar(year));
        }

        /** The household's tax over the preceding years. */
        Money payable() {
            return filed.values().stream().map(PrecedingYears::payable).collect(Money.summing());
        }
    }

    /**
     * One run's filings of a request's preceding years, shared between the search and the reassessment, so a year
     * filed while choosing is not filed again.
     */
    static final class Session {

        private final Year lossYear;
        private final List<PersonalTaxRequest> given;
        private final PersonalTaxRules rules;
        private final Function<PersonalTaxRequest, PersonalTaxResponse> filer;
        private final Set<PersonId> dyingWithOpenLivingGifts;
        private final CarryBackFilings<PersonalTaxRequest, Filed, PersonalTaxResponse> filings;
        /**
         * The sessions of other readings of the preceding years, each filed once ({@link #of}): keyed by those years
         * alone, the loss year, its law changes and its deaths being this session's.
         */
        private final Map<List<PersonalTaxRequest>, Session> readingsCache = new HashMap<>();

        /** The final returns' gifts carried back, worked out once a request ({@link #planned}). */
        private final Map<PersonalTaxRequest, Optional<YearBeforeGifts.Plan>> plans = new HashMap<>();

        /**
         * The final returns' gifts {@code request} carries back ({@link #gifts}), worked out once: the losses it gives
         * carried back first, the year of death's claims as {@code claimsAsFiled} files the year as they leave it; none
         * where those claims aren't known ({@code claimsAsFiled} gives none).
         */
        YearBeforeGifts.@Nullable Plan planned(
                PersonalTaxRequest request,
                Function<PersonalTaxRequest, YearBeforeGifts.@Nullable Claims> claimsAsFiled) {
            return plans.computeIfAbsent(request, r -> {
                        var losses = new LinkedHashMap<PersonId, T1ALossCarryback>();
                        r.getPeople()
                                .forEach(p -> losses.put(
                                        p.getId(), p.findLossCarryback().orElse(T1ALossCarryback.NONE)));
                        if (giftsBack(r).isEmpty()) {
                            return Optional.empty();
                        }
                        var year = lossYear(r, reassess(losses, null));
                        var claims = claimsAsFiled.apply(year);
                        return claims == null ? Optional.empty() : Optional.ofNullable(gifts(year, claims, losses));
                    })
                    .orElse(null);
        }

        /**
         * @param filer files a preceding year as its request is, its own elections chosen
         * @param rules the law's capital gains inclusion rate of a year, at which net capital losses are kept, and the
         *     years minimum tax carries forward
         */
        Session(
                PersonalTaxRequest request,
                Function<PersonalTaxRequest, PersonalTaxResponse> filer,
                PersonalTaxRules rules) {
            this.lossYear = request.getYear();
            this.given = request.getPrecedingYears();
            this.filer = filer;
            this.rules = rules;
            var dying = request.getPeople().stream()
                    .filter(p -> p.findDateOfDeath().isPresent())
                    .map(PersonalTaxRequest.Taxpayer::getId)
                    .toList();
            // ITA s. 118.1(1) "total gifts" (a)(ii) vs (iii): a year before death assessed while living (diesNextYear
            // false) was limited to 75% of net income; if its request leaves line 34000 open, lock its as-last-assessed
            // gift claim at the living 75% filing before stamping diesNextYear = true for s. 111(2) and carry-backs.
            var openLivingGifts = new LinkedHashSet<PersonId>();
            request.getPrecedingYears().stream()
                    .filter(py -> py.getYear().equals(lossYear.minusYears(1)))
                    .forEach(py -> {
                        boolean hasHouseholdGifts = py.getDonations().isPositive()
                                || py.getDonationsCarriedForward().values().stream()
                                        .anyMatch(Money::isPositive);
                        py.getPeople().stream()
                                .filter(p -> dying.contains(p.getId())
                                        && !p.isDiesNextYear()
                                        && p.findGiftsClaimed().isEmpty()
                                        && (hasHouseholdGifts
                                                || p.getOwnGifts().isPositive()
                                                || p.getEstateGifts().isPositive()
                                                || p.getOwnGiftsCarriedForward().values().stream()
                                                        .anyMatch(Money::isPositive)))
                                .map(PersonalTaxRequest.Taxpayer::getId)
                                .forEach(openLivingGifts::add);
                    });
            this.dyingWithOpenLivingGifts = Set.copyOf(openLivingGifts);
            // s. 111(2): a person who dies in the loss year has the year before as "the year immediately preceding
            // the year of death", before the carry-back as after.
            this.filings = new CarryBackFilings<>(
                    request.getPrecedingYears(),
                    request.getLawChanges(),
                    py -> py.getYear().equals(lossYear.minusYears(1))
                            ? py.withPeople(py.getPeople().stream()
                                    .map(p -> dying.contains(p.getId()) ? p.withDiesNextYear(true) : p)
                                    .toList())
                            : py,
                    this::filedInItsPlace);
        }

        /** A preceding year filed, its refusals of the year at its place in the loss year's request. */
        private PersonalTaxResponse filedInItsPlace(PersonalTaxRequest year) {
            try {
                return filer.apply(year);
            } catch (RefusedRequest refused) {
                int i = 0;
                while (!given.get(i).getYear().equals(year.getYear())) {
                    i++;
                }
                throw refused.inPrecedingYear(i);
            }
        }

        /**
         * What a filing of a preceding year adds to it: the losses carried back to each person's and what the years
         * before it carry on changed, or for one person their claim of net capital losses left out. The request filed
         * is a function of it.
         *
         * @param added by person, none at nil
         * @param carriedIn what the reworked years before it changed of what it carries in, as this year reads it
         * @param unclaimed the person whose return leaves its claim of net capital losses out; none: each claim as
         *     given
         * @param gifts the final returns' gifts carried back to it, by person
         */
        @Builder
        private record Filed(
                Year year,
                Map<PersonId, LossesCarriedBack> added,
                CarriedOn carriedIn,
                @Nullable PersonId unclaimed,
                Map<PersonId, GiftsBack> gifts) {

            Filed {
                requireNonNull(year);
                added = Map.copyOf(added);
                requireNonNull(carriedIn);
                gifts = Map.copyOf(gifts);
            }

            static FiledBuilder builder() {
                return new FiledBuilder()
                        .added(Map.of())
                        .carriedIn(CarriedOn.NONE)
                        .gifts(Map.of());
            }

            static Filed asAssessed(Year year) {
                return Filed.builder().year(year).build();
            }
        }

        /**
         * The session for {@code request}'s own preceding years: this one where they are this one's, else theirs filed
         * afresh (the second reading, the preceding years' refused fields read as not given).
         */
        Session of(PersonalTaxRequest request) {
            return request.getPrecedingYears().equals(given)
                    ? this
                    : readingsCache.computeIfAbsent(
                            request.getPrecedingYears(), years -> new Session(request, filer, rules));
        }

        /** Whether {@code id} filed in the preceding year {@code earlier}. */
        boolean filed(Year earlier, PersonId id) {
            return filings.find(earlier)
                    .filter(py ->
                            py.getPeople().stream().anyMatch(p -> p.getId().equals(id)))
                    .isPresent();
        }

        /** What each preceding year's own filing refuses, of the year as the request names it. */
        List<Refusal> baseRefusals() {
            var errors = new ArrayList<Refusal>();
            filings.asAssessed().keySet().forEach(year -> {
                try {
                    assessed(year.endsIn());
                } catch (RefusedRequest e) {
                    errors.addAll(e.refusals());
                }
            });
            return errors;
        }

        /**
         * What the T1A given refuses where the request has preceding years: a line to a preceding year the person
         * didn't file in, a carry-back by a person who died in a preceding year, and the lines of a kind past the
         * person's loss of the year ({@code losses}, amounts L and R: Form T1A, "The subtotal cannot be more than
         * amount L", "amount R"), or past what the year's loss would be without the losses an estate transfers (s.
         * 164(6)(f): "no amount may be deducted in respect of" them in an earlier year); the carry-back and the subtotals count only lines no other rule refuses, so
         * none to a year not filed.
         */
        List<Refusal> refused(
                PersonalTaxRequest request, Supplier<Map<PersonId, DefaultPersonalTaxEngine.YearsLosses>> losses) {
            var errors = new ArrayList<Refusal>();
            Map<PersonId, DefaultPersonalTaxEngine.YearsLosses> years = null;
            var people = request.getPeople();
            for (int i = 0; i < people.size(); i++) {
                var p = people.get(i);
                var carryback = p.findLossCarryback().orElse(T1ALossCarryback.NONE);
                if (carryback.isNone()) {
                    continue;
                }
                errors.addAll(unfiledRefused(i, p.getId(), carryback));
                Money nonCapital = toYearsFiled(p.getId(), carryback.nonCapitalLosses());
                Money netCapital = toYearsFiled(p.getId(), carryback.netCapitalLosses());
                if (!nonCapital.isPositive() && !netCapital.isPositive()) {
                    continue;
                }
                if (diedBefore(request, p.getId())) {
                    errors.add(Refusal.of(
                            RefusedField.person(i, RefusedField.TaxpayerField.LOSS_CARRYBACK),
                            "must carry back nothing: the person died in a preceding year"));
                    continue;
                }
                if (years == null) {
                    years = losses.get();
                }
                var year = getRequired(years, p.getId());
                var reasons = new ArrayList<String>();
                if (nonCapital.isGreaterThan(year.nonCapitalLoss())) {
                    reasons.add("no more non-capital loss than the year's: $" + year.nonCapitalLoss()
                            + " (Form T1A, amount L)");
                } else if (nonCapital.isGreaterThan(year.nonCapitalLossLimit())) {
                    reasons.add("no more non-capital loss than the year's without the losses the estate transfers: $"
                            + year.nonCapitalLossLimit() + " (s. 164(6)(f))");
                }
                if (netCapital.isGreaterThan(year.netCapitalLoss())) {
                    reasons.add("no more net capital loss than the year's: $" + year.netCapitalLoss()
                            + " (Form T1A, amount R)");
                } else if (netCapital.isGreaterThan(year.netCapitalLossLimit())) {
                    reasons.add("no more net capital loss than the year's without the capital losses the estate"
                            + " transfers: $" + year.netCapitalLossLimit() + " (s. 164(6)(f))");
                }
                if (!reasons.isEmpty()) {
                    errors.add(Refusal.of(
                            RefusedField.person(i, RefusedField.TaxpayerField.LOSS_CARRYBACK),
                            "must carry back " + String.join("; ", reasons)));
                }
            }
            return errors;
        }

        /** Each of the T1A's lines of a kind to a preceding year the person didn't file in. */
        private List<Refusal> unfiledRefused(int person, PersonId id, T1ALossCarryback carryback) {
            var errors = new ArrayList<Refusal>();
            for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
                if (filed(lossYear.minusYears(offset), id)) {
                    continue;
                }
                if (carryback.nonCapitalLosses().get(offset - 1).isPositive()) {
                    errors.add(unfiled(person, RefusedField.CarrybackLine.nonCapital(offset)));
                }
                if (carryback.netCapitalLosses().get(offset - 1).isPositive()) {
                    errors.add(unfiled(person, RefusedField.CarrybackLine.netCapital(offset)));
                }
            }
            return errors;
        }

        /** The lines of a kind ({@code lines}, the first year's first) to the preceding years {@code id} filed in. */
        private Money toYearsFiled(PersonId id, List<Money> lines) {
            Money filedLines = Money.ZERO;
            for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
                if (filed(lossYear.minusYears(offset), id)) {
                    filedLines = filedLines.plus(lines.get(offset - 1));
                }
            }
            return filedLines;
        }

        private static Refusal unfiled(int person, RefusedField.CarrybackLine line) {
            return Refusal.of(
                    RefusedField.person(person, line), "must carry back only to a preceding year the person filed in");
        }

        /** The losses the request gives, carried back: the state a search starts from. */
        State seed(Map<PersonId, T1ALossCarryback> given) {
            var state = new State();
            given.forEach((id, carryback) -> {
                for (int offset = 1; offset <= CarryBackWindow.YEARS; offset++) {
                    Year earlier = lossYear.minusYears(offset);
                    if (!filed(earlier, id)) {
                        continue;
                    }
                    Money nonCapital = carryback.nonCapitalLosses().get(offset - 1);
                    Money netCapital = carryback.netCapitalLosses().get(offset - 1);
                    if (nonCapital.isPositive()) {
                        state.add(earlier, id, LossesCarriedBack.Type.NON_CAPITAL, nonCapital);
                    }
                    if (netCapital.isPositive()) {
                        state.add(earlier, id, LossesCarriedBack.Type.NET_CAPITAL, netCapital);
                    }
                }
            });
            return state;
        }

        /**
         * What {@code left} of {@code id}'s loss carried back to {@code earlier}, on top of {@code state}, deducts
         * there and saves the household, there and in the later years reworked with what it carries on. A
         * non-capital loss claimed in a year whose claim the request gives is taken only as far as the year's taxable
         * income, so a search never burns loss the year can't use.
         */
        CarryBack.Trial trial(Year earlier, PersonId id, LossesCarriedBack.Type type, Money left, State state) {
            var current = state.added(earlier);
            var before = reworked(state::added, Map.of(), null);
            var was = getRequired(before.filed(earlier).people(), id).tax();
            Money tried = type == LossesCarriedBack.Type.NON_CAPITAL
                    ? left.min(was.taxableIncome().atLeastZero())
                    : left;
            var more = new LinkedHashMap<>(current);
            more.put(id, more.getOrDefault(id, LossesCarriedBack.NONE).plus(type, tried));
            var after = reworked(year -> year.equals(earlier) ? more : state.added(year), Map.of(), null);
            var now = getRequired(after.filed(earlier).people(), id).tax();
            Money deducted = switch (type) {
                // What the year took of the loss year's own balance, at its rate, as T1A's line is.
                case NET_CAPITAL ->
                    now.netCapitalLossesApplied()
                            .getOrDefault(lossYear, Money.ZERO)
                            .minus(was.netCapitalLossesApplied().getOrDefault(lossYear, Money.ZERO));
                case NON_CAPITAL ->
                    now.findNonCapitalLossDeduction()
                            .orElse(Money.ZERO)
                            .minus(was.findNonCapitalLossDeduction().orElse(Money.ZERO));
            };
            return CarryBack.Trial.builder()
                    .used(deducted.min(left))
                    .saving(before.payable().minus(after.payable()))
                    .build();
        }

        /**
         * Every preceding year the losses {@code given} and the final returns' {@code gifts} reach, filed as last
         * assessed and again with them, and each later one reworked with what they carry on changed.
         */
        Applied reassess(Map<PersonId, T1ALossCarryback> given, YearBeforeGifts.@Nullable Plan gifts) {
            var state = seed(given);
            var years = new ArrayList<PersonalTaxResponse.ReassessedYear>();
            var unsettled = new LinkedHashSet<Warning>();
            TablesUsed tables = TablesUsed.NONE;
            var reworks = reworked(state::added, gifts == null ? Map.of() : yearBeforeFiling(gifts), gifts);
            for (var year : reworks.years().reversed()) {
                var before = year.before();
                var after = year.after();
                Stream.of(before, after)
                        .flatMap(filed -> filed.warnings().stream())
                        .filter(Solver::isNotSettled)
                        .forEach(unsettled::add);
                var people = new LinkedHashMap<PersonId, PersonalTaxResponse.Reassessed>();
                before.people().forEach((id, person) -> {
                    var now = getRequired(after.people(), id).tax();
                    var was = person.tax();
                    people.put(
                            id,
                            PersonalTaxResponse.Reassessed.builder()
                                    .giftsClaimedBefore(person.tax()
                                            .findAllowableDonations()
                                            .orElse(Money.ZERO))
                                    .giftsClaimedAfter(
                                            now.findAllowableDonations().orElse(Money.ZERO))
                                    .totalTaxBefore(was.totalTax())
                                    .totalTaxAfter(now.totalTax())
                                    .rightsOrThingsTaxBefore(was.rightsOrThingsTax())
                                    .rightsOrThingsTaxAfter(now.rightsOrThingsTax())
                                    .taxChange(now.everyReturnsTax().minus(was.everyReturnsTax()))
                                    .build());
                });
                years.add(PersonalTaxResponse.ReassessedYear.builder()
                        .year(year.year())
                        .people(people)
                        .build());
                tables = tables.plus(TablesUsed.of(before.engine().tables()))
                        .plus(TablesUsed.of(after.engine().tables()));
            }
            return Applied.builder()
                    .reassessedYears(years)
                    .tables(tables)
                    .carriedOn(reworks.carriedOn())
                    .gifts(gifts)
                    .unsettled(List.copyOf(unsettled))
                    .build();
        }

        /** What the year before is filed with: each rising claim, with the year of death's gifts that went back. */
        private static Map<PersonId, GiftsBack> yearBeforeFiling(YearBeforeGifts.Plan plan) {
            var gifts = new LinkedHashMap<PersonId, GiftsBack>();
            plan.claims()
                    .forEach((id, claim) -> gifts.put(
                            id,
                            GiftsBack.builder()
                                    .ownGifts(plan.ownBack().getOrDefault(id, Money.ZERO))
                                    .madeByThem(plan.madeBack().getOrDefault(id, Money.ZERO))
                                    .estateGifts(plan.estateBack().getOrDefault(id, Money.ZERO))
                                    .claim(claim)
                                    .build()));
            return gifts;
        }

        /**
         * The final returns' gifts the request ({@code request}, its carry-ins as the losses carried back leave them)
         * carries back to the year before ({@link #giftsBack}), worked out ({@link YearBeforeGifts}): the year before
         * as those losses leave it, its claims as filed, and the year of death's claims as filed with nothing carried
         * back ({@code claims}); none where nothing is given.
         */
        YearBeforeGifts.@Nullable Plan gifts(
                PersonalTaxRequest request, YearBeforeGifts.Claims claims, Map<PersonId, T1ALossCarryback> losses) {
            var given = new LinkedHashMap<PersonId, Money>();
            giftsBack(request).forEach((id, g) -> given.put(id, requireNonNull(g.claim())));
            if (given.isEmpty()) {
                return null;
            }
            Year before = lossYear.minusYears(1);
            var reworks = reworked(seed(losses)::added, Map.of(), null);
            var year = reworks.yearBefore() == null ? filings.get(before) : reworks.yearBefore();
            var filed = reworks.filed(before);
            var limits = new LinkedHashMap<PersonId, Money>();
            filed.people()
                    .forEach((id, person) ->
                            limits.put(id, person.tax().netIncome().atLeastZero()));
            return YearBeforeGifts.plan(
                    YearBeforeGifts.FiledYear.builder()
                            .request(requireNonNull(year))
                            .claims(YearBeforeGifts.Claims.of(filed))
                            .build(),
                    YearBeforeGifts.FiledYear.builder()
                            .request(request)
                            .claims(claims)
                            .build(),
                    given,
                    limits,
                    giftYears(before));
        }

        /**
         * The gifts that expired at the end of the year before (its fifth preceding year, s. 118.1(1) "total
         * charitable gifts": within the year before's five years and no later return's) that the reassessed year
         * before leaves unclaimed: the person's own and the household's (which no later return can claim, survivor or
         * not).
         */
        Money yearBeforeExpired(
                PersonId id,
                PersonalTaxRequest request,
                YearBeforeGifts.Claims lossYearClaims,
                Map<PersonId, T1ALossCarryback> losses) {
            Year before = lossYear.minusYears(1);
            int giftYears = giftYears(before);
            var plan = gifts(lossYear(request, reassess(losses, null)), lossYearClaims, losses);
            if (plan != null) {
                return plan.expiredOwn().getOrDefault(id, Money.ZERO).plus(plan.expiredPool());
            }
            var reworks = reworked(seed(losses)::added, Map.of(), null);
            var year = reworks.yearBefore() == null ? filings.get(before) : reworks.yearBefore();
            return YearBeforeGifts.unclaimedExpired(
                    requireNonNull(year), YearBeforeGifts.Claims.of(reworks.filed(before)), id, giftYears);
        }

        /**
         * The final returns' gifts the request carries back to the year before: each dying person's who filed in it and
         * gives the year before's claim (an empty claim carries nothing back).
         */
        Map<PersonId, GiftsBack> giftsBack(PersonalTaxRequest request) {
            var gifts = new LinkedHashMap<PersonId, GiftsBack>();
            request.getPeople().forEach(p -> {
                var claim = p.findGiftsClaimedInYearBefore();
                // A claim of the year before as last assessed carries nothing back: the year is as assessed.
                if (claim.isPresent()
                        && p.findDateOfDeath().isPresent()
                        && filed(lossYear.minusYears(1), p.getId())
                        && !claim.get().equals(yearBeforeClaim(p.getId()))) {
                    gifts.put(
                            p.getId(),
                            GiftsBack.builder()
                                    .ownGifts(p.getOwnGifts())
                                    .madeByThem(p.getGiftsMadeByThem())
                                    .estateGifts(p.getEstateGifts())
                                    .claim(claim.get())
                                    .build());
                }
            });
            return gifts;
        }

        /**
         * The year before's Schedule 9 line 34000 its filer chooses for the person with {@code gifts} of the year of
         * death in their pool, the losses {@code losses} to the preceding years carried back first, every other claim
         * of gifts held as last assessed: as much as its federal tax can use, up to its limit and pool.
         */
        Money yearBeforeChosen(PersonId id, GiftsBack gifts, Map<PersonId, T1ALossCarryback> losses) {
            var filed = reworked(seed(losses)::added, Map.of(id, gifts), null).filed(lossYear.minusYears(1));
            return getRequired(filed.people(), id)
                    .tax()
                    .findAllowableDonations()
                    .orElse(Money.ZERO);
        }

        /** The person's Schedule 9 line 34000 of the year before as last assessed. */
        Money yearBeforeClaim(PersonId id) {
            var tax = getRequired(assessed(lossYear.minusYears(1)).people(), id).tax();
            return tax.findAllowableDonations().orElse(Money.ZERO);
        }

        /**
         * The person's Schedule 9 line 9 limit of the year before (s. 118.1(1) "total gifts" (a)(ii): all of their
         * income, dying the year after), the year as the losses {@code losses} to the years before it leave it, or as
         * last assessed where they refuse: what a claim of it past the limit is taken to.
         */
        Money yearBeforeLimit(PersonId id, Map<PersonId, T1ALossCarryback> losses) {
            Year before = lossYear.minusYears(1);
            PersonalTaxResponse filed;
            try {
                filed = reworked(seed(losses)::added, Map.of(), null).filed(before);
            } catch (RefusedRequest refused) {
                filed = assessed(before);
            }
            return getRequired(filed.people(), id).tax().netIncome().atLeastZero();
        }

        /**
         * The most the person's return of the year before may claim with {@code gifts} of the year of death carried
         * back to it (s. 118.1(1) "total charitable gifts" (c)(i)(A), (B)): their own gifts of it and the five years
         * before, the year of death's, and the household's the others' claims as last assessed don't take; the year as
         * the losses {@code losses} to the years before it leave it, or as last assessed where they refuse.
         */
        Money yearBeforePool(PersonId id, Money gifts, Map<PersonId, T1ALossCarryback> losses) {
            Year before = lossYear.minusYears(1);
            PersonalTaxRequest reworked;
            try {
                reworked = reworked(seed(losses)::added, Map.of(), null).yearBefore();
            } catch (RefusedRequest refused) {
                reworked = null;
            }
            var year = reworked == null ? filings.get(before) : reworked;
            var assessed = assessed(before);
            var people = year.getPeople().stream()
                    .map(p -> heldAtDeducted(
                            p, getRequired(assessed.people(), p.getId()).tax()))
                    .toList();
            int i = IntStream.range(0, people.size())
                    .filter(k -> people.get(k).getId().equals(id))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(id + " didn't file the year before"));
            return pool(year, people, i, giftYears(before)).plus(gifts);
        }

        /**
         * The loss year's request as its reassessed years leave it: what it carries in changed as the year before it
         * now carries it on (s. 118.1(1) "total charitable gifts" (c): the gifts not deducted for a preceding year; s.
         * 118.61(1)'s A: the unused tuition determined at the end of the preceding year; s. 120.2(1)(a): the minimum
         * tax not deducted for a preceding year), its claims as {@link CarriedOn#appliedTo} has them.
         */
        PersonalTaxRequest lossYear(PersonalTaxRequest request, Applied applied) {
            var in =
                    applied.carriedOn().into(request, giftYears(request.getYear()), minimumTaxYears(request.getYear()));
            var carriedIn = in.isNone() ? request : in.appliedTo(request, minimumTaxYears(request.getYear()));
            var gifts = applied.gifts();
            return gifts == null || !gifts.rises()
                    ? carriedIn
                    : withoutGiftsCarriedBack(carriedIn, gifts, giftYears(request.getYear()));
        }

        /**
         * The year of death's request with what the year before took of its gifts taken from its pool (s. 118.1(1)
         * "total charitable gifts" (c): a gift is claimed once): each person's own and the household's they made,
         * and its claims of them cut ({@link YearBeforeGifts}); a claim not cut that is within its own gifts and the
         * household's but past what it deducted (line 9's limit) held at what it deducted, one past the gifts left to
         * be refused.
         */
        private static PersonalTaxRequest withoutGiftsCarriedBack(
                PersonalTaxRequest carriedIn, YearBeforeGifts.Plan gifts, int giftYears) {
            Money household = householdPool(carriedIn, giftYears);
            Money fromHousehold = Money.ZERO;
            var people = new ArrayList<PersonalTaxRequest.Taxpayer>();
            for (var p : carriedIn.getPeople()) {
                var id = p.getId();
                Money own = gifts.ownBack().getOrDefault(id, Money.ZERO);
                Money made = gifts.madeBack().getOrDefault(id, Money.ZERO);
                fromHousehold = fromHousehold.plus(made);
                var changed = p.withOwnGifts(p.getOwnGifts().minus(own).atLeastZero())
                        .withGiftsMadeByThem(p.getGiftsMadeByThem().minus(made).atLeastZero())
                        .withEstateGifts(p.getEstateGifts()
                                .minus(gifts.estateBack().getOrDefault(id, Money.ZERO))
                                .atLeastZero());
                var onFinal = gifts.finalClaims().get(id);
                if (onFinal != null) {
                    changed = cutTo(changed, onFinal, gifts.separateClaims().getOrDefault(id, Money.ZERO));
                } else if (gifts.heldFinal().containsKey(id)
                        && !claimed(p)
                                .isGreaterThan(ownPool(carriedIn, p, giftYears).plus(household))) {
                    changed = heldTo(
                            changed,
                            gifts.heldFinal().get(id),
                            gifts.heldSeparate().getOrDefault(id, Money.ZERO));
                }
                people.add(changed);
            }
            return carriedIn
                    .withDonations(carriedIn.getDonations().minus(fromHousehold).atLeastZero())
                    .withPeople(people);
        }

        /**
         * The preceding years reworked, oldest first: each filed with the losses {@code added} carries back to it and
         * what the years before it carry on changed (s. 152(6)(c): the year a loss goes to reassessed, and each
         * later one with the balances it leaves, s. 118.1(1) "total charitable gifts" (c), s. 118.61(1), s.
         * 120.2(1)(a)), through the year before the loss year. A year neither reaches is as last assessed.
         */
        private Reworks reworked(
                Function<Year, Map<PersonId, LossesCarriedBack>> added,
                Map<PersonId, GiftsBack> gifts,
                YearBeforeGifts.@Nullable Plan plan) {
            var years = new ArrayList<Rework>();
            var filed = new LinkedHashMap<TaxYear, PersonalTaxResponse>();
            var carried = CarriedOn.NONE;
            PersonalTaxRequest yearBefore = null;
            for (TaxYear reworked : filings.reworkedFrom(filings.asAssessed().firstKey())) {
                Year year = reworked.endsIn();
                var adding = added.apply(year);
                var in = carried.into(filings.get(year), giftYears(year), minimumTaxYears(year));
                boolean isYearBefore = year.equals(lossYear.minusYears(1));
                var giving = isYearBefore ? gifts : Map.<PersonId, GiftsBack>of();
                if (isYearBefore) {
                    yearBefore =
                            in.isNone() ? filings.get(year) : in.appliedTo(filings.get(year), minimumTaxYears(year));
                }
                var before = assessed(year);
                if (adding.values().stream().allMatch(LossesCarriedBack::isNone) && in.isNone() && giving.isEmpty()) {
                    filed.put(reworked, before);
                    continue;
                }
                var after = file(year, adding, in, giving);
                years.add(
                        Rework.builder().year(year).before(before).after(after).build());
                filed.put(reworked, after);
                var filers = before.people().keySet();
                var change = CarriedOn.change(filers, before.carriedForward(), after.carriedForward());
                if (!giving.isEmpty()) {
                    change = change.withoutGiftsOf(lossYear);
                    if (plan != null) {
                        // The gifts it carries on change by what the losses alone change and what the carry-back
                        // took of those the year of death reaches ({@link YearBeforeGifts}), never the gifts the year
                        // of death's claims took.
                        var losses = file(year, adding, in, Map.of());
                        var byLosses = CarriedOn.change(filers, before.carriedForward(), losses.carriedForward());
                        var own = new LinkedHashMap<PersonId, Map<Year, Money>>();
                        for (var id : filers) {
                            var mine = new TreeMap<Year, Money>();
                            var lost = byLosses.people().get(id);
                            if (lost != null) {
                                mine.putAll(lost.donations());
                            }
                            plan.ownTaken()
                                    .getOrDefault(id, Map.of())
                                    .forEach((k, t) -> mine.merge(k, t.negate(), Money::plus));
                            mine.values().removeIf(Money::isZero);
                            own.put(id, mine);
                        }
                        var household = new TreeMap<>(byLosses.donations());
                        plan.poolTaken().forEach((k, t) -> household.merge(k, t.negate(), Money::plus));
                        household.values().removeIf(Money::isZero);
                        change = change.withGifts(household, own, filers);
                    }
                }
                carried = carried.passedOn(filers, change);
            }
            return Reworks.builder()
                    .years(years)
                    .filed(filed)
                    .carriedOn(carried)
                    .yearBefore(yearBefore)
                    .build();
        }

        /**
         * The year as last assessed, with {@code added} carried back to it, {@code carriedIn} its carry-ins and the
         * final returns' {@code gifts} carried back to it.
         */
        private PersonalTaxResponse file(
                Year earlier,
                Map<PersonId, LossesCarriedBack> added,
                CarriedOn carriedIn,
                Map<PersonId, GiftsBack> gifts) {
            var assessed = assessed(earlier);
            var adding = new HashMap<PersonId, LossesCarriedBack>();
            added.forEach((id, more) -> {
                if (!more.isNone()) {
                    adding.put(id, more);
                }
            });
            if (adding.isEmpty() && carriedIn.isNone() && gifts.isEmpty()) {
                return assessed;
            }
            var base = filings.get(earlier);
            var filed = Filed.builder()
                    .year(earlier)
                    .added(adding)
                    .carriedIn(carriedIn)
                    .gifts(gifts)
                    .build();
            return filings.filed(earlier, filed, () -> {
                var withLosses = base.withPeople(base.getPeople().stream()
                        .map(p -> adding.containsKey(p.getId())
                                ? withAdded(earlier, base, p, getRequired(adding, p.getId()), assessed)
                                : p)
                        .toList());
                var withCarriedIn =
                        carriedIn.isNone() ? withLosses : carriedIn.appliedTo(withLosses, minimumTaxYears(earlier));
                return gifts.isEmpty() ? withCarriedIn : withGiftsBack(withCarriedIn, gifts, assessed);
            });
        }

        /**
         * The year before with the final returns' gifts of the year of death in their pools, the latest of them (s.
         * 118.1(1) "total charitable gifts" (c)(i)(B), s. 118.1(2.1)), and their claim the one given (s. 118.1(3), s.
         * 152(6)(c)); every other return's claim of gifts held as last assessed: a reassessment for one person's gifts
         * reassesses no claim of another's.
         */
        private PersonalTaxRequest withGiftsBack(
                PersonalTaxRequest year, Map<PersonId, GiftsBack> gifts, PersonalTaxResponse assessed) {
            return year.withPeople(year.getPeople().stream()
                    .map(p -> {
                        var back = gifts.get(p.getId());
                        if (back == null) {
                            return heldAtDeducted(
                                    p, getRequired(assessed.people(), p.getId()).tax());
                        }
                        var own = new TreeMap<>(p.getOwnGiftsCarriedForward());
                        if (back.gifts().isPositive()) {
                            own.merge(lossYear, back.gifts(), Money::plus);
                        }
                        return p.withOwnGiftsCarriedForward(own)
                                .withEstateGifts(p.getEstateGifts().plus(back.estateGifts()))
                                .withGiftsClaimed(back.claim());
                    })
                    .toList());
        }

        private int giftYears(Year year) {
            return rules.donationCarryForwardYears(year);
        }

        private int minimumTaxYears(Year year) {
            return rules.minimumTaxCarryForwardYears(year);
        }

        /** The year as last assessed. */
        private PersonalTaxResponse assessed(Year earlier) {
            return filings.filed(earlier, Filed.asAssessed(earlier), () -> {
                var base = filings.get(earlier);
                if (!earlier.equals(lossYear.minusYears(1)) || dyingWithOpenLivingGifts.isEmpty()) {
                    return base;
                }
                var filed = filedInItsPlace(base);
                var capped = new HashMap<PersonId, Money>();
                for (var id : dyingWithOpenLivingGifts) {
                    var tax = getRequired(filed.people(), id).tax();
                    Money donated = tax.findAllowableDonations().orElse(Money.ZERO);
                    if (donated.toWorking()
                            .isGreaterThan(tax.netIncome().atLeastZero().times(Rate.of("0.75")))) {
                        var asLiving = base.withPeople(base.getPeople().stream()
                                .map(p -> p.getId().equals(id)
                                        ? p.withDiesNextYear(false).withNetCapitalLossForYearClaimed(null)
                                        : p)
                                .toList());
                        Money livingDonated = getRequired(
                                        filedInItsPlace(asLiving).people(), id)
                                .tax()
                                .findAllowableDonations()
                                .orElse(Money.ZERO);
                        if (livingDonated.isLessThan(donated)) {
                            capped.put(id, livingDonated);
                        }
                    }
                }
                if (capped.isEmpty()) {
                    return base;
                }
                return base.withPeople(base.getPeople().stream()
                        .map(p ->
                                capped.containsKey(p.getId()) ? p.withGiftsClaimed(getRequired(capped, p.getId())) : p)
                        .toList());
            });
        }

        /**
         * The person's losses with what is carried back added (s. 111(1)(a), (b)): to the pool, and to a claim the
         * request gives only where the year as last assessed deducted all it could of the losses carried in, those
         * of earlier years being deducted first (s. 111(3)(b)). A claim left out is the most the year can use, the
         * carry-back included; a claim given is raised by the whole of it, s. 111(1)(a) having no income limit.
         */
        private PersonalTaxRequest.Taxpayer withAdded(
                Year earlier,
                PersonalTaxRequest base,
                PersonalTaxRequest.Taxpayer p,
                LossesCarriedBack added,
                PersonalTaxResponse assessed) {
            var tax = getRequired(assessed.people(), p.getId()).tax();
            var changed = p;
            if (added.nonCapital().isPositive()) {
                // The loss year's is a balance of its own, deducted after the earlier years' (s. 111(3)(b)(i)).
                changed = changed.withNonCapitalLosses(
                        NonCapitalLosses.plus(p.getNonCapitalLosses(), lossYear, added.nonCapital()));
                var claim = p.findNonCapitalLossesClaimed();
                Money pool = Money.sum(NonCapitalLosses.claimable(earlier, p.getNonCapitalLosses())
                        .values());
                if (claim.isPresent()
                        && !tax.findNonCapitalLossDeduction().orElse(Money.ZERO).isLessThan(pool)) {
                    changed = changed.withNonCapitalLossesClaimed(claim.get().plus(added.nonCapital()));
                }
            }
            if (added.netCapital().isPositive()) {
                // The loss year's net capital loss, at its own rate, is a balance of its own, applied after the earlier
                // years' (s. 111(3)(b)(ii)) and deducted at the year's rate (s. 111(1.1)(a)).
                var rates = InclusionRates.ofCalendarYears(
                        earlier, rules.capitalGainsInclusionRate(earlier), base.getLawChanges());
                var losses = NetCapitalLosses.of(p.getNetCapitalLosses());
                var more = losses.plus(lossYear, added.netCapital());
                changed = changed.withNetCapitalLosses(more.balances());
                var claim = p.findNetCapitalLossesClaimed();
                // In the year before a death the year's own loss comes first too (s. 111(2), (3)(b)(ii)): the claim is
                // raised only where that year claimed all of its own.
                boolean ownClaimed =
                        !p.isDiesNextYear() || tax.netCapitalLossForYear().isZero();
                if (claim.isPresent() && ownClaimed && tookAllItCould(tax, appliedWithoutClaim(earlier, base, p))) {
                    // The claim is at the year's rate: raised by what the loss adds to the most it may be, so a claim
                    // of them all stays all of them, to the cent.
                    Money gains = tax.findTaxableCapitalGains().orElse(Money.ZERO);
                    changed = changed.withNetCapitalLossesClaimed(
                            claim.get().plus(most(p, more, gains, rates)).minus(most(p, losses, gains, rates)));
                }
            }
            return changed;
        }

        /**
         * The most line 25300 may claim of {@code losses}: at the year's rate, or in the year before a death what the
         * gains take at it and the rest at the loss years' own (s. 111(2)(b)).
         */
        private static Money most(
                PersonalTaxRequest.Taxpayer p, NetCapitalLosses<Year> losses, Money gains, InclusionRates<Year> rates) {
            return p.isDiesNextYear() ? losses.mostAgainstAnyIncome(gains, rates) : losses.atTheYearsRate(rates);
        }

        /** Whether the return's claim took at least what the most the year can use takes of each balance. */
        private static boolean tookAllItCould(PersonalTax tax, PersonalTax unclaimed) {
            return unclaimed.netCapitalLossesApplied().entrySet().stream()
                    .allMatch(e -> !tax.netCapitalLossesApplied()
                            .getOrDefault(e.getKey(), Money.ZERO)
                            .isLessThan(e.getValue()));
        }

        /** The person's return of the year as last assessed had it left its claim of net capital losses out. */
        private PersonalTax appliedWithoutClaim(Year earlier, PersonalTaxRequest base, PersonalTaxRequest.Taxpayer p) {
            var unclaimed = filings.filed(
                    earlier,
                    Filed.builder()
                            .year(earlier)
                            .added(Map.of())
                            .unclaimed(p.getId())
                            .build(),
                    () -> base.withPeople(base.getPeople().stream()
                            .map(q -> q.getId().equals(p.getId()) ? q.withNetCapitalLossesClaimed(null) : q)
                            .toList()));
            return getRequired(unclaimed.people(), p.getId()).tax();
        }
    }

    /**
     * A return's claims of gifts as last assessed ({@link #heldAsAssessed}), its final return's held at what it deducted:
     * the part of a claim past line 34000's limit deducted nothing, and the gifts it names are those another's claim,
     * or a raise, may take (s. 118.1(1) "total charitable gifts", "to the extent it is not otherwise included in
     * determining an amount that is deducted").
     */
    private static PersonalTaxRequest.Taxpayer heldAtDeducted(PersonalTaxRequest.Taxpayer p, PersonalTax tax) {
        var held = heldAsAssessed(p, tax);
        Money deducted = tax.findAllowableDonations().orElse(Money.ZERO);
        return held.findGiftsClaimed().filter(c -> c.isGreaterThan(deducted)).isPresent()
                ? held.withGiftsClaimed(deducted)
                : held;
    }

    /** A return's claims of gifts its request leaves out, given as {@code tax} filed them (Schedule 9 line 34000). */
    private static PersonalTaxRequest.Taxpayer heldAsAssessed(PersonalTaxRequest.Taxpayer p, PersonalTax tax) {
        var held = p.findGiftsClaimed().isPresent()
                ? p
                : p.withGiftsClaimed(tax.findAllowableDonations().orElse(Money.ZERO));
        var separate = p.findRightsOrThingsReturn()
                .filter(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                .orElse(null);
        if (separate == null
                || separate.findClaims()
                        .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed)
                        .isPresent()) {
            return held;
        }
        var claims =
                separate
                        .findClaims()
                        .orElseGet(() -> PersonalTaxRequest.SeparateReturnClaims.builder()
                                .build())
                        .toBuilder()
                        .giftsClaimed(tax.findRightsOrThingsDonations().orElse(Money.ZERO))
                        .build();
        return held.withRightsOrThingsReturn(separate.toBuilder().claims(claims).build());
    }

    /** The gifts a person's request claims: their final return's and an elected separate return's. */
    private static Money claimed(PersonalTaxRequest.Taxpayer p) {
        Money separate = p.findRightsOrThingsReturn()
                .filter(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                .flatMap(PersonalTaxRequest.RightsOrThingsReturn::findClaims)
                .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed)
                .orElse(Money.ZERO);
        return p.findGiftsClaimed().orElse(Money.ZERO).plus(separate);
    }

    /**
     * The person's claims given past what they deducted held there ({@link YearBeforeGifts.Plan#heldFinal}): the final
     * return's line 34000 at most {@code onFinal}, an elected separate return's at most {@code onSeparate}; a claim
     * left out stays out.
     */
    private static PersonalTaxRequest.Taxpayer heldTo(PersonalTaxRequest.Taxpayer p, Money onFinal, Money onSeparate) {
        var held = p.findGiftsClaimed().filter(c -> c.isGreaterThan(onFinal)).isPresent()
                ? p.withGiftsClaimed(onFinal)
                : p;
        var separate = held.findRightsOrThingsReturn()
                .filter(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                .orElse(null);
        var claims = separate == null ? null : separate.findClaims().orElse(null);
        if (separate == null
                || claims == null
                || claims.findGiftsClaimed()
                        .filter(c -> c.isGreaterThan(onSeparate))
                        .isEmpty()) {
            return held;
        }
        return held.withRightsOrThingsReturn(separate.toBuilder()
                .claims(claims.toBuilder().giftsClaimed(onSeparate).build())
                .build());
    }

    /** The person's claims cut: the final return's line 34000 to {@code onFinal}, an elected separate return's to {@code onSeparate}. */
    private static PersonalTaxRequest.Taxpayer cutTo(PersonalTaxRequest.Taxpayer p, Money onFinal, Money onSeparate) {
        var cut = p.findGiftsClaimed().isPresent() || onFinal.isPositive() ? p.withGiftsClaimed(onFinal) : p;
        var separate = cut.findRightsOrThingsReturn()
                .filter(PersonalTaxRequest.RightsOrThingsReturn::isElected)
                .orElse(null);
        var claims = separate == null ? null : separate.findClaims().orElse(null);
        if (separate == null || claims == null || claims.findGiftsClaimed().isEmpty()) {
            return cut;
        }
        return cut.withRightsOrThingsReturn(separate.toBuilder()
                .claims(claims.toBuilder().giftsClaimed(onSeparate).build())
                .build());
    }

    /**
     * What person {@code i} of {@code people} may claim of gifts in {@code year}: their own, and the household's the
     * other's claim given doesn't take ({@link #householdTaken}; s. 118.1(1) "total charitable gifts" (c)(i)).
     */
    private static Money pool(PersonalTaxRequest year, List<PersonalTaxRequest.Taxpayer> people, int i, int giftYears) {
        Money household = householdPool(year, giftYears);
        Money others = people.size() < 2
                ? Money.ZERO
                : householdTaken(year, people, giftYears, household).get(1 - i);
        return ownPool(year, people.get(i), giftYears).plus(household.minus(others));
    }

    /**
     * What each of a couple's claims given takes of the household's gifts {@code household}, each past their own: an
     * estate's gifts come last in its return's claim, after its own and what the other's claim leaves of the
     * household's (made when the estate transfers them, s. 118.1(5)(b): in a later year s. 118.1(2.1) takes the
     * earlier gifts first; within the year, by convention, docs/model/personal-tax.md, Conventions, The estate's gifts
     * last). So the second's claim past their own and
     * their estate's takes the household's first, then the first's past their own, then the second's of what's left
     * before their estate's, as the year's carry-forward reads them (YearBeforeGifts' Left).
     */
    private static List<Money> householdTaken(
            PersonalTaxRequest year, List<PersonalTaxRequest.Taxpayer> people, int giftYears, Money household) {
        var first = people.getFirst();
        var second = people.get(1);
        Money secondPast =
                claimed(second).minus(ownGifts(year, second, giftYears)).atLeastZero();
        Money firstTakes = claimed(first)
                .minus(ownGifts(year, first, giftYears))
                .atLeastZero()
                .min(household
                        .minus(secondPast
                                .minus(second.getEstateGiftsItMayClaim())
                                .atLeastZero())
                        .atLeastZero());
        return List.of(firstTakes, secondPast.min(household.minus(firstTakes)));
    }

    /**
     * A person's own gifts of the year and those carried in that it may claim (of the {@code giftYears} before), and
     * their estate's.
     */
    private static Money ownPool(PersonalTaxRequest year, PersonalTaxRequest.Taxpayer p, int giftYears) {
        return ownGifts(year, p, giftYears).plus(p.getEstateGiftsItMayClaim());
    }

    /** A person's own gifts of the year and those carried in that it may claim, their estate's aside. */
    private static Money ownGifts(PersonalTaxRequest year, PersonalTaxRequest.Taxpayer p, int giftYears) {
        return p.getOwnGifts()
                .plus(Money.sum(CarriedOn.within(p.getOwnGiftsCarriedForward(), year.getYear(), giftYears)
                        .values()));
    }

    /** The household's gifts of the year and those carried in that it may claim. */
    private static Money householdPool(PersonalTaxRequest year, int giftYears) {
        return year.getDonations()
                .plus(Money.sum(CarriedOn.within(year.getDonationsCarriedForward(), year.getYear(), giftYears)
                        .values()));
    }

    /**
     * The household's tax for a year as a reassessment has it, every return's total payable (T1 line 43500), a
     * separate return of rights or things' with it (s. 70(2)): the deceased owes it beside the final return's, and a
     * carry-back that lowers the one total the two returns share (s. 118.93) can raise it, so the {@link
     * PersonalTaxResponse.Reassessed} rows' change counts it.
     */
    static Money payable(PersonalTaxResponse response) {
        return response.people().values().stream()
                .map(p -> p.tax().everyReturnsTax())
                .collect(Money.summing());
    }
}
