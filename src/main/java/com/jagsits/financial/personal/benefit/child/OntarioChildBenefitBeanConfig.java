package com.jagsits.financial.personal.benefit.child;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CHILD_BENEFITS;

import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import(ChildBenefitBeanConfig.class)
public class OntarioChildBenefitBeanConfig {

    @Bean
    ProvincialChildBenefit ontarioChildBenefit(
            ReferenceData reference, ByYear<CanadaChildBenefitTables> canadaChildBenefitTables) {
        var ontario = IndexedByYear.requireRoundsToPublished(
                "benefits/child",
                reference.byYear(
                        ReferenceTable.of(CHILD_BENEFITS, ON),
                        "benefits/child/{year}/on.json",
                        OntarioChildBenefitTables.class));
        ByYear.requireSameYears("benefits/child", canadaChildBenefitTables, ontario);
        return new OntarioChildBenefit(IndexedByYear.of(ontario));
    }
}
