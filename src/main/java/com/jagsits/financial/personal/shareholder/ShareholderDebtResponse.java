package com.jagsits.financial.personal.shareholder;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AdvanceId;
import com.jagsits.financial.common.reference.Engine;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a shareholder's debts to a corporation make of the shareholder's income: what's included, deducted and the
 * interest benefit.
 *
 * @param advances   in the order lent, but a series' borrowings (adding nothing for tax, Folio S3-F1-C1 Example 7)
 * @param repayments those that repay something, in date order, the call's last; none of a series
 * @param benefits   by year, each with a positive amount
 */
@Builder(toBuilder = true)
public record ShareholderDebtResponse(
        Engine engine,
        List<Advance> advances,
        List<Repayment> repayments,
        List<Benefit> benefits,
        List<Warning> warnings)
        implements Warned<ShareholderDebtResponse> {

    @Override
    public ShareholderDebtResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static ShareholderDebtResponseBuilder builder() {
        return new ShareholderDebtResponseBuilder().warnings(List.of());
    }

    public ShareholderDebtResponse {
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        advances = List.copyOf(advances);
        repayments = List.copyOf(repayments);
        benefits = List.copyOf(benefits);
    }

    /**
     * An advance lent and what of it is included in income.
     *
     * @param id           the request's, where it has one
     * @param windowCloses a year after the end of the taxation year in which it was lent
     * @param included     what of it is included in computing income for the year it was lent: what's still owed
     *                     when its window closes, before the start (all of it) or within the run
     */
    @Builder(toBuilder = true)
    public record Advance(
            @Nullable AdvanceId id,
            Year year,

            @Statute(act = Act.INCOME_TAX_ACT, section = "15(2)", name = "Shareholder debt")
            Money amount,

            @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.6)", name = "Repayment within one year")
            LocalDate windowCloses,

            @Statute(act = Act.INCOME_TAX_ACT, section = "15(2)", name = "Shareholder debt")
            Money included) {

        public Advance {
            requireNonNull(year);
            requireNonNull(amount);
            requireNonNull(windowCloses);
            requireNonNull(included);
        }
    }

    /**
     * A repayment and what of it is deductible.
     *
     * @param deductible what it repays of what was included in income for an earlier year (s. 20(1)(j))
     * @param called     the day the debt was called, repaying what was still owed
     */
    @Builder(toBuilder = true)
    public record Repayment(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.6)", name = "Repayment within one year")
            Money amount,

            @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(j)", name = "Shareholder's loan repaid")
            Money deductible,

            boolean called) {

        public Repayment {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(deductible);
        }

        /** What it repays of what wasn't included in income. */
        public Money other() {
            return amount.minus(deductible);
        }
    }

    /**
     * Interest at the prescribed rate on what's owed and isn't included in income, to the day before each repayment, less
     * the interest paid for the year by 30 days after its end (s. 80.4(2)(e)(i)); dated the year's last day of the run.
     */
    @Builder(toBuilder = true)
    public record Benefit(
            Year year,
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "80.4(2)", name = "Loans to shareholders")
            Money amount) {

        public Benefit {
            requireNonNull(year);
            requireNonNull(date);
            requireNonNull(amount);
        }
    }
}
