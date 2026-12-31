package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.estate.SharesAtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import com.jagsits.financial.planning.budget.BudgetProjector.BudgetYear;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.household.projector.AccountSimulation;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import com.jagsits.financial.planning.projection.trust.TrustYear;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts;
import com.jagsits.financial.planning.shareholder.Freezes;
import com.jagsits.financial.planning.shareholder.SharesAtLastDeath;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A plan's run, as {@link PlanProjection#projected} gives it. Public as that bean's answer, which a proxy of the bean (the
 * counts' test) must reach; only this package uses it.
 *
 * @param earlierShares       year → the shares taxed at an earlier death with no one to inherit them
 * @param lastRealEstateGains the gains on real estate at the last death, on its final return but not in the run (the
 *                            estate pays the tax); an earlier death's are booked in the run
 */
@Builder(toBuilder = true)
public record ProjectedPlan(
        DatedPlan plan,
        Map<Year, BudgetYear> budgetYears,
        List<IncomeYear> incomeYears,
        DependantIncomes dependantIncomes,
        ClassDividendPayouts payouts,
        LifeInsuranceFlows lifeInsurance,
        Map<CorporationId, TosiFree> tosiFree,
        HouseholdTax householdTax,
        PlanRun run,
        UnpaidIncomes unpaidIncomes,
        List<Warning> dividendElections,
        List<Warning> unsettledPayments,
        Freezes.Result freezes,
        SharesAtLastDeath.Result shares,
        Map<Year, SharesAtLastDeath.Result> earlierShares,
        Map<PersonId, Money> lastRealEstateGains,
        Map<Year, Map<PropertyId, Money>> propertyValues,
        Map<Year, Map<DebtId, DebtYear>> debtYears,
        Map<CorporationId, Map<Year, Map<DebtId, DebtYear>>> corporateDebtYears,
        List<Estate> estates,
        List<TrustYear> trusts,
        TablesUsed realPropertyTables) {

    public ProjectedPlan {
        requireNonNull(plan);
        budgetYears = unmodifiableMap(new LinkedHashMap<>(budgetYears));
        incomeYears = List.copyOf(incomeYears);
        dependantIncomes = dependantIncomes == null ? DependantIncomes.NONE : dependantIncomes;
        requireNonNull(payouts);
        requireNonNull(lifeInsurance);
        tosiFree = unmodifiableMap(new LinkedHashMap<>(tosiFree));
        requireNonNull(householdTax);
        requireNonNull(run);
        requireNonNull(unpaidIncomes);
        dividendElections = List.copyOf(dividendElections);
        unsettledPayments = List.copyOf(unsettledPayments);
        requireNonNull(freezes);
        requireNonNull(shares);
        earlierShares = unmodifiableMap(new LinkedHashMap<>(earlierShares));
        lastRealEstateGains = unmodifiableMap(new LinkedHashMap<>(lastRealEstateGains));
        propertyValues = unmodifiableMap(new LinkedHashMap<>(propertyValues));
        debtYears = unmodifiableMap(new LinkedHashMap<>(debtYears));
        corporateDebtYears =
                corporateDebtYears == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(corporateDebtYears));
        estates = List.copyOf(estates);
        trusts = List.copyOf(trusts);
    }

    SharesAtLastDeath.Result sharesIn(Year year) {
        return year.equals(plan.timeline().getLastYear())
                ? shares
                : earlierShares.getOrDefault(year, SharesAtLastDeath.Result.NONE);
    }

    /** The shares at death calculator's request that gives the year's shares at a death, if they're taxed in it. */
    Optional<SharesAtDeathRequest> sharesAtDeathRequest(Year year) {
        return sharesIn(year).findRequest();
    }

    private Map<PersonId, Money> realEstateGainsIn(Year year) {
        return year.equals(plan.timeline().getLastYear()) ? lastRealEstateGains : Map.of();
    }

    /**
     * What the family's shares give the heirs at the end, outside the household's estate: the dependants'; what an
     * earlier death's estate holding shares for heirs in the plan was paid for them on its wind-up the day after the
     * death's year, the way taken, less their tax at that death (its final return's and its own), once, with what the
     * policies it took in kind then bring it later (a claim, less their value then and the premiums); and the trusts'
     * cash and investments at the last year's end, less the T3 tax they still owe, as its line 78 writes it, to the
     * cent (held for the family, untaxed at the death as their shares are). An earlier estate that left the household
     * isn't the family's: it reports its own on its estates row (docs/model/estates.md).
     */
    Money familyShares() {
        Year last = plan.timeline().getLastYear();
        return shares.familyShares()
                .plus(estatesHeld(last))
                .plus(run.accountsIn(last).dependantBalances())
                .plus(trusts.stream()
                        .filter(t -> t.year().equals(last))
                        .map(t -> t.cash().plus(t.investments()).minus(t.step5().balanceOwingOrRefund()))
                        .collect(Money.summing()));
    }

    /**
     * What earlier deaths' estates holding shares for heirs in the plan hold at the end of the year (the owner's
     * decision, 2026-11-30, docs/model/estates.md): from the year of each one's wind-up, the day after the year of the
     * death, what it was paid for the shares less their tax at that death, not growing, with what the policies it holds
     * have brought it by then; none before, and none for an estate that left the household.
     */
    Money estatesHeld(Year year) {
        return Objects.requireNonNullElse(estatesHolding(year), Money.ZERO);
    }

    /** {@link #estatesHeld}, but null where no such estate holds anything yet, a zero only where one holds nothing. */
    @Nullable
    Money estatesHolding(Year year) {
        var events = plan.events();
        var held = earlierShares.entrySet().stream()
                .filter(died -> died.getKey().isBefore(year))
                .flatMap(died -> died.getValue().shares().entrySet().stream()
                        .filter(holding -> !events.estateLeavesHousehold(holding.getKey()))
                        .map(holding -> holding.getValue()
                                .toHeirs()
                                .minus(holding.getValue().finalReturnTax())
                                .minus(holding.getValue().estateTax())
                                .plus(died.getValue().estatesPolicies(holding.getKey(), year))))
                .toList();
        return held.isEmpty() ? null : Money.sum(held);
    }

    private Map<CorporationId, CorporateYear.Freeze> freezesIn(CorporationsYear corporations, Year year) {
        var each = new LinkedHashMap<CorporationId, CorporateYear.Freeze>();
        corporations
                .corporations()
                .keySet()
                .forEach(id -> freezes.findIn(id, year).ifPresent(f -> each.put(id, f)));
        return each;
    }

    private Map<PersonId, IncomeBand> incomeBands(Year year) {
        var events = plan.events();
        var bands = new LinkedHashMap<PersonId, IncomeBand>();
        for (var person : plan.timeline().people()) {
            if (!events.isAlive(person.getId(), year)) {
                continue;
            }
            var floor = plan.policy().findFloor(person, year, events);
            var ceiling = plan.policy().findCeiling(person, year, events);
            if (floor.isPresent() || ceiling.isPresent()) {
                bands.put(
                        person.getId(),
                        IncomeBand.builder()
                                .floor(floor.orElse(null))
                                .ceiling(ceiling.orElse(null))
                                .build());
            }
        }
        return bands;
    }

    /**
     * The year's household returns where the shares at death calculator filed them with the shares' gains: the year's
     * response's finalReturns, filed on the year's incomes as reworked with any real estate gains (PlanEstates), so
     * none is filed again here.
     */
    private Optional<PersonalTaxResponse> finalReturnsIn(Year year) {
        return sharesIn(year).findFinalReturns();
    }

    Optional<PersonalTaxResponse> sharesFinalReturns(Year year) {
        return finalReturnsIn(year);
    }

    Optional<SharesAtDeath> sharesAnswer(Year year) {
        return Optional.ofNullable(sharesIn(year).answer());
    }

    /**
     * The year's returns, in the plan's order: the final returns' (the response answers the request it was filed on
     * alone, the year's own incomes as reworked with the real estate's gains, so no other), and the nil return of each
     * who died before the year, whom the request leaves out, as {@code nilReturns} files it alone (HouseholdTax).
     */
    private Map<PersonId, PersonalTax> filed(
            PersonalTaxResponse finalReturns,
            Year year,
            Year asked,
            Map<PersonId, ReturnAmounts> incomes,
            BiFunction<Year, Map<PersonId, ReturnAmounts>, Map<PersonId, PersonalTax>> nilReturns) {
        var accounts = run.accountsIn(year);
        if (!asked.equals(year)
                || !householdTax
                        .request(
                                year,
                                SharesAtLastDeath.withRealEstateGains(
                                        householdTax.asReworked(year, incomes), realEstateGainsIn(year)),
                                accounts.step6(),
                                accounts.workersBenefitAdvances())
                        .equals(sharesIn(year).findRequest().orElseThrow().getFinalReturns())) {
            throw new IllegalStateException("The final returns of " + year + " answer the request filed on them alone");
        }
        var diedBefore = new LinkedHashMap<PersonId, ReturnAmounts>();
        incomes.forEach((id, amounts) -> {
            if (!finalReturns.people().containsKey(id)) {
                diedBefore.put(id, amounts);
            }
        });
        var nil = diedBefore.isEmpty() ? Map.<PersonId, PersonalTax>of() : nilReturns.apply(year, diedBefore);
        var taxes = new LinkedHashMap<PersonId, PersonalTax>();
        plan.request().getTaxpayers().forEach(p -> {
            var person = finalReturns.people().get(p.getId());
            var tax = person == null ? nil.get(p.getId()) : person.tax();
            if (tax != null) {
                taxes.put(p.getId(), tax);
            }
        });
        // Any other return the filings give, after the plan's, as HouseholdTax keeps them.
        finalReturns.people().forEach((id, person) -> taxes.putIfAbsent(id, person.tax()));
        nil.forEach(taxes::putIfAbsent);
        return taxes;
    }

    /** What the year's carry-backs decided after the run change of the tax its deaths' estates pay. */
    private Money estatesAfterRun(Year year) {
        return Money.sum(
                householdTax.estatesAfterRun().getOrDefault(year, Map.of()).values());
    }

    PersonalTaxRequest personalTaxRequest(Year year) {
        var filed = finalReturnsIn(year).flatMap(_ -> sharesIn(year).findFinalReturnsRequest());
        if (filed.isPresent()) {
            return filed.get();
        }
        var withRealEstate = SharesAtLastDeath.withRealEstateGains(
                householdTax.asReworked(year, run.accountsIn(year).returnAmounts()), realEstateGainsIn(year));
        return householdTax.request(
                year,
                sharesIn(year).withGains(withRealEstate),
                run.accountsIn(year).step6(),
                run.accountsIn(year).workersBenefitAdvances());
    }

    YearResults.Inputs inputs(Year year, boolean explain) {
        var accounts = run.accountsIn(year);
        var corporations = run.corporationsIn(year);
        var taxedShares = sharesIn(year);
        var gains = realEstateGainsIn(year);
        var finalReturns = finalReturnsIn(year);
        var provinces = new LinkedHashMap<PersonId, Province>();
        plan.request().getTaxpayers().stream()
                .filter(p -> plan.events().isAlive(p.getId(), year))
                .forEach(p -> provinces.put(p.getId(), p.provinceIn(year)));
        // As they stand now: a rework since may have cut them, as the returns shown are reworked.
        var carryBacks = householdTax.carryBacksNow(year);
        return YearResults.Inputs.builder()
                .budget(getRequired(budgetYears, year))
                .accounts(accounts)
                .corporations(corporations)
                .householdTax((y, incomes) -> {
                    if (finalReturns.isPresent()) {
                        return filed(finalReturns.get(), year, y, incomes, householdTax::of);
                    }
                    var withRealEstate =
                            SharesAtLastDeath.withRealEstateGains(householdTax.asReworked(y, incomes), gains);
                    return householdTax.of(y, taxedShares.withGains(withRealEstate));
                })
                .reportedTax((y, incomes) -> {
                    // Personal tax writes each return's marginal rate on the PersonalTax it returns.
                    if (finalReturns.isPresent()) {
                        return filed(finalReturns.get(), year, y, incomes, householdTax::reported);
                    }
                    var withRealEstate =
                            SharesAtLastDeath.withRealEstateGains(householdTax.asReworked(y, incomes), gains);
                    return householdTax.reported(y, taxedShares.withGains(withRealEstate));
                })
                .settledTax((y, incomes) -> {
                    // The last year's as reworked: the response's; an earlier year's without later-year reworks.
                    if (year.equals(plan.timeline().getLastYear()) && finalReturns.isPresent()) {
                        return filed(finalReturns.get(), year, y, incomes, householdTax::of);
                    }
                    var settled =
                            y.equals(plan.timeline().getLastYear()) ? householdTax.asReworked(y, incomes) : incomes;
                    return householdTax.of(
                            y, taxedShares.withGains(SharesAtLastDeath.withRealEstateGains(settled, gains)));
                })
                .dependantTaxes(householdTax.dependantPersonalTaxes(year))
                .reportedDependantTaxes(() -> householdTax.reportedDependants(year))
                .dependantDividends(dependantIncomes.dividendsIn(year))
                .realEstateFinalReturnTax(
                        gains.isEmpty()
                                ? Money.ZERO
                                : totalTax(householdTax.of(
                                                year,
                                                SharesAtLastDeath.withRealEstateGains(
                                                        householdTax.asReworked(year, accounts.returnAmounts()),
                                                        gains)))
                                        .minus(totalTax(householdTax.of(
                                                year, householdTax.asReworked(year, accounts.returnAmounts())))))
                .sharesFinalReturnTax(taxedShares.finalReturnTax())
                .afterPlan(
                        year.equals(plan.timeline().getLastYear()) ? run.afterPlan() : AccountSimulation.AfterPlan.NONE)
                .trusts(trusts.stream().filter(t -> t.year().equals(year)).toList())
                .lossCarryBacks(carryBacks)
                .lossCarryBackRefundRepaid(householdTax.refundsRepaid(year, carryBacks))
                .giftCarryBacks(householdTax.giftCarryBacks(year))
                .sharesEstateTax(taxedShares.estateTax())
                .estateTax(estates.stream()
                        .filter(e -> Year.from(e.date()).equals(year))
                        .map(Estate::nonSharesEstateTax)
                        .collect(Money.summing()))
                .carryBackAfterPlan(
                        year.equals(plan.timeline().getLastYear())
                                ? estatesAfterRun(year).plus(householdTax.householdAfterRun())
                                : Money.ZERO)
                .estateCarryBack(year.equals(plan.timeline().getLastYear()) ? Money.ZERO : estatesAfterRun(year))
                .estatesHeld(estatesHolding(year))
                .propertyValues(propertyValues.getOrDefault(year, Map.of()))
                .debts(mergeDebts(debtYears.getOrDefault(year, Map.of()), accounts.dynamicDebts()))
                .corporateDebts(corporateDebtsIn(year, corporations))
                .provinces(provinces)
                .incomeBands(incomeBands(year))
                .freezes(freezesIn(corporations, year))
                .trace(
                        explain
                                ? YearTrace.builder()
                                        .household(accounts.booked())
                                        .paidBeforeStart(incomeYears.stream()
                                                .filter(y -> y.year().equals(year))
                                                .flatMap(y ->
                                                        IncomeFlows.paidBeforeStart(
                                                                plan.request().getIncomes(), y)
                                                                .stream())
                                                .toList())
                                        .corporations(corporations.calendarBooked())
                                        .t4Slips(incomeYears.stream()
                                                .filter(y -> y.year().equals(year))
                                                .flatMap(y -> y.t4s().stream())
                                                .toList())
                                        .build()
                                : null)
                .build();
    }

    private static Map<DebtId, DebtYear> mergeDebts(Map<DebtId, DebtYear> statics, Map<DebtId, DebtYear> dynamics) {
        if (dynamics.isEmpty()) {
            return statics;
        }
        if (statics.isEmpty()) {
            return dynamics;
        }
        var merged = new LinkedHashMap<>(statics);
        merged.putAll(dynamics);
        return merged;
    }

    private Map<CorporationId, Map<DebtId, DebtYear>> corporateDebtsIn(Year year, CorporationsYear corporations) {
        var byCorp = new LinkedHashMap<CorporationId, Map<DebtId, DebtYear>>();
        corporateDebtYears.forEach((corpId, years) -> {
            var debts = years.get(year);
            if (debts != null && !debts.isEmpty()) {
                byCorp.put(corpId, new LinkedHashMap<>(debts));
            }
        });
        corporations.corporations().forEach((corpId, corpYear) -> {
            var dynamic = corpYear.debts();
            if (dynamic != null && !dynamic.isEmpty()) {
                byCorp.computeIfAbsent(corpId, _ -> new LinkedHashMap<>()).putAll(dynamic);
            }
        });
        return byCorp;
    }

    private static Money totalTax(Map<PersonId, PersonalTax> taxes) {
        return taxes.values().stream().map(PersonalTax::totalTax).collect(Money.summing());
    }
}
