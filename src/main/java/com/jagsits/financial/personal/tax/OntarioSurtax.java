package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;

/**
 * Taxation Act, 2007 s. 16(1): each tier's rate on the basic tax past its threshold, summed. The return writes each
 * tier to the cent (ON428 lines 66 and 67, then 68; T3ON lines 25 and 26, then 13410); T4127's V1 takes them unrounded.
 */
final class OntarioSurtax {

    private OntarioSurtax() {}

    static Money onTheReturn(OntarioTaxTables ontario, Money basic) {
        return onTheReturn(ontario, basic.toWorking());
    }

    /** Each tier written to the cent, on a basic tax a worksheet carries unrounded. */
    static Money onTheReturn(OntarioTaxTables ontario, WorkingMoney basic) {
        Money surtax = Money.ZERO;
        for (var tier : ontario.getSurtax().getTiers()) {
            surtax = surtax.plus(onTier(tier, basic).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        }
        return surtax;
    }

    static WorkingMoney withheld(OntarioTaxTables ontario, WorkingMoney basic) {
        WorkingMoney surtax = WorkingMoney.ZERO;
        for (var tier : ontario.getSurtax().getTiers()) {
            surtax = surtax.plus(onTier(tier, basic));
        }
        return surtax;
    }

    static boolean atTopTier(OntarioTaxTables ontario, Money basic) {
        var tiers = ontario.getSurtax().getTiers();
        return !tiers.isEmpty() && basic.isGreaterThan(tiers.getLast().getOnProvincialTaxOver());
    }

    private static WorkingMoney onTier(OntarioTaxTables.SurtaxTier tier, WorkingMoney basic) {
        return basic.minus(tier.getOnProvincialTaxOver().toWorking())
                .atLeastZero()
                .times(tier.getRate());
    }
}
