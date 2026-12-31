package com.jagsits.financial.personal.benefit.oas;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.AgreementPeriod;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.StatusOnJuly1977;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A standalone OAS estimate, in the reference year's dollars.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidPeriodsAbroad
@KnownAgreements
@ValidResidenceBefore1952
@ValidFirstPayment
@ValidJuly1977
public class OasEstimateRequest {

    @NotNull
    @FormLine(form = Form.ISP_3550, line = "A5", name = "Date of birth")
    @FormLine(form = Form.ISP_3008, line = "4", name = "Date of birth")
    LocalDate birthDate;

    /**
     * Years lived in Canada after 18, as of 65 (47 at most), as they are: the pension counts them up to the full
     * pension's years (reference/oas). Empty: the full pension's years.
     */
    @Min(0)
    @Max(47)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "3(2)", name = "Partial pension")
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "3(3)", name = "Amount of a partial pension")
    Integer residencyYears;

    /**
     * The months lived in Canada past residencyYears' whole years, as of 65: the ten, twenty and forty years are of the
     * aggregate period (OAS Act s. 3(1)(c), (2)(b), 9(4)), the amount counts its whole years (s. 3(4)).
     */
    @Min(0)
    @Max(11)
    @Builder.Default
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "3(2)", name = "Partial pension")
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "3(3)", name = "Amount of a partial pension")
    int residencyMonths = 0;

    /**
     * The months of that residence before January 1, 1952: the United States agreement counts residence in Canada only
     * from then, toward the ten and twenty years and for the amount of a pension it alone makes payable (Art.
     * VIII(1)(b)(i), IX(1)). Only one 18 before 1952 has any.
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
     * given is the months counted back from the 65th birthday, or from the day they ceased to reside of a period they're
     * in at 65, over the time resided in Canada, each period of non-residence before then left out: residence from the
     * day it began but for those periods, which count as absences.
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
     * years, which they're taken to be before), each the days from as many months before that day.
     */
    @Min(0)
    @Builder.Default
    @Statute(
            act = Act.OLD_AGE_SECURITY_ACT,
            section = "3(1)(b)",
            name = "Full pension to one 25 and in Canada on July 1, 1977")
    int presenceBeforeResidenceMonths = 0;

    /**
     * The periods outside Canada, in order and not overlapping, each absent while residing there (ABSENT) or not
     * residing there (CEASED_TO_RESIDE); the rest of the time they live in Canada, each month after 65 another month of
     * residence (s. 3(1)(c), (2)(b)). Ceasing to reside under 20 years' residence stops the pension six months after
     * the end of that month until the month they resume residence (s. 9(3), (4)), and none is paid on an application
     * approved while not resident (s. 3(2)(b)); six consecutive months absent under 20 years' residence at leaving
     * suspends it, the month they left not counted, until the month they're back (s. 9(1), (2)), and a month it would
     * be isn't a month of deferral (s. 7.1(4)(c)). At any age: the months before 65 are residencyYears' (which leave
     * out a period before 65), the periods before 65 read for s. 3(1)(b)(iii)'s ten years and s. 3(2)(b)'s day before
     * approval.
     */
    @FormLine(form = Form.ISP_3550, line = "B6", name = "Residence history")
    @FormLine(form = Form.ISP_3008, line = "13", name = "Residence history")
    @Builder.Default
    List<@Valid PeriodAbroad> periodsAbroad = List.of();

    /**
     * Periods another country credits under its social security agreement with Canada (OAS Act s. 40(1)(d); the
     * countries in reference/oas/agreements.json), not also in residencyYears: under the ten or twenty years' residence
     * in Canada, they count toward them, the amount staying on residence in Canada alone, with at least the agreement's
     * minimum of it (a year).
     */
    @Builder.Default
    List<@Valid AgreementPeriod> agreementPeriods = List.of();

    /**
     * Prices' growth each year from the reference year where prices is empty: nominal amounts and the nominal
     * break-even use it. Defaults to 2.5%.
     */
    @NotNull
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @Builder.Default
    @Given
    Rate inflationRate = Rate.of("0.025");

    /**
     * Net income from other sources each year (for the recovery tax, which also counts the OAS itself).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money otherNetIncome = Money.ZERO;

    @NotNull
    @Valid
    OasCalculator.Starts starts;

    /**
     * The prices the nominal amounts follow, standing in for the CPI the quarters not yet published are indexed by
     * (OAS Act s. 7(2)); empty: inflationRate's from the reference year.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    InflationIndexRequest prices;

    public Optional<InflationIndexRequest> findPrices() {
        return Optional.ofNullable(prices);
    }

    public Optional<StatusOnJuly1977> findStatusOnJuly1977() {
        return Optional.ofNullable(statusOnJuly1977);
    }

    public Optional<LocalDate> findResidentInCanadaSince() {
        return Optional.ofNullable(residentInCanadaSince);
    }

    Optional<Integer> findResidencyYears() {
        return Optional.ofNullable(residencyYears);
    }

    @JsonIgnore
    public int getResidencyYears() {
        return findResidencyYears()
                .orElseThrow(() -> new IllegalStateException("No residency years until the calculator fills them in"));
    }
}
