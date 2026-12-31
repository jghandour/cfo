package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.account.AtDeath;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;

/**
 * Held alone, an account passes to a spouse who outlives the year; held jointly, to the other owner if they outlive the
 * year (survivorship). Either way the account is the heir's alone once the year is done (its income and gains of the
 * year stay the owners'). With no one to pass to, it stays in the estate. A non-registered account's holdings are
 * disposed of as the property at death calculator has it (DeathDispositions): the deceased's interest in each at its
 * cost to a spouse (s. 70(6)), else deemed sold at its value, the gain theirs (s. 70(5)); with no heir, every dying
 * owner's interest is, each at their own cost.
 * <p>
 * A TFSA passes to a spouse who outlives the year (the calculator's successor holder), tax-free and without using their
 * room: as its successor holder, or as its beneficiary making an exempt contribution of its value to their own TFSA
 * (RC240), which ends the same with a death at the year's end and nothing earned before it's paid. With no surviving
 * spouse it stays in the estate, untaxed (growth after the death would be taxable, but the plan ends at the last
 * death).
 */
final class AccountsAtDeath {

    @Builder(toBuilder = true)
    record Inheritance(PersonId heir, Rate rolledOver) {

        Inheritance {
            requireNonNull(heir);
            requireNonNull(rolledOver);
        }
    }

    @Builder(toBuilder = true)
    record Result(Map<AccountId, Inheritance> inheritances, Map<PersonId, Money> fhsaToEstate) {

        Result {
            inheritances = unmodifiableMap(new LinkedHashMap<>(inheritances));
            fhsaToEstate = unmodifiableMap(new LinkedHashMap<>(fhsaToEstate));
        }
    }

    Result run(DeathDispositions dispositions, YearContext context, YearBooks books, LocalDate date) {
        poolDeceasedSecurities(context, books);
        var inheritances = new LinkedHashMap<AccountId, Inheritance>();
        var fhsaToEstate = new LinkedHashMap<PersonId, Money>();
        Year year = context.year();
        var events = context.events();
        for (var ledger : books.ledgers()) {
            var account = ledger.account();
            switch (account.atDeath()) {
                case SUCCESSOR_HOLDER -> {
                    if (events.diesIn(ledger.ownerId(), year)) {
                        successor(dispositions, context, books, ledger, date, fhsaToEstate)
                                .ifPresent(to -> inheritances.put(account.getId(), to));
                    }
                }
                // DeathRollovers moves or taxes them.
                case ROLLED_OVER -> {}
                // Cash: no gain to dispose of, it passes as held.
                case PASSES ->
                    heir(ledger, events, year)
                            .ifPresent(heir -> inheritances.put(
                                    account.getId(),
                                    Inheritance.builder()
                                            .heir(heir)
                                            .rolledOver(rolledOverShare(ledger, events, year, heir))
                                            .build()));
                case DEEMED_SOLD ->
                    deemedSold(dispositions, context, books, ledger, date)
                            .ifPresent(to -> inheritances.put(account.getId(), to));
            }
        }
        return Result.builder()
                .inheritances(inheritances)
                .fhsaToEstate(fhsaToEstate)
                .build();
    }

    /**
     * Averages identical securities across each dying owner's taxable accounts before death dispositions (ITA ss. 47(1),
     * 70(5), 70(6.2)).
     */
    private static void poolDeceasedSecurities(YearContext context, YearBooks books) {
        Year year = context.year();
        var events = context.events();
        var pooled = new HashSet<PersonId>();
        for (var ledger : books.ledgers()) {
            var account = ledger.account();
            if (account.atDeath() != AtDeath.DEEMED_SOLD
                    || ledger.findPortfolio().filter(Portfolio::holdsSecurities).isEmpty()) {
                continue;
            }
            for (var holder : account.holderShares().keySet()) {
                if (events.diesIn(holder, year) && pooled.add(holder)) {
                    books.averageIdentical(holder);
                }
            }
        }
    }

    /**
     * A TFSA's or FHSA's spouse who outlives the year takes it on as its successor holder, as the calculator has it.
     * An FHSA with no successor holder (ITA s. 146.6(14)) is sent to the calculator too: its distribution is taxed on
     * a living named beneficiary's T1 (line 12906), or on the estate's T3 (line 12) where the estate takes it.
     */
    private static Optional<Inheritance> successor(
            DeathDispositions dispositions,
            YearContext context,
            YearBooks books,
            HouseholdLedger ledger,
            LocalDate date,
            Map<PersonId, Money> fhsaToEstate) {
        PersonId owner = ledger.ownerId();
        var account = ledger.account();
        boolean isFhsa = account.findRoom().filter(r -> r.isFhsa()).isPresent();
        Year year = context.year();
        var events = context.events();
        Money value = ledger.balance().atLeastZero();
        var holding = DeathDispositions.Holding.builder()
                .value(value)
                .cost(Money.ZERO)
                .share(Rate.ONE)
                .build();
        var namedBeneficiary = account.findBeneficiaryId();
        Optional<Inheritance> spouseSuccessor = namedBeneficiary.isPresent()
                ? events.findSpouseAtDeath(owner, year)
                        .filter(namedBeneficiary.get()::equals)
                        .filter(p -> events.isAlive(p, year.plusYears(1)))
                        .map(spouse -> Inheritance.builder()
                                .heir(spouse)
                                .rolledOver(Rate.ONE)
                                .build())
                : toSpouse(events, owner, year, account.getPassesBy());
        if (isFhsa && spouseSuccessor.isPresent()) {
            LocalDate deathDate = events.getDeath(owner);
            var spouse = context.timeline().getPerson(spouseSuccessor.get().heir());
            boolean qualifying = ResidenceInCanada.of(spouse).residentImmediatelyBefore(deathDate)
                    && books.room().isQualifyingFhsaSuccessorAge(spouse.getBirthDate(), deathDate);
            if (!qualifying) {
                spouseSuccessor = Optional.empty();
            }
        }
        if (spouseSuccessor.isPresent()) {
            var sold = dispositions.account(
                    RegisteredPlansAtDeath.death(context, owner, true),
                    DeathDispositions.Held.builder()
                            .id(account.getId().value())
                            .tfsa(!isFhsa)
                            .fhsa(isFhsa)
                            .toSpouse(true)
                            .holdings(List.of(holding))
                            .build());
            return sold.rolledOver() ? spouseSuccessor : Optional.empty();
        }
        if (!isFhsa || !value.isPositive()) {
            return Optional.empty();
        }
        var livingBeneficiary = namedBeneficiary.filter(ben -> isLivingBeneficiary(context, books, ben, year));
        if (livingBeneficiary.isPresent()) {
            PersonId benId = livingBeneficiary.get();
            var child = books.findDependant(benId)
                    .filter(d -> d.getType() == Dependant.Type.CHILD
                            && !d.getBirthDate().isAfter(events.getDeath(owner)));
            List<DeathDispositions.Child> children = child.map(c -> List.of(DeathDispositions.Child.builder()
                            .id(c.getId().value())
                            .birthDate(c.getBirthDate())
                            .infirm(c.isInfirmIn(year))
                            .previousYearIncome(Money.ZERO)
                            .build()))
                    .orElse(List.of());
            var sold = dispositions.account(
                    RegisteredPlansAtDeath.death(context, owner, false, children),
                    DeathDispositions.Held.builder()
                            .id(account.getId().value())
                            .tfsa(false)
                            .fhsa(true)
                            .toSpouse(false)
                            .childBeneficiaryId(
                                    child.map(c -> c.getId().value()).orElse(null))
                            .holdings(List.of(holding))
                            .build());
            Money distribution = sold.fhsaBeneficiaryDistribution().min(value);
            if (distribution.isPositive()) {
                books.taxAtDeathToBeneficiary(ledger, distribution, date, benId, false);
            }
            return Optional.empty();
        }
        var sold = dispositions.account(
                RegisteredPlansAtDeath.death(context, owner, false),
                DeathDispositions.Held.builder()
                        .id(account.getId().value())
                        .tfsa(false)
                        .fhsa(true)
                        .toSpouse(false)
                        .holdings(List.of(holding))
                        .build());
        if (sold.fhsaBeneficiaryDistribution().isPositive()) {
            fhsaToEstate.merge(owner, sold.fhsaBeneficiaryDistribution(), Money::plus);
        }
        return Optional.empty();
    }

    private static boolean isLivingBeneficiary(YearContext context, YearBooks books, PersonId id, Year year) {
        var dep = books.findDependant(id);
        if (dep.isPresent()) {
            return dep.get().isAliveIn(year) && !dep.get().getBirthDate().isAfter(Years.lastDay(year));
        }
        return context.events().isAlive(id, year.plusYears(1));
    }

    /**
     * Each deceased owner's interest disposed of as the property at death calculator has it: to an heir who is their
     * spouse at its cost (s. 70(6)), otherwise deemed sold at its value (s. 70(5)), the gain theirs; with no heir, every
     * dying owner's interest is, each at their own cost.
     */
    private static Optional<Inheritance> deemedSold(
            DeathDispositions dispositions,
            YearContext context,
            YearBooks books,
            HouseholdLedger ledger,
            LocalDate date) {
        var events = context.events();
        Year year = context.year();
        var shares = ledger.account().holderShares();
        var dying = shares.keySet().stream().filter(p -> events.diesIn(p, year)).toList();
        if (dying.isEmpty()) {
            return Optional.empty();
        }
        var heir = heir(ledger, events, year);
        boolean joint = shares.size() > 1;
        if (heir.isEmpty()) {
            List<Money> gains = List.of();
            for (var deceased : dying) {
                var sold = dispose(dispositions, context, ledger, deceased, false, joint);
                gains = gains.isEmpty() ? sold.gains() : plus(gains, sold.gains());
            }
            books.taxAsSoldAtDeath(ledger, gains, date);
            for (var deceased : dying) {
                passesAtDeath(books, ledger, deceased, TrustId.estateOf(deceased), date);
            }
            return Optional.empty();
        }
        // An heir means one holder alone dies in the year (heir: both dying leaves none), so the dying are one.
        PersonId deceased = dying.getFirst();
        boolean toSpouse = events.findSpouseAtDeath(deceased, year)
                .filter(heir.get()::equals)
                .isPresent();
        var sold = dispose(dispositions, context, ledger, deceased, toSpouse, joint);
        Rate share = getRequired(shares, deceased);
        if (sold.soldWhole()) {
            if (joint) {
                books.taxShareAsSoldAtDeath(ledger, share, deceased, sold.gains(), date);
            } else {
                books.taxAsSoldAtDeath(ledger, sold.gains(), date);
            }
        } else if (sold.soldInPart()) {
            books.taxPartsAsSoldAtDeath(ledger, deceased, sold.sold(), sold.gains(), date);
        }
        passesAtDeath(books, ledger, deceased, heir.get(), date);
        return Optional.of(Inheritance.builder()
                .heir(heir.get())
                .rolledOver(
                        sold.soldInPart()
                                ? rolledOverInPart(ledger.portfolio(), joint ? share : Rate.ONE, sold.sold())
                                : sold.rolledOver() ? (joint ? share : Rate.ONE) : Rate.ZERO)
                .build());
    }

    /** Of the account's value, the deceased's interest in each holding that wasn't deemed sold: rolled over at cost. */
    private static Rate rolledOverInPart(Portfolio portfolio, Rate share, List<Rate> sold) {
        Money rolled = Money.ZERO;
        for (int i = 0; i < sold.size(); i++) {
            rolled = rolled.plus(portfolio
                    .valueAt(i)
                    .times(share.times(sold.get(i).complement()))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
        Money value = portfolio.value();
        return value.isPositive() ? rolled.shareOf(value) : Rate.ZERO;
    }

    private static Rate elected(Investment investment) {
        return investment.findElectedOutOfSpousalRolloverShare().orElse(Rate.ZERO);
    }

    /**
     * The deceased's interest in each holding: their share of its value and cost, or, a joint owner who keeps costs of
     * their own, that interest itself at their own cost.
     */
    private static DeathDispositions.Sold dispose(
            DeathDispositions dispositions,
            YearContext context,
            HouseholdLedger ledger,
            PersonId deceased,
            boolean toSpouse,
            boolean ownInterest) {
        var portfolio = ledger.portfolio();
        Rate share = getRequired(ledger.account().holderShares(), deceased);
        var costs = ownInterest ? ledger.findOwnerCosts() : Optional.<OwnerCosts>empty();
        int size = portfolio.investments().size();
        var holdings = new ArrayList<DeathDispositions.Holding>(size);
        for (int i = 0; i < size; i++) {
            if (portfolio.isCashAt(i)) {
                continue;
            }
            int holding = i;
            Rate elected = elected(portfolio.investments().get(holding));
            holdings.add(costs.map(c -> DeathDispositions.Holding.builder()
                            .value(portfolio
                                    .valueAt(holding)
                                    .times(share)
                                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                            .cost(c.costAt(deceased, holding))
                            .share(Rate.ONE)
                            .elected(elected)
                            .build())
                    .orElseGet(() -> DeathDispositions.Holding.builder()
                            .value(portfolio.valueAt(holding))
                            .cost(portfolio.costBaseAt(holding))
                            .share(share)
                            .elected(elected)
                            .build()));
        }
        if (holdings.isEmpty()) {
            return DeathDispositions.Sold.builder()
                    .rolledOver(toSpouse)
                    .gains(Collections.nCopies(size, Money.ZERO))
                    .sold(Collections.nCopies(size, Rate.ZERO))
                    .build();
        }
        var raw = dispositions.account(
                RegisteredPlansAtDeath.death(context, deceased, toSpouse),
                DeathDispositions.Held.builder()
                        .id(ledger.account().getId().value())
                        .tfsa(false)
                        .toSpouse(toSpouse)
                        .holdings(holdings)
                        .build());
        if (holdings.size() == size) {
            return raw;
        }
        var gains = new ArrayList<Money>(size);
        var sold = new ArrayList<Rate>(raw.sold().isEmpty() ? 0 : size);
        int next = 0;
        for (int i = 0; i < size; i++) {
            if (portfolio.isCashAt(i)) {
                gains.add(Money.ZERO);
                if (!raw.sold().isEmpty()) {
                    sold.add(Rate.ZERO);
                }
            } else {
                gains.add(raw.gains().get(next));
                if (!raw.sold().isEmpty()) {
                    sold.add(raw.sold().get(next));
                }
                next++;
            }
        }
        return raw.toBuilder().gains(gains).sold(sold).build();
    }

    /** Whoever takes the deceased's part acquires what it holds at the death (s. 70(5)(b), 70(6)(d)). */
    private static void passesAtDeath(
            YearBooks books, HouseholdLedger ledger, PersonId deceased, PartyId taker, LocalDate date) {
        if (ledger.account().taxesGains()) {
            ledger.findPortfolio()
                    .ifPresent(portfolio ->
                            books.booked().passesAtDeath(ledger.account().getId(), portfolio, deceased, taker, date));
        }
    }

    private static List<Money> plus(List<Money> a, List<Money> b) {
        var sum = new ArrayList<Money>();
        for (int i = 0; i < a.size(); i++) {
            sum.add(a.get(i).plus(b.get(i)));
        }
        return sum;
    }

    /**
     * Who takes the account: held jointly, the other owner where only one dies and the other outlives the year
     * (survivorship); held alone, a spouse who outlives the year and takes it as it passes (by the will or a designation).
     */
    private static Optional<PersonId> heir(HouseholdLedger ledger, LifeEvents events, Year year) {
        PersonId owner = ledger.ownerId();
        var coOwner = ledger.account().findCoOwnerId();
        if (coOwner.isEmpty()) {
            return events.diesIn(owner, year)
                    ? toSpouse(events, owner, year, ledger.account().getPassesBy())
                            .map(Inheritance::heir)
                    : Optional.empty();
        }
        boolean ownerDies = events.diesIn(owner, year);
        boolean coOwnerDies = events.diesIn(coOwner.get(), year);
        if (ownerDies == coOwnerDies) {
            return Optional.empty();
        }
        PersonId survivor = ownerDies ? coOwner.get() : owner;
        return events.isAlive(survivor, year.plusYears(1)) ? Optional.of(survivor) : Optional.empty();
    }

    /** A cash account's: the deceased's share where it passes to their spouse, the whole held alone. */
    private static Rate rolledOverShare(HouseholdLedger ledger, LifeEvents events, Year year, PersonId heir) {
        var shares = ledger.account().holderShares();
        if (shares.size() == 1) {
            return Rate.ONE;
        }
        PersonId deceased = shares.keySet().stream()
                .filter(p -> events.diesIn(p, year))
                .findFirst()
                .orElseThrow();
        return events.findSpouseAtDeath(deceased, year).filter(heir::equals).isPresent()
                ? getRequired(shares, deceased)
                : Rate.ZERO;
    }

    /**
     * An account they held alone (theirs from the start or inherited) goes by its passesBy; their share of a joint one
     * passes outside the estate to an owner who outlives the year (survivorship), else by its passesBy. A death benefit
     * paid into it on or after the death to a named beneficiary is theirs, never the deceased's, so no part of the
     * estate; one paid to the insured's own estate is.
     */
    Map<PersonId, EstateAssets> estates(YearContext context, YearBooks books) {
        var estates = new LinkedHashMap<PersonId, List<EstateAssets.Asset>>();
        Year year = context.year();
        var events = context.events();
        for (var ledger : books.ledgers()) {
            var account = ledger.account();
            var holders = account.holderShares();
            boolean survivor = holders.keySet().stream().anyMatch(p -> events.isAlive(p, year.plusYears(1)));
            holders.forEach((person, share) -> {
                if (events.diesIn(person, year)) {
                    PassesBy passesBy =
                            holders.size() > 1 && survivor ? PassesBy.OUTSIDE_ESTATE : account.getPassesBy();
                    Money held = ledger.balance()
                            .minus(books.booked()
                                    .deathBenefitsToOthers(account.getId(), person, events.getDeath(person)));
                    estates.computeIfAbsent(person, _ -> new ArrayList<>())
                            .add(EstateAssets.OfAccount.builder()
                                    .name(account.displayName())
                                    .type(account.getType())
                                    .passesBy(passesBy)
                                    .value(held.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                                    .build());
                }
            });
        }
        var assets = new LinkedHashMap<PersonId, EstateAssets>();
        estates.forEach((person, held) ->
                assets.put(person, EstateAssets.builder().assets(held).build()));
        return assets;
    }

    void passOn(YearBooks books, Map<AccountId, Inheritance> inheritances) {
        inheritances.forEach((id, inheritance) -> books.ledger(id).passTo(inheritance.heir()));
    }

    private static Optional<Inheritance> toSpouse(LifeEvents events, PersonId owner, Year year, PassesBy passesBy) {
        return events.findSpouseTaking(owner, year, passesBy)
                .filter(p -> events.isAlive(p, year.plusYears(1)))
                .map(spouse ->
                        Inheritance.builder().heir(spouse).rolledOver(Rate.ONE).build());
    }
}
