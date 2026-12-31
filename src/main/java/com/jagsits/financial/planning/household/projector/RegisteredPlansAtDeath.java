package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.AtDeath;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The year's deaths' RRSPs, RRIFs, LIRAs and LIFs, each with a balance, put to the property at death calculator
 * (DeathDispositions), one death at a time: each plan paid to a surviving spouse or named child beneficiary, else to
 * the estate; a spouse or infirm financially dependent child transferring what they may into the RRSP or RRIF of theirs
 * the plan ranks first to take a rollover, where they have one (the plan's choice).
 */
final class RegisteredPlansAtDeath {

    /**
     * @param spouse   the surviving spouse it's paid to, if any
     * @param child    the named child beneficiary it's paid to, if any
     * @param transfer the spouse's or infirm child's RRSP/RRIF that takes what they may transfer, if any
     */
    @Builder(toBuilder = true)
    record Disposed(
            HouseholdLedger ledger,
            @Nullable PersonId spouse,
            @Nullable PersonId child,
            @Nullable HouseholdLedger transfer,
            DeathDispositions.Paid paid) {

        Disposed {
            requireNonNull(ledger);
            requireNonNull(paid);
        }

        Optional<PersonId> findSpouse() {
            return Optional.ofNullable(spouse);
        }

        Optional<PersonId> findChild() {
            return Optional.ofNullable(child);
        }

        Optional<HouseholdLedger> findTransfer() {
            return Optional.ofNullable(transfer);
        }
    }

    List<Disposed> dispose(DeathDispositions dispositions, YearContext context, YearBooks books) {
        Year year = context.year();
        var events = context.events();
        var held = new LinkedHashMap<PersonId, List<Disposed.DisposedBuilder>>();
        var asked = new LinkedHashMap<PersonId, List<DeathDispositions.Plan>>();
        var childrenByOwner = new LinkedHashMap<PersonId, Map<PersonId, DeathDispositions.Child>>();
        for (var ledger : books.ledgers()) {
            var account = ledger.account();
            PersonId owner = account.getOwnerId();
            if (account.atDeath() != AtDeath.ROLLED_OVER
                    || !events.diesIn(owner, year)
                    || ledger.balance().atLeastZero().isZero()) {
                continue;
            }
            LocalDate deathDate = events.getDeath(owner);
            var namedBeneficiary = account.findBeneficiaryId();
            @Nullable PersonId spouse = null;
            @Nullable Dependant child = null;
            if (namedBeneficiary.isPresent()) {
                PersonId benId = namedBeneficiary.get();
                spouse = events.findSpouseAtDeath(owner, year)
                        .filter(benId::equals)
                        .filter(p -> events.isAlive(p, year.plusYears(1)))
                        .orElse(null);
                if (spouse == null) {
                    child = books.findDependant(benId)
                            .filter(d -> d.getType() == Dependant.Type.CHILD
                                    && d.isAliveIn(year)
                                    && !d.getBirthDate().isAfter(deathDate))
                            .orElse(null);
                }
            } else {
                spouse = events.findSpouseTaking(owner, year, account.getPassesBy())
                        .filter(p -> events.isAlive(p, year.plusYears(1)))
                        .orElse(null);
            }
            @Nullable HouseholdLedger transfer = null;
            if (spouse != null) {
                transfer = books.rolloverAccount(spouse).orElse(null);
            } else if (child != null) {
                Dependant c = child;
                childrenByOwner
                        .computeIfAbsent(owner, _ -> new LinkedHashMap<>())
                        .computeIfAbsent(
                                c.getId(),
                                _ -> DeathDispositions.Child.builder()
                                        .id(c.getId().value())
                                        .birthDate(c.getBirthDate())
                                        .infirm(c.isInfirmIn(year))
                                        .previousYearIncome(books.dependantNetIncome(year.minusYears(1), c.getId()))
                                        .build());
                if (c.isInfirmIn(year)) {
                    int latestAge = books.latestRrspConversionAge();
                    transfer = books.rolloverAccount(c.getId())
                            .filter(t -> t.account().isRetirementIncomeFund(t.stage()) || c.ageIn(year) <= latestAge)
                            .orElse(null);
                }
            }
            held.computeIfAbsent(owner, _ -> new ArrayList<>())
                    .add(Disposed.builder()
                            .ledger(ledger)
                            .spouse(spouse)
                            .child(child == null ? null : child.getId())
                            .transfer(transfer));
            asked.computeIfAbsent(owner, _ -> new ArrayList<>())
                    .add(plan(
                            ledger,
                            spouse != null,
                            child == null ? null : child.getId().value(),
                            transfer));
        }
        var disposed = new ArrayList<Disposed>();
        held.forEach((owner, builders) -> {
            var plan = getRequired(asked, owner);
            var children =
                    List.copyOf(childrenByOwner.getOrDefault(owner, Map.of()).values());
            var paid = dispositions.plans(
                    death(context, owner, plan.stream().anyMatch(DeathDispositions.Plan::toSpouse), children), plan);
            for (int i = 0; i < builders.size(); i++) {
                disposed.add(builders.get(i).paid(paid.get(i)).build());
            }
        });
        return disposed;
    }

    /**
     * The deceased's and, where it reaches them, their surviving spouse's residence in Canada immediately before the
     * death and the spouse's birth date.
     */
    static DeathDispositions.Death death(YearContext context, PersonId owner, boolean toSpouse) {
        return death(context, owner, toSpouse, List.of());
    }

    static DeathDispositions.Death death(
            YearContext context, PersonId owner, boolean toSpouse, List<DeathDispositions.Child> children) {
        LocalDate date = context.events().getDeath(owner);
        var spouse = context.events().findSpouseAtDeath(owner, context.year()).filter(_ -> toSpouse);
        return DeathDispositions.Death.builder()
                .date(date)
                .resident(resident(context, owner, date))
                .spouseResident(spouse.map(s -> resident(context, s, date)).orElse(null))
                .spouseBirthDate(spouse.map(s -> context.timeline().getPerson(s).getBirthDate())
                        .orElse(null))
                .children(children)
                .indexation(context.market().indexation())
                .build();
    }

    private static DeathDispositions.Plan plan(
            HouseholdLedger ledger,
            boolean toSpouse,
            @Nullable String childBeneficiaryId,
            @Nullable HouseholdLedger transfer) {
        boolean fund = ledger.account().isRetirementIncomeFund(ledger.stage());
        return DeathDispositions.Plan.builder()
                .id(ledger.account().getId().value())
                .fund(fund)
                .balance(ledger.balance().atLeastZero())
                .toSpouse(toSpouse)
                .spouseTransfers(toSpouse && transfer != null)
                .toFund(toSpouse && transfer != null && transfer.account().isRetirementIncomeFund(transfer.stage()))
                .childBeneficiaryId(childBeneficiaryId)
                .minimum(fund ? ledger.findMinimum().orElse(Money.ZERO) : Money.ZERO)
                .received(fund ? ledger.withdrawn() : Money.ZERO)
                .build();
    }

    private static boolean resident(YearContext context, PersonId person, LocalDate day) {
        return ResidenceInCanada.of(context.timeline().getPerson(person)).residentImmediatelyBefore(day);
    }
}
