package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.child.ChildBenefits;
import com.jagsits.financial.personal.benefit.cpp.CppPensions;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCredits;
import com.jagsits.financial.personal.benefit.oas.GisAmounts;
import com.jagsits.financial.personal.benefit.oas.OasAmounts;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.T1Step6;
import com.jagsits.financial.planning.account.AccountYear;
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
import com.jagsits.financial.planning.budget.BudgetProjector.BudgetYear;
import com.jagsits.financial.planning.budget.GroupTotals;
import com.jagsits.financial.planning.budget.Transfer;
import com.jagsits.financial.planning.common.GiftCarryBack;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.funding.DividendSplit;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.projector.AccountSimulation;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.household.projector.BenefitOverpayments;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.household.projector.PersonRoom;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.trust.TrustYear;
import java.time.Year;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

final class YearResults {

    private YearResults() {}

    /**
     * A year's rows from the verticals and what the engine works out about it.
     *
     * @param householdTax             each person's tax on return amounts: the last year's with the gains on the last
     *                                 death's shares and real estate; marginal rates empty
     * @param reportedTax              the same with each return's marginal rate, as the report shows it
     * @param settledTax               householdTax's returns as their balances settled them: an earlier year's
     *                                 without a rework since (whose cost a later balance pays), the last year's as
     *                                 reworked (no balance is left to pay it: the estate owes it)
     * @param realEstateFinalReturnTax in the last year, the final return's tax on the last death's real estate's gain
     *                                 (Estates.realEstateGainsAtDeath): in the rows' tax already, owed by the estate
     *                                 after the plan (in taxOwing), which sells the property to pay it; an earlier
     *                                 death's is in the run's tax, settled as any
     * @param sharesFinalReturnTax     in the last year, the final return's tax on the last death's private-company
     *                                 shares: in the rows' tax already, owed by the estate after the plan (in taxOwing)
     * @param sharesEstateTax          in the last year, the estate's own tax on those shares
     * @param carryBackAfterPlan       in the last year, what the carry-backs decided after the run, on the final
     *                                 returns as filed with the gains their deaths deem (HouseholdTax#decideAfterRun),
     *                                 change of the tax the run filed: the last estate's and the household's after the
     *                                 plan, owed or refunded (in taxOwing, net worth), in the rows' tax already
     * @param estateCarryBack          at an earlier death whose estate leaves the household, what its carry-backs
     *                                 decided after the run change of the deceased's tax the run filed: the estate's
     *                                 (in taxOwing, outside net worth, as its shares' tax), in the rows' tax already
     * @param afterPlan                in the last year, what reworking returns for a superficial loss found once the
     *                                 household's last year was settled (its corporations' purchases) adds: its tax
     *                                 in the rows' tax already and the benefits it takes back, owed by the estate (in
     *                                 taxOwing), its overpayments in the row's
     * @param trusts                   the plan's trusts' years that are this one
     * @param lossCarryBacks           the year's losses carried back as they stand now (a rework since may cut them)
     * @param lossCarryBackRefundRepaid of the refund they first gave, what a rework since took back, by person
     * @param giftCarryBacks           a final return's gifts of the year carried back to the year before, as committed
     * @param propertyValues           reported on their own, not in netWorth or the combined value
     * @param provinces                each living taxpayer's
     * @param incomeBands              each living taxpayer's income targets that apply, nominal (none: left out)
     */
    @Builder(toBuilder = true)
    record Inputs(
            BudgetYear budget,
            AccountsYear accounts,
            CorporationsYear corporations,
            BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, PersonalTax>> householdTax,
            BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, PersonalTax>> reportedTax,
            BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, PersonalTax>> settledTax,
            Map<PersonId, PersonalTax> dependantTaxes,
            Supplier<Map<PersonId, PersonalTax>> reportedDependantTaxes,
            Map<PersonId, Dividends> dependantDividends,
            Money realEstateFinalReturnTax,
            Money sharesFinalReturnTax,
            Money sharesEstateTax,
            Money estateTax,
            Money carryBackAfterPlan,
            Money estateCarryBack,
            @Nullable Money estatesHeld,
            AccountSimulation.AfterPlan afterPlan,
            List<TrustYear> trusts,
            Map<PersonId, LossCarryBack> lossCarryBacks,
            Map<PersonId, Money> lossCarryBackRefundRepaid,
            Map<PersonId, GiftCarryBack> giftCarryBacks,
            Map<PropertyId, Money> propertyValues,
            Map<DebtId, DebtYear> debts,
            Map<CorporationId, Map<DebtId, DebtYear>> corporateDebts,
            Map<PersonId, Province> provinces,
            Map<PersonId, IncomeBand> incomeBands,
            Map<CorporationId, CorporateYear.Freeze> freezes,
            @Nullable YearTrace trace) {

        // Each record copies its maps the same way.
        @SuppressWarnings("DuplicatedCode")
        Inputs {
            requireNonNull(budget);
            requireNonNull(accounts);
            requireNonNull(corporations);
            requireNonNull(householdTax);
            requireNonNull(reportedTax);
            requireNonNull(settledTax);
            dependantTaxes = dependantTaxes == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(dependantTaxes));
            reportedDependantTaxes = reportedDependantTaxes == null ? Map::of : reportedDependantTaxes;
            dependantDividends =
                    dependantDividends == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(dependantDividends));
            requireNonNull(realEstateFinalReturnTax);
            requireNonNull(sharesFinalReturnTax);
            requireNonNull(sharesEstateTax);
            requireNonNull(estateTax);
            requireNonNull(carryBackAfterPlan);
            requireNonNull(estateCarryBack);
            requireNonNull(afterPlan);
            trusts = List.copyOf(trusts);
            lossCarryBacks = unmodifiableMap(new LinkedHashMap<>(lossCarryBacks));
            lossCarryBackRefundRepaid = unmodifiableMap(new LinkedHashMap<>(lossCarryBackRefundRepaid));
            giftCarryBacks = giftCarryBacks == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(giftCarryBacks));
            propertyValues = unmodifiableMap(new LinkedHashMap<>(propertyValues));
            debts = debts == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(debts));
            corporateDebts = corporateDebts == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(corporateDebts));
            provinces = unmodifiableMap(new LinkedHashMap<>(provinces));
            incomeBands = unmodifiableMap(new LinkedHashMap<>(incomeBands));
            freezes = unmodifiableMap(new LinkedHashMap<>(freezes));
        }
    }

    /**
     * What the estates of those dead by the year's end that left the household owe the corporations then, as they stood
     * at its December 31.
     */
    private static Money owedByEstatesLeft(DatedPlan plan, CorporationsYear atYearEnd, Year year) {
        var events = plan.events();
        return atYearEnd.corporations().values().stream()
                .flatMap(c -> c.dueFromEachShareholder().entrySet().stream())
                .filter(e -> !Year.from(events.getDeath(e.getKey())).isAfter(year)
                        && events.estateLeavesHousehold(e.getKey()))
                .map(Map.Entry::getValue)
                .collect(Money.summing());
    }

    static YearProjection of(DatedPlan plan, Inputs year) {
        var budget = year.budget();
        var accountsYear = year.accounts();
        var corporations = year.corporations();
        var request = plan.request();
        var expenses = request.getBudget().getExpenses();
        var transfers = request.getBudget().getTransfers();
        var incomes = request.getIncomes();
        var spending = BookedSpending.of(
                accountsYear.booked(), corporations.calendarBooked().values(), expenses, request.getLifeInsurance());
        var booked = Booked.of(plan, year, year.reportedTax(), spending.totalSpent());
        var income = booked.income();
        var pensions = booked.pensions();
        var transferred = transferred(accountsYear.transfersById(), transfers);
        // The response's rows are the taxation years that ended in the year; the net worth is the corporations' as they
        // stood at its December 31.
        var corporateYears = withFreezesAndDebts(corporations.corporations(), year.freezes(), year.corporateDebts());
        var atYearEnd = corporations.atYearEnd();
        Money corporateNetAssets = netAssets(atYearEnd.corporations());
        var accounts = accountsYear.accounts();
        var cash = accountsYear.cashBalance();
        Money shareholderLoans = atYearEnd.corporations().values().stream()
                .map(CorporateYear::findShareholderLoans)
                .flatMap(Optional::stream)
                .collect(Money.summing());
        boolean anyLoans = atYearEnd.corporations().values().stream()
                .anyMatch(c -> c.findShareholderLoans().isPresent());
        // What people owe the corporations is the household's debt, as what the corporations owe them is its asset; an
        // estate that left the household (LifeEvents.estateLeavesHousehold) owes the deceased's, still the
        // corporation's asset.
        Money owedToCorporations = atYearEnd.corporations().values().stream()
                .map(CorporateYear::findDueFromShareholders)
                .flatMap(Optional::stream)
                .collect(Money.summing())
                .minus(owedByEstatesLeft(plan, atYearEnd, budget.year()));
        boolean anyDebts = atYearEnd.corporations().values().stream()
                .anyMatch(c -> c.findDueFromShareholders().isPresent());
        // The tax the household owes comes off: its books' at year end, and in the last year what reworking its returns
        // after it was settled added and took back (the estate's to pay), and the workers benefit refunded that the
        // final return
        // doesn't have. The last death's tax on its real estate and shares, also in taxOwing, stays out: the property
        // and the shares are outside the household's net worth.
        Money benefitTakenAway = benefitTakenAway(
                year.settledTax().apply(budget.year(), accountsYear.returnAmounts()), accountsYear.step6());
        Money householdDebts =
                year.debts().values().stream().map(DebtYear::closingBalance).collect(Money.summing());
        var netWorth = accountsYear
                .closingBalance()
                .plus(shareholderLoans)
                .minus(owedToCorporations)
                .minus(householdDebts)
                .minus(accountsYear.taxOwing())
                .minus(year.afterPlan().tax())
                .minus(year.afterPlan().benefits())
                .minus(year.carryBackAfterPlan())
                .minus(benefitTakenAway);
        var dividends = dividends(accountsYear.incomes(), incomes, accountsYear.corporateDividends());

        var nominal = YearAmounts.builder()
                .flows(flows(year, booked))
                .spendingPaidByCorporations(spending.totalCorporatePaid())
                .sources(sources(income, accountsYear))
                .dividends(dividends.values().stream()
                        .map(PersonDividends::byType)
                        .reduce(Dividends.NONE, Dividends::plus))
                .taxWithheld(accountsYear.taxWithheld())
                .taxWithheldBeforeStart(accountsYear.taxWithheldBeforeStart())
                .payrollDeductionsBeforeStart(accountsYear.payrollDeductionsBeforeStart())
                .payOverpayments(accountsYear.payOverpayments())
                .taxInstalments(accountsYear.taxInstalments())
                .taxInstalmentsBeforeStart(accountsYear.taxInstalmentsBeforeStart())
                .taxSettled(accountsYear.taxSettled())
                .taxOwing(accountsYear
                        .taxOwing()
                        .plus(year.realEstateFinalReturnTax())
                        .plus(year.sharesFinalReturnTax())
                        .plus(year.afterPlan().tax())
                        .plus(year.afterPlan().benefits())
                        .plus(year.carryBackAfterPlan())
                        .plus(year.estateCarryBack())
                        .plus(benefitTakenAway))
                .cashBalance(cash)
                .accountBalances(accountsYear.closingBalance())
                .netWorth(NetWorth.of(
                        netWorth,
                        corporateNetAssets,
                        year.estatesHeld(),
                        Money.sum(year.propertyValues().values())))
                .shareholderLoans(anyLoans ? shareholderLoans : null)
                .owedToCorporations(anyDebts ? owedToCorporations : null)
                .debts(year.debts().isEmpty() ? null : householdDebts)
                .workersBenefitAdvanceAfterPlan(
                        accountsYear.workersBenefitAdvanceAfterPlan().isPositive()
                                ? accountsYear.workersBenefitAdvanceAfterPlan()
                                : null)
                .build();
        var reportedDependantTaxes = year.dependantTaxes().isEmpty()
                ? Map.<PersonId, PersonalTax>of()
                : year.reportedDependantTaxes().get();
        var dependantYears = dependants(
                request, accounts, reportedDependantTaxes, dividends, year.dependantDividends(), year.trusts());
        Factor index = budget.inflationFactor();
        return YearProjection.builder()
                .year(budget.year())
                .yearFactor(plan.timeline().yearFactor(budget.year()))
                .ages(ages(budget.ages(), request.getDependants(), budget.year()))
                .survivor(budget.survivor())
                .inflationFactor(index)
                .household(HouseholdYear.builder()
                        .income(NominalAndReal.amounts(income.byIncome(), index))
                        .governmentPensions(NominalAndReal.each(pensions, index))
                        .childBenefits(
                                accountsYear.childBenefits().isEmpty()
                                        ? null
                                        : NominalAndReal.each(accountsYear.childBenefits(), index))
                        .salesTaxCredits(
                                accountsYear.salesTaxCredits().isEmpty()
                                        ? null
                                        : NominalAndReal.each(accountsYear.salesTaxCredits(), index))
                        .overpayments(overpayments(accountsYear, year.afterPlan(), index))
                        .spending(NominalAndReal.amounts(spending.spent(), index))
                        .taxableBenefits(NominalAndReal.amounts(budget.taxableBenefits(), index))
                        .deemedInterest(NominalAndReal.amounts(accountsYear.deemedInterest(), index))
                        .spendingByGroup(NominalAndReal.ofNullable(GroupTotals.of(expenses, spending.spent()), index))
                        .corporatePaidByGroup(NominalAndReal.ofNullable(
                                GroupTotals.of(
                                        expenses.stream()
                                                .filter(e -> e.findPaidBy().isPresent()
                                                        || spending.corporatePaid()
                                                                .getOrDefault(e.getId(), Money.ZERO)
                                                                .isPositive())
                                                .toList(),
                                        spending.corporatePaid()),
                                index))
                        .lifeInsurance(NominalAndReal.each(spending.lifeInsurance(), index))
                        .transfers(NominalAndReal.amounts(transferred, index))
                        .transfersByGroup(NominalAndReal.ofNullable(GroupTotals.of(transfers, transferred), index))
                        .accounts(NominalAndReal.each(accounts, index))
                        .contributionRoom(NominalAndReal.each(accountsYear.contributionRoom(), index))
                        .taxes(NominalAndReal.each(booked.taxes(), index))
                        .dependantTaxes(
                                reportedDependantTaxes.isEmpty()
                                        ? null
                                        : NominalAndReal.each(reportedDependantTaxes, index))
                        .corporateFunding(NominalAndReal.each(accountsYear.corporateDividends(), index))
                        .dividends(NominalAndReal.each(dividends, index))
                        .properties(NominalAndReal.amounts(year.propertyValues(), index))
                        .debts(year.debts().isEmpty() ? null : NominalAndReal.each(year.debts(), index))
                        .provinces(year.provinces())
                        .incomeBands(
                                year.incomeBands().isEmpty() ? null : NominalAndReal.each(year.incomeBands(), index))
                        .lossCarryBacks(
                                year.lossCarryBacks().isEmpty()
                                        ? null
                                        : NominalAndReal.each(year.lossCarryBacks(), index))
                        .lossCarryBackRefundRepaid(NominalAndReal.amounts(year.lossCarryBackRefundRepaid(), index))
                        .giftCarryBacks(
                                year.giftCarryBacks().isEmpty()
                                        ? null
                                        : NominalAndReal.each(year.giftCarryBacks(), index))
                        .spousalLoans(
                                accountsYear.spousalLoans().isEmpty()
                                        ? null
                                        : NominalAndReal.each(accountsYear.spousalLoans(), index))
                        .dependants(dependantYears == null ? null : NominalAndReal.each(dependantYears, index))
                        .respEap(accountsYear.respEap())
                        .respAip(accountsYear.respAip())
                        .build())
                .corporations(NominalAndReal.each(corporateYears, index))
                .interCorporateLoans(
                        corporations.interCorporateLoans().isEmpty()
                                ? null
                                : NominalAndReal.each(corporations.interCorporateLoans(), index))
                .trusts(NominalAndReal.each(trustYears(year.trusts()), index))
                .nominal(nominal)
                .real(nominal.deflate(index))
                .trace(year.trace())
                .build();
    }

    /** Per-dependant rolled-up balances, flows, and tax for a year (null when the plan has no dependants). */
    private static @Nullable Map<PersonId, DependantYear> dependants(
            ProjectionRequest request,
            Map<AccountId, AccountYear> accounts,
            Map<PersonId, PersonalTax> dependantTaxes,
            Map<PersonId, PersonDividends> dividends,
            Map<PersonId, Dividends> dependantDividends,
            List<TrustYear> trusts) {
        var dependants = request.getDependants();
        if (dependants.isEmpty()) {
            return null;
        }
        var result = new LinkedHashMap<PersonId, DependantYear>();
        for (var dep : dependants) {
            var depId = dep.getId();
            var opening = Money.ZERO;
            var cash = Money.ZERO;
            var registered = Money.ZERO;
            var nonRegistered = Money.ZERO;
            var deposits = Money.ZERO;
            var withdrawals = Money.ZERO;
            var growth = Money.ZERO;
            var accountIncome = Money.ZERO;
            for (var account : request.getAccounts()) {
                if (!depId.equals(account.findOwnerId().orElse(null))) {
                    continue;
                }
                var ay = accounts.get(account.getId());
                if (ay == null) {
                    continue;
                }
                opening = opening.plus(ay.opening());
                deposits = deposits.plus(ay.deposits());
                withdrawals = withdrawals.plus(ay.withdrawals());
                growth = growth.plus(ay.growth());
                accountIncome = accountIncome.plus(ay.income());
                switch (account) {
                    case CashAccount _ -> cash = cash.plus(ay.closing());
                    case NonRegisteredAccount _ -> nonRegistered = nonRegistered.plus(ay.closing());
                    case TfsaAccount _ -> registered = registered.plus(ay.closing());
                    case FhsaAccount _ -> registered = registered.plus(ay.closing());
                    case RespAccount _ -> registered = registered.plus(ay.closing());
                    case RrspAccount _ -> registered = registered.plus(ay.closing());
                    case SpousalRrspAccount _ -> registered = registered.plus(ay.closing());
                    case LockedInAccount _ -> registered = registered.plus(ay.closing());
                    case ShareholderLoanAccount _ -> {}
                    case DueFromShareholderAccount _ -> {}
                }
            }
            var depDiv = dividends.get(depId);
            var enteredDiv = dependantDividends.get(depId);
            var divTotal = (depDiv == null ? Money.ZERO : depDiv.byType().total())
                    .plus(enteredDiv == null ? Money.ZERO : enteredDiv.total());
            var trustDist = Money.ZERO;
            for (var trust : trusts) {
                for (var payout : trust.paidOut()) {
                    if (payout.toDependant() && depId.equals(payout.personId())) {
                        trustDist = trustDist.plus(payout.total());
                    }
                }
            }
            var depTax = dependantTaxes.get(depId);
            var totalIncome = depTax == null || depTax.totalIncome() == null ? Money.ZERO : depTax.totalIncome();
            var totalTax = depTax == null ? Money.ZERO : depTax.totalTax();
            result.put(
                    depId,
                    DependantYear.builder()
                            .opening(opening)
                            .cash(cash)
                            .registered(registered)
                            .nonRegistered(nonRegistered)
                            .closing(cash.plus(registered).plus(nonRegistered))
                            .deposits(deposits)
                            .withdrawals(withdrawals)
                            .growth(growth)
                            .accountIncome(accountIncome)
                            .dividends(divTotal)
                            .trustDistributions(trustDist)
                            .income(totalIncome)
                            .tax(totalTax)
                            .build());
        }
        return result;
    }

    /** The year's benefit overpayments: what its balance takes, and in the last year what the estate owes. */
    private static @Nullable Map<PersonId, NominalAndReal<BenefitOverpayments>> overpayments(
            AccountsYear accountsYear, AccountSimulation.AfterPlan afterPlan, Factor index) {
        var all = new LinkedHashMap<>(accountsYear.overpayments());
        afterPlan.overpayments().forEach((id, overpaid) -> all.merge(id, overpaid, BenefitOverpayments::plus));
        return all.isEmpty() ? null : NominalAndReal.each(all, index);
    }

    /**
     * The payments the year's settlement refunded (each Step 6's lines 45300, 45200 and 47900) that the returns as
     * settled don't deem paid (ITA s. 122.7(2), 122.51(2)): the last death's gains on its shares and real estate, worked
     * out after the run, can take them away on the final return, whose balance owing then includes them, as can a
     * rework of the last year (the estate's to pay). Not tax. An earlier year's rework takes them away with a later
     * balance.
     */
    private static Money benefitTakenAway(Map<PersonId, PersonalTax> taxes, Map<PersonId, T1Step6> step6) {
        Money taken = Money.ZERO;
        for (var entry : step6.entrySet()) {
            var tax = taxes.get(entry.getKey());
            Money reported = tax == null ? Money.ZERO : tax.paymentsDeemed().total();
            taken = taken.plus(
                    entry.getValue().paymentsDeemed().total().minus(reported).atLeastZero());
        }
        return taken;
    }

    static YearFlows flows(DatedPlan plan, Inputs year) {
        var booked = Booked.of(
                plan,
                year,
                year.householdTax(),
                BookedSpending.totalSpent(
                        year.accounts().booked(),
                        year.corporations().calendarBooked().values()));
        return YearFlows.builder()
                .amounts(flows(year, booked))
                .tables(Stream.of(
                                booked.taxes().values().stream().map(PersonalTax::tables),
                                year.dependantTaxes().values().stream().map(PersonalTax::tables),
                                year.accounts().contributionRoom().values().stream()
                                        .map(PersonRoom::tables))
                        .flatMap(s -> s)
                        .collect(TablesUsed.summing()))
                .build();
    }

    @Builder(toBuilder = true)
    record YearFlows(FlowAmounts amounts, TablesUsed tables) {

        YearFlows {
            requireNonNull(amounts);
            requireNonNull(tables);
        }
    }

    private static FlowAmounts flows(Inputs year, Booked booked) {
        var accountsYear = year.accounts();
        return FlowAmounts.builder()
                .income(booked.income().total())
                .governmentPensions(
                        booked.pensions().values().stream().reduce(GovernmentPensions.NONE, GovernmentPensions::plus))
                .childBenefits(accountsYear.childBenefits().values().stream()
                        .map(ChildBenefits::total)
                        .collect(Money.summing()))
                .salesTaxCredits(accountsYear.salesTaxCredits().values().stream()
                        .map(SalesTaxCredits::total)
                        .collect(Money.summing()))
                .payrollDeductions(accountsYear.payrollDeductions())
                .spending(booked.spent())
                .transfers(accountsYear.deposits())
                .withdrawals(accountsYear.withdrawals())
                .personalTax(accountsYear.tax())
                .probate(accountsYear.probatePaid())
                .charitableGiftsByWill(
                        accountsYear.giftsByWillPaid().isPositive() ? accountsYear.giftsByWillPaid() : null)
                .shortfall(accountsYear.shortfall())
                .corporateTax(year.corporations().netTaxAsFiled())
                .corporateReassessedTax(year.corporations()
                        .allRows()
                        .map(CorporateYear::reassessedTax)
                        .collect(Money.summing()))
                .sharesFinalReturnTax(year.sharesFinalReturnTax())
                .sharesEstateTax(year.sharesEstateTax())
                .realEstateFinalReturnTax(year.realEstateFinalReturnTax())
                .reassessedTax(accountsYear
                        .reassessedTax()
                        .plus(year.afterPlan().tax())
                        .plus(year.carryBackAfterPlan())
                        .plus(year.estateCarryBack()))
                .trustTax(year.trusts().stream().map(t -> t.tax().totalTax()).collect(Money.summing()))
                .estateTax(year.estateTax().isPositive() ? year.estateTax() : null)
                .build();
    }

    @Builder(toBuilder = true)
    private record Booked(
            BookedIncome income,
            Money spent,
            Map<PersonId, PersonalTax> taxes,
            Map<PersonId, GovernmentPensions> pensions) {

        Booked {
            taxes = Maps.copyOf(taxes);
            pensions = Maps.copyOf(pensions);
        }

        static Booked of(
                DatedPlan plan,
                Inputs year,
                BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, PersonalTax>> householdTax,
                Money spent) {
            var accountsYear = year.accounts();
            var request = plan.request();
            var income = BookedIncome.of(accountsYear, request.getIncomes());
            var taxes = withStep6Lines(
                    householdTax.apply(year.budget().year(), accountsYear.returnAmounts()), accountsYear.step6());
            return Booked.builder()
                    .income(income)
                    .spent(spent)
                    .taxes(taxes)
                    .pensions(governmentPensions(
                            income,
                            accountsYear.gis(),
                            accountsYear.allowance(),
                            accountsYear.provincialGisSupplements(),
                            taxes))
                    .build();
        }

        /** The CPP overpayment (Schedule 8) on each return, as its Step 6 has it. */
        private static Map<PersonId, PersonalTax> withStep6Lines(
                Map<PersonId, PersonalTax> taxes, Map<PersonId, T1Step6> step6) {
            var with = new LinkedHashMap<PersonId, PersonalTax>();
            taxes.forEach((id, tax) -> {
                var returned = step6.get(id);
                with.put(id, returned == null ? tax : tax.withStep6Lines(returned.cppOverpayment()));
            });
            return with;
        }
    }

    private static Map<TransferId, Money> transferred(Map<TransferId, Money> booked, List<Transfer> transfers) {
        var moved = new LinkedHashMap<TransferId, Money>();
        transfers.forEach(t -> moved.put(t.getId(), Money.ZERO));
        booked.forEach((id, amount) -> moved.merge(id, amount, Money::plus));
        return moved;
    }

    private static FundingSources sources(BookedIncome income, AccountsYear accounts) {
        Money pensions = income.pensions();
        Money gis = accounts.gis().values().stream().map(GisAmounts::total).collect(Money.summing());
        Money allowance = Money.sum(accounts.allowance().values());
        Money provincialGisSupplements =
                Money.sum(accounts.provincialGisSupplements().values());
        Money corporate = accounts.fundingDividends().plus(accounts.fundingCapitalReturned());
        return FundingSources.builder()
                .income(income.total().minus(pensions))
                .governmentPensions(pensions.plus(gis).plus(allowance).plus(provincialGisSupplements))
                .childBenefits(accounts.childBenefits().values().stream()
                        .map(ChildBenefits::total)
                        .collect(Money.summing()))
                .salesTaxCredits(accounts.salesTaxCredits().values().stream()
                        .map(SalesTaxCredits::total)
                        .collect(Money.summing()))
                .accountWithdrawals(accounts.withdrawals().minus(corporate))
                .corporateFunding(corporate)
                .plannedWithdrawals(accounts.plannedWithdrawals())
                .requiredWithdrawals(accounts.requiredWithdrawals())
                .shareholderLoanRepayments(accounts.shareholderLoanRepayments())
                .taxRefunds(accounts.taxRefunds())
                .deathBenefits(accounts.deathBenefits())
                .borrowing(accounts.borrowed().isPositive() ? accounts.borrowed() : null)
                .build();
    }

    // T1 line 25000.
    private static Map<PersonId, GovernmentPensions> governmentPensions(
            BookedIncome income,
            Map<PersonId, GisAmounts> gis,
            Map<PersonId, Money> allowance,
            Map<PersonId, Money> provincialGisSupplements,
            Map<PersonId, PersonalTax> taxes) {
        var pensions = new LinkedHashMap<PersonId, GovernmentPensions>();
        income.cpp().forEach((id, cpp) -> {
            var tax = taxes.get(id);
            Money recovery = tax == null ? Money.ZERO : tax.oasRecovery();
            Money oas = income.oas().getOrDefault(id, Money.ZERO);
            Money oasRecovery = recovery.min(oas);
            pensions.put(
                    id,
                    GovernmentPensions.builder()
                            .cpp(cpp)
                            .oas(OasAmounts.builder()
                                    .gross(oas)
                                    .recovery(oasRecovery)
                                    .build())
                            .gis(gis.getOrDefault(id, GisAmounts.NONE))
                            .allowance(allowance.getOrDefault(id, Money.ZERO))
                            .supplementsRecovery(recovery.minus(oasRecovery))
                            .provincialGisSupplement(provincialGisSupplements.getOrDefault(id, Money.ZERO))
                            .build());
        });
        return pensions;
    }

    /**
     * The year's incomes as booked: each income's gross (every income listed, in the plan's order), each person's CPP
     * and OAS (everyone listed), and the total, dividend incomes from plan corporations included.
     */
    @Builder(toBuilder = true)
    private record BookedIncome(
            Map<IncomeId, Money> byIncome, Map<PersonId, CppPensions> cpp, Map<PersonId, Money> oas, Money total) {

        BookedIncome {
            byIncome = Maps.copyOf(byIncome);
            cpp = Maps.copyOf(cpp);
            oas = Maps.copyOf(oas);
        }

        static BookedIncome of(AccountsYear accountsYear, List<Income> incomes) {
            var byIncome = new LinkedHashMap<IncomeId, Money>();
            incomes.forEach(
                    i -> byIncome.put(i.getId(), accountsYear.receivedByIncome().getOrDefault(i.getId(), Money.ZERO)));
            return BookedIncome.builder()
                    .byIncome(byIncome)
                    .cpp(accountsYear.cpp())
                    .oas(accountsYear.oas())
                    .total(accountsYear.incomeReceived())
                    .build();
        }

        Money pensions() {
            return cpp.values().stream()
                    .map(CppPensions::total)
                    .collect(Money.summing())
                    .plus(oas.values().stream().collect(Money.summing()));
        }
    }

    private static Map<CorporationId, CorporateYear> withFreezesAndDebts(
            Map<CorporationId, CorporateYear> corporations,
            Map<CorporationId, CorporateYear.Freeze> freezes,
            Map<CorporationId, Map<DebtId, DebtYear>> corporateDebts) {
        boolean anyAssetsOrDebts = false;
        for (var c : corporations.values()) {
            var earlier = c.earlierYear();
            if (!c.realProperty().isZero()
                    || !c.bankDebts().isZero()
                    || (earlier != null
                            && (!earlier.realProperty().isZero()
                                    || !earlier.bankDebts().isZero()))) {
                anyAssetsOrDebts = true;
                break;
            }
        }
        if (freezes.isEmpty() && corporateDebts.isEmpty() && !anyAssetsOrDebts) {
            return corporations;
        }
        var years = new LinkedHashMap<CorporationId, CorporateYear>();
        corporations.forEach((id, c) -> {
            var updated = freezes.containsKey(id) ? c.withFreeze(getRequired(freezes, id)) : c;
            var earlier = updated.earlierYear();
            if (earlier != null
                    && (!earlier.realProperty().isZero() || !earlier.bankDebts().isZero())) {
                updated = updated.toBuilder()
                        .earlierYear(earlier.toBuilder()
                                .netAssets(earlier.netAssets()
                                        .plus(earlier.realProperty())
                                        .minus(earlier.bankDebts()))
                                .build())
                        .build();
            }
            var debts = corporateDebts.getOrDefault(id, Map.of());
            boolean hasDebts = !debts.isEmpty();
            if (hasDebts
                    || !updated.realProperty().isZero()
                    || !updated.bankDebts().isZero()) {
                var builder = updated.toBuilder()
                        .netAssets(
                                updated.netAssets().plus(updated.realProperty()).minus(updated.bankDebts()));
                if (hasDebts) {
                    builder.debts(debts);
                }
                updated = builder.build();
            }
            years.put(id, updated);
        });
        return years;
    }

    /** The year's trusts by id, in the plan's order: a trust has one T3 a year (the plan's deaths fall on December 31). */
    private static Map<TrustId, TrustYear> trustYears(List<TrustYear> trusts) {
        var byId = new LinkedHashMap<TrustId, TrustYear>();
        for (var trust : trusts) {
            if (byId.put(trust.trustId(), trust) != null) {
                throw new IllegalStateException("two T3s in " + trust.year() + " for trust " + trust.trustId());
            }
        }
        return byId;
    }

    /**
     * The corporations' net assets at the year's end: each one's own plus its unsold real property, less its bank debts
     * as of that same date (matching {@link #withFreezesAndDebts}).
     */
    private static Money netAssets(Map<CorporationId, CorporateYear> corporations) {
        Money total = Money.ZERO;
        for (var c : corporations.values()) {
            total = total.plus(c.netAssets().plus(c.realProperty()).minus(c.bankDebts()));
        }
        return total;
    }

    private static Map<PersonId, Integer> ages(Map<PersonId, Integer> people, List<Dependant> dependants, Year year) {
        var ages = new LinkedHashMap<>(people);
        dependants.stream()
                .filter(d -> d.ageIn(year) >= 0 && d.isAliveIn(year))
                .forEach(d -> ages.put(d.getId(), d.ageIn(year)));
        return ages;
    }

    static Map<PersonId, PersonDividends> dividends(
            List<HouseholdFlow.Income> received, List<Income> incomes, Map<CorporationId, DividendSplit> funding) {
        var payerOf = new HashMap<IncomeId, PersonDividends.Payer>();
        incomes.forEach(i -> payerOf.put(
                i.getId(),
                i.findPayerId()
                        .<PersonDividends.Payer>map(PersonDividends.Payer.Corporation::of)
                        .orElse(PersonDividends.Payer.Other.OTHER)));
        // personId → payer → the dividends from it
        var amounts = new LinkedHashMap<PersonId, Map<PersonDividends.Payer, Dividends>>();
        BiConsumer<PersonId, Map.Entry<PersonDividends.Payer, Dividends>> add =
                (person, paid) -> amounts.computeIfAbsent(person, _ -> new LinkedHashMap<>())
                        .merge(paid.getKey(), paid.getValue(), Dividends::plus);
        for (var p : received) {
            if (p.origin() == FlowOrigin.STRATEGY) {
                continue;
            }
            p.character().findDividendType().ifPresent(type -> {
                var payer = p.findPayerId()
                        .<PersonDividends.Payer>map(PersonDividends.Payer.Corporation::of)
                        .orElseGet(() -> p.findIncomeId()
                                .map(id -> payerOf.getOrDefault(id, PersonDividends.Payer.Other.OTHER))
                                .orElse(PersonDividends.Payer.Other.OTHER));
                add.accept(p.personId(), Map.entry(payer, Dividends.of(type, p.gross())));
            });
        }
        funding.forEach((corporationId, split) -> {
            var payer = PersonDividends.Payer.Corporation.of(corporationId);
            split.received().forEach((person, paid) -> add.accept(person, Map.entry(payer, paid)));
            split.toOthers()
                    .forEach(part -> part.holderId()
                            .findPerson()
                            .ifPresent(person -> add.accept(person, Map.entry(payer, part.dividends()))));
        });
        var result = new LinkedHashMap<PersonId, PersonDividends>();
        amounts.forEach((person, payers) -> result.put(
                person,
                PersonDividends.builder()
                        .byType(payers.values().stream().reduce(Dividends.NONE, Dividends::plus))
                        .byPayer(payers)
                        .build()));
        return result;
    }
}
