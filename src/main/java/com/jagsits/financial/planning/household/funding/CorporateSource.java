package com.jagsits.financial.planning.household.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import java.util.List;
import lombok.Builder;
import lombok.With;

/**
 * Pays up to what it holds at the start of the year (its yearly limits come from {@link CorporateFunding}). Each year's
 * dividends fill the room's tranches in order (e.g. capital up to the CDA, then eligible up to GRIP), then are
 * non-eligible, shared in proportion among the people they went to. A corporation that tops up income pays its person
 * directly.
 *
 * @param recipientIds the people among its shareholders, where each holds their classes alone. Shortfall dividends go
 *     to the one with the lowest income so far this year until incomes are level, then evenly; no one goes past their
 *     income ceiling.
 * @param tosiFree the years its dividends to each person are free of TOSI; recipients aren't paid in others
 * @param runs its runs of entries in the funding order (DividendRun): each covers shortfalls up to the year's tranches
 *     through it
 * @param classes otherwise, the class each recipient's dividends are declared on, by its holders on the day: every
 *     holder of it is paid their part, the shortfall levelled across the classes, and the room and pools are for the
 *     whole
 */
@With
@Builder(toBuilder = true)
public record CorporateSource(
        CorporationId corporationId, List<PersonId> recipientIds, TosiFree tosiFree, int runs, FundingClasses classes) {

    public CorporateSource {
        requireNonNull(corporationId);
        recipientIds = List.copyOf(recipientIds);
        requireNonNull(tosiFree);
        requireNonNull(classes);
    }

    public static CorporateSourceBuilder builder() {
        return new CorporateSourceBuilder()
                .recipientIds(List.of())
                .tosiFree(TosiFree.NONE)
                .classes(FundingClasses.NONE);
    }
}
