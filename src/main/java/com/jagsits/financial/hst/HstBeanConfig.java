package com.jagsits.financial.hst;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.HST_REPORTING;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PASSENGER_VEHICLE_LIMITS;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceBeanConfig;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.tool.CalculatorTool;
import jakarta.validation.Validator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class})
public class HstBeanConfig {

    @Bean
    HstCalculator hstCalculator(
            ReferenceData reference,
            List<ProvincialHst> provinces,
            TimeLimits timeLimits,
            @Value("${financial.engine-version}") String engineVersion) {
        return new ElectingHstCalculator(defaultHstCalculator(reference, provinces, timeLimits, engineVersion));
    }

    /** The pure calculator the electing one is given: every province's tables, each checked as it's read. */
    static DefaultHstCalculator defaultHstCalculator(
            ReferenceData reference, List<ProvincialHst> provinces, TimeLimits timeLimits, String engineVersion) {
        var reporting = reference.read(
                ReferenceTable.of(HST_REPORTING, FEDERAL), "tax/hst/reporting.json", HstTables.Reporting.class);
        var vehicleLimits = reference.read(
                ReferenceTable.of(PASSENGER_VEHICLE_LIMITS, FEDERAL),
                "tax/passenger-vehicles.json",
                PassengerVehicleLimits.class);
        provinces.forEach(province -> province.tables().getQuickMethod().check());
        var periods = ReportingPeriods.builder().rules(reporting.file()).build();
        return new DefaultHstCalculator(
                ByProvince.of(provinces, ProvincialHst::province),
                reporting.file(),
                reporting.used(),
                QuickElection.builder().reportingPeriods(periods).build(),
                HstReporting.builder()
                        .rules(reporting.file())
                        .reportingPeriods(periods)
                        .timeLimits(timeLimits)
                        .build(),
                vehicleLimits,
                timeLimits,
                engineVersion);
    }

    @Bean
    HstRules hstRules(ReferenceData reference) {
        var reporting = reference
                .read(ReferenceTable.of(HST_REPORTING, FEDERAL), "tax/hst/reporting.json", HstTables.Reporting.class)
                .file();
        var vehicleLimits = reference
                .read(
                        ReferenceTable.of(PASSENGER_VEHICLE_LIMITS, FEDERAL),
                        "tax/passenger-vehicles.json",
                        PassengerVehicleLimits.class)
                .file();
        return new DefaultHstRules(
                reporting, ReportingPeriods.builder().rules(reporting).build(), vehicleLimits);
    }

    @Bean
    SalesTaxNames salesTaxNames(List<ProvincialHst> provinces) {
        return new DefaultSalesTaxNames(ByProvince.of(provinces, ProvincialHst::province));
    }

    @Bean
    HstNormalizer hstNormalizer(Validator validator) {
        return new DefaultHstNormalizer(validator);
    }

    @Bean
    CalculatorTool<HstRequest, HstComparison> hstTool(HstCalculator hstCalculator, HstNormalizer hstNormalizer) {
        return CalculatorTool.<HstRequest, HstComparison>builder()
                .name("hst")
                .requestType(HstRequest.class)
                .responseType(HstComparison.class)
                .run(request -> hstCalculator.compare(hstNormalizer.normalize(request)))
                .calculator(hstCalculator)
                .build();
    }

    @Bean
    HstController hstController(
            HstCalculator hstCalculator, HstNormalizer hstNormalizer, PublishedYears publishedYears) {
        return new HstController(hstCalculator, hstNormalizer, publishedYears);
    }
}
