package com.jagsits.financial.personal.attribution;

import static com.jagsits.financial.common.form.Form.T1;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Engine;
import java.time.Year;
import java.util.List;
import lombok.Builder;

/**
 * What s. 74.4(2) attributes to the individual from the corporation.
 *
 * @param deemedInterest the interest at the prescribed rate less (e), (f) and (g), not below zero: the individual's,
 *                       on T1 line 12100
 */
@Builder(toBuilder = true)
public record CorporateAttributionResponse(
        Engine engine,
        Year year,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(2)(d)", name = "Interest at the prescribed rate")
        Money prescribedInterest,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(2)(e)", name = "Interest received on the transfer or loan")
        Money interestReceived,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(2)(f)", name = "Taxable dividends on the shares")
        Money dividendsOnShares,

        @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(2)(g)", name = "Designated person's split income")
        Money splitIncome,

        @FormLine(form = T1, line = "12100", name = "Interest and other investment income", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(2)", name = "Transfers and loans to corporations")
        Money deemedInterest,

        List<Warning> warnings)
        implements Warned<CorporateAttributionResponse> {

    @Override
    public CorporateAttributionResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static CorporateAttributionResponseBuilder builder() {
        return new CorporateAttributionResponseBuilder().warnings(List.of());
    }

    public CorporateAttributionResponse {
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        requireNonNull(year);
        requireNonNull(prescribedInterest);
        requireNonNull(interestReceived);
        requireNonNull(dividendsOnShares);
        requireNonNull(splitIncome);
        requireNonNull(deemedInterest);
    }
}
