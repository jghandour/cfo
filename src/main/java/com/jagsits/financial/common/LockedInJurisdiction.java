package com.jagsits.financial.common;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The pension legislation a locked-in account falls under: where the pension was earned, not where the owner lives.
 */
@Getter
@RequiredArgsConstructor
public enum LockedInJurisdiction {
    @Statute(
            act = Act.ONTARIO_PENSION_BENEFITS_REGULATION,
            section = "Schedule 1.1, 6(1)",
            name = "LIF maximum withdrawal")
    ON("Ontario (FSRA)"),
    @Statute(act = Act.PENSION_BENEFITS_STANDARDS_REGULATIONS, section = "20.1(1)(d)", name = "LIF maximum withdrawal")
    FED("Federal (OSFI)");

    public static final LockedInJurisdiction DEFAULT = of(Province.DEFAULT);

    private final String title;

    /** The province's: its constant here bears the province's name (ProvincialRulesTest holds every one has one). */
    public static LockedInJurisdiction of(Province province) {
        return valueOf(province.name());
    }
}
