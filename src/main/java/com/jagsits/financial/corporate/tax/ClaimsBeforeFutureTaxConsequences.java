package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * A year receiving a later year's losses: its claims as determined before them (s. 89(1) "general rate income pool" A,
 * "before taking into consideration the specified future tax consequences for the particular taxation year"; s. 248(1)
 * "specified future tax consequence" (a)), which its GRIP reads. Not "as first filed", which differs for a return
 * amended since.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class ClaimsBeforeFutureTaxConsequences {

    @FormLine(
            form = Form.T2_SCHEDULE_2,
            line = "260",
            name = "Amount applied in the current year against taxable income",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money donations = Money.ZERO;

    /** In full (the T2's line 332 is the allowable part). */
    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "225",
            name = "Capital losses from previous tax years applied against the current-year net capital gain",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money capitalLosses = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "130",
            name = "Non-capital losses of previous tax years applied in the current tax year",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonCapitalLosses = Money.ZERO;

    /** The year's claims with these in place of its own. */
    Claims applied(Claims claims) {
        return claims.withDonations(donations).withCapitalLosses(capitalLosses).withNonCapitalLosses(nonCapitalLosses);
    }
}
