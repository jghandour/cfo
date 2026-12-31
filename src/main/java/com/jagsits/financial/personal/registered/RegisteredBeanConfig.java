package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.*;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.reference.*;
import com.jagsits.financial.common.tool.CalculatorTool;
import com.jagsits.financial.payroll.ContributionTables;
import com.jagsits.financial.payroll.PayrollBeanConfig;
import jakarta.validation.Validator;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReferenceBeanConfig.class, CommonBeanConfig.class, PayrollBeanConfig.class})
public class RegisteredBeanConfig {

    @Bean
    TfsaLimits tfsaLimits(ReferenceData reference) {
        return DefaultTfsaLimits.of(reference.read(
                ReferenceTable.of(TFSA, FEDERAL), "registered/tfsa.json", DefaultTfsaLimits.Reference.class));
    }

    @Bean
    FhsaRules fhsaRules(ReferenceData reference) {
        return DefaultFhsaRules.of(reference.read(
                ReferenceTable.of(FHSA, FEDERAL), DefaultFhsaRules.FILE, DefaultFhsaRules.Reference.class));
    }

    @Bean
    RespRules respRules(ReferenceData reference) {
        return DefaultRespRules.of(reference.read(
                ReferenceTable.of(RESP, FEDERAL), DefaultRespRules.FILE, DefaultRespRules.Reference.class));
    }

    @Bean
    ByProvince<ProvincialRespGrants> provincialRespGrants(List<ProvincialRespGrants> provinces) {
        return ByProvince.of(provinces, ProvincialRespGrants::province);
    }

    @Bean
    RespCalculator respCalculator(
            RespRules respRules,
            ByProvince<ProvincialRespGrants> provincialRespGrants,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultRespCalculator(respRules, provincialRespGrants, engineVersion);
    }

    @Bean
    RespNormalizer respNormalizer(Validator validator, Clock clock, RespCalculator respCalculator) {
        return new DefaultRespNormalizer(validator, clock, respCalculator);
    }

    @Bean
    CalculatorTool<RespCalculator.RespRequest, RespCalculator.RespResponse> respTool(
            RespCalculator respCalculator, RespNormalizer respNormalizer) {
        return CalculatorTool.<RespCalculator.RespRequest, RespCalculator.RespResponse>builder()
                .name("personal-registered-resp")
                .requestType(RespCalculator.RespRequest.class)
                .responseType(RespCalculator.RespResponse.class)
                .run(request -> respCalculator.calculate(respNormalizer.normalize(request)))
                .calculator(respCalculator)
                .build();
    }

    @Bean
    RespController respController(
            RespCalculator respCalculator, RespNormalizer respNormalizer, PublishedYears publishedYears) {
        return new RespController(respCalculator, respNormalizer, publishedYears);
    }

    @Bean
    RrspRules rrspRules(ReferenceData reference) {
        return DefaultRrspRules.of(reference.read(
                ReferenceTable.of(RRSP, FEDERAL), DefaultRrspRules.FILE, DefaultRrspRules.Reference.class));
    }

    @Bean
    LumpSumWithholding lumpSumWithholding(RrspRules rrspRules, ByProvince<ProvincialLumpSumWithholding> provinces) {
        return new DefaultLumpSumWithholding(rrspRules, provinces);
    }

    @Bean
    ByProvince<ProvincialLumpSumWithholding> lumpSumWithholdings(List<ProvincialLumpSumWithholding> provinces) {
        return ByProvince.of(provinces, ProvincialLumpSumWithholding::province);
    }

    @Bean
    RrspCalculator rrspCalculator(
            RrspRules rrspRules,
            LumpSumWithholding lumpSumWithholding,
            ByProvince<ProvincialLumpSumWithholding> lumpSumWithholdings,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultRrspCalculator(rrspRules, lumpSumWithholding, lumpSumWithholdings, engineVersion);
    }

    @Bean
    RrspNormalizer rrspNormalizer(Validator validator, Clock clock) {
        return new DefaultRrspNormalizer(validator, clock);
    }

    @Bean
    TfsaCalculator tfsaCalculator(TfsaLimits tfsaLimits, @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultTfsaCalculator(tfsaLimits, engineVersion);
    }

    @Bean
    TfsaNormalizer tfsaNormalizer(Validator validator, Clock clock) {
        return new DefaultTfsaNormalizer(validator, clock);
    }

    @Bean
    FhsaCalculator fhsaCalculator(
            FhsaRules fhsaRules,
            LumpSumWithholding lumpSumWithholding,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultFhsaCalculator(fhsaRules, lumpSumWithholding, engineVersion);
    }

    @Bean
    FhsaNormalizer fhsaNormalizer(Validator validator, Clock clock, FhsaCalculator fhsaCalculator) {
        return new DefaultFhsaNormalizer(validator, clock, fhsaCalculator);
    }

    @Bean
    CalculatorTool<FhsaCalculator.FhsaRequest, FhsaCalculator.FhsaResponse> fhsaTool(
            FhsaCalculator fhsaCalculator, FhsaNormalizer fhsaNormalizer) {
        return CalculatorTool.<FhsaCalculator.FhsaRequest, FhsaCalculator.FhsaResponse>builder()
                .name("personal-registered-fhsa")
                .requestType(FhsaCalculator.FhsaRequest.class)
                .responseType(FhsaCalculator.FhsaResponse.class)
                .run(request -> fhsaCalculator.calculate(fhsaNormalizer.normalize(request)))
                .calculator(fhsaCalculator)
                .build();
    }

    @Bean
    FhsaController fhsaController(
            FhsaCalculator fhsaCalculator, FhsaNormalizer fhsaNormalizer, PublishedYears publishedYears) {
        return new FhsaController(fhsaCalculator, fhsaNormalizer, publishedYears);
    }

    @Bean
    CalculatorTool<TfsaCalculator.TfsaRequest, TfsaCalculator.TfsaResponse> tfsaTool(
            TfsaCalculator tfsaCalculator, TfsaNormalizer tfsaNormalizer) {
        return CalculatorTool.<TfsaCalculator.TfsaRequest, TfsaCalculator.TfsaResponse>builder()
                .name("personal-registered-tfsa")
                .requestType(TfsaCalculator.TfsaRequest.class)
                .responseType(TfsaCalculator.TfsaResponse.class)
                .run(request -> tfsaCalculator.calculate(tfsaNormalizer.normalize(request)))
                .calculator(tfsaCalculator)
                .build();
    }

    @Bean
    CalculatorTool<RrspRequest, RrspCalculator.RrspResponse> rrspTool(
            RrspCalculator rrspCalculator, RrspNormalizer rrspNormalizer) {
        return CalculatorTool.<RrspRequest, RrspCalculator.RrspResponse>builder()
                .name("personal-registered-rrsp")
                .requestType(RrspRequest.class)
                .responseType(RrspCalculator.RrspResponse.class)
                .run(request -> rrspCalculator.calculate(rrspNormalizer.normalize(request)))
                .calculator(rrspCalculator)
                .build();
    }

    @Bean
    RrspController rrspController(
            RrspCalculator rrspCalculator, RrspNormalizer rrspNormalizer, PublishedYears publishedYears) {
        return new RrspController(rrspCalculator, rrspNormalizer, publishedYears);
    }

    @Bean
    TfsaController tfsaController(
            TfsaCalculator tfsaCalculator, TfsaNormalizer tfsaNormalizer, PublishedYears publishedYears) {
        return new TfsaController(tfsaCalculator, tfsaNormalizer, publishedYears);
    }

    @Bean
    LockedInTables federalLockedInTables(ReferenceData reference) {
        return LockedInTables.builder()
                .jurisdiction(LockedInJurisdiction.FED)
                .rules(reference.read(
                        ReferenceTable.of(LOCKED_IN_RULES, FEDERAL),
                        "registered/locked-in/federal.json",
                        DefaultLockedInRules.Rules.class))
                .maximums(reference.byYear(
                        ReferenceTable.of(LIF_MAXIMUMS, FEDERAL),
                        "registered/lif/{year}/federal.json",
                        LifMaximumRules.MaximumFormula.class))
                .build();
    }

    @Bean
    LockedInRules lockedInRules(List<LockedInTables> jurisdictions, ContributionTables contributionTables) {
        return new DefaultLockedInRules(
                jurisdictions.stream().collect(toMap(LockedInTables::jurisdiction, LockedInTables::rules)),
                contributionTables.cpp());
    }

    @Bean
    RrifMinimumRules rrifMinimumRules(ReferenceData reference) {
        return DefaultRrifMinimumRules.of(reference.read(
                ReferenceTable.of(RRIF_MINIMUMS, FEDERAL),
                "registered/rrif-minimum-rates.json",
                DefaultRrifMinimumRules.Reference.class));
    }

    @Bean
    WithdrawalLimitsCalculator withdrawalLimitsCalculator(
            RrifMinimumRules rrifMinimumRules,
            List<LockedInTables> jurisdictions,
            LockedInRules lockedInRules,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultWithdrawalLimitsCalculator(
                rrifMinimumRules, LifMaximumRules.of(jurisdictions), lockedInRules, engineVersion);
    }

    @Bean
    WithdrawalLimitsNormalizer withdrawalLimitsNormalizer(Validator validator, Clock clock) {
        return new DefaultWithdrawalLimitsNormalizer(validator, clock);
    }

    @Bean
    CalculatorTool<WithdrawalLimitsRequest, WithdrawalLimitsCalculator.WithdrawalLimits> withdrawalLimitsTool(
            WithdrawalLimitsCalculator withdrawalLimitsCalculator,
            WithdrawalLimitsNormalizer withdrawalLimitsNormalizer) {
        return CalculatorTool.<WithdrawalLimitsRequest, WithdrawalLimitsCalculator.WithdrawalLimits>builder()
                .name("personal-registered-withdrawal-limits")
                .requestType(WithdrawalLimitsRequest.class)
                .responseType(WithdrawalLimitsCalculator.WithdrawalLimits.class)
                .run(request -> withdrawalLimitsCalculator.calculate(withdrawalLimitsNormalizer.normalize(request)))
                .calculator(withdrawalLimitsCalculator)
                .build();
    }

    @Bean
    WithdrawalLimitsController withdrawalLimitsController(
            WithdrawalLimitsCalculator withdrawalLimitsCalculator,
            WithdrawalLimitsNormalizer withdrawalLimitsNormalizer,
            PublishedYears publishedYears,
            LockedInRules lockedInRules) {
        return new WithdrawalLimitsController(
                withdrawalLimitsCalculator, withdrawalLimitsNormalizer, publishedYears, lockedInRules);
    }
}
