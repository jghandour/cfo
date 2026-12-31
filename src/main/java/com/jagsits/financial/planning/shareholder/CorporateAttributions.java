package com.jagsits.financial.planning.shareholder;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.id.UnresolvedId;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.personal.attribution.CorporateAttributionRequest;
import com.jagsits.financial.personal.attribution.Designation;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.corporation.projector.YearEndValues;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomePayment;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.household.projector.AccountPlan.CorporateAttribution;
import com.jagsits.financial.planning.household.projector.AccountPlan.ReceivedPart;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.trust.Trust;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The corporate attribution rule (s. 74.4(2)) on the plan corporations' transfers and estate freezes: each year's
 * facts the calculator reads for each transfer's year, with what reduces it that's known before the year (the
 * household adds the dividends its funding pays at year end). A freeze is a transfer of the freezors' growth shares for
 * preferred ones (s. 86) on its January 1, at each freezor's part of the frozen value, the preferred shares'
 * redemptions in the years before received in exchange for them (s. 74.4(3)(a)(ii)), while one of its new shareholders
 * is a designated person. A shareholder loan whose main purposes include it is a loan (s. 74.4(2)), its advances and
 * repayments given by the household at the year end (s. 74.4(3)(b)).
 */
public final class CorporateAttributions {

    private final List<Corporation> corporations;
    private final List<Income> incomes;
    private final Map<IncomeId, ShareClassId> incomeClasses;

    private final Map<PersonId, LocalDate> birthDates;
    private final List<Taxpayer> taxpayers;
    private final LifeEvents events;
    private final Undated<PrescribedRates> rates;
    private final Map<CorporationId, TosiFree> tosiFree;
    private final Map<Year, IncomeYear> incomeYears;
    private final Market market;
    private final FreezesInRun freezes;
    private final List<Trust> trusts;
    private final List<ClassDividendPayouts.ToDependant> toDependants;
    private final Shareholders shareholders;
    private final Residents residents;
    private final Associations associations;
    /** What the corporations are worth at a closed year's end, as the run so far values them. */
    private final Function<SoFar, YearEndValues> yearEnds;
    /** The plan's first year, whose values are the opening's. */
    private final Year firstYear;

    private final int designatedPersonUnderAge;

    /**
     * A count of shares owned as the request writes it, from its exact part: to 34 digits, down, so it's at least a
     * part of the issued shares written to fewer digits (the specified shareholder's 10%) only where the exact count is.
     */
    private static final MathContext OWNED = new MathContext(34, RoundingMode.FLOOR);

    private static final ReceivedPart NOTHING_RECEIVED =
            ReceivedPart.builder().byClass(Map.of()).ofAll(new TreeMap<>()).build();

    public CorporateAttributions(
            List<Corporation> corporations,
            List<Income> incomes,
            Map<IncomeId, ShareClassId> incomeClasses,
            Map<PersonId, LocalDate> birthDates,
            List<Taxpayer> taxpayers,
            LifeEvents events,
            Undated<PrescribedRates> rates,
            Map<CorporationId, TosiFree> tosiFree,
            Map<Year, IncomeYear> incomeYears,
            Market market,
            FreezesInRun freezes,
            List<Trust> trusts,
            List<ClassDividendPayouts.ToDependant> toDependants,
            Shareholders shareholders,
            Associations associations,
            Function<SoFar, YearEndValues> yearEnds,
            Year firstYear,
            int designatedPersonUnderAge) {
        this.corporations = corporations;
        this.incomes = incomes;
        this.incomeClasses = incomeClasses;
        this.birthDates = birthDates;
        this.taxpayers = taxpayers;
        this.events = events;
        this.rates = rates;
        this.tosiFree = tosiFree;
        this.incomeYears = incomeYears;
        this.market = market;
        this.freezes = freezes;
        this.trusts = trusts;
        this.toDependants = toDependants;
        this.shareholders = shareholders;
        this.residents = new Residents(taxpayers, events);
        this.associations = associations;
        this.yearEnds = yearEnds;
        this.firstYear = firstYear;
        this.designatedPersonUnderAge = designatedPersonUnderAge;
    }

    @Builder(toBuilder = true)
    public record SoFar(
            List<CorporationsYear> corporations,
            Function<Year, Map<PersonId, Map<CorporationId, Money>>> paidByCorporations,
            WindUpLosses windUpLosses,
            Map<CorporationId, SortedMap<Year, FrozenShares.Redemptions>> freezeRedemptions) {

        public static SoFarBuilder builder() {
            return new SoFarBuilder().freezeRedemptions(Map.of());
        }

        public SoFar {
            corporations = List.copyOf(corporations);
            requireNonNull(paidByCorporations);
            requireNonNull(windUpLosses);
            freezeRedemptions = freezeRedemptions == null
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(freezeRedemptions));
        }
    }

    public List<CorporateAttribution> in(Year year, Supplier<SoFar> soFar) {
        var incomeYear = incomeYears.get(year);
        if (incomeYear == null) {
            return List.of();
        }
        var worth = once(() -> worthKnownIn(year, soFar));
        var terms = new ArrayList<CorporateAttribution>();
        for (var corporation : corporations) {
            var loans = corporation.shareholderLoans().stream()
                    .filter(ShareholderLoanAccount::isMainPurposeToBenefitDesignatedPerson)
                    .toList();
            if (corporation.isSmallBusinessCorporation()
                    || (corporation.getTransfers().isEmpty() && loans.isEmpty())) {
                continue;
            }
            var owned = sharesOwned(corporation, year, worth);
            for (var transfer : corporation.getTransfers()) {
                term(TermInput.builder()
                                .corporation(corporation)
                                .transferor(transfer.getTransferorId())
                                .transfer(CorporateAttributionRequest.Transfer.builder()
                                        .date(transfer.getDate())
                                        .fairMarketValue(transfer.getValue())
                                        .consideration(transfer.getOtherConsideration())
                                        .build())
                                .owned(owned)
                                .designatedShare(Rate.ONE)
                                .receivedPart(receivedPart(
                                        corporation,
                                        transfer.getTransferorId(),
                                        Map.of(transfer.getShareClassId(), transfer.getShares()),
                                        year,
                                        transfer.getDate()))
                                .year(year)
                                .incomeYear(incomeYear)
                                .build())
                        .ifPresent(terms::add);
            }
            // A loan: owed from before the year and lent during it (loanPeriods), and no shares received for it ((f)).
            for (var loan : loans) {
                term(TermInput.builder()
                                .corporation(corporation)
                                .transferor(loan.getShareholderId())
                                .owned(owned)
                                .designatedShare(Rate.ZERO)
                                .receivedPart(NOTHING_RECEIVED)
                                .year(year)
                                .incomeYear(incomeYear)
                                .build())
                        .map(t -> t.toBuilder().loanAccountId(loan.getId()).build())
                        .ifPresent(terms::add);
            }
        }
        terms.addAll(freezes(year, soFar, incomeYear, worth));
        return terms;
    }

    /**
     * What the corporations were worth at the year before's end, as the run has closed it (ShareValuesAtYearEnd); none
     * in the plan's first year, nor before the run has closed the year before: the opening's values (Associations).
     */
    private Optional<Associations.Worth> worthKnownIn(Year year, Supplier<SoFar> soFar) {
        if (!year.isAfter(firstYear)) {
            return Optional.empty();
        }
        var run = soFar.get();
        Year before = year.minusYears(1);
        var filed = run.corporations().stream()
                .filter(y -> !y.year().isAfter(before))
                .toList();
        if (filed.isEmpty() || !filed.getLast().year().equals(before)) {
            return Optional.empty();
        }
        return Optional.of(yearEnds.apply(run).of(filed, run.windUpLosses()));
    }

    private static <T> Supplier<T> once(Supplier<T> of) {
        var known = new ArrayList<T>(1);
        return () -> {
            if (known.isEmpty()) {
                known.add(of.get());
            }
            return known.getFirst();
        };
    }

    /** Valued as the projection values it, from the run so far. */
    private List<CorporateAttribution> freezes(
            Year year, Supplier<SoFar> soFar, IncomeYear incomeYear, Supplier<Optional<Associations.Worth>> worth) {
        var candidates =
                new LinkedHashMap<CorporationId, Map<PersonId, List<CorporateAttributionRequest.SharesOwned>>>();
        for (var corporation : corporations) {
            var freeze = corporation
                    .findFreeze()
                    .filter(f -> !f.getYear().isAfter(year))
                    .orElse(null);
            if (freeze == null || corporation.isSmallBusinessCorporation()) {
                continue;
            }
            // Those the freeze benefits are its new shares' owners; each is tested on all they own (s. 248(1)
            // "specified shareholder": "any class"), the frozen classes too.
            var benefited = newSharesOwners(corporation, year, worth);
            var owned = new LinkedHashMap<>(sharesOwned(corporation, year, worth));
            owned.keySet().retainAll(benefited);
            if (owned.keySet().stream().anyMatch(h -> anyFreezor(corporation, h, year))) {
                candidates.put(corporation.getId(), owned);
            }
        }
        if (candidates.isEmpty()) {
            return List.of();
        }
        var frozen = freezes.in(year, soFar.get()).frozen();
        var terms = new ArrayList<CorporateAttribution>();
        candidates.forEach((corporationId, owned) -> {
            var corporation = corporations.stream()
                    .filter(c -> c.getId().equals(corporationId))
                    .findFirst()
                    .orElseThrow();
            var shares = getRequired(frozen, corporationId);
            // A wasting freeze's payments redeem the preferred shares: dividends deemed by s. 84, which don't reduce
            // it;
            // a mixed one's only within the year's room, the rest dividends on the shares.
            boolean mixed = shares.payouts().mixed();
            Rate designatedShare = shares.payouts().redeemsShares() && !mixed ? Rate.ZERO : Rate.ONE;
            shares.frozen()
                    .forEach((freezor, part) -> term(TermInput.builder()
                                    .corporation(corporation)
                                    .transferor(freezor)
                                    .transfer(frozen(
                                            shares.year(),
                                            part,
                                            shares.redeemed().getOrDefault(freezor, Money.ZERO),
                                            year))
                                    .owned(owned)
                                    .designatedShare(designatedShare)
                                    .redeemable(mixed ? Freezes.room(shares, freezor, year, market) : null)
                                    .receivedPart(frozenPart(corporation, freezor, year))
                                    .year(year)
                                    .incomeYear(incomeYear)
                                    .build())
                            .ifPresent(terms::add));
        });
        return terms;
    }

    /**
     * A freezor's growth shares transferred for the preferred shares, excluded consideration, on the freeze's January 1
     * (s. 86), at their part of the frozen value; what the preferred shares were redeemed for in the years before,
     * together, received at the year before's end in exchange for them (s. 74.4(3)(a)(ii)).
     */
    private static CorporateAttributionRequest.Transfer frozen(Year frozenIn, Money part, Money redeemed, Year year) {
        var transfer = CorporateAttributionRequest.Transfer.builder()
                .date(frozenIn.atDay(1))
                .fairMarketValue(part)
                .consideration(Money.ZERO);
        if (redeemed.isPositive()) {
            transfer.exchanges(List.of(CorporateAttributionRequest.Receipt.builder()
                    .date(year.atDay(1).minusDays(1))
                    .fairMarketValue(redeemed)
                    .build()));
        }
        return transfer.build();
    }

    /**
     * Of the freezor's shares of the corporation, the part that's the preferred shares they received for their growth
     * shares on the freeze's day (s. 86): of each growth class they froze, those over what they hold of it (growth
     * shares received after the freeze, a trust's rollout, aren't frozen), from January 1 and each day the holders
     * change in the year; a class they didn't freeze none; of all their shares, the frozen over all. The freeze's new
     * shares aren't among them: nothing in the plan is paid on them.
     */
    private ReceivedPart frozenPart(Corporation corporation, PersonId freezor, Year year) {
        var freezeDay = corporation.findFreeze().orElseThrow().getYear().atDay(1);
        var frozen = new LinkedHashMap<ShareClassId, BigDecimal>();
        holdings(corporation, freezor, freezeDay).forEach(holding -> {
            if (ShareValues.isGrowth(corporation, holding)) {
                frozen.merge(holding.getShareClassId(), holding.getShares(), BigDecimal::add);
            }
        });
        var part = receivedPart(corporation, freezor, frozen, year, null);
        BigDecimal ownFrozen = frozen.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (ownFrozen.signum() <= 0) {
            return part;
        }
        var withFrozen = new LinkedHashMap<>(part.byClass());
        var onFrozen = new TreeMap<LocalDate, Rate>();
        for (var day : part.ofAll().keySet()) {
            BigDecimal heldFrozen = ownFrozen;
            Year dayYear = Year.from(day);
            for (var holder : shareholders.on(corporation, freezeDay)) {
                var other = holder.getHolderId().findPerson();
                if (other.isPresent()
                        && !other.get().equals(freezor)
                        && taxpayers.stream().anyMatch(t -> t.getId().equals(other.get()))
                        && !events.isAlive(other.get(), dayYear)
                        && InheritedShares.holderIn(events, other.get(), dayYear)
                                .equals(freezor)) {
                    for (var holding : holder.getHoldings()) {
                        if (ShareValues.isGrowth(corporation, holding)) {
                            heldFrozen = heldFrozen.add(holding.getShares());
                        }
                    }
                }
            }
            onFrozen.put(day, part(ownFrozen, heldFrozen));
        }
        withFrozen.put(Associations.FROZEN, onFrozen);
        return ReceivedPart.builder().byClass(withFrozen).ofAll(part.ofAll()).build();
    }

    /**
     * Of the transferor's shares of the corporation, the part that's those they received for the transfer
     * ({@code received}, by class): of each such class, those over what they hold of it (shares of it they receive
     * otherwise, a trust's rollout, aren't them), from January 1 and each day the holders change in the year; another
     * class none; of all their shares, the received over all. None on the days to {@code receivedOn}, the transfer's
     * day: shares held then aren't yet the ones received for it ((f): "received ... as consideration for the
     * transfer").
     */
    private ReceivedPart receivedPart(
            Corporation corporation,
            PersonId transferor,
            Map<ShareClassId, BigDecimal> received,
            Year year,
            @Nullable LocalDate receivedOn) {
        BigDecimal allReceived = received.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        var byClass = new LinkedHashMap<ShareClassId, NavigableMap<LocalDate, Rate>>();
        var ofAll = new TreeMap<LocalDate, Rate>();
        var days = new TreeSet<>(days(List.of(corporation), year));
        if (receivedOn != null && Year.from(receivedOn.plusDays(1)).equals(year)) {
            days.add(receivedOn.plusDays(1));
        }
        for (var day : days) {
            if (receivedOn != null && !day.isAfter(receivedOn)) {
                received.keySet()
                        .forEach(shareClass -> byClass.computeIfAbsent(shareClass, _ -> new TreeMap<>())
                                .put(day, Rate.ZERO));
                ofAll.put(day, Rate.ZERO);
                continue;
            }
            var held = new LinkedHashMap<ShareClassId, BigDecimal>();
            holdings(corporation, transferor, day)
                    .forEach(holding -> held.merge(holding.getShareClassId(), holding.getShares(), BigDecimal::add));
            received.forEach((shareClass, n) -> byClass.computeIfAbsent(shareClass, _ -> new TreeMap<>())
                    .put(day, part(n, held.getOrDefault(shareClass, BigDecimal.ZERO))));
            ofAll.put(day, part(allReceived, held.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)));
        }
        return ReceivedPart.builder().byClass(byClass).ofAll(ofAll).build();
    }

    private List<Corporation.Holding> holdings(Corporation corporation, PersonId person, LocalDate day) {
        return shareholders.on(corporation, day).stream()
                .filter(h -> h.getHolderId().findPerson().filter(person::equals).isPresent())
                .flatMap(h -> h.getHoldings().stream())
                .toList();
    }

    private static Rate part(BigDecimal frozen, BigDecimal held) {
        return held.signum() <= 0 ? Rate.ZERO : Rate.of(Ratio.of(frozen.min(held), held));
    }

    /** Those who own, directly or indirectly, any of the freeze's new shares on a day in the year it's in effect. */
    private Set<PersonId> newSharesOwners(
            Corporation corporation, Year year, Supplier<Optional<Associations.Worth>> worth) {
        var owners = new LinkedHashSet<PersonId>();
        for (var day : days(List.of(corporation), year)) {
            newShares(corporation, day)
                    .forEach((holder, n) -> owners(holder, corporation, day, Set.of(), worth)
                            .forEach((owner, part) -> {
                                if (part.times(Ratio.of(n)).isPositive()) {
                                    owners.add(owner);
                                }
                            }));
        }
        return owners;
    }

    private boolean anyFreezor(Corporation corporation, PersonId holder, Year year) {
        var freezeDay = corporation.findFreeze().orElseThrow().getYear().atDay(1);
        return shareholders.on(corporation, freezeDay).stream()
                .flatMap(s -> s.getHolderId().findPerson().stream())
                .filter(person -> taxpayers.stream().anyMatch(t -> t.getId().equals(person)))
                .anyMatch(freezor -> attributedBetween(holder, freezor, year.atDay(1), year));
    }

    /**
     * Each person's shares owned, directly or indirectly, of each class of the corporation (a freeze's new shares one)
     * and of each corporation related to it on the day that isn't a small business corporation, with the class's issued
     * shares, on January 1 and each day the holders of any of them or the relationships change in the year: s. 248(1)
     * "specified shareholder" asks what's owned "at any time in the year" of a corporation "that is related to the
     * corporation" then, and neither changes on other days. A person with none isn't in it.
     */
    private Map<PersonId, List<CorporateAttributionRequest.SharesOwned>> sharesOwned(
            Corporation corporation, Year year, Supplier<Optional<Associations.Worth>> worth) {
        var related = associations
                .in(year)
                .map(response -> response.corporations().get(corporation.getId()))
                .map(r -> corporations.stream()
                        .filter(c -> r.relatedCorporations().contains(c.getId())
                                && !c.getId().equals(corporation.getId())
                                && !c.isSmallBusinessCorporation())
                        .toList())
                .orElse(List.of());
        var days = days(Stream.concat(Stream.of(corporation), related.stream()).toList(), year);
        if (!related.isEmpty()) {
            days.addAll(relationshipChanges(year));
        }
        var owned = new LinkedHashMap<PersonId, List<CorporateAttributionRequest.SharesOwned>>();
        for (var day : days) {
            var held = new ArrayList<>(classes(corporation, day));
            relatedOn(corporation, related, day).forEach(r -> held.addAll(classes(r, day)));
            for (var shares : held) {
                BigDecimal issued = shares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
                if (issued.signum() <= 0) {
                    continue;
                }
                var byOwner = new LinkedHashMap<PersonId, Ratio>();
                shares.forEach((holder, n) -> owners(holder, corporation, day, Set.of(), worth)
                        .forEach((owner, part) -> byOwner.merge(owner, part.times(Ratio.of(n)), Ratio::plus)));
                byOwner.forEach((owner, n) -> {
                    if (n.isPositive()) {
                        owned.computeIfAbsent(owner, _ -> new ArrayList<>())
                                .add(CorporateAttributionRequest.SharesOwned.builder()
                                        .owned(n.decimal(OWNED))
                                        .issued(issued)
                                        .build());
                    }
                });
            }
        }
        return owned;
    }

    /** Those of the corporations related to it at a time in the year that are related to it on the day. */
    private List<Corporation> relatedOn(Corporation corporation, List<Corporation> related, LocalDate day) {
        if (related.isEmpty()) {
            return related;
        }
        var on = associations.relatedCorporationsOn(corporation.getId(), day);
        return related.stream().filter(c -> on.contains(c.getId())).toList();
    }

    /**
     * The days in the year a relationship of s. 251 may change: a union's, a separation's (its first day apart), a
     * divorce's, and the day after a spouse's death (one is related to another while both are alive on the day).
     */
    private List<LocalDate> relationshipChanges(Year year) {
        var days = new ArrayList<LocalDate>();
        for (var union : events.unions()) {
            days.add(union.date());
            events.findSeparation(union).ifPresent(days::add);
            events.findDivorce(union).ifPresent(days::add);
            Stream.of(union.first(), union.second())
                    .flatMap(p -> events.findDeath(p).stream())
                    .forEach(death -> days.add(death.plusDays(1)));
        }
        return days.stream().filter(day -> Year.from(day).equals(year)).toList();
    }

    /**
     * January 1 and each day in the year the holders of any of the corporations change: a change, and a holder's death
     * (at its day's end their heir holds, classes).
     */
    private SortedSet<LocalDate> days(List<Corporation> of, Year year) {
        var days = new TreeSet<LocalDate>();
        days.add(year.atDay(1));
        of.stream()
                .flatMap(c -> Stream.concat(
                        shareholders.changes(c).stream(), holderPersons(c).flatMap(p -> events.findDeath(p).stream())))
                .filter(day -> Year.from(day).equals(year))
                .forEach(days::add);
        return days;
    }

    /** The people among its holders as entered or subscribing for its freeze's new shares. */
    private static Stream<PersonId> holderPersons(Corporation c) {
        return Stream.concat(
                c.getShareholders().stream().flatMap(h -> h.getHolderId().findPerson().stream()),
                c.findFreeze().stream()
                        .flatMap(f -> f.getShareholders().stream())
                        .flatMap(h -> h.getHolderId().findPerson().stream()));
    }

    /**
     * The shares each party holds at the end of the day, by class: the plan's classes, and a freeze's new shares, a
     * class of their own, from the day it takes effect (the frozen shares stay under their growth class); a holder who
     * died by then, their heir's or their estate's (Associations.holderAtEndOf: s. 70(5)(b), "at the time of the death").
     */
    private List<Map<PartyId, BigDecimal>> classes(Corporation corporation, LocalDate day) {
        var byClass = new LinkedHashMap<ShareClassId, Map<PartyId, BigDecimal>>();
        shareholders
                .on(corporation, day)
                .forEach(h -> h.getHoldings()
                        .forEach(holding -> byClass.computeIfAbsent(
                                        holding.getShareClassId(), _ -> new LinkedHashMap<>())
                                .merge(
                                        associations.holderAtEndOf(h.getHolderId(), day),
                                        holding.getShares(),
                                        BigDecimal::add)));
        var classes = new ArrayList<Map<PartyId, BigDecimal>>(byClass.values());
        var newShares = newShares(corporation, day);
        if (!newShares.isEmpty()) {
            classes.add(newShares);
        }
        return classes;
    }

    /** A freeze's new shares by holder at the end of the day (classes), none before it takes effect. */
    private Map<PartyId, BigDecimal> newShares(Corporation corporation, LocalDate day) {
        var shares = new LinkedHashMap<PartyId, BigDecimal>();
        corporation
                .findFreeze()
                .filter(freeze -> !freeze.getYear().atDay(1).isAfter(day))
                .ifPresent(_ -> shareholders
                        .newShares(corporation, day)
                        .forEach((holder, h) ->
                                shares.merge(associations.holderAtEndOf(holder, day), h.getShares(), BigDecimal::add)));
        return shares;
    }

    @Builder(toBuilder = true)
    private record TermInput(
            Corporation corporation,
            PersonId transferor,
            CorporateAttributionRequest.@Nullable Transfer transfer,

            @SharedMutable("transient internal input read once by term")
            Map<PersonId, List<CorporateAttributionRequest.SharesOwned>> owned,

            Rate designatedShare,
            @Nullable Money redeemable,
            ReceivedPart receivedPart,
            Year year,
            IncomeYear incomeYear) {
        TermInput {
            requireNonNull(corporation);
            requireNonNull(transferor);
            requireNonNull(owned);
            requireNonNull(designatedShare);
            requireNonNull(receivedPart);
            requireNonNull(year);
            requireNonNull(incomeYear);
        }
    }

    /**
     * The year's term on a transfer, or a loan ({@code transfer} null, the household giving its advances and
     * repayments at the year end): none with the transferor dead, abroad all year, or none of the owners the rule may
     * reach after it (DesignatedPersons, a gate: the calculator works out who is a designated person on each day). A
     * transfer's shares are of one class ({@code onClass}): of the transferor's class dividends, only those on it count,
     * in the part of theirs of the class the transfer's shares are (s. 74.4(2)(f)); a dividend income of no class
     * counts in {@code designatedShare}.
     */
    private Optional<CorporateAttribution> term(TermInput input) {
        var corporation = input.corporation();
        var transferor = input.transferor();
        var transfer = input.transfer();
        var owned = input.owned();
        var designatedShare = input.designatedShare();
        var redeemable = input.redeemable();
        var receivedPart = input.receivedPart();
        var year = input.year();
        var incomeYear = input.incomeYear();
        if (!events.isAlive(transferor, year)) {
            return Optional.empty();
        }
        LocalDate after = transfer == null ? year.atDay(1) : transfer.getDate().plusDays(1);
        LocalDate from = after.isAfter(year.atDay(1)) ? after : year.atDay(1);
        // The owners a designated person in respect of the transferor on a day in the year from the transfer on.
        var designated = owned.keySet().stream()
                .filter(person -> attributedBetween(person, transferor, from, year))
                .toList();
        if (designated.isEmpty()) {
            return Optional.empty();
        }
        var splitByPerson = new LinkedHashMap<PersonId, List<CorporateAttributionRequest.Dividend>>();
        designated.forEach(person -> splitByPerson.put(person, new ArrayList<>()));
        var periods = resident(year, residents.nonResidentPeriodsIn(transferor, year)).stream()
                .flatMap(period -> rates.file().spans(period.first(), period.last()).stream()
                        .map(span -> CorporateAttributionRequest.Period.builder()
                                .startDate(span.start())
                                .endDate(span.end())
                                .prescribedRate(span.rate())
                                .build()))
                .toList();
        if (periods.isEmpty()) {
            return Optional.empty();
        }
        var fixed = new ArrayList<CorporateAttributionRequest.Dividend>();
        Money fixedPaid = Money.ZERO;
        for (var income : incomes) {
            Money amount = paidInYear(income, incomeYear);
            var taxable = income.findDividendType().filter(type -> type != DividendType.CAPITAL);
            if (!amount.isPositive()
                    || income.findPayerId().filter(corporation.getId()::equals).isEmpty()
                    || taxable.isEmpty()) {
                continue;
            }
            PersonId recipient = income.getPersonId();
            if (recipient.equals(transferor)) {
                Money onShares = onReceived(income, amount, receivedPart, incomeYear, year);
                fixed.add(dividend(onShares, taxable.get()));
                fixedPaid = fixedPaid.plus(onShares);
            } else if (designated.contains(recipient)) {
                addSplitDividends(input, income, amount, taxable.get(), getRequired(splitByPerson, recipient));
            }
        }
        dependantsSplitIncome(corporation, designated, year)
                .forEach((person, dividends) ->
                        getRequired(splitByPerson, person).addAll(dividends));
        var designatedPersons = new LinkedHashMap<PersonId, CorporateAttributionRequest.Person>();
        splitByPerson.forEach((person, split) -> designatedPersons.put(
                person, designatedPerson(person, transferor, getRequired(owned, person), year, split)));
        return Optional.of(CorporateAttribution.builder()
                .transferorId(transferor)
                .corporationId(corporation.getId())
                .periods(periods)
                .transfer(transfer)
                .designatedShare(designatedShare)
                .fixedDividends(fixed)
                .fixedPaid(fixedPaid)
                .redeemable(redeemable)
                .receivedPart(receivedPart)
                .designatedPersons(designatedPersons)
                .tables(rates.used())
                .build());
    }

    /**
     * Adds a designated person's split-income dividends for {@code income} (s. 74.4(2)(g)), checking TOSI status on
     * each payment's date (s. 120.4(1), (1.1)(c)(i)); falls back to {@link DefaultTosi#firstDayIn} when {@code
     * incomeYear} carries only a summary amount without dated payments.
     */
    private void addSplitDividends(
            TermInput input,
            Income income,
            Money amount,
            DividendType fallbackType,
            List<CorporateAttributionRequest.Dividend> target) {
        var payerFree = getRequired(tosiFree, input.corporation().getId());
        var incomeYear = input.incomeYear();
        var year = input.year();
        var incomeId = income.getId();
        var recipient = income.getPersonId();
        Money paid = Money.ZERO;
        Money eligibleSplit = Money.ZERO;
        Money nonEligibleSplit = Money.ZERO;
        for (var p : incomeYear.paidBeforeStart()) {
            if (incomeId.equals(p.incomeId())) {
                paid = paid.plus(p.gross());
                if (!payerFree.isFree(recipient, p.date())) {
                    switch (p.type()) {
                        case ELIGIBLE_DIVIDEND -> eligibleSplit = eligibleSplit.plus(p.gross());
                        case NON_ELIGIBLE_DIVIDEND -> nonEligibleSplit = nonEligibleSplit.plus(p.gross());
                        default -> {}
                    }
                }
            }
        }
        for (var p : incomeYear.payments()) {
            if (incomeId.equals(p.incomeId())) {
                paid = paid.plus(p.gross());
                if (!payerFree.isFree(recipient, p.date())) {
                    switch (p.type()) {
                        case ELIGIBLE_DIVIDEND -> eligibleSplit = eligibleSplit.plus(p.gross());
                        case NON_ELIGIBLE_DIVIDEND -> nonEligibleSplit = nonEligibleSplit.plus(p.gross());
                        default -> {}
                    }
                }
            }
        }
        if (paid.isPositive()) {
            if (eligibleSplit.isPositive()) {
                target.add(dividend(eligibleSplit, DividendType.ELIGIBLE));
            }
            if (nonEligibleSplit.isPositive()) {
                target.add(dividend(nonEligibleSplit, DividendType.NON_ELIGIBLE));
            }
        } else if (!payerFree.isFree(recipient, DefaultTosi.firstDayIn(income, year))) {
            target.add(dividend(amount, fallbackType));
        }
    }

    /** What the income paid in the year, before the plan's start too (s. 74.4(2)(f), (g): received in the year). */
    private static Money paidInYear(Income income, IncomeYear incomeYear) {
        return incomeYear
                .income()
                .getOrDefault(income.getId(), Money.ZERO)
                .plus(incomeYear.paidBeforeStart().stream()
                        .filter(p -> income.getId().equals(p.incomeId()))
                        .map(IncomePayment::gross)
                        .collect(Money.summing()));
    }

    private static List<IncomePayment> paymentsInYear(IncomeYear incomeYear) {
        if (incomeYear.paidBeforeStart().isEmpty()) {
            return incomeYear.payments();
        }
        var payments = new ArrayList<>(incomeYear.paidBeforeStart());
        payments.addAll(incomeYear.payments());
        return payments;
    }

    /** A transferor's dividend income's part on the shares received for it: each payment's on its day, on its class. */
    private Money onReceived(Income income, Money amount, ReceivedPart receivedPart, IncomeYear incomeYear, Year year) {
        var paidOn = incomeClasses.get(income.getId());
        Money paid = Money.ZERO;
        Money onFrozen = Money.ZERO;
        for (var payment : paymentsInYear(incomeYear)) {
            if (income.getId().equals(payment.incomeId())) {
                paid = paid.plus(payment.gross());
                onFrozen = onFrozen.plus(payment.gross()
                        .times(receivedPart.on(paidOn, payment.date()))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            }
        }
        return paid.isPositive()
                ? amount.proRata(onFrozen, paid).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                : amount.times(receivedPart.on(paidOn, year.atDay(1))).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * The periods of the year throughout which the transferor is resident in Canada (s. 74.4(2)(b)), each cut where it
     * changes.
     */
    private static List<DesignatedPersons.Span> resident(Year year, List<DatePeriod> abroad) {
        LocalDate first = year.atDay(1);
        LocalDate last = Years.lastDay(year);
        var cuts = new TreeSet<LocalDate>();
        cuts.add(first);
        abroad.forEach(period -> {
            cuts.add(period.getFrom());
            cuts.add(period.getTo());
        });
        var periods = new ArrayList<DesignatedPersons.Span>();
        for (LocalDate start : cuts.subSet(first, true, last, true)) {
            LocalDate next = cuts.higher(start);
            LocalDate end = next == null || next.isAfter(last) ? last : next.minusDays(1);
            boolean resident = abroad.stream()
                    .noneMatch(p -> !p.getFrom().isAfter(start) && p.getTo().isAfter(start));
            if (resident) {
                periods.add(
                        DesignatedPersons.Span.builder().first(start).last(end).build());
            }
        }
        return periods;
    }

    /**
     * A designated dependant's split-income dividends from the corporation in the year (s. 74.4(2)(g)).
     */
    private Map<PersonId, List<CorporateAttributionRequest.Dividend>> dependantsSplitIncome(
            Corporation corporation, List<PersonId> designated, Year year) {
        var free = getRequired(tosiFree, corporation.getId());
        var split = new LinkedHashMap<PersonId, List<CorporateAttributionRequest.Dividend>>();
        for (var paid : toDependants) {
            if (!Year.from(paid.date()).equals(year)
                    || !paid.corporationId().equals(corporation.getId())
                    || !designated.contains(paid.personId())
                    || free.isFree(paid.personId(), paid.date())) {
                continue;
            }
            var theirs = split.computeIfAbsent(paid.personId(), _ -> new ArrayList<>());
            if (paid.type() != DividendType.CAPITAL) {
                theirs.add(dividend(paid.amount(), paid.type()));
            }
        }
        return split;
    }

    /**
     * An owner's facts for "designated person" (s. 74.5(5), (4)): their birth date, the days they're the transferor's
     * spouse or common-law partner and those the transferor lives apart from them on a breakdown (the plan's people
     * are one household, none dealing with another at arm's length); for "specified individual" (s. 120.4(1)): their
     * residence in Canada at the end of the year (or immediately before their death in it) and their parents' at any
     * time in it, as the plan gives them.
     */
    private CorporateAttributionRequest.Person designatedPerson(
            PersonId person,
            PersonId transferor,
            List<CorporateAttributionRequest.SharesOwned> owned,
            Year year,
            List<CorporateAttributionRequest.Dividend> split) {
        LocalDate died = events.isAliveAfter(person, Years.lastDay(year)) ? null : events.getDeath(person);
        return CorporateAttributionRequest.Person.builder()
                .id(person)
                .sharesOwned(owned)
                .birthDate(birthDate(person))
                .spousePeriods(
                        DesignatedPersons.dates(DesignatedPersons.spousePeriods(person, transferor, year, events)))
                .livingApartPeriods(
                        DesignatedPersons.dates(DesignatedPersons.livingApartPeriods(person, transferor, year, events)))
                .notResidentInCanada(!residents.atEnd(person, year, died))
                .noParentResidentInCanada(residents.noParentAtAnyTimeIn(person, year))
                .splitIncomeDividends(split)
                .build();
    }

    /**
     * Whether the person is, on a day from {@code from} to the year's end, a designated person in respect of the
     * individual in whom s. 74.4(2) includes an amount: the calculator's test ({@link Designation}) on the facts the
     * request sends.
     */
    private boolean attributedBetween(PersonId person, PersonId individual, LocalDate from, Year year) {
        return !person.equals(individual)
                && Designation.attributedBetween(
                        DesignatedPersons.facts(person, individual, year, events, birthDate(person)),
                        from,
                        Years.lastDay(year),
                        designatedPersonUnderAge);
    }

    private LocalDate birthDate(PersonId person) {
        return Optional.ofNullable(birthDates.get(person))
                .or(() -> taxpayers.stream()
                        .filter(t -> t.getId().equals(person))
                        .map(Taxpayer::getBirthDate)
                        .findFirst())
                .or(() -> events.findBirthDate(person))
                .orElseThrow(() -> new IllegalStateException("No birth date for " + person));
    }

    private static CorporateAttributionRequest.Dividend dividend(Money amount, DividendType type) {
        return CorporateAttributionRequest.Dividend.builder()
                .amount(amount)
                .type(type)
                .build();
    }

    /**
     * Who owns a holder's shares, and the part of them each owns, directly or indirectly (s. 248(1) "specified
     * shareholder"): a person all their own; a deceased's estate's, each heir of it in the plan their fixed interest
     * under the will ((b), alike: LifeEvents.estateHeirs); a trust's, trustOwners; a corporation's, its own owners' in the part
     * the value of their shares of it is of all its issued shares' on the day (s. 256(1.2)(d), as the definition's (b)
     * and (c) weigh by value), none through one already passed through ({@code through}).
     */
    private Map<PersonId, Ratio> owners(
            PartyId holder,
            Corporation corporation,
            LocalDate day,
            Set<CorporationId> through,
            Supplier<Optional<Associations.Worth>> worth) {
        var person = holder.findPerson();
        if (person.isPresent()) {
            return Map.of(person.get(), Ratio.ONE);
        }
        var estate = holder.findTrust().flatMap(associations::deceasedOf);
        if (estate.isPresent()) {
            var heirs = events.estateHeirs(estate.get());
            var owners = new LinkedHashMap<PersonId, Ratio>();
            heirs.forEach(heir -> owners.put(heir, Ratio.of(1, heirs.size())));
            return owners;
        }
        var trust = holder.findTrust()
                .flatMap(id -> trusts.stream().filter(t -> t.getId().equals(id)).findFirst());
        if (trust.isPresent()) {
            return trustOwners(trust.get(), corporation, day, through, worth);
        }
        var holding = holder.findCorporation()
                .filter(id -> !through.contains(id))
                .flatMap(id ->
                        corporations.stream().filter(c -> c.getId().equals(id)).findFirst());
        if (holding.isEmpty()) {
            return Map.of();
        }
        var passed = new HashSet<>(through);
        passed.add(holding.get().getId());
        var owners = new LinkedHashMap<PersonId, Ratio>();
        valueParts(holding.get(), day, worth)
                .forEach((h, part) -> owners(h, corporation, day, passed, worth)
                        .forEach((owner, theirs) -> owners.merge(owner, part.times(theirs), Ratio::plus)));
        return owners;
    }

    /**
     * A trust's: each of its beneficiaries is deemed to own all its shares ((e): every plan trust's beneficiaries'
     * shares depend on the trustees' discretion), a corporate one's owners as a holding corporation's (its part by
     * value). A person s. 74.4(4) takes out isn't one: the trust's terms bar them from its income and capital while a
     * designated person ((b); TrustPayouts pays them nothing meanwhile, (c)) and their only interest in the corporation
     * is through it ((a): holdsOtherwise). A corporate beneficiary's owners never are: their interest is in the
     * corporate beneficiary, no beneficial interest in the trust (s. 248(25)(a) reaches through trusts and
     * partnerships alone), and the deed bars persons alone (docs/model/corporate-attribution.md). Owned through the
     * trust and through a corporate beneficiary of it, the same shares are owned once: the larger part.
     */
    private Map<PersonId, Ratio> trustOwners(
            Trust trust,
            Corporation corporation,
            LocalDate day,
            Set<CorporationId> through,
            Supplier<Optional<Associations.Worth>> worth) {
        var owners = new LinkedHashMap<PersonId, Ratio>();
        for (var b : trust.getBeneficiaries()) {
            switch (b.getBeneficiaryId()) {
                case PersonId person -> {
                    if (!trust.isDesignatedPersonsExcluded()
                            || holdsOtherwise(trust, corporation, person, day, through, worth)) {
                        owners.merge(person, Ratio.ONE, Ratio::max);
                    }
                }
                case CorporationId beneficiary ->
                    owners(beneficiary, corporation, day, through, worth)
                            .forEach((owner, part) -> owners.merge(owner, part, Ratio::max));
                case TrustId _, UnresolvedId _ -> {}
            }
        }
        return owners;
    }

    /**
     * An interest in the corporation other than through the trust (s. 74.4(4)(a): "the only interest"): a share of its
     * own, or one owned through another corporation, a holder of its shares on the day or a corporate beneficiary of
     * the trust deemed to own the trust's ((e)), none through one already passed through.
     */
    private boolean holdsOtherwise(
            Trust trust,
            Corporation corporation,
            PersonId person,
            LocalDate day,
            Set<CorporationId> through,
            Supplier<Optional<Associations.Worth>> worth) {
        if (holdsDirectly(corporation, person, day)) {
            return true;
        }
        var beneficiaries = trust.getBeneficiaries().stream().map(Trust.Beneficiary::getBeneficiaryId);
        return Stream.concat(holdersOn(corporation, day), beneficiaries)
                .flatMap(party -> party.findCorporation().stream())
                .filter(c -> !through.contains(c))
                .distinct()
                .anyMatch(c -> owners(c, corporation, day, through, worth)
                        .getOrDefault(person, Ratio.ZERO)
                        .isPositive());
    }

    /**
     * Each holder's part of the value of all the corporation's issued shares on the day: where a class is worth more
     * or less than another share (a fixed-value class, a freeze's frozen shares: Associations.valued), each class at
     * its value per share at the year before's end, the first year's at the opening (Associations' values, a freeze's
     * frozen shares a class of their own); else, or where all its shares are worth nothing, every share alike, its
     * part of the shares (Conventions).
     */
    private Map<PartyId, Ratio> valueParts(
            Corporation holding, LocalDate day, Supplier<Optional<Associations.Worth>> worth) {
        var parts = new LinkedHashMap<PartyId, Ratio>();
        if (Associations.valued(holding, Year.from(day))) {
            var held = worth.get()
                    .map(w -> associations.shareholdingsOn(holding.getId(), day, w))
                    .orElseGet(() -> associations.shareholdingsOn(holding.getId(), day));
            if (held.isPresent() && byValue(held.get(), parts)) {
                return parts;
            }
        }
        var held = new LinkedHashMap<PartyId, BigDecimal>();
        classes(holding, day).forEach(shares -> shares.forEach((h, n) -> held.merge(h, n, BigDecimal::add)));
        BigDecimal issued = held.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (issued.signum() > 0) {
            held.forEach((h, n) -> parts.put(h, Ratio.of(n, issued)));
        }
        return parts;
    }

    /** False, and no parts, where all its shares are worth nothing: then every share alike. */
    private static boolean byValue(Shareholdings shares, Map<PartyId, Ratio> parts) {
        var perShare = new HashMap<ShareClassId, Ratio>();
        Ratio total = Ratio.ZERO;
        for (var k : shares.getShareClasses()) {
            Ratio value = Ratio.of(k.getFairMarketValuePerShare().value());
            perShare.put(k.getId(), value);
            total = total.plus(value.times(Ratio.of(k.getIssuedShares())));
        }
        if (!total.isPositive()) {
            return false;
        }
        for (var h : shares.getShareholders()) {
            Ratio value = getRequired(perShare, h.getShareClassId()).times(Ratio.of(h.getShares()));
            parts.merge(h.getHolderId(), value.dividedBy(total), Ratio::plus);
        }
        return true;
    }

    /**
     * A share of its own on the day, among its shareholders or the freeze's new ones (s. 74.4(4)(a): "the only
     * interest").
     */
    private boolean holdsDirectly(Corporation corporation, PersonId person, LocalDate day) {
        return holdersOn(corporation, day)
                .anyMatch(holder -> holder.findPerson().filter(person::equals).isPresent());
    }

    /**
     * The holders of the corporation's shares at the end of the day: its shareholders on the day and its freeze's new
     * shares once in effect, each resolved for a holder who died by then (Associations.holderAtEndOf).
     */
    private Stream<PartyId> holdersOn(Corporation corporation, LocalDate day) {
        return Stream.concat(
                shareholders.on(corporation, day).stream().map(h -> associations.holderAtEndOf(h.getHolderId(), day)),
                newShares(corporation, day).keySet().stream());
    }
}
