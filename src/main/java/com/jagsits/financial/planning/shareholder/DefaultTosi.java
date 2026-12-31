package com.jagsits.financial.planning.shareholder;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tosi.TosiCalculator;
import com.jagsits.financial.personal.tosi.TosiRequest;
import com.jagsits.financial.personal.tosi.TosiResponse;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.DividendsThroughTrusts;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.trust.Trust;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Who is free of TOSI on each corporation's dividends, year by year, as the TOSI calculator works it (ITA s. 120.4(1),
 * (1.1)) from the plan's facts: the source individuals from the association calculator (s. 251(2)), the shareholdings
 * by value as the year's association request has them, a holder active in the business as working 20 hours a week
 * every year, a holder's excluded shares as excluded shares (the plan's flag stands for (a) and (c) of the
 * definition), a spouse's facts that year and a deceased spouse's in their last, and an heir's inherited shares.
 */
@RequiredArgsConstructor
final class DefaultTosi implements Tosi {

    private static final BigDecimal ACTIVE_HOURS = BigDecimal.valueOf(20);
    /** The age from which an active holding stands for years worked before the plan (a convention, priorYears). */
    private static final int ADULT_AGE = 18;

    private static final Money NOMINAL = Money.of(1);

    private final TosiCalculator calculator;

    /**
     * One request a person and year, a nominal dividend from each corporation (and one on the shares an heir has
     * inherited, from the year after the death): free of TOSI on the corporation's dividends that year if one is wholly
     * excluded.
     */
    @Override
    public Map<CorporationId, TosiFree> free(FreeInputs inputs) {
        var corporations = inputs.corporations();
        var taxpayers = inputs.taxpayers();
        var dependants = inputs.dependants();
        var trusts = inputs.trusts();
        var events = inputs.events();
        var timeline = inputs.timeline();
        var associations = inputs.associations();
        var plan = new Facts(
                corporations,
                taxpayers,
                dependants,
                trusts,
                events,
                associations,
                Map.of(),
                false,
                // Who holds alone, no cost read: no first death's shares' cost; an earlier estate's redeemed.
                Shareholders.of(trusts, corporations, events, SharesAtDeaths.redeemedIn(events)),
                null,
                timeline.getStartYear(),
                null);
        var years = new HashMap<CorporationId, Map<PersonId, Set<Year>>>();
        corporations.forEach(c -> years.put(c.getId(), new HashMap<>()));
        // A dividend is asked of on the holders immediately before it's received ("excluded shares" (b)), and on the
        // spouse on the day ((1.1)(c)(i)): each part of a year before the holders or a union change, on its last day;
        // the year's last part on December 31.
        var partDays = Stream.concat(
                        corporations.stream().flatMap(c -> plan.shareholders.changes(c).stream()),
                        events.spouseChanges().stream())
                .filter(day -> timeline.years().anyMatch(Year.from(day)::equals)
                        && day.isAfter(Year.from(day).atDay(1)))
                .map(day -> day.minusDays(1))
                .distinct()
                .sorted()
                .toList();
        var parts = new HashMap<CorporationId, Map<LocalDate, Set<PersonId>>>();
        corporations.forEach(c -> {
            var byDay = new LinkedHashMap<LocalDate, Set<PersonId>>();
            partDays.forEach(day -> byDay.put(day, new HashSet<>()));
            parts.put(c.getId(), byDay);
        });
        var partFacts = new LinkedHashMap<LocalDate, Facts>();
        partDays.forEach(day -> partFacts.put(day, plan.on(day)));
        for (var person : taxpayers) {
            var id = person.getId();
            var inherited = new LinkedHashMap<CorporationId, PersonId>();
            // One who receives shares on a rollout holds them, so their heir inherits them.
            corporations.forEach(payer -> inheritedFrom(
                            taxpayers, events, payer.withShareholders(plan.shareholders.on(payer, LocalDate.MAX)), id)
                    .ifPresent(deceased -> inherited.put(payer.getId(), deceased)));
            timeline.years()
                    .forEach(year -> excluded(plan, corporations, events, id, year, inherited)
                            .forEach(payer -> getRequired(years, payer)
                                    .computeIfAbsent(id, _ -> new HashSet<>())
                                    .add(year)));
            partFacts.forEach((day, facts) -> excluded(facts, corporations, events, id, Year.from(day), inherited)
                    .forEach(
                            payer -> getRequired(getRequired(parts, payer), day).add(id)));
        }
        var dependantShareholders = new HashSet<PersonId>();
        boolean anyFreeze = false;
        for (var c : corporations) {
            if (c.findFreeze().isPresent()) {
                anyFreeze = true;
            }
            c.getShareholders().forEach(h -> h.getHolderId().findPerson().ifPresent(dependantShareholders::add));
            plan.shareholders
                    .on(c, LocalDate.MAX)
                    .forEach(h -> h.getHolderId().findPerson().ifPresent(dependantShareholders::add));
        }
        for (var dependant : dependants) {
            var id = dependant.getId();
            if (!anyFreeze && !dependantShareholders.contains(id)) {
                continue;
            }
            timeline.years()
                    .filter(year -> dependant.ageIn(year) >= 0 && dependant.isAliveIn(year))
                    .forEach(year -> excluded(plan, corporations, events, id, year, Map.of())
                            .forEach(payer -> getRequired(years, payer)
                                    .computeIfAbsent(id, _ -> new HashSet<>())
                                    .add(year)));
            partFacts.forEach((day, facts) -> {
                Year y = Year.from(day);
                if (dependant.ageIn(y) >= 0 && dependant.isAliveIn(y)) {
                    excluded(facts, corporations, events, id, y, Map.of())
                            .forEach(payer ->
                                    getRequired(getRequired(parts, payer), day).add(id));
                }
            });
        }
        var free = new LinkedHashMap<CorporationId, TosiFree>();
        years.forEach((payer, byPerson) -> free.put(
                payer,
                TosiFree.builder()
                        .years(byPerson)
                        .parts(getRequired(parts, payer))
                        .build()));
        return free;
    }

    /** The payers a nominal dividend from (or on shares the person inherited from them) is wholly excluded on. */
    private Set<CorporationId> excluded(
            Facts plan,
            List<Corporation> corporations,
            LifeEvents events,
            PersonId id,
            Year year,
            Map<CorporationId, PersonId> inherited) {
        var payers = new ArrayList<CorporationId>();
        var dividends = new ArrayList<TosiRequest.Dividend>();
        for (var payer : corporations) {
            payers.add(payer.getId());
            dividends.add(plan.dividend(payer.getId(), year, null, false));
            var deceased = inherited.get(payer.getId());
            if (deceased != null && Year.from(events.getDeath(deceased)).isBefore(year)) {
                payers.add(payer.getId());
                dividends.add(plan.dividend(
                        payer.getId(), year, deceased, events.parentsOf(id).contains(deceased)));
            }
        }
        var response = calculator.calculate(plan.request(id, year, dividends));
        var answered = response.dividends();
        var excluded = new LinkedHashSet<CorporationId>();
        for (int i = 0; i < answered.size(); i++) {
            if (free(response, i)) {
                excluded.add(payers.get(i));
            }
        }
        return excluded;
    }

    @Override
    public Set<PersonId> freeIn(FreeInInputs request) {
        Year year = request.year();
        Year firstYear = request.firstYear();
        LocalDate asOf = request.asOf();
        var shareholders = request.shareholders();
        var payer = request.payer();
        var holdings = request.holdings();
        var corporations = request.corporations();
        var taxpayers = request.taxpayers();
        var dependants = request.dependants();
        var trusts = request.trusts();
        var events = request.events();
        var associations = request.associations();
        var worth = request.worth();
        // The holdings as the run values them take the place of the payer's shareholders; trusts remain needed for
        // "excluded shares" (c) (business held through a trust) and "related business" (c) on other corporations.
        var plan = new Facts(
                corporations,
                taxpayers,
                dependants,
                trusts,
                events,
                associations,
                Map.of(payer.getId(), holdings),
                false,
                shareholders,
                asOf,
                firstYear,
                worth);
        // One who receives shares on a trust rollout holds them, so their heir inherits them (s. 120.4(1.1)(b)).
        var payerAtEnd = payer.withShareholders(shareholders.on(payer, LocalDate.MAX));
        var free = new HashSet<PersonId>();
        for (var person : taxpayers) {
            var id = person.getId();
            var dividends = new ArrayList<TosiRequest.Dividend>();
            dividends.add(plan.dividend(payer.getId(), year, null, false));
            inheritedFrom(taxpayers, events, payerAtEnd, id)
                    .filter(deceased -> Year.from(events.getDeath(deceased)).isBefore(year))
                    .ifPresent(deceased -> dividends.add(plan.dividend(
                            payer.getId(), year, deceased, events.parentsOf(id).contains(deceased))));
            var response = calculator.calculate(plan.request(id, year, dividends));
            if (IntStream.range(0, response.dividends().size()).anyMatch(i -> free(response, i))) {
                free.add(id);
            }
        }
        var payerHolders = new HashSet<PersonId>();
        shareholders.on(payer, asOf).forEach(h -> h.getHolderId().findPerson().ifPresent(payerHolders::add));
        holdings.values().forEach(m -> payerHolders.addAll(m.keySet()));
        for (var dependant : dependants) {
            var id = dependant.getId();
            if (!payerHolders.contains(id) || dependant.ageIn(year) < 0 || !dependant.isAliveIn(year)) {
                continue;
            }
            var response = calculator.calculate(
                    plan.request(id, year, List.of(plan.dividend(payer.getId(), year, null, false))));
            if (free(response, 0)) {
                free.add(id);
            }
        }
        return free;
    }

    /**
     * A nominal dividend from each corporation a trust holds shares of, to each beneficiary (taxpayer or dependant), as
     * what s. 104(13) includes in their income, designated under s. 104(19) a taxable dividend on the share received by
     * them ("split income" (a)(i)): no excluded shares (the share is the trust's, not one they own, "excluded amount"
     * (g)(i)), for the spouse's exclusion ((1.1)(c)) too; the excluded business and related business tests as for a
     * dividend paid them directly.
     */
    @Override
    public Map<CorporationId, TosiFree> freeThroughTrusts(FreeInputs inputs) {
        var corporations = inputs.corporations();
        var taxpayers = inputs.taxpayers();
        var dependants = inputs.dependants();
        var trusts = inputs.trusts();
        var events = inputs.events();
        var timeline = inputs.timeline();
        var associations = inputs.associations();
        var plan = new Facts(
                corporations,
                taxpayers,
                dependants,
                trusts,
                events,
                associations,
                Map.of(),
                true,
                // Who holds alone, no cost read: no first death's shares' cost; an earlier estate's redeemed.
                Shareholders.of(trusts, corporations, events, SharesAtDeaths.redeemedIn(events)),
                null,
                timeline.getStartYear(),
                null);
        // A payout is asked of on the spouse on the day it's received ((1.1)(c)(i)): each part of a year before a
        // union change on its last day, the year's last part on December 31.
        var partDays = events.spouseChanges().stream()
                .filter(day -> timeline.years().anyMatch(Year.from(day)::equals)
                        && day.isAfter(Year.from(day).atDay(1)))
                .map(day -> day.minusDays(1))
                .distinct()
                .sorted()
                .toList();
        var dependantsById = dependants.stream().collect(toMap(Dependant::getId, d -> d, (a, _) -> a));
        var free = new LinkedHashMap<CorporationId, TosiFree>();
        for (var payer : corporations) {
            var beneficiaries = trusts.stream()
                    .filter(trust -> payer.getShareholders().stream()
                            .anyMatch(h -> h.getHolderId()
                                    .findTrust()
                                    .filter(trust.getId()::equals)
                                    .isPresent()))
                    .flatMap(trust ->
                            trust.getBeneficiaries().stream().flatMap(b -> b.getBeneficiaryId().findPerson().stream()))
                    .filter(id ->
                            taxpayers.stream().anyMatch(t -> t.getId().equals(id)) || dependantsById.containsKey(id))
                    .distinct()
                    .toList();
            if (beneficiaries.isEmpty()) {
                continue;
            }
            var years = new HashMap<PersonId, Set<Year>>();
            var parts = new LinkedHashMap<LocalDate, Set<PersonId>>();
            partDays.forEach(day -> parts.put(day, new HashSet<>()));
            for (var id : beneficiaries) {
                var dep = dependantsById.get(id);
                timeline.years()
                        .filter(year -> dep == null || (dep.ageIn(year) >= 0 && dep.isAliveIn(year)))
                        .forEach(year -> {
                            if (freeOnPayout(plan, id, payer, year.atDay(year.length()))) {
                                years.computeIfAbsent(id, _ -> new HashSet<>()).add(year);
                            }
                        });
                partDays.forEach(day -> {
                    Year y = Year.from(day);
                    if ((dep == null || (dep.ageIn(y) >= 0 && dep.isAliveIn(y)))
                            && freeOnPayout(plan, id, payer, day)) {
                        getRequired(parts, day).add(id);
                    }
                });
            }
            free.put(payer.getId(), TosiFree.builder().years(years).parts(parts).build());
        }
        return free;
    }

    /**
     * Whether a trust's payout to them, received on the day, is free: the spouse is the one on that day ((1.1)(c)(i)),
     * the trust's holders those of January 1 ({@link Facts#day}).
     */
    private boolean freeOnPayout(Facts plan, PersonId id, Corporation payer, LocalDate receivedOn) {
        Year year = Year.from(receivedOn);
        var request = plan.request(
                id,
                year,
                List.of(plan.dividend(payer.getId(), year, null, false).withReceivedOn(receivedOn)));
        return free(calculator.calculate(request), 0);
    }

    /**
     * The day a dividend income's payments in the year are asked of on: a class dividend's income is split where its
     * holders change (ClassDividendPayouts), so its payments in a year lie in one part of it, from its start or the
     * year's.
     */
    static LocalDate firstDayIn(Income income, Year year) {
        LocalDate start = income.getStartDate();
        return start.isAfter(year.atDay(1)) && Year.from(start).equals(year) ? start : year.atDay(1);
    }

    /** The holder of the payer's shares whose heir the person is (InheritedShares), if any. */
    private static Optional<PersonId> inheritedFrom(
            List<Taxpayer> taxpayers, LifeEvents events, Corporation payer, PersonId heir) {
        var ids = taxpayers.stream().map(Taxpayer::getId).toList();
        return payer.getShareholders().stream()
                .flatMap(h -> h.getHolderId().findPerson().stream())
                .filter(ids::contains)
                .filter(holder -> InheritedShares.heir(events, holder)
                        .filter(heir::equals)
                        .isPresent())
                .findFirst();
    }

    /** The plan's facts as the TOSI request asks them. */
    @RequiredArgsConstructor
    static final class Facts {
        private final List<Corporation> corporations;
        private final List<Taxpayer> taxpayers;
        private final List<Dependant> dependants;
        private final List<Trust> trusts;
        private final LifeEvents events;
        private final Associations associations;
        /**
         * A frozen corporation's holders by their part of its value, as the run values them, each part of the year's by
         * the day it starts; others as entered.
         */
        private final Map<CorporationId, Map<LocalDate, Map<PersonId, Rate>>> holdings;
        /** The dividends asked of are a trust's paid out: no shares of their own are reached. */
        private final boolean throughTrust;

        private final Shareholders shareholders;
        /** The day its year's holders are read on, in place of day(year)'s; null: day(year)'s. */
        private final @Nullable LocalDate asOf;
        /** The plan's first year: the years before it are worked in a business by a convention (priorYears). */
        private final Year firstYear;
        /**
         * What the corporations were worth at the year before's end, by which the year's classes are valued for
         * "excluded shares" (b) (the run's); null: as the year's association request values them.
         */
        private final Associations.@Nullable Worth worth;

        private final Map<Year, Map<CorporationId, TosiRequest.Corporation>> byYear = new HashMap<>();
        private final Map<Year, List<TosiRequest.Corporation>> corporationsByYear = new HashMap<>();
        private final Map<Year, Map<PersonId, TosiRequest.Individual>> individualByYear = new HashMap<>();
        private final Map<PersonId, List<LifeEvents.SpouseDays>> mergedUnions = new HashMap<>();
        private @Nullable Residents residents;
        private final Map<Year, List<Corporation>> heldIn = new HashMap<>();
        private final Map<Year, Map<PersonId, Set<CorporationId>>> activeIn = new HashMap<>();
        private final Map<PersonId, Map<CorporationId, Map<Year, Integer>>> priorYearsCache = new HashMap<>();
        private final Map<CorporationId, Map<Year, Boolean>> carriesOnBusinessCache = new HashMap<>();
        private @Nullable Map<PersonId, Taxpayer> taxpayersById;
        private @Nullable Map<PersonId, Dependant> dependantsById;
        private @Nullable Map<CorporationId, Corporation> enteredById;
        private final Map<PersonId, LocalDate> birthDateCache = new HashMap<>();

        /** These facts with the holders on the day, in its year. */
        Facts on(LocalDate day) {
            return new Facts(
                    corporations,
                    taxpayers,
                    dependants,
                    trusts,
                    events,
                    associations,
                    holdings,
                    throughTrust,
                    shareholders,
                    day,
                    firstYear,
                    worth);
        }

        /**
         * The day of the year whose holders it reads (Shareholders): a trust receives its dividends before a rollout
         * in the year, so its payouts are asked of on January 1's holders (each received on its own day, {@link
         * DefaultTosi#freeOnPayout}); a dividend paid directly is asked of on December 31's, the year's last part (a part before
         * it is asked of on its own last day, {@link #on}).
         */
        private LocalDate day(Year year) {
            if (asOf != null && Year.from(asOf).equals(year)) {
                return asOf;
            }
            return throughTrust ? year.atDay(1) : year.atDay(year.length());
        }

        private List<Corporation> corporations(Year year) {
            return heldIn.computeIfAbsent(
                    year,
                    _ -> corporations.stream()
                            .map(c -> c.withShareholders(shareholders.on(c, day(year))))
                            .toList());
        }

        private List<TosiRequest.Corporation> requestCorporations(Year year) {
            return corporationsByYear.computeIfAbsent(year, y -> {
                var corps = corporations(y);
                var list = new ArrayList<TosiRequest.Corporation>(corps.size());
                for (int i = 0; i < corps.size(); i++) {
                    list.add(corporation(corps.get(i), y));
                }
                return List.copyOf(list);
            });
        }

        TosiRequest request(PersonId person, Year year, List<TosiRequest.Dividend> dividends) {
            var spouses = spousesIn(person, year);
            var deceased = deceasedSpouse(person, year).orElse(null);
            TosiRequest.Individual deceasedInd = null;
            List<TosiRequest.Corporation> deceasedCorps = List.of();
            if (deceased != null) {
                LocalDate death = events.getDeath(deceased);
                Year last = Year.from(death);
                deceasedInd = individual(deceased, last, death);
                if (last.isBefore(year)) {
                    deceasedCorps = requestCorporations(last);
                }
            }
            return TosiRequests.builder()
                    .year(year)
                    .individual(individual(person, year, diedIn(person, year)))
                    .spouse(spouses.isEmpty() ? null : spouses.getLast())
                    .otherSpouses(spouses.isEmpty() ? List.of() : spouses.subList(0, spouses.size() - 1))
                    .deceasedSpouse(deceasedInd)
                    .corporations(requestCorporations(year))
                    .deceasedSpouseCorporations(deceasedCorps)
                    .dividends(dividends)
                    .build();
        }

        /**
         * A nominal dividend from the payer, received on the day the year's holders are read on, on shares inherited
         * from the deceased if one is given.
         */
        TosiRequest.Dividend dividend(
                CorporationId payer, Year year, @Nullable PersonId inheritedFrom, boolean fromParent) {
            return TosiRequest.Dividend.builder()
                    .corporationId(payer)
                    .taxableAmount(NOMINAL)
                    .receivedOn(day(year))
                    .inheritedFrom(
                            inheritedFrom == null
                                    ? null
                                    : individual(
                                            inheritedFrom,
                                            Year.from(events.getDeath(inheritedFrom)),
                                            events.getDeath(inheritedFrom)))
                    .inheritedFromParent(fromParent)
                    .build();
        }

        /**
         * Their spouses and common-law partners in the year, the latest union's last, each with its days in the year
         * ((1.1)(c)(i), the spouse on the day an amount is received): a marriage until its divorce, separated or not; a
         * common-law partnership until its separation (s. 248(1) "common-law partner": the plan's separations are
         * breakdowns); both alive in it.
         */
        private List<LifeEvents.SpouseDays> unionsOf(PersonId person) {
            return mergedUnions.computeIfAbsent(person, p -> {
                var unions = new ArrayList<LifeEvents.SpouseDays>();
                for (var union : events.spouseDays(p)) {
                    int before = unions.size() - 1;
                    while (before >= 0 && !unions.get(before).partner().equals(union.partner())) {
                        before--;
                    }
                    if (before >= 0 && unions.get(before).continuedBy(union)) {
                        unions.set(before, unions.get(before).through(union));
                    } else {
                        unions.add(union);
                    }
                }
                return List.copyOf(unions);
            });
        }

        private List<TosiRequest.Individual> spousesIn(PersonId person, Year year) {
            if (!events.isAlive(person, year)) {
                return List.of();
            }
            var unions = unionsOf(person);
            if (unions.isEmpty()) {
                return List.of();
            }
            LocalDate first = year.atDay(1);
            LocalDate last = year.atDay(year.length());
            List<TosiRequest.Individual> result = null;
            for (int i = 0; i < unions.size(); i++) {
                var union = unions.get(i);
                if (!union.start().isAfter(last)
                        && (union.end() == null || union.end().isAfter(first))
                        && events.isAlive(union.partner(), year)) {
                    if (result == null) {
                        result = new ArrayList<>(2);
                    }
                    result.add(individual(union.partner(), year, diedIn(union.partner(), year))
                            .withUnionStartDate(union.start().isAfter(first) ? union.start() : null)
                            .withUnionEndDate(
                                    union.end() != null && !union.end().isAfter(last) ? union.end() : null));
                }
            }
            return result == null ? List.of() : result;
        }

        /**
         * One who was their spouse or common-law partner immediately before a death before the year (one dying in the
         * year is sent as the spouse, with the day, {@link #spousesIn}).
         */
        private Optional<PersonId> deceasedSpouse(PersonId person, Year year) {
            for (int i = 0; i < taxpayers.size(); i++) {
                var other = taxpayers.get(i).getId();
                if (!other.equals(person)) {
                    Year died = Year.from(events.getDeath(other));
                    if (died.isBefore(year)
                            && events.findSpouseAtDeath(other, died)
                                    .filter(person::equals)
                                    .isPresent()) {
                        return Optional.of(other);
                    }
                }
            }
            return Optional.empty();
        }

        private TosiRequest.Individual individual(PersonId person, Year year, @Nullable LocalDate died) {
            var byPerson = individualByYear.computeIfAbsent(year, _ -> new HashMap<>());
            var cached = byPerson.get(person);
            if (cached != null && Objects.equals(cached.findDeathDate().orElse(null), died)) {
                return cached;
            }
            var built = buildIndividual(person, year, died);
            if (cached == null) {
                byPerson.put(person, built);
            }
            return built;
        }

        private TosiRequest.Individual buildIndividual(PersonId person, Year year, @Nullable LocalDate died) {
            var related = associations
                    .in(year)
                    .map(r -> r.relatedIndividuals().get(person))
                    .orElse(null);
            var sourceIndividuals = (related != null ? related : events.parentsOf(person))
                    .stream()
                            .filter(r -> residents().atAnyTimeIn(r, year))
                            .filter(r -> !events.livingApartAtEndOf(person, r, year))
                            .toList();
            var builder = TosiRequest.Individual.builder()
                    .id(person)
                    .birthDate(birthDate(person))
                    .deathDate(died)
                    .sourceIndividuals(sourceIndividuals)
                    .notResidentInCanada(!residents().atEnd(person, year, died))
                    .noParentResidentInCanada(residents().noParentAtAnyTimeIn(person, year));
            var activeThisYear = active(person, year);
            var holdingsList = new ArrayList<TosiRequest.Holding>();
            for (var c : corporations(year)) {
                var direct = direct(c, person);
                boolean active = activeThisYear.contains(c.getId());
                // Hours the plan gives in a corporation held only through others count for its business ((1.1)(a)).
                if (direct.isEmpty() && !active && !worksIn(person, c.getId())) {
                    continue;
                }
                var holding = TosiRequest.Holding.builder()
                        .corporationId(c.getId())
                        .averageWeeklyHours(
                                hours(person, c.getId(), year).orElse(active ? ACTIVE_HOURS : BigDecimal.ZERO))
                        .priorYearsActivelyEngaged(priorYears(person, c, year));
                if (throughTrust) {
                    holding.votes(Rate.ZERO).value(Rate.ZERO);
                } else if (c.findExcludedSharesFacts().isPresent()) {
                    var ownedShares = shareholdings(c.getId(), year);
                    if (ownedShares.isPresent()) {
                        holding.shareholdings(ownedShares.get());
                    } else {
                        holding.votes(Rate.ZERO).value(Rate.ZERO);
                    }
                } else {
                    Rate excluded = direct.filter(Corporation.Shareholder::isTosiExcluded)
                                    .isPresent()
                            ? Rate.ONE
                            : Rate.ZERO;
                    holding.votes(excluded).value(excluded);
                }
                holdingsList.add(holding.build());
            }
            return builder.holdings(holdingsList).build();
        }

        private static Optional<Corporation.Shareholder> direct(Corporation c, PersonId person) {
            var holders = c.getShareholders();
            for (int i = 0; i < holders.size(); i++) {
                var h = holders.get(i);
                var p = h.getHolderId().findPerson();
                if (p.isPresent() && person.equals(p.get())) {
                    return Optional.of(h);
                }
            }
            return Optional.empty();
        }

        /**
         * The corporations whose business their holding in the year is active in: shares marked active, held directly,
         * and each corporation those hold, directly or through others; through a trust, one active in its business
         * needs no shares of their own for the excluded business.
         */
        private Set<CorporationId> active(PersonId person, Year year) {
            return activeIn.computeIfAbsent(year, _ -> new HashMap<>()).computeIfAbsent(person, _ -> {
                var corps = corporations(year);
                var marked = new HashSet<CorporationId>();
                for (int i = 0; i < corps.size(); i++) {
                    var c = corps.get(i);
                    var directHolder = direct(c, person);
                    if ((directHolder.isPresent() && directHolder.get().isActiveInBusiness())
                            || (throughTrust && activeIn(person, c))) {
                        marked.add(c.getId());
                    }
                }
                if (marked.isEmpty()) {
                    return Set.of();
                }
                var active = new HashSet<>(marked);
                active.addAll(beneath(marked, year));
                return active;
            });
        }

        private boolean activeIn(PersonId person, Corporation c) {
            var t = taxpayerOrNull(person);
            return t != null && t.getActiveIn().contains(c.getId());
        }

        /**
         * The corporations whose shares those given hold in the year, directly or through others: one marked active in
         * a corporation is active in the businesses its dividends derive from (s. 120.4(1.1)(d)), its own and theirs.
         */
        private Set<CorporationId> beneath(Set<CorporationId> tops, Year year) {
            var held = new HashSet<CorporationId>();
            var queue = new ArrayDeque<>(tops);
            var corps = corporations(year);
            while (!queue.isEmpty()) {
                var holder = queue.poll();
                for (int i = 0; i < corps.size(); i++) {
                    var c = corps.get(i);
                    if (held.contains(c.getId())) {
                        continue;
                    }
                    var shareholdersList = c.getShareholders();
                    for (int j = 0; j < shareholdersList.size(); j++) {
                        var corpHolder = shareholdersList.get(j).getHolderId().findCorporation();
                        if (corpHolder.isPresent() && holder.equals(corpHolder.get())) {
                            held.add(c.getId());
                            queue.add(c.getId());
                            break;
                        }
                    }
                }
            }
            return held;
        }

        /**
         * The day they die where it is in the year: "specified individual" (a)(i) asks residence immediately before it.
         * The plan's deaths fall on the last day of a year, so it is the year's end, but the request says so.
         */
        private @Nullable LocalDate diedIn(PersonId person, Year year) {
            return events.isAlive(person, year) && !events.isAliveAfter(person, Years.lastDay(year))
                    ? events.getDeath(person)
                    : null;
        }

        private Residents residents() {
            if (residents == null) {
                residents = new Residents(taxpayers, events);
            }
            return residents;
        }

        /** Whether the plan gives them hours in the corporation's business in any year. */
        private boolean worksIn(PersonId person, CorporationId corporation) {
            var t = taxpayerOrNull(person);
            if (t == null) {
                return false;
            }
            var worked = t.getHoursWorked();
            for (int i = 0; i < worked.size(); i++) {
                if (worked.get(i).getCorporationId().equals(corporation)) {
                    return true;
                }
            }
            return false;
        }

        /** The hours a week the plan gives them in the corporation's business in the year, if it gives any. */
        private Optional<BigDecimal> hours(PersonId person, CorporationId corporation, Year year) {
            var t = taxpayerOrNull(person);
            if (t == null) {
                return Optional.empty();
            }
            var worked = t.getHoursWorked();
            for (int i = 0; i < worked.size(); i++) {
                var w = worked.get(i);
                if (w.getCorporationId().equals(corporation) && w.getYear().equals(year)) {
                    return Optional.of(w.getAverageWeeklyHours());
                }
            }
            return Optional.empty();
        }

        /**
         * The earlier years they averaged 20 hours or more ("excluded business" (b): "actively engaged ... in the
         * activities of the business in ... any five prior taxation years"; (1.1)(a): 20 hours "during the portion of
         * the year in which the business operates"): those the plan gives at 20 or more; and each with none given, in
         * the plan, where the corporation carries on its business that year and their holding in it is active (the flag
         * stands for 20, Taxpayer.hoursWorked); before the plan, by a convention, where it carried on its business then
         * (carriedOnBeforeThePlan) and they had attained 18, their holding active in the plan's first year.
         */
        private int priorYears(PersonId person, Corporation corporation, Year year) {
            var byCorp = priorYearsCache.computeIfAbsent(person, _ -> new HashMap<>());
            var byYr = byCorp.computeIfAbsent(corporation.getId(), _ -> new HashMap<>());
            var cached = byYr.get(year);
            if (cached != null) {
                return cached;
            }
            var birthYear = Year.of(birthDate(person).getYear());
            if (!birthYear.isBefore(year)) {
                byYr.put(year, 0);
                return 0;
            }
            Year prev = year.minusYears(1);
            var prevCached = byYr.get(prev);
            if (prevCached != null) {
                int count = prevCached + (activelyEngagedInYear(person, corporation, prev) ? 1 : 0);
                byYr.put(year, count);
                return count;
            }
            int years = 0;
            for (Year y = birthYear; y.isBefore(year); y = y.plusYears(1)) {
                if (activelyEngagedInYear(person, corporation, y)) {
                    years++;
                }
                byYr.put(y.plusYears(1), years);
            }
            return years;
        }

        private boolean activelyEngagedInYear(PersonId person, Corporation corporation, Year y) {
            var givenHours = hours(person, corporation.getId(), y);
            if (givenHours.isPresent()) {
                return givenHours.get().compareTo(ACTIVE_HOURS) >= 0;
            }
            if (y.isBefore(firstYear)) {
                Year adult = Year.of(birthDate(person).getYear() + ADULT_AGE);
                return !y.isBefore(adult)
                        && active(person, firstYear).contains(corporation.getId())
                        && carriedOnBeforeThePlan(corporation, y);
            }
            return carriesOnBusiness(corporation, y) && active(person, y).contains(corporation.getId());
        }

        private @Nullable Taxpayer taxpayerOrNull(PersonId person) {
            var map = taxpayersById;
            if (map == null) {
                map = new HashMap<>(taxpayers.size() * 2);
                for (int i = 0; i < taxpayers.size(); i++) {
                    var t = taxpayers.get(i);
                    map.putIfAbsent(t.getId(), t);
                }
                taxpayersById = map;
            }
            return map.get(person);
        }

        /**
         * The corporation's share classes and holders as the year's association request has them immediately before a
         * dividend received on the day (a death's day's holders are those before it), for "excluded shares" (b).
         */
        private Optional<Shareholdings> shareholdings(CorporationId corporation, Year year) {
            var on = day(year);
            var worth = this.worth;
            return worth == null
                    ? associations.shareholdingsReceivingOn(corporation, on)
                    : associations.shareholdingsReceivingOn(corporation, on, worth);
        }

        private LocalDate birthDate(PersonId person) {
            var cached = birthDateCache.get(person);
            if (cached != null) {
                return cached;
            }
            var t = taxpayerOrNull(person);
            LocalDate date;
            if (t != null) {
                date = t.getBirthDate();
            } else {
                var depMap = dependantsById;
                if (depMap == null) {
                    depMap = new HashMap<>(dependants.size() * 2);
                    for (int i = 0; i < dependants.size(); i++) {
                        var d = dependants.get(i);
                        depMap.putIfAbsent(d.getId(), d);
                    }
                    dependantsById = depMap;
                }
                var d = depMap.get(person);
                date = d != null
                        ? d.getBirthDate()
                        : events.findBirthDate(person)
                                .orElseThrow(() -> new IllegalStateException("No birth date for " + person));
            }
            birthDateCache.put(person, date);
            return date;
        }

        /**
         * Its business in the year (from its business income's start to its end or the corporation's closing), its
         * holders by value as the year's association request has them, and those active in its business.
         */
        private TosiRequest.Corporation corporation(Corporation c, Year year) {
            return byYear.computeIfAbsent(year, _ -> new HashMap<>())
                    .computeIfAbsent(c.getId(), _ -> corporationIn(c, year));
        }

        /**
         * Another plan corporation carrying on a business in the year sits beneath it, directly or through other
         * corporations or trusts paying it their dividends (s. 120.4(1) "excluded shares" (c), s. 104(19): income
         * derived directly or indirectly from another's business; DividendsThroughTrusts, those a trust's payouts may
         * reach).
         */
        boolean holdsABusiness(Corporation c, Year year) {
            var inYear = corporations(year);
            var throughTrusts = DividendsThroughTrusts.of(inYear, trusts);
            var seen = new HashSet<CorporationId>();
            seen.add(c.getId());
            var queue = new ArrayDeque<CorporationId>();
            queue.add(c.getId());
            while (!queue.isEmpty()) {
                var holder = queue.remove();
                for (var other : inYear) {
                    if (seen.contains(other.getId())) {
                        continue;
                    }
                    boolean receivesFrom = other.getShareholders().stream()
                                    .anyMatch(h -> h.getHolderId()
                                            .findCorporation()
                                            .filter(holder::equals)
                                            .isPresent())
                            || throughTrusts.throughTrusts(other.getId()).contains(holder);
                    if (receivesFrom) {
                        if (carriesOnBusiness(other, year)) {
                            return true;
                        }
                        seen.add(other.getId());
                        queue.add(other.getId());
                    }
                }
            }
            return false;
        }

        private TosiRequest.Corporation corporationIn(Corporation c, Year year) {
            var facts = c.findExcludedSharesFacts();
            var builder = TosiRequest.Corporation.builder()
                    .id(c.getId())
                    .servicesIncome(facts.filter(Corporation.ExcludedSharesFacts::isServicesIncome)
                            .isPresent())
                    .professionalCorporation(facts.filter(Corporation.ExcludedSharesFacts::isProfessionalCorporation)
                            .isPresent())
                    // "excluded shares" (c): its income isn't from another's business unless it holds one carrying one
                    // on (its dividends from it derive from that business, (1.1)(d)); without the facts, the flag
                    // stands.
                    .ownBusinessIncome(facts.isEmpty() || !holdsABusiness(c, year))
                    .carriesOnBusiness(carriesOnBusiness(c, year));
            var shareholdersList = new ArrayList<TosiRequest.Shareholder>();
            var valued = holdings.get(c.getId());
            if (valued != null) {
                var starts = List.copyOf(valued.keySet());
                for (int i = 0; i < starts.size(); i++) {
                    LocalDate from = starts.get(i);
                    LocalDate to = i + 1 < starts.size() ? starts.get(i + 1).minusDays(1) : null;
                    getRequired(valued, from)
                            .forEach((person, value) -> shareholdersList.add(TosiRequest.Shareholder.builder()
                                    .personId(person)
                                    .value(value)
                                    .fromDate(from.equals(year.atDay(1)) ? null : from)
                                    .toDate(to)
                                    .build()));
                }
            } else {
                // "related business" (c) is met "at any time in the year": every part's holders, each dated.
                var starts = associations.periodStarts(year);
                for (int i = 0; i < starts.size(); i++) {
                    LocalDate from = starts.get(i);
                    LocalDate to = i + 1 < starts.size() ? starts.get(i + 1).minusDays(1) : null;
                    var entered = enteredOf(c);
                    holders(entered.withShareholders(shareholders.on(entered, from)), from)
                            .forEach(shareholder -> shareholdersList.add(shareholder
                                    .withFromDate(from.equals(year.atDay(1)) ? null : from)
                                    .withToDate(to)));
                }
            }
            var activelyEngaged = new ArrayList<PersonId>();
            c.getShareholders().stream()
                    .filter(Corporation.Shareholder::isActiveInBusiness)
                    .flatMap(h -> h.getHolderId().findPerson().stream())
                    .forEach(activelyEngaged::add);
            taxpayers.stream()
                    .filter(t -> t.getActiveIn().contains(c.getId()))
                    .map(Taxpayer::getId)
                    .forEach(activelyEngaged::add);
            return builder.shareholders(shareholdersList)
                    .activelyEngaged(activelyEngaged)
                    .build();
        }

        /** The corporation's holders by their part of its value on the day, as the year's association request has them. */
        private List<TosiRequest.Shareholder> holders(Corporation c, LocalDate day) {
            var holders = new ArrayList<TosiRequest.Shareholder>();
            associations.shareholdingsOn(c.getId(), day).ifPresent(held -> {
                var values = new HashMap<ShareClassId, UnitPrice>();
                held.getShareClasses().forEach(k -> values.put(k.getId(), k.getFairMarketValuePerShare()));
                Money total = held.getShareClasses().stream()
                        .map(k -> k.getFairMarketValuePerShare().valueOf(k.getIssuedShares()))
                        .collect(WorkingMoney.summing())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                var byHolder = new LinkedHashMap<PartyId, Money>();
                // A trust's holding is its beneficiaries' interests' (trustInterests).
                held.getShareholders().stream()
                        .filter(h -> h.getHolderId().findTrust().isEmpty())
                        .forEach(h -> byHolder.merge(
                                h.getHolderId(),
                                getRequired(values, h.getShareClassId())
                                        .valueOf(h.getShares())
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                                Money::plus));
                trustInterests(c, values).forEach((person, value) -> byHolder.merge(person, value, Money::plus));
                byHolder.forEach((holder, value) -> {
                    var shareholder = TosiRequest.Shareholder.builder()
                            .value(total.isPositive() ? value.shareOf(total) : Rate.ZERO)
                            .personId(holder.findPerson().orElse(null))
                            .corporationId(holder.findCorporation().orElse(null));
                    holders.add(shareholder.build());
                });
            });
            return holders;
        }

        private Corporation enteredOf(Corporation c) {
            var map = enteredById;
            if (map == null) {
                map = new HashMap<>(corporations.size() * 2);
                for (int i = 0; i < corporations.size(); i++) {
                    var entered = corporations.get(i);
                    map.putIfAbsent(entered.getId(), entered);
                }
                enteredById = map;
            }
            return getRequired(map, c.getId());
        }

        /**
         * Each beneficiary's part of the value of the corporation's shares a trust holds: their interest is property
         * deriving its value from them ("related business" (c)(i)(B)), C its fair market value, their interestValue
         * share of the trust's (the whole, left out).
         */
        private Map<PartyId, Money> trustInterests(Corporation c, Map<ShareClassId, UnitPrice> values) {
            var interests = new LinkedHashMap<PartyId, Money>();
            for (var h : c.getShareholders()) {
                var trust = h.getHolderId()
                        .findTrust()
                        .flatMap(id -> trusts.stream()
                                .filter(t -> t.getId().equals(id))
                                .findFirst());
                if (trust.isEmpty()) {
                    continue;
                }
                // With no holdings entered, each holder has one common share (Associations).
                Money held = h.getHoldings().isEmpty()
                        ? values.getOrDefault(ShareClassId.of("common"), UnitPrice.ZERO)
                                .valueOf(BigDecimal.ONE)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        : h.getHoldings().stream()
                                .map(k ->
                                        getRequired(values, k.getShareClassId()).valueOf(k.getShares()))
                                .collect(WorkingMoney.summing())
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                trust.get()
                        .getBeneficiaries()
                        .forEach(b -> interests.merge(
                                b.getBeneficiaryId(),
                                held.times(b.findInterestValue().orElse(Rate.ONE))
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                                Money::plus));
            }
            return interests;
        }

        /**
         * Its business runs in a year before the plan, by a convention: a business income starting in the plan's first
         * year (or given no start) is taken as one already carried on, from an unknown start; one starting before it,
         * from its start; a specified investment business, every year.
         */
        private boolean carriedOnBeforeThePlan(Corporation c, Year year) {
            if (c.isSpecifiedInvestmentBusiness()) {
                return true;
            }
            var income = c.getBusinessIncome();
            if (income == null) {
                return false;
            }
            var start = income.findStartDate().map(Year::from);
            return start.isEmpty()
                    || (!start.get().isAfter(firstYear)
                            && (start.get().equals(firstYear) || !year.isBefore(start.get())));
        }

        /**
         * Its business runs in the year: its business income from its start to its end, or a specified investment
         * business, each to its last day (its closing, or an earlier estate's wind-up of it, LifeEvents.findLastDay).
         */
        private boolean carriesOnBusiness(Corporation c, Year year) {
            var byYr = carriesOnBusinessCache.computeIfAbsent(c.getId(), _ -> new HashMap<>());
            var cached = byYr.get(year);
            if (cached != null) {
                return cached;
            }
            boolean result = computeCarriesOnBusiness(c, year);
            byYr.put(year, result);
            return result;
        }

        private boolean computeCarriesOnBusiness(Corporation c, Year year) {
            var closing = events.findLastDay(c.getId()).map(Year::from);
            if (c.isSpecifiedInvestmentBusiness()) {
                return closing.filter(year::isAfter).isEmpty();
            }
            var income = c.getBusinessIncome();
            if (income == null) {
                return false;
            }
            var end = income.findEndDate().map(Year::from).orElse(null);
            var close = closing.orElse(null);
            Year last = end == null ? close : close == null ? end : end.isBefore(close) ? end : close;
            return income.findStartDate().map(Year::from).filter(year::isBefore).isEmpty()
                    && (last == null || !year.isAfter(last));
        }
    }

    @Override
    public Map<Year, Map<PersonId, SplitDividends>> splitDividends(
            List<Income> incomes, Map<CorporationId, TosiFree> free, List<IncomeYear> incomeYears) {
        var result = new HashMap<Year, Map<PersonId, SplitDividends>>();
        for (var income : fixedPlanDividends(incomes, free)) {
            var payerFree = getRequired(free, income.getPayerId());
            for (var year : incomeYears) {
                var split = splitTaxable(income, year, payerFree);
                if (split.eligible().plus(split.nonEligible()).isPositive()) {
                    result.computeIfAbsent(year.year(), _ -> new HashMap<>())
                            .merge(income.getPersonId(), split, SplitDividends::plus);
                }
            }
        }
        return result;
    }

    /**
     * Its taxable dividends in the year that are split income (evaluated on each payment's receipt date, ITA s.
     * 120.4(1), (1.1)(c)(i)), those paid before the plan's start among them (the year's T5), each payment by its own
     * type: an eligible or capital dividend's part its payer elects to pay as a separate taxable dividend, which the
     * holder is deemed to receive (ss. 185.1(2), 184(3)(c), (d)), is non-eligible, split income as any (s. 120.4(1)
     * "split income" (a)(i)); a capital dividend is none.
     */
    private static SplitDividends splitTaxable(Income income, IncomeYear year, TosiFree payerFree) {
        Money eligible = Money.ZERO;
        Money nonEligible = Money.ZERO;
        var incomeId = income.getId();
        var person = income.getPersonId();
        for (var p : year.paidBeforeStart()) {
            if (incomeId.equals(p.incomeId()) && !payerFree.isFree(person, p.date())) {
                switch (p.type()) {
                    case ELIGIBLE_DIVIDEND -> eligible = eligible.plus(p.gross());
                    case NON_ELIGIBLE_DIVIDEND -> nonEligible = nonEligible.plus(p.gross());
                    default -> {}
                }
            }
        }
        for (var p : year.payments()) {
            if (incomeId.equals(p.incomeId()) && !payerFree.isFree(person, p.date())) {
                switch (p.type()) {
                    case ELIGIBLE_DIVIDEND -> eligible = eligible.plus(p.gross());
                    case NON_ELIGIBLE_DIVIDEND -> nonEligible = nonEligible.plus(p.gross());
                    default -> {}
                }
            }
        }
        return SplitDividends.of(eligible, nonEligible);
    }

    @Override
    public List<Warning> warnings(
            List<Income> incomes,
            Map<CorporationId, TosiFree> free,
            List<IncomeYear> incomeYears,
            Function<PersonId, String> personName,
            Function<CorporationId, String> corporationName) {
        var warnings = new ArrayList<Warning>();
        for (var income : fixedPlanDividends(incomes, free)) {
            var payerFree = getRequired(free, income.getPayerId());
            for (var y : incomeYears) {
                var split = splitTaxable(income, y, payerFree);
                Money amount = split.eligible().plus(split.nonEligible());
                if (amount.isPositive()) {
                    warnings.add(Warning.builder()
                            .year(y.year())
                            .code("TOSI")
                            .about(List.of(income.getPersonId(), income.getPayerId()))
                            .amount(amount)
                            .message(String.format(
                                    "%s's dividends from %s are split income (TOSI): no exclusion "
                                            + "applies, so they're taxed at the top rate with only the dividend tax "
                                            + "credit.",
                                    personName.apply(income.getPersonId()), corporationName.apply(income.getPayerId())))
                            .build());
                    break;
                }
            }
        }
        return warnings;
    }

    /** The dividend isn't split income: wholly an excluded amount, or the person no specified individual. */
    private static boolean free(TosiResponse response, int dividend) {
        return !response.specifiedIndividual()
                || response.dividends().get(dividend).excluded();
    }

    private static List<Income> fixedPlanDividends(List<Income> incomes, Map<CorporationId, TosiFree> free) {
        return incomes.stream()
                .filter(income -> income.findPayerId().filter(free::containsKey).isPresent()
                        && income.findDividendType().isPresent())
                .toList();
    }
}
