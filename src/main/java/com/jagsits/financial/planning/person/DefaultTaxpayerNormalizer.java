package com.jagsits.financial.planning.person;

import com.jagsits.financial.common.Warning;
import com.jagsits.financial.planning.common.Normalized;
import com.jagsits.financial.planning.event.PlanDate;
import java.util.List;

class DefaultTaxpayerNormalizer implements TaxpayerNormalizer {

    @Override
    public Normalized<Taxpayer> normalize(Taxpayer taxpayer, PensionDefaults defaults, ResidenceDefault residence) {
        var normalized = taxpayer;
        var cpp = taxpayer.findCpp();
        if (cpp.isPresent()) {
            normalized = normalized.withCpp(cpp.get().toBuilder()
                    .starts(cpp.get().findStarts().orElse(age(taxpayer, defaults.cppStartAge())))
                    .build());
        }
        var oas = taxpayer.findOas();
        if (oas.isPresent()) {
            normalized = normalized.withOas(oas.get()
                    .withStarts(oas.get().findStarts().orElse(age(taxpayer, defaults.oasStartAge())))
                    .withResidencyYears(oas.get().findResidencyYears().orElse(defaults.oasResidencyYears())));
        }
        if (!taxpayer.getResidences().isEmpty()) {
            return Normalized.of(normalized);
        }
        normalized = normalized.withResidences(List.of(Residence.builder()
                .from(taxpayer.getBirthDate())
                .province(residence.province())
                .build()));
        if (residence.listed().stream().allMatch(residence.province()::equals)) {
            return Normalized.of(normalized);
        }
        var assumed = Warning.of(
                residence.startYear(),
                "PROVINCE_ASSUMED",
                List.of(taxpayer.getId()),
                String.format(
                        "%s lists no residence, so they're taken to live in %s throughout, while the plan lists %s: give their residences.",
                        taxpayer.displayName(), residence.province(), residence.listed()));
        return Normalized.<Taxpayer>builder()
                .value(normalized)
                .added(List.of(assumed))
                .build();
    }

    private static PlanDate age(Taxpayer taxpayer, int age) {
        return PlanDate.Age.builder().personId(taxpayer.getId()).age(age).build();
    }
}
