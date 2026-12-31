package com.jagsits.financial.planning.debt;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.property.Property;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

class DefaultDebtProjector implements DebtProjector {

    private interface ScheduleCallbacks {
        void onPayment(LocalDate date, Money paymentAmount, Money interestPaid, Money principalPaid);

        void onSalePayoff(Money payoff);

        @SuppressWarnings("UnusedVariable") // default no-op for corporate debts
        default Money settleDeathYear(Year year, Money balance, Consumer<Money> addPrincipalPaid) {
            return balance;
        }

        void onYear(Year year, DebtYear debtYear, Money encumbranceBalance);
    }

    @Builder
    private record ActiveHolders(PersonId ownerId, @Nullable PersonId coOwnerId) {}

    @Builder
    private record EstatePayoff(LocalDate date, List<PersonId> deceasedHolders) {

        EstatePayoff {
            deceasedHolders = List.copyOf(deceasedHolders);
        }
    }

    @Builder(toBuilder = true)
    private record ScheduleSpan(
            LocalDate start, LocalDate lastDay, @Nullable LocalDate salePayoffDate) {

        ScheduleSpan {
            requireNonNull(start);
            requireNonNull(lastDay);
        }
    }

    @Override
    public Result project(Inputs inputs) {
        var debts = inputs.debts();
        if (debts.isEmpty()) {
            return Result.NONE;
        }
        AccountId cashFlowAccountId = inputs.cashFlowAccountId();
        Timeline timeline = inputs.timeline();
        @Nullable LifeEvents events = inputs.events();
        var properties = inputs.properties();
        var taxpayers = inputs.taxpayers();
        @Nullable Rate primeRate = inputs.primeRate();
        LocalDate planStart = timeline.startDate();
        Year lastYear = timeline.getLastYear();
        LocalDate planLastDay = Years.lastDay(lastYear);
        var payments = new ArrayList<DebtPayment>();
        var years = new LinkedHashMap<Year, Map<DebtId, DebtYear>>();
        var encumbrances = new LinkedHashMap<Year, Map<PropertyId, Money>>();
        var payoffsAtSale = new LinkedHashMap<PropertyId, Money>();
        var interestByBorrowedProperty = new LinkedHashMap<Year, Map<PropertyId, Money>>();
        var mortgageAdvancesByProperty = new LinkedHashMap<PropertyId, Money>();
        var estatePayoffs = new LinkedHashMap<PersonId, Money>();
        for (Year year : timeline.years().toList()) {
            years.put(year, new LinkedHashMap<>());
            encumbrances.put(year, new LinkedHashMap<>());
            interestByBorrowedProperty.put(year, new LinkedHashMap<>());
        }
        var propertiesById = new LinkedHashMap<PropertyId, Property>();
        for (var p : properties) {
            propertiesById.put(p.getId(), p);
        }

        for (var debt : debts) {
            AccountId fromAccount = debt.findFromAccountId().orElse(cashFlowAccountId);
            LocalDate scheduleStart = events != null
                    ? debt.findAdvanced().flatMap(d -> d.findDay(events)).orElse(planStart)
                    : planStart;
            if (debt.getType() == Debt.Type.MORTGAGE
                    && debt.findAdvanced().isPresent()
                    && !scheduleStart.isBefore(planStart)) {
                debt.findSecuredByPropertyId()
                        .ifPresent(propertyId ->
                                mortgageAdvancesByProperty.merge(propertyId, debt.getBalance(), Money::plus));
            }
            @Nullable LocalDate salePayoffDate = null;
            LocalDate effectiveLastDay = planLastDay;
            @Nullable
            Property securedProperty =
                    debt.findSecuredByPropertyId().map(propertiesById::get).orElse(null);
            @Nullable EstatePayoff securedEstatePayoff = null;
            if (events != null && debt.findSecuredByPropertyId().isPresent()) {
                var securedId = debt.findSecuredByPropertyId().get();
                var soldDate = events.findSale(securedId).orElse(null);
                if (soldDate != null && !soldDate.isAfter(effectiveLastDay)) {
                    salePayoffDate = soldDate;
                    effectiveLastDay = soldDate;
                }
                if (securedProperty != null) {
                    EstatePayoff estatePayoff = estatePayoffAtDeath(securedProperty, taxpayers, events);
                    if (estatePayoff != null && estatePayoff.date().isBefore(effectiveLastDay)) {
                        effectiveLastDay = estatePayoff.date();
                        salePayoffDate = null;
                        securedEstatePayoff = estatePayoff;
                    }
                }
            } else if (events != null) {
                LocalDate lastHolderDeath = lastHolderDeath(debt, events);
                if (lastHolderDeath.isBefore(effectiveLastDay)) {
                    effectiveLastDay = lastHolderDeath;
                }
            }
            @Nullable Property finalSecuredProperty = securedProperty;
            @Nullable
            DeathSettlement deathSettlement = events == null
                    ? null
                    : new DeathSettlement(
                            debt,
                            fromAccount,
                            finalSecuredProperty,
                            securedEstatePayoff,
                            events,
                            lastYear,
                            payments,
                            estatePayoffs);
            projectSchedule(
                    debt,
                    primeRate,
                    ScheduleSpan.builder()
                            .start(scheduleStart)
                            .lastDay(effectiveLastDay)
                            .salePayoffDate(salePayoffDate)
                            .build(),
                    timeline,
                    new ScheduleCallbacks() {
                        @Override
                        public void onPayment(LocalDate date, Money amount, Money interest, Money principal) {
                            ActiveHolders holders = activeHolders(debt, finalSecuredProperty, taxpayers, events, date);
                            payments.add(DebtPayment.builder()
                                    .date(date)
                                    .debtId(debt.getId())
                                    .fromAccountId(fromAccount)
                                    .ownerId(holders.ownerId())
                                    .coOwnerId(holders.coOwnerId())
                                    .amount(amount)
                                    .interestPaid(interest)
                                    .principalPaid(principal)
                                    .interestDeductible(debt.isInterestDeductible())
                                    .build());
                        }

                        @Override
                        public void onSalePayoff(Money payoff) {
                            debt.findSecuredByPropertyId()
                                    .ifPresent(propertyId -> payoffsAtSale.merge(propertyId, payoff, Money::plus));
                        }

                        @Override
                        public Money settleDeathYear(Year year, Money balance, Consumer<Money> addPrincipalPaid) {
                            return deathSettlement == null
                                    ? balance
                                    : deathSettlement.settle(year, balance, addPrincipalPaid);
                        }

                        @Override
                        public void onYear(Year year, DebtYear debtYear, Money encumbranceBalance) {
                            getRequired(years, year).put(debt.getId(), debtYear);
                            if (encumbranceBalance.isPositive()) {
                                debt.findSecuredByPropertyId()
                                        .ifPresent(propertyId -> getRequired(encumbrances, year)
                                                .merge(propertyId, encumbranceBalance, Money::plus));
                            }
                            if (debtYear.interestPaid().isPositive()) {
                                debt.findBorrowedToAcquirePropertyId()
                                        .ifPresent(propertyId -> getRequired(interestByBorrowedProperty, year)
                                                .merge(propertyId, debtYear.interestPaid(), Money::plus));
                            }
                        }
                    });
        }

        return Result.builder()
                .payments(payments)
                .years(years)
                .encumbrances(encumbrances)
                .payoffsAtSale(payoffsAtSale)
                .interestByBorrowedProperty(interestByBorrowedProperty)
                .mortgageAdvancesByProperty(mortgageAdvancesByProperty)
                .estatePayoffs(estatePayoffs)
                .build();
    }

    @Override
    public CorporateResult projectCorporate(
            Map<CorporationId, List<CorporateDebt>> debtsByCorporation,
            Function<CorporationId, @Nullable LocalDate> closingDate,
            Timeline timeline,
            @Nullable LifeEvents events,
            @Nullable Rate primeRate) {
        boolean any = debtsByCorporation.values().stream().anyMatch(list -> !list.isEmpty());
        if (!any) {
            return CorporateResult.NONE;
        }
        LocalDate start = timeline.startDate();
        LocalDate planLastDay = Years.lastDay(timeline.getLastYear());
        var payments = new ArrayList<CorporateDebtPayment>();
        var years = new LinkedHashMap<CorporationId, Map<Year, Map<DebtId, DebtYear>>>();
        var payoffsAtSale = new LinkedHashMap<PropertyId, Money>();
        var interestByBorrowedProperty = new LinkedHashMap<Year, Map<PropertyId, Money>>();
        var mortgageAdvancesByProperty = new LinkedHashMap<PropertyId, Money>();
        for (Year year : timeline.years().toList()) {
            interestByBorrowedProperty.put(year, new LinkedHashMap<>());
        }

        for (var entry : debtsByCorporation.entrySet()) {
            var corporationId = entry.getKey();
            var debts = entry.getValue();
            if (debts.isEmpty()) {
                continue;
            }
            LocalDate closes = closingDate.apply(corporationId);
            LocalDate lastDay = closes != null && closes.isBefore(planLastDay) ? closes : planLastDay;
            var corpYears = new LinkedHashMap<Year, Map<DebtId, DebtYear>>();
            for (Year year : timeline.years().toList()) {
                corpYears.put(year, new LinkedHashMap<>());
            }
            years.put(corporationId, corpYears);

            for (var debt : debts) {
                LocalDate scheduleStart = debt.findAdvanced()
                        .flatMap(d -> events != null ? d.findDay(events) : java.util.Optional.empty())
                        .orElse(start);
                if (debt.getType() == Debt.Type.MORTGAGE
                        && debt.findAdvanced().isPresent()
                        && !scheduleStart.isBefore(start)) {
                    debt.findSecuredByPropertyId()
                            .ifPresent(propertyId ->
                                    mortgageAdvancesByProperty.merge(propertyId, debt.getBalance(), Money::plus));
                }
                @Nullable LocalDate salePayoffDate = null;
                LocalDate effectiveLastDay = lastDay;
                var securedId = debt.findSecuredByPropertyId().orElse(null);
                if (securedId != null && events != null) {
                    var soldDate = events.findSale(securedId).orElse(null);
                    if (soldDate != null && !soldDate.isAfter(effectiveLastDay)) {
                        salePayoffDate = soldDate;
                        effectiveLastDay = soldDate;
                    }
                }
                if (salePayoffDate == null && closes != null && !closes.isAfter(planLastDay)) {
                    salePayoffDate = closes;
                    effectiveLastDay = closes;
                }
                final @Nullable LocalDate payoffDate = salePayoffDate;
                projectSchedule(
                        debt,
                        primeRate,
                        ScheduleSpan.builder()
                                .start(scheduleStart)
                                .lastDay(effectiveLastDay)
                                .salePayoffDate(salePayoffDate)
                                .build(),
                        timeline,
                        new ScheduleCallbacks() {
                            @Override
                            public void onPayment(LocalDate date, Money amount, Money interest, Money principal) {
                                payments.add(CorporateDebtPayment.builder()
                                        .date(date)
                                        .corporationId(corporationId)
                                        .debtId(debt.getId())
                                        .amount(amount)
                                        .interestPaid(interest)
                                        .principalPaid(principal)
                                        .interestDeductible(debt.isInterestDeductible())
                                        .deductibleFrom(
                                                debt.findDeductibleFrom().orElse(null))
                                        .build());
                            }

                            @Override
                            public void onSalePayoff(Money payoff) {
                                debt.findSecuredByPropertyId()
                                        .ifPresentOrElse(
                                                propertyId -> payoffsAtSale.merge(propertyId, payoff, Money::plus),
                                                () -> payments.add(CorporateDebtPayment.builder()
                                                        .date(requireNonNull(payoffDate))
                                                        .corporationId(corporationId)
                                                        .debtId(debt.getId())
                                                        .amount(payoff)
                                                        .interestPaid(Money.ZERO)
                                                        .principalPaid(payoff)
                                                        .interestDeductible(false)
                                                        .build()));
                            }

                            @Override
                            public void onYear(Year year, DebtYear debtYear, Money encumbranceBalance) {
                                getRequired(corpYears, year).put(debt.getId(), debtYear);
                                if (debtYear.interestPaid().isPositive()) {
                                    debt.findBorrowedToAcquirePropertyId()
                                            .ifPresent(propertyId -> getRequired(interestByBorrowedProperty, year)
                                                    .merge(propertyId, debtYear.interestPaid(), Money::plus));
                                }
                            }
                        });
            }
        }

        return CorporateResult.builder()
                .payments(payments)
                .years(years)
                .payoffsAtSale(payoffsAtSale)
                .interestByBorrowedProperty(interestByBorrowedProperty)
                .mortgageAdvancesByProperty(mortgageAdvancesByProperty)
                .build();
    }

    /**
     * Returns the death date and dying holder(s) on which a property passes to an estate (no surviving spouse or
     * co-owner in the plan takes it), or {@code null} if no such death occurs before the timeline's end.
     */
    private static @Nullable EstatePayoff estatePayoffAtDeath(
            Property property, List<Taxpayer> taxpayers, LifeEvents events) {
        var owners = new ArrayList<PersonId>(2);
        owners.add(property.getOwnerId());
        if (property.getCoOwnerId() != null) {
            owners.add(property.getCoOwnerId());
        }
        for (var person : taxpayers.stream()
                .sorted(comparing(t -> events.getDeath(t.getId())))
                .toList()) {
            LocalDate death = events.getDeath(person.getId());
            Year year = Year.from(death);
            var alive = owners.stream().filter(p -> events.isAlive(p, year)).toList();
            var holders = !alive.isEmpty()
                    ? alive
                    : taxpayers.stream()
                            .map(Taxpayer::getId)
                            .filter(p -> events.isAlive(p, year)
                                    && owners.stream().noneMatch(o -> events.revokesGiftsTo(o, p)))
                            .toList();
            if (!holders.contains(person.getId())) {
                continue;
            }
            var spouse =
                    events.findSpouseAtDeath(person.getId(), year).filter(s -> events.isAlive(s, year.plusYears(1)));
            var byWill = spouse.filter(
                    _ -> events.findSpouseByWill(person.getId(), year).isPresent());
            // Matches HouseholdDebtBook.settleDeathYear: a co-owned secured property continues with any surviving
            // co-owner (spouse or non-spouse); a sole-owned property continues only if passing to a surviving spouse.
            boolean continuesWithSurvivor = holders.size() > 1
                    ? holders.stream().anyMatch(h -> events.isAlive(h, year.plusYears(1)))
                    : byWill.isPresent();
            if (!continuesWithSurvivor) {
                var dying = holders.stream().filter(h -> events.diesIn(h, year)).toList();
                return EstatePayoff.builder()
                        .date(death)
                        .deceasedHolders(dying.isEmpty() ? List.of(person.getId()) : dying)
                        .build();
            }
        }
        return null;
    }

    /** The latest death date among a debt's original holder(s). */
    private static LocalDate lastHolderDeath(Debt debt, LifeEvents events) {
        LocalDate ownerDeath = events.getDeath(debt.getOwnerId());
        var coOwner = debt.findCoOwnerId();
        if (coOwner.isEmpty()) {
            return ownerDeath;
        }
        LocalDate coOwnerDeath = events.getDeath(coOwner.get());
        return ownerDeath.isAfter(coOwnerDeath) ? ownerDeath : coOwnerDeath;
    }

    /**
     * Resolves the legal obligor(s) on {@code date} (ITA s. 20(1)(c)(i)): while all original debt holder(s) are alive,
     * the debt's own owner and co-owner; once a holder dies, a secured debt passes with its property to the property's
     * living holder(s), and a co-owned unsecured debt continues with its surviving co-owner.
     */
    private static ActiveHolders activeHolders(
            Debt debt,
            @Nullable Property securedProperty,
            List<Taxpayer> taxpayers,
            @Nullable LifeEvents events,
            LocalDate date) {
        PersonId owner = debt.getOwnerId();
        @Nullable PersonId coOwner = debt.findCoOwnerId().orElse(null);
        if (events == null) {
            return ActiveHolders.builder().ownerId(owner).coOwnerId(coOwner).build();
        }
        boolean ownerAlive = !events.getDeath(owner).isBefore(date);
        boolean coOwnerAlive = coOwner == null || !events.getDeath(coOwner).isBefore(date);
        if (ownerAlive && coOwnerAlive) {
            return ActiveHolders.builder().ownerId(owner).coOwnerId(coOwner).build();
        }
        if (securedProperty != null) {
            var propOwners = new ArrayList<PersonId>(2);
            propOwners.add(securedProperty.getOwnerId());
            if (securedProperty.getCoOwnerId() != null) {
                propOwners.add(securedProperty.getCoOwnerId());
            }
            var aliveProp = propOwners.stream()
                    .filter(p -> !events.getDeath(p).isBefore(date))
                    .toList();
            var holders = !aliveProp.isEmpty()
                    ? aliveProp
                    : taxpayers.stream()
                            .map(Taxpayer::getId)
                            .filter(p -> !events.getDeath(p).isBefore(date)
                                    && propOwners.stream().noneMatch(o -> events.revokesGiftsTo(o, p)))
                            .toList();
            if (!holders.isEmpty()) {
                return ActiveHolders.builder()
                        .ownerId(holders.getFirst())
                        .coOwnerId(holders.size() > 1 ? holders.get(1) : null)
                        .build();
            }
        }
        if (coOwner != null) {
            if (ownerAlive) {
                return ActiveHolders.builder().ownerId(owner).coOwnerId(null).build();
            }
            if (coOwnerAlive) {
                return ActiveHolders.builder().ownerId(coOwner).coOwnerId(null).build();
            }
        }
        return ActiveHolders.builder().ownerId(owner).coOwnerId(coOwner).build();
    }

    /**
     * Settles any estate payoff occurring in a year (before the plan's last year): a secured debt whose property
     * passes to an estate, or an unsecured debt whose holder(s) die. Leaving estates pay out of {@code afterTaxEstate}
     * (via {@code estatePayoffs}); an estate staying in the household pays from {@code fromAccount}.
     */
    @RequiredArgsConstructor
    private static final class DeathSettlement {

        private final Debt debt;
        private final AccountId fromAccount;
        private final @Nullable Property securedProperty;
        private final @Nullable EstatePayoff securedEstatePayoff;
        private final LifeEvents events;
        private final Year lastYear;
        private final List<DebtPayment> payments;
        private final Map<PersonId, Money> estatePayoffs;

        Money settle(Year year, Money balance, Consumer<Money> addPrincipalPaid) {
            if (!balance.isPositive() || year.equals(lastYear)) {
                return balance;
            }
            if (securedProperty != null) {
                if (securedEstatePayoff == null
                        || !Year.from(securedEstatePayoff.date()).equals(year)) {
                    return balance;
                }
                payOffByEstates(
                        securedEstatePayoff.date(), securedEstatePayoff.deceasedHolders(), balance, addPrincipalPaid);
                return Money.ZERO;
            }
            PersonId owner = debt.getOwnerId();
            @Nullable PersonId coOwner = debt.findCoOwnerId().orElse(null);
            if (coOwner == null) {
                LocalDate death = events.getDeath(owner);
                if (!Year.from(death).equals(year)) {
                    return balance;
                }
                payOffByEstates(death, List.of(owner), balance, addPrincipalPaid);
                return Money.ZERO;
            }
            LocalDate ownerDeath = events.getDeath(owner);
            LocalDate coOwnerDeath = events.getDeath(coOwner);
            boolean ownerDies = Year.from(ownerDeath).equals(year);
            boolean coOwnerDies = Year.from(coOwnerDeath).equals(year);
            if (!ownerDies && !coOwnerDies) {
                return balance;
            }
            if (ownerDies && coOwnerDies) {
                LocalDate date = ownerDeath.isAfter(coOwnerDeath) ? ownerDeath : coOwnerDeath;
                payOffByEstates(date, List.of(owner, coOwner), balance, addPrincipalPaid);
                return Money.ZERO;
            }
            PersonId deceased = ownerDies ? owner : coOwner;
            PersonId other = ownerDies ? coOwner : owner;
            LocalDate death = ownerDies ? ownerDeath : coOwnerDeath;
            boolean otherAlreadyDead = events.getDeath(other).isBefore(death);
            if (otherAlreadyDead) {
                payOffByEstates(death, List.of(deceased), balance, addPrincipalPaid);
                return Money.ZERO;
            }
            if (events.estateLeavesHousehold(deceased)) {
                Money half = balance.dividedBy(2).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                estatePayoffs.merge(deceased, half, Money::plus);
                return balance.minus(half);
            }
            return balance;
        }

        private void payOffByEstates(
                LocalDate date, List<PersonId> deceasedHolders, Money balance, Consumer<Money> addPrincipalPaid) {
            Money remaining = balance;
            for (int i = 0; i < deceasedHolders.size(); i++) {
                PersonId holder = deceasedHolders.get(i);
                Money share = i == deceasedHolders.size() - 1
                        ? remaining
                        : balance.dividedBy(deceasedHolders.size()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                remaining = remaining.minus(share);
                if (!share.isPositive()) {
                    continue;
                }
                if (events.estateLeavesHousehold(holder)) {
                    estatePayoffs.merge(holder, share, Money::plus);
                } else {
                    payments.add(DebtPayment.builder()
                            .date(date)
                            .debtId(debt.getId())
                            .fromAccountId(fromAccount)
                            .ownerId(holder)
                            .coOwnerId(null)
                            .amount(share)
                            .interestPaid(Money.ZERO)
                            .principalPaid(share)
                            .interestDeductible(false)
                            .build());
                    addPrincipalPaid.accept(share);
                }
            }
        }
    }

    private static void projectSchedule(
            DebtTerms debt,
            @Nullable Rate primeRate,
            ScheduleSpan span,
            Timeline timeline,
            ScheduleCallbacks callbacks) {
        LocalDate scheduleStart = span.start();
        LocalDate lastDay = span.lastDay();
        @Nullable LocalDate salePayoffDate = span.salePayoffDate();
        LocalDate planStart = timeline.startDate();
        Frequency frequency = debt.getFrequency();
        int paymentsPerYear = frequency.getPaymentsPerYear();
        boolean isMortgage = debt.getType() == Debt.Type.MORTGAGE;
        DebtTerms.Compounding compounding = debt.findCompounding().orElse(DebtTerms.Compounding.SEMI_ANNUAL);
        @Nullable Money fixedPayment = debt.findPayment().orElse(null);
        @Nullable Integer amortizationYears = debt.findAmortizationYears().orElse(null);
        int totalAmortPeriods = amortizationYears != null ? amortizationYears * paymentsPerYear : 0;
        Money annualPrepayment = debt.getAnnualPrepayment();
        var renewals = debt.getRenewals().stream()
                .sorted(comparing(DebtTerms.Renewal::getDate))
                .toList();

        BigDecimal periodRate = periodRate(debt.effectiveRate(primeRate), isMortgage, compounding, paymentsPerYear);
        @Nullable
        Money scheduledPayment = fixedPayment != null
                ? fixedPayment
                : (isMortgage && amortizationYears != null
                        ? blendedPayment(debt.getBalance(), periodRate, totalAmortPeriods)
                        : null);

        var scheduledDates = frequency
                .paymentDates(scheduleStart)
                .takeWhile(date -> !date.isAfter(lastDay))
                .filter(date -> !date.isBefore(planStart))
                .toList();
        var datesByYear = new LinkedHashMap<Year, List<LocalDate>>();
        for (var date : scheduledDates) {
            datesByYear.computeIfAbsent(Year.from(date), _ -> new ArrayList<>()).add(date);
        }

        Money balance = scheduleStart.isAfter(planStart) ? Money.ZERO : debt.getBalance();
        boolean advanced = !scheduleStart.isAfter(planStart);
        int renewalIndex = 0;
        int paymentsDone = 0;
        int nextAnniversaryYears = RevolvingFacility.firstAnniversaryYears(scheduleStart, planStart);

        for (Year year : timeline.years().toList()) {
            if (!advanced && Year.from(scheduleStart).equals(year) && !scheduleStart.isAfter(lastDay)) {
                balance = debt.getBalance();
                advanced = true;
            }
            Money opening = balance;
            Money interestPaidYear = Money.ZERO;
            Money principalPaidYear = Money.ZERO;
            Money totalPaidYear = Money.ZERO;

            for (var date : datesByYear.getOrDefault(year, List.of())) {
                if (!balance.isPositive()) {
                    break;
                }
                while (renewalIndex < renewals.size()
                        && !renewals.get(renewalIndex).getDate().isAfter(date)) {
                    Rate newRate = renewals.get(renewalIndex).getInterestRate();
                    periodRate = periodRate(newRate, isMortgage, compounding, paymentsPerYear);
                    if (fixedPayment == null && isMortgage && amortizationYears != null) {
                        int remaining = Math.max(1, totalAmortPeriods - paymentsDone);
                        scheduledPayment = blendedPayment(balance, periodRate, remaining);
                    }
                    renewalIndex++;
                }

                Money interest = balance.times(periodRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                Money interestPaid;
                Money principalPaid;
                Money paymentAmount;
                if (scheduledPayment == null) {
                    interestPaid = interest;
                    principalPaid = Money.ZERO;
                    paymentAmount = interest;
                } else {
                    Money totalOwed = balance.plus(interest);
                    if (scheduledPayment.compareTo(totalOwed) >= 0) {
                        interestPaid = interest;
                        principalPaid = balance;
                        paymentAmount = totalOwed;
                        balance = Money.ZERO;
                    } else if (scheduledPayment.compareTo(interest) >= 0) {
                        interestPaid = interest;
                        principalPaid = scheduledPayment.minus(interest);
                        paymentAmount = scheduledPayment;
                        balance = balance.minus(principalPaid);
                    } else {
                        interestPaid = scheduledPayment;
                        principalPaid = Money.ZERO;
                        paymentAmount = scheduledPayment;
                        balance = balance.plus(interest.minus(scheduledPayment));
                    }
                }
                paymentsDone++;

                if (paymentAmount.isPositive()) {
                    callbacks.onPayment(date, paymentAmount, interestPaid, principalPaid);
                    interestPaidYear = interestPaidYear.plus(interestPaid);
                    principalPaidYear = principalPaidYear.plus(principalPaid);
                    totalPaidYear = totalPaidYear.plus(paymentAmount);
                }

                if (annualPrepayment.isPositive() && balance.isPositive()) {
                    LocalDate anniversary = scheduleStart.plusYears(nextAnniversaryYears);
                    if (!anniversary.isAfter(date) && !anniversary.isAfter(lastDay)) {
                        Money extra = balance.min(annualPrepayment);
                        balance = balance.minus(extra);
                        callbacks.onPayment(anniversary, extra, Money.ZERO, extra);
                        principalPaidYear = principalPaidYear.plus(extra);
                        totalPaidYear = totalPaidYear.plus(extra);
                        nextAnniversaryYears++;
                    }
                }
            }

            if (salePayoffDate != null && Year.from(salePayoffDate).equals(year) && balance.isPositive()) {
                Money payoff = balance;
                balance = Money.ZERO;
                callbacks.onSalePayoff(payoff);
                principalPaidYear = principalPaidYear.plus(payoff);
                totalPaidYear = totalPaidYear.plus(payoff);
            }

            Money encumbranceBalance = balance;
            Money[] deathPrincipal = {Money.ZERO};
            balance = callbacks.settleDeathYear(
                    year, balance, added -> deathPrincipal[0] = deathPrincipal[0].plus(added));
            if (deathPrincipal[0].isPositive()) {
                principalPaidYear = principalPaidYear.plus(deathPrincipal[0]);
                totalPaidYear = totalPaidYear.plus(deathPrincipal[0]);
            }

            callbacks.onYear(
                    year,
                    DebtYear.builder()
                            .openingBalance(opening)
                            .interestPaid(interestPaidYear)
                            .principalPaid(principalPaidYear)
                            .totalPaid(totalPaidYear)
                            .closingBalance(balance)
                            .build(),
                    encumbranceBalance);
        }
    }

    private static BigDecimal periodRate(
            Rate annualRate, boolean isMortgage, DebtTerms.Compounding compounding, int paymentsPerYear) {
        if (annualRate.value().signum() == 0) {
            return BigDecimal.ZERO;
        }
        if (!isMortgage) {
            return annualRate.value().divide(BigDecimal.valueOf(paymentsPerYear), MathContext.DECIMAL128);
        }
        int periods = compounding == DebtTerms.Compounding.SEMI_ANNUAL ? 2 : 12;
        if (periods == paymentsPerYear) {
            return annualRate.value().divide(BigDecimal.valueOf(periods), MathContext.DECIMAL128);
        }
        // Effective period rate = (1 + r / periods)^(periods / paymentsPerYear) - 1, computed in pure BigDecimal.
        BigDecimal base = BigDecimal.ONE.add(
                annualRate.value().divide(BigDecimal.valueOf(periods), MathContext.DECIMAL128), MathContext.DECIMAL128);
        BigDecimal powered = base.pow(periods, MathContext.DECIMAL128);
        return nthRoot(powered, paymentsPerYear).subtract(BigDecimal.ONE, MathContext.DECIMAL128);
    }

    /** Principal {@code n}-th root of a positive value via Newton's method in {@link MathContext#DECIMAL128}. */
    private static BigDecimal nthRoot(BigDecimal value, int n) {
        BigDecimal bn = BigDecimal.valueOf(n);
        BigDecimal bnMinus1 = BigDecimal.valueOf(n - 1L);
        BigDecimal x = BigDecimal.ONE;
        for (int iter = 0; iter < 30; iter++) {
            BigDecimal next = x.multiply(bnMinus1, MathContext.DECIMAL128)
                    .add(
                            value.divide(x.pow(n - 1, MathContext.DECIMAL128), MathContext.DECIMAL128),
                            MathContext.DECIMAL128)
                    .divide(bn, MathContext.DECIMAL128);
            if (next.compareTo(x) == 0) {
                return next;
            }
            x = next;
        }
        return x;
    }

    private static Money blendedPayment(Money principal, BigDecimal periodRate, int periods) {
        if (!principal.isPositive() || periods <= 0) {
            return Money.ZERO;
        }
        if (periodRate.signum() == 0) {
            return principal.dividedBy(periods).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        BigDecimal onePlusI = BigDecimal.ONE.add(periodRate, MathContext.DECIMAL128);
        BigDecimal discount =
                BigDecimal.ONE.divide(onePlusI.pow(periods, MathContext.DECIMAL128), MathContext.DECIMAL128);
        BigDecimal factor =
                periodRate.divide(BigDecimal.ONE.subtract(discount, MathContext.DECIMAL128), MathContext.DECIMAL128);
        return principal.times(factor).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
