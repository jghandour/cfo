package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.RecipientId;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A T3 slip as the estate fills it in for a beneficiary; the beneficiary's return takes its dividends as a
 * {@link T3Slip}.
 *
 * @param recipientId the allocation's, as the caller identifies the recipient
 * @param deemedIncomeOfThePerson what s. 75(2) makes a contributor's, reported as theirs (T4013), a loss on a slip of
 *     its own, its type in the footnote area below box 26
 * @param dividendsNotDesignated of box 26, what was paid out of the dividends but not designated (s. 104(19)):
 *     DividendsDesignated
 * @param incomePayable the allocation's part that is of the trust's income, by kind, before line 28 (s. 104(13.1) C,
 *     (13.2)(i)) and s. 104(21)(d): what of each kind's payouts the beneficiary's income is, the rest capital; none on
 *     s. 75(2)'s, which is the contributor's whole
 */
@Builder(toBuilder = true)
public record EstateT3Slip(
        @Nullable String name,
        @Nullable RecipientId recipientId,
        boolean deemedIncomeOfThePerson,

        @FormLine(form = Form.T3_SLIP, line = "21", name = "Capital gains", precision = Precision.CENTS)
        Money capitalGains,

        @FormLine(
                form = Form.T3_SLIP,
                line = "49",
                name = "Actual amount of eligible dividends",
                precision = Precision.CENTS)
        Money eligibleDividends,

        @FormLine(
                form = Form.T3_SLIP,
                line = "50",
                name = "Taxable amount of eligible dividends",
                precision = Precision.CENTS)
        Money taxableEligibleDividends,

        @FormLine(
                form = Form.T3_SLIP,
                line = "51",
                name = "Dividend tax credit for eligible dividends",
                precision = Precision.CENTS)
        Money eligibleDividendTaxCredit,

        @FormLine(
                form = Form.T3_SLIP,
                line = "23",
                name = "Actual amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        Money nonEligibleDividends,

        @FormLine(
                form = Form.T3_SLIP,
                line = "32",
                name = "Taxable amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        Money taxableNonEligibleDividends,

        @FormLine(
                form = Form.T3_SLIP,
                line = "39",
                name = "Dividend tax credit for dividends other than eligible dividends",
                precision = Precision.CENTS)
        Money nonEligibleDividendTaxCredit,

        @FormLine(form = Form.T3_SLIP, line = "26", name = "Other income", precision = Precision.CENTS)
        Money otherIncome,

        @Statute(act = Act.INCOME_TAX_ACT, section = "104(13)(a)", name = "Income of beneficiary")
        Money dividendsNotDesignated,

        @FormLine(form = Form.T3_SLIP, line = "25", name = "Foreign non-business income", precision = Precision.CENTS)
        Money foreignIncome,

        @FormLine(
                form = Form.T3_SLIP,
                line = "34",
                name = "Foreign non-business income tax paid",
                precision = Precision.CENTS)
        Money foreignTaxPaid,

        @Statute(act = Act.INCOME_TAX_ACT, section = "104(13)(a)", name = "Income of beneficiary") @Nullable
        IncomePayable incomePayable)
        implements Deflatable<EstateT3Slip> {

    public EstateT3Slip {
        requireNonNull(capitalGains);
        requireNonNull(eligibleDividends);
        requireNonNull(taxableEligibleDividends);
        requireNonNull(eligibleDividendTaxCredit);
        requireNonNull(nonEligibleDividends);
        requireNonNull(taxableNonEligibleDividends);
        requireNonNull(nonEligibleDividendTaxCredit);
        requireNonNull(otherIncome);
        requireNonNull(dividendsNotDesignated);
        requireNonNull(foreignIncome);
        requireNonNull(foreignTaxPaid);
    }

    @Override
    public EstateT3Slip deflate(Factor inflationFactor) {
        return toBuilder()
                .capitalGains(capitalGains.deflate(inflationFactor))
                .eligibleDividends(eligibleDividends.deflate(inflationFactor))
                .taxableEligibleDividends(taxableEligibleDividends.deflate(inflationFactor))
                .eligibleDividendTaxCredit(eligibleDividendTaxCredit.deflate(inflationFactor))
                .nonEligibleDividends(nonEligibleDividends.deflate(inflationFactor))
                .taxableNonEligibleDividends(taxableNonEligibleDividends.deflate(inflationFactor))
                .nonEligibleDividendTaxCredit(nonEligibleDividendTaxCredit.deflate(inflationFactor))
                .otherIncome(otherIncome.deflate(inflationFactor))
                .dividendsNotDesignated(dividendsNotDesignated.deflate(inflationFactor))
                .foreignIncome(foreignIncome.deflate(inflationFactor))
                .foreignTaxPaid(foreignTaxPaid.deflate(inflationFactor))
                .incomePayable(incomePayable == null ? null : incomePayable.deflate(inflationFactor))
                .build();
    }

    /**
     * Of each kind the allocation paid, the part that is of the trust's income (s. 104(6)(b) A, s. 104(13)(a)), at the
     * cent as line 27 and the slip take it.
     *
     * @param capitalGains the whole gains, not the taxable part
     */
    @Builder(toBuilder = true)
    public record IncomePayable(
            Money capitalGains,
            Money eligibleDividends,
            Money nonEligibleDividends,
            Money foreignIncome,
            Money otherIncome)
            implements Deflatable<IncomePayable> {

        public IncomePayable {
            requireNonNull(capitalGains);
            requireNonNull(eligibleDividends);
            requireNonNull(nonEligibleDividends);
            requireNonNull(foreignIncome);
            requireNonNull(otherIncome);
        }

        static IncomePayable of(EstateAllocation allocation) {
            return IncomePayable.builder()
                    .capitalGains(allocation.capitalGains())
                    .eligibleDividends(allocation.eligibleDividends())
                    .nonEligibleDividends(allocation.nonEligibleDividends())
                    .foreignIncome(allocation.foreignIncome())
                    .otherIncome(allocation.otherIncome())
                    .build();
        }

        @Override
        public IncomePayable deflate(Factor inflationFactor) {
            return toBuilder()
                    .capitalGains(capitalGains.deflate(inflationFactor))
                    .eligibleDividends(eligibleDividends.deflate(inflationFactor))
                    .nonEligibleDividends(nonEligibleDividends.deflate(inflationFactor))
                    .foreignIncome(foreignIncome.deflate(inflationFactor))
                    .otherIncome(otherIncome.deflate(inflationFactor))
                    .build();
        }
    }
}
