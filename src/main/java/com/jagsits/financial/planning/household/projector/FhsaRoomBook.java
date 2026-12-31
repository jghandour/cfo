package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.registered.FhsaCalculator;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaResponse;
import com.jagsits.financial.personal.registered.FhsaRules;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.FhsaAccount;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each person's FHSA participation room, annual deduction limit, unused contributions and excess tax year to year,
 * delegated to {@link FhsaCalculator} (ITA ss. 146.6, 207.01(1), 207.021). Only tracked for people who hold an FHSA or
 * enter opening FHSA state.
 */
final class FhsaRoomBook implements RoomBook<RoomBook.FhsaStatement> {

    private final FhsaCalculator calculator;
    private final FhsaRules rules;
    private final int minimumAge;
    private final LifeEvents events;
    private final Function<Year, Province> householdProvince;
    private final Map<PersonId, State> states = new HashMap<>();
    private final Map<PersonId, FhsaResponse> openingCache = new HashMap<>();
    private final Map<PersonId, FhsaResponse> prepared = new HashMap<>();
    private final Map<PersonId, Money> excessTax = new HashMap<>();
    private final Map<PersonId, FhsaStatement> closed = new HashMap<>();

    private int maxAge;
    private Year year;

    static final class State {
        @Nullable
        Year firstOpenedYear;

        @Nullable
        Year firstQualifyingWithdrawalYear;

        Money fhsaCarryforward;
        Money participationRoomCarryforward;
        Money unusedReParticipationRoom = Money.ZERO;
        Money priorYearEndExcess;
        Money priorAnnualLimitCarryoverB = Money.ZERO;
        Money priorTotalAnnualLimits;
        Money priorTotalDeductions = Money.ZERO;
        Money unusedContributions;
        Money priorLifetimeUsed;
        Money priorPostQualifyingContributions = Money.ZERO;

        State(
                @Nullable Year firstOpenedYear,
                @Nullable Year firstQualifyingWithdrawalYear,
                Money fhsaCarryforward,
                Money priorTotalAnnualLimits,
                Money unusedContributions,
                Money priorYearEndExcess) {
            this.firstOpenedYear = firstOpenedYear;
            this.firstQualifyingWithdrawalYear = firstQualifyingWithdrawalYear;
            this.fhsaCarryforward = fhsaCarryforward;
            this.participationRoomCarryforward = fhsaCarryforward;
            this.priorTotalAnnualLimits = priorTotalAnnualLimits;
            this.unusedContributions = unusedContributions;
            this.priorYearEndExcess = priorYearEndExcess;
            this.priorLifetimeUsed = priorTotalAnnualLimits;
        }

        StateSnapshot snapshot() {
            return new StateSnapshot(
                    firstOpenedYear,
                    firstQualifyingWithdrawalYear,
                    fhsaCarryforward,
                    participationRoomCarryforward,
                    unusedReParticipationRoom,
                    priorYearEndExcess,
                    priorAnnualLimitCarryoverB,
                    priorTotalAnnualLimits,
                    priorTotalDeductions,
                    unusedContributions,
                    priorLifetimeUsed,
                    priorPostQualifyingContributions);
        }

        void restore(StateSnapshot snapshot) {
            firstOpenedYear = snapshot.firstOpenedYear;
            firstQualifyingWithdrawalYear = snapshot.firstQualifyingWithdrawalYear;
            fhsaCarryforward = snapshot.fhsaCarryforward;
            participationRoomCarryforward = snapshot.participationRoomCarryforward;
            unusedReParticipationRoom = snapshot.unusedReParticipationRoom;
            priorYearEndExcess = snapshot.priorYearEndExcess;
            priorAnnualLimitCarryoverB = snapshot.priorAnnualLimitCarryoverB;
            priorTotalAnnualLimits = snapshot.priorTotalAnnualLimits;
            priorTotalDeductions = snapshot.priorTotalDeductions;
            unusedContributions = snapshot.unusedContributions;
            priorLifetimeUsed = snapshot.priorLifetimeUsed;
            priorPostQualifyingContributions = snapshot.priorPostQualifyingContributions;
        }

        @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
        static final class StateSnapshot {
            private final @Nullable Year firstOpenedYear;
            private final @Nullable Year firstQualifyingWithdrawalYear;
            private final Money fhsaCarryforward;
            private final Money participationRoomCarryforward;
            private final Money unusedReParticipationRoom;
            private final Money priorYearEndExcess;
            private final Money priorAnnualLimitCarryoverB;
            private final Money priorTotalAnnualLimits;
            private final Money priorTotalDeductions;
            private final Money unusedContributions;
            private final Money priorLifetimeUsed;
            private final Money priorPostQualifyingContributions;
        }
    }

    FhsaRoomBook(
            FhsaCalculator calculator,
            FhsaRules rules,
            LifeEvents events,
            List<? extends Person> people,
            Function<Year, Province> householdProvince,
            Collection<Account> accounts,
            Year startYear) {
        this.calculator = calculator;
        this.rules = rules;
        this.events = events;
        this.householdProvince = householdProvince;
        this.year = startYear;
        Year fhsaFirstYear = rules.firstYear();
        int fhsaMinAge = rules.minimumAge();
        this.minimumAge = fhsaMinAge;
        var earliestAccountOpened = new HashMap<PersonId, Year>();
        var hasAccount = new HashMap<PersonId, Boolean>();
        for (var account : accounts) {
            if (account instanceof FhsaAccount fhsa && fhsa.findOwnerId().isPresent()) {
                PersonId owner = fhsa.getOwnerId();
                hasAccount.put(owner, true);
                fhsa.findOpenedYear()
                        .ifPresent(y -> earliestAccountOpened.merge(owner, y, (a, b) -> a.isBefore(b) ? a : b));
            }
        }
        for (var person : people) {
            var id = person.getId();
            switch (person) {
                case Taxpayer taxpayer -> {
                    var opening = taxpayer.getOpening();
                    boolean tracked = hasAccount.getOrDefault(id, false)
                            || opening.findFhsaFirstOpenedYear().isPresent()
                            || opening.getFhsaCarryforward().isPositive()
                            || opening.getFhsaLifetimeContributed().isPositive()
                            || opening.getUnusedFhsaContributions().isPositive()
                            || opening.getFhsaExcess().isPositive();
                    if (!tracked) {
                        continue;
                    }
                    Year firstOpened = opening.findFhsaFirstOpenedYear()
                            .or(() -> Optional.ofNullable(earliestAccountOpened.get(id)))
                            .orElse(startYear.isBefore(fhsaFirstYear) ? fhsaFirstYear : startYear);
                    if (firstOpened.isBefore(fhsaFirstYear)) {
                        firstOpened = fhsaFirstYear;
                    }
                    states.put(
                            id,
                            new State(
                                    firstOpened,
                                    opening.findFhsaFirstQualifyingWithdrawalYear()
                                            .orElse(null),
                                    opening.getFhsaCarryforward(),
                                    opening.getFhsaLifetimeContributed(),
                                    opening.getUnusedFhsaContributions(),
                                    opening.getFhsaExcess()));
                }
                case Dependant dep -> {
                    if (!hasAccount.getOrDefault(id, false)) {
                        continue;
                    }
                    Year turns18 = Year.from(dep.getBirthDate()).plusYears(fhsaMinAge);
                    Year defaultOpened = startYear.isBefore(turns18) ? turns18 : startYear;
                    Year firstOpened =
                            Optional.ofNullable(earliestAccountOpened.get(id)).orElse(defaultOpened);
                    if (firstOpened.isBefore(turns18)) {
                        firstOpened = turns18;
                    }
                    if (firstOpened.isBefore(fhsaFirstYear)) {
                        firstOpened = fhsaFirstYear;
                    }
                    states.put(id, new State(firstOpened, null, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO));
                }
            }
        }
    }

    boolean isTracked(PersonId personId) {
        return states.containsKey(personId);
    }

    @Override
    public void startYear(Year year) {
        this.year = year;
        openingCache.clear();
        prepared.clear();
        excessTax.clear();
        closed.clear();
    }

    /** Remaining participation room for new deposits this year (deposits stop at it, as for TFSA). */
    Money remaining(Person person, Money deposited) {
        var opening = openingResponse(person);
        if (opening.isEmpty() || !opening.get().withinMaximumParticipationPeriod()) {
            return Money.ZERO;
        }
        var state = getRequired(states, person.getId());
        return opening.get()
                .excessTax()
                .participationRoom()
                .minus(state.priorYearEndExcess)
                .minus(deposited)
                .atLeastZero();
    }

    Optional<Year> findMaximumParticipationPeriodEnd(Person person) {
        return openingResponse(person).map(FhsaResponse::maximumParticipationPeriodEnd);
    }

    /**
     * ITA s. 146.6(1) "qualifying individual" + (13)(b) + (16)(a)(i): at least {@code minimumAge} on the day of death
     * and at most {@code maxAge} at the end of the year of death.
     */
    boolean isQualifyingSuccessorAge(LocalDate birthDate, LocalDate deathDate) {
        if (deathDate.isBefore(birthDate.plusYears(minimumAge))) {
            return false;
        }
        if (maxAge == 0) {
            maxAge = rules.maxAge();
        }
        return deathDate.getYear() - birthDate.getYear() <= maxAge;
    }

    /** Computes the year's Schedule 15 and RC728 once the year's deposits and withdrawals are booked. */
    void prepare(
            List<? extends Person> people,
            Function<PersonId, Money> deposited,
            Function<PersonId, Money> qualifyingWithdrawn,
            Function<PersonId, Money> taxableWithdrawn,
            Function<PersonId, Money> transferredToRrsp) {
        prepared.clear();
        for (var person : people) {
            var id = person.getId();
            var state = states.get(id);
            if (state == null || !activeInYear(person, state)) {
                continue;
            }
            Money qual = qualifyingWithdrawn.apply(id);
            if (qual.isPositive() && state.firstQualifyingWithdrawalYear == null) {
                state.firstQualifyingWithdrawalYear = year;
            }
            var response = calculate(
                    person,
                    state,
                    FhsaRequests.Activity.builder()
                            .deposited(deposited.apply(id))
                            .qualifyingWithdrawn(qual)
                            .taxableWithdrawn(taxableWithdrawn.apply(id))
                            .transferredToRrsp(transferredToRrsp.apply(id))
                            .build());
            prepared.put(id, response);
        }
    }

    /** Maximum FHSA deduction available for the person this year (Schedule 15 line 51 capped by line 56). */
    Money deductible(PersonId personId) {
        var response = prepared.get(personId);
        if (response == null) {
            return Money.ZERO;
        }
        return response.schedule15().maxDeduction().min(response.schedule15().availableContributions());
    }

    /** RC728 1% monthly excess tax for months from {@code firstMonth}. */
    Map<PersonId, Money> excessTax(List<? extends Person> people, int firstMonth) {
        var owed = new LinkedHashMap<PersonId, Money>();
        for (var person : people) {
            var id = person.getId();
            var response = prepared.get(id);
            Money tax = Money.ZERO;
            if (response != null && isAlive(person, year)) {
                tax = response.excessTax().months().stream()
                        .filter(m -> m.month().getValue() >= firstMonth)
                        .map(FhsaCalculator.MonthExcess::tax)
                        .reduce(Money.ZERO, Money::plus);
            }
            excessTax.put(id, tax);
            if (tax.isPositive()) {
                owed.put(id, tax);
            }
        }
        return owed;
    }

    void close(
            Person person,
            Money deposited,
            Money deductionClaimed,
            Money qualifyingWithdrawn,
            Money taxableWithdrawn,
            Money transferredToRrsp) {
        var id = person.getId();
        var state = states.get(id);
        if (state == null) {
            return;
        }
        if (!activeInYear(person, state)) {
            closed.put(
                    id,
                    FhsaStatement.builder()
                            .opening(state.participationRoomCarryforward)
                            .newRoom(Money.ZERO)
                            .contributed(Money.ZERO)
                            .roomRemaining(Money.ZERO)
                            .excess(state.priorYearEndExcess)
                            .overContributionTax(Money.ZERO)
                            .deducted(Money.ZERO)
                            .carriedForward(state.unusedContributions)
                            .build());
            return;
        }
        var existing = prepared.get(id);
        FhsaResponse response =
                existing != null && existing.schedule15().deductionClaimed().equals(deductionClaimed)
                        ? existing
                        : calculate(
                                person,
                                state,
                                FhsaRequests.Activity.builder()
                                        .deposited(deposited)
                                        .qualifyingWithdrawn(qualifyingWithdrawn)
                                        .taxableWithdrawn(taxableWithdrawn)
                                        .transferredToRrsp(transferredToRrsp)
                                        .deductionClaimed(deductionClaimed)
                                        .build());
        Money opening = state.participationRoomCarryforward;
        Money totalRoom = response.excessTax().participationRoom();
        Money newRoom = totalRoom.minus(opening).atLeastZero();
        Money tax = excessTax.getOrDefault(id, Money.ZERO);
        var statement = FhsaStatement.builder()
                .opening(opening)
                .newRoom(newRoom)
                .contributed(deposited)
                .roomRemaining(response.excessTax().unusedParticipationRoom())
                .excess(response.excessTax().yearEndExcess())
                .overContributionTax(tax)
                .deducted(response.schedule15().deductionClaimed())
                .carriedForward(response.schedule15().unusedContributionsCarriedForward())
                .build();
        closed.put(id, statement);

        // Advance state to next year.
        state.fhsaCarryforward = response.schedule15().nextFhsaCarryforward();
        state.participationRoomCarryforward = response.excessTax().nextParticipationRoomCarryforward();
        state.unusedReParticipationRoom = response.excessTax().nextUnusedReParticipationRoom();
        state.priorYearEndExcess = response.excessTax().yearEndExcess();
        state.priorAnnualLimitCarryoverB = response.schedule15().nextAnnualLimitCarryoverB();
        state.priorTotalAnnualLimits =
                state.priorTotalAnnualLimits.plus(response.schedule15().annualFhsaLimit());
        state.priorTotalDeductions =
                state.priorTotalDeductions.plus(response.schedule15().deductionClaimed());
        state.unusedContributions = response.schedule15().unusedContributionsCarriedForward();
        state.priorLifetimeUsed = response.excessTax().nextLifetimeUsed();
        state.priorPostQualifyingContributions = response.schedule15().postQualifyingContributions();
    }

    @Override
    public FhsaStatement room(PersonId personId) {
        return getRequired(closed, personId);
    }

    Optional<FhsaStatement> findRoom(PersonId personId) {
        return Optional.ofNullable(closed.get(personId));
    }

    private Optional<FhsaResponse> openingResponse(Person person) {
        var id = person.getId();
        var state = states.get(id);
        if (state == null || !activeInYear(person, state)) {
            return Optional.empty();
        }
        return Optional.of(openingCache.computeIfAbsent(
                id,
                _ -> calculate(
                        person,
                        state,
                        FhsaRequests.Activity.builder()
                                .deposited(Money.ZERO)
                                .qualifyingWithdrawn(Money.ZERO)
                                .taxableWithdrawn(Money.ZERO)
                                .transferredToRrsp(Money.ZERO)
                                .build())));
    }

    private boolean activeInYear(Person person, State state) {
        if (year.isBefore(rules.firstYear()) || !isAlive(person, year)) {
            return false;
        }
        return state.firstOpenedYear != null && !year.isBefore(state.firstOpenedYear);
    }

    private boolean isAlive(Person person, Year year) {
        return switch (person) {
            case Taxpayer taxpayer -> events.isAlive(taxpayer.getId(), year);
            case Dependant dep -> dep.isAliveIn(year) && dep.ageIn(year) >= 0;
        };
    }

    private FhsaResponse calculate(Person person, State state, FhsaRequests.Activity activity) {
        var id = person.getId();
        Province province = switch (person) {
            case Taxpayer taxpayer -> taxpayer.provinceIn(year);
            case Dependant _ -> householdProvince.apply(year);
        };
        LocalDate death = switch (person) {
            case Taxpayer _ -> events.diesIn(id, year) ? events.getDeath(id) : null;
            case Dependant dep ->
                dep.findLastYear().filter(year::equals).map(Years::lastDay).orElse(null);
        };
        return calculator.calculate(
                FhsaRequests.forYear(year, province, person.getBirthDate(), state, death, activity));
    }

    Snapshot snapshot() {
        if (states.isEmpty()) {
            return new Snapshot(Map.of(), maxAge);
        }
        var copy = new HashMap<PersonId, State.StateSnapshot>(states.size());
        states.forEach((id, state) -> copy.put(id, state.snapshot()));
        return new Snapshot(copy, maxAge);
    }

    void restore(Snapshot snapshot) {
        maxAge = snapshot.maxAge;
        states.forEach((id, state) -> state.restore(getRequired(snapshot.states, id)));
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final Map<PersonId, State.StateSnapshot> states;
        private final int maxAge;
    }
}
