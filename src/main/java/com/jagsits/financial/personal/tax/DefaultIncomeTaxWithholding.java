package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.payroll.IncomeTaxWithholding;
import com.jagsits.financial.payroll.PayTaxBasis;
import java.math.RoundingMode;
import java.time.Year;
import lombok.RequiredArgsConstructor;

/**
 * One pay's withholding: the federal part as {@link FederalWithholding}, the province's by T4127 (Option 1) from its
 * {@link ProvincialWithholding}, a non-periodic payment's by T4127's formulas for bonuses: the year's tax with it less
 * without it.
 */
@RequiredArgsConstructor
class DefaultIncomeTaxWithholding implements IncomeTaxWithholding {

    private final TablesByYear tablesUsed = new TablesByYear();

    private final IndexedByYear<TaxTables.Federal> federalTables;
    private final FederalWithholding federalWithholding;
    private final Undated<NonPeriodicTables> nonPeriodic;
    private final ByProvince<ProvincialWithholding> provinces;

    @Override
    public PayTax perPay(Year year, PayTaxBasis basis, InflationIndex inflation) {
        var federal = federalTables.forYear(year, inflation);
        var provincial = provinces.get(basis.province());
        WorkingMoney regular = annualTaxableIncome(basis, basis.grossPay());
        var tax = provincial.withholding(
                year,
                inflation,
                basis,
                regular,
                basis.cppCredit().plus(basis.eiCredit().toWorking()));
        var prescribed = federalWithholding.withholding(federal, basis);
        // Step 6: the province's part, its T2 ÷ P to the cent, T4127's rounding of a deduction for the pay period; the
        // federal part is apart (s. 102), so not T4127's combined T less its T1 ÷ P.
        Money provincialPerPay =
                tax.tax().dividedBy(basis.paysPerYear()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money perPay = prescribed.perPay().plus(provincialPerPay).plus(basis.additionalTax());
        // A non-periodic payment: the year's tax with it (step 1) less without it (step 2). (B − F3 − F5B) and (B1 − F4
        // − F5BYTD) "cannot be negative, and the result cannot be negative after deducting CPP and EI": each counts in
        // A for at least the CPP and EI on its payments past the enhanced CPP already off it, whatever the
        // contributions deducted.
        var bonus = basis.nonPeriodic();
        WorkingMoney withBonus = WorkingMoney.ZERO;
        Money bonusTax = Money.ZERO;
        var tables =
                federalTables.used(year).plus(federalWithholding.tablesUsed()).plus(provincial.tablesUsed(year));
        if (bonus.amount().isPositive()) {
            WorkingMoney periodic = periodicForBonus(basis, regular);
            WorkingMoney before = periodic.plus(bonus.toDate()
                    .minus(bonus.toDateRegisteredPlanContributions())
                    .minus(bonus.toDateEnhancedCpp())
                    .max(bonus.toDateBaseCppAndEi())
                    .atLeastZero()
                    .toWorking());
            withBonus = before.plus(bonus.amount()
                    .minus(bonus.registeredPlanContributions())
                    .minus(bonus.enhancedCpp())
                    .max(bonus.cppAndEi().minus(bonus.enhancedCpp()))
                    .atLeastZero()
                    .toWorking());
            var without = provincial.withholding(
                    year,
                    inflation,
                    basis,
                    before,
                    bonus.cppCreditBefore().plus(bonus.eiCreditBefore().toWorking()));
            var with = provincial.withholding(
                    year,
                    inflation,
                    basis,
                    withBonus,
                    bonus.cppCredit().plus(bonus.eiCredit().toWorking()));
            // Each jurisdiction's part, or its flat rate where its own test says the employee's income is low: the
            // federal on the total remuneration the employer may reasonably be expected to pay, gross, the rate on the
            // payment as s. 100(3) leaves it (Income Tax Regulations s. 103(1)), else s. 103(2); the province's as the
            // province's rule has it.
            var federalLow = nonPeriodic.file().getLowIncome();
            WorkingMoney federalPart = bonus.remuneration().isGreaterThan(federalLow.getRemunerationUpTo())
                    ? prescribed.bonus().toWorking()
                    : prescribed.bonusPayment().toWorking().times(federalLow.getRate());
            var provincialLow = provincial.lowIncomeRate();
            WorkingMoney provincialPart =
                    withBonus.isGreaterThan(provincialLow.annualIncomeUpTo().toWorking())
                            ? with.tax().minus(without.tax())
                            : bonus.amount().toWorking().times(provincialLow.rate());
            // Each part is an amount withheld from the payment, so never less than nil: the federal "amount to be
            // deducted or withheld therefrom" (s. 103(2), (3)), the province's what its own rule determines, if any;
            // one part below nil doesn't lessen the other.
            bonusTax = federalPart
                    .atLeastZero()
                    .plus(provincialPart.atLeastZero())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            tables = tables.plus(nonPeriodic.used()).plus(provincialLow.tables());
        }
        return PayTax.builder()
                .annualTaxableIncome(line(regular))
                .federalClaim(prescribed.personalCredits())
                .notionalRemuneration(prescribed.notionalRemuneration())
                .notionalTax(line(prescribed.notionalTax()))
                .expectedRemuneration(prescribed.expectedRemuneration())
                .expectedTax(line(prescribed.expectedTax()))
                .provincialClaim(tax.claim())
                .basicProvincialTax(line(tax.basic()))
                .provincialSurtax(line(tax.surtax()))
                .provincialAdditionalTax(line(tax.additionalTax()))
                .provincialTaxReduction(line(tax.taxReduction()))
                .provincialTax(line(tax.tax()))
                .additionalTax(basis.additionalTax())
                .federalPerPay(prescribed.perPay())
                .provincialPerPay(provincialPerPay)
                .perPay(perPay)
                .annualTaxableIncomeWithBonus(line(withBonus))
                .bonusTax(bonusTax)
                .tables(tables)
                .build();
    }

    /**
     * The pay period's part of a bonus's A, T4127's I being the gross remuneration "for the pay period": its regular
     * remuneration paid on another day where it's given, with that pay's deductions; else this pay's, and with none
     * the most recent I ("If I = 0, use the most recent I", set under the formulas for A, so it replaces I there alone,
     * the credits staying the period's).
     */
    private static WorkingMoney periodicForBonus(PayTaxBasis basis, WorkingMoney regular) {
        if (basis.nonPeriodic().findPeriodRegular().isPresent()) {
            var period = basis.bonusPeriod();
            return annualTaxableIncome(period, period.grossPay());
        }
        return basis.grossPay().isPositive()
                ? regular
                : annualTaxableIncome(basis, basis.nonPeriodic().mostRecentPay());
    }

    /** A working figure as the response shows it: a copy at the cent, the formula keeping its own. */
    private static Money line(WorkingMoney figure) {
        return figure.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * Step 1: the pay ({@code i}, T4127's I) less what's deducted from it, for a year, less the year's deductions (A =
     * [P × (I − F − F2 − F5A − U1)] − HD − F1; below zero, only the additional tax is deducted).
     */
    private static WorkingMoney annualTaxableIncome(PayTaxBasis basis, Money i) {
        return i.minus(basis.registeredPlanContributions())
                .minus(basis.supportPayments())
                .minus(basis.enhancedCpp())
                .minus(basis.unionDues())
                .times(basis.paysPerYear())
                .minus(basis.northernResidentsDeduction())
                .toWorking()
                .minus(basis.authorizedDeductions())
                .atLeastZero();
    }

    @Override
    public TablesUsed lowIncomeTablesUsed() {
        return provinces.all().stream()
                .map(p -> p.lowIncomeRate().tables())
                .reduce(nonPeriodic.used(), TablesUsed::plus);
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(
                year,
                y -> federalTables.used(y).plus(federalWithholding.tablesUsed()),
                provinces.all(),
                ProvincialWithholding::tablesUsed);
    }
}
