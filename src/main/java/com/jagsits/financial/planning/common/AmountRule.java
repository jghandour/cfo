package com.jagsits.financial.planning.common;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.RoundingMode;
import java.time.Year;
import java.util.function.Function;
import lombok.Builder;

public sealed interface AmountRule {

    sealed interface Scheduled extends AmountRule {

        /**
         * The {@code pay}th (from 1) of {@code payments}: the item's schedule's in that year (a part year's fewer).
         */
        Money payment(Year year, int pay, int payments);

        TablesUsed tables(Year year);
    }

    @Builder(toBuilder = true)
    record PerPayment(Function<Year, Money> payment) implements Scheduled {

        public PerPayment {
            requireNonNull(payment);
        }

        @Override
        public Money payment(Year year, int pay, int payments) {
            return payment.apply(year);
        }

        @Override
        public TablesUsed tables(Year year) {
            return TablesUsed.NONE;
        }
    }

    /**
     * Spread over the year's pays by the running total (docs/model/conventions.md, Splitting an amount at the cent): each
     * pay the figure's share through it at the cent, half up, less the pays before, so what they pay in all is the
     * figure at the cent, however many fall in the year, and none is negative.
     */
    @Builder(toBuilder = true)
    record Yearly(Function<Year, Money> yearly, Function<Year, TablesUsed> read) implements Scheduled {

        public Yearly {
            requireNonNull(yearly);
            requireNonNull(read);
        }

        @Override
        public Money payment(Year year, int pay, int payments) {
            if (pay < 1 || pay > payments) {
                throw new IllegalArgumentException("Pay %s of %s".formatted(pay, payments));
            }
            Money figure = figure(year);
            return through(figure, pay, payments).minus(through(figure, pay - 1, payments));
        }

        /** The year's figure to the cent: what the pays together pay. */
        private Money figure(Year year) {
            return yearly.apply(year);
        }

        /**
         * The figure's share through the {@code pays}th pay, at the cent, half up: {@code Money.sharedAtTheCent}'s running
         * total over equal weights, a pay at a time.
         */
        private static Money through(Money figure, int pays, int payments) {
            return pays == payments
                    ? figure
                    : figure.times(pays).dividedBy(payments).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        @Override
        public TablesUsed tables(Year year) {
            return read.apply(year);
        }
    }

    /**
     * A day's amount by its rule.
     *
     * @param gross the rule's figure is what the source pays out before withholding (a LIF's maximum), not what reaches
     *              the target
     */
    @Builder(toBuilder = true)
    record OnTheDay(DayRule rule, boolean gross) implements AmountRule {

        public OnTheDay {
            requireNonNull(rule);
        }

        public DayAmount payment(YearPayment payment) {
            return DayAmount.builder().rule(rule).payment(payment).gross(gross).build();
        }
    }

    /** A figure the year's payments share (room) is spread over them. */
    @FunctionalInterface
    interface DayRule {

        Money on(Holdings holdings, AccountId from, AccountId to, YearPayment payment);
    }

    /**
     * Which of the year's payments one is.
     *
     * @param left the year's payments left, itself included
     */
    @Builder(toBuilder = true)
    record YearPayment(int left, int count) {

        public YearPayment {
            if (left < 1 || count < left) {
                throw new IllegalArgumentException("Payment " + left + " left of " + count);
            }
        }
    }

    /**
     * A payment's amount on its day.
     *
     * @param gross what it asks is what the source pays out before withholding, not what reaches the target
     */
    // A rule, not data: a trace writes it empty.
    @JsonIgnoreProperties({"rule", "payment", "gross"})
    @Builder(toBuilder = true)
    record DayAmount(DayRule rule, YearPayment payment, boolean gross) {

        public DayAmount {
            requireNonNull(rule);
            requireNonNull(payment);
        }

        public Money on(Holdings holdings, AccountId from, AccountId to) {
            return rule.on(holdings, from, to, payment);
        }
    }

    interface Holdings {

        /**
         * What all of the account can give now, after any withholding: above its minimum balance, a LIF within its
         * yearly maximum, nothing from one that can't be drawn on yet.
         */
        Money available(AccountId account);

        /** The same before withholding. */
        Money drawable(AccountId account);

        /** Paid without withholding; none for other accounts. */
        Money minimum(AccountId account);

        /** Less what the day's earlier transfers took; none for an account that isn't a TFSA. */
        Money tfsaRoom(AccountId account);

        /** Less what the day's earlier transfers took; none for an account that isn't an FHSA. */
        Money fhsaRoom(AccountId account);

        /**
         * Contribution needed to maximize the year's basic CESG for an RESP ({@code catchUp}: include unused basic
         * CESG carry-forward room, CESA s. 5(2)–(3)); none for any other account.
         */
        Money cesgMaximum(AccountId account, boolean catchUp);

        /**
         * Un-transferred child benefits (CCB, CDB, provincial child benefit) received for the receiving account's child
         * owner; none for any other account.
         */
        default Money childBenefits(AccountId account) {
            return Money.ZERO;
        }

        /** Less what the day's earlier transfers took; none for an account that isn't an RRSP. */
        Money rrspRoom(AccountId account);

        /**
         * Last year's earned income up to the dollar limit, less last year's pension adjustment; none for an account
         * that isn't an RRSP.
         */
        Money rrspNewRoom(AccountId account);
    }
}
