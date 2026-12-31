package com.jagsits.financial.personal.benefit.child;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.CHILD_BENEFITS;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.*;
import com.jagsits.financial.common.tool.CalculatorTool;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class})
public class ChildBenefitBeanConfig {

    @Bean
    ByYear<CanadaChildBenefitTables> canadaChildBenefitTables(ReferenceData reference) {
        return IndexedByYear.requireRoundsToPublished(
                "benefits/child",
                reference.byYear(
                        ReferenceTable.of(CHILD_BENEFITS, FEDERAL),
                        "benefits/child/{year}/federal.json",
                        CanadaChildBenefitTables.class));
    }

    @Bean
    ChildBenefitCalculator childBenefitCalculator(
            ByYear<CanadaChildBenefitTables> canadaChildBenefitTables,
            List<ProvincialChildBenefit> provinces,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultChildBenefitCalculator(
                IndexedByYear.of(canadaChildBenefitTables),
                ByProvince.of(provinces, ProvincialChildBenefit::province),
                engineVersion);
    }

    @Bean
    ChildBenefitRules childBenefitRules(ByYear<CanadaChildBenefitTables> canadaChildBenefitTables) {
        return new DefaultChildBenefitRules(canadaChildBenefitTables);
    }

    @Bean
    ChildBenefitNormalizer childBenefitNormalizer(Validator validator, Clock clock) {
        return new DefaultChildBenefitNormalizer(validator, clock);
    }

    @Bean
    CalculatorTool<ChildBenefitCalculator.ChildBenefitRequest, ChildBenefitCalculator.ChildBenefitResponse>
            childBenefitTool(
                    ChildBenefitCalculator childBenefitCalculator, ChildBenefitNormalizer childBenefitNormalizer) {
        return CalculatorTool
                .<ChildBenefitCalculator.ChildBenefitRequest, ChildBenefitCalculator.ChildBenefitResponse>builder()
                .name("personal-benefit-child")
                .requestType(ChildBenefitCalculator.ChildBenefitRequest.class)
                .responseType(ChildBenefitCalculator.ChildBenefitResponse.class)
                .run(request -> childBenefitCalculator.calculate(childBenefitNormalizer.normalize(request)))
                .calculator(childBenefitCalculator)
                .build();
    }

    @Bean
    ChildBenefitController childBenefitController(
            ChildBenefitCalculator childBenefitCalculator,
            ChildBenefitNormalizer childBenefitNormalizer,
            PublishedYears publishedYears) {
        return new ChildBenefitController(childBenefitCalculator, childBenefitNormalizer, publishedYears);
    }
}
