package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;

/**
 * A base calendar year's income for the GIS from its return (OAS Act s. 2 "income"), and the same as though the year
 * had no employment, business or pension income (s. 14(2)(c) and the other subsections' (c)).
 */
final class IncomeForTheGis {

    private IncomeForTheGis() {}

    /**
     * The request with each return's income in place of it, and each statement of estimated income's base year without
     * employment or pension income worked out from the person's return where it doesn't give it.
     */
    static GisRequest resolved(GisRequest request, Factor unusedCreditFactor) {
        var resolved = request.toBuilder();
        request.findBaseYearReturn()
                .ifPresent(r -> resolved.income(income(r, unusedCreditFactor)).employmentIncome(employmentIncome(r)));
        request.findSpouseBaseYearReturn()
                .ifPresent(r -> resolved.spouseIncome(income(r, unusedCreditFactor))
                        .spouseEmploymentIncome(employmentIncome(r)));
        request.findEstimatedIncome()
                .filter(s -> s.findOtherBaseYearIncome().isEmpty())
                .flatMap(s -> request.findBaseYearReturn().map(r -> withBaseYear(s, r, unusedCreditFactor)))
                .ifPresent(resolved::estimatedIncome);
        request.findSpouseEstimatedIncome()
                .filter(s -> s.findOtherBaseYearIncome().isEmpty())
                .flatMap(s -> request.findSpouseBaseYearReturn().map(r -> withBaseYear(s, r, unusedCreditFactor)))
                .ifPresent(resolved::spouseEstimatedIncome);
        return resolved.build();
    }

    private static GisRequest.EstimatedIncome withBaseYear(
            GisRequest.EstimatedIncome statement, GisRequest.BaseYearReturn filed, Factor unusedCreditFactor) {
        return statement.withOtherBaseYearIncome(withoutEmploymentBusinessOrPension(filed, unusedCreditFactor));
    }

    /**
     * Net income without the OAS pension and the supplements (c)(i) or a CPP death benefit (c)(ii), less the factor
     * times the unused dividend tax credit (d), its employment income reduced by the employee's EI premiums (a)(ii) and
     * CPP contributions (a)(iii), and its self-employment earnings reduced by the CPP contributions on them (b)(i). As
     * the Act reads, the enhanced CPP (line 22215) and the self-employed CPP (line 42100) come off there though net
     * income already deducted lines 22215 and 22200.
     */
    static Money income(GisRequest.BaseYearReturn filed, Factor unusedCreditFactor) {
        return filed.getNetIncome()
                .minus(filed.getOasPension())
                .minus(filed.getNetFederalSupplements())
                .minus(filed.getCppDeathBenefit())
                .minus(filed.getUnusedDividendTaxCredit()
                        .times(unusedCreditFactor)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .minus(filed.getEmploymentIncome().minus(reducedEmployment(filed)))
                .minus(filed.getSelfEmployedCppContributions());
    }

    /**
     * s. 2 "income" (b.1)'s combined amount: reduced employment income (a) plus reduced self-employment earnings (b)
     * when positive.
     */
    static Money employmentIncome(GisRequest.BaseYearReturn filed) {
        return reducedEmployment(filed).plus(reducedSelfEmployment(filed).atLeastZero());
    }

    /** The same of a statement of estimated income's employment and business that go on (s. 14(2)(b), (4)(b)). */
    static Money employmentIncome(GisRequest.EstimatedIncome statement) {
        return reducedEmployment(statement)
                .plus(reducedSelfEmployment(statement).atLeastZero());
    }

    /** s. 2 "income" (a)(ii), (iii): employment income reduced by EI and CPP, floored at zero. */
    static Money reducedEmployment(GisRequest.BaseYearReturn filed) {
        return reducedEmployment(
                filed.getEmploymentIncome(),
                filed.getEiPremiums(),
                filed.getCppContributions(),
                filed.getEnhancedCppContributions());
    }

    /** The same of a statement of estimated income's other employment income. */
    static Money reducedEmployment(GisRequest.EstimatedIncome statement) {
        return reducedEmployment(
                statement.getOtherEmploymentIncome(),
                statement.getEiPremiums(),
                statement.getCppContributions(),
                statement.getEnhancedCppContributions());
    }

    /** s. 2 "income" (b)(i): self-employment earnings reduced by CPP contributions on them (signed). */
    static Money reducedSelfEmployment(GisRequest.BaseYearReturn filed) {
        return filed.getSelfEmploymentIncome().minus(filed.getSelfEmployedCppContributions());
    }

    /** The same of a statement of estimated income's other business income (signed). */
    static Money reducedSelfEmployment(GisRequest.EstimatedIncome statement) {
        return statement.getOtherBusinessIncome().minus(statement.getOtherBusinessCppContributions());
    }

    private static Money reducedEmployment(Money gross, Money eiPremiums, Money cppContributions, Money enhanced) {
        return gross.minus(eiPremiums).minus(cppContributions).minus(enhanced).atLeastZero();
    }

    /**
     * s. 14(2)(c): the return as though the year had no employment, business or pension income, its net income and the
     * dividend tax credit it leaves unused (d) as they'd be then. Not floored: with the estimate's other parts it is the
     * year's income, and s. 2's deductions past the rest come off them (ITA s. 3); the income is floored once, after
     * the employment exemption (DefaultGisCalculator's counted income).
     */
    static Money withoutEmploymentBusinessOrPension(GisRequest.BaseYearReturn filed, Factor unusedCreditFactor) {
        return filed.getNetIncomeWithoutEmploymentBusinessOrPension()
                .minus(filed.getOasPension())
                .minus(filed.getNetFederalSupplements())
                .minus(filed.getCppDeathBenefit())
                .minus(filed.getUnusedDividendTaxCreditWithoutEmploymentBusinessOrPension()
                        .times(unusedCreditFactor)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }
}
