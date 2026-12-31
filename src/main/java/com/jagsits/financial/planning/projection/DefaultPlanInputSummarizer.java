package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNullElse;
import static org.apache.commons.collections4.CollectionUtils.emptyIfNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.account.FhsaAccount;
import com.jagsits.financial.planning.account.LockedInAccount;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.account.RrspAccount;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.account.SpousalRrspAccount;
import com.jagsits.financial.planning.account.TfsaAccount;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.loan.SpousalLoan;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.ListedHoldings;
import com.jagsits.financial.planning.investment.SummaryHoldings;
import com.jagsits.financial.planning.property.Property;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

class DefaultPlanInputSummarizer implements PlanInputSummarizer {

    @Override
    public PlanInputSummary summarize(PlanInputSummaryRequest request) {
        return PlanInputSummary.builder()
                .incomes(summarizeIncomes(request.getIncomes()))
                .accounts(summarizeAccounts(request.getAccounts(), request.getCorporateAccounts()))
                .debts(summarizeDebts(request.getDebts(), request.getSpousalLoans()))
                .properties(summarizeProperties(request.getProperties()))
                .insurance(summarizeInsurance(request.getLifeInsurance()))
                .build();
    }

    // The summary reads rows as the page has them, unvalidated: a frequency, personId or amount can be missing.
    @SuppressWarnings("ConstantValue")
    private static PlanInputSummary.Incomes summarizeIncomes(List<Income> incomes) {
        var annualTotal = Money.ZERO;
        var oneTimeTotal = Money.ZERO;
        var byPerson = new LinkedHashMap<PersonId, Money>();
        for (var income : emptyIfNull(incomes)) {
            if (income == null) {
                continue;
            }
            var fixed = income.findFixedAmount().orElse(null);
            var frequency = income.getFrequency();
            if (fixed == null || frequency == null) {
                continue;
            }
            var amount = fixed.times(frequency.getPaymentsPerYear());
            if (frequency.isRecurring()) {
                annualTotal = annualTotal.plus(amount);
                if (income.getPersonId() != null) {
                    byPerson.merge(income.getPersonId(), amount, Money::plus);
                }
            } else {
                oneTimeTotal = oneTimeTotal.plus(amount);
            }
        }
        return PlanInputSummary.Incomes.builder()
                .annualTotal(annualTotal)
                .oneTimeTotal(oneTimeTotal)
                .annualByPerson(byPerson)
                .build();
    }

    @SuppressWarnings("ConstantValue")
    private static PlanInputSummary.Accounts summarizeAccounts(
            List<Account> accounts, List<Account> corporateAccounts) {
        var cash = Money.ZERO;
        var registered = Money.ZERO;
        var nonRegistered = Money.ZERO;
        var byAccount = new LinkedHashMap<AccountId, PlanInputSummary.AccountBreakdown>();
        for (var account : emptyIfNull(accounts)) {
            if (account == null) {
                continue;
            }
            var breakdown = accountBreakdown(account);
            if (account.getId() != null) {
                byAccount.put(account.getId(), breakdown);
            }
            var balance = breakdown.total();
            switch (account) {
                case CashAccount _ -> cash = cash.plus(balance);
                case NonRegisteredAccount _ -> nonRegistered = nonRegistered.plus(balance);
                case TfsaAccount _ -> registered = registered.plus(balance);
                case FhsaAccount _ -> registered = registered.plus(balance);
                case RespAccount _ -> registered = registered.plus(balance);
                case RrspAccount _ -> registered = registered.plus(balance);
                case SpousalRrspAccount _ -> registered = registered.plus(balance);
                case LockedInAccount _ -> registered = registered.plus(balance);
                // Shareholder loan accounts belong to corporations, not household registered assets.
                case ShareholderLoanAccount _ -> {}
                case DueFromShareholderAccount _ -> {}
            }
        }
        var corporateByAccount = new LinkedHashMap<AccountId, PlanInputSummary.AccountBreakdown>();
        for (var account : emptyIfNull(corporateAccounts)) {
            if (account == null || account.getId() == null) {
                continue;
            }
            corporateByAccount.put(account.getId(), accountBreakdown(account));
        }
        return PlanInputSummary.Accounts.builder()
                .total(cash.plus(registered).plus(nonRegistered))
                .cash(cash)
                .registered(registered)
                .nonRegistered(nonRegistered)
                .byAccount(byAccount)
                .corporateByAccount(corporateByAccount)
                .build();
    }

    @SuppressWarnings("ConstantValue")
    private static PlanInputSummary.AccountBreakdown accountBreakdown(Account account) {
        return switch (account) {
            case CashAccount _ -> breakdownOf(requireNonNullElse(account.getBalance(), Money.ZERO), Money.ZERO);
            case DueFromShareholderAccount dfs -> {
                var total = Money.ZERO;
                for (var advance : emptyIfNull(dfs.getAdvances())) {
                    if (advance != null && advance.findDate().isEmpty() && advance.getAmount() != null) {
                        total = total.plus(advance.getAmount());
                    }
                }
                yield breakdownOf(Money.ZERO, total);
            }
            case NonRegisteredAccount _ -> holdingsBreakdown(account);
            case TfsaAccount _ -> holdingsBreakdown(account);
            case FhsaAccount _ -> holdingsBreakdown(account);
            case RespAccount _ -> holdingsBreakdown(account);
            case RrspAccount _ -> holdingsBreakdown(account);
            case SpousalRrspAccount _ -> holdingsBreakdown(account);
            case LockedInAccount _ -> holdingsBreakdown(account);
            case ShareholderLoanAccount _ -> holdingsBreakdown(account);
        };
    }

    @SuppressWarnings("ConstantValue")
    private static PlanInputSummary.AccountBreakdown holdingsBreakdown(Account account) {
        var holdings = account.findHoldings().orElse(null);
        if (holdings instanceof SummaryHoldings s) {
            var invested = requireNonNullElse(s.getBalance(), Money.ZERO);
            var cash = s.findCashBalance().orElse(Money.ZERO);
            if (s.findInvestmentType().filter(Investment.Type.CASH::equals).isPresent()) {
                cash = cash.plus(invested);
                invested = Money.ZERO;
            }
            return breakdownOf(cash, invested);
        }
        if (holdings instanceof ListedHoldings l) {
            var cash = Money.ZERO;
            var invested = Money.ZERO;
            for (var inv : emptyIfNull(l.getInvestments())) {
                if (inv == null || inv.getBalance() == null) {
                    continue;
                }
                if (inv.isCash()) {
                    cash = cash.plus(inv.getBalance());
                } else {
                    invested = invested.plus(inv.getBalance());
                }
            }
            return breakdownOf(cash, invested);
        }
        var total = requireNonNullElse(account.getBalance(), Money.ZERO);
        return breakdownOf(Money.ZERO, total);
    }

    private static PlanInputSummary.AccountBreakdown breakdownOf(Money cash, Money invested) {
        var total = cash.plus(invested);
        var cashShare =
                total.isPositive() && cash.isPositive() ? cash.shareOf(total).min(Rate.ONE) : Rate.ZERO;
        return PlanInputSummary.AccountBreakdown.builder()
                .total(total)
                .cash(cash)
                .invested(invested)
                .cashShare(cashShare)
                .hasCash(cash.isPositive())
                .build();
    }

    @SuppressWarnings("ConstantValue")
    private static PlanInputSummary.Debts summarizeDebts(List<Debt> debts, List<SpousalLoan> spousalLoans) {
        var deductible = Money.ZERO;
        var nonDeductible = Money.ZERO;
        for (var debt : emptyIfNull(debts)) {
            if (debt == null) {
                continue;
            }
            var balance = debt.getBalance();
            if (balance == null) {
                continue;
            }
            if (debt.isInterestDeductible()) {
                deductible = deductible.plus(balance);
            } else {
                nonDeductible = nonDeductible.plus(balance);
            }
        }
        var spousalTotal = emptyIfNull(spousalLoans).stream()
                .filter(Objects::nonNull)
                .map(SpousalLoan::getAmount)
                .filter(Objects::nonNull)
                .collect(Money.summing());
        return PlanInputSummary.Debts.builder()
                .total(deductible.plus(nonDeductible))
                .deductible(deductible)
                .nonDeductible(nonDeductible)
                .spousalLoans(spousalTotal)
                .build();
    }

    @SuppressWarnings("ConstantValue")
    private static PlanInputSummary.Properties summarizeProperties(List<Property> properties) {
        var total = emptyIfNull(properties).stream()
                .filter(Objects::nonNull)
                .map(Property::getValue)
                .filter(Objects::nonNull)
                .collect(Money.summing());
        return PlanInputSummary.Properties.builder().total(total).build();
    }

    @SuppressWarnings("ConstantValue")
    private static PlanInputSummary.Insurance summarizeInsurance(List<LifeInsurancePolicy> policies) {
        var total = emptyIfNull(policies).stream()
                .filter(Objects::nonNull)
                .map(LifeInsurancePolicy::getDeathBenefit)
                .filter(Objects::nonNull)
                .collect(Money.summing());
        return PlanInputSummary.Insurance.builder().deathBenefitTotal(total).build();
    }
}
