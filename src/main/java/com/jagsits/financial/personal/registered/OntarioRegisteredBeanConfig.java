package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.LIF_MAXIMUMS;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.LOCKED_IN_RULES;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.LUMP_SUM_WITHHOLDING;

import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(RegisteredBeanConfig.class)
public class OntarioRegisteredBeanConfig {

    @Bean
    ProvincialLumpSumWithholding ontarioLumpSumWithholding(ReferenceData reference) {
        return OntarioLumpSumWithholding.of(reference.read(
                ReferenceTable.of(LUMP_SUM_WITHHOLDING, ON),
                "registered/withholding/on.json",
                OntarioLumpSumWithholding.Reference.class));
    }

    @Bean
    ProvincialRespGrants ontarioRespGrants() {
        return new OntarioRespGrants();
    }

    @Bean
    LockedInTables ontarioLockedInTables(ReferenceData reference) {
        return LockedInTables.builder()
                .jurisdiction(LockedInJurisdiction.ON)
                .rules(reference.read(
                        ReferenceTable.of(LOCKED_IN_RULES, ON),
                        "registered/locked-in/on.json",
                        DefaultLockedInRules.Rules.class))
                .maximums(reference.byYear(
                        ReferenceTable.of(LIF_MAXIMUMS, ON),
                        "registered/lif/{year}/on.json",
                        LifMaximumRules.MaximumFormula.class))
                .build();
    }
}
