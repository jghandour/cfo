package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.AllowanceAmounts;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The statements of estimated income a half's filing holds (OAS Act s. 14, and the province's for its top-up): each
 * the applicant and the spouse could file tried, the one that pays most in the months it reaches filed, chosen once for
 * the payment period and kept for its other half.
 */
@RequiredArgsConstructor
final class GisStatements {

    private final ByProvince<ProvincialGisSupplement> supplements;
    private final ProvincialGisStatements provincialStatements;

    /**
     * A person's request for the month (GisRequests.request), with whether a spouse on the pension is paid the
     * province's top-up, from the spouse's own request.
     */
    Optional<GisRequest.GisRequestBuilder> request(
            BenefitSchedule.Inputs inputs, PersonId id, @Nullable PersonId spouse, YearMonth month, GisYear year) {
        return GisRequests.request(
                inputs,
                id,
                spouse,
                month,
                (s, pensioner, m) -> spouseReceivesProvincialSupplement(inputs, s, pensioner, m, year),
                year);
    }

    private GisCalculator.GisMonth gis(
            GisYear year,
            GisRequest.GisRequestBuilder request,
            BenefitSchedule.Inputs inputs,
            YearMonth month,
            PersonId applicant,
            @Nullable PersonId spouse) {
        var asked = request.month(month.withMonth(month.getMonthValue() <= 6 ? 1 : 7))
                .prices(InflationIndexRequest.of(inputs.inflation()))
                .build();
        return chosen(year, asked, inputs, applicant, spouse).response().month(month);
    }

    /**
     * The half's filing, asked once a year: chosen once for the payment period ({@link #filed}), and kept for its other
     * half with the request each month was asked with. Reads what was filed but files nothing.
     */
    private GisFiling chosen(
            GisYear year,
            GisRequest asked,
            BenefitSchedule.Inputs inputs,
            PersonId applicant,
            @Nullable PersonId spouse) {
        var key = GisYear.Asked.builder()
                .request(asked)
                .applicant(applicant)
                .spouse(spouse)
                .build();
        var known = year.chosenCache.get(key);
        if (known == null) {
            known = filed(inputs, asked, applicant, spouse, year);
            year.chosenCache.put(key, known);
        }
        return known;
    }

    /** As {@link #chosen}, and files the half's statements on {@code inputs.statementsFiled()}. */
    GisFiling file(
            GisYear year,
            GisRequest.GisRequestBuilder request,
            BenefitSchedule.Inputs inputs,
            YearMonth month,
            PersonId applicant,
            @Nullable PersonId spouse) {
        var asked = request.month(month.withMonth(month.getMonthValue() <= 6 ? 1 : 7))
                .prices(InflationIndexRequest.of(inputs.inflation()))
                .build();
        var known = chosen(year, asked, inputs, applicant, spouse);
        var half = asked.getMonth();
        var period = BenefitYear.of(half);
        var statements = inputs.statementsFiled();
        statements.asked(applicant, spouse, month, asked);
        var previous = statements.find(applicant, spouse, period).orElse(null);
        if (previous == null || !previous.half().equals(half)) {
            var later = known.later();
            var first = known.statements();
            statements.file(
                    applicant,
                    period,
                    StatementsFiled.Filed.builder()
                            .half(half)
                            .spouse(spouse)
                            .first(previous == null ? first : previous.atEnd().keeping(first))
                            .thenFrom(known.laterFrom())
                            .then(later == null ? null : later.statements())
                            .build());
        }
        return known;
    }

    /**
     * The half's benefits with the statements of estimated income that pay most in the months they reach (OAS Act s.
     * 14: filing is the filer's choice, "may"), the applicant's and the spouse's each tried with and without, and with
     * each the province's own statements for its top-up (the filer's choice too). Each statement is for the payment
     * period (s. 14(1): the application is "in respect of a current payment period"), chosen once ({@link Weighing}):
     * in the period's first half asked, on the months of the whole period; the later half keeps what was filed, and a
     * filer who filed nothing may still file, the deadlines running past the period (s. 14(2) to (6)), its statement
     * reaching the earlier half's months too. A filer may file again for a later event in the period ({@link
     * #withLater}). A request asked again in a half that has chosen files what was chosen.
     */
    private GisFiling filed(
            BenefitSchedule.Inputs inputs,
            GisRequest asked,
            PersonId applicant,
            @Nullable PersonId spouse,
            GisYear year) {
        var half = asked.getMonth();
        var filer = spouse == null
                        || (asked.getSpouse() == GisRequest.Spouse.NONE
                                && asked.findSpouseInformation().isEmpty())
                ? null
                : spouse;
        var stored = inputs.statementsFiled()
                .find(applicant, spouse, BenefitYear.of(half))
                .orElse(null);
        var weighing = new Weighing(inputs, applicant, spouse, filer, stored, half, year);
        var earlier = weighing.earlier;
        boolean sameHalf = weighing.sameHalf;
        var own = statements(inputs, applicant, half, earlier, sameHalf, earlier == null ? null : earlier.own());
        var theirs = statements(inputs, filer, half, earlier, sameHalf, earlier == null ? null : earlier.theirs());
        GisFiling best = null;
        for (var ownStatement : own) {
            for (var spouseStatement : theirs) {
                var request = asked.withEstimatedIncome(ownStatement).withSpouseEstimatedIncome(spouseStatement);
                var tried = provincially(weighing, request, year.answer(request), own.size() * theirs.size());
                if (tried.isPresent()
                        && (best == null || tried.get().paidInReach().isGreaterThan(best.paidInReach()))) {
                    best = tried.get();
                }
            }
        }
        return withLater(weighing, asked, requireNonNull(best, "the filing as made is always one"));
    }

    /**
     * The filing with a statement for a later event in the period where it pays more from its month (to the half's
     * end, and from the period's first half the next half's too): s. 14(2) and (4), and the province's Act, give a
     * statement for each event "in a current payment period", nothing limiting a period to one, and one filed for a
     * later event supersedes the earlier statement from the month it applies from (s. 14(7)), the months before paid on
     * the earlier (the reading: docs/model/gis.md, Readings). For a filer whose statement the half files, each event
     * whose statement first applies in a later month of the half is tried, the OAS Act's, the province's, or both; one
     * at a time (a convention). A half that has chosen files what it chose.
     */
    private GisFiling withLater(Weighing weighing, GisRequest asked, GisFiling first) {
        if (weighing.year.askingAgain) {
            return first;
        }
        var stored = weighing.stored;
        if (weighing.sameHalf) {
            var then = requireNonNull(stored).then();
            var from = stored.thenFrom();
            if (then == null || from == null) {
                return first;
            }
            return trial(weighing, asked, then)
                    .map(later -> merged(first, later, from))
                    .orElse(first);
        }
        var half = asked.getMonth();
        YearMonth last = half.plusMonths(5);
        var filed = first.statements();
        var best = first;
        // A first half's filing weighed against another already holds what it pays in reach.
        Money most = weighing.stored == null ? first.reached() : null;
        for (boolean spouses : List.of(false, true)) {
            var id = spouses ? weighing.filer : weighing.applicant;
            var statement = spouses ? filed.theirs() : filed.own();
            var event = spouses ? filed.theirEvent() : filed.ownEvent();
            if (id == null || (statement == null && event == null)) {
                continue;
            }
            // Each statement's first month in the period is the calculator's (s. 14(7); the province's Act's own).
            YearMonth since = latest(
                    statement == null ? null : appliesFrom(first.response(), spouses),
                    event == null ? null : provincialFrom(first.response(), spouses));
            var oas = new LinkedHashMap<EventKey, GisRequest.EstimatedIncome>();
            var froms = new LinkedHashMap<EventKey, YearMonth>();
            for (var later : weighing.inputs.estimatedIncomes().candidates(id, half)) {
                var key = EventKey.of(later.getEvent(), later.getMonth());
                var from = requireNonNull(appliesFrom(
                        weighing.year.answer(oasOnly(asked, replaced(filed, spouses, later, null, true))), spouses));
                froms.put(key, from);
                if (from.isAfter(since) && !from.isAfter(last)) {
                    oas.put(key, later);
                }
            }
            var provincial = new LinkedHashMap<EventKey, EstimatedIncomes.ProvincialEvent>();
            for (var later : weighing.inputs.estimatedIncomes().provincialEvents(id, half)) {
                var key = EventKey.of(later.kind(), later.month());
                if (!froms.containsKey(key) || oas.containsKey(key)) {
                    provincial.put(key, later);
                }
            }
            var keys = new LinkedHashSet<>(oas.keySet());
            keys.addAll(provincial.keySet());
            for (var key : keys) {
                var withOas = oas.get(key);
                var withProvincial = provincial.get(key);
                var from = froms.get(key);
                var trials = new LinkedHashMap<StatementsFiled.Statements, Optional<GisFiling>>();
                if (from == null) {
                    var alone = replaced(filed, spouses, null, withProvincial, false);
                    var tried = trial(weighing, asked, alone);
                    trials.put(alone, tried);
                    from = tried.map(f -> provincialFrom(f.response(), spouses)).orElse(null);
                    if (from == null || !from.isAfter(since) || from.isAfter(last)) {
                        continue;
                    }
                }
                var tries = new ArrayList<StatementsFiled.Statements>();
                if (withOas != null) {
                    tries.add(replaced(filed, spouses, withOas, null, true));
                }
                if (withProvincial != null) {
                    tries.add(replaced(filed, spouses, null, withProvincial, false));
                }
                // Two maps filled apart (an event the OAS Act's statement takes, the province's): either may lack it.
                //noinspection ConditionCoveredByFurtherCondition
                if (withOas != null && withProvincial != null) {
                    tries.add(replaced(filed, spouses, withOas, withProvincial, true));
                }
                for (var statements : tries) {
                    var later = trials.containsKey(statements)
                            ? requireNonNull(trials.get(statements))
                            : trial(weighing, asked, statements);
                    if (later.isEmpty()) {
                        continue;
                    }
                    var tried = merged(first, later.get(), from);
                    Money paid = inReach(weighing, tried.response(), later.get().request(), half);
                    if (most == null) {
                        most = inReach(weighing, first.response(), first.request(), half);
                    }
                    if (paid.isGreaterThan(most)) {
                        best = tried;
                        most = paid;
                    }
                }
            }
        }
        return best;
    }

    /** A later event's statement: its kind and month. */
    @Builder(toBuilder = true)
    private record EventKey(GisRequest.EstimatedIncome.Event kind, YearMonth month) {
        EventKey {
            requireNonNull(kind);
            requireNonNull(month);
        }

        static EventKey of(GisRequest.EstimatedIncome.Event kind, YearMonth month) {
            return EventKey.builder().kind(kind).month(month).build();
        }
    }

    /** The filed statements with one filer's replaced: the OAS Act's where given (or kept), the province's likewise. */
    private static StatementsFiled.Statements replaced(
            StatementsFiled.Statements filed,
            boolean spouses,
            GisRequest.@Nullable EstimatedIncome statement,
            EstimatedIncomes.@Nullable ProvincialEvent event,
            boolean oas) {
        var builder = filed.toBuilder();
        if (spouses) {
            if (oas) {
                builder.theirs(statement);
            }
            if (event != null) {
                builder.theirEvent(event);
            }
        } else {
            if (oas) {
                builder.own(statement);
            }
            if (event != null) {
                builder.ownEvent(event);
            }
        }
        return builder.build();
    }

    /** The first month the filer's OAS Act statement applies to in the period, as the calculator has it (s. 14(7)). */
    private static @Nullable YearMonth appliesFrom(GisCalculator.GisResponse response, boolean spouses) {
        return (spouses ? response.findSpouseEstimatedIncome() : response.findEstimatedIncome())
                .map(GisCalculator.Estimate::from)
                .orElse(null);
    }

    /** The first month the filer's statement with the province applies to in the period, as the calculator has it. */
    private static @Nullable YearMonth provincialFrom(GisCalculator.GisResponse response, boolean spouses) {
        var estimate = spouses ? response.spouseProvincialEstimatedIncome() : response.provincialEstimatedIncome();
        return estimate == null ? null : estimate.from();
    }

    /** The request with the statements but none with the province, as {@link #trial} first asks it. */
    private static GisRequest oasOnly(GisRequest asked, StatementsFiled.Statements statements) {
        return asked.withEstimatedIncome(statements.own())
                .withSpouseEstimatedIncome(statements.theirs())
                .withProvincialEstimatedIncome(null)
                .withSpouseProvincialEstimatedIncome(null);
    }

    private static YearMonth latest(@Nullable YearMonth one, @Nullable YearMonth other) {
        if (one == null) {
            return requireNonNull(other);
        }
        return other == null || one.isAfter(other) ? one : other;
    }

    /** The first filing's response with the later one's months from {@code from}. */
    private static GisFiling merged(GisFiling first, GisFiling later, YearMonth from) {
        var months = new ArrayList<GisCalculator.GisMonth>(12);
        for (var month : first.response().months()) {
            months.add(month.month().isBefore(from) ? month : later.response().month(month.month()));
        }
        return first.toBuilder()
                .response(first.response().toBuilder().months(months).build())
                .laterFrom(from)
                .later(later)
                .build();
    }

    /**
     * What the response pays in the half, and from the period's first half the next half's on the request, none past
     * the applicant's death, and without the spouse's statements past the spouse's (the plan's December 31): a filer
     * who has died files nothing for months after.
     */
    private Money inReach(Weighing weighing, GisCalculator.GisResponse response, GisRequest request, YearMonth half) {
        Money paid = paid(response, half);
        var next = half.plusMonths(6);
        var inputs = weighing.inputs;
        if (BenefitYear.of(next).equals(BenefitYear.of(half)) && inputs.isAliveOn(weighing.applicant, next.atDay(1))) {
            var spouse = weighing.spouse;
            var asked = spouse != null && !inputs.isAliveOn(spouse, next.atDay(1))
                    ? request.withSpouseEstimatedIncome(null).withSpouseProvincialEstimatedIncome(null)
                    : request;
            paid = paid.plus(paid(weighing.year.answer(asked.withMonth(next)), next));
        }
        return paid;
    }

    /** The request with the statements, the province's filled on what they pay; none where one gives none. */
    private Optional<GisFiling> trial(Weighing weighing, GisRequest asked, StatementsFiled.Statements statements) {
        var request = oasOnly(asked, statements);
        var response = weighing.year.answer(request);
        var without = GisFiling.builder().request(request).response(response).build();
        if ((statements.ownEvent() == null && statements.theirEvent() == null)
                || !paysGis(response, request.getMonth())) {
            return Optional.of(without);
        }
        var filing = ProvincialGisStatements.Filing.builder()
                .asked(request)
                .province(supplements.get(request.getProvince()))
                .applicant(weighing.applicant)
                .spouse(weighing.filer)
                .own(statements.ownEvent())
                .theirs(statements.theirEvent())
                .build();
        return provincialStatements.filled(weighing.inputs, filing, response, weighing.year);
    }

    /**
     * How a half's filings are weighed against each other: by what each pays in the months it reaches (the applicant's
     * benefits, the spouse's Allowance in their request, and the province's top-up), so each is filed only where it
     * pays more than the base year does (the owner's convention, 2026-11-06), over the payment period's months
     * together:
     * <ul>
     *   <li>in the first half asked, its months and the next half's, as the request asked for its first month pays
     *       them (the base year's returns and the facts being the period's; none past the applicant's death);
     *   <li>in the next half, its months, and for a statement filed there by one who filed nothing in the first half,
     *       what it pays more in that half's months, each worked again with it on the request it was asked with: it
     *       applies from the period's start (or s. 14(7)'s month), however late it is filed. Paid with the half's first
     *       payment; the owner's convention (2026-11-06): one that would pay less than was paid in any of those months,
     *       of any benefit ({@link GisArrears#anyLess}), isn't filed, so nothing paid is recovered.
     * </ul>
     * A half with only the filing as made isn't weighed.
     */
    private final class Weighing {
        private final BenefitSchedule.Inputs inputs;
        private final PersonId applicant;
        private final @Nullable PersonId spouse;
        private final @Nullable PersonId filer;
        /** What the period's earlier or this half filed. */
        private final StatementsFiled.@Nullable Filed stored;
        /** The statements this half starts from: this half's first where it has chosen, else the earlier's at its end. */
        private final StatementsFiled.@Nullable Statements earlier;

        private final boolean sameHalf;
        private final GisYear year;
        private @Nullable Map<YearMonth, GisArrears> asFiled;

        Weighing(
                BenefitSchedule.Inputs inputs,
                PersonId applicant,
                @Nullable PersonId spouse,
                @Nullable PersonId filer,
                StatementsFiled.@Nullable Filed stored,
                YearMonth half,
                GisYear year) {
            this.inputs = inputs;
            this.applicant = applicant;
            this.spouse = spouse;
            this.filer = filer;
            this.stored = stored;
            this.sameHalf = stored != null && stored.half().equals(half);
            this.earlier = stored == null ? null : sameHalf ? stored.first() : stored.atEnd();
            this.year = year;
        }

        /** The filing with what it pays in the months it reaches, none where it would pay back less. */
        Optional<GisFiling> weighed(GisFiling chosen, int filings) {
            if (filings <= 1) {
                return Optional.of(chosen.toBuilder().reached(null).build());
            }
            var half = chosen.request().getMonth();
            if (stored == null || sameHalf) {
                return Optional.of(chosen.toBuilder()
                        .reached(inReach(this, chosen.response(), chosen.request(), half))
                        .build());
            }
            Money paid = paid(chosen.response(), half);
            var filed = requireNonNull(earlier);
            var late = chosen.statements();
            if (!filedLate(chosen, filed) || (filer == null && reachesOnlyFrom(chosen.response(), half))) {
                return Optional.of(chosen.toBuilder().reached(paid).build());
            }
            var withLate =
                    earlierHalf(month -> filed.keeping(requireNonNull(stored).inEffect(month), late));
            var asFiled = asFiled();
            if (withLate.entrySet().stream()
                    .anyMatch(m -> m.getValue().anyLess(asFiled.getOrDefault(m.getKey(), GisArrears.NONE)))) {
                return Optional.empty();
            }
            var arrears = GisArrears.NONE;
            for (var month : withLate.entrySet()) {
                arrears = arrears.plus(month.getValue().minus(asFiled.getOrDefault(month.getKey(), GisArrears.NONE)));
            }
            return Optional.of(chosen.toBuilder()
                    .reached(paid.plus(arrears.total()))
                    .arrears(arrears)
                    .build());
        }

        private Map<YearMonth, GisArrears> asFiled() {
            if (asFiled == null) {
                asFiled = earlierHalf(requireNonNull(stored)::inEffect);
            }
            return asFiled;
        }

        /**
         * What each of the earlier half's months pays with the statements in effect in it, on the request it was asked
         * with.
         */
        private Map<YearMonth, GisArrears> earlierHalf(Function<YearMonth, StatementsFiled.Statements> inEffect) {
            var filed = requireNonNull(stored);
            var months = new LinkedHashMap<GisRequest, Map<StatementsFiled.Statements, List<YearMonth>>>();
            inputs.statementsFiled()
                    .asked(applicant, spouse, BenefitYear.of(filed.half()))
                    .forEach((month, request) -> {
                        if (month.isBefore(filed.half().plusMonths(6))) {
                            months.computeIfAbsent(request, _ -> new LinkedHashMap<>())
                                    .computeIfAbsent(inEffect.apply(month), _ -> new ArrayList<>())
                                    .add(month);
                        }
                    });
            var paid = new LinkedHashMap<YearMonth, GisArrears>();
            for (var asked : months.entrySet()) {
                for (var each : asked.getValue().entrySet()) {
                    var statements = each.getKey();
                    var request = asked.getKey()
                            .withEstimatedIncome(statements.own())
                            .withSpouseEstimatedIncome(statements.theirs());
                    var response = year.answer(request);
                    if ((statements.ownEvent() != null || statements.theirEvent() != null)
                            && paysGis(response, request.getMonth())) {
                        var filing = ProvincialGisStatements.Filing.builder()
                                .asked(request)
                                .province(supplements.get(request.getProvince()))
                                .applicant(applicant)
                                .spouse(filer)
                                .own(statements.ownEvent())
                                .theirs(statements.theirEvent())
                                .noneWhereNotGiven(true)
                                .build();
                        response = provincialStatements
                                .filled(inputs, filing, response, year)
                                .map(GisFiling::response)
                                .orElse(response);
                    }
                    for (var month : each.getValue()) {
                        paid.put(month, GisArrears.NONE.plus(response.month(month)));
                    }
                }
            }
            return paid;
        }
    }

    /**
     * Whether the applicant's statements apply from the half or later (s. 14(7), as the calculator has it): with no
     * spouse in the request, each month is paid on its own income alone (s. 12(1)(a), 12.1(1)(a)), so the earlier
     * half's months are as they were paid and need not be asked again.
     */
    private static boolean reachesOnlyFrom(GisCalculator.GisResponse response, YearMonth half) {
        var own = appliesFrom(response, false);
        var provincial = provincialFrom(response, false);
        return (own == null || !own.isBefore(half)) && (provincial == null || !provincial.isBefore(half));
    }

    /** Whether the filing has a statement filed by one who filed nothing in the period's earlier half. */
    private static boolean filedLate(GisFiling chosen, StatementsFiled.Statements earlier) {
        return (earlier.own() == null && chosen.request().findEstimatedIncome().isPresent())
                || (earlier.theirs() == null
                        && chosen.request().findSpouseEstimatedIncome().isPresent())
                || (earlier.ownEvent() == null && chosen.own() != null)
                || (earlier.theirEvent() == null && chosen.theirs() != null);
    }

    /**
     * The filing with the province's own statements of estimated income that pays most in the months it reaches, the
     * applicant's and the spouse's each tried with and without, chosen as the OAS Act's are ({@link #filed}), for the
     * payment period its rules take the statement for (ProvincialGisSupplement.statement).
     * The top-up is paid with the GIS, so none is tried for a half the GIS pays nothing in, and none while a half is
     * asked again for a statement's figures. None where every filing would pay back less ({@link Weighing}).
     *
     * @param filings how many filings of the OAS Act's statements the half weighs
     */
    private Optional<GisFiling> provincially(
            Weighing weighing, GisRequest asked, GisCalculator.GisResponse response, int filings) {
        var inputs = weighing.inputs;
        var half = asked.getMonth();
        var without = GisFiling.builder().request(asked).response(response).build();
        if (weighing.year.askingAgain || !paysGis(response, half)) {
            return weighing.weighed(without, filings);
        }
        var earlier = weighing.earlier;
        boolean sameHalf = weighing.sameHalf;
        var ownFiled = earlier == null ? null : earlier.ownEvent();
        var theirFiled = earlier == null ? null : earlier.theirEvent();
        var own = ProvincialGisStatements.events(
                inputs,
                weighing.applicant,
                half,
                weighing.year,
                earlier != null && (sameHalf || ownFiled != null),
                ownFiled);
        var theirs = ProvincialGisStatements.events(
                inputs,
                weighing.filer,
                half,
                weighing.year,
                earlier != null && (sameHalf || theirFiled != null),
                theirFiled);
        int weighed = filings * own.size() * theirs.size();
        GisFiling best = null;
        for (var ownEvent : own) {
            for (var spouseEvent : theirs) {
                var tried = Optional.of(without);
                if (ownEvent != null || spouseEvent != null) {
                    var filing = ProvincialGisStatements.Filing.builder()
                            .asked(asked)
                            .province(supplements.get(asked.getProvince()))
                            .applicant(weighing.applicant)
                            .spouse(weighing.filer)
                            .own(ownEvent)
                            .theirs(spouseEvent)
                            .build();
                    tried = provincialStatements.filled(inputs, filing, response, weighing.year);
                }
                var scored = tried.flatMap(t -> weighing.weighed(t, weighed));
                if (scored.isPresent()
                        && (best == null || scored.get().paidInReach().isGreaterThan(best.paidInReach()))) {
                    best = scored.get();
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean paysGis(GisCalculator.GisResponse response, YearMonth half) {
        return Stream.iterate(half, m -> m.isBefore(half.plusMonths(6)), m -> m.plusMonths(1))
                .anyMatch(m -> response.month(m).gis().total().isPositive());
    }

    /**
     * None, then each statement the person could file for the half; where the request filed one for the period in an
     * earlier half, that one ({@link Weighing}); where it chose in this one, what it filed.
     */
    private static List<GisRequest.@Nullable EstimatedIncome> statements(
            BenefitSchedule.Inputs inputs,
            @Nullable PersonId id,
            YearMonth half,
            StatementsFiled.@Nullable Statements earlier,
            boolean sameHalf,
            GisRequest.@Nullable EstimatedIncome filed) {
        var statements = new ArrayList<GisRequest.@Nullable EstimatedIncome>();
        if (earlier != null && (sameHalf || filed != null)) {
            statements.add(filed);
            return statements;
        }
        statements.add(null);
        if (id != null) {
            statements.addAll(inputs.estimatedIncomes().candidates(id, half));
        }
        return statements;
    }

    /** What the household is paid for the half's months: the GIS, an Allowance and the province's top-up. */
    private static Money paid(GisCalculator.GisResponse response, YearMonth half) {
        return Stream.iterate(half, m -> m.isBefore(half.plusMonths(6)), m -> m.plusMonths(1))
                .map(response::month)
                .map(m -> m.gis()
                        .total()
                        .plus(m.findAllowance().orElse(AllowanceAmounts.NONE).total())
                        .plus(m.findSpouseAllowance()
                                .orElse(AllowanceAmounts.NONE)
                                .total())
                        .plus(m.findSurvivorAllowance()
                                .orElse(AllowanceAmounts.NONE)
                                .total())
                        .plus(m.provincialSupplement()))
                .collect(Money.summing());
    }

    /** The spouse's own top-up for the month, as the calculator pays it on their request. */
    private boolean spouseReceivesProvincialSupplement(
            BenefitSchedule.Inputs inputs, PersonId spouse, PersonId pensioner, YearMonth month, GisYear gisYear) {
        return GisRequests.request(inputs, spouse, pensioner, month, null, gisYear)
                .map(r -> gis(gisYear, r, inputs, month, spouse, pensioner)
                        .provincialSupplement()
                        .isPositive())
                .orElse(false);
    }
}
