package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;

/**
 * A year's interest deemed received by an individual on a transfer or loan to a corporation (ITA s. 74.4(2)), from
 * the outstanding amounts and prescribed rates the request gives, using {@link CorporateAttributionRules} and
 * {@link com.jagsits.financial.personal.tax.PersonalTaxRules}.
 */
public interface CorporateAttributionCalculator extends Calculator {
    CorporateAttributionResponse calculate(CorporateAttributionRequest request);

    /**
     * s. 84(3): on a redemption of its shares, the amount paid over their paid-up capital is a dividend the
     * corporation is deemed to pay and the holder to receive.
     *
     * @param paid          what the corporation pays on redeeming the shares
     * @param paidUpCapital the shares' paid-up capital returned with it
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
    Money deemedDividend(Money paid, Money paidUpCapital);
}
