package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.payroll.PayTaxBasis;
import java.time.Year;
import lombok.RequiredArgsConstructor;

/**
 * Ontario's T4127 steps: step 4 as the federal step 2 without the employment amount; step 5 adds the surtax and health
 * premium and takes off the tax reduction (S: 2 × (basic + an amount per dependant) less the tax and surtax, up to
 * them).
 */
@RequiredArgsConstructor
final class OntarioWithholding implements ProvincialWithholding {

    private final IndexedByYear<OntarioTaxTables> tables;
    private final Undated<OntarioNonPeriodicTables> nonPeriodic;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tables.used(year);
    }

    @Override
    public LowIncomeRate lowIncomeRate() {
        var lowIncome = nonPeriodic.file().getLowIncome();
        return LowIncomeRate.builder()
                .annualIncomeUpTo(lowIncome.getAnnualIncomeUpTo())
                .rate(lowIncome.getRate())
                .tables(nonPeriodic.used())
                .build();
    }

    @Override
    @FormLine(form = Form.TD1ON, line = "10", name = "Total claim amount", precision = Precision.DOLLARS)
    public Money totalClaim(Year year, InflationIndex inflation, PayTaxBasis basis, WorkingMoney annual) {
        var ontario = tables.forYear(year, inflation);
        return basis.findProvincialClaim()
                .orElseGet(() -> ontario.getCredits().getBasicPersonal().at(annual, ontario.getBrackets()));
    }

    @Override
    public Withholding withholding(
            Year year, InflationIndex inflation, PayTaxBasis basis, WorkingMoney annual, WorkingMoney credits) {
        var ontario = tables.forYear(year, inflation);
        Money claim = totalClaim(year, inflation, basis, annual);
        WorkingMoney basic = T4127.bracketTax(ontario, annual)
                .minus(claim.toWorking().plus(credits).times(ontario.getCreditRate()))
                .atLeastZero();
        WorkingMoney surtax = OntarioSurtax.withheld(ontario, basic);
        WorkingMoney healthPremium = OntarioHealthPremium.premium(ontario, annual);
        var reduction = ontario.getTaxReduction();
        WorkingMoney beforeReduction = basic.plus(surtax);
        WorkingMoney taxReduction = reduction
                .getBasic()
                .plus(reduction.getPerDependant().times(basis.provincialReductionDependants()))
                .times(2)
                .toWorking()
                .minus(beforeReduction)
                .min(beforeReduction)
                .atLeastZero();
        return Withholding.builder()
                .claim(claim)
                .basic(basic)
                .surtax(surtax)
                .additionalTax(healthPremium)
                .taxReduction(taxReduction)
                .tax(beforeReduction.plus(healthPremium).minus(taxReduction).atLeastZero())
                .build();
    }
}
