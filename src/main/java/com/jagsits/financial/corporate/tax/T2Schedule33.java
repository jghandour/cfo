package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import lombok.Builder;

/**
 * Taxable capital employed in Canada (Schedule 33, s. 181.2): capital (s. 181.2(3)) less the investment allowance (s.
 * 181.2(4)), all of it employed in Canada. Line 690 is line 500: the prescribed proportion (Income Tax Regulations s.
 * 8601) is the taxable income earned in Canada over the taxable income, one for a corporation that earns it all here.
 * Each line written in whole dollars, half up.
 */
@Builder(toBuilder = true)
public record T2Schedule33(
        @FormLine(
                form = Form.T2_SCHEDULE_33,
                line = "A",
                name = "Subtotal (add lines 101 to 112)",
                precision = Precision.DOLLARS)
        Money additions,

        @FormLine(
                form = Form.T2_SCHEDULE_33,
                line = "B",
                name = "Subtotal (add lines 121 to 124)",
                precision = Precision.DOLLARS)
        Money deductions,

        @FormLine(
                form = Form.T2_SCHEDULE_33,
                line = "190",
                name = "Capital for the year",
                precision = Precision.DOLLARS)
        Money capital,

        @FormLine(
                form = Form.T2_SCHEDULE_33,
                line = "490",
                name = "Investment allowance for the year",
                precision = Precision.DOLLARS)
        Money investmentAllowance,

        @FormLine(
                form = Form.T2_SCHEDULE_33,
                line = "500",
                name = "Taxable capital for the year",
                precision = Precision.DOLLARS)
        Money taxableCapital,

        @FormLine(
                form = Form.T2_SCHEDULE_33,
                line = "690",
                name = "Taxable capital employed in Canada",
                precision = Precision.DOLLARS)
        Money taxableCapitalEmployedInCanada)
        implements Deflatable<T2Schedule33> {

    public T2Schedule33 {
        requireNonNull(additions);
        requireNonNull(deductions);
        requireNonNull(capital);
        requireNonNull(investmentAllowance);
        requireNonNull(taxableCapital);
        requireNonNull(taxableCapitalEmployedInCanada);
    }

    public static T2Schedule33 of(BalanceSheet b) {
        Money additions = Money.sum(java.util.List.of(
                        b.getReserves(),
                        b.getCapitalStock(),
                        b.getRetainedEarnings(),
                        b.getContributedSurplus(),
                        b.getOtherSurpluses(),
                        b.getDeferredForeignExchangeGains(),
                        b.getLoansAndAdvances(),
                        b.getBondsAndMortgages(),
                        b.getDividendsDeclaredUnpaid(),
                        b.getOtherIndebtedness()))
                .roundedToDollar();
        Money deductions = b.getDeferredTaxDebit()
                .plus(b.getDeficit())
                .plus(b.getDeferredForeignExchangeLosses())
                .roundedToDollar();
        Money capital = additions.minus(deductions).atLeastZero();
        Money allowance = Money.sum(java.util.List.of(
                        b.getSharesOfOtherCorporations(),
                        b.getLoansToOtherCorporations(),
                        b.getBondsOfOtherCorporations(),
                        b.getFinancialInstitutionLongTermDebt(),
                        b.getDividendsReceivable()))
                .roundedToDollar();
        Money taxableCapital = capital.minus(allowance).atLeastZero();
        return T2Schedule33.builder()
                .additions(additions)
                .deductions(deductions)
                .capital(capital)
                .investmentAllowance(allowance)
                .taxableCapital(taxableCapital)
                .taxableCapitalEmployedInCanada(taxableCapital)
                .build();
    }

    /**
     * A balance sheet whose line 690 is the taxable capital given, for a corporation that gives only that: its loans
     * and advances to it (line 108, s. 181.2(3)(c)) and what it holds of the investment allowance's assets (lines 401,
     * 403 and 404, s. 181.2(4)) are the given ones, and its retained earnings the rest, so that capital less the
     * allowance is the taxable capital (s. 181.2(2), (3)(a); a deficit below nil, (i)).
     */
    public static BalanceSheet balanceSheetFor(
            Money taxableCapital,
            Money loansAndAdvances,
            Money sharesOfOtherCorporations,
            Money bondsOfOtherCorporations,
            Money financialInstitutionLongTermDebt) {
        return BalanceSheet.builder()
                .loansAndAdvances(loansAndAdvances)
                .sharesOfOtherCorporations(sharesOfOtherCorporations)
                .bondsOfOtherCorporations(bondsOfOtherCorporations)
                .financialInstitutionLongTermDebt(financialInstitutionLongTermDebt)
                .build()
                .retaining(taxableCapital
                        .minus(loansAndAdvances)
                        .plus(sharesOfOtherCorporations)
                        .plus(bondsOfOtherCorporations)
                        .plus(financialInstitutionLongTermDebt));
    }

    /** This year's taxable capital employed in Canada: Schedule 33's, else as the request gives it, else last year's. */
    static Money taxableCapital(CorporateTaxYear c) {
        return c.findBalanceSheet()
                .map(b -> of(b).taxableCapitalEmployedInCanada())
                .orElseGet(() -> c.findTaxableCapital().orElseGet(() -> lastYear(c.getOpening())));
    }

    /** Last year's taxable capital employed in Canada: its Schedule 33's, else as the opening gives it. */
    static Money lastYear(Opening opening) {
        return opening.findBalanceSheet()
                .map(b -> of(b).taxableCapitalEmployedInCanada())
                .orElse(opening.getTaxableCapital());
    }

    @Override
    public T2Schedule33 deflate(Factor f) {
        return T2Schedule33.builder()
                .additions(additions.deflate(f))
                .deductions(deductions.deflate(f))
                .capital(capital.deflate(f))
                .investmentAllowance(investmentAllowance.deflate(f))
                .taxableCapital(taxableCapital.deflate(f))
                .taxableCapitalEmployedInCanada(taxableCapitalEmployedInCanada.deflate(f))
                .build();
    }
}
