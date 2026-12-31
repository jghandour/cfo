package com.jagsits.financial.planning.person;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.AgreementPeriod;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.StatusOnJuly1977;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class OasPension {

    /**
     * The month after this date or event, held between the months after the person turns 65 and 70 (reference/oas).
     * Empty: the earliest age.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate starts;

    /**
     * As of 65, 47 at most; the pension counts them up to the full pension's years. Empty: the full pension's years.
     */
    @Min(0)
    @Max(47)
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "3(2)", name = "Partial pension")
    Integer residencyYears;

    /**
     * The months lived in Canada past residencyYears' whole years, as of 65: the ten, twenty and forty years are of the
     * aggregate period (OAS Act s. 3(1)(c), (2)(b), 9(4)), the amount counts its whole years (s. 3(4)).
     */
    @Min(0)
    @Max(11)
    @Builder.Default
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "3(2)", name = "Partial pension")
    int residencyMonths = 0;

    /**
     * The months of that residence before January 1, 1952: the United States agreement counts residence in Canada only
     * from then (Art. VIII(1)(b)(i), IX(1)). Only one 18 before 1952 has any.
     */
    @Min(0)
    @Builder.Default
    int residencyMonthsBefore1952 = 0;

    /**
     * What they were on July 1, 1977, if one of what OAS Act s. 3(1)(a), (b)(i) names: a pensioner then has the full
     * pension; one 25 then (resident in Canada, having resided there after 18, or holding a valid immigration visa) has
     * it from 65 with residence in Canada the ten years before approval, or the year before it with presence in Canada
     * after 18 before those ten years three times the absences in them (s. 3(1)(b)(iii)). Empty: none of them.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "3(1)(a)", name = "Full pension to a pensioner on July 1, 1977")
    @Statute(
            act = Act.OLD_AGE_SECURITY_ACT,
            section = "3(1)(b)",
            name = "Full pension to one 25 and in Canada on July 1, 1977")
    StatusOnJuly1977 statusOnJuly1977;

    /**
     * The day the residence in Canada counted at 65 last began, for s. 3(1)(b)(iii)'s ten years. Empty: the residence
     * given is the months just before the 65th birthday, or the day they cease to reside in Canada if that's earlier.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(
            act = Act.OLD_AGE_SECURITY_ACT,
            section = "3(1)(b)",
            name = "Full pension to one 25 and in Canada on July 1, 1977")
    LocalDate residentInCanadaSince;

    /**
     * The months present in Canada after 18 before residentInCanadaSince (s. 3(1)(b)(iii)'s presence before the ten
     * years, which they're taken to be before).
     */
    @Min(0)
    @Builder.Default
    @Statute(
            act = Act.OLD_AGE_SECURITY_ACT,
            section = "3(1)(b)",
            name = "Full pension to one 25 and in Canada on July 1, 1977")
    int presenceBeforeResidenceMonths = 0;

    /**
     * In order and not overlapping, at any age, as the OAS estimate takes them (its periodsAbroad); the rest is lived
     * in Canada.
     */
    @Builder.Default
    List<@Valid PeriodAbroad> periodsAbroad = List.of();

    /**
     * Periods another country credits under its social security agreement with Canada (OAS Act s. 40(1)(d); the
     * countries GET /api/v1/personal/benefit/oas/agreements lists), not also in residencyYears: under the ten or twenty
     * years' residence in Canada, they count toward them, the amount staying on residence in Canada alone, with at
     * least the agreement's minimum of it (a year).
     */
    @Builder.Default
    List<@Valid AgreementPeriod> agreementPeriods = List.of();

    public Optional<StatusOnJuly1977> findStatusOnJuly1977() {
        return Optional.ofNullable(statusOnJuly1977);
    }

    public Optional<LocalDate> findResidentInCanadaSince() {
        return Optional.ofNullable(residentInCanadaSince);
    }

    public Optional<PlanDate> findStarts() {
        return Optional.ofNullable(starts);
    }

    @JsonIgnore
    public PlanDate getStarts() {
        return findStarts().orElseThrow(() -> new IllegalStateException("OAS start isn't normalized"));
    }

    public Optional<Integer> findResidencyYears() {
        return Optional.ofNullable(residencyYears);
    }

    @JsonIgnore
    public int getResidencyYears() {
        return findResidencyYears().orElseThrow(() -> new IllegalStateException("OAS residence isn't normalized"));
    }
}
