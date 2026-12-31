package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.ESTATE_RULES;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.corporate.tax.CorporateTaxBeanConfig;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.personal.registered.RegisteredBeanConfig;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.TaxBeanConfig;
import com.jagsits.financial.personal.tax.TaxPayments;
import com.jagsits.financial.realty.RealPropertyDispositions;
import com.jagsits.financial.realty.RealtyBeanConfig;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({
    ReferenceBeanConfig.class,
    CommonBeanConfig.class,
    TaxBeanConfig.class,
    RegisteredBeanConfig.class,
    CorporateTaxBeanConfig.class,
    RealtyBeanConfig.class
})
public class EstateBeanConfig {

    @Bean
    ProbateCalculator probateCalculator(
            List<ProvincialProbate> provinces, @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultProbateCalculator(ByProvince.of(provinces, ProvincialProbate::province), engineVersion);
    }

    @Bean
    ByProvince<ProvincialSuccession> succession(List<ProvincialSuccession> provinces) {
        return ByProvince.of(provinces, ProvincialSuccession::province);
    }

    @Bean
    ByProvince<ProvincialTrustees> trustees(List<ProvincialTrustees> provinces) {
        return ByProvince.of(provinces, ProvincialTrustees::province);
    }

    @Bean
    ProbateNormalizer probateNormalizer(Validator validator) {
        return new DefaultProbateNormalizer(validator);
    }

    @Bean
    EstateIncomeTaxCalculator estateIncomeTaxCalculator(
            PersonalTaxEngine taxEngine,
            TaxPayments taxPayments,
            ReferenceData reference,
            @Value("${financial.engine-version}") String engineVersion) {
        var rules = CapitalPropertyBeanConfig.capitalPropertyRules(reference);
        var estateRules = estateRulesRead(reference);
        return new DefaultEstateIncomeTaxCalculator(
                taxEngine,
                taxPayments,
                rules.file(),
                rules.used(),
                estateRules.file(),
                estateRules.used(),
                engineVersion);
    }

    @Bean
    EstateIncomeTaxNormalizer estateIncomeTaxNormalizer(Validator validator, Clock clock) {
        return new DefaultEstateIncomeTaxNormalizer(validator, clock);
    }

    @Bean
    EstateRules estateRules(ReferenceData reference) {
        return estateRulesRead(reference).file();
    }

    private static Undated<EstateRules> estateRulesRead(ReferenceData reference) {
        return reference.read(ReferenceTable.of(ESTATE_RULES, FEDERAL), "tax/estate/federal.json", EstateRules.class);
    }

    @Bean
    SharesAtDeathRules sharesAtDeathRules(ReferenceData reference) {
        var rules = CapitalPropertyBeanConfig.capitalPropertyRules(reference);
        return new DefaultSharesAtDeathRules(rules.file(), rules.used());
    }

    @Bean
    SharesAtDeathCalculator sharesAtDeathCalculator(
            PersonalTaxCalculator personalTaxCalculator,
            EstateIncomeTaxCalculator estateIncomeTaxCalculator,
            CorporateTaxCalculator corporateTaxCalculator,
            SharesAtDeathRules sharesAtDeathRules,
            @Value("${financial.engine-version}") String engineVersion) {
        return new ElectingSharesAtDeathCalculator(new DefaultSharesAtDeathCalculator(
                personalTaxCalculator,
                estateIncomeTaxCalculator,
                corporateTaxCalculator,
                sharesAtDeathRules,
                engineVersion));
    }

    @Bean
    SharesAtDeathNormalizer sharesAtDeathNormalizer(Validator validator, Clock clock) {
        return new DefaultSharesAtDeathNormalizer(validator, clock);
    }

    @Bean
    PropertyAtDeathRules propertyAtDeathRules(
            ReferenceData reference, PersonalTaxRules personalTaxRules, RrspRules rrspRules) {
        var rules = estateRulesRead(reference);
        return new DefaultPropertyAtDeathRules(rules.file(), rules.used(), personalTaxRules, rrspRules);
    }

    @Bean
    PropertyAtDeathCalculator propertyAtDeathCalculator(
            PersonalTaxRules personalTaxRules,
            PropertyAtDeathRules propertyAtDeathRules,
            RealPropertyDispositions realPropertyDispositions,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultPropertyAtDeathCalculator(
                personalTaxRules, propertyAtDeathRules, realPropertyDispositions, engineVersion);
    }

    @Bean
    PropertyAtDeathNormalizer propertyAtDeathNormalizer(Validator validator) {
        return new DefaultPropertyAtDeathNormalizer(validator);
    }

    @Bean
    CalculatorTool<ProbateCalculator.ProbateRequest, ProbateCalculator.Probate> probateTool(
            ProbateCalculator probateCalculator, ProbateNormalizer probateNormalizer) {
        return CalculatorTool.<ProbateCalculator.ProbateRequest, ProbateCalculator.Probate>builder()
                .name("estate-probate")
                .requestType(ProbateCalculator.ProbateRequest.class)
                .responseType(ProbateCalculator.Probate.class)
                .run(request -> probateCalculator.calculate(probateNormalizer.normalize(request)))
                .calculator(probateCalculator)
                .build();
    }

    @Bean
    CalculatorTool<EstateIncomeTaxRequest, EstateIncomeTaxCalculator.EstateIncomeTax> estateIncomeTaxTool(
            EstateIncomeTaxCalculator estateIncomeTaxCalculator, EstateIncomeTaxNormalizer estateIncomeTaxNormalizer) {
        return CalculatorTool.<EstateIncomeTaxRequest, EstateIncomeTaxCalculator.EstateIncomeTax>builder()
                .name("estate-income-tax")
                .requestType(EstateIncomeTaxRequest.class)
                .responseType(EstateIncomeTaxCalculator.EstateIncomeTax.class)
                .run(request -> estateIncomeTaxCalculator.calculate(estateIncomeTaxNormalizer.normalize(request)))
                .calculator(estateIncomeTaxCalculator)
                .build();
    }

    @Bean
    CalculatorTool<SharesAtDeathCalculator.SharesAtDeathRequest, SharesAtDeath> sharesAtDeathTool(
            SharesAtDeathCalculator sharesAtDeathCalculator, SharesAtDeathNormalizer sharesAtDeathNormalizer) {
        return CalculatorTool.<SharesAtDeathCalculator.SharesAtDeathRequest, SharesAtDeath>builder()
                .name("estate-shares-at-death")
                .requestType(SharesAtDeathCalculator.SharesAtDeathRequest.class)
                .responseType(SharesAtDeath.class)
                .run(request -> sharesAtDeathCalculator.calculate(sharesAtDeathNormalizer.normalize(request)))
                .calculator(sharesAtDeathCalculator)
                .build();
    }

    @Bean
    CalculatorTool<PropertyAtDeathCalculator.PropertyAtDeathRequest, PropertyAtDeath> propertyAtDeathTool(
            PropertyAtDeathCalculator propertyAtDeathCalculator, PropertyAtDeathNormalizer propertyAtDeathNormalizer) {
        return CalculatorTool.<PropertyAtDeathCalculator.PropertyAtDeathRequest, PropertyAtDeath>builder()
                .name("estate-property-at-death")
                .requestType(PropertyAtDeathCalculator.PropertyAtDeathRequest.class)
                .responseType(PropertyAtDeath.class)
                .run(request -> propertyAtDeathCalculator.calculate(propertyAtDeathNormalizer.normalize(request)))
                .calculator(propertyAtDeathCalculator)
                .build();
    }

    @Bean
    EstateController estateController(
            ProbateCalculator probateCalculator,
            ProbateNormalizer probateNormalizer,
            EstateIncomeTaxCalculator estateIncomeTaxCalculator,
            EstateIncomeTaxNormalizer estateIncomeTaxNormalizer,
            SharesAtDeathCalculator sharesAtDeathCalculator,
            SharesAtDeathNormalizer sharesAtDeathNormalizer,
            PropertyAtDeathCalculator propertyAtDeathCalculator,
            PropertyAtDeathNormalizer propertyAtDeathNormalizer,
            PublishedYears publishedYears) {
        return new EstateController(
                probateCalculator,
                probateNormalizer,
                estateIncomeTaxCalculator,
                estateIncomeTaxNormalizer,
                sharesAtDeathCalculator,
                sharesAtDeathNormalizer,
                propertyAtDeathCalculator,
                propertyAtDeathNormalizer,
                publishedYears);
    }
}
