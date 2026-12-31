package com.jagsits.financial.realty;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.REAL_PROPERTY_RULES;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.realty.RealPropertyCalculator.RealProperty;
import com.jagsits.financial.realty.RealPropertyCalculator.RealPropertyRequest;
import jakarta.validation.Validator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class})
public class RealtyBeanConfig {

    @Bean
    RealPropertyDispositions realPropertyDispositions() {
        return new DefaultRealPropertyDispositions();
    }

    @Bean
    RealPropertyCalculator realPropertyCalculator(
            RealPropertyDispositions dispositions,
            ReferenceData reference,
            @Value("${financial.engine-version}") String engineVersion) {
        var rules = reference.read(
                ReferenceTable.of(REAL_PROPERTY_RULES, FEDERAL), "tax/realty/federal.json", RealPropertyRules.class);
        return new ElectingRealPropertyCalculator(
                new DefaultRealPropertyCalculator(dispositions, rules.file(), rules.used(), engineVersion),
                rules.file());
    }

    @Bean
    RealPropertyNormalizer realPropertyNormalizer(Validator validator) {
        return new DefaultRealPropertyNormalizer(validator);
    }

    @Bean
    CalculatorTool<RealPropertyRequest, RealProperty> realPropertyTool(
            RealPropertyCalculator calculator, RealPropertyNormalizer normalizer) {
        return CalculatorTool.<RealPropertyRequest, RealProperty>builder()
                .name("real-property")
                .requestType(RealPropertyRequest.class)
                .responseType(RealProperty.class)
                .run(request -> calculator.calculate(normalizer.normalize(request)))
                .calculator(calculator)
                .build();
    }

    @Bean
    ByProvince<ProvincialLandTransferTax> provincialLandTransferTaxes(List<ProvincialLandTransferTax> provinces) {
        return ByProvince.of(provinces, ProvincialLandTransferTax::province);
    }

    @Bean
    LandTransferTaxCalculator landTransferTaxCalculator(
            ByProvince<ProvincialLandTransferTax> provinces,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultLandTransferTaxCalculator(provinces, engineVersion);
    }

    @Bean
    LandTransferTaxNormalizer landTransferTaxNormalizer(Validator validator) {
        return new DefaultLandTransferTaxNormalizer(validator);
    }

    @Bean
    CalculatorTool<LandTransferTaxCalculator.LandTransferTaxRequest, LandTransferTaxCalculator.LandTransferTax>
            landTransferTaxTool(LandTransferTaxCalculator calculator, LandTransferTaxNormalizer normalizer) {
        return CalculatorTool
                .<LandTransferTaxCalculator.LandTransferTaxRequest, LandTransferTaxCalculator.LandTransferTax>builder()
                .name("real-property-land-transfer-tax")
                .requestType(LandTransferTaxCalculator.LandTransferTaxRequest.class)
                .responseType(LandTransferTaxCalculator.LandTransferTax.class)
                .run(request -> calculator.calculate(normalizer.normalize(request)))
                .calculator(calculator)
                .build();
    }

    @Bean
    RealtyController realtyController(
            RealPropertyCalculator realPropertyCalculator,
            RealPropertyNormalizer realPropertyNormalizer,
            LandTransferTaxCalculator landTransferTaxCalculator,
            LandTransferTaxNormalizer landTransferTaxNormalizer,
            PublishedYears publishedYears) {
        return new RealtyController(
                realPropertyCalculator,
                realPropertyNormalizer,
                landTransferTaxCalculator,
                landTransferTaxNormalizer,
                publishedYears);
    }
}
