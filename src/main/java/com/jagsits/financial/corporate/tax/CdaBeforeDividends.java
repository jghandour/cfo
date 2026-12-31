package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import java.time.LocalDate;
import lombok.Builder;

/**
 * The CDA immediately before the capital dividends that became payable on a day, as though none of the year's were
 * paid (s. 83(2)(a)): the opening with the year's gains, capital dividends received and insurance through the day.
 * Given from the first day the year's events move it from its opening on, above or below: a plan deciding the year's
 * capital dividends pays no more by a day than this less those it pays before it.
 */
@Builder(toBuilder = true)
public record CdaBeforeDividends(
        LocalDate date,

        @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
        Money balance) {

    public CdaBeforeDividends {
        requireNonNull(date);
        requireNonNull(balance);
    }
}
