package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PayerId;
import java.time.Year;
import java.util.List;
import java.util.function.Function;
import lombok.Builder;

/**
 * A slip's actual dividends, its payer's: a corporation's or an account's T5, a trust's T3 (what it designated under
 * s. 104(19), or what s. 75(2) makes the person's). Lines 12000 and 12010 take both kinds alike.
 */
public sealed interface DividendSlip permits T5Slip, T3Slip {

    PayerId getPayerId();

    Money getEligibleDividends();

    Money getNonEligibleDividends();

    /** One box of the slips, in all. */
    static Money sum(List<T5Slip> t5Slips, List<T3Slip> t3Slips, Function<DividendSlip, Money> box) {
        if (t5Slips.isEmpty() && t3Slips.isEmpty()) {
            return Money.ZERO;
        }
        Money total = Money.ZERO;
        for (int i = 0; i < t5Slips.size(); i++) {
            total = total.plus(box.apply(t5Slips.get(i)));
        }
        for (int i = 0; i < t3Slips.size(); i++) {
            total = total.plus(box.apply(t3Slips.get(i)));
        }
        return total;
    }

    /** What a slip's two kinds of dividend come to once grossed up (s. 82(1)(b)) and credited (s. 121). */
    @Builder
    record Worked(Money taxableEligible, Money eligibleCredit, Money taxableNonEligible, Money nonEligibleCredit) {}

    /** The slips' actual dividends, rounded gross-ups, and credit boxes, each slip's as written, added. */
    @Builder
    record Totals(
            Money eligibleDividends,
            Money nonEligibleDividends,
            Money eligibleGrossUp,
            Money nonEligibleGrossUp,

            @FormLine(
                    form = Form.T1_FEDERAL_WORKSHEET,
                    line = "40425 line 5",
                    name = "Federal dividend tax credit from information slips",
                    precision = Precision.CENTS)
            Money credits) {

        static final Totals ZERO = Totals.builder()
                .eligibleDividends(Money.ZERO)
                .nonEligibleDividends(Money.ZERO)
                .eligibleGrossUp(Money.ZERO)
                .nonEligibleGrossUp(Money.ZERO)
                .credits(Money.ZERO)
                .build();
    }

    static Totals worked(Year year, TaxTables.Federal federal, List<T5Slip> t5Slips, List<T3Slip> t3Slips) {
        if (t5Slips.isEmpty() && t3Slips.isEmpty()) {
            return Totals.ZERO;
        }
        Money eligible = Money.ZERO;
        Money nonEligible = Money.ZERO;
        Money eligibleGrossUp = Money.ZERO;
        Money nonEligibleGrossUp = Money.ZERO;
        Money credits = Money.ZERO;
        for (int i = 0; i < t5Slips.size(); i++) {
            var slip = t5Slips.get(i);
            var worked = worked(year, federal, slip);
            eligible = eligible.plus(slip.getEligibleDividends());
            nonEligible = nonEligible.plus(slip.getNonEligibleDividends());
            eligibleGrossUp = eligibleGrossUp.plus(worked.taxableEligible().minus(slip.getEligibleDividends()));
            nonEligibleGrossUp =
                    nonEligibleGrossUp.plus(worked.taxableNonEligible().minus(slip.getNonEligibleDividends()));
            credits = credits.plus(t5SlipCredits(worked));
        }
        for (int i = 0; i < t3Slips.size(); i++) {
            var slip = t3Slips.get(i);
            var worked = worked(year, federal, slip);
            eligible = eligible.plus(slip.getEligibleDividends());
            nonEligible = nonEligible.plus(slip.getNonEligibleDividends());
            eligibleGrossUp = eligibleGrossUp.plus(worked.taxableEligible().minus(slip.getEligibleDividends()));
            nonEligibleGrossUp =
                    nonEligibleGrossUp.plus(worked.taxableNonEligible().minus(slip.getNonEligibleDividends()));
            credits = credits.plus(t3SlipCredits(worked));
        }
        return Totals.builder()
                .eligibleDividends(eligible)
                .nonEligibleDividends(nonEligible)
                .eligibleGrossUp(eligibleGrossUp)
                .nonEligibleGrossUp(nonEligibleGrossUp)
                .credits(credits)
                .build();
    }

    /**
     * The slip's dividends worked with the year's gross-up and credit rates, as its payer's slip shows them: each box to
     * the cent.
     */
    static Worked worked(Year year, TaxTables.Federal federal, DividendSlip slip) {
        var grossUp = federal.getDividendGrossUp();
        Money eligibleGrossUp = T1NetIncome.grossUp(slip.getEligibleDividends(), grossUp.getEligibleRate());
        Money nonEligibleGrossUp = T1NetIncome.grossUp(slip.getNonEligibleDividends(), grossUp.getNonEligibleRate());
        return Worked.builder()
                .taxableEligible(slip.getEligibleDividends().plus(eligibleGrossUp))
                .eligibleCredit(federal.dividendCredit(year, eligibleGrossUp, Money.ZERO))
                .taxableNonEligible(slip.getNonEligibleDividends().plus(nonEligibleGrossUp))
                .nonEligibleCredit(federal.dividendCredit(year, Money.ZERO, nonEligibleGrossUp))
                .build();
    }

    @FormLine(
            form = Form.T1_FEDERAL_WORKSHEET,
            line = "40425 line 1",
            name = "Boxes 39 and 51 of all T3 slips",
            precision = Precision.CENTS)
    private static Money t3SlipCredits(Worked worked) {
        return worked.eligibleCredit().plus(worked.nonEligibleCredit());
    }

    @FormLine(
            form = Form.T1_FEDERAL_WORKSHEET,
            line = "40425 line 3",
            name = "Boxes 12 and 26 of all T5 slips",
            precision = Precision.CENTS)
    private static Money t5SlipCredits(Worked worked) {
        return worked.eligibleCredit().plus(worked.nonEligibleCredit());
    }
}
