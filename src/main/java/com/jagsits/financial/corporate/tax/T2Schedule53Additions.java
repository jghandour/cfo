package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import lombok.Builder;
import lombok.With;

/**
 * Schedule 53's additions.
 *
 * @param afterTaxIncome            the after-tax part of the income taxed at the general rate (income that didn't
 *                                  get the small business rate)
 * @param eligibleDividendsReceived eligible dividends received, from portfolio and connected corporations
 * @param postWindUp                the subsidiaries' GRIP additions on their winding-up into it the year before
 *                                  (s. 89(6), line 240)
 */
@With
@Builder(toBuilder = true)
public record T2Schedule53Additions(
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"general rate income pool\"",
                name = "General rate income pool")
        Money afterTaxIncome,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"general rate income pool\"",
                name = "General rate income pool")
        Money eligibleDividendsReceived,

        @Statute(act = Act.INCOME_TAX_ACT, section = "89(6)", name = "GRIP addition — post-winding-up")
        Money postWindUp)
        implements Deflatable<T2Schedule53Additions> {

    public T2Schedule53Additions {
        requireNonNull(afterTaxIncome);
        requireNonNull(eligibleDividendsReceived);
        requireNonNull(postWindUp);
    }

    @Override
    public T2Schedule53Additions deflate(Factor inflationFactor) {
        return T2Schedule53Additions.builder()
                .afterTaxIncome(afterTaxIncome.deflate(inflationFactor))
                .eligibleDividendsReceived(eligibleDividendsReceived.deflate(inflationFactor))
                .postWindUp(postWindUp.deflate(inflationFactor))
                .build();
    }
}
