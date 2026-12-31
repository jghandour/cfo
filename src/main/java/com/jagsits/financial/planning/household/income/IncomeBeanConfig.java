package com.jagsits.financial.planning.household.income;

import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.payroll.ContributionTables;
import com.jagsits.financial.payroll.PayrollBeanConfig;
import com.jagsits.financial.payroll.PayrollCalculator;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppBeanConfig;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppPensionTables;
import com.jagsits.financial.personal.benefit.cpp.CppRules;
import com.jagsits.financial.personal.benefit.oas.OasBeanConfig;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.personal.benefit.payment.PaymentBeanConfig;
import com.jagsits.financial.planning.common.AmountTables;
import com.jagsits.financial.planning.person.PensionRules;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({
    ReferenceBeanConfig.class,
    PayrollBeanConfig.class,
    CppBeanConfig.class,
    OasBeanConfig.class,
    PaymentBeanConfig.class
})
public class IncomeBeanConfig {

    @Bean
    IncomeTables incomeTables(ContributionTables contributionTables, Undated<CppPensionTables> cppPension) {
        return IncomeTables.of(contributionTables.cpp(), cppPension);
    }

    /**
     * AmountTables comes from accounts (AccountBeanConfig), wired by the application's imports.
     */
    @Bean
    IncomeProjector incomeProjector(
            IncomeTables incomeTables,
            CppCalculator cppCalculator,
            CppRules cppRules,
            PayrollDeductionCalculator payrollDeductionCalculator,
            OasRules oasRules,
            PayrollCalculator payrollCalculator,
            BenefitPaymentDates benefitPaymentDates,
            AmountTables amountTables) {
        return new DefaultIncomeProjector(
                incomeTables,
                cppCalculator,
                cppRules,
                payrollDeductionCalculator,
                oasRules,
                payrollCalculator,
                benefitPaymentDates,
                amountTables);
    }

    /**
     * The plan's own pension checks read it (Spring's validator factory injects it).
     */
    @Bean
    PensionRules pensionRules(CppRules cppRules, OasRules oasRules) {
        return new DefaultPensionRules(cppRules, oasRules);
    }

    @Bean
    IncomeNormalizer incomeNormalizer() {
        return new DefaultIncomeNormalizer();
    }
}
