package com.jagsits.financial.planning.investment;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.flow.TaxCharacter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * What an account earned in the plan's start year before the start, as the year's slips have it so far (a person's
 * or a corporation's alike): income of the start year's return (ITA s. 3, s. 12(1)(c), s. 82(1), s. 104(13), (21), s.
 * 131(1)), moving no money (the account's opening holds it). Entered, from the year's slips; absent, what the account's
 * opening holdings' yields pay for those days ({@link #earned}).
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class SlipsBeforeStart {

    public static final SlipsBeforeStart NONE = SlipsBeforeStart.builder().build();

    @NotNull
    @Valid
    @Builder.Default
    T5 t5 = T5.builder().build();

    @NotNull
    @Valid
    @Builder.Default
    T3 t3 = T3.builder().build();

    /** A T5's boxes, the year's so far. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class T5 {
        @FormLine(form = Form.T5, line = "13", name = "Interest from Canadian sources", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money interest = Money.ZERO;

        @FormLine(
                form = Form.T5,
                line = "24",
                name = "Actual amount of eligible dividends",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleDividends = Money.ZERO;

        @FormLine(
                form = Form.T5,
                line = "10",
                name = "Actual amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money nonEligibleDividends = Money.ZERO;

        /** Before the foreign tax paid on it. */
        @FormLine(form = Form.T5, line = "15", name = "Foreign income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money foreignIncome = Money.ZERO;

        @FormLine(form = Form.T5, line = "16", name = "Foreign tax paid", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money foreignTaxPaid = Money.ZERO;

        /** A mutual fund corporation's (s. 131(1)): a capital gain of the year. */
        @FormLine(form = Form.T5, line = "18", name = "Capital gains dividends", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money capitalGainsDividends = Money.ZERO;
    }

    /** A T3's boxes (a fund trust's distributions), the year's so far. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class T3 {
        /** Designated under s. 104(21): a capital gain of the year. */
        @FormLine(form = Form.T3_SLIP, line = "21", name = "Capital gains", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money capitalGains = Money.ZERO;

        @FormLine(
                form = Form.T3_SLIP,
                line = "49",
                name = "Actual amount of eligible dividends",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleDividends = Money.ZERO;

        @FormLine(
                form = Form.T3_SLIP,
                line = "23",
                name = "Actual amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money nonEligibleDividends = Money.ZERO;

        @FormLine(form = Form.T3_SLIP, line = "26", name = "Other income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money otherIncome = Money.ZERO;

        /** Before the foreign tax paid on it. */
        @FormLine(form = Form.T3_SLIP, line = "25", name = "Foreign non-business income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money foreignNonBusinessIncome = Money.ZERO;

        @FormLine(
                form = Form.T3_SLIP,
                line = "34",
                name = "Foreign non-business income tax paid",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money foreignNonBusinessIncomeTaxPaid = Money.ZERO;
    }

    /**
     * What holdings distributed, as the slips would have it: the interest in a T5's box 13, the foreign income and its
     * tax in boxes 15 and 16, the dividends by type in boxes 24 and 10, the capital gains as a fund trust's T3 box 21
     * (s. 104(21)), each taxed as the run taxes its distributions ({@link Distributions#earnings}). Return of capital
     * isn't income: the opening cost base holds it.
     */
    public static SlipsBeforeStart earned(Distributions distributions) {
        return SlipsBeforeStart.builder()
                .t5(T5.builder()
                        .interest(distributions.interest())
                        .foreignIncome(distributions.foreignIncome())
                        .foreignTaxPaid(distributions.foreignTax())
                        .eligibleDividends(distributions.eligibleDividends())
                        .nonEligibleDividends(distributions.nonEligibleDividends())
                        .build())
                .t3(T3.builder().capitalGains(distributions.capitalGains()).build())
                .build();
    }

    /** Whether the slips hold anything. */
    public boolean any() {
        return !equals(NONE);
    }

    /** The capital gains among them: a T5's capital gains dividends and a T3's capital gains. */
    public Money capitalGains() {
        return t5.capitalGainsDividends.plus(t3.capitalGains);
    }

    /**
     * Booked to the account's earnings as the plan books its holdings' distributions (Distributions.earnings): T5 box
     * 13 as interest (line 12100), T3 box 26 as trust income (line 13000), the foreign income with the foreign tax
     * paid on it, the dividends by type, T5 box 18 as slip capital gains (line 17400), and T3 box 21 as trust capital
     * gains (line 17600). On the year's return alone: none of it in the account's income or what it received
     * ({@link AccountEarnings#earnBeforeStart}).
     */
    public void bookTo(AccountId account, AccountEarnings earnings) {
        earnings.earnBeforeStart(account, TaxCharacter.INTEREST, t5.interest, Money.ZERO);
        earnings.earnBeforeStart(account, TaxCharacter.TRUST_INCOME, t3.otherIncome, Money.ZERO);
        earnings.earnBeforeStart(
                account,
                TaxCharacter.FOREIGN_INCOME,
                t5.foreignIncome.plus(t3.foreignNonBusinessIncome),
                t5.foreignTaxPaid.plus(t3.foreignNonBusinessIncomeTaxPaid));
        earnings.earnBeforeStart(
                account, TaxCharacter.ELIGIBLE_DIVIDEND, t5.eligibleDividends.plus(t3.eligibleDividends), Money.ZERO);
        earnings.earnBeforeStart(
                account,
                TaxCharacter.NON_ELIGIBLE_DIVIDEND,
                t5.nonEligibleDividends.plus(t3.nonEligibleDividends),
                Money.ZERO);
        earnings.earnBeforeStart(account, TaxCharacter.SLIP_CAPITAL_GAIN, t5.capitalGainsDividends, Money.ZERO);
        earnings.earnBeforeStart(account, TaxCharacter.TRUST_CAPITAL_GAIN, t3.capitalGains, Money.ZERO);
    }
}
