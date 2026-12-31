package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import java.time.LocalDate;
import lombok.Builder;

/**
 * What of the capital dividends that became payable on a day was past the CDA immediately before (s. 83(2)(a)): a
 * taxable dividend bearing Part III tax (s. 184(2)), unless elected a separate one (s. 184(3)).
 *
 * @param onWindingUp the excess of the dividend paid on the winding-up (s. 84(2)), to the wind-up's holders
 */
@Builder(toBuilder = true)
public record ExcessCapitalDividend(
        LocalDate date,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "184(2)",
                name = "Capital dividends in excess of the capital dividend account")
        Money amount,

        @Statute(act = Act.INCOME_TAX_ACT, section = "184(3)", name = "Election to treat excess as separate dividend")
        boolean separateDividend,

        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        boolean onWindingUp) {

    public ExcessCapitalDividend {
        requireNonNull(date);
        requireNonNull(amount);
    }
}
