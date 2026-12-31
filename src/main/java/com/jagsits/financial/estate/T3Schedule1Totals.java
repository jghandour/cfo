package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * T3 Schedule 1's totals as the return was asked them (the request's {@code capitalGains} and its information slips'
 * part): the gains of the trust's own T3 information slips, and the year's total with them (a net loss negative). Not
 * among them: the s. 104(4) day's (Form T1055) and the gains the return itself works on property it distributes or
 * winds up, each reported with its own disposition.
 */
@Builder(toBuilder = true)
public record T3Schedule1Totals(
        @FormLine(
                form = Form.T3_SCHEDULE_1,
                line = "1100",
                name = "T3 information slips – Capital gains (or losses)",
                precision = Precision.CENTS)
        Money informationSlipsCapitalGains,

        @FormLine(
                form = Form.T3_SCHEDULE_1,
                line = "21",
                name = "Total capital gains (or losses)",
                precision = Precision.CENTS)
        Money capitalGainsOrLosses)
        implements Deflatable<T3Schedule1Totals> {

    public T3Schedule1Totals {
        requireNonNull(informationSlipsCapitalGains);
        requireNonNull(capitalGainsOrLosses);
    }

    @Override
    public T3Schedule1Totals deflate(Factor inflationFactor) {
        return T3Schedule1Totals.builder()
                .informationSlipsCapitalGains(informationSlipsCapitalGains.deflate(inflationFactor))
                .capitalGainsOrLosses(capitalGainsOrLosses.deflate(inflationFactor))
                .build();
    }
}
