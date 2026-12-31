package com.jagsits.financial.planning.corporation.model;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.association.AssociationRequest;
import com.jagsits.financial.corporate.association.AssociationResponse;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.event.LifeEvents;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The plan's corporations' association by taxation year (ITA s. 256), from the association calculator: each year's
 * request from the shareholdings as entered, a period from its first day and from each day they change in it (a
 * trust's rollout, Shareholders), their classes valued at the last December 31 before it for a run (valuedBy; the first
 * year and those before it at the opening, all the plan knows of them), the corporations not closed before the year and
 * who is related in it. A question about a corporation's year (s. 256(1): "in a taxation year if, at any time in the
 * year") is asked by its {@link TaxYear}, the calculator answering for those days, so corporations sharing a year share
 * one request; one about the calendar year (a person's, the household's) by the {@link Year}, the calendar year's
 * request. Two answers are never combined. A corporation's group is those associated with it, and with those, joined
 * with the plan's declared group (a fact of association the plan can't show, such as control in fact); one alone is in
 * none.
 */
public final class Associations {

    /** A freeze's classes in the request: the freezors' frozen shares and the new shares. */
    public static final ShareClassId FROZEN = ShareClassId.of("freeze-frozen");

    public static final ShareClassId NEW_SHARES = ShareClassId.of("freeze-new");
    /** More than a plan's years, each with its value-free request and its value request. */
    private static final int ANSWERS_KEPT = 1_000;

    private final List<Corporation> corporations;
    private final LifeEvents events;
    /** Named in each year's request besides the shareholders and their parents. */
    private final List<PersonId> individuals;
    /** Each year's trusts as the calculator takes them: their beneficiaries and s. 75(2)'s contributors. */
    private final Function<Year, List<AssociationRequest.Trust>> trusts;
    /** Who holds the shares on a day. */
    private final Shareholders shareholders;
    /** The corporations each person manages without a parent's influence (s. 256(1.3)'s exception). */
    private final Function<PersonId, List<CorporationId>> managed;
    /** The prescribed rate on a day, a specified class's dividend cap when its shares were issued (s. 256(1.1)(d)). */
    private final Function<LocalDate, Rate> prescribedRateOn;

    private final EstateWills wills;
    /** Each of the plan's trusts' trustees as it names them (s. 104(1)), those acting its trustees in a period. */
    private final Map<TrustId, List<PersonId>> trustees;
    /** Each of the plan's trusts' new trustees, appointed in place of the last of its trustees to die. */
    private final Map<TrustId, List<PersonId>> newTrustees;

    /**
     * The calculator's answers by the whole request, so a year's value-free request and its value request, where they
     * are the same, cost one calculation.
     */
    private final RequestCache<AssociationRequest, AssociationResponse> answerCache;
    /**
     * Each year's request with values that don't vary within a run, and what reads no value from it: the holdings, the
     * periods and who is related (s. 251), for those that ask before the year (Affiliations, ParentCorporation,
     * CorporateHolders). Shared by the runs of a prepared plan, which a search may run at once.
     */
    private final Map<TaxYear, Held> heldCache;

    /** The association calculator's year with the relationships as on a day of it. */
    private final Map<LocalDate, AssociationResponse> onDayCache;

    /** The association calculator's year during a death day, before deaths at its end. */
    private final Map<LocalDate, AssociationResponse> duringDayCache;

    /** The plan's first year, whose values are the opening's; none: every year's are (valuedBy not given). */
    private final @Nullable Year firstYear;
    /** What the corporations are worth at a year's end, once the run has closed it. */
    private final @Nullable Function<Year, Worth> endOf;

    /**
     * The plan's first year, whose January 1 is its opening (openingWorth: a freeze in effect then values what holds
     * the frozen corporation); none: no freeze is (a plan's own holdings, as entered).
     */
    private final @Nullable Year opening;

    /** What each corporation is worth at the plan's opening (openingWorth). */
    private final Map<CorporationId, Money> openingWorthCache = new ConcurrentHashMap<>();

    private final Map<TaxYear, Grouped> groupedCache = new ConcurrentHashMap<>();
    /** The value-free year with each period's holders those before its day's deaths (shareholdingsReceivingOn). */
    private final Map<TaxYear, Held> receivingCache = new ConcurrentHashMap<>();
    /** Next year's groups as this year's values give them (nextYearGroupOf), by next year. */
    private final Map<TaxYear, Grouped> nextYearCache = new ConcurrentHashMap<>();

    private Associations(
            AssociationCalculator calculator,
            List<Corporation> corporations,
            LifeEvents events,
            List<PersonId> individuals,
            Function<Year, List<AssociationRequest.Trust>> trusts,
            Shareholders shareholders,
            Function<PersonId, List<CorporationId>> managed,
            Function<LocalDate, Rate> prescribedRateOn,
            EstateWills wills,
            Map<TrustId, List<PersonId>> trustees,
            Map<TrustId, List<PersonId>> newTrustees,
            @Nullable Year opening) {
        this.corporations = List.copyOf(corporations);
        this.events = events;
        this.individuals = List.copyOf(individuals);
        this.trusts = trusts;
        this.shareholders = shareholders;
        this.managed = managed;
        this.prescribedRateOn = prescribedRateOn;
        this.wills = wills;
        this.trustees = Map.copyOf(trustees);
        this.newTrustees = Map.copyOf(newTrustees);
        this.answerCache = new RequestCache<>(calculator::calculate, ANSWERS_KEPT);
        this.heldCache = new ConcurrentHashMap<>();
        this.onDayCache = new ConcurrentHashMap<>();
        this.duringDayCache = new ConcurrentHashMap<>();
        this.opening = opening;
        this.firstYear = null;
        this.endOf = null;
    }

    /** A run's: the prepared plan's value-free years and answers, with its own value results. */
    private Associations(Associations prepared, Year firstYear, Function<Year, Worth> endOf) {
        this.corporations = prepared.corporations;
        this.events = prepared.events;
        this.individuals = prepared.individuals;
        this.trusts = prepared.trusts;
        this.shareholders = prepared.shareholders;
        this.managed = prepared.managed;
        this.prescribedRateOn = prepared.prescribedRateOn;
        this.wills = prepared.wills;
        this.trustees = prepared.trustees;
        this.newTrustees = prepared.newTrustees;
        this.answerCache = prepared.answerCache;
        this.heldCache = prepared.heldCache;
        this.onDayCache = prepared.onDayCache;
        this.duringDayCache = prepared.duringDayCache;
        this.opening = prepared.opening;
        this.firstYear = firstYear;
        this.endOf = endOf;
    }

    /**
     * For a run: the value results (groups, the response, s. 186(4)'s connection) each year from each class's value at
     * the year before's end ({@code endOf}, which the run gives once it has closed that year), the first year's from
     * the opening (s. 256(1.2)(c), (d): the value at the time; the plan knows it only at a year's end).
     */
    public Associations valuedBy(Year firstYear, Function<Year, Worth> endOf) {
        return new Associations(this, firstYear, endOf);
    }

    /**
     * What the corporations are worth at a year's end: each one's wind-up payout (its fixed-value classes' redemption
     * values first, the rest shared by the other shares alike), and each freeze's frozen shares' value then.
     */
    @Builder(toBuilder = true)
    public record Worth(Map<CorporationId, Money> paidOut, Map<CorporationId, Money> frozen) {
        public Worth {
            paidOut = Map.copyOf(paidOut);
            frozen = Map.copyOf(frozen);
        }
    }

    /** For a plan with no specified class's terms, which never reads a rate. */
    private static Rate noPrescribedRate(LocalDate day) {
        throw new IllegalStateException("No prescribed rates given for " + day);
    }

    public static Associations of(AssociationCalculator calculator, List<Corporation> corporations, LifeEvents events) {
        return new Associations(
                calculator,
                corporations,
                events,
                List.of(),
                _ -> List.of(),
                Shareholders.AS_ENTERED,
                _ -> List.of(),
                Associations::noPrescribedRate,
                EstateWills.NONE,
                Map.of(),
                Map.of(),
                null);
    }

    /** With these individuals named too, for who is related to them (s. 251(2)(a)). */
    public static Associations of(
            AssociationCalculator calculator,
            List<Corporation> corporations,
            LifeEvents events,
            List<PersonId> individuals) {
        return new Associations(
                calculator,
                corporations,
                events,
                individuals,
                _ -> List.of(),
                Shareholders.AS_ENTERED,
                _ -> List.of(),
                Associations::noPrescribedRate,
                EstateWills.NONE,
                Map.of(),
                Map.of(),
                null);
    }

    /**
     * Inputs to {@link #of(Inputs)}: the corporations, events, individuals, trusts, shareholders, independently
     * managed corporations, prescribed rates, estate wills, trustees and opening year.
     */
    @Builder(toBuilder = true)
    public record Inputs(
            AssociationCalculator calculator,
            List<Corporation> corporations,
            LifeEvents events,
            List<PersonId> individuals,
            Function<Year, List<AssociationRequest.Trust>> trusts,
            Shareholders shareholders,
            Function<PersonId, List<CorporationId>> managed,
            Function<LocalDate, Rate> prescribedRateOn,
            EstateWills wills,
            Map<TrustId, List<PersonId>> trustees,
            Map<TrustId, List<PersonId>> newTrustees,
            @Nullable Year opening) {

        public static InputsBuilder builder() {
            return new InputsBuilder()
                    .individuals(List.of())
                    .trusts(_ -> List.of())
                    .shareholders(Shareholders.AS_ENTERED)
                    .managed(_ -> List.of())
                    .prescribedRateOn(Associations::noPrescribedRate)
                    .wills(EstateWills.NONE)
                    .trustees(Map.of())
                    .newTrustees(Map.of());
        }

        public Inputs {
            requireNonNull(calculator);
            corporations = List.copyOf(corporations);
            requireNonNull(events);
            individuals = List.copyOf(individuals);
            requireNonNull(trusts);
            requireNonNull(shareholders);
            requireNonNull(managed);
            requireNonNull(prescribedRateOn);
            requireNonNull(wills);
            trustees = Maps.copyOf(trustees);
            newTrustees = Maps.copyOf(newTrustees);
        }
    }

    /**
     * With the plan's trusts, shareholders, independently managed corporations, prescribed rates, estate wills,
     * trustees and opening year.
     */
    public static Associations of(Inputs request) {
        return new Associations(
                request.calculator(),
                request.corporations(),
                request.events(),
                request.individuals(),
                request.trusts(),
                request.shareholders(),
                request.managed(),
                request.prescribedRateOn(),
                request.wills(),
                request.trustees(),
                request.newTrustees(),
                request.opening());
    }

    /**
     * The payer's classes and holdings as the year's request has them on January 1; empty for one closed before the
     * year.
     */
    public Optional<Shareholdings> shareholdings(CorporationId payer, Year year) {
        return shareholdingsOn(payer, year.atDay(1));
    }

    /** The days the year's request's periods start, in order: January 1 and each day the holders change from. */
    public List<LocalDate> periodStarts(Year year) {
        return held(TaxYear.calendar(year)).starts();
    }

    /** The payer's classes and holdings as the year's request has them on the day. */
    public Optional<Shareholdings> shareholdingsOn(CorporationId payer, LocalDate day) {
        return held(calendar(day)).on(payer, day);
    }

    /**
     * The individuals related to the corporation on the day (ITA s. 251(2)(b): one who controls it, a member of a related
     * group that does, and anyone related to either), from the day's holdings and relationships as at its end.
     */
    public List<PersonId> relatedIndividualsOn(CorporationId corporation, LocalDate day) {
        return Optional.ofNullable(onDay(day))
                .map(on -> on.corporations().get(corporation))
                .map(AssociationResponse.RelatedAndAssociated::relatedIndividuals)
                .orElse(List.of());
    }

    /**
     * The trust's trustees acting on the day as the year's request has them (ITA s. 104(1)): none for a trust that names
     * none, or after the last named has died with none appointed in their place.
     */
    public List<PartyId> trusteesOn(TrustId trust, LocalDate day) {
        return held(calendar(day)).trusteesOn(trust, day);
    }

    /**
     * The payer's classes and holdings on the day, its classes valued from what the corporations are worth (the year
     * before's end), for TOSI's value tests ("excluded shares" (b), "related business" (c): the value at the time);
     * empty for one closed before the year.
     */
    public Optional<Shareholdings> shareholdingsOn(CorporationId payer, LocalDate day, Worth worth) {
        var year = calendar(day);
        var existing = existing(year);
        return existing.isEmpty()
                ? Optional.empty()
                : Held.of(request(year, existing, worth)).on(payer, day);
    }

    /**
     * The payer's classes and holdings as a dividend received on the day finds them, immediately before it ("excluded
     * shares" (b)): a death in the plan is at its day's end (Timeline), after the day's rollouts and dividends, so on a
     * holder's death's day the holders after the day's rollouts with the deceased still holding.
     */
    public Optional<Shareholdings> shareholdingsReceivingOn(CorporationId payer, LocalDate day) {
        return diesOn(day)
                ? receivingCache
                        .computeIfAbsent(calendar(day), y -> Held.of(beforeDeaths(y.endsIn(), null)))
                        .on(payer, day)
                : shareholdingsOn(payer, day);
    }

    /** As {@link #shareholdingsReceivingOn(CorporationId, LocalDate)}, its classes valued from what they're worth. */
    public Optional<Shareholdings> shareholdingsReceivingOn(CorporationId payer, LocalDate day, Worth worth) {
        return diesOn(day)
                ? Held.of(beforeDeaths(Year.from(day), worth)).on(payer, day)
                : shareholdingsOn(payer, day, worth);
    }

    /**
     * The payer's classes and holdings during {@code day}, before any death at its end: even where a holder inherited
     * in an earlier year dies on {@code day}, they still hold on {@code day}.
     */
    public Optional<Shareholdings> duringDayShareholdings(CorporationId payer, LocalDate day) {
        return events.anyDeathOn(day)
                ? receivingCache
                        .computeIfAbsent(calendar(day), y -> Held.of(beforeDeaths(y.endsIn(), null)))
                        .on(payer, day)
                : shareholdingsOn(payer, day);
    }

    /** A holder dies on the day (not January 1: a death in the plan is on December 31). */
    private boolean diesOn(LocalDate day) {
        return !day.equals(Year.from(day).atDay(1))
                && existing(calendar(day)).stream()
                        .flatMap(c -> holderPersons(c).stream())
                        .anyMatch(p -> events.findDeath(p).filter(day::equals).isPresent());
    }

    /** The year's request with each period's holders those before its day's deaths (beforeDeaths). */
    private AssociationRequest beforeDeaths(Year year, @Nullable Worth worth) {
        var days = TaxYear.calendar(year);
        return request(RequestSpec.builder()
                .year(days)
                .existing(existing(days))
                .related((a, b) -> events.isRelated(a, b, year))
                .spouses(singleSpouse(person -> events.findSpouse(person, year)))
                .worth(worth)
                .beforeDeaths(true)
                .build());
    }

    /** The association calculator's calendar year; empty when no corporation is left in it. */
    public Optional<AssociationResponse> in(Year year) {
        return in(TaxYear.calendar(year));
    }

    /** The association calculator's answer for the taxation year's days; empty when no corporation is left in it. */
    public Optional<AssociationResponse> in(TaxYear year) {
        return grouped(year).findResponse();
    }

    /**
     * Its group's name in the calendar year: a member's declared one, else its members'; empty when associated with
     * none.
     */
    public Optional<String> groupOf(CorporationId id, Year year) {
        return groupOf(id, TaxYear.calendar(year));
    }

    /**
     * Its group's name in its taxation year {@code year} (s. 256(1): associated "in a taxation year if, at any time in
     * the year"), the calculator's answer for its days: a member's declared one, else its members'; empty when
     * associated with none.
     */
    public Optional<String> groupOf(CorporationId id, TaxYear year) {
        return Optional.ofNullable(grouped(year).names().get(id));
    }

    /**
     * Its group in its taxation year after {@code year} as {@code year}'s return is worked out (s. 125(5.1)'s next
     * year's business limit, a figure of the year's row): next year's holdings with the values known now, the last
     * December 31 before {@code year} (a convention, docs/model/association.md: next year's values are known only once
     * this year has closed).
     */
    public Optional<String> nextYearGroupOf(CorporationId id, TaxYear year) {
        return Optional.ofNullable(nextYearGrouped(year, corporation(id).taxYearAfter(year))
                .names()
                .get(id));
    }

    /** The others in its group in its taxation year {@code year}. */
    public List<CorporationId> associatesOf(CorporationId id, TaxYear year) {
        return associates(id, grouped(year));
    }

    /**
     * The others in its group in its taxation year after {@code year} as {@code year} is worked out (Income Tax
     * Regulations s. 108(1.2)'s association "in a taxation year of the employer ending in the second calendar year
     * following the particular year"): as nextYearGroupOf, the same convention (docs/model/association.md).
     */
    public List<CorporationId> nextYearAssociatesOf(CorporationId id, TaxYear year) {
        return associates(id, nextYearGrouped(year, corporation(id).taxYearAfter(year)));
    }

    /** The plan's corporation by its id. */
    private Corporation corporation(CorporationId id) {
        return corporations.stream()
                .filter(c -> c.getId().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No corporation " + id));
    }

    private static List<CorporationId> associates(CorporationId id, Grouped grouped) {
        var name = grouped.names().get(id);
        if (name == null) {
            return List.of();
        }
        var associates = new ArrayList<CorporationId>();
        grouped.names().forEach((other, group) -> {
            if (!other.equals(id) && group.equals(name)) {
                associates.add(other);
            }
        });
        return associates;
    }

    /**
     * The others associated with it at the end of its taxation year {@code year} (the calculator's associatedAtYearEnd:
     * s. 256(1) on its last day, the year's last holdings), and its declared group's, closed over both (s. 256(2): two
     * associated with the same corporation are associated with each other).
     */
    public List<CorporationId> associatesAtEndOf(CorporationId id, TaxYear year) {
        var response = in(year).orElse(null);
        if (response == null || !response.corporations().containsKey(id)) {
            return List.of();
        }
        var links = new HashMap<CorporationId, Set<CorporationId>>();
        response.corporations()
                .forEach((c, answer) ->
                        links.computeIfAbsent(c, _ -> new LinkedHashSet<>()).addAll(answer.associatedAtYearEnd()));
        linkDeclared(existing(year), links);
        var associates = component(id, links);
        associates.remove(id);
        return List.copyOf(associates);
    }

    /** Links each corporation to the others of its declared group. */
    private static void linkDeclared(List<Corporation> existing, Map<CorporationId, Set<CorporationId>> links) {
        var declared = new LinkedHashMap<String, List<CorporationId>>();
        existing.stream()
                .filter(c -> c.getAssociatedGroup() != null)
                .forEach(c -> declared.computeIfAbsent(c.getAssociatedGroup(), _ -> new ArrayList<>())
                        .add(c.getId()));
        declared.values()
                .forEach(members -> members.forEach(a ->
                        links.computeIfAbsent(a, _ -> new LinkedHashSet<>()).addAll(members)));
    }

    /**
     * Not dealing at arm's length with the corporation in the year, as the Act deems it ({@link
     * #notAtArmsLengthPersons}): related to it at a time in the year, or a trust deemed by s. 251(1)(b).
     */
    public boolean notAtArmsLength(PartyId party, CorporationId corporation, Year year) {
        return notAtArmsLengthPersons(corporation, TaxYear.calendar(year)).contains(party);
    }

    /**
     * Not dealing at arm's length with the corporation on the day, as the Act deems it ({@link
     * #notAtArmsLengthPersons}), the plan's holdings and relationships as at its end.
     */
    public boolean notAtArmsLengthOn(PartyId party, CorporationId corporation, LocalDate day) {
        return notAtArmsLengthPersonsOn(corporation, day).contains(party);
    }

    /**
     * Those not dealing at arm's length with the corporation on the day, as the Act deems it ({@link
     * #notAtArmsLengthPersons}), the plan's holdings and relationships as at its end.
     */
    public List<PartyId> notAtArmsLengthPersonsOn(CorporationId corporation, LocalDate day) {
        var on = onDay(day);
        return on == null ? List.of() : notAtArmsLengthPersons(corporation, on);
    }

    /**
     * Of {@code among}, those not dealing at arm's length with the person on the day (s. 251(1), docs/model/
     * conventions.md, Arm's length): an individual related to them ((a), {@link LifeEvents#isRelatedOn}); a corporation
     * whose persons not at arm's length ({@link #notAtArmsLengthPersonsOn}) have them; a trust of the year's they, or any
     * person not at arm's length with them, is a beneficiary of ((b): an individual related to them, a corporation or
     * another trust not at arm's length with them as here).
     */
    public List<PartyId> notAtArmsLengthWithPersonOn(PersonId person, LocalDate day, Collection<PartyId> among) {
        var trustsOfYear = trusts.apply(Year.from(day));
        var circle = new ArrayList<PartyId>();
        for (var party : among) {
            if (notAtArmsLengthWithPerson(person, day, party, trustsOfYear, new HashSet<>())) {
                circle.add(party);
            }
        }
        return circle;
    }

    /**
     * Whether {@code party} doesn't deal at arm's length with the person on the day (s. 251(1)): related to them ((a)),
     * a corporation they're among the persons not at arm's length with, or a trust they or any such party are a
     * beneficiary of ((b)), {@code seen} the trusts already asked (a trust its own beneficiary's beneficiary is none).
     */
    private boolean notAtArmsLengthWithPerson(
            PersonId person,
            LocalDate day,
            PartyId party,
            List<AssociationRequest.Trust> trustsOfYear,
            Set<TrustId> seen) {
        var other = party.findPerson();
        if (other.isPresent()) {
            return events.isRelatedOn(person, other.get(), day);
        }
        var corporation = party.findCorporation();
        if (corporation.isPresent()) {
            return notAtArmsLengthPersonsOn(corporation.get(), day).stream()
                    .anyMatch(p -> p.value().equals(person.value()));
        }
        var trust = party.findTrust();
        return trust.isPresent()
                && seen.add(trust.get())
                && trustsOfYear.stream()
                        .filter(t -> t.getId().equals(trust.get()))
                        .flatMap(t -> t.getBeneficiaries().stream())
                        .anyMatch(b -> b.getId().value().equals(person.value())
                                || notAtArmsLengthWithPerson(person, day, b.getId(), trustsOfYear, seen));
    }

    /**
     * The corporations related to it on the day (s. 251(2)), from the day's holdings and relationships alone, as at its
     * end: s. 248(1) "specified shareholder" asks shares of a corporation "that is related to the corporation" at the
     * time they're owned.
     */
    public List<CorporationId> relatedCorporationsOn(CorporationId corporation, LocalDate day) {
        return Optional.ofNullable(onDay(day))
                .map(on -> on.corporations().get(corporation))
                .map(AssociationResponse.RelatedAndAssociated::relatedCorporations)
                .orElse(List.of());
    }

    /** The will's gift-over beneficiaries for {@code deceased}, or empty if none. */
    public List<AssociationRequest.Trust.Beneficiary> giftOverBeneficiaries(PersonId deceased) {
        return wills.of(deceased).map(EstateWills.Will::giftOver).orElse(List.of());
    }

    /**
     * The association calculator's answer on {@code day} immediately after {@code corporationId} redeems every share
     * held by {@code deceased}'s estate (s. 84(3), s. 40(3.6)): {@code estateOf(deceased)}'s shareholdings of
     * {@code corporationId} removed and each class's issued shares reduced by them, with {@code estateOf(deceased)}
     * included among the request's trusts and s. 251.1(1)(a) spouses (including married spouses separated but not
     * divorced) so the calculator evaluates s. 251.1(1)(g), (b) and (3) together.
     */
    public Optional<AssociationResponse> afterEstateRedemption(
            PersonId deceased, CorporationId corporationId, LocalDate day) {
        TaxYear taxYear = TaxYear.calendar(Year.from(day));
        var existing = existing(taxYear);
        if (existing.stream().noneMatch(c -> c.getId().equals(corporationId))) {
            return Optional.empty();
        }
        var req = request(RequestSpec.builder()
                .year(taxYear)
                .existing(existing)
                .related((a, b) -> events.isRelatedOn(a, b, day))
                .spouses(person -> events.affiliatedSpousesOn(person, day))
                .onDay(day)
                .redemption(EstateRedemption.builder()
                        .deceased(deceased)
                        .corporationId(corporationId)
                        .build())
                .build());
        return Optional.of(answerCache.answer(req));
    }

    @Builder(toBuilder = true)
    private record EstateRedemption(PersonId deceased, CorporationId corporationId) {
        EstateRedemption {
            requireNonNull(deceased);
            requireNonNull(corporationId);
        }
    }

    /**
     * Affiliation and shareholdings of {@code corporationId} immediately after a freeze share redemption on {@code day}
     * (ITA s. 40(3.6)): before any death at day's end, with the redeemed frozen shares cancelled and total corporate
     * assets reduced by {@code redeemedCashThisYear}.
     */
    @Builder(toBuilder = true)
    public record AfterFreezeRedemption(
            boolean affiliated, @Nullable Shareholdings shareholdings, Money assets) {}

    /** Inputs to {@link #afterFreezeRedemption(FreezeRedemptionInputs)}. */
    @Builder(toBuilder = true)
    public record FreezeRedemptionInputs(
            CorporationId corporationId,
            PersonId shareholder,
            LocalDate day,
            Map<PersonId, BigDecimal> remainingFrozenShares,
            Money remainingFrozenValue,
            Money redeemedCashThisYear,
            @Nullable Money currentNetAssets) {

        public FreezeRedemptionInputs {
            requireNonNull(corporationId);
            requireNonNull(shareholder);
            requireNonNull(day);
            remainingFrozenShares = Maps.copyOf(remainingFrozenShares);
            requireNonNull(remainingFrozenValue);
            requireNonNull(redeemedCashThisYear);
        }
    }

    public AfterFreezeRedemption afterFreezeRedemption(
            CorporationId corporationId,
            PersonId shareholder,
            LocalDate day,
            Map<PersonId, BigDecimal> remainingFrozenShares,
            Money remainingFrozenValue,
            Money redeemedCashThisYear) {
        return afterFreezeRedemption(FreezeRedemptionInputs.builder()
                .corporationId(corporationId)
                .shareholder(shareholder)
                .day(day)
                .remainingFrozenShares(remainingFrozenShares)
                .remainingFrozenValue(remainingFrozenValue)
                .redeemedCashThisYear(redeemedCashThisYear)
                .build());
    }

    public AfterFreezeRedemption afterFreezeRedemption(FreezeRedemptionInputs inputs) {
        var corporationId = inputs.corporationId();
        var shareholder = inputs.shareholder();
        var day = inputs.day();
        var remainingFrozenShares = inputs.remainingFrozenShares();
        var remainingFrozenValue = inputs.remainingFrozenValue();
        var redeemedCashThisYear = inputs.redeemedCashThisYear();
        var currentNetAssets = inputs.currentNetAssets();
        Year year = Year.from(day);
        var existing = existing(TaxYear.calendar(year));
        if (existing.isEmpty()) {
            return AfterFreezeRedemption.builder()
                    .affiliated(false)
                    .assets(Money.ZERO)
                    .build();
        }
        Worth worth =
                endOf != null && firstYear != null && year.isAfter(firstYear) ? endOf.apply(year.minusYears(1)) : null;
        var corp = existing.stream()
                .filter(c -> c.getId().equals(corporationId))
                .findFirst()
                .orElse(null);
        Money assets;
        if (corp == null) {
            assets = Money.ZERO;
        } else if (currentNetAssets != null) {
            assets = currentNetAssets
                    .plus(subsidiariesWorth(corp, worth, Set.of(corporationId), day))
                    .atLeastZero();
        } else {
            assets = assets(corp, worth).minus(redeemedCashThisYear).atLeastZero();
        }
        var override = FrozenOverride.builder()
                .corporationId(corporationId)
                .remainingShares(remainingFrozenShares)
                .remainingValue(remainingFrozenValue)
                .redeemedCashThisYear(redeemedCashThisYear)
                .currentAssets(currentNetAssets == null ? null : assets)
                .build();
        var req = request(RequestSpec.builder()
                .year(TaxYear.calendar(year))
                .existing(existing)
                .related((a, b) -> events.isRelatedOn(a, b, day))
                .spouses(singleSpouse(person -> events.findSpouseOn(person, day)))
                .worth(worth)
                .beforeDeaths(true)
                .onDay(day)
                .override(override)
                .build());
        var response = answerCache.answer(req);
        var rel = response.corporations().get(corporationId);
        boolean affiliated = false;
        if (rel != null) {
            affiliated = rel.affiliatedPersons().contains(shareholder)
                    || rel.controlledBy().stream()
                            .flatMap(List::stream)
                            .flatMap(m -> m.findPerson().stream())
                            .anyMatch(c -> events.affiliatedSpousesOn(c, day).contains(shareholder));
        }
        var shareholdings = req.getPeriods().stream()
                .findFirst()
                .flatMap(p -> p.getCorporations().stream()
                        .filter(h -> h.getCorporationId().equals(corporationId))
                        .findFirst())
                .orElse(null);
        return AfterFreezeRedemption.builder()
                .affiliated(affiliated)
                .shareholdings(shareholdings)
                .assets(assets)
                .build();
    }

    @Builder(toBuilder = true)
    private record FrozenOverride(
            CorporationId corporationId,
            Map<PersonId, BigDecimal> remainingShares,
            Money remainingValue,
            Money redeemedCashThisYear,
            @Nullable Money currentAssets) {
        FrozenOverride {
            remainingShares = Maps.copyOf(remainingShares);
        }
    }

    /**
     * The association calculator's answer during {@code day}, before any death at its end (a death in the plan is at its
     * day's end, Timeline); empty when no corporation is left in its year.
     */
    public Optional<AssociationResponse> duringDay(LocalDate day) {
        if (!events.anyDeathOn(day)) {
            return Optional.ofNullable(onDay(day));
        }
        Year year = Year.from(day);
        var existing = existing(TaxYear.calendar(year));
        return existing.isEmpty()
                ? Optional.empty()
                : Optional.of(duringDayCache.computeIfAbsent(
                        day,
                        _ -> answerCache.answer(request(RequestSpec.builder()
                                .year(TaxYear.calendar(year))
                                .existing(existing)
                                .related((a, b) -> events.isRelatedOn(a, b, day))
                                .spouses(singleSpouse(person -> events.findSpouseOn(person, day)))
                                .beforeDeaths(true)
                                .onDay(day)
                                .build()))));
    }

    /**
     * The association calculator's answer to the day's request: one period of the day's holdings and relationships
     * (value free), both at its end: a holder's death that day has passed their shares and ended their marriage (a
     * death is at its day's end); none when no corporation is left in its year. Days holding and related alike ask the
     * same request, one answer (answerCache).
     */
    private @Nullable AssociationResponse onDay(LocalDate day) {
        Year year = Year.from(day);
        var existing = existing(TaxYear.calendar(year));
        return existing.isEmpty()
                ? null
                : onDayCache.computeIfAbsent(
                        day,
                        _ -> answerCache.answer(request(RequestSpec.builder()
                                .year(TaxYear.calendar(year))
                                .existing(existing)
                                .related((a, b) -> events.isRelatedAtEndOf(a, b, day))
                                .spouses(singleSpouse(person -> events.findSpouseAtEndOf(person, day)))
                                .onDay(day)
                                .build())));
    }

    /**
     * The corporations related to it at a time in the year (s. 251(2)), from the value-free request: s. 251's control
     * is by votes, so this may be asked before the year (the basis), as the value results may not.
     */
    public List<CorporationId> relatedCorporations(CorporationId corporation, Year year) {
        return held(TaxYear.calendar(year))
                .findRequest()
                .map(answerCache::answer)
                .map(r -> r.corporations().get(corporation))
                .map(AssociationResponse.RelatedAndAssociated::relatedCorporations)
                .orElse(List.of());
    }

    /**
     * The payer's classes and holdings as the year's value results have them on January 1 (s. 186(4)(b): its voting
     * shares and their value), empty for a payer closed before the year.
     */
    public Optional<Shareholdings> valuedShareholdings(CorporationId payer, Year year) {
        return valuedShareholdingsOn(payer, year.atDay(1));
    }

    /**
     * The payer's classes and holdings as the day's year's value results have them on the day (s. 186(4): connected
     * "at that time"), empty for a payer closed before the year.
     */
    public Optional<Shareholdings> valuedShareholdingsOn(CorporationId payer, LocalDate day) {
        return grouped(calendar(day)).on(payer, day);
    }

    /**
     * The persons the corporation doesn't deal with at arm's length in its taxation year {@code year} (s. 251(1)), as
     * the association calculator gives them for the value-free request. The trusts are the request's, those holding
     * shares: one holding none has no votes to count (s. 186(2)). A plan's trusts and estates name individuals and the
     * plan's corporations as beneficiaries, never another trust, so a projection reaches no chain of trusts; a chain is
     * a request's.
     */
    public List<PartyId> notAtArmsLengthPersons(CorporationId corporation, TaxYear year) {
        return held(year)
                .findRequest()
                .map(request -> notAtArmsLengthPersons(corporation, answerCache.answer(request)))
                .orElse(List.of());
    }

    private static List<PartyId> notAtArmsLengthPersons(CorporationId corporation, AssociationResponse response) {
        return Optional.ofNullable(response.corporations().get(corporation))
                .map(AssociationResponse.RelatedAndAssociated::notAtArmsLengthPersons)
                .orElse(List.of());
    }

    /** The calendar year holding the day. */
    private static TaxYear calendar(LocalDate day) {
        return TaxYear.calendar(Year.from(day));
    }

    private Grouped grouped(TaxYear year) {
        return groupedCache.computeIfAbsent(year, y -> group(y, worthKnownIn(y, existing(y))));
    }

    /** Next year's groups with the values known as this year starts (nextYearGroupOf), never next year's own. */
    private Grouped nextYearGrouped(TaxYear year, TaxYear next) {
        return nextYearCache.computeIfAbsent(next, n -> group(n, worthKnownIn(year, existing(n))));
    }

    private List<Corporation> existing(TaxYear year) {
        return corporations.stream().filter(c -> exists(c, year)).toList();
    }

    /**
     * The values known as the year starts, where they matter: the last December 31 before its first day (the
     * household's year end, one day for corporations of every year end: docs/model/association.md); none (the
     * value-free request's) where that is before the plan's first year (the opening's, all the plan knows of them),
     * without a run's values, with one corporation alone (associated with none, connected to none), or where no class
     * is worth more or less than another share at a time in the year (every share alike, each holder's part of the
     * value its part of the shares).
     */
    private @Nullable Worth worthKnownIn(TaxYear year, List<Corporation> existing) {
        var starts = Year.from(year.start());
        if (endOf == null
                || !starts.isAfter(firstYear)
                || existing.size() < 2
                || existing.stream().noneMatch(c -> valued(c, Year.from(year.end())))) {
            return null;
        }
        return endOf.apply(starts.minusYears(1));
    }

    /** A class worth more or less than another share in the year: a fixed-value class, or a freeze's frozen shares. */
    public static boolean valued(Corporation c, Year year) {
        return c.getShareClasses().stream().anyMatch(k -> k.findFixedValue().isPresent())
                || c.findFreeze().filter(f -> !f.getYear().isAfter(year)).isPresent();
    }

    private Held held(TaxYear year) {
        return heldCache.computeIfAbsent(year, this::hold);
    }

    private Held hold(TaxYear year) {
        var existing = existing(year);
        return existing.isEmpty() ? Held.NONE : Held.of(request(year, existing, null));
    }

    private Grouped group(TaxYear year, @Nullable Worth worth) {
        var held = held(year);
        if (held.findRequest().isEmpty()) {
            return Grouped.builder().held(Held.NONE).names(Map.of()).build();
        }
        var existing = existing(year);
        var request = worth == null ? held.findRequest().orElseThrow() : request(year, existing, worth);
        var response = answerCache.answer(request);
        var links = new HashMap<CorporationId, Set<CorporationId>>();
        existing.forEach(c -> links.put(c.getId(), new LinkedHashSet<>()));
        for (var group : response.associatedGroups()) {
            for (var a : group.corporationIds()) {
                getRequired(links, a).addAll(group.corporationIds());
            }
        }
        linkDeclared(existing, links);
        var names = new LinkedHashMap<CorporationId, String>();
        for (var c : existing) {
            if (names.containsKey(c.getId())) {
                continue;
            }
            var members = component(c.getId(), links);
            if (members.size() < 2) {
                continue;
            }
            String name = existing.stream()
                    .filter(m -> members.contains(m.getId()) && m.getAssociatedGroup() != null)
                    .map(Corporation::getAssociatedGroup)
                    .findFirst()
                    .orElseGet(() -> String.join(
                            "+",
                            existing.stream()
                                    .filter(m -> members.contains(m.getId()))
                                    .map(m -> m.getId().value())
                                    .toList()));
            members.forEach(m -> names.put(m, name));
        }
        return Grouped.builder()
                .response(response)
                .held(Held.of(request))
                .names(names)
                .build();
    }

    private static Set<CorporationId> component(CorporationId start, Map<CorporationId, Set<CorporationId>> links) {
        var reached = new LinkedHashSet<CorporationId>();
        var pending = new ArrayList<>(List.of(start));
        while (!pending.isEmpty()) {
            var id = pending.removeLast();
            if (reached.add(id)) {
                pending.addAll(links.getOrDefault(id, Set.of()));
            }
        }
        return reached;
    }

    /**
     * Not closed before the year's first day, nor wound up by an earlier death's estate by it (s. 125(5.1)(a)(iii),
     * (b): one closed has no taxation year in it).
     */
    private boolean exists(Corporation c, TaxYear year) {
        return events.findClosing(c.getId())
                        .filter(closes -> closes.isBefore(year.start()))
                        .isEmpty()
                && !events.dissolvedOn(c.getId(), year.start());
    }

    /**
     * A period from the year's first day and from each day in it its holders change (Shareholders), the classes' values
     * from what the corporations are worth (none: the opening). Who is related and each one's spouse: the calendar
     * year's (LifeEvents' year: status at its end, one who dies in it alive); another taxation year's as on its last
     * day, or on the first death in it where that is earlier (relatedOn), the same reading on that day (a convention:
     * the plan's relationships change only on their days).
     */
    AssociationRequest request(TaxYear year, List<Corporation> existing, @Nullable Worth worth) {
        if (year.isACalendarYear()) {
            var calendar = Year.from(year.end());
            return request(RequestSpec.builder()
                    .year(year)
                    .existing(existing)
                    .related((a, b) -> events.isRelated(a, b, calendar))
                    .spouses(singleSpouse(person -> events.findSpouse(person, calendar)))
                    .worth(worth)
                    .build());
        }
        LocalDate day = relatedOn(year);
        return request(RequestSpec.builder()
                .year(year)
                .existing(existing)
                .related((a, b) -> events.isRelatedOn(a, b, day))
                .spouses(singleSpouse(person -> events.findSpouseOn(person, day)))
                .worth(worth)
                .build());
    }

    /**
     * The day another taxation year's request relates its people as on: its last day, or the first death in it where
     * that is earlier, read on that day with the one who dies alive (LifeEvents.findSpouseOn: dead only after the day).
     * Association is "at any time in the year" (s. 256(1)), so a spouse who dies in the year is still one, as in the
     * calendar year's request, where one who dies in it is alive in it (LifeEvents.findSpouse): the year's last day
     * alone would drop them. For the calendar year this day is December 31 (the plan's deaths are on December 31),
     * where the day's reading is the year's (a union begun, a separation, a divorce by it; each alive on it), so the
     * two requests relate alike. As there, a separation in the year before that day reads the two apart for the whole
     * year; nothing after it is read, and nothing needs to be: the plan's unions are between its two taxpayers, and
     * after a death none begins or ends.
     */
    private LocalDate relatedOn(TaxYear year) {
        return events.findFirstDeathBetween(year.start(), year.end()).orElse(year.end());
    }

    private static Function<PersonId, Set<PersonId>> singleSpouse(Function<PersonId, Optional<PersonId>> spouse) {
        return person -> spouse.apply(person).map(Set::of).orElse(Set.of());
    }

    @Builder(toBuilder = true)
    private record RequestSpec(
            TaxYear year,

            @SharedMutable("transient internal request spec read once by request")
            List<Corporation> existing,

            BiPredicate<PersonId, PersonId> related,
            Function<PersonId, Set<PersonId>> spouses,
            @Nullable Worth worth,
            boolean beforeDeaths,
            @Nullable LocalDate onDay,
            @Nullable FrozenOverride override,
            @Nullable EstateRedemption redemption) {
        RequestSpec {
            requireNonNull(year);
            requireNonNull(existing);
            requireNonNull(related);
            requireNonNull(spouses);
        }
    }

    /**
     * Who is related and each one's spouse as given: the year's, or as on a day of it (onDay); each period's
     * holders those at the end of its day, or before its deaths (beforeDeaths: a death at its day's end, after the
     * day's rollouts and dividends, no period of its own); with {@code onDay}, one period from the year's first day
     * holding as at that day's end. The calendar year's request gives its year alone, another taxation year's its first
     * and last days too (T2 lines 060, 061), a trust's beneficiaries those of the calendar year it ends in.
     */
    private AssociationRequest request(RequestSpec spec) {
        var year = spec.year();
        var existing = spec.existing();
        var related = spec.related();
        var spouses = spec.spouses();
        var worth = spec.worth();
        boolean beforeDeaths = spec.beforeDeaths();
        var onDay = spec.onDay();
        var override = spec.override();
        var redemption = spec.redemption();
        var ids = new HashSet<CorporationId>();
        existing.forEach(c -> ids.add(c.getId()));
        var individuals = new LinkedHashSet<>(this.individuals);
        var starts = new TreeSet<LocalDate>();
        if (onDay != null) {
            starts.add(onDay);
        } else {
            starts.add(year.start());
            existing.forEach(
                    c -> shareholders.changes(c).stream().filter(year::contains).forEach(starts::add));
        }
        if (!beforeDeaths && onDay == null) {
            existing.forEach(c -> holderPersons(c).stream()
                    .flatMap(p -> events.findDeath(p).stream())
                    .filter(year::contains)
                    .forEach(starts::add));
        }
        var deadBy = deadBy(starts, beforeDeaths);
        var held = held(starts, existing, worth, override);
        var holding = new ArrayList<>(holdingTrusts(year, held));
        // Each trust's trustees as named (s. 104(1)), each period's those acting after its day (actingAfter).
        var namedOf = new LinkedHashMap<TrustId, Trusteeship>();
        holding.forEach(t -> namedOf.put(t.getId(), trusteeship(t.getId())));
        for (var deceased : estates(held, deadBy)) {
            var estate = estate(deceased, year);
            holding.add(estate);
            namedOf.put(estate.getId(), estateTrusteeship(deceased));
        }
        if (redemption != null) {
            var estateId = estateOf(redemption.deceased());
            if (holding.stream().noneMatch(t -> t.getId().equals(estateId))) {
                var estate = estate(redemption.deceased(), year);
                holding.add(estate);
                namedOf.put(estate.getId(), estateTrusteeship(redemption.deceased()));
            }
        }
        var trusteesOf = new LinkedHashMap<TrustId, List<PersonId>>();
        namedOf.forEach((trust, named) -> trusteesOf.put(trust, actingIn(year, named)));
        if (!beforeDeaths && onDay == null) {
            // A trustee's death starts a period, as a holder's does: from it the trust is read without them. Its
            // holdings are those of the period before (they change only on the days already among the starts).
            var trusteeDeaths = trusteesOf.values().stream()
                    .flatMap(List::stream)
                    .flatMap(t -> events.findDeath(t).stream())
                    .filter(day -> year.contains(day) && !starts.contains(day))
                    .toList();
            if (!trusteeDeaths.isEmpty()) {
                starts.addAll(trusteeDeaths);
                deadBy = deadBy(starts, beforeDeaths);
                held = held(starts, existing, worth, null);
            }
        }
        var holders = new ArrayList<PersonId>();
        for (var on : held) {
            for (var c : on) {
                for (var holder : c.getShareholders()) {
                    holder.getHolderId().findPerson().ifPresent(holders::add);
                }
            }
        }
        var creators = new LinkedHashSet<PersonId>();
        holding.forEach(trust -> {
            trust.getBeneficiaries().forEach(b -> b.getId().findPerson().ifPresent(holders::add));
            holders.addAll(trust.getContributorIds());
            holders.addAll(trusteesOf.getOrDefault(trust.getId(), List.of()));
            trust.findAroseOnDeathOf().ifPresent(creators::add);
        });
        individuals.addAll(creators);
        for (var person : holders) {
            individuals.add(person);
            individuals.addAll(events.parentsOf(person));
            individuals.addAll(spouses.apply(person));
        }
        var counted = new HashSet<PartyId>(ids);
        holding.forEach(t -> counted.add(t.getId()));
        var periodInputs = new ArrayList<AssociationRequests.PeriodInput>();
        var each = starts.iterator();
        var by = deadBy.iterator();
        for (var on : held) {
            var day = each.next();
            var dead = by.next();
            var periodCorporations = new ArrayList<Shareholdings>();
            on.forEach(c -> {
                Money corpAssets;
                if (override != null && override.corporationId().equals(c.getId())) {
                    corpAssets = override.currentAssets() != null
                            ? override.currentAssets()
                            : assets(c, worth)
                                    .minus(override.redeemedCashThisYear())
                                    .atLeastZero();
                } else {
                    corpAssets = assets(c, worth);
                }
                var heldShares = inherited(shareholdings(c, counted, prescribedRateOn, corpAssets), dead);
                if (redemption != null && c.getId().equals(redemption.corporationId())) {
                    heldShares = withoutShareholder(heldShares, estateOf(redemption.deceased()));
                }
                periodCorporations.add(heldShares);
            });
            var periodTrustees = new LinkedHashMap<TrustId, List<PersonId>>();
            namedOf.forEach((trust, named) -> periodTrustees.put(trust, actingAfter(dead, named)));
            periodInputs.add(AssociationRequests.PeriodInput.builder()
                    .startDate(onDay == null ? day : year.start())
                    .corporations(periodCorporations)
                    .trustees(periodTrustees)
                    .build());
        }
        return AssociationRequests.build(AssociationRequests.Input.builder()
                .year(year)
                .individuals(List.copyOf(individuals))
                .existingIds(ids)
                .existing(existing)
                .trusts(holding)
                .events(events)
                .managed(managed)
                .related((a, b) -> related.test(a, b) || wills.relatedOutside(a, b) || relatedAtDeath(creators, a, b))
                .areSpouses((a, b) -> spouses.apply(a).contains(b))
                .periods(periodInputs)
                .build());
    }

    /** {@code held} with {@code estateId}'s shareholdings removed and each class's issued shares reduced by them. */
    private static Shareholdings withoutShareholder(Shareholdings held, TrustId estateId) {
        var removed = new HashMap<ShareClassId, BigDecimal>();
        var remaining = new ArrayList<Shareholding>(held.getShareholders().size());
        for (var s : held.getShareholders()) {
            if (s.getHolderId().equals(estateId)) {
                removed.merge(s.getShareClassId(), s.getShares(), BigDecimal::add);
            } else {
                remaining.add(s);
            }
        }
        if (removed.isEmpty()) {
            return held;
        }
        var classes = held.getShareClasses().stream()
                .map(k -> {
                    var gone = removed.get(k.getId());
                    return gone == null
                            ? k
                            : k.withIssuedShares(
                                    k.getIssuedShares().subtract(gone).max(BigDecimal.ZERO));
                })
                .toList();
        return held.toBuilder().shareClasses(classes).shareholders(remaining).build();
    }

    /** The day by whose end a holder's death has passed their shares: each period's, or the day before it. */
    private static List<LocalDate> deadBy(Set<LocalDate> starts, boolean beforeDeaths) {
        return starts.stream()
                .map(start -> beforeDeaths ? start.minusDays(1) : start)
                .toList();
    }

    /** Each period's corporations with their holders from its start. */
    private List<List<Corporation>> held(
            Set<LocalDate> starts,
            List<Corporation> existing,
            @Nullable Worth worth,
            @Nullable FrozenOverride override) {
        var held = new ArrayList<List<Corporation>>();
        for (var start : starts) {
            held.add(existing.stream()
                    .map(c -> frozen(
                            c,
                            c.withShareholders(shareholders.on(c, start)),
                            start,
                            worth,
                            override != null && override.corporationId().equals(c.getId()) ? override : null))
                    .toList());
        }
        return held;
    }

    /**
     * Whether one of them is an estate's creator (s. 256(4)(b)) related to the other at either one's death, while their
     * marriage stood (s. 251(6)(b)): whom they dealt with at arm's length when the estate arose ((a)).
     */
    private boolean relatedAtDeath(Set<PersonId> creators, PersonId a, PersonId b) {
        if (!creators.contains(a) && !creators.contains(b)) {
            return false;
        }
        return Stream.of(a, b)
                .flatMap(p -> events.findDeath(p).stream())
                .anyMatch(day -> events.isRelatedOn(a, b, day));
    }

    /**
     * From its freeze's day (the first January 1 on or after its date), the corporation as the freeze leaves it: each
     * freezor's growth shares on that day (a taxpayer's, as Freezes takes them) exchanged for its frozen class (s. 86),
     * worth what the frozen shares were worth at the year before's end (worth's frozen); where none is given (the
     * first year, those before it, a value-free request), the freeze's value, else what those shares were worth at the
     * plan's opening; and its new shares a voting common class, held as on the day (Shareholders.newShares: a trust's
     * distributed from its rollout).
     */
    private Corporation frozen(Corporation entered, Corporation on, LocalDate day, @Nullable Worth worth) {
        return frozen(entered, on, day, worth, null);
    }

    private Corporation frozen(
            Corporation entered,
            Corporation on,
            LocalDate day,
            @Nullable Worth worth,
            @Nullable FrozenOverride override) {
        var freeze = entered.findFreeze()
                .filter(f -> !f.getYear().isAfter(Year.from(day)))
                .orElse(null);
        if (freeze == null) {
            return on;
        }
        var atFreeze = entered.withShareholders(
                shareholders.on(entered, freeze.getYear().atDay(1)));
        var issued = issued(atFreeze);
        var values = values(atFreeze, issued, openingWorth(atFreeze));
        var frozenShares = new LinkedHashMap<PartyId, BigDecimal>();
        Money openingValue = Money.ZERO;
        for (var h : atFreeze.getShareholders()) {
            if (h.getHolderId().findPerson().filter(individuals::contains).isEmpty()) {
                continue;
            }
            for (var holding : h.getHoldings()) {
                if (isGrowth(atFreeze, holding.getShareClassId())) {
                    frozenShares.merge(h.getHolderId(), holding.getShares(), BigDecimal::add);
                    openingValue = openingValue.plus(getRequired(values, holding.getShareClassId())
                            .valueOf(holding.getShares())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                }
            }
        }
        var classes = new ArrayList<>(on.getShareClasses());
        if (override != null) {
            if (override.remainingValue().isPositive()) {
                classes.add(freeze.frozenClass(FROZEN, override.remainingValue()));
            }
        } else {
            var worthThen = worth == null ? null : worth.frozen().get(entered.getId());
            classes.add(freeze.frozenClass(
                    FROZEN, worthThen != null ? worthThen : freeze.findValue().orElse(openingValue)));
        }
        classes.add(Corporation.ShareClass.Common.builder().id(NEW_SHARES).build());
        var holders = new ArrayList<Corporation.Shareholder>();
        for (var h : on.getShareholders()) {
            var exchanged = frozenShares.get(h.getHolderId());
            if (exchanged == null) {
                holders.add(h);
            } else if (override != null) {
                BigDecimal remaining = override.remainingValue().isPositive()
                        ? h.getHolderId()
                                .findPerson()
                                .map(p -> override.remainingShares().getOrDefault(p, BigDecimal.ZERO))
                                .orElse(BigDecimal.ZERO)
                        : BigDecimal.ZERO;
                holders.add(h.withHoldings(exchange(on, h.getHoldings(), exchanged, remaining)));
            } else {
                holders.add(h.withHoldings(exchange(on, h.getHoldings(), exchanged, exchanged)));
            }
        }
        shareholders.newShares(entered, day).forEach((holder, shares) -> {
            var holding = Corporation.Holding.builder()
                    .shareClassId(NEW_SHARES)
                    .shares(shares.getShares())
                    .build();
            int at = indexOf(holders, holder);
            if (at < 0) {
                holders.add(Corporation.Shareholder.builder()
                        .holderId(holder)
                        .holdings(List.of(holding))
                        .build());
            } else {
                var more = new ArrayList<>(holders.get(at).getHoldings());
                more.add(holding);
                holders.set(at, holders.get(at).withHoldings(more));
            }
        });
        return on.withShareClasses(classes).withShareholders(holders);
    }

    /** These holdings with that many of their growth shares, first held first, exchanged for {@code keptFrozen} frozen shares. */
    private static List<Corporation.Holding> exchange(
            Corporation c, List<Corporation.Holding> holdings, BigDecimal exchanged, BigDecimal keptFrozen) {
        var left = exchanged;
        var after = new ArrayList<Corporation.Holding>();
        for (var holding : holdings) {
            if (left.signum() > 0 && isGrowth(c, holding.getShareClassId())) {
                var taken = holding.getShares().min(left);
                left = left.subtract(taken);
                if (holding.getShares().compareTo(taken) > 0) {
                    after.add(holding.withShares(holding.getShares().subtract(taken)));
                }
            } else {
                after.add(holding);
            }
        }
        BigDecimal frozenCount = keptFrozen.min(exchanged.subtract(left));
        if (frozenCount.signum() > 0) {
            after.add(Corporation.Holding.builder()
                    .shareClassId(FROZEN)
                    .shares(frozenCount)
                    .build());
        }
        return after;
    }

    private static int indexOf(List<Corporation.Shareholder> holders, PartyId holder) {
        for (int i = 0; i < holders.size(); i++) {
            if (holders.get(i).getHolderId().equals(holder)) {
                return i;
            }
        }
        return -1;
    }

    /** A class with no fixed value: its shares take what's left of the corporation's value (Freezes' growth shares). */
    private static boolean isGrowth(Corporation c, ShareClassId id) {
        return c.isGrowthClass(id);
    }

    private static Map<ShareClassId, BigDecimal> issued(Corporation c) {
        var issued = new LinkedHashMap<ShareClassId, BigDecimal>();
        c.getShareClasses().forEach(k -> issued.put(k.getId(), BigDecimal.ZERO));
        for (var h : c.getShareholders()) {
            for (var holding : h.getHoldings()) {
                issued.merge(holding.getShareClassId(), holding.getShares(), BigDecimal::add);
            }
        }
        return issued;
    }

    /**
     * The holdings at the end of the day, a person who died by then holding none: their shares their heir's from the
     * death, its day's period (s. 70(5)(b): acquired "at the time of the death"; LifeEvents.findHeir: the will's spouse, rolled over, s. 70(6); while the estate holds them for that
     * spouse alone, s. 256(1.2)(f)(iii) deems the spouse to own all of them), down the heirs; with no heir, their estate's
     * (estates), its own holder.
     */
    private Shareholdings inherited(Shareholdings held, LocalDate day) {
        if (held.getShareholders().stream().noneMatch(h -> diedBy(h.getHolderId(), day))) {
            return held;
        }
        var shares = new LinkedHashMap<PartyId, Map<ShareClassId, BigDecimal>>();
        for (var h : held.getShareholders()) {
            PartyId owner = holderAtEndOf(h.getHolderId(), day);
            shares.computeIfAbsent(owner, _ -> new LinkedHashMap<>())
                    .merge(h.getShareClassId(), h.getShares(), BigDecimal::add);
        }
        var holdings = new ArrayList<Shareholding>();
        shares.forEach((holder, byClass) -> byClass.forEach((k, n) -> holdings.add(Shareholding.builder()
                .holderId(holder)
                .shareClassId(k)
                .shares(n)
                .build())));
        return held.toBuilder().shareholders(holdings).build();
    }

    /**
     * Who holds a holder's shares at the end of the day (inherited): a person's, theirs while alive, then their heir's,
     * down the heirs; one who died by then with no heir, their estate's (estates); a corporation's or a trust's, its own.
     */
    public PartyId holderAtEndOf(PartyId holder, LocalDate day) {
        return holder.findPerson()
                .map(p -> ownerOn(p, day))
                .<PartyId>map(p -> diedBy(p, day) ? estateOf(p) : p)
                .orElse(holder);
    }

    /**
     * The estates holding shares in a period: each of one who died by the end of its day with no heir (ownerOn), a
     * trust (s. 104(1)), an individual (s. 104(2)) with no blood relations (s. 251(2)(a) connects individuals by blood),
     * its heirs in the plan deemed to own its shares by their fixed interests under the will (s. 256(1.2)(f)(iii),
     * alike: LifeEvents.estateHeirs); none where they're outside the plan.
     */
    private Set<PersonId> estates(List<List<Corporation>> held, List<LocalDate> deadBy) {
        var deceased = new LinkedHashSet<PersonId>();
        var each = deadBy.iterator();
        for (var on : held) {
            var day = each.next();
            on.forEach(c -> c.getShareholders()
                    .forEach(h -> h.getHolderId()
                            .findPerson()
                            .map(p -> ownerOn(p, day))
                            .filter(p -> diedBy(p, day))
                            .ifPresent(deceased::add)));
        }
        return deceased;
    }

    /**
     * The deceased's estate: its heirs in the plan (LifeEvents.estateHeirs), or its will's gift over's beneficiaries
     * where the gift over takes effect (LifeEvents.giftOverTakesEffect), each deemed to own their fixed interest's part
     * ((iii)); arising only on the death (s. 256(4)(b)) where the will names a trustee alive at a time in the year
     * (estateTrustees).
     */
    private AssociationRequest.Trust estate(PersonId deceased, TaxYear year) {
        var will = wills.of(deceased);
        var heirs = events.estateHeirs(deceased).stream()
                .map(AssociationRequests::fixedBeneficiary)
                .toList();
        var beneficiaries = events.giftOverTakesEffect(deceased)
                ? will.map(EstateWills.Will::giftOver).orElse(List.of())
                : heirs;
        return AssociationRequests.estate(
                estateOf(deceased),
                beneficiaries,
                estateTrustees(deceased, year).isEmpty() ? null : deceased);
    }

    /**
     * The will's trustees acting at a time in the year, whom the estate is read to include (s. 104(1)); a period's
     * those acting after its day (actingAfter).
     */
    private List<PersonId> estateTrustees(PersonId deceased, TaxYear year) {
        return actingIn(year, estateTrusteeship(deceased));
    }

    /** The trustees a trust's deed names, and the new ones appointed in place of the last of them to die. */
    @Builder
    private record Trusteeship(List<PersonId> named, List<PersonId> appointed) {
        Trusteeship {
            named = List.copyOf(named);
            appointed = List.copyOf(appointed);
        }
    }

    private Trusteeship trusteeship(TrustId trust) {
        return Trusteeship.builder()
                .named(trustees.getOrDefault(trust, List.of()))
                .appointed(newTrustees.getOrDefault(trust, List.of()))
                .build();
    }

    private Trusteeship estateTrusteeship(PersonId deceased) {
        var will = wills.of(deceased);
        return Trusteeship.builder()
                .named(will.map(EstateWills.Will::trusteeIds).orElse(List.of()))
                .appointed(will.map(EstateWills.Will::newTrusteeIds).orElse(List.of()))
                .build();
    }

    /**
     * Those acting for a trust at a time in the year: the trustees named alive at a time in it (dying on or after its
     * first day), and from the last one's death those acting after it (actingAfter).
     */
    private List<PersonId> actingIn(TaxYear year, Trusteeship trusteeship) {
        var named = trusteeship.named();
        var before = year.start().minusDays(1);
        var acting = new ArrayList<PersonId>();
        named.stream().filter(t -> events.isAliveAfter(t, before)).forEach(acting::add);
        lastTrusteeDeath(named)
                .filter(last -> !last.isAfter(year.end()))
                .ifPresent(last -> successors(trusteeship, last).stream()
                        .filter(r -> events.isAliveAfter(r, before) && !acting.contains(r))
                        .forEach(acting::add));
        return List.copyOf(acting);
    }

    /**
     * Those acting for a trust after the day: the trustees named alive after it; once all have died by it, their
     * successors alive after it (successors).
     */
    private List<PersonId> actingAfter(LocalDate day, Trusteeship trusteeship) {
        var named = trusteeship.named();
        var living = named.stream().filter(t -> events.isAliveAfter(t, day)).toList();
        if (!living.isEmpty()) {
            return living;
        }
        return lastTrusteeDeath(named)
                .map(last -> successors(trusteeship, last).stream()
                        .filter(r -> events.isAliveAfter(r, day))
                        .toList())
                .orElse(List.of());
    }

    /**
     * Who acts for the trust from the last trustee's death: the new trustees appointed in their place, where the plan
     * gives them (from the death: a convention, the plan giving no day of its own); else the personal representatives
     * of the last surviving trustee (those dying on the last one's day: the plan fixes the day, not the hour, a
     * convention) where the province's trustee law has them exercise the trust's powers until new trustees are
     * appointed (ProvincialTrustees), their will's estate trustees. A will naming none, or one outside the plan, gives
     * none: the plan assumes no representative a will doesn't name (a convention), nor one's own representative after
     * them.
     */
    private List<PersonId> successors(Trusteeship trusteeship, LocalDate last) {
        return trusteeship.appointed().isEmpty() ? representatives(trusteeship.named(), last) : trusteeship.appointed();
    }

    /** The day the last of the named trustees dies; none while one of them doesn't die in the plan. */
    private Optional<LocalDate> lastTrusteeDeath(List<PersonId> named) {
        if (named.isEmpty() || named.stream().anyMatch(t -> events.findDeath(t).isEmpty())) {
            return Optional.empty();
        }
        return named.stream().map(events::getDeath).max(LocalDate::compareTo);
    }

    /**
     * The estate trustees of the named trustees dying on the last one's day, each whose province's trustee law has them
     * act (Will).
     */
    private List<PersonId> representatives(List<PersonId> named, LocalDate last) {
        return named.stream()
                .filter(t -> events.getDeath(t).equals(last))
                .flatMap(t -> wills.of(t).filter(EstateWills.Will::representativesAct).stream())
                .flatMap(will -> will.trusteeIds().stream())
                .distinct()
                .toList();
    }

    /**
     * The deceased whose estate a request's holder is (estates), if it is one: a holder among the corporations' as
     * entered or subscribing for a freeze's new shares, or one down their heirs.
     */
    public Optional<PersonId> deceasedOf(TrustId holder) {
        return corporations.stream()
                .flatMap(c -> holderPersons(c).stream())
                .flatMap(this::withHeirs)
                .filter(p -> estateOf(p).equals(holder))
                .findFirst();
    }

    private Stream<PersonId> withHeirs(PersonId holder) {
        var chain = new ArrayList<PersonId>();
        Optional<PersonId> next = Optional.of(holder);
        while (next.isPresent() && !chain.contains(next.get())) {
            var p = next.get();
            chain.add(p);
            next = events.findDeath(p).flatMap(_ -> events.findHeir(p));
        }
        return chain.stream();
    }

    /** The estate of one who died with no heir to their shares, its own holder of them (s. 104(1)). */
    public static TrustId estateOf(PersonId deceased) {
        return TrustId.estateOf(deceased);
    }

    private boolean diedBy(PartyId holder, LocalDate day) {
        return holder.findPerson().filter(p -> !events.isAliveAfter(p, day)).isPresent();
    }

    /**
     * Whose a person's shares are at the end of the day: theirs while alive, then their heir's, and so on; one who died with no
     * heir keeps them (their estate holds them).
     */
    private PersonId ownerOn(PersonId holder, LocalDate day) {
        var owner = holder;
        while (!events.isAliveAfter(owner, day)) {
            var heir = events.findHeir(owner);
            if (heir.isEmpty()) {
                return owner;
            }
            owner = heir.get();
        }
        return owner;
    }

    /**
     * The people among its holders as entered or subscribing for its freeze's new shares, and those a trust's rollout
     * distributes its shares to (Shareholders.recipients): their deaths pass them on too (s. 70(5)(b)).
     */
    private Set<PersonId> holderPersons(Corporation c) {
        var persons = new LinkedHashSet<PersonId>();
        c.getShareholders().forEach(h -> h.getHolderId().findPerson().ifPresent(persons::add));
        c.findFreeze()
                .ifPresent(f -> f.getShareholders()
                        .forEach(h -> h.getHolderId().findPerson().ifPresent(persons::add)));
        persons.addAll(shareholders.recipients(c));
        return persons;
    }

    /**
     * The year's trusts holding shares, in any of its periods, of a corporation that exists in it; a corporate
     * beneficiary among them only where it's among the request's corporations (one closed before the request's days
     * is no one's beneficiary then).
     */
    private List<AssociationRequest.Trust> holdingTrusts(TaxYear year, List<List<Corporation>> held) {
        var corporations =
                held.stream().flatMap(List::stream).map(Corporation::getId).collect(Collectors.toSet());
        return trusts.apply(Year.from(year.end())).stream()
                .filter(t -> held.stream()
                        .flatMap(List::stream)
                        .anyMatch(c -> c.getShareholders().stream()
                                .anyMatch(h -> h.getHolderId().equals(t.getId()))))
                .map(t -> t.withBeneficiaries(t.getBeneficiaries().stream()
                        .filter(b -> b.getId()
                                .findCorporation()
                                .map(corporations::contains)
                                .orElse(true))
                        .toList()))
                .toList();
    }

    /**
     * Its classes and holdings as entered (one share each, of one voting common class, where none are), a holder
     * outside the year's corporations left out. Each fixed-value class is worth its redemption value, the rest of what
     * the corporation's assets are shared by (assets: its year before's end, else its opening) shared by the other
     * classes' shares alike; with no assets to share, every share alike.
     */
    private static Shareholdings shareholdings(
            Corporation c, Set<PartyId> existing, Function<LocalDate, Rate> prescribedRateOn, Money assets) {
        var held = Shareholdings.builder().corporationId(c.getId());
        boolean entered =
                c.getShareholders().stream().anyMatch(h -> !h.getHoldings().isEmpty());
        if (!entered) {
            var common = ShareClassId.of("common");
            var holders = c.getShareholders().stream()
                    .filter(h -> counts(h.getHolderId(), existing))
                    .toList();
            return held.shareClasses(List.of(ShareClass.builder()
                            .id(common)
                            .voting(true)
                            .common(true)
                            .issuedShares(BigDecimal.valueOf(c.getShareholders().size()))
                            .fairMarketValuePerShare(UnitPrice.of(1))
                            .build()))
                    .shareholders(holders.stream()
                            .map(h -> Shareholding.builder()
                                    .holderId(h.getHolderId())
                                    .shareClassId(common)
                                    .shares(BigDecimal.ONE)
                                    .build())
                            .toList())
                    .build();
        }
        var issued = issued(c);
        var values = values(c, issued, assets);
        var shareClasses = new ArrayList<ShareClass>(c.getShareClasses().size());
        for (var k : c.getShareClasses()) {
            shareClasses.add(ShareClass.builder()
                    .id(k.getId())
                    .voting(k.isVoting())
                    .common(k.getType() != Corporation.ShareClass.Type.PREFERRED)
                    .specifiedClass(k.isSpecifiedClass(prescribedRateOn))
                    .issuedShares(getRequired(issued, k.getId()))
                    .fairMarketValuePerShare(getRequired(values, k.getId()))
                    .build());
        }
        var shareholders = new ArrayList<Shareholding>();
        for (var h : c.getShareholders()) {
            if (!counts(h.getHolderId(), existing)) {
                continue;
            }
            for (var holding : h.getHoldings()) {
                shareholders.add(Shareholding.builder()
                        .holderId(h.getHolderId())
                        .shareClassId(holding.getShareClassId())
                        .shares(holding.getShares())
                        .build());
            }
        }
        return held.shareClasses(shareClasses).shareholders(shareholders).build();
    }

    /** A person, or a corporation or a trust the year's request names. */
    private static boolean counts(PartyId holder, Set<PartyId> existing) {
        return holder.findPerson().isPresent() || existing.contains(holder);
    }

    /** What the corporation's assets are shared by: what it's worth at the year end, else at the opening. */
    private Money assets(Corporation c, @Nullable Worth worth) {
        var paidOut = worth == null ? null : worth.paidOut().get(c.getId());
        return paidOut != null ? paidOut : openingWorth(c);
    }

    /**
     * What the corporation is worth at the plan's opening, the fair market value its shares share (s. 256(1.2)(d)):
     * its accounts, and its shares of the plan's corporations at what those are worth, tier by tier, each class's
     * holders their part (as values shares it) as the first year's request has the classes (atOpening: a freeze in
     * effect then, its frozen shares fixed); a corporation among those it holds through counts nothing again.
     */
    private Money openingWorth(Corporation c) {
        var known = openingWorthCache.get(c.getId());
        if (known != null) {
            return known;
        }
        Money worth = openingWorth(c, Set.of(c.getId()));
        openingWorthCache.put(c.getId(), worth);
        return worth;
    }

    private Money openingWorth(Corporation c, Set<CorporationId> through) {
        // A guard only: AcyclicOwnership refuses a plan whose corporations hold each other in a cycle.
        LocalDate start = opening != null ? opening.atDay(1) : firstYear != null ? firstYear.atDay(1) : LocalDate.MAX;
        return c.openingAssets(start, events).plus(subsidiariesWorth(c, null, through, null));
    }

    private Money subsidiariesWorth(
            Corporation c, @Nullable Worth worth, Set<CorporationId> through, @Nullable LocalDate day) {
        Money total = Money.ZERO;
        for (var held : corporations) {
            if (through.contains(held.getId())
                    || held.getShareholders().stream()
                            .noneMatch(h -> h.getHolderId().equals(c.getId()))) {
                continue;
            }
            var passed = new HashSet<>(through);
            passed.add(held.getId());
            Money heldWorth = worth != null ? assets(held, worth) : openingWorth(held, passed);
            Corporation valued = day != null
                    ? frozen(held, held.withShareholders(shareholders.on(held, day)), day, worth)
                    : atOpening(held);
            total = total.plus(sharesWorth(c.getId(), valued, heldWorth));
        }
        return total;
    }

    /** The corporation as the first year's request has it on January 1: as its freeze leaves it where in effect then. */
    private Corporation atOpening(Corporation c) {
        if (opening == null
                || c.findFreeze().filter(f -> !f.getYear().isAfter(opening)).isEmpty()) {
            return c;
        }
        var day = opening.atDay(1);
        return frozen(c, c.withShareholders(shareholders.on(c, day)), day, null);
    }

    /** What the holder's shares of the corporation are worth where all its shares are worth {@code worth}. */
    private static Money sharesWorth(CorporationId holder, Corporation of, Money worth) {
        if (!worth.isPositive()) {
            return Money.ZERO;
        }
        boolean entered =
                of.getShareholders().stream().anyMatch(h -> !h.getHoldings().isEmpty());
        if (!entered) {
            long theirs = of.getShareholders().stream()
                    .filter(h -> h.getHolderId().equals(holder))
                    .count();
            return worth.times(BigDecimal.valueOf(theirs))
                    .dividedBy(BigDecimal.valueOf(of.getShareholders().size()))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        var values = values(of, issued(of), worth);
        Money theirs = Money.ZERO;
        for (var h : of.getShareholders()) {
            if (h.getHolderId().equals(holder)) {
                for (var holding : h.getHoldings()) {
                    theirs = theirs.plus(getRequired(values, holding.getShareClassId())
                            .valueOf(holding.getShares())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                }
            }
        }
        return theirs;
    }

    private static Map<ShareClassId, UnitPrice> values(
            Corporation c, Map<ShareClassId, BigDecimal> issued, Money assets) {
        var values = new HashMap<ShareClassId, UnitPrice>();
        Money rest = assets.atLeastZero();
        BigDecimal growthShares = BigDecimal.ZERO;
        for (var k : c.getShareClasses()) {
            BigDecimal shares = getRequired(issued, k.getId());
            var fixed = k.findFixedValue();
            if (fixed.isPresent() && shares.signum() > 0) {
                Money value = fixed.get().min(rest);
                rest = rest.minus(value);
                values.put(k.getId(), UnitPrice.per(value, shares));
            } else if (fixed.isEmpty()) {
                growthShares = growthShares.add(shares);
            } else {
                values.put(k.getId(), UnitPrice.ZERO);
            }
        }
        boolean nothingToShare = !assets.isPositive();
        for (var k : c.getShareClasses()) {
            if (nothingToShare) {
                values.put(k.getId(), UnitPrice.of(1));
            } else if (k.findFixedValue().isEmpty()) {
                values.put(k.getId(), growthShares.signum() > 0 ? UnitPrice.per(rest, growthShares) : UnitPrice.ZERO);
            }
        }
        return values;
    }

    /** A year's request (none where no corporation is left in it), its periods' starts and holdings. */
    @Builder(toBuilder = true)
    private record Held(
            @Nullable AssociationRequest request,
            List<LocalDate> starts,
            List<Map<CorporationId, Shareholdings>> shareholdings) {
        static final Held NONE =
                Held.builder().starts(List.of()).shareholdings(List.of()).build();

        Held {
            starts = List.copyOf(starts);
            shareholdings = shareholdings.stream().map(Map::copyOf).toList();
        }

        static Held of(AssociationRequest request) {
            var starts = new ArrayList<LocalDate>();
            var shareholdings = new ArrayList<Map<CorporationId, Shareholdings>>();
            for (var period : request.getPeriods()) {
                starts.add(period.getStartDate());
                var held = new HashMap<CorporationId, Shareholdings>();
                period.getCorporations().forEach(h -> held.put(h.getCorporationId(), h));
                shareholdings.add(held);
            }
            return Held.builder()
                    .request(request)
                    .starts(starts)
                    .shareholdings(shareholdings)
                    .build();
        }

        Optional<AssociationRequest> findRequest() {
            return Optional.ofNullable(request);
        }

        /** The payer's classes and holdings in the period the day is in. */
        Optional<Shareholdings> on(CorporationId payer, LocalDate day) {
            if (starts.isEmpty()) {
                return Optional.empty();
            }
            return Optional.ofNullable(shareholdings.get(periodOf(day)).get(payer));
        }

        /** The trust's trustees in the period the day is in; none where the request names none. */
        List<PartyId> trusteesOn(TrustId trust, LocalDate day) {
            if (request == null || starts.isEmpty()) {
                return List.of();
            }
            return request.getPeriods().get(periodOf(day)).getTrustees().stream()
                    .filter(t -> t.getTrustId().equals(trust))
                    .findFirst()
                    .map(AssociationRequest.Trustees::getTrusteeIds)
                    .orElse(List.of());
        }

        private int periodOf(LocalDate day) {
            int period = 0;
            while (period + 1 < starts.size() && !starts.get(period + 1).isAfter(day)) {
                period++;
            }
            return period;
        }
    }

    /** A year's value results: the request they were worked from, its answer and each corporation's group's name. */
    @Builder(toBuilder = true)
    private record Grouped(@Nullable AssociationResponse response, Held held, Map<CorporationId, String> names) {
        Grouped {
            requireNonNull(held);
            names = Map.copyOf(names);
        }

        Optional<AssociationResponse> findResponse() {
            return Optional.ofNullable(response);
        }

        Optional<Shareholdings> on(CorporationId payer, LocalDate day) {
            return held.on(payer, day);
        }
    }
}
