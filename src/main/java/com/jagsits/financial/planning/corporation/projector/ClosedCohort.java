package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.planning.funding.Retyped;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A cohort's close: the taxation years of corporations ending on one day, run through their rounds, filed and closed,
 * what the household's year ({@link CorporationsYear}) is assembled from; its request as filed is merged into the
 * calendar year's by member ({@link CorporateReworks#file(java.time.Year, CorporateTaxRequest)}).
 *
 * @param corporations each one's row as closed
 * @param booked each one's flows booked in its year
 * @param taxPayments each one's tax payments as its year settled them
 * @param retyped each one's capital dividends retyped in its rounds, where any were
 * @param warnings the rounds' and each corporation's
 * @param filedRequest the cohort's filed request (without wind-ups, with balance sheets); retained for second-in-year
 *     cohorts whose rows aren't merged into {@link CorporateReworks#file(java.time.Year, CorporateTaxRequest)}
 * @param askedRequest the request as the rounds asked it
 * @param capitalDividendsPastCda each one's capital dividends past its CDA, by day
 * @param beforeClosing each one closing at its year's end as it stood before
 * @param filedAcross at an associated group's last close of the calendar year, the rows of its members that closed
 *     earlier in it as the cohort's request held them (CorporateTaxRequests.filedAcross); none otherwise
 * @param reassessedAcross each member of the cohort's groups that closed its year earlier in the calendar year and
 *     whose return this close, the group's last of the calendar year, reassessed (CorporateReworks.reassessGroupAcross)
 * @param nextYearBusinessLimits each reassessed earlier member's updated next-year business limit
 * @param holderReassessedAcross provisional holder returns reassessed when this cohort closed as a payer
 */
@Builder(toBuilder = true)
record ClosedCohort(
        Map<CorporationId, CorporateYear> corporations,
        Map<CorporationId, List<CorporateFlow>> booked,
        Map<CorporationId, List<CorporateFlow>> taxPayments,
        Map<CorporationId, List<Retyped>> retyped,
        List<Warning> warnings,
        @Nullable CorporateTaxRequest filedRequest,
        CorporateTaxRequest askedRequest,
        Map<CorporationId, Map<LocalDate, Money>> capitalDividendsPastCda,
        Map<CorporationId, CorporationsYear.BeforeClosing> beforeClosing,
        List<CorporateTaxYear> filedAcross,
        Map<CorporationId, ReassessedAcross> reassessedAcross,
        Map<CorporationId, Money> nextYearBusinessLimits,
        List<CorporationsYear.HolderReassessed> holderReassessedAcross) {

    ClosedCohort {
        corporations = Maps.copyOf(corporations);
        booked = Maps.copyOf(booked);
        taxPayments = Maps.copyOf(taxPayments);
        retyped = Maps.copyOf(retyped);
        warnings = List.copyOf(warnings);
        capitalDividendsPastCda = Maps.copyOf(capitalDividendsPastCda);
        beforeClosing = Maps.copyOf(beforeClosing);
        filedAcross = List.copyOf(filedAcross);
        reassessedAcross = Maps.copyOf(reassessedAcross);
        nextYearBusinessLimits = nextYearBusinessLimits == null ? Map.of() : Map.copyOf(nextYearBusinessLimits);
        holderReassessedAcross = holderReassessedAcross == null ? List.of() : List.copyOf(holderReassessedAcross);
    }

    /**
     * A return filed earlier in the calendar year as this close reassessed it.
     *
     * @param tax the return as reassessed
     * @param change what the reassessment changed of it as filed
     */
    @Builder(toBuilder = true)
    record ReassessedAcross(CorporateTax tax, ReassessmentChange change) {}
}
