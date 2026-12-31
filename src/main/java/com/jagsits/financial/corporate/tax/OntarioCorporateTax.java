package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Ontario's corporate tax (reference/tax/corporate/{year}/on.json, and payments/on.json for its instalments): its own
 * business limit, ground by taxable capital but by passive income only if it applies that grind (it doesn't), and its
 * tax ({@link OntarioSchedule500}).
 */
@RequiredArgsConstructor
final class OntarioCorporateTax implements ProvincialCorporateTax {

    /** Reg. 5301(6)(c)(ii), as s. 116(2) applies it. */
    private static final int MONTHS = 12;

    private final ByYear<CorporateTaxTables.Provincial> tables;
    private final Undated<CorporateTaxTables.ProvincialPayments> payments;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tables.used(year).plus(payments.used());
    }

    @Override
    public Money businessLimit(Year year) {
        return tables.forYear(year).getBusinessLimit();
    }

    /**
     * s. 31(5.4)(a)(i): its Ontario business limit under s. 31(5.1) for the first year, the Ontario limit by the
     * percentage the federal agreement assigned it (s. 31(5.1)(a)), which is what {@code federal} is of the federal
     * limit; in dollars, as the limit allocated is.
     */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "31(5.4)", name = "Special rules for Ontario business limit")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "31(5.1)", name = "Associated corporations")
    public Money firstYearBusinessLimit(Year year, CorporateTaxTables federalTables, Money federal) {
        return tables.forYear(year)
                .getBusinessLimit()
                .proRata(federal, federalTables.federal().getBusinessLimit())
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
    }

    /**
     * Schedule 500's 2C to 2G (s. 31(5.5.1), (5.6)): 2C the limit allocated, as line 410; 2E 2C × line 415 ÷ $90,000 in
     * dollars, the passive income grind beside it only where it applies (it doesn't); 2F line 515.
     */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "31(5.5.1)", name = "Ontario business limit reduction")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "31(5.6)", name = "Business limit assigned")
    public BusinessLimit businessLimit(
            Year year, CorporateTaxTables federal, Money allocated, BusinessLimits.Lines lines) {
        Money reduction = federal.taxableCapitalReduction(allocated.toWorking()::times, lines.largeCorporationAmount());
        if (tables.forYear(year).isPassiveIncomeGrindApplies()) {
            reduction = reduction.max(federal.passiveIncomeReduction(
                            allocated.toWorking()::times, lines.adjustedAggregateInvestmentIncomeOverThreshold())
                    .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP));
        }
        return BusinessLimit.builder()
                .allocated(allocated)
                .reduction(reduction)
                .limit(allocated
                        .minus(reduction)
                        .minus(lines.businessLimitAssigned())
                        .atLeastZero())
                .build();
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "31(4)", name = "Small business deduction rate")
    public Rate smallBusinessWorth(Year year, TaxYear taxYear) {
        return OntarioSchedule500.smallBusinessWorth(tables.forYear(year), taxYear);
    }

    /**
     * s. 116(2) applies s. 157(4) of the federal Act, so Reg. 5301: last year's tax prorated as the federal base is, with
     * the bases of the subsidiaries wound up into it ((6)(a), and (c)'s complete months of 12), one of another
     * province's nil under this Act.
     */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "116(1)", name = "Instalments")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "116(2)", name = "Instalment bases")
    public WorkingMoney firstInstalmentBase(
            Province corporationsProvince, LastYearsTax lastYearsTax, Subsidiaries subsidiaries) {
        return underThisAct(corporationsProvince, lastYearsTax.prorated())
                .plus(subsidiaries.distributedLastYear().stream()
                        .map(this::distributedLastYear)
                        .collect(WorkingMoney.summing()))
                .plus(subsidiaries.distributedThisYear().stream().collect(WorkingMoney.summing()));
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "116(1)", name = "Instalments")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "116(2)", name = "Instalment bases")
    public WorkingMoney secondInstalmentBase(
            Province corporationsProvince, Money lastYearsBase, Subsidiaries subsidiaries) {
        // lastYearsBase is last year's payments.provincialBase(), which already includes any subsidiary's base added
        // last year under Reg. 5301(6)(a) (applied by s. 116(2)).
        return underThisAct(corporationsProvince, lastYearsBase.toWorking())
                .plus(subsidiaries.distributedThisYear().stream().collect(WorkingMoney.summing()));
    }

    /** reference/tax/corporate/payments/on.json: s. 116(5)'s $3,000. */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "116(5)", name = "Instalment threshold")
    public Money instalmentThreshold() {
        return payments.file().getInstalments().getThreshold();
    }

    @Override
    public ProvincialInstalments instalments(@Nullable ProvincialInstalments given, InstalmentOption option) {
        return given instanceof OntarioInstalments ontario
                ? ontario.withInstalmentOption(option)
                : OntarioInstalments.builder().instalmentOption(option).build();
    }

    @Override
    public String instalmentOptionElection() {
        return "Taxation Act, 2007 s. 116(1)";
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "116(4)", name = "Payments if collection agreement in effect")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "119",
            name = "Amount of instalment on which interest is computed")
    public boolean requiresFederalInstalmentOption() {
        return true;
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "117(1)", name = "Returns, payments and interest")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "118", name = "Daily interest")
    public Money instalmentInterest(WorkingMoney debitInterest, WorkingMoney creditInterest) {
        return debitInterest.minus(creditInterest).atLeastZero().toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "122", name = "Late or deficient instalments")
    public Money instalmentPenalty(Money interest, Money noInstalmentInterest) {
        return CorporateInstalmentInterest.penalty(
                interest, noInstalmentInterest, payments.file().getInstalments().getPenalty());
    }

    private WorkingMoney distributedLastYear(DistributedLastYear subsidiary) {
        return underThisAct(subsidiary.province(), subsidiary.base().toWorking())
                .proRata(BigDecimal.valueOf(subsidiary.completeMonths()), BigDecimal.valueOf(MONTHS));
    }

    private WorkingMoney underThisAct(Province of, WorkingMoney base) {
        return of == province() ? base : WorkingMoney.ZERO;
    }

    @Override
    public OntarioCorporateTaxAmounts tax(Year year, Basis basis) {
        return OntarioSchedule500.of(tables.forYear(year), basis);
    }
}
