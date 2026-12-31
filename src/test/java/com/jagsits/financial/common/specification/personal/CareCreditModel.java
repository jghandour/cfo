package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Ontario's CARE credit (the Ontario childcare access and relief from expenses tax credit, ON479 line 63050) from the
 * Taxation Act, 2007, written without the engine: s. 103.0.2(2)'s A × B with (3)'s rate and (1)'s definitions.
 *
 * <p>Sources: the Act as stored (src/test/resources/law/on-taxation-act-2026-07-01.txt), s. 103.0.2 and s. 84(1) para.
 * 14.2, (2.1) para. 1.2 (refundable, the final return's too); the lines as ON479 2025 and Schedule ON479-A 2025 number
 * them (src/test/resources/forms/on479-2025.txt, on479-a-2025.txt). Not indexed: s. 23(1) doesn't list s. 103.0.2.
 *
 * <p>Readings: past $150,000 para. 4's rate is below nil and the claim is of an amount "not exceeding" the credit, so
 * nothing. Adjusted income adds back split income (s. 20(1)(ww)), as the Act's words do though Schedule ON479-A's
 * arithmetic doesn't. A person alone with their own children has no supporting person (ITA s. 63(3)), so the family
 * adjusted income is their own adjusted income; of a couple living together all the year (CoupleCase), each is the
 * other's, both resident in Ontario, so it is the two adjusted incomes together. A fact the law asks that the request
 * can't express: a bankruptcy in the year (s. 103.0.2(4)); the cases have none.
 */
public final class CareCreditModel {

    /** ON479 line 63050. */
    public static final String CARE_CREDIT = "ON479.63050";

    private CareCreditModel() {}

    /** The person's credit: their line 21400 at the rate of their and their spouse's adjusted income. */
    public static BigDecimal single(PersonalTaxCase c) {
        BigDecimal spouse = c.spouseCareAdjustedIncome();
        return credit(
                PersonalTaxModel.childCareDeduction(c),
                PersonalTaxModel.careAdjustedIncome(c).add(spouse == null ? BigDecimal.ZERO : spouse));
    }

    /**
     * s. 103.0.2(2): A × B, nil where A is below nil; ON479-A's last line, written to the cent (line 63050).
     */
    public static BigDecimal credit(BigDecimal childCareDeduction, BigDecimal familyAdjustedIncome) {
        return PersonalTaxModel.line(
                rate(familyAdjustedIncome).max(BigDecimal.ZERO).multiply(childCareDeduction));
    }

    /** s. 103.0.2(3): stepRate off for each step "or part thereof" over the band's start. */
    static BigDecimal rate(BigDecimal familyAdjustedIncome) {
        var ontario = PersonalReferenceData.latestOntario();
        var bands = ontario.careBands();
        PersonalReferenceData.CareBand matched = bands.get(0);
        for (int i = 1; i < bands.size(); i++) {
            if (familyAdjustedIncome.compareTo(bands.get(i).over()) > 0) {
                matched = bands.get(i);
            }
        }
        BigDecimal step = matched.step();
        if (step == null) {
            return matched.rate();
        }
        BigDecimal parts = familyAdjustedIncome.subtract(matched.over()).divide(step, 0, RoundingMode.CEILING);
        return matched.rate().subtract(ontario.careStepRate().multiply(parts));
    }
}
