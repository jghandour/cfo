package com.jagsits.financial.planning.business;

import com.jagsits.financial.common.DeductibleFrom;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Whoever carries on a business, as {@link BusinessAccruals} and {@link BusinessHstRequests} read it: a corporation.
 */
public interface BusinessOwner {

    /** Empty: it carries on none. */
    @Nullable
    BusinessIncome getBusinessIncome();

    List<RunningCost> getRunningCosts();

    /** Its books' figures for its year that includes the start, before the start. */
    Optional<BeforeStart> findBeforeStart();

    /** What a running cost that doesn't say is deducted from on {@code date}: the owner's own rule. */
    DeductibleFrom expensesDeductibleFrom(LocalDate date);
}
