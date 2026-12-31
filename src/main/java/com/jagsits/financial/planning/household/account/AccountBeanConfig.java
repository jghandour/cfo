package com.jagsits.financial.planning.household.account;

import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.payroll.ContributionTables;
import com.jagsits.financial.payroll.PayrollBeanConfig;
import com.jagsits.financial.personal.benefit.oas.OasBeanConfig;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.registered.RegisteredBeanConfig;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.registered.TfsaLimits;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.TaxBeanConfig;
import com.jagsits.financial.planning.common.AmountTables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({
    ReferenceBeanConfig.class,
    RegisteredBeanConfig.class,
    PayrollBeanConfig.class,
    TaxBeanConfig.class,
    OasBeanConfig.class
})
public class AccountBeanConfig {

    @Bean
    AmountTables amountTables(
            TfsaLimits tfsaLimits,
            ContributionTables contributionTables,
            RrspRules rrspRules,
            PersonalTaxRules personalTaxRules,
            OasRules oasRules) {
        return new DefaultAmountTables(tfsaLimits, contributionTables.cpp(), rrspRules, personalTaxRules, oasRules);
    }

    @Bean
    AccountConversions accountConversions(RrspRules rrspRules, WithdrawalLimitsCalculator withdrawalLimits) {
        return new DefaultAccountConversions(rrspRules, withdrawalLimits);
    }

    @Bean
    HouseholdAccountsNormalizer householdAccountsNormalizer() {
        return new DefaultHouseholdAccountsNormalizer();
    }
}
