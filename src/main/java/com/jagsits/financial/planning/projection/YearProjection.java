package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.common.NominalAndReal;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanId;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanYear;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.projection.trust.TrustYear;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A year of the projection.
 *
 * @param survivor        true once one of a couple has died
 * @param inflationFactor general CPI factor since the start year: real = nominal ÷ it
 * @param trace           the year's booked flows, only when the projection was asked to explain itself
 */
@Builder(toBuilder = true)
public record YearProjection(
        Year year,
        @Planner Factor yearFactor,
        Map<PersonId, Integer> ages,
        boolean survivor,
        @Planner Factor inflationFactor,
        HouseholdYear household,
        Map<CorporationId, NominalAndReal<CorporateYear>> corporations,
        @Nullable Map<InterCorporateLoanId, NominalAndReal<InterCorporateLoanYear>> interCorporateLoans,
        Map<TrustId, NominalAndReal<TrustYear>> trusts,
        YearAmounts nominal,
        YearAmounts real,
        @Nullable YearTrace trace) {

    public YearProjection {
        requireNonNull(year);
        requireNonNull(yearFactor);
        ages = unmodifiableMap(new LinkedHashMap<>(ages));
        requireNonNull(inflationFactor);
        requireNonNull(household);
        corporations = unmodifiableMap(new LinkedHashMap<>(corporations));
        interCorporateLoans =
                interCorporateLoans == null ? null : unmodifiableMap(new LinkedHashMap<>(interCorporateLoans));
        trusts = unmodifiableMap(new LinkedHashMap<>(trusts));
        requireNonNull(nominal);
        requireNonNull(real);
    }

    public boolean isPartial() {
        return yearFactor.compareTo(Factor.ONE) < 0;
    }

    public boolean isFunded() {
        return nominal.flows().shortfall().isZero();
    }
}
