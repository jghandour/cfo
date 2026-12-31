package com.jagsits.financial.corporate.tax;

import static java.util.Comparator.comparing;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.reference.ByYear;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;

final class DefaultCorporateTaxRules implements CorporateTaxRules {

    private final ByYear<CorporateTaxTables> tablesByYear;
    private final CorporateInstalments payments;
    private final TimeLimits timeLimits;

    DefaultCorporateTaxRules(
            ByYear<CorporateTaxTables> tablesByYear,
            ByProvince<ProvincialCorporateTax> provinces,
            TimeLimits timeLimits) {
        this.tablesByYear = tablesByYear;
        this.payments = new CorporateInstalments(tablesByYear, provinces, timeLimits);
        this.timeLimits = timeLimits;
    }

    @Override
    public Instalments instalments(TaxYear taxYear, Province province, InstalmentFrequency frequency, Opening opening) {
        return payments.instalments(CorporateInstalments.InstalmentInputs.builder()
                .year(Year.from(taxYear.end()))
                .taxYear(taxYear)
                .province(province)
                .frequency(frequency)
                .option(CorporateInstalments.Option.FIRST_INSTALMENT_BASE)
                .opening(opening)
                .own(CorporateInstalments.YearsTax.estimated(opening))
                .distributed(List.of())
                .build());
    }

    @Override
    public Instalments instalments(
            TaxYear taxYear, Province province, InstalmentFrequency frequency, Opening opening, YearsTax yearsTax) {
        return payments.instalments(CorporateInstalments.InstalmentInputs.builder()
                .year(Year.from(taxYear.end()))
                .taxYear(taxYear)
                .province(province)
                .frequency(frequency)
                .option(CorporateInstalments.Option.FIRST_INSTALMENT_BASE)
                .opening(opening)
                .own(CorporateInstalments.YearsTax.builder()
                        .dividendRefund(yearsTax.dividendRefund())
                        .federalTax(yearsTax.federalTax())
                        .provincialTax(yearsTax.provincialTax())
                        .build())
                .distributed(List.of())
                .build());
    }

    @Override
    public RdtohRecovery dividendsToRecoverRdtoh(TaxYear taxYear, Money eligibleRdtoh, Money nonEligibleRdtoh) {
        return DividendRefund.recovery(
                eligibleRdtoh.atLeastZero(),
                nonEligibleRdtoh.atLeastZero(),
                tablesByYear.forYear(Year.from(taxYear.end())).federal().getDividendRefundRate());
    }

    @Override
    public Money cdaBeforeLastDividends(TaxYear taxYear, LawChanges law, Opening opening, CdaEvents events) {
        var fed = tablesByYear.forYear(Year.from(taxYear.end())).federal();
        var dated = new ArrayList<>(CdaByDay.dated(events.days(), events.separateReceived(), events.lifeInsurance()));
        dated.addAll(CdaByDay.woundUp(events.woundUp()));
        dated.sort(comparing(CdaByDay.Day::date));
        return CdaByDay.beforeLastDividends(
                opening.getNotionalAtStart(), day -> T2Schedule6.nonTaxableShare(day, law, fed), dated);
    }

    @Override
    public DueDay filingDue(TaxYear taxYear) {
        int months = tablesByYear
                .forYear(Year.from(taxYear.end()))
                .payments()
                .getFiling()
                .getMonthsAfterYearEnd();
        return timeLimits.dueDay(taxYear.monthsAfterEnd(months), Jurisdiction.FEDERAL);
    }

    @Override
    public Money federalBusinessLimit(Year year) {
        return tablesByYear.forYear(year).federal().getBusinessLimit();
    }

    @Override
    public Rate lawInclusionRate(Year year) {
        return tablesByYear
                .forYear(year)
                .federal()
                .getCapitalDividendAccount()
                .getCapitalGainsNonTaxableShare()
                .complement();
    }

    @Override
    public Ratio substantiallyAllPropertyShare(Year year) {
        var share = tablesByYear.forYear(year).federal().getSubstantiallyAllPropertyShare();
        return Ratio.of(share.numerator(), share.denominator());
    }
}
