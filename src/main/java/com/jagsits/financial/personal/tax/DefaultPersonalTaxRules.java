package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.util.Optional;
import lombok.Builder;

@Builder(toBuilder = true)
record DefaultPersonalTaxRules(
        IndexedByYear<TaxTables.Federal> federalTables, ByProvince<ProvincialTax> provincialTaxes)
        implements PersonalTaxRules {

    DefaultPersonalTaxRules {
        requireNonNull(federalTables);
        requireNonNull(provincialTaxes);
    }

    @Override
    public Money provincialBracketTop(Province province, Year year, InflationIndex inflation, int bracket) {
        return provincialTaxes.get(province).bracketTop(year, inflation, bracket);
    }

    @Override
    public TablesUsed provincialTablesUsed(Province province, Year year) {
        return provincialTaxes.get(province).tablesUsed(year);
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return federalTables.used(year);
    }

    @Override
    public Money oasRecoveryThreshold(Year year, InflationIndex inflation) {
        return federalTables.forYear(year, inflation).getOasRecovery().getThreshold();
    }

    @Override
    public Money bracketTop(Year year, InflationIndex inflation, int bracket) {
        return federalTables.forYear(year, inflation).getBrackets().get(bracket).getFrom();
    }

    @Override
    public Money oasRecoveryTax(Year year, InflationIndex inflation, Money adjustedIncome, Money benefits) {
        return federalTables.forYear(year, inflation).getOasRecovery().tax(adjustedIncome, benefits);
    }

    @Override
    public Money oasRecoveryWithholding(
            Year baseYear, InflationIndex inflation, Money baseYearAdjustedIncome, Money monthlyPayment) {
        return federalTables
                .forYear(baseYear, inflation)
                .getOasRecovery()
                .monthlyWithholding(baseYearAdjustedIncome, monthlyPayment);
    }

    @Override
    public Rate capitalGainsInclusionRate(Year year) {
        return federalTables.published().forYear(year).getCapitalGainsInclusionRate();
    }

    @Override
    public int adultFromAge(Year year) {
        return federalTables
                .published()
                .forYear(year)
                .getCredits()
                .getCaregiver()
                .getAdultFromAge();
    }

    @Override
    public int adultFromAge() {
        return federalTables.published().latest().getCredits().getCaregiver().getAdultFromAge();
    }

    @Override
    public int pensionIncomeFromAge(Year year) {
        return federalTables.published().forYear(year).getCredits().getPensionIncomeFromAge();
    }

    @Override
    public Money workersBenefitAdvanceSinglePaymentBelow(Year year) {
        return federalTables.published().forYear(year).getWorkersBenefit().getAdvanceSinglePaymentBelow();
    }

    @Override
    public Money basicPersonalAmountMax(Year year, InflationIndex inflation) {
        var table = federalTables.forYear(year, inflation);
        return table.getCredits().getBasicPersonal().at(Money.ZERO, table.getBrackets());
    }

    @Override
    public Money disabilityAmount(Year year, InflationIndex inflation) {
        return federalTables.forYear(year, inflation).getCredits().getDisability();
    }

    @Override
    public Money homeBuyersAmount(Year year) {
        return federalTables.published().forYear(year).getCredits().getHomeBuyersAmount();
    }

    @Override
    public boolean ownSpouseOrDependantChoice(Province province) {
        return provincialTaxes.get(province).ownSpouseOrDependantChoice();
    }

    @Override
    public Optional<String> provincialSpouseAmountRefused(
            Province province, ProvincialClaims claims, int person, boolean rightsOrThings) {
        return provincialTaxes.get(province).spouseAmountRefused(claims, person, rightsOrThings);
    }

    @Override
    public Optional<String> provincialEligibleDependantRefused(
            Province province, ProvincialClaims claims, int dependant, boolean rightsOrThings) {
        return provincialTaxes.get(province).eligibleDependantRefused(claims, dependant, rightsOrThings);
    }

    @Override
    public String provincialFormLines(Province province, LikeCredit credit) {
        return provincialTaxes.get(province).formLines(credit);
    }

    @Override
    public int donationCarryForwardYears(Year year) {
        return federalTables.published().forYear(year).getDonationCarryForwardYears();
    }

    @Override
    public int minimumTaxCarryForwardYears(Year year) {
        return federalTables.published().forYear(year).getMinimumTax().getCarryForwardYears();
    }

    @Override
    public Rate foreignPropertyIncomeLimitRate(Year year) {
        return federalTables.published().forYear(year).getForeignTaxCredit().getPropertyIncomeLimitRate();
    }

    @Override
    public Rate usSocialSecurityExemptRate(Year year) {
        return federalTables.published().forYear(year).getUsSocialSecurityExemptRate();
    }

    @Override
    public T2125Lines t2125(Year year, PersonalTaxRequest.T2125 form) {
        var federal = federalTables.published().forYear(year);
        return T2125Lines.of(
                form,
                federal.getMealsAndEntertainmentDeductibleShare(),
                federal.getLongHaulTruckDriverMealsDeductibleShare());
    }

    @Override
    public Rate eligibleDividendGrossUpRate(Year year) {
        return federalTables.published().forYear(year).getDividendGrossUp().getEligibleRate();
    }

    @Override
    public Rate nonEligibleDividendGrossUpRate(Year year) {
        return federalTables.published().forYear(year).getDividendGrossUp().getNonEligibleRate();
    }
}
