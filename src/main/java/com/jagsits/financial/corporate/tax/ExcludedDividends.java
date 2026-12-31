package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The dividends s. 112(3.01) leaves out of those that reduce a corporation's loss on a share (s. 112(3)(b)): received
 * when it and the persons it doesn't deal with at arm's length owned in total 5% or less of the issued shares of each
 * class of the payer ((a)), on a share it owned throughout the 365 days that ended immediately before the disposition
 * ((b)); the taxpayer establishes both, so a fact not given counts the dividend. Both apply to a "qualified dividend"
 * (s. 112(6.1)): a wind-up's s. 84(2) dividend, and every one received before it, are one by (a), not being received
 * under s. 84(3).
 */
final class ExcludedDividends {

    private ExcludedDividends() {}

    /**
     * What s. 112(3)(b) counts of the dividends received on a holding before its disposition on {@code disposition}:
     * those given without their facts ({@code withoutFacts}), and each of {@code dividends} s. 112(3.01) doesn't leave
     * out.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "112(3.01)",
            name = "Loss on share that is capital property — excluded dividends")
    static Money counted(
            Money withoutFacts,
            List<DividendOnShares> dividends,
            CorporationId holder,
            @Nullable LocalDate ownedSince,
            LocalDate disposition,
            Rate smallHoldingThreshold) {
        Money counted = withoutFacts;
        for (var dividend : dividends) {
            boolean excluded = ShareLoss.ownedThroughout(ownedSince, disposition)
                    && dividend.findPayerShareholdings()
                            .filter(payer -> ShareLoss.smallHolding(
                                    payer, holder, dividend.getNotAtArmsLengthPersons(), smallHoldingThreshold))
                            .isPresent();
            if (!excluded) {
                counted = counted.plus(dividend.getAmount());
            }
        }
        return counted;
    }

    /** All of {@code dividends}, whatever s. 112(3.01) leaves out of them: what s. 88(1)(d)(i.1) reads. */
    static Money all(Money withoutFacts, List<DividendOnShares> dividends) {
        return dividends.stream().map(DividendOnShares::getAmount).reduce(withoutFacts, Money::plus);
    }
}
