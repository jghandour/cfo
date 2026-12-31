package com.jagsits.financial.planning.event;

import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.id.TrustId;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.*;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Worked out once before the years run; the verticals take their dates from here. Events before the projection's start
 * are kept: they say where things stand (an RRSP converted years ago is a RRIF).
 */
public final class LifeEvents {

    private final Map<PersonId, LocalDate> retirements = new HashMap<>();
    private final List<LifeEvent.Union> unions = new ArrayList<>();

    private final List<LifeEvent.Separation> separations = new ArrayList<>();
    private final List<LifeEvent.Divorce> divorces = new ArrayList<>();
    private final Map<PersonId, LifeEvent.Birth> births = new HashMap<>();
    /** Direct parent/grandparent dependants of a person (excluding siblingship through Birth.parents). */
    private final Map<PersonId, Set<PersonId>> linealAncestors = new HashMap<>();
    /** Precomputed transitive ancestors of every person with known parents or lineal ancestors. */
    private final Map<PersonId, Set<PersonId>> ancestorsByPerson = new HashMap<>();

    private final Map<PersonId, LocalDate> deaths = new HashMap<>();
    private final Map<PensionKey, LocalDate> pensionStarts = new HashMap<>();
    /** An account given as a LIF has none. */
    private final Map<AccountId, LocalDate> conversions = new HashMap<>();

    private final Map<CorporationId, LocalDate> closings = new HashMap<>();
    private final Map<PropertyId, LocalDate> sales = new HashMap<>();
    private final Map<PropertyId, LocalDate> purchases = new HashMap<>();
    /** Each closing corporation's sole corporate parent (s. 88(1)), taking its in-force policies on its closing day. */
    private final Map<CorporationId, CorporationId> closedParents = new HashMap<>();
    /** The corporations an earlier death's estate winds up (withDissolutions). */
    private final Map<CorporationId, Dissolution> dissolutions = new HashMap<>();

    /** The corporations that redeem an earlier death's estate's shares (withRedemptions). */
    private final Map<CorporationId, Dissolution> redemptions = new HashMap<>();

    /** By corporation, the holders as the plan lists them whose shares an earlier estate held, redeemed on the day. */
    private final Map<CorporationId, Map<PartyId, LocalDate>> redeemedHolders = new LinkedHashMap<>();

    private final List<LifeEvent> all;

    private LifeEvents(Collection<? extends LifeEvent> events) {
        for (var event : events) {
            var previous = switch (event) {
                case LifeEvent.Retirement r -> retirements.put(r.personId(), r.date());
                case LifeEvent.Union u -> {
                    unions.add(u);
                    yield null;
                }
                case LifeEvent.Separation s -> {
                    separations.add(s);
                    yield null;
                }
                case LifeEvent.Divorce d -> {
                    divorces.add(d);
                    yield null;
                }
                case LifeEvent.Birth b -> births.put(b.personId(), b);
                case LifeEvent.Death d -> deaths.put(d.personId(), d.date());
                case LifeEvent.PensionStart p ->
                    pensionStarts.put(
                            PensionKey.builder()
                                    .personId(p.personId())
                                    .pension(p.pension())
                                    .build(),
                            p.date());
                case LifeEvent.RrifConversion c -> conversions.put(c.accountId(), c.date());
                case LifeEvent.LifConversion c -> conversions.put(c.accountId(), c.date());
                case LifeEvent.CorporationClosing c -> closings.put(c.corporationId(), c.date());
                case LifeEvent.Sale s -> sales.put(s.propertyId(), s.date());
                case LifeEvent.Purchase p -> purchases.put(p.propertyId(), p.date());
            };
            if (previous != null) {
                throw new IllegalArgumentException("More than one event of its kind: " + event);
            }
        }
        unions.sort(comparing(LifeEvent.Union::date));
        all = events.stream()
                .<LifeEvent>map(e -> e)
                .sorted(comparing(LifeEvent::date))
                .toList();
        recomputeAncestors();
    }

    private void recomputeAncestors() {
        ancestorsByPerson.clear();
        var ids = new HashSet<PersonId>(births.keySet());
        ids.addAll(linealAncestors.keySet());
        for (var id : ids) {
            var found = new HashSet<PersonId>();
            var pending = new ArrayDeque<>(parentsOf(id));
            var direct = linealAncestors.get(id);
            if (direct != null) {
                pending.addAll(direct);
            }
            while (!pending.isEmpty()) {
                var parent = pending.pop();
                if (found.add(parent)) {
                    pending.addAll(parentsOf(parent));
                    var parentDirect = linealAncestors.get(parent);
                    if (parentDirect != null) {
                        pending.addAll(parentDirect);
                    }
                }
            }
            if (!found.isEmpty()) {
                ancestorsByPerson.put(id, Set.copyOf(found));
            }
        }
    }

    public Optional<LocalDate> findSale(PropertyId propertyId) {
        return Optional.ofNullable(sales.get(propertyId));
    }

    public Optional<LocalDate> findPurchase(PropertyId propertyId) {
        return Optional.ofNullable(purchases.get(propertyId));
    }

    public List<LifeEvent> between(LocalDate first, LocalDate last) {
        return all.stream()
                .filter(e -> !e.date().isBefore(first) && !e.date().isAfter(last))
                .toList();
    }

    public static LifeEvents of(Collection<? extends LifeEvent> events) {
        return new LifeEvents(events);
    }

    /**
     * A corporation an earlier death's estate, with no heir to the deceased's shares, winds up on {@code day}, the day
     * after the year of the death: gone from then, its policies the estate's.
     */
    @Builder(toBuilder = true)
    public record Dissolution(LocalDate day, PersonId deceased) {
        public Dissolution {
            requireNonNull(day);
            requireNonNull(deceased);
        }
    }

    /** These events with each descendant's direct parent/grandparent dependants for s. 251(6)(a) ancestry. */
    public LifeEvents withLinealAncestors(Map<PersonId, ? extends Collection<PersonId>> ancestors) {
        var with = new LifeEvents(all);
        with.closedParents.putAll(closedParents);
        with.dissolutions.putAll(dissolutions);
        with.redemptions.putAll(redemptions);
        with.redeemedHolders.putAll(redeemedHolders);
        linealAncestors.forEach((person, parents) -> with.linealAncestors.put(person, Set.copyOf(parents)));
        ancestors.forEach((person, parents) -> with.linealAncestors.put(person, Set.copyOf(parents)));
        with.recomputeAncestors();
        return with;
    }

    /** These events with the corporations their earlier deaths' estates wind up (Dissolution). */
    public LifeEvents withDissolutions(Map<CorporationId, Dissolution> dissolved) {
        var with = new LifeEvents(all);
        with.closedParents.putAll(closedParents);
        with.dissolutions.putAll(dissolutions);
        with.redemptions.putAll(redemptions);
        with.redeemedHolders.putAll(redeemedHolders);
        with.dissolutions.putAll(dissolved);
        linealAncestors.forEach((person, parents) -> with.linealAncestors.put(person, Set.copyOf(parents)));
        with.ancestorsByPerson.clear();
        with.ancestorsByPerson.putAll(ancestorsByPerson);
        return with;
    }

    /** These events with each closing corporation's sole corporate parent (s. 88(1)). */
    public LifeEvents withClosedParents(Map<CorporationId, CorporationId> parents) {
        var with = new LifeEvents(all);
        with.dissolutions.putAll(dissolutions);
        with.redemptions.putAll(redemptions);
        with.redeemedHolders.putAll(redeemedHolders);
        with.closedParents.putAll(closedParents);
        with.closedParents.putAll(parents);
        linealAncestors.forEach((person, anc) -> with.linealAncestors.put(person, Set.copyOf(anc)));
        with.ancestorsByPerson.clear();
        with.ancestorsByPerson.putAll(ancestorsByPerson);
        return with;
    }

    /**
     * Who holds a corporation's property on {@code day} after any closing into its sole corporate parent on an earlier
     * day ({@code day > closingDay}), before any estate dissolution.
     */
    public PartyId corporationOwnerOn(PartyId owner, LocalDate day) {
        PartyId current = owner;
        var seen = new HashSet<CorporationId>();
        while (current instanceof CorporationId corp && seen.add(corp)) {
            var closing = findClosing(corp);
            var parent = closedParents.get(corp);
            if (closing.isPresent() && parent != null && day.isAfter(closing.get())) {
                current = parent;
            } else {
                break;
            }
        }
        return current;
    }

    /**
     * Who holds a life insurance policy on {@code day}: following any closing into its sole corporate parent on an
     * earlier day, and then any earlier estate's dissolution on or before {@code day}.
     */
    public PartyId policyOwnerOn(PartyId owner, LocalDate day) {
        PartyId current = corporationOwnerOn(owner, day);
        return current.findCorporation()
                .flatMap(this::findDissolution)
                .filter(d -> !day.isBefore(d.day()))
                .<PartyId>map(d -> TrustId.estateOf(d.deceased()))
                .orElse(current);
    }

    public Optional<Dissolution> findDissolution(CorporationId id) {
        return Optional.ofNullable(dissolutions.get(id));
    }

    /**
     * The day a corporation redeems an earlier death's estate's shares (s. 84(3)), the day after the year of the death,
     * and whose estate: it runs on, its claims on the deceased's life received by the day before at the latest.
     */
    public Optional<Dissolution> findRedemption(CorporationId id) {
        return Optional.ofNullable(redemptions.get(id));
    }

    /**
     * By corporation, the holders as the plan lists them whose shares an earlier death's estate held, each with the day
     * the corporation redeems them (s. 84(3)): who holds its shares from then for what reads the plan's holders alone
     * (association, TOSI, funding; SharesAtDeaths.redeemedIn).
     */
    public Map<CorporationId, Map<PartyId, LocalDate>> redeemedHolders() {
        return Collections.unmodifiableMap(redeemedHolders);
    }

    /**
     * These events with the corporations that redeem an earlier death's estate's shares (findRedemption), and the
     * holders whose shares they redeem (redeemedHolders).
     */
    public LifeEvents withRedemptions(
            Map<CorporationId, Dissolution> redeemed, Map<CorporationId, Map<PartyId, LocalDate>> holders) {
        if (redeemed.isEmpty()) {
            return this;
        }
        var with = new LifeEvents(all);
        with.closedParents.putAll(closedParents);
        with.dissolutions.putAll(dissolutions);
        with.redemptions.putAll(redemptions);
        with.redeemedHolders.putAll(redeemedHolders);
        with.redemptions.putAll(redeemed);
        holders.forEach((id, held) -> with.redeemedHolders.put(id, Map.copyOf(held)));
        linealAncestors.forEach((person, parents) -> with.linealAncestors.put(person, Set.copyOf(parents)));
        with.ancestorsByPerson.clear();
        with.ancestorsByPerson.putAll(ancestorsByPerson);
        return with;
    }

    /** Whether the deceased's estate winds up corporations, an earlier death's the run follows. */
    public boolean windsUp(PersonId deceased) {
        return dissolutions.values().stream().anyMatch(d -> d.deceased().equals(deceased));
    }

    /** Whether an earlier death's estate has wound it up by the start of the year: it has no taxation year in it. */
    public boolean dissolvedBy(CorporationId id, Year year) {
        return findDissolution(id).filter(d -> !d.day().isAfter(year.atDay(1))).isPresent();
    }

    public LocalDate getRetirement(PersonId id) {
        return get(retirements, id, "retirement");
    }

    public List<LifeEvent.Union> unions() {
        return List.copyOf(unions);
    }

    /** The days the two's unions began, a reconciliation's among them. */
    public List<LocalDate> unionDays(PersonId a, PersonId b) {
        return unions.stream()
                .filter(u -> u.includes(a) && u.includes(b))
                .map(LifeEvent.Union::date)
                .toList();
    }

    public List<LifeEvent.Separation> separationsIn(Year year) {
        return separations.stream()
                .filter(s -> Year.from(s.date()).equals(year))
                .sorted(comparing(LifeEvent.Separation::date))
                .toList();
    }

    /** The couple's latest before it. */
    public LifeEvent.Union getUnion(LifeEvent.Separation separation) {
        return unions.reversed().stream()
                .filter(separation::ends)
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No union ended by " + separation));
    }

    /** Their first day apart. */
    public Optional<LocalDate> findSeparation(LifeEvent.Union union) {
        return separations.stream()
                .filter(s -> s.ends(union))
                .map(LifeEvent.Separation::date)
                .min(naturalOrder());
    }

    public Optional<LocalDate> findDivorce(LifeEvent.Union union) {
        return divorces.stream()
                .filter(d -> d.ends(union))
                .map(LifeEvent.Divorce::date)
                .min(naturalOrder());
    }

    /**
     * A union's days for the tax on split income's spouse (ITA s. 120.4(1.1)(c)(i), the spouse when an amount is
     * received): from its day, to a marriage's divorce (a married spouse is one until it, living apart or not) or a
     * common-law partnership's first day apart (s. 248(1) "common-law partner": the 90 days apart include it; the plan's
     * separations are breakdowns).
     *
     * @param end       null: not ended
     * @param commonLaw a common-law partnership's, not a marriage's
     */
    @Builder(toBuilder = true)
    public record SpouseDays(
            PersonId partner, LocalDate start, @Nullable LocalDate end, boolean commonLaw) {

        /** The days apart that end a common-law partnership (s. 248(1) "common-law partner"). */
        private static final int DAYS_APART = 90;

        /**
         * Whether a later union of the same two continues this one, the two never apart as spouses between: begun by
         * this one's end; or, a common-law partnership's, before they'd lived apart "for a period of at least 90 days",
         * since until then they're deemed still cohabiting (s. 248(1) "common-law partner"). After a divorce, or 90
         * days apart, the later union is its own, from its own day (for common-law partners, the plan's: 12 months
         * together again, or a child together).
         */
        public boolean continuedBy(SpouseDays later) {
            return end == null
                    || !later.start().isAfter(end)
                    || (commonLaw && ChronoUnit.DAYS.between(end, later.start()) < DAYS_APART);
        }

        /** These and a later union's of the same two that continues it ({@link #continuedBy}). */
        public SpouseDays through(SpouseDays later) {
            return toBuilder().end(later.end()).commonLaw(later.commonLaw()).build();
        }
    }

    /** Each of their unions' {@link SpouseDays}, in the order they began. */
    public List<SpouseDays> spouseDays(PersonId id) {
        return unions.stream()
                .filter(u -> u.includes(id))
                .map(u -> SpouseDays.builder()
                        .partner(u.partnerOf(id))
                        .start(u.date())
                        .end(spouseUntil(u).orElse(null))
                        .commonLaw(u.commonLaw())
                        .build())
                .toList();
    }

    /** The days a union begins or ends as {@link SpouseDays} has them: who is a spouse may change from each. */
    public Set<LocalDate> spouseChanges() {
        var days = new TreeSet<LocalDate>();
        for (var u : unions) {
            days.add(u.date());
            spouseUntil(u).ifPresent(days::add);
        }
        return days;
    }

    private Optional<LocalDate> spouseUntil(LifeEvent.Union union) {
        return union.commonLaw() ? findSeparation(union) : findDivorce(union);
    }

    /**
     * Living separate and apart at the year's end because of a breakdown (ITA s. 120.4(1.1)(e)): the two's latest union
     * by then separated by then (the plan's separations are breakdowns).
     */
    public boolean livingApartAtEndOf(PersonId a, PersonId b, Year year) {
        LocalDate last = year.atDay(year.length());
        return unions.stream()
                .filter(u -> u.includes(a) && u.includes(b) && !u.date().isAfter(last))
                .max(comparing(LifeEvent.Union::date))
                .flatMap(this::findSeparation)
                .filter(day -> !day.isAfter(last))
                .isPresent();
    }

    /** In a union by its end, not separated, both alive. */
    public Optional<PersonId> findSpouse(PersonId id, Year year) {
        return unionBy(id, year)
                .filter(u -> !separatedBy(u, year))
                .map(u -> u.partnerOf(id))
                .filter(partner -> isAlive(id, year) && isAlive(partner, year));
    }

    /**
     * Whether the person's spouse in {@code year} was their spouse the year before too: the one a split-pension amount
     * of that year was elected with (s. 60.03(1) "pension transferee").
     */
    public boolean stillLastYearsSpouse(PersonId id, Year year) {
        var spouse = findSpouse(id, year);
        return spouse.isPresent() && spouse.equals(findSpouse(id, year.minusYears(1)));
    }

    /** In a union formed by then, not separated by then, both alive past it. */
    public Optional<PersonId> findSpouseAtEndOf(PersonId id, LocalDate date) {
        return findSpouseOn(id, date, true);
    }

    /** In a union formed by it, not separated by it (a separation's day is the first apart), both alive on it. */
    public Optional<PersonId> findSpouseOn(PersonId id, LocalDate date) {
        return findSpouseOn(id, date, false);
    }

    private Optional<PersonId> findSpouseOn(PersonId id, LocalDate date, boolean atEnd) {
        for (int i = unions.size() - 1; i >= 0; i--) {
            var union = unions.get(i);
            if (union.includes(id) && !union.date().isAfter(date)) {
                var partner = union.partnerOf(id);
                if (separatedOn(union, date) || dead(id, date, atEnd) || dead(partner, date, atEnd)) {
                    return Optional.empty();
                }
                return Optional.of(partner);
            }
        }
        return Optional.empty();
    }

    private boolean separatedOn(LifeEvent.Union union, LocalDate date) {
        for (int i = 0; i < separations.size(); i++) {
            var s = separations.get(i);
            if (s.ends(union) && !s.date().isAfter(date)) {
                return true;
            }
        }
        return false;
    }

    private boolean divorcedOn(LifeEvent.Union union, LocalDate date) {
        for (int i = 0; i < divorces.size(); i++) {
            var d = divorces.get(i);
            if (d.ends(union) && !d.date().isAfter(date)) {
                return true;
            }
        }
        return false;
    }

    private boolean divorcedBy(LifeEvent.Union union, Year year) {
        int y = year.getValue();
        for (int i = 0; i < divorces.size(); i++) {
            var d = divorces.get(i);
            if (d.ends(union) && d.date().getYear() <= y) {
                return true;
            }
        }
        return false;
    }

    /** Died before the day, or on it where it's read at its end. */
    private boolean dead(PersonId id, LocalDate date, boolean atEnd) {
        LocalDate death = deaths.getOrDefault(id, LocalDate.MAX);
        return death.isBefore(date) || (atEnd && death.equals(date));
    }

    /**
     * s. 251.1(1)(a)'s spouses or common-law partners in the year, each alive in it with them, from every union they're
     * in, not only the latest: one married to them, separated or not, until a divorce by its end; a common-law partner
     * until the union's end (s. 248(1) "common-law partner": no longer cohabiting once they've lived apart 90 days, from
     * the first of them, as the union's end is). A union after a separation with no divorce leaves both.
     */
    public Set<PersonId> affiliatedSpouses(PersonId id, Year year) {
        if (unions.isEmpty() || !isAlive(id, year)) {
            return Set.of();
        }
        int y = year.getValue();
        PersonId first = null;
        Set<PersonId> many = null;
        for (int i = 0; i < unions.size(); i++) {
            var union = unions.get(i);
            if (union.includes(id) && union.date().getYear() <= y) {
                var partner = union.partnerOf(id);
                boolean separated = separatedBy(union, year);
                boolean ended = union.commonLaw() ? separated : separated && divorcedBy(union, year);
                if (!ended && isAlive(partner, year)) {
                    if (first == null) {
                        first = partner;
                    } else if (!first.equals(partner)) {
                        if (many == null) {
                            many = new LinkedHashSet<>();
                            many.add(first);
                        }
                        many.add(partner);
                    }
                }
            }
        }
        if (many != null) {
            return many;
        }
        return first == null ? Set.of() : Set.of(first);
    }

    /** As {@link #affiliatedSpouses} on the day: married and not divorced by it, or in a union not ended by it. */
    public Set<PersonId> affiliatedSpousesOn(PersonId id, LocalDate date) {
        return affiliatedSpousesOn(id, date, false);
    }

    private Set<PersonId> affiliatedSpousesOn(PersonId id, LocalDate date, boolean atEnd) {
        if (unions.isEmpty() || dead(id, date, atEnd)) {
            return Set.of();
        }
        PersonId first = null;
        Set<PersonId> many = null;
        for (int i = 0; i < unions.size(); i++) {
            var union = unions.get(i);
            if (union.includes(id) && !union.date().isAfter(date)) {
                var partner = union.partnerOf(id);
                boolean separated = separatedOn(union, date);
                boolean ended = union.commonLaw() ? separated : separated && divorcedOn(union, date);
                if (!ended && !dead(partner, date, atEnd)) {
                    if (first == null) {
                        first = partner;
                    } else if (!first.equals(partner)) {
                        if (many == null) {
                            many = new LinkedHashSet<>();
                            many.add(first);
                        }
                        many.add(partner);
                    }
                }
            }
        }
        if (many != null) {
            return many;
        }
        return first == null ? Set.of() : Set.of(first);
    }

    /** The rollovers' spouse (ITA ss. 70(6), 60(l), 146(8.9)): also a married spouse separated but not divorced. */
    public Optional<PersonId> findSpouseAtDeath(PersonId id, Year year) {
        LocalDate death = getDeath(id);
        return findSpouse(id, year)
                .or(() -> unionBy(id, year)
                        .filter(u -> !u.commonLaw()
                                && divorces.stream()
                                        .noneMatch(d -> d.ends(u) && !d.date().isAfter(death)))
                        .map(u -> u.partnerOf(id))
                        .filter(partner -> isAlive(partner, year)));
    }

    /**
     * The CPP's survivor (CPP Act s. 42(1)), one who outlives them: (b) the common-law partner at the death, cohabiting
     * with them in the union then and for a continuous year before (s. 2(1) "common-law partner"), else (a) the person
     * married to them then, separated or not, in any union not ended by a divorce by the death.
     */
    public Optional<PersonId> findSurvivor(PersonId deceased) {
        LocalDate death = getDeath(deceased);
        Year year = Year.from(death);
        var commonLawPartner = findSpouse(deceased, year)
                .filter(_ -> unionBy(deceased, year)
                        .filter(u -> u.commonLaw()
                                && !death.isBefore(u.cohabitedFrom().plusYears(1)))
                        .isPresent());
        return commonLawPartner
                .or(() -> unions.reversed().stream()
                        .filter(u -> u.includes(deceased)
                                && !u.commonLaw()
                                && !u.date().isAfter(death)
                                && divorces.stream()
                                        .noneMatch(d -> d.ends(u) && !d.date().isAfter(death)))
                        .map(u -> u.partnerOf(deceased))
                        .findFirst())
                .filter(survivor -> death.isBefore(getDeath(survivor)));
    }

    /**
     * Who takes their shares from the day after their death: their spouse who takes by the will and outlives the year of
     * the death, rolled over (ITA s. 70(6)); empty, their estate keeps them.
     */
    public Optional<PersonId> findHeir(PersonId holder) {
        Year year = Year.from(getDeath(holder));
        return findSpouseByWill(holder, year).filter(spouse -> isAlive(spouse, year.plusYears(1)));
    }

    /**
     * For whom the estate of one with no heir (findHeir) holds what they held alone, as the plan's succession has it
     * (docs/model/estates.md): the taxpayers who outlive the year of the death to whom the succession law leaves the
     * will's gifts, alike; none in the plan where the estate leaves the household or no one outlives the year.
     */
    public List<PersonId> estateHeirs(PersonId deceased) {
        if (estateLeavesHousehold(deceased)) {
            return List.of();
        }
        Year next = Year.from(getDeath(deceased)).plusYears(1);
        return deaths.keySet().stream()
                .filter(p -> isAlive(p, next) && !revokesGiftsTo(deceased, p))
                .sorted(comparing(PersonId::value))
                .toList();
    }

    /**
     * Whether the will's gift over takes effect for the estate: no heir in the plan takes from it (estateHeirs), and a
     * spouse dying the same day doesn't either, the province's succession law disposing of the deceased's property as
     * if they had survived the spouse (Union.survivingOnSimultaneousDeath).
     */
    public boolean giftOverTakesEffect(PersonId deceased) {
        if (!estateHeirs(deceased).isEmpty()) {
            return false;
        }
        LocalDate death = getDeath(deceased);
        return unions.stream()
                .filter(u -> u.includes(deceased)
                        && death.equals(deaths.get(u.partnerOf(deceased)))
                        && findSpouseAtDeath(deceased, Year.from(death))
                                .filter(u.partnerOf(deceased)::equals)
                                .isPresent())
                .allMatch(u -> u.survivingOnSimultaneousDeath().contains(deceased));
    }

    /** The one who died whose estate (TrustId.estateOf) a trust is; empty, it's no estate of the plan's. */
    public Optional<PersonId> findDeceasedOf(TrustId trust) {
        return deaths.keySet().stream()
                .filter(p -> TrustId.estateOf(p).equals(trust))
                .findFirst();
    }

    /**
     * Who takes by the will what they held alone: the rollovers' spouse, unless the province's succession law revokes
     * the will's gifts to them (a separation, docs/model/estates.md).
     */
    public Optional<PersonId> findSpouseByWill(PersonId id, Year year) {
        return findSpouseAtDeath(id, year)
                .filter(spouse -> unionBy(id, year)
                        .filter(u -> u.partnerOf(id).equals(spouse)
                                && u.giftsToPartnerRevoked().contains(id))
                        .isEmpty());
    }

    /** Whether the province's succession law revoked the deceased's will's gifts to this partner at the death. */
    public boolean revokesGiftsTo(PersonId deceased, PersonId partner) {
        return unions.stream()
                .anyMatch(u -> u.includes(deceased)
                        && u.partnerOf(deceased).equals(partner)
                        && u.giftsToPartnerRevoked().contains(deceased));
    }

    /**
     * Whether the deceased's estate leaves the household at the death, to its heir outside the plan: someone in the
     * household outlives the year, but only a spouse whose gifts the province's succession law revoked, so no one in
     * the plan takes what the deceased held but by survivorship or a designation (docs/model/estates.md).
     */
    public boolean estateLeavesHousehold(PersonId deceased) {
        if (unions.stream().allMatch(u -> u.giftsToPartnerRevoked().isEmpty())) {
            return false;
        }
        Year next = Year.from(getDeath(deceased)).plusYears(1);
        var survivors = deaths.keySet().stream().filter(p -> isAlive(p, next)).toList();
        return !survivors.isEmpty() && survivors.stream().allMatch(p -> revokesGiftsTo(deceased, p));
    }

    /**
     * The spouse who takes what they held alone, as it passes: under a will the will's spouse, outside the estate (a
     * beneficiary designated by instrument, which the succession law's revocation doesn't reach) the rollovers'.
     */
    public Optional<PersonId> findSpouseTaking(PersonId id, Year year, PassesBy passesBy) {
        return passesBy == PassesBy.OUTSIDE_ESTATE ? findSpouseAtDeath(id, year) : findSpouseByWill(id, year);
    }

    public boolean isCouple(Year year) {
        return unions.stream().anyMatch(u -> findSpouse(u.first(), year).isPresent());
    }

    /**
     * The spouse or common-law partner whose age a RRIF's minimum is figured on, the first annuitant having so elected
     * (ITA s. 146.3(1) "minimum amount" B(b): "an individual who was the spouse or common-law partner of the first
     * annuitant at the time of the election", made "before any payment has been made under the fund"): the one in a
     * union with the annuitant in the year the fund is converted; a fund already one at the plan's start, at the
     * start, the plan having no earlier record of it.
     */
    public Optional<PersonId> findMinimumSpouse(AccountId fund, PersonId annuitant, Year start) {
        return findSpouse(annuitant, findConversion(fund).map(Year::from).orElse(start));
    }

    /** Whatever the year and whether either is alive. */
    public Optional<PersonId> findPartner(PersonId id) {
        return unions.reversed().stream()
                .filter(u -> u.includes(id))
                .findFirst()
                .map(u -> u.partnerOf(id));
    }

    public MaritalStatus maritalStatus(PersonId id, Year year) {
        return unionBy(id, year)
                .map(u -> separatedBy(u, year)
                        ? MaritalStatus.SEPARATED
                        : isAlive(u.partnerOf(id), year) ? MaritalStatus.SPOUSE : MaritalStatus.WIDOWED)
                .orElse(MaritalStatus.SINGLE);
    }

    private Optional<LifeEvent.Union> unionBy(PersonId id, Year year) {
        // A loop, not a stream: asked for every flow a spouse's attribution or claim reads.
        for (int i = unions.size() - 1; i >= 0; i--) {
            var union = unions.get(i);
            if (union.includes(id) && !Year.from(union.date()).isAfter(year)) {
                return Optional.of(union);
            }
        }
        return Optional.empty();
    }

    /** No longer spouses that year, as marital status is on December 31. */
    private boolean separatedBy(LifeEvent.Union union, Year year) {
        for (var separation : separations) {
            if (separation.ends(union) && !Year.from(separation.date()).isAfter(year)) {
                return true;
            }
        }
        return false;
    }

    /** ITA s. 251(2)(a), (6): blood is through the plan's parents. */
    public boolean isRelated(PersonId a, PersonId b, Year year) {
        if (a.equals(b)) {
            return false;
        }
        if (byBlood(a, b)) {
            return true;
        }
        return relatedBy(a, b, spousesFor251(a, year), spousesFor251(b, year));
    }

    /** ITA s. 251(2)(a), (6) on the day: blood through the plan's parents, a spouse as on the day. */
    public boolean isRelatedOn(PersonId a, PersonId b, LocalDate date) {
        return isRelatedOn(a, b, date, false);
    }

    /**
     * As {@link #isRelatedOn}, at the day's end: a marriage a death that day ended no longer connects anyone
     * (s. 251(6)(b) "married to the other": a death is at its day's end).
     */
    public boolean isRelatedAtEndOf(PersonId a, PersonId b, LocalDate date) {
        return isRelatedOn(a, b, date, true);
    }

    private boolean isRelatedOn(PersonId a, PersonId b, LocalDate date, boolean atEnd) {
        if (a.equals(b)) {
            return false;
        }
        return byBlood(a, b) || relatedBy(a, b, spousesFor251On(a, date, atEnd), spousesFor251On(b, date, atEnd));
    }

    private boolean relatedBy(PersonId a, PersonId b, Set<PersonId> spousesOfA, Set<PersonId> spousesOfB) {
        if (spousesOfA.contains(b)) {
            return true;
        }
        for (var s : spousesOfA) {
            if (byBlood(s, b)) {
                return true;
            }
        }
        for (var s : spousesOfB) {
            if (byBlood(s, a)) {
                return true;
            }
        }
        return false;
    }

    /** As s. 251.1(1)(a)'s spouses on the day (s. 251(6)(b) "married to the other"). */
    private Set<PersonId> spousesFor251On(PersonId id, LocalDate date, boolean atEnd) {
        return affiliatedSpousesOn(id, date, atEnd);
    }

    /** s. 251(6)(b) "married to the other": as s. 251.1(1)(a)'s spouses, a death ending the marriage. */
    private Set<PersonId> spousesFor251(PersonId id, Year year) {
        return affiliatedSpouses(id, year);
    }

    private boolean byBlood(PersonId a, PersonId b) {
        if (ancestors(a).contains(b) || ancestors(b).contains(a)) {
            return true;
        }
        var parentsA = parentsOf(a);
        if (parentsA.isEmpty()) {
            return false;
        }
        var parentsB = parentsOf(b);
        if (parentsB.isEmpty()) {
            return false;
        }
        for (int i = 0; i < parentsA.size(); i++) {
            if (parentsB.contains(parentsA.get(i))) {
                return true;
            }
        }
        return false;
    }

    private Set<PersonId> ancestors(PersonId id) {
        return ancestorsByPerson.getOrDefault(id, Set.of());
    }

    public Optional<LocalDate> findBirthDate(PersonId id) {
        return Optional.ofNullable(births.get(id)).map(LifeEvent.Birth::date);
    }

    public List<PersonId> parentsOf(PersonId id) {
        var birth = births.get(id);
        return birth == null ? List.of() : birth.parents();
    }

    /** Empty for someone the plan gives no death (a dependant). */
    public Optional<LocalDate> findDeath(PersonId id) {
        return Optional.ofNullable(deaths.get(id));
    }

    public LocalDate getDeath(PersonId id) {
        return get(deaths, id, "death");
    }

    public LocalDate getFirstDeath() {
        return deaths.values().stream().min(naturalOrder()).orElseThrow(() -> new NoSuchElementException("No death"));
    }

    /** The first death on or after {@code from} and on or before {@code to}. */
    public Optional<LocalDate> findFirstDeathBetween(LocalDate from, LocalDate to) {
        return deaths.values().stream()
                .filter(death -> !death.isBefore(from) && !death.isAfter(to))
                .min(naturalOrder());
    }

    public LocalDate getLastDeath() {
        return deaths.values().stream().max(naturalOrder()).orElseThrow(() -> new NoSuchElementException("No death"));
    }

    /** The last of the dependants' (a birth with parents) birthdays at the age. */
    public LocalDate getYoungestDependantBirthday(int age) {
        return births.values().stream()
                .filter(birth -> !birth.parents().isEmpty())
                .map(birth -> birth.date().plusYears(age))
                .max(naturalOrder())
                .orElseThrow(() -> new NoSuchElementException("No dependant"));
    }

    public LocalDate getBirthday(PersonId id, int age) {
        var birth = births.get(id);
        if (birth == null) {
            throw new NoSuchElementException("No birth for " + id);
        }
        return birth.date().plusYears(age);
    }

    /** Someone the plan gives no death (a dependant) always is. */
    public boolean isAlive(PersonId id, Year year) {
        return year.getValue() <= deaths.getOrDefault(id, LocalDate.MAX).getYear();
    }

    /** The day of death is the last day lived ({@link PlanDate.Death}); a dependant, given no death, always is. */
    public boolean isAliveAfter(PersonId id, LocalDate date) {
        return deaths.getOrDefault(id, LocalDate.MAX).isAfter(date);
    }

    /** Someone the plan gives no death (a dependant) never does. */
    public boolean diesIn(PersonId id, Year year) {
        var death = deaths.get(id);
        return death != null && death.getYear() == year.getValue();
    }

    public boolean anyDeathOn(LocalDate day) {
        return deaths.containsValue(day);
    }

    /** The months of the year the union covers, the month it began counting; twelve with no spouse in it. */
    public int unionMonths(PersonId id, Year year) {
        var union = unionBy(id, year);
        if (union.isEmpty() || findSpouse(id, year).isEmpty()) {
            return 12;
        }
        var began = union.get().date();
        return Year.from(began).equals(year) ? 13 - began.getMonthValue() : 12;
    }

    /**
     * The day their union began, where it began in the year after its first day (each unmarried before it); none with
     * no spouse in it.
     */
    public @Nullable LocalDate unionDateIn(PersonId id, Year year) {
        var union = unionBy(id, year);
        if (union.isEmpty() || findSpouse(id, year).isEmpty()) {
            return null;
        }
        var began = union.get().date();
        return Year.from(began).equals(year) && began.getDayOfYear() > 1 ? began : null;
    }

    /** Their day of death, if in the year. */
    public @Nullable LocalDate deathIn(PersonId id, Year year) {
        return diesIn(id, year) ? getDeath(id) : null;
    }

    /** The day of death of their spouse in the year, if the spouse died in it. */
    public @Nullable LocalDate spouseDeathIn(PersonId id, Year year) {
        return findSpouse(id, year).map(spouse -> deathIn(spouse, year)).orElse(null);
    }

    Optional<LocalDate> findPensionStart(PersonId id, LifeEvent.Pension pension) {
        return Optional.ofNullable(pensionStarts.get(
                PensionKey.builder().personId(id).pension(pension).build()));
    }

    public LocalDate getPensionStart(PersonId id, LifeEvent.Pension pension) {
        return findPensionStart(id, pension)
                .orElseThrow(() -> new NoSuchElementException("No " + pension + " for " + id));
    }

    public Optional<LocalDate> findConversion(AccountId id) {
        return Optional.ofNullable(conversions.get(id));
    }

    /** A conversion is a year's December 31. */
    public boolean isConverted(AccountId id, Year year) {
        return findConversion(id).filter(date -> year.isAfter(Year.from(date))).isPresent();
    }

    public boolean convertsIn(AccountId id, Year year) {
        return findConversion(id).filter(date -> Year.from(date).equals(year)).isPresent();
    }

    public Optional<LocalDate> findClosing(CorporationId id) {
        return Optional.ofNullable(closings.get(id));
    }

    /**
     * The corporation's last day, where the household's records with it end: its closing, or the day before an earlier
     * death's estate winds it up (findDissolution), a dissolution being a closing to them; none where it runs on.
     */
    public Optional<LocalDate> findLastDay(CorporationId id) {
        return findClosing(id).or(() -> findDissolution(id).map(d -> d.day().minusDays(1)));
    }

    /** Whether an earlier death's estate has wound the corporation up by the day (findDissolution). */
    public boolean dissolvedOn(CorporationId id, LocalDate day) {
        return findDissolution(id).filter(d -> !day.isBefore(d.day())).isPresent();
    }

    private static <K> LocalDate get(Map<K, LocalDate> dates, K id, String kind) {
        var date = dates.get(id);
        if (date == null) {
            throw new NoSuchElementException("No " + kind + " for " + id);
        }
        return date;
    }

    @Builder(toBuilder = true)
    private record PensionKey(PersonId personId, LifeEvent.Pension pension) {}
}
