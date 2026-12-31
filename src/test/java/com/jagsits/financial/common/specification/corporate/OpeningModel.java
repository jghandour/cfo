package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.util.List;
import lombok.Builder;

/**
 * What next year's return opens with from this one, each the law's amount at this year's end: the general rate income
 * pool (s. 89(1), Schedule 53 line 590) and what next year's takes off it (G: this year's eligible dividends less the
 * excessive designation, s. 185.1(2)(a)); each refundable dividend tax on hand at the year's end (s. 129(4), T2 lines
 * 530 and 545) and this year's refund from each, which next year's takes off; the capital dividend account and its
 * gains, capital dividends received and insurance parts and the capital dividends payable it takes off (s. 89(1)
 * "capital dividend account" (a), (b), (d)); this year's adjusted aggregate investment
 * income (s. 125(7), next year's s. 125(5.1)(b)); the losses (s. 111(1)(a), (b), (8)) and gifts (s. 110.1(1)(a)) carried
 * forward, the non-capital losses and gifts by the year each arose in (each expires by its own year); this year's Part
 * I and provincial tax (next year's first instalment base, Reg. 5301(1)); and its taxable income, business limit (s.
 * 248(1) "business limit": s. 125's, after the reductions and what it assigns, line 428) and small business deduction
 * (next year's balance-due day and s. 157(1.2)).
 *
 * @param netCapitalLosses the net capital losses carried forward, each loss year's at its own inclusion rate (Schedule
 *                         4's line 280 in full, each part at its rate: s. 111(8) "net capital loss")
 */
@Form("OPENING")
@Builder(toBuilder = true)
public record OpeningModel(
        @Line("GRIP") BigDecimal grip,
        @Line("ELIGIBLE_DIVIDENDS_OFF_GRIP") BigDecimal eligibleDividendsOffGrip,
        @Line("ERDTOH") BigDecimal erdtoh,
        @Line("NERDTOH") BigDecimal nerdtoh,
        @Line("REFUND_ERDTOH") BigDecimal refundFromErdtoh,
        @Line("REFUND_NERDTOH") BigDecimal refundFromNerdtoh,
        @Line("CDA") BigDecimal cda,
        @Line("CDA_NET_GAINS") BigDecimal cdaNetGains,
        @Line("CDA_LIFE_INSURANCE") BigDecimal cdaLifeInsurance,
        @Line("CDA_CAPITAL_DIVIDENDS_RECEIVED") BigDecimal cdaCapitalDividendsReceived,
        @Line("CDA_CAPITAL_DIVIDENDS_PAID") BigDecimal cdaCapitalDividendsPaid,
        @Line("AAII") BigDecimal adjustedAggregateInvestmentIncome,
        @Line("NET_CAPITAL_LOSSES") BigDecimal netCapitalLosses,
        @Line("NON_CAPITAL_LOSSES") BigDecimal nonCapitalLosses,
        @Line("FEDERAL_TAX") BigDecimal federalTax,
        @Line("PROVINCIAL_TAX") BigDecimal provincialTax,
        @Line("TAXABLE_INCOME") BigDecimal taxableIncome,
        @Line("BUSINESS_LIMIT") BigDecimal businessLimit,
        @Line("SMALL_BUSINESS_DEDUCTION_CLAIMED") BigDecimal smallBusinessDeductionClaimed,
        List<CorporateTaxCase.ByYear> nonCapitalLossesByYear,
        List<CorporateTaxCase.ByYear> giftsByYear) {

    /** Until the return it's read from is worked ({@link CorporateTaxModel#file}). */
    public static final OpeningModel NONE = new OpeningModel(
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            List.of(),
            List.of());

    public OpeningModel {
        requireNonNull(grip);
        nonCapitalLossesByYear = List.copyOf(nonCapitalLossesByYear);
        giftsByYear = List.copyOf(giftsByYear);
    }

    public static OpeningModel of(T2 t2) {
        var refunds = t2.refundableDividendTax();
        var cda = t2.schedule89();
        var schedule55 = t2.schedule55();
        return OpeningModel.builder()
                .grip(t2.schedule53().grip())
                .eligibleDividendsOffGrip(schedule55.eligibleDividendsOffGrip())
                .erdtoh(refunds.erdtoh())
                .nerdtoh(refunds.nerdtoh())
                .refundFromErdtoh(refunds.eligibleDividendRefund().add(refunds.additionalNonEligibleDividendRefund()))
                .refundFromNerdtoh(refunds.nonEligibleDividendRefund())
                // The account as its parts are written, at the cent: s. 83(2) and s. 184(2) measure a dividend against
                // it, not against line 430's dollar.
                .cda(parts(cda.closing()))
                .cdaNetGains(cda.closing().writtenNetGains())
                .cdaLifeInsurance(cda.closing().netInsuranceProceeds())
                .cdaCapitalDividendsReceived(cda.closing().capitalDividendsReceived())
                .cdaCapitalDividendsPaid(cda.closing().capitalDividendsPaid())
                .adjustedAggregateInvestmentIncome(t2.schedule7().adjustedAggregateInvestmentIncome())
                .netCapitalLosses(Amounts.sum(t2.schedule4().netCapitalLossesClosing().stream()
                        .map(NetCapitalLosses.Balance::amount)
                        .toList()))
                .nonCapitalLosses(t2.schedule4().nonCapitalClosing())
                .federalTax(t2.partI().partITax())
                .provincialTax(t2.provincial().tax())
                .taxableIncome(t2.taxableIncome().taxableIncome())
                .businessLimit(t2.smallBusinessDeduction().businessLimitAfterAssignment())
                .smallBusinessDeductionClaimed(
                        t2.smallBusinessDeduction().smallBusinessDeduction().signum() > 0
                                ? BigDecimal.ONE
                                : BigDecimal.ZERO)
                .nonCapitalLossesByYear(t2.schedule4().nonCapitalCarriedForward())
                .giftsByYear(t2.schedule2().carriedForward())
                .build();
    }

    /**
     * The account's parts at the year's end before its own nil (line 430 is "the amount, if any"): (a) and (d) each nil
     * at least, with (b), less (e)'s capital dividends. Below nil where a later loss took (a) under what was paid out
     * of it, which next year's additions make up first, so the opening carries it as it is.
     */
    private static BigDecimal parts(CapitalDividendAccountModel.Components c) {
        return Amounts.nil(c.writtenNetGains())
                .add(c.capitalDividendsReceived())
                .add(Amounts.nil(c.netInsuranceProceeds()))
                .subtract(c.capitalDividendsPaid());
    }
}
