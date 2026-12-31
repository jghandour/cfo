package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.payroll.ReturnTax;
import java.time.Year;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultReturnTax implements ReturnTax {

    private final PersonalTaxEngine engine;

    @Override
    public Money onEmployment(Year year, Employment employment, InflationIndex inflation) {
        var income = TaxpayerIncome.builder()
                .province(employment.province())
                .age(employment.age())
                .lines(T1Income.NONE.toBuilder()
                        .employmentIncome(employment.employmentIncome())
                        .build())
                .deductions(TaxpayerIncome.Deductions.builder()
                        .baseCppContributions(employment.baseCpp())
                        .enhancedCppContributions(employment.enhancedCpp())
                        .eiPremiums(employment.eiPremiums())
                        // An RPP's (line 20700) or an RRSP's (20800, the room taken as there) both come off net income
                        // alike.
                        .rrsp(employment
                                .registeredPlanDeduction()
                                .plus(employment.authorizedDeductions().getRrspContribution()))
                        .unionDues(employment.unionDues())
                        // Required by an order made before May 1997, taken as having no commencement day (s.
                        // 56.1(4)(b): no joint election, no variation of its child support, no later order changing the
                        // total child support, no day the order specifies), so its child support is deductible too (s.
                        // 60(b)).
                        .supportPayments(employment
                                .supportPayments()
                                .plus(employment.authorizedDeductions().getSupportPayments()))
                        .childCare(employment.authorizedDeductions().getChildCareExpenses())
                        .employmentExpenses(employment.authorizedDeductions().getEmploymentExpenses())
                        .commissionEmployeeExpenses(
                                employment.authorizedDeductions().getCommissionEmployeeExpenses())
                        .build())
                .taxableDeductions(
                        employment.northernResidentsDeduction().isZero()
                                ? TaxpayerIncome.TaxableDeductions.NONE
                                : TaxpayerIncome.TaxableDeductions.builder()
                                        .northernResidents(employment.northernResidentsDeduction())
                                        .build())
                .build();
        return engine.tax(year, income, inflation).totalTax();
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return engine.tablesUsed(year);
    }
}
