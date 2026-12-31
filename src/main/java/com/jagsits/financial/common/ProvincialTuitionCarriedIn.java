package com.jagsits.financial.common;

/**
 * A province's unused tuition and education credits carried in from the year before, as an amount: each province names
 * its own form line and Act for it, so personal tax requests and plan openings both reference this via
 * {@code @FormLineByJurisdiction} and {@code @StatuteByJurisdiction}.
 */
public interface ProvincialTuitionCarriedIn {

    /** Unused provincial tuition and education credits carried in from the year before, as an amount. */
    Money tuitionCarriedIn();
}
