package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.RoundingMode;
import java.time.Year;
import lombok.Builder;

/**
 * Tax on split income (T1206): at the top federal rate (s. 120.4(2)) and the province's own rate on it, less each
 * one's dividend tax credit on it, not below 0.
 *
 * @param federalBeforeCredit      the federal tax on it before its dividend tax credit
 * @param federalDividendTaxCredit the federal dividend tax credit on its dividends (s. 121)
 */
@Builder(toBuilder = true)
record T1206(
        Money federalBeforeCredit,
        Money federalNonEligibleDividendTaxCredit,
        Money federalEligibleDividendTaxCredit,
        Money federalDividendTaxCredit,
        Money federal,

        @FormLine(
                form = Form.T1206,
                line = "33",
                name = "Provincial or territorial tax on split income",
                precision = Precision.CENTS)
        Money provincialBeforeCredit,

        @FormLine(
                form = Form.T1206,
                line = "46",
                name = "Provincial or territorial dividend tax credit on split income",
                precision = Precision.CENTS)
        Money provincialDividendTaxCredit,

        Money provincial) {

    T1206 {
        requireNonNull(federalBeforeCredit);
        requireNonNull(federalNonEligibleDividendTaxCredit);
        requireNonNull(federalEligibleDividendTaxCredit);
        requireNonNull(federalDividendTaxCredit);
        requireNonNull(federal);
        requireNonNull(provincialBeforeCredit);
        requireNonNull(provincialDividendTaxCredit);
        requireNonNull(provincial);
    }

    static final T1206 ZERO = T1206.builder()
            .federalBeforeCredit(Money.ZERO)
            .federalNonEligibleDividendTaxCredit(Money.ZERO)
            .federalEligibleDividendTaxCredit(Money.ZERO)
            .federalDividendTaxCredit(Money.ZERO)
            .federal(Money.ZERO)
            .provincialBeforeCredit(Money.ZERO)
            .provincialDividendTaxCredit(Money.ZERO)
            .provincial(Money.ZERO)
            .build();

    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(2)", name = "Tax on split income")
    static T1206 of(
            Year year, InflationIndex inflation, TaxTables.Federal federal, ProvincialTax provincial, T1NetIncome net) {
        Money splitIncome = net.splitIncome();
        if (splitIncome.isZero()) {
            return ZERO;
        }
        // Each line written to the cent: the taxes at the rates, the dividend tax credits, and what they leave.
        Money fedSplitBeforeCredit =
                splitIncome.times(federal.topRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money provincialSplitBeforeCredit = splitIncome
                .times(provincial.splitIncomeRate(year, inflation))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money provincialSplitDtc = T1Return.provincialDividendCredit(
                year, inflation, provincial, net.splitEligibleGrossUp(), net.splitNonEligibleGrossUp());
        Money fedSplitNonEligibleDtc = federal.dividendCredit(year, Money.ZERO, net.splitNonEligibleGrossUp());
        Money fedSplitEligibleDtc = federal.dividendCredit(year, net.splitEligibleGrossUp(), Money.ZERO);
        Money fedSplitDtc = fedSplitNonEligibleDtc.plus(fedSplitEligibleDtc);
        return T1206.builder()
                .federalBeforeCredit(fedSplitBeforeCredit)
                .federalNonEligibleDividendTaxCredit(fedSplitNonEligibleDtc)
                .federalEligibleDividendTaxCredit(fedSplitEligibleDtc)
                .federalDividendTaxCredit(fedSplitDtc)
                .federal(fedSplitBeforeCredit.minus(fedSplitDtc).atLeastZero())
                .provincialBeforeCredit(provincialSplitBeforeCredit)
                .provincialDividendTaxCredit(provincialSplitDtc)
                .provincial(
                        provincialSplitBeforeCredit.minus(provincialSplitDtc).atLeastZero())
                .build();
    }
}
