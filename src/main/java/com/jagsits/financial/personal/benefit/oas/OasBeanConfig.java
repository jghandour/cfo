package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.OAS;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.OAS_AGREEMENTS;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.*;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.TaxBeanConfig;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class, TaxBeanConfig.class})
public class OasBeanConfig {

    @Bean
    IndexedByQuarter<OasTables> oasTables(ReferenceData reference) {
        return IndexedByQuarter.of(
                reference.byYear(ReferenceTable.of(OAS, FEDERAL), "oas/{year}.json", OasTables.class),
                OasTables::getQuarter);
    }

    @Bean
    Undated<OasAgreements> oasAgreements(ReferenceData reference) {
        return reference.read(ReferenceTable.of(OAS_AGREEMENTS, FEDERAL), "oas/agreements.json", OasAgreements.class);
    }

    @Bean
    OasRules oasRules(
            IndexedByQuarter<OasTables> oasTables,
            PersonalTaxRules personalTaxRules,
            Undated<OasAgreements> oasAgreements) {
        var steps = oasPensionSteps(oasTables, personalTaxRules, oasAgreements);
        return new DefaultOasRules(
                oasTables.published(),
                steps,
                new QuarterlyGis(oasTables, new QuarterlyPension(oasTables.published()), steps),
                oasAgreements.file());
    }

    @Bean
    OasCalculator oasCalculator(
            IndexedByQuarter<OasTables> oasTables,
            PersonalTaxRules personalTaxRules,
            Undated<OasAgreements> oasAgreements,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultOasCalculator(
                oasPensionSteps(oasTables, personalTaxRules, oasAgreements), personalTaxRules, engineVersion);
    }

    @Bean
    OasEstimateNormalizer oasEstimateNormalizer(Validator validator) {
        return new DefaultOasEstimateNormalizer(validator);
    }

    private static OasPensionSteps oasPensionSteps(
            IndexedByQuarter<OasTables> oasTables, PersonalTaxRules taxRules, Undated<OasAgreements> agreements) {
        return new OasPensionSteps(oasTables, new QuarterlyPension(oasTables.published()), taxRules, agreements);
    }

    @Bean
    CalculatorTool<OasEstimateRequest, OasCalculator.OasEstimateResponse> oasEstimateTool(
            OasCalculator oasCalculator, OasEstimateNormalizer oasEstimateNormalizer) {
        return CalculatorTool.<OasEstimateRequest, OasCalculator.OasEstimateResponse>builder()
                .name("personal-benefit-oas-estimate")
                .requestType(OasEstimateRequest.class)
                .responseType(OasCalculator.OasEstimateResponse.class)
                .run(request -> oasCalculator.calculate(oasEstimateNormalizer.normalize(request)))
                .calculator(oasCalculator)
                .build();
    }

    @Bean
    OasController oasController(
            OasCalculator oasCalculator,
            OasEstimateNormalizer oasEstimateNormalizer,
            PublishedYears publishedYears,
            OasRules oasRules) {
        return new OasController(oasCalculator, oasEstimateNormalizer, publishedYears, oasRules);
    }

    @Bean
    GisCalculator gisCalculator(
            IndexedByQuarter<OasTables> oasTables,
            PersonalTaxRules personalTaxRules,
            Undated<OasAgreements> oasAgreements,
            ByProvince<ProvincialGisSupplement> gisSupplements,
            @Value("${financial.engine-version}") String engineVersion) {
        var quarterly = new QuarterlyGis(
                oasTables,
                new QuarterlyPension(oasTables.published()),
                oasPensionSteps(oasTables, personalTaxRules, oasAgreements));
        return new DefaultGisCalculator(oasTables, quarterly, gisSupplements, engineVersion);
    }

    @Bean
    GisNormalizer gisNormalizer(Validator validator, Clock clock) {
        return new DefaultGisNormalizer(validator, clock);
    }

    @Bean
    ByProvince<ProvincialGisSupplement> gisSupplements(List<ProvincialGisSupplement> provinces) {
        return ByProvince.of(provinces, ProvincialGisSupplement::province);
    }

    @Bean
    CalculatorTool<GisRequest, GisCalculator.GisResponse> gisTool(
            GisCalculator gisCalculator, GisNormalizer gisNormalizer) {
        return CalculatorTool.<GisRequest, GisCalculator.GisResponse>builder()
                .name("personal-benefit-oas-gis")
                .requestType(GisRequest.class)
                .responseType(GisCalculator.GisResponse.class)
                .run(request -> gisCalculator.calculate(gisNormalizer.normalize(request)))
                .calculator(gisCalculator)
                .build();
    }

    @Bean
    GisController gisController(
            GisCalculator gisCalculator, GisNormalizer gisNormalizer, PublishedYears publishedYears) {
        return new GisController(gisCalculator, gisNormalizer, publishedYears);
    }
}
