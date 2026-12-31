package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;

/** Taxation Act, 2007 s. 24(2); ON428 writes it to the cent on line 89, T4127's V2 takes it unrounded. */
final class OntarioHealthPremium {

    private OntarioHealthPremium() {}

    static WorkingMoney premium(OntarioTaxTables ontario, WorkingMoney t) {
        var premium = ontario.getHealthPremium();
        // Only the highest tier reached counts, so it's the only one computed.
        OntarioTaxTables.HealthPremiumTier reached = null;
        for (var tier : premium.getTiers()) {
            if (t.isGreaterThan(tier.getFrom().toWorking())) {
                reached = tier;
            }
        }
        if (reached == null) {
            return WorkingMoney.ZERO;
        }
        return reached.getBase()
                .toWorking()
                .plus(t.minus(reached.getFrom().toWorking()).times(reached.getRate()))
                .min(reached.getCap().toWorking());
    }

    /**
     * s. 24(0.1): taxable income plus, where s. 12.1 applies (the tax on split income), the split income; on a return
     * of rights or things none, s. 24(5) leaving out the income it reports, which is all it has.
     */
    static Money combinedIncome(ProvincialTax.Basis basis) {
        if (basis.income().separateReturns().separateReturn()) {
            return Money.ZERO;
        }
        return basis.taxableIncome().plus(basis.splitIncome());
    }
}
