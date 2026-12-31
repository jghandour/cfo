package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.ElectedSplit;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.Household;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The household's returns with the pension split (T1032): each pensioner's split-pension amount as the year elects it,
 * up to what the returns let them split, and the returns with it and their claimants, chosen by the engine's {@link
 * Choosing} where the year leaves them out. One per engine, over its tables, claims and choosing.
 */
@RequiredArgsConstructor
final class SplitPensionReturns {

    /** One filing's returns and who claims what in it (null where there are no returns). */
    @Builder
    record Filed(Household household, HouseholdClaims.@Nullable Claimants claimants) {}

    private final IndexedByYear<TaxTables.Federal> federalTables;
    private final HouseholdClaims claims;
    private final Choosing choosing;

    /** The year's returns with each pensioner's split as the year elects it, or as {@code asElected} fixes it. */
    Filed returns(
            FilingYear year,
            Map<PersonId, TaxpayerIncome> incomes,
            HouseholdClaims.SeparateReturns separate,
            YearReturns returns) {
        var asElected = year.asElected();
        return asElected == null
                ? returnsSplitting(year, incomes, separate, returns)
                : returnsAsElected(year, incomes, asElected, separate, returns);
    }

    /** Each pensioner's split as the household's year elects it (T1032 line 22): none where neither of a couple gives one. */
    private Filed returnsSplitting(
            FilingYear year,
            Map<PersonId, TaxpayerIncome> given,
            HouseholdClaims.SeparateReturns separate,
            YearReturns returns) {
        var incomes = placed(year.year(), given, year.inflation());
        boolean twoOfACouple = year.couple() && incomes.size() == 2;
        return withSplit(
                year,
                returns,
                incomes,
                twoOfACouple ? electedSplits(year.year(), incomes, year.inflation()) : Map.of(),
                year.pensionSplitSearch(),
                separate);
    }

    private Filed returnsAsElected(
            FilingYear year,
            Map<PersonId, TaxpayerIncome> given,
            ElectedSplit elected,
            HouseholdClaims.SeparateReturns separate,
            YearReturns returns) {
        var incomes = placed(year.year(), given, year.inflation());
        var federal = federalTables.forYear(year.year(), year.inflation());
        boolean splits = year.couple()
                && incomes.size() == 2
                && incomes.containsKey(elected.fromId())
                && T1032.maySplit(federal, getRequired(incomes, elected.fromId()));
        return withSplit(
                year,
                returns,
                incomes,
                splits
                        ? Map.of(
                                elected.fromId(),
                                elected.amount()
                                        .min(T1032.maximumSplit(federal, getRequired(incomes, elected.fromId()))))
                        : Map.of(),
                Convergence.NONE,
                separate);
    }

    /** The incomes with each pensioner's split-pension amount ({@code splitsOut}) moved to the other of the couple. */
    Map<PersonId, TaxpayerIncome> applySplits(
            Year year,
            Map<PersonId, TaxpayerIncome> incomes,
            Map<PersonId, Money> splitsOut,
            InflationIndex inflation) {
        if (splitsOut.isEmpty()) {
            return incomes;
        }
        var ids = List.copyOf(incomes.keySet());
        var federal = federalTables.forYear(year, inflation);
        var split1 = new LinkedHashMap<PersonId, TaxpayerIncome>();
        for (var id : ids) {
            var income = getRequired(incomes, id);
            var split = income;
            Money out = splitsOut.getOrDefault(id, Money.ZERO);
            if (out.isPositive()) {
                split = T1032.withSplit(
                        split,
                        out.negate(),
                        T1032.qualifiedSplit(federal, income, out).negate());
            }
            for (var other : ids) {
                Money theirs = splitsOut.getOrDefault(other, Money.ZERO);
                if (!other.equals(id) && theirs.isPositive()) {
                    split = T1032.withSplit(
                            split, theirs, T1032.qualifiedSplit(federal, getRequired(incomes, other), theirs));
                }
            }
            split1.put(id, split);
        }
        return split1;
    }

    /** Each income with its RRIF payments placed as pension income from the age the credit reads. */
    Map<PersonId, TaxpayerIncome> placed(Year year, Map<PersonId, TaxpayerIncome> incomes, InflationIndex inflation) {
        if (incomes.values().stream().noneMatch(i -> i.pension().rrifPayments().isPositive())) {
            return incomes;
        }
        var placed = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes.forEach((id, income) -> placed.put(id, placed(year, income, inflation)));
        return placed;
    }

    TaxpayerIncome placed(Year year, TaxpayerIncome income, InflationIndex inflation) {
        return income.pension().rrifPayments().isPositive()
                ? income.pensionPlaced(
                        federalTables.forYear(year, inflation).getCredits().getPensionIncomeFromAge())
                : income;
    }

    /**
     * Each pensioner's split-pension amount as elected (T1032 line 22), up to what these returns let them split (line
     * 21): each of a couple may split to the other (s. 60.03(3)), neither netting the other's.
     */
    Map<PersonId, Money> electedSplits(Year year, Map<PersonId, TaxpayerIncome> incomes, InflationIndex inflation) {
        var federal = federalTables.forYear(year, inflation);
        var splits = new LinkedHashMap<PersonId, Money>();
        incomes.forEach((id, income) -> {
            var elected = income.elections().splitPensionAmount();
            if (elected != null && elected.isPositive() && T1032.maySplit(federal, income)) {
                splits.put(id, elected.min(T1032.maximumSplit(federal, income)));
            }
        });
        return splits;
    }

    /** Each pensioner's most they may split (T1032 line 21), on incomes from their slips. */
    Map<PersonId, Money> maximumSplitPensionAmounts(
            Year year, Map<PersonId, TaxpayerIncome> incomes, InflationIndex inflation) {
        var federal = federalTables.forYear(year, inflation);
        var maximums = new LinkedHashMap<PersonId, Money>();
        placed(year, incomes, inflation).forEach((id, income) -> {
            if (T1032.maySplit(federal, income)) {
                maximums.put(id, T1032.maximumSplit(federal, income));
            }
        });
        return maximums;
    }

    /** {@code splitsOut}: each pensioner's split-pension amount, to the other of the couple. */
    Filed withSplit(
            FilingYear year,
            YearReturns returns,
            Map<PersonId, TaxpayerIncome> incomes,
            Map<PersonId, Money> splitsOut,
            Convergence search,
            HouseholdClaims.SeparateReturns separate) {
        var ids = List.copyOf(incomes.keySet());
        var split1 = new LinkedHashMap<PersonId, TaxpayerIncome>();
        var received = new HashMap<PersonId, Money>();
        var federal = federalTables.forYear(year.year(), year.inflation());
        for (var id : ids) {
            var income = getRequired(incomes, id);
            var split = income;
            Money out = splitsOut.getOrDefault(id, Money.ZERO);
            if (out.isPositive()) {
                split = T1032.withSplit(
                        split,
                        out.negate(),
                        T1032.qualifiedSplit(federal, income, out).negate());
            }
            Money in = Money.ZERO;
            for (var other : ids) {
                Money theirs = splitsOut.getOrDefault(other, Money.ZERO);
                if (!other.equals(id) && theirs.isPositive()) {
                    split = T1032.withSplit(
                            split, theirs, T1032.qualifiedSplit(federal, getRequired(incomes, other), theirs));
                    in = in.plus(theirs);
                }
            }
            split1.put(id, split);
            received.put(id, in);
        }
        boolean twoOfACouple = year.couple() && ids.size() == 2;
        var withCredits = choosing.claims(claims, returns, split1, twoOfACouple, year, separate);
        var claimed = withCredits.incomes();
        var taxes = new LinkedHashMap<PersonId, PersonalTax>();
        claimed.forEach((id, income) -> {
            var pensioner = getRequired(incomes, id);
            var tax = returns.of(income);
            boolean maySplit = twoOfACouple && T1032.maySplit(federal, pensioner);
            Money splitOut = splitsOut.getOrDefault(id, Money.ZERO);
            var deductions = income.deductions();
            var selfEmployed = deductions.selfEmployedCpp();
            Schedule8Lines schedule8 = deductions.baseCppContributions().isPositive()
                            || deductions.enhancedCppContributions().isPositive()
                            || !income.sources().businesses().isEmpty()
                    ? Schedule8Lines.builder()
                            .baseContributions(deductions.baseCppContributions())
                            .enhancedDeduction(deductions.enhancedCppContributions())
                            .selfEmployedEarnings(selfEmployed.earnings())
                            .selfEmployedBaseContributions(
                                    selfEmployed.required().base())
                            .selfEmployedFirstAdditionalContributions(
                                    selfEmployed.required().firstAdditional())
                            .selfEmployedSecondAdditionalContributions(
                                    selfEmployed.required().secondAdditional())
                            .build()
                    : null;
            taxes.put(
                    id,
                    tax.toBuilder()
                            .electedSplitPensionAmount(getRequired(received, id))
                            .splitPensionDeduction(splitOut)
                            .t1032(maySplit ? T1032.lines(federal, pensioner, splitOut) : null)
                            .schedule8(schedule8)
                            .spouseAmountClaimed(income.claims().spouseIncome() != null)
                            .medicalExpensesClaimed(
                                    income.claims().federalMedical().selfAndChildren())
                            .pensionSplitSearch(search)
                            .build());
        });
        return Filed.builder()
                .household(Household.builder()
                        .taxes(taxes)
                        .claimed(claimed)
                        .dependants(year.dependants())
                        .build())
                .claimants(withCredits.claimants())
                .build();
    }
}
