package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.debt.CorporateDebt;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.debt.RevolvingFacility;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.funding.FundingSource;
import com.jagsits.financial.planning.funding.Offer;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Live state for dynamic corporate credit facilities (LOC, PLOC, HELOC) inside {@link CorporateYearRun}, with deep
 * {@link #copy()} support for trial corporate rounds.
 */
final class CorporateDebtBook {

    private final Corporation corporation;
    private final Map<DebtId, Entry> entries = new LinkedHashMap<>();
    private final Map<AccountId, List<Entry>> byPledgedAccount = new LinkedHashMap<>();
    private final BiFunction<PropertyId, LocalDate, @Nullable Money> propertyValue;
    private final BiFunction<PropertyId, LocalDate, Money> staticPropertyEncumbrance;
    private final LocalDate planStart;
    private final LocalDate planLastDay;
    private final Map<DebtId, Money> marginCallsThisYear = new LinkedHashMap<>();

    CorporateDebtBook(
            Corporation corporation,
            @Nullable Rate primeRate,
            BiFunction<PropertyId, LocalDate, @Nullable Money> propertyValue,
            BiFunction<PropertyId, LocalDate, Money> staticPropertyEncumbrance,
            LocalDate planStart,
            LocalDate planLastDay,
            LifeEvents events) {
        this.corporation = corporation;
        this.propertyValue = propertyValue;
        this.staticPropertyEncumbrance = staticPropertyEncumbrance;
        this.planStart = planStart;
        this.planLastDay = planLastDay;
        for (var debt : corporation.getDebts()) {
            boolean drawn = debt.findDrawOrder().isPresent();
            if (!RevolvingFacility.isDynamic(debt, drawn)) {
                continue;
            }
            LocalDate scheduleStart =
                    debt.findAdvanced().flatMap(d -> d.findDay(events)).orElse(planStart);
            @Nullable
            LocalDate salePayoffDate = debt.findSecuredByPropertyId()
                    .flatMap(events::findSale)
                    .filter(d -> !d.isAfter(planLastDay))
                    .orElse(null);
            var facility = new RevolvingFacility(debt, primeRate, scheduleStart, planStart);
            var entry = new Entry(debt, facility, drawn, salePayoffDate);
            entries.put(debt.getId(), entry);
            debt.findSecuredByAccountId()
                    .ifPresent(id -> byPledgedAccount
                            .computeIfAbsent(id, _ -> new ArrayList<>())
                            .add(entry));
        }
    }

    private CorporateDebtBook(CorporateDebtBook other) {
        this.corporation = other.corporation;
        this.propertyValue = other.propertyValue;
        this.staticPropertyEncumbrance = other.staticPropertyEncumbrance;
        this.planStart = other.planStart;
        this.planLastDay = other.planLastDay;
        this.marginCallsThisYear.putAll(other.marginCallsThisYear);
        for (var entry : other.entries.values()) {
            var copied = new Entry(entry.debt, entry.facility.copy(), entry.drawn, entry.salePayoffDate);
            entries.put(copied.debt.getId(), copied);
            copied.debt
                    .findSecuredByAccountId()
                    .ifPresent(id -> byPledgedAccount
                            .computeIfAbsent(id, _ -> new ArrayList<>())
                            .add(copied));
        }
    }

    CorporateDebtBook copy() {
        return entries.isEmpty() ? this : new CorporateDebtBook(this);
    }

    /** Restores revolving facility balances and margin calls in-place, preserving this book's market callbacks. */
    void restoreFrom(CorporateDebtBook other) {
        if (entries.isEmpty()) {
            return;
        }
        for (var entry : entries.entrySet()) {
            var source = getRequired(other.entries, entry.getKey());
            entry.getValue().facility.restoreFrom(source.facility);
        }
        marginCallsThisYear.clear();
        marginCallsThisYear.putAll(other.marginCallsThisYear);
    }

    boolean isEmpty() {
        return entries.isEmpty();
    }

    /** Current outstanding principal balance across all dynamic revolving corporate credit facilities. */
    Money totalBalance() {
        Money total = Money.ZERO;
        for (var entry : entries.values()) {
            total = total.plus(entry.facility.balance());
        }
        return total;
    }

    void startTaxYear(TaxYear taxYear) {
        marginCallsThisYear.clear();
        Year year = Year.from(taxYear.end());
        for (var entry : entries.values()) {
            entry.facility.startYear(year, planStart);
        }
    }

    List<CorporateFlow.Scheduled> scheduledEvents(TaxYear taxYear, LocalDate opened, LocalDate ends) {
        if (entries.isEmpty()) {
            return List.of();
        }
        LocalDate lastDay = ends.minusDays(1);
        var flows = new ArrayList<CorporateFlow.Scheduled>();
        for (var entry : entries.values()) {
            if (entry.facility.isClosed()) {
                continue;
            }
            LocalDate capEnd = entry.salePayoffDate != null && entry.salePayoffDate.isBefore(lastDay)
                    ? entry.salePayoffDate
                    : lastDay;
            for (LocalDate date :
                    entry.debt.getFrequency().paymentDates(entry.facility.scheduleStart(), opened, capEnd)) {
                flows.add(CorporateFlow.DynamicDebtEvent.builder()
                        .date(date)
                        .corporationId(corporation.getId())
                        .debtId(entry.debt.getId())
                        .salePayoff(false)
                        .build());
            }
            if (entry.salePayoffDate != null
                    && !entry.salePayoffDate.isBefore(opened)
                    && !entry.salePayoffDate.isAfter(lastDay)) {
                flows.add(CorporateFlow.DynamicDebtEvent.builder()
                        .date(entry.salePayoffDate)
                        .corporationId(corporation.getId())
                        .debtId(entry.debt.getId())
                        .salePayoff(true)
                        .build());
            }
        }
        return flows;
    }

    List<FundingSource> drawdownSources(Function<AccountId, Money> investmentBalance, CorporateBookedFlows booked) {
        if (entries.isEmpty()) {
            return List.of();
        }
        var sources = new ArrayList<FundingSource>();
        for (var entry : entries.values()) {
            if (!entry.drawn) {
                continue;
            }
            sources.add(new DebtSource(entry, investmentBalance, booked));
        }
        return sources;
    }

    Money pledgedDrawableCap(AccountId accountId, Money accountBalance) {
        var pledged = byPledgedAccount.get(accountId);
        if (pledged == null || pledged.isEmpty()) {
            return accountBalance.atLeastZero();
        }
        Money cap = accountBalance.atLeastZero();
        for (var entry : pledged) {
            cap = cap.min(entry.facility.pledgedAccountDrawableCap(accountBalance));
        }
        return cap;
    }

    void handleEvent(
            CorporateFlow.DynamicDebtEvent event, CorporateYearRun run, Function<AccountId, Money> investmentBalance) {
        var entry = getRequired(entries, event.debtId());
        if (entry.facility.isClosed()) {
            return;
        }
        LocalDate date = event.date();
        if (event.salePayoff()) {
            payOffFacility(entry, date, run);
            entry.facility.close();
            return;
        }
        checkMarginCall(entry, date, run, investmentBalance);
        @Nullable Money collateral = collateralValue(entry.debt, date, investmentBalance);
        Money otherDebt = otherPropertyDebt(entry.debt, date);
        var due = entry.facility.accruePeriod(date, collateral, otherDebt);
        if (due.total().isPositive()) {
            Money funded = run.payExcluding(due.total(), entry.debt.getId(), date, FlowOrigin.SCHEDULED);
            var applied = entry.facility.recordPayment(funded, due);
            if (applied.totalPaid().isPositive()) {
                run.booked()
                        .book(CorporateFlow.DebtPayment.builder()
                                .date(date)
                                .amount(applied.totalPaid())
                                .interestPaid(applied.interestPaid())
                                .principalPaid(applied.principalPaid())
                                .corporationId(corporation.getId())
                                .debtId(entry.debt.getId())
                                .character(interestCharacter(entry.debt, date))
                                .build());
            }
        }
        Money prepay = entry.facility.annualPrepaymentDue(date, planLastDay);
        if (prepay.isPositive()) {
            Money funded = run.payExcluding(prepay, entry.debt.getId(), date, FlowOrigin.SCHEDULED);
            entry.facility.recordPrincipalPayment(funded);
            if (funded.isPositive()) {
                run.booked()
                        .book(CorporateFlow.DebtPayment.builder()
                                .date(date)
                                .amount(funded)
                                .interestPaid(Money.ZERO)
                                .principalPaid(funded)
                                .corporationId(corporation.getId())
                                .debtId(entry.debt.getId())
                                .character(TaxCharacter.NON_TAXABLE)
                                .build());
            }
        }
        checkMarginCall(entry, date, run, investmentBalance);
    }

    Map<DebtId, DebtYear> finishYear(
            LocalDate yearEnd, boolean closing, CorporateYearRun run, Function<AccountId, Money> investmentBalance) {
        if (entries.isEmpty()) {
            return Map.of();
        }
        var years = new LinkedHashMap<DebtId, DebtYear>();
        for (var entry : entries.values()) {
            checkMarginCall(entry, yearEnd, run, investmentBalance);
            if (closing
                    && !entry.facility.isClosed()
                    && entry.facility.balance().isPositive()) {
                payOffFacility(entry, yearEnd, run);
                entry.facility.close();
            }
            @Nullable Money collateral = collateralValue(entry.debt, yearEnd, investmentBalance);
            Money otherDebt = otherPropertyDebt(entry.debt, yearEnd);
            years.put(entry.debt.getId(), entry.facility.closeYear(yearEnd, collateral, otherDebt));
        }
        return years;
    }

    Map<DebtId, Money> marginCalls() {
        return Map.copyOf(marginCallsThisYear);
    }

    private void payOffFacility(Entry entry, LocalDate date, CorporateYearRun run) {
        Money due = entry.facility.balance();
        if (!due.isPositive()) {
            return;
        }
        Money paid = run.payExcluding(due, entry.debt.getId(), date, FlowOrigin.SCHEDULED);
        Money applied = entry.facility.payoff(paid);
        if (applied.isPositive()) {
            run.booked()
                    .book(CorporateFlow.DebtPayment.builder()
                            .date(date)
                            .amount(applied)
                            .interestPaid(Money.ZERO)
                            .principalPaid(applied)
                            .corporationId(corporation.getId())
                            .debtId(entry.debt.getId())
                            .character(TaxCharacter.NON_TAXABLE)
                            .build());
        }
    }

    private void checkMarginCall(
            Entry entry, LocalDate date, CorporateYearRun run, Function<AccountId, Money> investmentBalance) {
        if (entry.debt.getType() != Debt.Type.PORTFOLIO_LINE_OF_CREDIT) {
            return;
        }
        var accountId = entry.debt.findSecuredByAccountId().orElse(null);
        if (accountId == null) {
            return;
        }
        Money value = investmentBalance.apply(accountId);
        Money cashNeeded = entry.facility.marginCallCashNeeded(value);
        if (!cashNeeded.isPositive()) {
            return;
        }
        Money cashPaid = run.withdrawCashForMarginCall(cashNeeded, date);
        entry.facility.recordMarginCallPayment(cashPaid);
        Money totalPaid = cashPaid;
        Money saleNeeded = entry.facility.marginCallSaleNeeded(investmentBalance.apply(accountId));
        if (saleNeeded.isPositive()) {
            Money salePaid = run.forceLiquidateForMarginCall(accountId, saleNeeded, date);
            entry.facility.recordMarginCallPayment(salePaid);
            totalPaid = totalPaid.plus(salePaid);
        }
        if (totalPaid.isPositive()) {
            run.booked()
                    .book(CorporateFlow.DebtPayment.builder()
                            .date(date)
                            .amount(totalPaid)
                            .interestPaid(Money.ZERO)
                            .principalPaid(totalPaid)
                            .corporationId(corporation.getId())
                            .debtId(entry.debt.getId())
                            .character(TaxCharacter.NON_TAXABLE)
                            .build());
            marginCallsThisYear.merge(entry.debt.getId(), totalPaid, Money::plus);
        }
    }

    private TaxCharacter interestCharacter(CorporateDebt debt, LocalDate date) {
        if (!debt.isInterestDeductible()) {
            return TaxCharacter.NON_TAXABLE;
        }
        DeductibleFrom from = debt.findDeductibleFrom().orElseGet(() -> corporation.expensesDeductibleFrom(date));
        return from == DeductibleFrom.BUSINESS_INCOME
                ? TaxCharacter.DEDUCTIBLE_EXPENSE
                : TaxCharacter.INVESTMENT_EXPENSE;
    }

    private @Nullable Money collateralValue(
            CorporateDebt debt, LocalDate date, Function<AccountId, Money> investmentBalance) {
        if (debt.getType() == Debt.Type.PORTFOLIO_LINE_OF_CREDIT) {
            return debt.findSecuredByAccountId().map(investmentBalance).orElse(null);
        }
        if (debt.getType() == Debt.Type.HELOC) {
            return debt.findSecuredByPropertyId()
                    .map(propId -> propertyValue.apply(propId, date))
                    .orElse(null);
        }
        return null;
    }

    private Money otherPropertyDebt(CorporateDebt debt, LocalDate date) {
        if (debt.getType() != Debt.Type.HELOC) {
            return Money.ZERO;
        }
        var propId = debt.findSecuredByPropertyId().orElse(null);
        if (propId == null) {
            return Money.ZERO;
        }
        Money staticOther = staticPropertyEncumbrance.apply(propId, date);
        Money dynamicOther = Money.ZERO;
        for (var other : entries.values()) {
            if (!other.debt.getId().equals(debt.getId())
                    && other.debt
                            .findSecuredByPropertyId()
                            .filter(propId::equals)
                            .isPresent()) {
                dynamicOther = dynamicOther.plus(other.facility.balance());
            }
        }
        return staticOther.plus(dynamicOther);
    }

    @RequiredArgsConstructor
    private final class DebtSource implements FundingSource {
        private final Entry entry;
        private final Function<AccountId, Money> investmentBalance;
        private final CorporateBookedFlows booked;

        @Override
        public FundingSourceId id() {
            return entry.debt.getId();
        }

        @Override
        public Offer offer(LocalDate date) {
            Money avail = entry.facility.availableCredit(
                    date, collateralValue(entry.debt, date, investmentBalance), otherPropertyDebt(entry.debt, date));
            return Offer.builder().maximum(avail).fundable(avail).build();
        }

        @Override
        public Taken withdraw(Money net, Money grossLimit, LocalDate date, FlowOrigin origin) {
            Money requested = net.atLeastZero().min(grossLimit.atLeastZero());
            Money taken = entry.facility.draw(
                    date,
                    requested,
                    collateralValue(entry.debt, date, investmentBalance),
                    otherPropertyDebt(entry.debt, date));
            if (taken.isPositive()) {
                booked.book(CorporateFlow.DebtDraw.builder()
                        .date(date)
                        .amount(taken)
                        .corporationId(corporation.getId())
                        .debtId(entry.debt.getId())
                        .origin(origin)
                        .build());
            }
            return Taken.of(taken, taken);
        }
    }

    @RequiredArgsConstructor
    private static final class Entry {
        final CorporateDebt debt;
        final RevolvingFacility facility;
        final boolean drawn;
        final @Nullable LocalDate salePayoffDate;
    }
}
