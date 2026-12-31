package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SimpleInterest;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.Yields;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.account.InvestmentAccount;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.loan.SpousalLoan;
import com.jagsits.financial.planning.household.loan.SpousalLoanYear;
import com.jagsits.financial.planning.household.projector.HouseholdFlow.Funder;
import com.jagsits.financial.planning.investment.DistributionHandling;
import com.jagsits.financial.planning.investment.Holdings;
import com.jagsits.financial.planning.investment.ListedHoldings;
import com.jagsits.financial.planning.investment.SummaryHoldings;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * Tracks principal balances, borrowed principal currently used in income-earning taxable property (ITA s.
 * 20(1)(c)(i)), simple daily interest accrual, December 31 interest settlement, and permanent s. 74.5(2)(c)
 * disqualification across years for direct spousal prescribed-rate loans.
 */
final class SpousalLoanBook {

    private final SpousalAttributionCalculator calculator;

    private final LocalDate startDate;
    private final LifeEvents events;
    private final Map<SpousalLoanId, LoanState> byId = new LinkedHashMap<>();
    private final Map<AccountId, List<LoanState>> byToAccount = new HashMap<>();
    private final Map<AccountId, Integer> versions = new HashMap<>();
    private final TablesUsed tables;

    SpousalLoanBook(
            List<AccountPlan.SpousalLoanTerms> terms,
            LocalDate startDate,
            LifeEvents events,
            SpousalAttributionCalculator calculator) {
        this.calculator = calculator;
        this.startDate = startDate;
        this.events = events;
        TablesUsed used = TablesUsed.NONE;
        Year startYear = Year.from(startDate);
        for (var term : terms) {
            var loan = term.loan();
            used = used.plus(term.tables());
            boolean preStart = loan.getDate().isBefore(startDate);
            boolean preStartMissed =
                    preStart && loan.getMissedInterestYears().stream().anyMatch(y -> y.isBefore(startYear));
            var state = new LoanState(
                    loan,
                    term.prescribedRate(),
                    term.tables(),
                    preStart ? loan.getAmount() : Money.ZERO,
                    preStartMissed);
            byId.put(loan.getId(), state);
            byToAccount
                    .computeIfAbsent(loan.getToAccountId(), _ -> new ArrayList<>())
                    .add(state);
        }
        this.tables = used;
    }

    boolean isEmpty() {
        return byId.isEmpty();
    }

    TablesUsed tables() {
        return tables;
    }

    int version(AccountId accountId) {
        return versions.getOrDefault(accountId, 0);
    }

    List<LoanTerms> forAccount(AccountId accountId) {
        var states = byToAccount.get(accountId);
        if (states == null || states.isEmpty()) {
            return List.of();
        }
        return states.stream()
                .map(s -> LoanTerms.builder()
                        .loan(s.loan)
                        .directLoan(s.directLoan())
                        .build())
                .toList();
    }

    @Builder(toBuilder = true)
    record LoanTerms(SpousalLoan loan, SpousalAttributionRequest.DirectLoan directLoan) {}

    void seedOpeningBalances(Map<AccountId, HouseholdLedger> ledgers) {
        byToAccount.forEach((accountId, states) -> {
            var preStart = states.stream()
                    .filter(s -> s.loan.getDate().isBefore(startDate))
                    .toList();
            if (preStart.isEmpty()) {
                return;
            }
            var ledger = getRequired(ledgers, accountId);
            Money opening = ledger.balance();
            if (!opening.isPositive()) {
                return;
            }
            Money totalLoans = preStart.stream().map(s -> s.loan.getAmount()).collect(Money.summing());
            var seed = new LinkedHashMap<Funder, WorkingMoney>();
            Rate eligibleShare = earnsTaxableIncome(ledger.account()) ? Rate.ONE : Rate.ZERO;
            if (totalLoans.compareTo(opening) <= 0) {
                for (var s : preStart) {
                    WorkingMoney amount = s.loan.getAmount().toWorking();
                    seed.put(Funder.loan(s.loan.getLenderId(), s.loan.getId()), amount);
                    if (eligibleShare.value().signum() > 0) {
                        s.addUsed(accountId, amount);
                    }
                }
                Money own = opening.minus(totalLoans);
                if (own.isPositive()) {
                    seed.put(Funder.of(ledger.ownerId()), own.toWorking());
                }
            } else {
                for (var s : preStart) {
                    WorkingMoney amount = opening.proRata(s.loan.getAmount(), totalLoans);
                    seed.put(Funder.loan(s.loan.getLenderId(), s.loan.getId()), amount);
                    if (eligibleShare.value().signum() > 0) {
                        s.addUsed(accountId, amount);
                    }
                }
            }
            ledger.getFunders().seed(ledger.ownerId(), seed);
        });
    }

    void startYear(Year year) {
        LocalDate yearStart = year.atDay(1);
        Year startYear = Year.from(startDate);
        for (var state : byId.values()) {
            var loan = state.loan;
            boolean alive = bothAliveAt(loan.getLenderId(), loan.getBorrowerId(), yearStart);
            state.yearOpening = state.balance;
            state.yearAdvanced = Money.ZERO;
            state.yearRepaid = Money.ZERO;
            state.yearInterestPaid = Money.ZERO;
            state.yearDeductibleCap = Money.ZERO;
            state.yearAccrued = WorkingMoney.ZERO;
            state.yearDeductibleAccrued = WorkingMoney.ZERO;
            state.yearAccrualCursor = year.equals(startYear)
                            && loan.getDate().isBefore(startDate)
                            && Year.from(loan.getDate()).equals(startYear)
                    ? loan.getDate()
                    : yearStart;
            state.yearActive = alive
                    && !Year.from(loan.getDate()).isAfter(year)
                    && bothAliveAt(loan.getLenderId(), loan.getBorrowerId(), loan.getDate())
                    && (state.yearOpening.isPositive() || !loan.getDate().isBefore(yearStart));
            if (state.yearActive
                    && (!loan.isInterestPaid() || loan.getMissedInterestYears().contains(year))) {
                markTainted(state);
            }
        }
    }

    Money outstanding(SpousalLoanId loanId) {
        return getRequired(byId, loanId).balance;
    }

    SpousalLoan loan(SpousalLoanId loanId) {
        return getRequired(byId, loanId).loan;
    }

    /** Records credited loan proceeds into eligible income-earning property on the transfer day (s. 20(1)(c)(i)). */
    void advanceCredit(SpousalLoanId loanId, Account toAccount, Money received, LocalDate date) {
        if (byId.isEmpty() || !received.isPositive()) {
            return;
        }
        var state = getRequired(byId, loanId);
        state.accrueTo(date);
        Rate share = eligibleBorrowerShare(toAccount, state.loan.getBorrowerId());
        if (share.value().signum() > 0) {
            state.addUsed(toAccount.getId(), received.toWorking().times(share));
            versions.merge(state.loan.getToAccountId(), 1, Integer::sum);
        }
    }

    void advance(SpousalLoanId loanId, LocalDate date, Money advanced) {
        var state = getRequired(byId, loanId);
        state.accrueTo(date);
        state.balance = state.balance.plus(advanced);
        state.yearAdvanced = state.yearAdvanced.plus(advanced);
        versions.merge(state.loan.getToAccountId(), 1, Integer::sum);
    }

    void repay(SpousalLoanId loanId, LocalDate date, Money repaid) {
        var state = getRequired(byId, loanId);
        state.accrueTo(date);
        state.balance = state.balance.minus(repaid).atLeastZero();
        state.yearRepaid = state.yearRepaid.plus(repaid);
        versions.merge(state.loan.getToAccountId(), 1, Integer::sum);
    }

    /**
     * Scales down borrowed principal in use when property leaves {@code fromAccountId} (spending, taxes, exempt or
     * registered accounts, 0%-yield cash, trust gifts, or estate dispositions).
     */
    void withdrawn(AccountId fromAccountId, Money beforeBalance, Money amount, LocalDate date) {
        if (byId.isEmpty() || !amount.isPositive() || !beforeBalance.isPositive()) {
            return;
        }
        for (var state : byId.values()) {
            WorkingMoney used = state.usedPrincipal.get(fromAccountId);
            if (used == null || !used.isPositive()) {
                continue;
            }
            state.accrueTo(date);
            WorkingMoney removed = amount.compareTo(beforeBalance) >= 0 ? used : used.proRata(amount, beforeBalance);
            WorkingMoney kept = used.minus(removed).atLeastZero();
            if (kept.isPositive()) {
                state.usedPrincipal.put(fromAccountId, kept);
            } else {
                state.usedPrincipal.remove(fromAccountId);
            }
            versions.merge(state.loan.getToAccountId(), 1, Integer::sum);
        }
    }

    Map<SpousalLoanId, WorkingMoney> snapshotUsed(AccountId accountId) {
        if (byId.isEmpty()) {
            return Map.of();
        }
        var snapshot = new HashMap<SpousalLoanId, WorkingMoney>();
        byId.forEach((id, state) -> {
            WorkingMoney used = state.usedPrincipal.get(accountId);
            if (used != null && used.isPositive()) {
                snapshot.put(id, used);
            }
        });
        return snapshot;
    }

    /** Preserves s. 20(1)(c)(i) deductibility when borrowed funds transfer into another income-earning taxable account. */
    void transferUsed(
            AccountId fromAccountId, Account toAccount, LocalDate date, Map<SpousalLoanId, WorkingMoney> before) {
        if (before.isEmpty() || fromAccountId.equals(toAccount.getId())) {
            return;
        }
        before.forEach((loanId, wasUsed) -> {
            var state = getRequired(byId, loanId);
            WorkingMoney nowUsed = state.usedPrincipal.getOrDefault(fromAccountId, WorkingMoney.ZERO);
            WorkingMoney removed = wasUsed.minus(nowUsed).atLeastZero();
            if (!removed.isPositive()) {
                return;
            }
            Rate toShare = eligibleBorrowerShare(toAccount, state.loan.getBorrowerId());
            if (toShare.value().signum() > 0) {
                state.accrueTo(date);
                state.addUsed(toAccount.getId(), removed.times(toShare));
                versions.merge(state.loan.getToAccountId(), 1, Integer::sum);
            }
        });
    }

    SpousalAttributionRequest.DirectLoan directLoan(SpousalLoanId loanId) {
        return getRequired(byId, loanId).directLoan();
    }

    Money deductibleInterest(SpousalLoanId loanId, Money paidInterest) {
        if (!paidInterest.isPositive()) {
            return Money.ZERO;
        }
        var state = byId.get(loanId);
        return state == null ? Money.ZERO : paidInterest.min(state.yearDeductibleCap);
    }

    void settleYearEnd(HouseholdBooks books, LocalDate dec31) {
        if (byId.isEmpty()) {
            return;
        }
        Year year = Year.from(dec31);
        AccountMoves moves = books.moves();
        AccountId cashFlowId = books.cashFlowAccount().account().getId();
        for (var state : byId.values()) {
            if (!state.yearActive) {
                continue;
            }
            var loan = state.loan;
            LocalDate lenderDeath = events.getDeath(loan.getLenderId());
            LocalDate borrowerDeath = events.getDeath(loan.getBorrowerId());
            LocalDate lastDay = dec31;
            if (lenderDeath.isBefore(lastDay)) {
                lastDay = lenderDeath;
            }
            if (borrowerDeath.isBefore(lastDay)) {
                lastDay = borrowerDeath;
            }
            state.accrueTo(lastDay.plusDays(1));
            Money interestDue = state.accruedInterest(year);
            if (!interestDue.isPositive()) {
                continue;
            }
            if (!loan.isInterestPaid() || loan.getMissedInterestYears().contains(year)) {
                state.yearInterestPaid = Money.ZERO;
                state.yearDeductibleCap = Money.ZERO;
                markTainted(state);
                continue;
            }
            var fromLedger = books.ledger(loan.findInterestFromAccountId().orElse(cashFlowId));
            var toLedger = books.ledger(loan.findLenderToAccountId().orElse(cashFlowId));
            Money[] settled = {Money.ZERO};
            books.funding.day(
                    dec31,
                    funds -> funds.transfer(interestDue, fromLedger, toLedger, received -> {
                        moves.credit(toLedger, received, dec31, Funders.by(loan.getLenderId()));
                        settled[0] = settled[0].plus(received);
                    }));
            Money paid = settled[0];
            state.yearInterestPaid = paid;
            if (paid.isPositive()) {
                Money deductibleDue = state.accruedDeductibleInterest(year);
                state.yearDeductibleCap = calculator.deductibleInterest(paid, interestDue, deductibleDue);
                versions.merge(loan.getToAccountId(), 1, Integer::sum);
            }
            if (paid.isLessThan(interestDue)) {
                markTainted(state);
                books.warnings.spousalLoanInterestUnpaid(loan, interestDue.minus(paid));
            }
            if (paid.isPositive()) {
                books.booked.book(HouseholdFlow.SpousalLoanInterest.builder()
                        .date(dec31)
                        .amount(paid)
                        .loanId(loan.getId())
                        .lenderId(loan.getLenderId())
                        .borrowerId(loan.getBorrowerId())
                        .toAccountId(toLedger.account().getId())
                        .forAccountId(loan.getToAccountId())
                        .tables(state.tables)
                        .build());
            }
        }
    }

    Map<SpousalLoanId, SpousalLoanYear> yearResults(Map<SpousalLoanId, Money> borrowerDeductions) {
        if (byId.isEmpty()) {
            return Map.of();
        }
        var results = new LinkedHashMap<SpousalLoanId, SpousalLoanYear>();
        byId.forEach((id, state) -> {
            if (!state.yearActive) {
                return;
            }
            results.put(
                    id,
                    SpousalLoanYear.builder()
                            .openingBalance(state.yearOpening)
                            .principalAdvanced(state.yearAdvanced)
                            .principalRepaid(state.yearRepaid)
                            .closingBalance(state.balance)
                            .interestRate(state.loan.getInterestRate())
                            .prescribedRate(state.prescribedRate)
                            .interestPaid(state.yearInterestPaid)
                            .interestIncluded(state.yearInterestPaid)
                            .interestDeductible(borrowerDeductions.getOrDefault(id, Money.ZERO))
                            .qualifies(calculator.excepted(state.directLoan()))
                            .build());
        });
        return results;
    }

    private void markTainted(LoanState state) {
        if (!state.tainted) {
            state.tainted = true;
            versions.merge(state.loan.getToAccountId(), 1, Integer::sum);
        }
    }

    private boolean bothAliveAt(PersonId lenderId, PersonId borrowerId, LocalDate date) {
        return !date.isAfter(events.getDeath(lenderId)) && !date.isAfter(events.getDeath(borrowerId));
    }

    private static Rate eligibleBorrowerShare(Account account, PersonId borrowerId) {
        if (!earnsTaxableIncome(account) || account.findOwnerId().isEmpty()) {
            return Rate.ZERO;
        }
        return account.holderShares().getOrDefault(borrowerId, Rate.ZERO);
    }

    private static boolean earnsTaxableIncome(Account account) {
        if (!account.taxesIncome()) {
            return false;
        }
        return switch (account) {
            case CashAccount cash ->
                cash.findAnnualReturnRate().filter(Rate::isPositive).isPresent();
            case NonRegisteredAccount nonReg ->
                earnsIncome(nonReg.getHoldings(), nonReg.getDistributions() == DistributionHandling.TO_CASH);
            case InvestmentAccount invested -> invested.taxesIncome() && earnsIncome(invested.getHoldings(), false);
            case ShareholderLoanAccount _ -> false;
            case DueFromShareholderAccount _ -> false;
        };
    }

    /**
     * Whether {@code holdings} produces income from property (ITA ss. 9(3), 20(1)(c)(i)): interest, foreign income, or
     * dividends, or positive interest on in-account cash (not pure capital gains or return of capital).
     */
    static boolean earnsIncome(Holdings holdings) {
        return earnsIncome(holdings, false);
    }

    static boolean earnsIncome(Holdings holdings, boolean toCash) {
        return switch (holdings) {
            case SummaryHoldings summary ->
                positiveYield(summary.getYields())
                        || (summary.findCashReturnRate()
                                        .filter(Rate::isPositive)
                                        .isPresent()
                                && (summary.findCashBalance()
                                                .filter(Money::isPositive)
                                                .isPresent()
                                        || (toCash
                                                && summary.getYields()
                                                        .getReturnOfCapitalRate()
                                                        .isPositive())));
            case ListedHoldings listed ->
                listed.listedInvestments().stream()
                        .anyMatch(inv -> inv.isCash()
                                ? inv.findAnnualReturnRate()
                                        .filter(Rate::isPositive)
                                        .isPresent()
                                : positiveYield(inv.getYields()));
        };
    }

    private static boolean positiveYield(Yields yields) {
        return yields.getInterestRate().isPositive()
                || yields.getForeignIncomeRate().isPositive()
                || yields.getEligibleDividendRate().isPositive()
                || yields.getNonEligibleDividendRate().isPositive();
    }

    private static final class LoanState {

        private final SpousalLoan loan;
        private final Rate prescribedRate;
        private final TablesUsed tables;
        private final Map<AccountId, WorkingMoney> usedPrincipal = new HashMap<>();
        private Money balance;
        private boolean tainted;

        private boolean yearActive;
        private Money yearOpening = Money.ZERO;
        private Money yearAdvanced = Money.ZERO;
        private Money yearRepaid = Money.ZERO;
        private Money yearInterestPaid = Money.ZERO;
        private Money yearDeductibleCap = Money.ZERO;
        private WorkingMoney yearAccrued = WorkingMoney.ZERO;
        private WorkingMoney yearDeductibleAccrued = WorkingMoney.ZERO;
        private LocalDate yearAccrualCursor = LocalDate.MIN;

        LoanState(SpousalLoan loan, Rate prescribedRate, TablesUsed tables, Money opening, boolean tainted) {
            this.loan = loan;
            this.prescribedRate = prescribedRate;
            this.tables = tables;
            this.balance = opening;
            this.tainted = tainted;
        }

        void addUsed(AccountId accountId, WorkingMoney amount) {
            if (amount.isPositive()) {
                usedPrincipal.merge(accountId, amount, WorkingMoney::plus);
            }
        }

        WorkingMoney usedPrincipalTotal() {
            return WorkingMoney.sum(usedPrincipal.values());
        }

        void accrueTo(LocalDate toExclusive) {
            if (toExclusive.isAfter(yearAccrualCursor) && balance.isPositive()) {
                WorkingMoney deductible = balance.toWorking().min(usedPrincipalTotal());
                yearAccrued = yearAccrued.plus(
                        SimpleInterest.accrueDays(balance, loan.getInterestRate(), yearAccrualCursor, toExclusive));
                yearDeductibleAccrued = yearDeductibleAccrued.plus(
                        SimpleInterest.accrueDays(deductible, loan.getInterestRate(), yearAccrualCursor, toExclusive));
            }
            if (toExclusive.isAfter(yearAccrualCursor)) {
                yearAccrualCursor = toExclusive;
            }
        }

        Money accruedInterest(Year year) {
            return SimpleInterest.forYear(yearAccrued, year);
        }

        Money accruedDeductibleInterest(Year year) {
            return SimpleInterest.forYear(yearDeductibleAccrued, year);
        }

        SpousalAttributionRequest.DirectLoan directLoan() {
            return SpousalAttributionRequest.DirectLoan.builder()
                    .interestRate(loan.getInterestRate())
                    .prescribedRate(prescribedRate)
                    .armsLengthRate(loan.isInterestAtArmsLength() ? loan.getInterestRate() : null)
                    .interestPaid(!tainted)
                    .build();
        }

        LoanSnapshot snapshot() {
            return new LoanSnapshot(new HashMap<>(usedPrincipal), balance, tainted);
        }

        void restore(LoanSnapshot snapshot) {
            usedPrincipal.clear();
            usedPrincipal.putAll(snapshot.usedPrincipal);
            balance = snapshot.balance;
            tainted = snapshot.tainted;
        }

        @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
        private static final class LoanSnapshot {
            private final Map<AccountId, WorkingMoney> usedPrincipal;
            private final Money balance;
            private final boolean tainted;
        }
    }

    Snapshot snapshot() {
        if (byId.isEmpty()) {
            return Snapshot.EMPTY;
        }
        var loans = new LinkedHashMap<SpousalLoanId, LoanState.LoanSnapshot>(byId.size());
        byId.forEach((id, state) -> loans.put(id, state.snapshot()));
        return new Snapshot(loans, new HashMap<>(versions));
    }

    void restore(Snapshot snapshot) {
        if (byId.isEmpty()) {
            return;
        }
        byId.forEach((id, state) -> state.restore(getRequired(snapshot.loans, id)));
        versions.clear();
        versions.putAll(snapshot.versions);
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private static final Snapshot EMPTY = new Snapshot(Map.of(), Map.of());

        private final Map<SpousalLoanId, LoanState.LoanSnapshot> loans;
        private final Map<AccountId, Integer> versions;
    }
}
