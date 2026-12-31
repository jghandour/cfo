package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import lombok.Builder;

/**
 * Schedule 7: aggregate investment income (ITA s. 129(4); T2 line 440), adjusted aggregate investment income (s.
 * 125(7)), foreign investment income (s. 129(4); T2 line 445) and the income eligible for the small business
 * deduction (s. 125(1)(a); T2 line 400). No partnership.
 */
public final class Schedule7 {

    private Schedule7() {}

    @Form("SCHEDULE_7")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("002") BigDecimal taxableCapitalGains,
            @Line("012") BigDecimal allowableCapitalLosses,
            @Line("022") BigDecimal netCapitalLossesClaimed,
            @Line("B") BigDecimal netGains,
            @Line("032") BigDecimal propertyIncome,
            @Line("062") BigDecimal taxableDividendsDeductible,
            @Line("D") BigDecimal netPropertyIncome,
            @Line("E") BigDecimal gainsAndPropertyIncome,
            @Line("082") BigDecimal propertyLosses,
            @Line("092") BigDecimal aggregateInvestmentIncome,
            @Line("705") BigDecimal adjustedTaxableCapitalGains,
            @Line("710") BigDecimal adjustedAllowableCapitalLosses,
            @Line("F") BigDecimal adjustedNetGains,
            @Line("715") BigDecimal adjustedPropertyIncome,
            @Line("730") BigDecimal connectedDividends,
            @Line("H") BigDecimal adjustedNetPropertyIncome,
            @Line("I") BigDecimal adjustedGainsAndPropertyIncome,
            @Line("740") BigDecimal adjustedPropertyLosses,
            @Line("745") BigDecimal adjustedAggregateInvestmentIncome,
            @Line("019") BigDecimal foreignPropertyIncome,
            @Line("079") BigDecimal foreignInvestmentIncome,
            @Line("520") BigDecimal personalServicesBusinessIncome,
            @Line("540") BigDecimal incomeFromAssociatedNonCcpcCorporations,
            @Line("615") BigDecimal incomeFromHeldPrivateCorporations,
            @Line("625") BigDecimal specifiedCorporateIncome,
            @Line("DD") BigDecimal incomeEligible) {

        public Lines {
            requireNonNull(aggregateInvestmentIncome);
            requireNonNull(adjustedAggregateInvestmentIncome);
            requireNonNull(foreignInvestmentIncome);
            requireNonNull(incomeFromAssociatedNonCcpcCorporations);
            requireNonNull(incomeEligible);
        }
    }

    /**
     * Line DD is s. 125(1)(a)'s amount by its sources: active business income (plus s. 129(6) deemed active business
     * income and any net active business loss on clause (1)(a)(i)(C) rows, excluding positive (C) net income on line
     * 540), less the income from held private corporations (clause (a)(i)(B)), plus specified corporate income (subpara.
     * (a)(ii.1)), less active business losses. Part 6 reaches it by subtracting the other sources from net income
     * instead, which comes out higher where s. 3 makes a loss year's income nil; there line 405 is nil, so the
     * deduction is the same.
     */
    public static Lines of(CorporateTaxCase c, Schedule1.Lines schedule1, TaxableIncome.Lines taxableIncome) {
        var sources = schedule1.sources();
        BigDecimal dEligible = associatedNet(c, false);
        BigDecimal dC = associatedNet(c, true);
        BigDecimal adjustedInterest = sources.interestIncome().subtract(dEligible.add(dC));
        BigDecimal adjustedPropertyIncomes = sources.propertyIncome()
                .subtract(Amounts.nil(sources.interestIncome()))
                .add(Amounts.nil(adjustedInterest));
        BigDecimal adjustedPropertyLosses = sources.propertyLosses()
                .subtract(Amounts.nil(sources.interestIncome().negate()))
                .add(Amounts.nil(adjustedInterest.negate()));
        BigDecimal taxableCapitalGains = Amounts.line(sources.taxableCapitalGains());
        BigDecimal allowableCapitalLosses = Amounts.line(sources.allowableCapitalLosses());
        BigDecimal netGains =
                Amounts.excess(taxableCapitalGains, allowableCapitalLosses.add(taxableIncome.netCapitalLosses()));
        BigDecimal propertyIncome = Amounts.line(adjustedPropertyIncomes);
        BigDecimal taxableDividends = taxableIncome.taxableDividendsDeductible();
        BigDecimal propertyLosses = Amounts.line(adjustedPropertyLosses);
        BigDecimal netPropertyIncome = propertyIncome.subtract(taxableDividends);
        BigDecimal gainsAndPropertyIncome = netGains.add(netPropertyIncome);
        BigDecimal adjusted = Schedule6.ratedWithoutActiveAssets(c);
        BigDecimal adjustedGains = Amounts.line(Amounts.nil(adjusted));
        BigDecimal adjustedLosses = Amounts.line(Amounts.nil(adjusted.negate()));
        BigDecimal adjustedNetGains = Amounts.excess(adjustedGains, adjustedLosses);
        BigDecimal adjustedPropertyIncome = Amounts.line(adjustedPropertyIncomes.add(sources.policyIncome()));
        BigDecimal connectedDividends = Amounts.line(sources.connectedDividends());
        BigDecimal adjustedNetPropertyIncome = adjustedPropertyIncome.subtract(connectedDividends);
        BigDecimal adjustedGainsAndPropertyIncome = adjustedNetGains.add(adjustedNetPropertyIncome);
        boolean personalServices = sources.personalServicesBusiness();
        BigDecimal ownBusiness = personalServices ? BigDecimal.ZERO : sources.businessIncome();
        BigDecimal fromHeldCorporations =
                Amounts.line(c.association().incomeFromHeldPrivateCorporations().min(Amounts.nil(ownBusiness)));
        BigDecimal specifiedCorporateIncome =
                fromHeldCorporations.min(Amounts.line(c.association().businessLimitAssignedToIt()));
        BigDecimal fromNonCcpc = Amounts.line(Amounts.nil(dC));
        BigDecimal foreignPropertyIncome = Amounts.line(sources.foreignPropertyIncome());
        return Lines.builder()
                .taxableCapitalGains(taxableCapitalGains)
                .allowableCapitalLosses(allowableCapitalLosses)
                .netCapitalLossesClaimed(taxableIncome.netCapitalLosses())
                .netGains(netGains)
                .propertyIncome(propertyIncome)
                .taxableDividendsDeductible(taxableDividends)
                .netPropertyIncome(netPropertyIncome)
                .gainsAndPropertyIncome(gainsAndPropertyIncome)
                .propertyLosses(propertyLosses)
                .aggregateInvestmentIncome(Amounts.excess(gainsAndPropertyIncome, propertyLosses))
                .adjustedTaxableCapitalGains(adjustedGains)
                .adjustedAllowableCapitalLosses(adjustedLosses)
                .adjustedNetGains(adjustedNetGains)
                .adjustedPropertyIncome(adjustedPropertyIncome)
                .connectedDividends(connectedDividends)
                .adjustedNetPropertyIncome(adjustedNetPropertyIncome)
                .adjustedGainsAndPropertyIncome(adjustedGainsAndPropertyIncome)
                .adjustedPropertyLosses(propertyLosses)
                .adjustedAggregateInvestmentIncome(Amounts.excess(adjustedGainsAndPropertyIncome, propertyLosses))
                .foreignPropertyIncome(foreignPropertyIncome)
                .foreignInvestmentIncome(foreignPropertyIncome)
                .personalServicesBusinessIncome(
                        Amounts.line((personalServices ? Amounts.nil(sources.businessIncome()) : BigDecimal.ZERO)
                                .add(sources.policyIncome())))
                .incomeFromAssociatedNonCcpcCorporations(fromNonCcpc)
                .incomeFromHeldPrivateCorporations(fromHeldCorporations)
                .specifiedCorporateIncome(specifiedCorporateIncome)
                .incomeEligible(Amounts.line(Amounts.nil(ownBusiness
                        .add(dEligible)
                        .add(dC.min(BigDecimal.ZERO))
                        .subtract(fromHeldCorporations.subtract(specifiedCorporateIncome)))))
                .build();
    }

    private static BigDecimal associatedNet(CorporateTaxCase c, boolean clauseC) {
        return Amounts.sum(c.fromAssociatedCorporations().stream()
                .filter(row -> row.payerNotACcpcOrElected() == clauseC)
                .map(row -> row.deductiblePortion().subtract(row.expenses()))
                .toList());
    }
}
