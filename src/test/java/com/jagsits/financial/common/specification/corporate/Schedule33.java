package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import lombok.Builder;

/** Schedule 33: taxable capital employed in Canada (ITA s. 181.2(1) to (4)). */
public final class Schedule33 {

    private Schedule33() {}

    @Form("SCHEDULE_33")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("A") BigDecimal additions,
            @Line("B") BigDecimal deductions,
            @Line("190") BigDecimal capital,
            @Line("490") BigDecimal investmentAllowance,
            @Line("500") BigDecimal taxableCapital,
            @Line("690") BigDecimal taxableCapitalEmployedInCanada) {

        public Lines {
            requireNonNull(additions);
            requireNonNull(deductions);
            requireNonNull(capital);
            requireNonNull(investmentAllowance);
            requireNonNull(taxableCapital);
            requireNonNull(taxableCapitalEmployedInCanada);
        }
    }

    /**
     * Line 690 is line 500: the prescribed proportion (Income Tax Regulations s. 8601) is the taxable income earned in
     * Canada over the taxable income (nil deemed $1,000), one for a corporation earning it all here.
     */
    public static Lines of(CorporateTaxCase c) {
        var b = c.balanceSheet();
        BigDecimal additions = Amounts.line(Amounts.sum(
                b.reserves(),
                b.capitalStock(),
                b.retainedEarnings(),
                b.contributedSurplus(),
                b.otherSurpluses(),
                b.deferredForeignExchangeGains(),
                b.loansAndAdvances(),
                b.bondsAndMortgages(),
                b.dividendsDeclaredUnpaid(),
                b.otherIndebtedness()));
        BigDecimal deductions =
                Amounts.line(Amounts.sum(b.deferredTaxDebit(), b.deficit(), b.deferredForeignExchangeLosses()));
        BigDecimal capital = Amounts.excess(additions, deductions);
        BigDecimal allowance = Amounts.line(Amounts.sum(
                b.sharesOfOtherCorporations(),
                b.loansToOtherCorporations(),
                b.bondsOfOtherCorporations(),
                b.financialInstitutionLongTermDebt(),
                b.dividendsReceivable()));
        BigDecimal taxableCapital = Amounts.excess(capital, allowance);
        return Lines.builder()
                .additions(additions)
                .deductions(deductions)
                .capital(capital)
                .investmentAllowance(allowance)
                .taxableCapital(taxableCapital)
                .taxableCapitalEmployedInCanada(taxableCapital)
                .build();
    }
}
