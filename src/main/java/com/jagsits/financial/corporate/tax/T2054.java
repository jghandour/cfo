package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import java.time.LocalDate;
import lombok.Builder;

/**
 * A capital dividend's election under s. 83(2), its T2054: the day it became payable, the dividend, the CDA
 * immediately before and what of the dividend was past it, the excess subject to Part III tax (s. 184(2)) unless
 * elected a separate taxable dividend (s. 184(3)). Amounts at the cent; T2054 writes them in dollars.
 *
 * @param onWindingUp paid on the winding-up (s. 84(2)), to the wind-up's holders: no holder's dividends received
 *                    before it are of it
 */
@Builder(toBuilder = true)
public record T2054(
        @FormLine(form = Form.T2054, line = "120", name = "Date the dividend becomes payable")
        LocalDate payable,

        @FormLine(
                form = Form.T2054,
                line = "100",
                name = "The full amount of the dividend for which this election is made",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
        Money dividend,

        @FormLine(
                form = Form.T2054,
                line = "110",
                name = "CDA immediately before this dividend becomes payable",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "89(1)", name = "Capital dividend account")
        Money cdaImmediatelyBefore,

        @FormLine(
                form = Form.T2054,
                line = "2A",
                name = "Excess amount, if any, subject to Part III tax",
                precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "184(2)",
                name = "Capital dividends in excess of the capital dividend account")
        Money excess,

        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        boolean onWindingUp) {

    public T2054 {
        requireNonNull(payable);
        requireNonNull(dividend);
        requireNonNull(cdaImmediatelyBefore);
        requireNonNull(excess);
    }
}
