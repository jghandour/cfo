package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The walk every jurisdiction's income tax takes (federal Schedule 1, each province's Form 428), on its own tables.
 * What differs by jurisdiction is its {@link CreditRules} and {@link TaxRules}. Each figure a line shows written to
 * the cent, as the forms have it, the next line reading it (docs/model/personal-tax.md, Rounding).
 */
final class JurisdictionTax {

    private JurisdictionTax() {}

    /**
     * @param taxableIncome         not below 0
     * @param adjustedIncome        net income as if nothing were deductible under ITA s. 20(1)(ww), the age amount's
     *     income test
     * @param transferFromSpouse    the spouse's unused amounts on this jurisdiction's own (Schedule 2, and the
     *     province's)
     * @param lineCaps              this jurisdiction's per-line caps under ITA s. 118.93 and its provincial counterpart
     * @param dividendTaxCredit     not on split income
     * @param splitIncomeTax        its tax on split income less its dividend tax credit on it, where that is part of
     *     this tax (a province's); federal tax on split income is apart (s. 120.4(3))
     * @param splitOtherwisePayable what split income adds to the tax otherwise payable the foreign tax credit is
     *                              measured on beyond splitIncomeTax: the dividend tax credit on it, or, where the tax
     *                              on it is apart, that tax before the credit
     * @param foreignShare          this jurisdiction's s. 126(1)(b) share, or its province's Act's (the
     *                              province's own E ÷ F): the ratio itself (more than 1 where deductions take the
     *                              income below the foreign income)
     */
    @Builder(toBuilder = true)
    record Basis(
            TaxpayerIncome income,
            Money taxableIncome,
            Money netIncome,
            Money adjustedIncome,
            Money transferFromSpouse,
            TaxpayerIncome.MedicalAmounts medical,
            TaxpayerIncome.LineCaps lineCaps,
            Money dividendTaxCredit,
            Money splitIncomeTax,
            Money splitOtherwisePayable,
            Money foreignTaxLeft,
            Ratio foreignShare,
            @Nullable Money tuitionRoom) {

        Basis {
            requireNonNull(income);
            requireNonNull(taxableIncome);
            requireNonNull(netIncome);
            requireNonNull(adjustedIncome);
            requireNonNull(transferFromSpouse);
            medical = medical == null ? TaxpayerIncome.MedicalAmounts.NONE : medical;
            lineCaps = lineCaps == null ? TaxpayerIncome.LineCaps.NONE : lineCaps;
            requireNonNull(dividendTaxCredit);
            requireNonNull(splitIncomeTax);
            requireNonNull(splitOtherwisePayable);
            requireNonNull(foreignTaxLeft);
            requireNonNull(foreignShare);
        }
    }

    interface CreditRules {

        Money donations(Money taxOnTaxableIncome, Money creditsAtRate, CreditAmounts credits);

        default Money creditsAdded(Money creditsAtRate, Money donationCredit) {
            return Money.ZERO;
        }
    }

    interface TaxRules {

        Money carryover(Money room);

        /** What the carryover may take off, from the tax less the dividend tax credit: that, where nothing else does. */
        default Money carryoverRoom(Money room) {
            return room;
        }

        /**
         * The carryover with the dividend tax credits read out, for the foreign tax credit's tax otherwise payable:
         * {@code basic} the tax after the non-refundable credits, before any dividend tax credit. As {@link
         * #carryover} where its room takes no dividend tax credit off.
         */
        default Money carryoverBeforeDividendTaxCredit(Money basic) {
            return carryover(carryoverRoom(basic));
        }

        default Money surtax(Money basic) {
            return Money.ZERO;
        }

        default Money additionalTax(Money basic, Money surtax) {
            return Money.ZERO;
        }

        /**
         * What the tax with the tax on split income is kept at least (A − C − D, the
         * split income's tax less its dividend tax credit and the disability credits), the reduction and the foreign
         * tax credit included ("despite any other provision of this Part"); none where split income has no tax of its
         * own in this jurisdiction's walk.
         */
        @FormLine(
                form = Form.T1206,
                line = "50",
                name = "Provincial or territorial tax on split income floor",
                precision = Precision.CENTS)
        default Money splitIncomeFloor(CreditAmounts credits) {
            return Money.ZERO;
        }

        /** Before the foreign tax credit. */
        default Money reduction(Money tax, CreditAmounts credits) {
            return Money.ZERO;
        }

        /** After the foreign tax credit. */
        default Money creditAfterForeignTaxCredit(Money tax, CreditAmounts credits) {
            return Money.ZERO;
        }
    }

    /**
     * @param donationLines the credit on the gifts in its tiers: the federal return's Schedule 9 lines; a province's
     *     are held in the same record, under Schedule 9's lines, though its Form 428 prints only their total, and
     *     aren't written anywhere
     */
    @Builder(toBuilder = true)
    record Credits(
            Money taxOnTaxableIncome,
            CreditAmounts credits,
            Money creditsAtRate,
            Money creditsAdded,
            Money donations,
            Schedule9Lines donationLines) {

        Credits {
            requireNonNull(taxOnTaxableIncome);
            requireNonNull(credits);
            requireNonNull(creditsAtRate);
            requireNonNull(creditsAdded);
            requireNonNull(donations);
            requireNonNull(donationLines);
        }

        Money donationCredit() {
            return donationLines.credit();
        }

        /** Negative where the credits are more. */
        Money regular() {
            return taxOnTaxableIncome.minus(creditsAtRate.plus(creditsAdded)).minus(donationCredit());
        }
    }

    /**
     * @param basicTax after the dividend tax credit, the additional tax, the tax on split income and the reductions,
     * before the foreign tax credit
     */
    @Builder(toBuilder = true)
    record Tax(
            Money carryoverRoom,
            Money carryover,
            Money surtax,
            Money additionalTax,
            Money reduction,
            Money basicTax,
            Money foreignTaxLimit,
            Money foreignTaxAllowed,
            Money foreignTaxCredit,
            Money creditAfterForeignTaxCredit,
            Money tax) {

        Tax {
            requireNonNull(carryoverRoom);
            requireNonNull(carryover);
            requireNonNull(surtax);
            requireNonNull(additionalTax);
            requireNonNull(reduction);
            requireNonNull(basicTax);
            requireNonNull(foreignTaxLimit);
            requireNonNull(foreignTaxAllowed);
            requireNonNull(foreignTaxCredit);
            requireNonNull(creditAfterForeignTaxCredit);
            requireNonNull(tax);
        }
    }

    static Credits credits(TuitionAndTransfers tuitionRules, Basis basis, CreditRules rules) {
        var tables = tuitionRules.tables();
        var income = basis.income();
        Money t = basis.taxableIncome();
        Money taxOnTaxableIncome = tables.chartTax(t);
        var credits = Schedule1.creditAmounts(tables, basis);
        var tuitionMeta = income.tuition();
        if (tuitionMeta.fees().isPositive()
                || tuitionMeta.carriedForward().isPositive()
                || tuitionMeta.provincialCarriedForward().isPositive()) {
            Money splitTax = basis.splitIncomeTax().plus(basis.splitOtherwisePayable());
            Money room =
                    basis.tuitionRoom() != null ? basis.tuitionRoom() : tuitionRules.tuitionRoom(t, splitTax, credits);
            Money tuition = tuitionRules.tuition(income, room);
            if (basis.lineCaps().tuition() != null) {
                tuition = tuition.min(basis.lineCaps().tuition());
            }
            credits = credits.toBuilder().tuition(tuition).build();
        }
        // Line 33800, the province's like line, written to the cent; the next lines read it.
        Money creditsAtRate =
                credits.total().times(tables.getCreditRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money donations = rules.donations(taxOnTaxableIncome, creditsAtRate, credits);
        var donationLines = Schedule9.lines(
                tables,
                donations,
                Schedule9.amountTaxable(income, t),
                Schedule9.giftsIncome(income, basis.netIncome()),
                income.status().diesThisYearOrNext());
        return Credits.builder()
                .taxOnTaxableIncome(taxOnTaxableIncome)
                .credits(credits)
                .creditsAtRate(creditsAtRate)
                .creditsAdded(rules.creditsAdded(creditsAtRate, donationLines.credit()))
                .donations(donations)
                .donationLines(donationLines)
                .build();
    }

    static Tax tax(Credits credits, Basis basis, TaxRules rules) {
        Money dividendTaxCredit = basis.dividendTaxCredit();
        Money beforeCarryover = credits.regular().atLeastZero();
        // The carryover comes off before the surtax, up to the tax less the dividend tax credit.
        Money room =
                rules.carryoverRoom(beforeCarryover.minus(dividendTaxCredit).atLeastZero());
        Money carryover = rules.carryover(room).min(room).atLeastZero();
        Money basic = beforeCarryover.minus(carryover);
        Money surtax = rules.surtax(basic);
        Money additional = rules.additionalTax(basic, surtax);
        // The credits come off the tax with the tax on split income in it, the dividend tax credit too, down to the
        // floor split income keeps.
        Money floor = rules.splitIncomeFloor(credits.credits());
        Money beforeReduction = basic.plus(surtax)
                .minus(dividendTaxCredit)
                .plus(basis.splitIncomeTax())
                .atLeastZero()
                .plus(additional)
                .max(floor);
        Money reduction = rules.reduction(beforeReduction, credits.credits());
        Money basicTax = beforeReduction.minus(reduction);
        Money foreignTaxLimit;
        Money foreignTaxAllowed;
        Money foreignTaxCredit;
        if (!basis.foreignShare().isPositive()) {
            foreignTaxLimit = Money.ZERO;
            foreignTaxAllowed = Money.ZERO;
            foreignTaxCredit = Money.ZERO;
        } else {
            // The foreign tax credit's tax otherwise payable is the tax worked again without the dividend tax credits
            // and the additional tax (ITA s. 126(7), and each province's Act): the carryover's room, the surtax and the
            // reduction all on the tax before them.
            Money otherwiseCarryover = rules.carryoverBeforeDividendTaxCredit(beforeCarryover)
                    .min(beforeCarryover)
                    .atLeastZero();
            Money otherwiseBasic = beforeCarryover.minus(otherwiseCarryover);
            Money otherwiseBeforeReduction = otherwiseBasic
                    .plus(rules.surtax(otherwiseBasic))
                    .plus(basis.splitIncomeTax())
                    .plus(basis.splitOtherwisePayable());
            Money otherwisePayable = otherwiseBeforeReduction
                    .minus(rules.reduction(otherwiseBeforeReduction, credits.credits()))
                    .atLeastZero();
            foreignTaxLimit = otherwisePayable.times(basis.foreignShare());
            foreignTaxAllowed = basis.foreignTaxLeft().min(foreignTaxLimit);
            // The floor's C takes in only foreign tax credits in respect of split income (the floor's C(b)), which the
            // engine's split income, a private corporation's dividends, never has: the credit doesn't take the tax
            // below
            // it.
            foreignTaxCredit =
                    foreignTaxAllowed.min(basicTax.minus(floor).atLeastZero()).atLeastZero();
        }
        Money afterForeignTaxCredit = basicTax.minus(foreignTaxCredit);
        Money creditAfter = rules.creditAfterForeignTaxCredit(afterForeignTaxCredit, credits.credits());
        return Tax.builder()
                .carryoverRoom(room)
                .carryover(carryover)
                .surtax(surtax)
                .additionalTax(additional)
                .reduction(reduction)
                .basicTax(basicTax)
                .foreignTaxLimit(foreignTaxLimit)
                .foreignTaxAllowed(foreignTaxAllowed)
                .foreignTaxCredit(foreignTaxCredit)
                .creditAfterForeignTaxCredit(creditAfter)
                .tax(afterForeignTaxCredit.minus(creditAfter))
                .build();
    }
}
