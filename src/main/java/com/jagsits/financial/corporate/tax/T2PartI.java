package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.time.Year;
import java.util.List;
import lombok.Builder;

/**
 * Federal Part I tax (T2 pages 4, 5 and 8): the basic tax on taxable income (s. 123), a personal services business's
 * added tax (s. 123.5), less the abatement (s. 124), the small business deduction (s. 125, Schedule 7's income within
 * its business limit) and the general rate reduction (s. 123.4), plus a CCPC's additional refundable tax (s. 123.3),
 * less the foreign tax credit (s. 126). Each line written in whole dollars, half up, the next reading the written
 * figure (lines 400 to 638); line 700 their sum.
 *
 * @param foreignIncome         its foreign non-business income, less what s. 20(12) deducted
 * @param foreignTaxPaid        the foreign tax on it, less what s. 20(12) deducted: what the credits are on
 * @param foreignTaxCreditDeductible the most s. 126(1) allows (Schedule 21's column 1I), line 632 its part claimed
 *                              (the claim, given wherever foreign tax is paid)
 * @param smallBusinessTaxable  what taxable income allows of small business income (s. 125(1)(b))
 * @param fullRateTaxableIncome taxable income less the personal services business income, the small business income
 *                              and the aggregate investment income (s. 123.4(1))
 */
@Builder(toBuilder = true)
record T2PartI(
        Money foreignIncome,
        Money foreignTaxPaid,
        Money foreignTaxCreditDeductible,
        Money smallBusinessTaxable,
        Money fullRateTaxableIncome,
        SmallBusinessDeduction smallBusinessDeduction,
        FederalPartI federal) {

    T2PartI {
        requireNonNull(foreignIncome);
        requireNonNull(foreignTaxPaid);
        requireNonNull(foreignTaxCreditDeductible);
        requireNonNull(smallBusinessTaxable);
        requireNonNull(fullRateTaxableIncome);
        requireNonNull(smallBusinessDeduction);
        requireNonNull(federal);
    }

    /** T2 page 4: the small business deduction's amounts A to K, line 430 itself in {@link FederalPartI}. */
    @Builder(toBuilder = true)
    public record SmallBusinessDeduction(
            @FormLine(
                    form = Form.T2,
                    line = "400",
                    name = "Income eligible for the small business deduction",
                    precision = Precision.DOLLARS)
            Money incomeEligible,

            @FormLine(
                    form = Form.T2,
                    line = "405",
                    name = "Taxable income from line 360 on page 3, minus 100/28 of the amount on line 632",
                    precision = Precision.DOLLARS)
            Money taxableIncomeLimit,

            BusinessLimits.Lines businessLimit)
            implements Deflatable<SmallBusinessDeduction> {

        public SmallBusinessDeduction {
            requireNonNull(incomeEligible);
            requireNonNull(taxableIncomeLimit);
            requireNonNull(businessLimit);
        }

        @Override
        public SmallBusinessDeduction deflate(Factor f) {
            return SmallBusinessDeduction.builder()
                    .incomeEligible(incomeEligible.deflate(f))
                    .taxableIncomeLimit(taxableIncomeLimit.deflate(f))
                    .businessLimit(businessLimit.deflate(f))
                    .build();
        }
    }

    /** The foreign tax less the most the federal credit allows, for the province's: whatever line 632 claims. */
    Money foreignTaxLeft() {
        return foreignTaxPaid.minus(foreignTaxCreditDeductible);
    }

    /** A line 632 claimed past what s. 126(1)(b) allows is taken to that. */
    List<Warning> warnings(Year year, CorporateTaxYear c) {
        return c
                .getClaims()
                .findForeignTaxCredit()
                .filter(claimed -> claimed.isGreaterThan(foreignTaxCreditDeductible))
                .map(claimed -> c.warning(
                        year,
                        "FOREIGN_TAX_CREDIT_PAST_THE_LIMIT",
                        claimed.minus(foreignTaxCreditDeductible),
                        "%s claims more foreign tax credit (T2 line 632) than s. 126(1)(b) allows: the credit is"
                                + " taken as the most it allows."))
                .stream()
                .toList();
    }

    /**
     * @param limits             its business limit (line 428) and the lines that give it
     * @param foreignTaxDeducted the foreign tax deducted from its income from property (s. 20(12)), no longer credited
     */
    @Builder(toBuilder = true)
    record Inputs(
            CorporateTaxYear corporation,
            CorporateTaxTables.PartI rates,
            T2Schedule1 net,
            T2Schedule7 income,
            T2TaxableIncome taxable,
            BusinessLimits.Assigned limits,
            Money foreignTaxDeducted) {
        Inputs {
            requireNonNull(corporation);
            requireNonNull(rates);
            requireNonNull(net);
            requireNonNull(income);
            requireNonNull(taxable);
            requireNonNull(limits);
            requireNonNull(foreignTaxDeducted);
        }
    }

    static T2PartI of(Inputs inputs) {
        var c = inputs.corporation();
        var rates = inputs.rates();
        var net = inputs.net();
        var income = inputs.income();
        var taxable = inputs.taxable();
        var limits = inputs.limits();
        Money foreignTaxDeducted = inputs.foreignTaxDeducted();
        var investment = c.getInvestmentIncome();
        Money taxableIncome = taxable.taxableIncome();
        Money foreignIncome = investment.getForeignNonBusinessIncome().minus(foreignTaxDeducted);
        Money foreignTaxPaid = investment.getForeignNonBusinessTaxPaid().minus(foreignTaxDeducted);
        Money personalServicesIncome = c.carriesOnPersonalServicesBusiness()
                ? net.businessIncome().atLeastZero().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP)
                : Money.ZERO;
        Money personalServicesTaxable = personalServicesIncome.min(taxableIncome);
        Money personalServicesTax = personalServicesTaxable
                .times(rates.getPersonalServicesRate())
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money netIncome = taxable.incomeAfterNetCapitalLosses();
        Money basicTax = taxableIncome.times(rates.getRate()).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money abatement =
                taxableIncome.times(rates.getAbatementRate()).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        // Given wherever foreign tax is paid (the electing calculator's FOREIGN_TAX_CREDITS); with none, nil.
        Money claim = c.getClaims().findForeignTaxCredit().orElse(Money.ZERO);
        // s. 125(1)(b)(i): what s. 126(1) would allow of the claim with ss. 123.3 and 123.4 left out (no line 604).
        Money creditBeforeSurtaxes = claim.min(foreignTaxCredit(
                foreignTaxPaid,
                foreignIncome,
                netIncome,
                basicTax.plus(personalServicesTax).minus(abatement)));
        Money smallBusinessTaxable = taxableIncome
                .toWorking()
                .minus(creditBeforeSurtaxes.dividedBy(
                        rates.getRate().minus(rates.getAbatementRate()).value()))
                .atLeastZero()
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money smallBusinessIncome =
                income.lines().incomeEligible().min(limits.federal()).min(smallBusinessTaxable);
        Money investmentTaxed = income.aggregateInvestmentIncome().min(taxableIncome.minus(smallBusinessIncome));
        Money fullRate = taxableIncome
                .minus(smallBusinessIncome)
                .minus(investmentTaxed)
                .minus(personalServicesIncome)
                .atLeastZero();
        Money smallBusinessDeduction = smallBusinessIncome
                .times(rates.getSmallBusinessDeductionRate())
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money generalReduction =
                fullRate.times(rates.getGeneralReductionRate()).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money additionalRefundable = investmentTaxed
                .times(rates.getAdditionalRefundableTaxRate())
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money deductible = foreignTaxCredit(
                foreignTaxPaid,
                foreignIncome,
                netIncome,
                basicTax.plus(personalServicesTax).minus(abatement).plus(additionalRefundable));
        return T2PartI.builder()
                .foreignIncome(foreignIncome)
                .foreignTaxPaid(foreignTaxPaid)
                .foreignTaxCreditDeductible(deductible)
                .smallBusinessTaxable(smallBusinessTaxable)
                .fullRateTaxableIncome(fullRate)
                .smallBusinessDeduction(SmallBusinessDeduction.builder()
                        .incomeEligible(income.lines().incomeEligible())
                        .taxableIncomeLimit(smallBusinessTaxable)
                        .businessLimit(limits.lines())
                        .build())
                .federal(FederalPartI.builder()
                        .smallBusinessIncome(smallBusinessIncome)
                        .basicTax(basicTax)
                        .personalServicesBusinessIncome(personalServicesIncome)
                        .personalServicesTaxableIncome(personalServicesTaxable)
                        .personalServicesTax(personalServicesTax)
                        .abatement(abatement)
                        .smallBusinessDeduction(smallBusinessDeduction)
                        .generalTaxReduction(generalReduction)
                        .refundableInvestmentTax(additionalRefundable)
                        .nonBusinessForeignTaxCredit(claim.min(deductible))
                        .build())
                .build();
    }

    /**
     * Schedule 21's column 1I, the most s. 126(1) allows: the tax paid (1E), no more than (b)'s proportion of the tax
     * otherwise payable (1H: × 1B ÷ 1F, (b)(i) over (ii), which can pass one where another source has a loss), and no
     * more than that tax ("cannot be more than column 1G"); nil where (ii) or the foreign income is. Written in dollars.
     *
     * @param income           s. 126(1)(b)(ii): net income less the net capital losses and s. 112 dividends deducted
     * @param otherwisePayable s. 126(7) "tax for the year otherwise payable" (a)'s A for a CCPC throughout the year:
     *                         before any deduction under ss. 125 to 127.41 and s. 123.4 (Schedule 21 Part 7: line 550
     *                         less 608, plus 560 and, for line 632, 604)
     */
    private static Money foreignTaxCredit(
            Money foreignTaxPaid, Money foreignIncome, Money income, Money otherwisePayable) {
        if (!income.isPositive() || !foreignIncome.isPositive()) {
            return Money.ZERO;
        }
        return foreignTaxPaid
                .toWorking()
                .min(otherwisePayable.proRata(foreignIncome, income))
                .min(otherwisePayable.atLeastZero().toWorking())
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
    }
}
