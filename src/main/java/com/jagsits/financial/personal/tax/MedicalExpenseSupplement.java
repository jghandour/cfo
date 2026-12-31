package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The refundable medical expense supplement (ITA s. 122.51, T1 line 45200), worked on the Federal Worksheet's lines
 * after the year's returns, as the Canada workers benefit is: nothing on a return reads it.
 */
final class MedicalExpenseSupplement {

    private MedicalExpenseSupplement() {}

    /**
     * Each eligible individual's worksheet, where they have a line 21500 or an amount the formula in s. 118.2(1)
     * determines. The supplement is deemed paid on the return other than a s. 70(2) one (s. 122.51(2)), so on {@code
     * taxes}' own, and D is that return's formula amount alone ({@link #formulaAmount}).
     *
     * @param couple whether the two are spouses cohabiting (not separated) in the year
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.51(2)", name = "Deemed payment on account of tax")
    static Map<PersonId, MedicalExpenseSupplementLines> supplements(
            TaxTables.Federal federal,
            Map<PersonId, PersonalTax> taxes,
            Map<PersonId, TaxpayerIncome> incomes,
            boolean couple) {
        var worksheets = new LinkedHashMap<PersonId, MedicalExpenseSupplementLines>();
        boolean spouses = couple && taxes.size() == 2;
        taxes.forEach((id, tax) -> {
            var income = incomes.get(id);
            if (income == null) {
                return;
            }
            PersonalTax spouseTax = null;
            if (spouses) {
                for (var e : taxes.entrySet()) {
                    var other = incomes.get(e.getKey());
                    if (!e.getKey().equals(id) && other != null && atYearEnd(income, other)) {
                        spouseTax = e.getValue();
                    }
                }
            }
            worksheet(federal, tax, income, spouseTax).ifPresent(lines -> worksheets.put(id, lines));
        });
        return worksheets;
    }

    /** A couple's supplements together: what the pension split's search compares. */
    static Money couple(
            TaxTables.Federal federal,
            PersonalTax firstTax,
            TaxpayerIncome first,
            PersonalTax secondTax,
            TaxpayerIncome second) {
        boolean spouses = atYearEnd(first, second);
        return supplement(federal, firstTax, first, spouses ? secondTax : null)
                .plus(supplement(federal, secondTax, second, spouses ? firstTax : null));
    }

    /** One spouse's income and filed returns at the two ends of a split range. */
    @Builder(toBuilder = true)
    record Range(TaxpayerIncome income, PersonalTax low, PersonalTax high) {

        Range {
            requireNonNull(income);
            requireNonNull(low);
            requireNonNull(high);
        }
    }

    /**
     * Whether any return of the couple may have a supplement anywhere on a range the two returns' ends bound: a line
     * 21500 or 33200 at an end (line 33200 falls as net income rises, so nil at both ends is nil between), or medical
     * expenses where line 33200 is held to a claim (the formula amount may then pass it), (c) met, 18, and the
     * family's adjusted income, less {@code deductible}, short of where B takes all of the maximum.
     */
    static boolean mayReach(TaxTables.MedicalExpenseSupplement table, Range first, Range second, Money deductible) {
        boolean expenses = hasExpenses(first.income(), first.low(), first.high())
                || hasExpenses(second.income(), second.low(), second.high());
        boolean eligible = (eligibleAge(table, first.income()) && meetsIncomeFloor(table, first.income()))
                || (eligibleAge(table, second.income()) && meetsIncomeFloor(table, second.income()));
        if (!expenses || !eligible) {
            return false;
        }
        Money family =
                first.low().adjustedIncome().plus(second.low().adjustedIncome()).minus(deductible);
        Money end = table.getIncomeThreshold()
                .plus(table.getMaximum()
                        .toWorking()
                        .dividedBy(table.getReductionRate())
                        .toMoney(Precision.CENTS, RoundingMode.CEILING));
        return family.isLessThan(end);
    }

    private static boolean hasExpenses(TaxpayerIncome income, PersonalTax low, PersonalTax high) {
        var medical = income.claims().federalMedical();
        return income.deductions().disabilitySupports().isPositive()
                || (income.separateReturns().federalLineCaps().medicalExpenses() != null
                        && medical.selfAndChildren()
                                .plus(medical.otherDependants())
                                .isPositive())
                || low.federalCredits().medicalExpenses().isPositive()
                || high.federalCredits().medicalExpenses().isPositive();
    }

    private static Money supplement(
            TaxTables.Federal federal, PersonalTax tax, TaxpayerIncome income, @Nullable PersonalTax spouseTax) {
        return worksheet(federal, tax, income, spouseTax)
                .map(MedicalExpenseSupplementLines::supplement)
                .orElse(Money.ZERO);
    }

    /**
     * s. 122.6 "adjusted income": the spouse's counts where the two are cohabiting spouses "at the end of the year".
     * One who dies in the year is no one's spouse at its end, so each of the two has only their own.
     */
    private static boolean atYearEnd(TaxpayerIncome income, TaxpayerIncome other) {
        return !income.status().diesThisYear() && !other.status().diesThisYear();
    }

    private static Optional<MedicalExpenseSupplementLines> worksheet(
            TaxTables.Federal federal, PersonalTax tax, TaxpayerIncome income, @Nullable PersonalTax spouseTax) {
        var table = federal.getMedicalExpenseSupplement();
        Money disabilitySupports = income.deductions().disabilitySupports();
        Money medical = formulaAmount(federal, tax, income);
        if (!eligibleAge(table, income)
                || !meetsIncomeFloor(table, income)
                || (!disabilitySupports.isPositive() && !medical.isPositive())) {
            return Optional.empty();
        }
        var you = MedicalExpenseSupplementLines.Column.of(tax);
        var spouse = spouseTax == null ? null : MedicalExpenseSupplementLines.Column.of(spouseTax);
        Money family = you.adjustedIncome().plus(spouse == null ? Money.ZERO : spouse.adjustedIncome());
        Money over = family.minus(table.getIncomeThreshold()).atLeastZero();
        Money expenses = disabilitySupports.plus(medical);
        Money atRate = expenses.times(table.getRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money lesser = atRate.min(table.getMaximum());
        Money reduction = over.times(table.getReductionRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return Optional.of(MedicalExpenseSupplementLines.builder()
                .you(you)
                .spouse(spouse)
                .adjustedFamilyNetIncome(family)
                .incomeThreshold(table.getIncomeThreshold())
                .incomeOverThreshold(over)
                .disabilitySupportsDeduction(disabilitySupports)
                .medicalExpenses(medical)
                .expenses(expenses)
                .rate(table.getRate())
                .expensesAtRate(atRate)
                .lesserOfMaximum(lesser)
                .reduction(reduction)
                .supplement(lesser.minus(reduction).atLeastZero())
                .incomeFromSources(incomeFromSources(income))
                .build());
    }

    /**
     * D over the appropriate percentage: "the amount determined by the formula in subsection 118.2(1) for the purpose
     * of computing the individual's tax payable under this Part for a taxation year", on the return's own facts (its
     * line 23600), whatever line 33200 claims of it. A s. 70(2) return is no taxation year of the individual's but a
     * return of another person (s. 70(2)(a)), so its line 33200 is in no D; a final return claiming less than the
     * formula amount (s. 118.93 limits the deductions claimed, not what the formula determines) keeps it whole. The
     * Federal Worksheet reads line 33200; the Act's words give the figure (docs/model/personal-tax.md, Readings).
     */
    private static Money formulaAmount(TaxTables.Federal federal, PersonalTax tax, TaxpayerIncome income) {
        return Schedule1.medicalExpenses(
                federal, income.claims().federalMedical(), tax.netIncome().atLeastZero());
    }

    /** "Eligible individual" (b): 18 before the end of the year. Residence throughout, (a), the request assumes. */
    private static boolean eligibleAge(TaxTables.MedicalExpenseSupplement table, TaxpayerIncome income) {
        return income.age() >= table.getFromAge();
    }

    private static boolean meetsIncomeFloor(TaxTables.MedicalExpenseSupplement table, TaxpayerIncome income) {
        return !incomeFromSources(income).isLessThan(table.getIncomeFloor());
    }

    /**
     * (c): (i) employment income as s. 5 computes it, net of what s. 8 deducts (line 21200, line 22900), at least nil,
     * and (ii) the incomes from the businesses carried on alone, a loss not netted; the final return's lines alone,
     * what is elected onto a s. 70(2) return being no income of the individual's.
     */
    private static Money incomeFromSources(TaxpayerIncome income) {
        return income.lines()
                .employmentIncome()
                .minus(income.deductions().unionDues())
                .minus(income.deductions().employmentExpenses())
                .atLeastZero()
                .plus(income.businessIncomes());
    }
}
