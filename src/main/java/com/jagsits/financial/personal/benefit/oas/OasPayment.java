package com.jagsits.financial.personal.benefit.oas;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import java.time.YearMonth;
import lombok.Builder;

/**
 * One month's pension.
 *
 * @param fullPension the full pension that month, with the 75+ increase but no deferral's: what a partial pensioner's
 * GIS adds to (s. 12(5))
 */
@Builder(toBuilder = true)
public record OasPayment(
        YearMonth month,

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7", name = "Amount of pension")
        Money paid,

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "7", name = "Amount of pension")
        Money fullPension) {

    public OasPayment {
        requireNonNull(month);
        requireNonNull(paid);
        requireNonNull(fullPension);
    }
}
