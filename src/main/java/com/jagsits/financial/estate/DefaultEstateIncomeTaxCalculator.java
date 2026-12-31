package com.jagsits.financial.estate;

import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.tax.Claim;
import com.jagsits.financial.personal.tax.EstateAllocation;
import com.jagsits.financial.personal.tax.EstateIncome;
import com.jagsits.financial.personal.tax.Instalments;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.TaxPayments;
import com.jagsits.financial.personal.tax.TrustRates;
import java.time.Year;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultEstateIncomeTaxCalculator implements EstateIncomeTaxCalculator {

    /** s. 156.1(2)(c): sections 155 and 156 don't apply to a graduated rate estate. */
    private static final Instalments NONE_REQUIRED = Instalments.builder()
            .required(false)
            .precedingYearsOverThreshold(false)
            .instalments(List.of())
            .build();

    private final PersonalTaxEngine taxEngine;
    private final TaxPayments taxPayments;
    private final CapitalPropertyRules rules;
    /** The capital property rules' table, read where a holding's loss is cut by the dividends on its shares (s. 112(3.2)). */
    private final TablesUsed rulesUsed;

    private final EstateRules estateRules;
    /** The estate rules' table, read for a graduated rate estate's 36 months. */
    private final TablesUsed estateRulesUsed;

    private final String engineVersion;

    @Override
    public EstateIncomeTax calculate(EstateIncomeTaxRequest request) {
        Year year = request.getYear();
        var prices = request.findPrices();
        var disposed = TrustDispositions.of(request, rules, estateRules);
        var tax = taxEngine.graduatedRateEstate(
                year,
                income(request, disposed).build(),
                prices.isPresent() ? prices.get().index() : InflationIndex.of(year, request.getInflationRate()));
        return EstateIncomeTax.builder()
                .engine(Engine.of(
                        engineVersion,
                        tax.tables().plus(stopLossTables(request)).plus(estateTables(request))))
                .year(year)
                .tax(tax)
                .schedule1(T3Schedule1Totals.builder()
                        .informationSlipsCapitalGains(request.getInformationSlipsCapitalGains())
                        .capitalGainsOrLosses(request.getCapitalGains())
                        .build())
                .step5(T3Step5.builder()
                        .totalTax(tax.totalTax())
                        .instalmentsPaid(request.getInstalmentsPaid())
                        .build())
                .deemedDisposition(disposed.deemed())
                .distributions(disposed.distributions())
                .windingUps(disposed.windingUps())
                .holdings(disposed.holdings())
                .instalments(instalments(request, tax))
                .warnings(tax.warnings())
                .build();
    }

    /**
     * A trust's as an individual's (s. 104(2)), unless it's a graduated rate estate for the year: on each tax's base
     * on its own (s. 156(1), Reg. 5300; the province's Act for its own), the day's amount their total; nothing
     * withheld, so each year's net tax owing is its bases' total (s. 156.1(1): A + B, never below nil); only the days
     * in its taxation year are its (s. 156(1)(a), "in the year").
     */
    private Instalments instalments(EstateIncomeTaxRequest request, PersonalTaxEngine.GraduatedRateEstateTax tax) {
        if (isGraduatedRateEstate(request)) {
            return NONE_REQUIRED;
        }
        var due = taxPayments.instalments(
                request.getYear(),
                Instalments.Facts.builder()
                        .estimated(tax.instalmentBases())
                        .netTaxOwing(netTaxOwing(tax.instalmentBases()))
                        .lastYear(request.getInstalmentBasesLastYear())
                        .yearBefore(request.getInstalmentBasesYearBefore())
                        .lastYearNetTaxOwing(netTaxOwing(request.getInstalmentBasesLastYear()))
                        .yearBeforeNetTaxOwing(netTaxOwing(request.getInstalmentBasesYearBefore()))
                        .build());
        var taxYear = request.taxYear(estateRules);
        if (taxYear.equals(TaxYear.calendar(request.getYear()))) {
            return due;
        }
        return due.toBuilder()
                .instalments(due.instalments().stream()
                        .filter(i -> taxYear.contains(i.dueDate()))
                        .toList())
                .build();
    }

    @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(1) \"net tax owing\"", name = "Net tax owing")
    private static Money netTaxOwing(InstalmentBases bases) {
        return Money.sum(bases.each()).atLeastZero();
    }

    private EstateIncome.EstateIncomeBuilder income(
            EstateIncomeTaxRequest request, TrustDispositions.Disposed disposed) {
        return EstateIncome.builder()
                .rates(rates(request))
                .taxationYears(request.taxationYears(estateRules))
                .province(request.getProvince())
                .capitalGains(request.getCapitalGains()
                        .plus(request.getDeemedDispositionGains())
                        .plus(disposed.keptGains()))
                .giftedSecuritiesCapitalGains(request.getGiftedSecuritiesCapitalGains())
                .eligibleDividends(request.getEligibleDividends())
                .nonEligibleDividends(request.getNonEligibleDividends())
                .investmentIncome(request.getInvestmentIncome())
                .otherIncome(request.getOtherIncome())
                .foreignIncome(request.getForeignIncome())
                .foreignTaxPaid(request.getForeignTaxPaid())
                .carryingCharges(request.getCarryingCharges())
                .netCapitalLosses(NetCapitalLosses.of(request.getNetCapitalLosses()))
                .netCapitalLossDeduction(request.getNetCapitalLossDeduction())
                .nonCapitalLosses(request.getNonCapitalLosses())
                .nonCapitalLossDeduction(request.getNonCapitalLossDeduction())
                .amountsDesignated(designations(request))
                .incomeAllocations(request.getIncomeAllocations())
                .donations(request.getDonations().minus(request.getDonationsClaimedByTheDeceased()))
                .donationsClaimed(Claim.of(request.getDonationsClaimed()))
                .minimumTaxCarryover(request.getMinimumTaxCarryover())
                .minimumTaxCarriedForward(request.getMinimumTaxCarriedForward())
                .minimumTaxCarryoverClaimed(Claim.of(request.getMinimumTaxCarryoverClaimed()))
                .foreignNonBusinessIncomeTaxDeducted(request.getForeignNonBusinessIncomeTaxDeducted())
                .foreignTaxCreditClaimed(Claim.of(request.getForeignTaxCreditClaimed()))
                .allocations(request.getAllocations().stream()
                        .map(a -> EstateAllocation.builder()
                                .name(a.getName())
                                .recipientId(a.getRecipientId())
                                .beneficiaryCode(a.getBeneficiaryCode())
                                .capitalGains(a.getCapitalGains())
                                .eligibleDividends(a.getEligibleDividends())
                                .nonEligibleDividends(a.getNonEligibleDividends())
                                .otherIncome(a.getOtherIncome())
                                .foreignIncome(a.getForeignIncome())
                                .foreignTaxPaid(a.getForeignTaxPaid())
                                .individualWhoseDeathIsThatDeath(a.isIndividualWhoseDeathIsThatDeath())
                                .dividendsDesignated(a.isDividendsDesignated())
                                .deemedIncomeOfThePerson(a.isDeemedIncomeOfThePerson())
                                .incomeOfTheTrust(a.getIncomeOfTheTrust())
                                .slip(slip(a))
                                .build())
                        .toList())
                .policy(request.getPolicy())
                .deathDeemedDispositionGains(
                        request.isLifetimeBeneficiaryDeathYear()
                                ? request.getDeemedDispositionGains().plus(disposed.keptDeemedGains())
                                : Money.ZERO)
                .lifetimeBenefitBeforeDeath(request.isLifetimeBenefitBeforeDeath())
                .minimumTaxLifted(request.isLifetimeBeneficiaryDeathYear());
    }

    private static EstateAllocation.@Nullable Slip slip(EstateIncomeTaxRequest.Allocation allocation) {
        var given = allocation.getSlip();
        return given == null
                ? null
                : EstateAllocation.Slip.builder()
                        .capitalGains(given.getCapitalGains())
                        .nonEligibleDividends(given.getNonEligibleDividends())
                        .eligibleDividends(given.getEligibleDividends())
                        .foreignIncome(given.getForeignIncome())
                        .otherIncome(given.getOtherIncome())
                        .build();
    }

    private static EstateIncome.@Nullable Designations designations(EstateIncomeTaxRequest request) {
        var given = request.getAmountsDesignated();
        return given == null
                ? null
                : EstateIncome.Designations.builder()
                        .income(given.getIncome())
                        .taxableCapitalGains(given.getTaxableCapitalGains())
                        .build();
    }

    /**
     * A graduated rate estate's while the tax year ends no more than 36 months after the death (s. 248(1) "graduated
     * rate estate" (a)); the year it ceases to be one ends then (s. 249(4.1)), so a year that ends past them is the
     * trust's next, taxed as another trust's.
     */
    private TrustRates rates(EstateIncomeTaxRequest request) {
        return isGraduatedRateEstate(request) ? TrustRates.GRADUATED : TrustRates.TOP;
    }

    private boolean isGraduatedRateEstate(EstateIncomeTaxRequest request) {
        return switch (request.getTrustType()) {
            case GRADUATED_RATE_ESTATE ->
                !request.getTaxYearEnd().isAfter(estateRules.lastDayAsGraduatedRateEstate(request.getDateOfDeath()));
            case TESTAMENTARY_TRUST, INTER_VIVOS_TRUST, ALTER_EGO_TRUST, JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST ->
                false;
        };
    }

    /** The capital property rules' table where a holding gives the dividends on its shares, the stop-loss rule's (s. 112(3.2)). */
    private TablesUsed stopLossTables(EstateIncomeTaxRequest request) {
        return request.getHoldings().stream()
                        .anyMatch(h -> !h.getDividendsOnTheShares().isEmpty())
                ? rulesUsed
                : TablesUsed.NONE;
    }

    /** The estate rules' table for a graduated rate estate, whose 36 months it gives. */
    private TablesUsed estateTables(EstateIncomeTaxRequest request) {
        return request.getTrustType() == EstateIncomeTaxRequest.TrustType.GRADUATED_RATE_ESTATE
                ? estateRulesUsed
                : TablesUsed.NONE;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return taxEngine.tablesUsed(year).plus(rulesUsed).plus(estateRulesUsed);
    }

    @Override
    public PersonalTaxEngine.ProvincialTrustSolverBounds solverBounds(Province province) {
        return taxEngine.trustSolverBounds(province);
    }
}
