package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.RoundingMode;

/**
 * Alternative minimum tax, T691 Parts 1 and 2 (in the year of death only to apply a carryover, {@link
 * #appliesCarryover}): the minimum amount regular tax is measured against; then Parts 4 and 5, the minimum tax over
 * regular tax, and Part 7, the additional taxes carried forward. Part 8's carryover is applied on Schedule 1.
 */
final class T691 {

    private T691() {}

    static T691Lines of(
            TaxTables.Federal federal,
            TaxpayerIncome claimed,
            T1NetIncome net,
            T1TaxableIncome taxable,
            JurisdictionTax.Credits credits) {
        return of(
                federal, claimed, net, taxable, credits, claimed.status().diesThisYear() && !appliesCarryover(claimed));
    }

    /**
     * Whether line 40427 applies a minimum tax carryover: then Part 1 is worked in the year of death too, s.
     * 120.2(1)(b)(ii) taking s. 127.51's minimum amount off what it may deduct (s. 127.55(c) switches off s. 127.5
     * alone, not s. 127.51; T691 Part 8 line 10 reads Part 1 line 103).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
    private static boolean appliesCarryover(TaxpayerIncome claimed) {
        return claimed.credits().minimumTaxCarryover().isPositive()
                && claimed.elections()
                        .minimumTaxCarryover()
                        .findGiven()
                        .map(Money::isPositive)
                        .orElse(true);
    }

    private static T691Lines of(
            TaxTables.Federal federal,
            TaxpayerIncome claimed,
            T1NetIncome net,
            T1TaxableIncome taxable,
            JurisdictionTax.Credits credits,
            boolean exempt) {
        // Adjusted taxable income (s. 127.52(1), T691 Part 1): taxable income before s. 3(f)'s floor, with s. 3(b)
        // recomputed at 1/1 on regular gains/losses (para. (d)) plus 3/10 on gifted securities (para. (d.1),
        // docs/model/personal-tax.md: netted with any regular net capital loss under s. 3(b), unlike T691 lines
        // 15-26), without the dividend gross-ups (para. (f)), and half of the sum of the written disallowed deductions
        // (paras. (h)(iv), (i)(i), (j): lines 25200, 21200, 21400, 21500, 21900, 22200, 22215, 25500, 22100 and 22900
        // less commission employee expenses) rounded once at T691 line 80. Split income stays out. Of line 25600,
        // para. (h)(iii) allows the treaty-exempt share of U.S. social security benefits (s. 110(1)(f)), not s.
        // 110(1)(h)'s, which T691 (starting from line 26000) never adds back: the law's, not the form's.
        var m = federal.getMinimumTax();
        Money disallowedSum = taxable.nonCapitalLossDeduction()
                .plus(claimed.deductions().unionDues())
                .plus(claimed.deductions().childCare())
                .plus(claimed.deductions().disabilitySupports())
                .plus(claimed.deductions().movingExpenses())
                .plus(claimed.deductions().enhancedCppContributions())
                .plus(claimed.deductions().selfEmployedCpp().deduction())
                .plus(taxable.northernResidentsDeduction())
                .plus(claimed.deductions().carryingCharges())
                .plus(nonDeductibleEmploymentExpenses(claimed));
        Money line80 = disallowed(disallowedSum, m);
        Money base = net.incomeBeforeFloor()
                .minus(net.taxableGains())
                .minus(net.eligibleGrossUp())
                .minus(net.nonEligibleGrossUp())
                .minus(taxable.supplementsDeduction())
                .minus(taxable.treatyExemptDeduction())
                .minus(taxable.lossDeduction())
                .minus(taxable.nonCapitalLossDeduction())
                .minus(taxable.northernResidentsDeduction())
                .plus(line80);
        Money adjustedTaxable;
        if (claimed.credits().giftedSecuritiesCapitalGains().isZero()) {
            adjustedTaxable =
                    base.plus(claimed.lines().totalCapitalGains().atLeastZero()).atLeastZero();
        } else {
            WorkingMoney amtTaxableGains = claimed.lines()
                    .totalCapitalGains()
                    .toWorking()
                    .plus(giftedSecuritiesCapitalGainsInclusion(claimed, m))
                    .atLeastZero();
            adjustedTaxable =
                    base.toWorking().plus(amtTaxableGains).atLeastZero().toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        Money netAdjustedTaxable = exempt
                ? Money.ZERO
                : adjustedTaxable.minus(federal.minimumTaxExemption()).atLeastZero();
        Money grossMinimumAmount = netAdjustedTaxable.isZero()
                ? Money.ZERO
                : netAdjustedTaxable.times(m.getTaxRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        // The top-up credit isn't among those allowed against minimum tax (s. 127.531).
        Money creditsAllowed = exempt
                ? Money.ZERO
                : credits.creditsAtRate()
                        .times(m.getCreditsAllowedShare())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money donationCreditAllowed = exempt
                ? Money.ZERO
                : credits.donationCredit()
                        .times(m.getDonationCreditAllowedShare())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return T691Lines.builder()
                .disallowedDeductions(disallowedSum)
                .disallowedDeductionsAdded(line80)
                .adjustedTaxableIncome(adjustedTaxable)
                .netAdjustedTaxableIncome(netAdjustedTaxable)
                .grossMinimumAmount(grossMinimumAmount)
                .minimumTaxCreditsAllowed(creditsAllowed)
                .minimumTaxDonationCreditAllowed(donationCreditAllowed)
                .minimumAmount(
                        exempt
                                ? Money.ZERO
                                : grossMinimumAmount
                                        .minus(creditsAllowed)
                                        .minus(donationCreditAllowed)
                                        .atLeastZero())
                .specialForeignTaxCredit(Money.ZERO)
                .additionalTaxes(Money.ZERO)
                .build();
    }

    /** T691 Part 4, its two parts each written to the cent. */
    static Money specialForeignTaxCredit(TaxTables.Federal federal, T1NetIncome net, Money foreignTaxCredit) {
        var m = federal.getMinimumTax();
        return foreignTaxCredit.max(net.specialCreditForeignIncome()
                .times(m.getTaxRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .min(foreignNonBusinessTaxAllowed(net, m)));
    }

    @FormLine(
            form = Form.T691,
            line = "Part 1 line 26",
            name = "Capital gains on gifts of publicly listed securities × 30%",
            precision = Precision.CENTS)
    static WorkingMoney giftedSecuritiesCapitalGainsInclusion(TaxpayerIncome claimed, TaxTables.MinimumTax m) {
        return claimed.credits().giftedSecuritiesCapitalGains().toWorking().times(m.getGiftedSecuritiesInclusionRate());
    }

    @FormLine(
            form = Form.T691,
            line = "Part 1 line 77",
            name = "Non-deductible office and employment expenses",
            precision = Precision.CENTS)
    static Money nonDeductibleEmploymentExpenses(TaxpayerIncome claimed) {
        return claimed.deductions()
                .employmentExpenses()
                .minus(claimed.deductions().commissionEmployeeExpenses());
    }

    @FormLine(
            form = Form.T691,
            line = "Part 4 line 7",
            name = "Non-business income tax paid to a foreign country × 66.6666%",
            precision = Precision.CENTS)
    static Money foreignNonBusinessTaxAllowed(T1NetIncome net, TaxTables.MinimumTax m) {
        return net.specialCreditForeignTaxes()
                .times(m.getForeignTaxAllowedShare())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** The part of a deduction s. 127.52(1) disallows, as T691 Part 1 writes it: to the cent. */
    private static Money disallowed(Money deduction, TaxTables.MinimumTax m) {
        return deduction.isZero()
                ? Money.ZERO
                : deduction.times(m.getDeductionsDisallowedShare()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    @FormLine(form = Form.T691, line = "Part 5 line 3", name = "Net minimum tax payable", precision = Precision.CENTS)
    static Money netMinimumTaxPayable(T691Lines minimum, Money specialForeignTaxCredit) {
        return minimum.minimumAmount().minus(specialForeignTaxCredit).atLeastZero();
    }

    /**
     * Part 5.
     *
     * @param federalTax            after the foreign tax credit, without the tax on split income
     * @param splitIncomeTax        the federal tax on split income the disability credit leaves
     * @param workersBenefitAddBack s. 117(2.1)'s ACWB add-back (line 41500), included in Part I tax for s. 127.5
     */
    @FormLine(
            form = Form.T691,
            line = "Part 5 line 7",
            name = "Net minimum tax payable minus regular net federal tax",
            precision = Precision.CENTS)
    static Money minimumTax(
            T691Lines minimum,
            Money specialForeignTaxCredit,
            Money federalTax,
            Money splitIncomeTax,
            Money workersBenefitAddBack) {
        return netMinimumTaxPayable(minimum, specialForeignTaxCredit)
                .minus(federalTax)
                .minus(splitIncomeTax)
                .minus(workersBenefitAddBack)
                .atLeastZero();
    }

    /**
     * Part 7 line 14, s. 120.2(3): (a) the minimum amount past the total of (b) the tax but for s. 120 were there no
     * deduction under s. 126 (Division E.1 out of it, s. 117(1)) and (c) the special foreign tax credit's excess over
     * the s. 126 credit deductible, whatever is claimed, at the share (iii) the foreign taxes are of (iv) them without
     * "2/3 of" (the foreign tax all non-business-income tax). The words ask nothing of s. 127.5: the amount carries
     * where no minimum tax is payable (docs/model/personal-tax.md, Readings). Nil with no minimum amount; Schedule 1
     * takes none in the year of death (s. 127.55(c)).
     *
     * @param taxWithoutForeignTaxCredit (b): the basic federal tax with the tax on split income
     * @param foreignTaxDeductible       (c)(ii): the s. 126 credit deductible
     */
    static Money additionalTaxes(
            TaxTables.Federal federal,
            T691Lines minimum,
            Money specialForeignTaxCredit,
            Money foreignTaxDeductible,
            Money taxWithoutForeignTaxCredit) {
        if (!minimum.minimumAmount().isPositive()) {
            return Money.ZERO;
        }
        Money foreignShare = specialForeignTaxCredit
                .minus(foreignTaxDeductible)
                .atLeastZero()
                .times(federal.getMinimumTax().getForeignTaxAllowedShare())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return minimum.minimumAmount()
                .minus(taxWithoutForeignTaxCredit)
                .minus(foreignShare)
                .atLeastZero();
    }
}
