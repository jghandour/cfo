package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.ContributionRoom;
import com.jagsits.financial.planning.budget.BudgetProjector.BudgetYear;
import com.jagsits.financial.planning.household.business.Business;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts.NonEligibleShares;
import com.jagsits.financial.planning.shareholder.ExcludedEmployments;
import com.jagsits.financial.planning.shareholder.Tosi;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class DefaultPaidIncomes implements PaidIncomes {

    private final IncomeProjector incomeProjector;
    private final Tosi tosi;

    @Override
    public PlanIncomes declared(PlanBasis basis) {
        return of(basis, Map.of(), NonEligibleShares.NONE, List.of());
    }

    @Override
    public PlanIncomes of(
            PlanBasis basis,
            Map<IncomeId, Map<LocalDate, Money>> paidCaps,
            NonEligibleShares nonEligible,
            List<IncomeYear> declared) {
        var plan = basis.plan();
        var incomes = plan.request().getIncomes();
        var cashFlowAccountId =
                CashAccount.getCashFlowAccount(plan.request().getAccounts()).getId();
        var years = incomeProjector.project(IncomeProjector.IncomePlan.builder()
                .incomes(incomes)
                .cashFlowAccountId(cashFlowAccountId)
                .market(plan.market())
                .timeline(plan.timeline())
                .events(plan.events())
                .cppSharing(plan.request().isCppSharing())
                .rrspAccounts(rrspAccounts(plan))
                .groupRrspAccounts(groupRrspAccounts(plan))
                .employeeBenefits(
                        basis.budgetYears().stream().collect(toMap(BudgetYear::year, BudgetYear::employeeBenefits)))
                .paidCaps(paidCaps)
                .nonEligibleShares(nonEligibleShares(incomes, declared, nonEligible))
                .cppPensions(basis.cppPensions())
                .oasPensions(basis.oasPensions())
                .excludedEmployment(ExcludedEmployments.of(basis.associations()))
                .selfEmploymentIncome(basis.businessYears().netIncomeByYear())
                .build());
        var arrears = paidCaps.isEmpty()
                ? SalaryArrears.NONE
                : SalaryArrears.of(incomes, declared, years, plan.events()::getDeath, plan.request()::getCorporation);
        var flows = new PlanFlows();
        BudgetFlows.builder().plan(plan).years(basis.budgetYears()).build().addTo(flows);
        int budgetFlows = flows.householdSize();
        List.<FlowContributor>of(
                        basis.lifeInsurance(),
                        basis.debts(),
                        basis.householdDebts(),
                        SpousalLoanFlows.builder()
                                .loans(plan.request().getSpousalLoans())
                                .cashFlowAccountId(cashFlowAccountId)
                                .startDate(plan.timeline().startDate())
                                .events(plan.events())
                                .build(),
                        FreezeSubscriptionFlows.builder()
                                .corporations(plan.request().getCorporations())
                                .taxpayers(plan.request().getTaxpayers().stream()
                                        .map(Taxpayer::getId)
                                        .collect(toSet()))
                                .cashFlowAccountId(cashFlowAccountId)
                                .startDate(plan.timeline().startDate())
                                .lastYear(plan.timeline().getLastYear())
                                .events(plan.events())
                                .build(),
                        IncomeFlows.builder()
                                .incomes(incomes)
                                .years(years)
                                .deaths(plan.events()::getDeath)
                                .build(),
                        BusinessFlows.builder()
                                .businessYears(basis.businessYears())
                                .billFrom(id -> getRequired(businessBillFrom(plan, cashFlowAccountId), id))
                                .build(),
                        PayoutFlows.builder()
                                .payouts(basis.payouts())
                                .nonEligible(nonEligible)
                                .dependants(plan.request().getDependants().stream()
                                        .collect(toMap(Dependant::getId, d -> d, (a, _) -> a)))
                                .cashAccountOf(id -> CashAccount.findSoleCashAccount(
                                                plan.request().getAccounts(), id)
                                        .map(Account::getId)
                                        .orElse(cashFlowAccountId))
                                .build(),
                        arrears)
                .forEach(contributor -> contributor.addTo(flows));
        return PlanIncomes.builder()
                .years(years)
                .householdFlows(flows.household())
                .budgetFlows(budgetFlows)
                .corporateFlows(flows.corporate())
                .splitDividends((year, free) -> years.stream()
                        .filter(y -> y.year().equals(year))
                        .findFirst()
                        .map(y -> tosi.splitDividends(incomes, free, List.of(y)).getOrDefault(year, Map.of()))
                        .orElse(Map.of()))
                .arrears(arrears)
                .build();
    }

    /**
     * incomeId → payment date → the share of each declared eligible or capital dividend its payer pays as
     * non-eligible, of what it asked: a capped eligible dividend's part is the share of what's paid (each eligible
     * dividend paid its share of the excess, s. 89(1) "excessive eligible dividend designation" (a)), a capped capital
     * dividend's what's paid past the rest (its CDA that day, s. 83(2), 184(3)).
     */
    private static Map<IncomeId, Map<LocalDate, Ratio>> nonEligibleShares(
            List<Income> incomes, List<IncomeYear> declared, NonEligibleShares nonEligible) {
        var payers = new HashMap<IncomeId, CorporationId>();
        incomes.forEach(i -> i.findPayerId().ifPresent(payer -> payers.put(i.getId(), payer)));
        var shares = new HashMap<IncomeId, Map<LocalDate, Ratio>>();
        declared.forEach(y -> Stream.concat(y.paidBeforeStart().stream(), y.payments().stream())
                .forEach(p -> {
                    var payer = p.incomeId() == null ? null : payers.get(p.incomeId());
                    // A non-eligible dividend's share is none.
                    var type = p.type().character().findDividendType();
                    if (payer != null && type.isPresent()) {
                        Ratio share = nonEligible.of(payer, p.date(), type.get());
                        if (share.isPositive()) {
                            shares.computeIfAbsent(p.incomeId(), _ -> new HashMap<>())
                                    .put(p.date(), share);
                        }
                    }
                }));
        return shares;
    }

    private static Map<BusinessId, AccountId> businessBillFrom(DatedPlan plan, AccountId cashFlowAccountId) {
        var accountsById = new HashMap<AccountId, Account>();
        plan.request().getAccounts().forEach(a -> accountsById.put(a.getId(), a));
        var map = new HashMap<BusinessId, AccountId>();
        for (Business b : plan.request().getBusinesses()) {
            var to = accountsById.get(b.getToAccountId());
            AccountId from = to instanceof CashAccount
                    ? to.getId()
                    : CashAccount.findSoleCashAccount(plan.request().getAccounts(), b.getOwnerId())
                            .map(Account::getId)
                            .orElse(cashFlowAccountId);
            map.put(b.getId(), from);
        }
        return map;
    }

    private static Set<AccountId> rrspAccounts(DatedPlan plan) {
        return plan.request().getAccounts().stream()
                .filter(a -> a.findRoom().filter(ContributionRoom::deductible).isPresent())
                .map(Account::getId)
                .collect(toSet());
    }

    private static Set<AccountId> groupRrspAccounts(DatedPlan plan) {
        return plan.request().getAccounts().stream()
                .filter(Account::lockedUntilRetirement)
                .map(Account::getId)
                .collect(toSet());
    }
}
