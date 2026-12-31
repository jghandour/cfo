package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.List;

/**
 * The Ontario tax reduction (ON428 lines 73 to 80; Taxation Act, 2007 s. 20): 2 × (the basic reduction + an amount per
 * dependant) − line 73, not below 0.
 */
final class OntarioTaxReduction {

    /** s. 20(7)(a) and (b): the age reached by December 31 that divides them. */
    static final int ADULT_AGE = 18;

    private OntarioTaxReduction() {}

    /**
     * B (line 75): children up to the age limit. C (line 76, s. 20(7)): each infirm dependant, one the couple is entitled
     * to the eligible dependant or caregiver amount (s. 9(4), (6.1)) or the disability amount (s. 9(13), ITA s.
     * 118.3(2): none where an attendant's or a nursing home's expenses are claimed for them, (2)(b)) for,
     * entitlement being the provision's conditions met, whatever its formula leaves (as s. 9(7.1) is read), and a spouse
     * whose disability amount transfers (s. 9(17)). A child under 18 at year end only for the disability amount, or for
     * the caregiver amount they would have at 18 (s. 20(7)(b)), which nobody would where someone is entitled to the
     * amount for an eligible dependant for them (ITA s. 118(4)(c)): the child of a single parent, infirm, is in B only.
     *
     * @param dependants those the return counts (TaxpayerIncome.ProvincialDependants)
     * @param tax        line 73
     * @param floor      what the reduction leaves at least
     */
    static Money reduction(OntarioTaxTables ontario, List<ClaimedDependant> dependants, Money tax, Money floor) {
        return twicePersonalAmount(ontario, dependants)
                .toWorking()
                .minus(tax.toWorking())
                .atLeastZero()
                .min(tax.minus(floor).atLeastZero().toWorking())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** Twice the personal amount (2 × (basic + perDependant × (children + impaired)), ON428 line 78). */
    static Money twicePersonalAmount(OntarioTaxTables ontario, List<ClaimedDependant> dependants) {
        var taxReduction = ontario.getTaxReduction();
        long children = dependentChildren(taxReduction, dependants);
        long impaired = impairedDependants(dependants);
        return taxReduction
                .getBasic()
                .plus(taxReduction.getPerDependant().times(children + impaired))
                .times(2);
    }

    @FormLine(form = Form.ON428, line = "60969", name = "Number of dependent children")
    private static long dependentChildren(
            OntarioTaxTables.TaxReduction taxReduction, List<ClaimedDependant> dependants) {
        if (dependants.isEmpty()) {
            return 0;
        }
        int maxAge = taxReduction.getDependantMaxAge();
        long count = 0;
        for (int i = 0; i < dependants.size(); i++) {
            var d = dependants.get(i);
            if (!d.spouse() && d.age() <= maxAge) {
                count++;
            }
        }
        return count;
    }

    @FormLine(form = Form.ON428, line = "60970", name = "Number of dependants with a mental or physical impairment")
    private static long impairedDependants(List<ClaimedDependant> dependants) {
        if (dependants.isEmpty()) {
            return 0;
        }
        long count = 0;
        for (int i = 0; i < dependants.size(); i++) {
            var d = dependants.get(i);
            if (d.spouse()
                    || d.disabilityTransferEntitled()
                    || (d.infirm() && (d.age() >= ADULT_AGE || !d.eligibleDependantEntitled()))) {
                count++;
            }
        }
        return count;
    }
}
