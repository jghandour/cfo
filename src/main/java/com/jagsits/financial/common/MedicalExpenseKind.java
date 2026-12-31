package com.jagsits.financial.common;

import lombok.RequiredArgsConstructor;

/**
 * Classification of an eligible medical expense under ITA s. 118.2(2) and its provincial counterparts, distinguishing
 * attendant and nursing-home expenses that interact with the disability tax credit (s. 118.3(1)(c), (2)(b)) and the s.
 * 118.2(2)(b.1) per-patient cap.
 */
@RequiredArgsConstructor
public enum MedicalExpenseKind {

    /** General medical expense under s. 118.2(2) other than attendant care or nursing-home care in (b) to (d). */
    OTHER(false, false),

    /**
     * Full-time attendant or care in a nursing home for a patient eligible for the disability tax credit (ITA s.
     * 118.2(2)(b)): bars claiming the disability amount (s. 118.3(1)(c), (2)(b)).
     */
    ATTENDANT_OR_NURSING_WITH_DTC(true, true),

    /**
     * Attendant care for a patient eligible for the disability tax credit claimed alongside the disability amount (ITA
     * s. 118.2(2)(b.1)): capped per patient ($10,000 federally, $20,000 if claiming taxpayer dies in the year; indexed
     * in provinces that index it).
     */
    ATTENDANT_CARE_CAP(true, false),

    /**
     * Full-time attendant at home certified by a medical practitioner (ITA s. 118.2(2)(c)): bars claiming the
     * disability amount (s. 118.3(1)(c), (2)(b)).
     */
    FULL_TIME_ATTENDANT_AT_HOME(false, true),

    /**
     * Full-time care in a nursing home because of lack of normal mental capacity (ITA s. 118.2(2)(d)): bars claiming
     * the disability amount (s. 118.3(1)(c), (2)(b)).
     */
    NURSING_HOME(false, true);

    private final boolean requiresDisabilityTaxCredit;
    private final boolean barsDisabilityAmount;

    /** Whether the patient must be eligible for the disability tax credit (ITA s. 118.2(2)(b), (b.1)). */
    public boolean requiresDisabilityTaxCredit() {
        return requiresDisabilityTaxCredit;
    }

    /** Whether claiming this expense bars the disability amount for the patient (ITA s. 118.3(1)(c), (2)(b)). */
    public boolean barsDisabilityAmount() {
        return barsDisabilityAmount;
    }
}
