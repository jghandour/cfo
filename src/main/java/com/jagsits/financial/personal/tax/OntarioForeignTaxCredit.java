package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;

/** Taxation Act, 2007 s. 21, the individual's and the trust's alike (T2036, T3ON line 33). */
final class OntarioForeignTaxCredit {

    private OntarioForeignTaxCredit() {}

    /**
     * s. 21(2)'s D (T2036 line 2): what ITA s. 126(1) allows, claimed or not; where ITA s. 127.5 determines the federal
     * tax (a minimum tax over Division E's), s. 21(3)'s D, the s. 127.54(2) special foreign tax credit × C ÷ I, where C
     * is the non-business-income tax paid to the foreign country (including a U.S. state's tax on U.S. social security
     * benefits, s. 21(4) para. 1, ITA s. 126(6)) and I is s. 127.54(1)'s foreign taxes without "2/3 of" (which excludes
     * that state tax). Where I is nil (only that state tax is paid), the ratio is taken as 1 so the federal credit is
     * not credited again by Ontario (docs/model/personal-tax.md, Readings).
     *
     * @param federalAllowed            what ITA s. 126(1) allows (T2209 line 3)
     * @param specialCredit             ITA s. 127.54(2)'s (T691 Part 4 line 11)
     * @param federalMinimumTax         the minimum tax over Division E's tax (T691 Part 5 line 11)
     * @param foreignTaxPaid            s. 21(3)'s C, non-business-income tax paid to the foreign country
     * @param specialCreditForeignTaxes s. 21(3)'s I, ITA s. 127.54(1) foreign taxes without "2/3 of"
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "21(2)", name = "Foreign tax credit")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "21(3)", name = "When minimum tax applies")
    static Money federalCredit(
            Money federalAllowed,
            Money specialCredit,
            Money federalMinimumTax,
            Money foreignTaxPaid,
            Money specialCreditForeignTaxes) {
        if (!federalMinimumTax.isPositive()) {
            return federalAllowed;
        }
        return specialCreditForeignTaxes.isPositive()
                ? specialCredit.times(Ratio.of(foreignTaxPaid, specialCreditForeignTaxes))
                : specialCredit;
    }
}
