package com.jagsits.financial.corporate.tax.specification;

import static com.jagsits.financial.common.specification.corporate.CorporateTaxArbitraries.shares;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.CorporateTaxArbitraries;
import com.jagsits.financial.common.specification.corporate.InvestmentIncomeModel;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import java.util.List;
import org.assertj.core.api.WithAssertions;

/** Group (3)'s properties, on the model; the engine joins them with its adapter. */
class InvestmentIncomePropertiesTest implements WithAssertions {
    /**
     * s. 129(1)(a): each part of the refund is a lesser of, so none is more than the account it comes from; all of it no
     * more than its two shares, each written to its dollar: 38 1/3% of line 465 (CC) and 38 1/3% of line 460 less 465
     * (DD, of which FF and II are the parts), and the eligible refund with II no more than ERDTOH.
     */
    @Property(tries = Tries.NORMAL)
    void aDividendRefundNeverExceedsItsRdtoh(@ForAll("investmentCases") InvestmentIncomeModel.Case c) {
        var lines = InvestmentIncomeModel.of(c);

        assertThat(lines.eligibleDividendRefund()).isLessThanOrEqualTo(lines.erdtoh());
        assertThat(lines.nonEligibleDividendRefund()).isLessThanOrEqualTo(lines.nerdtoh());
        assertThat(lines.eligibleDividendRefund().add(lines.additionalNonEligibleDividendRefund()))
                .isLessThanOrEqualTo(lines.erdtoh());
        var paid = lines.schedule3();
        BigDecimal eligibleShare = Amounts.line(InvestmentIncomeModel.PART_IV_RATE.of(paid.eligibleDividendsPaid()));
        BigDecimal nonEligibleShare = Amounts.line(InvestmentIncomeModel.PART_IV_RATE.of(
                paid.taxableDividendsPaid().subtract(paid.eligibleDividendsPaid())));
        assertThat(lines.dividendRefund()).isLessThanOrEqualTo(eligibleShare.add(nonEligibleShare));
    }

    /** s. 129(4.2): what goes to ERDTOH is part of the Part IV payable, never more. */
    @Property(tries = Tries.NORMAL)
    void partIVIsSplitNotDoubled(@ForAll("investmentCases") InvestmentIncomeModel.Case c) {
        var partIV = InvestmentIncomeModel.of(c).schedule3();

        assertThat(InvestmentIncomeModel.partIVForErdtoh(partIV)).isBetween(BigDecimal.ZERO, partIV.payable());
    }

    /** s. 186(1): another dividend received never lowers Part IV, nor more losses claimed raise it. */
    @Property(tries = Tries.NORMAL)
    void moreDividendsNeverLessPartIV(
            @ForAll("investmentCases") InvestmentIncomeModel.Case c, @ForAll("amounts") BigDecimal more) {
        var richer = c.toBuilder()
                .received(List.of(InvestmentIncomeModel.Received.builder()
                        .taxable(more)
                        .eligible(BigDecimal.ZERO)
                        .build()))
                .build();
        var poorer = c.toBuilder().received(List.of()).build();

        assertThat(InvestmentIncomeModel.of(richer).schedule3().payable())
                .isGreaterThanOrEqualTo(
                        InvestmentIncomeModel.of(poorer).schedule3().payable());
        assertThat(InvestmentIncomeModel.of(c.toBuilder()
                                .lossesClaimed(c.lossesClaimed().add(more))
                                .build())
                        .schedule3()
                        .payable())
                .isLessThanOrEqualTo(InvestmentIncomeModel.of(c).schedule3().payable());
    }

    @Provide
    Arbitrary<BigDecimal> amounts() {
        return CorporateTaxArbitraries.amounts();
    }

    @Provide
    Arbitrary<InvestmentIncomeModel.Case> investmentCases() {
        Arbitrary<InvestmentIncomeModel.ConnectedPayer> payers = Combinators.combine(
                        amounts(), shares(), shares(), shares(), shares())
                .as((paid, eligibleShare, ccShare, ffShare, iiShare) -> {
                    BigDecimal total = paid.add(BigDecimal.ONE);
                    BigDecimal eligible = total.multiply(eligibleShare);
                    BigDecimal cc = new BigDecimal("0.38").multiply(eligible).multiply(ccShare);
                    BigDecimal nonEligible = total.subtract(eligible);
                    BigDecimal ff = new BigDecimal("0.38").multiply(nonEligible).multiply(ffShare);
                    BigDecimal ii = new BigDecimal("0.38")
                            .multiply(nonEligible)
                            .subtract(ff)
                            .multiply(iiShare);
                    return InvestmentIncomeModel.ConnectedPayer.builder()
                            .taxableDividendsPaid(total)
                            .eligibleDividendsPaid(eligible)
                            .eligibleDividendRefund(cc)
                            .nonEligibleDividendRefund(ff)
                            .additionalNonEligibleDividendRefund(ii)
                            .build();
                });
        Arbitrary<InvestmentIncomeModel.Received> received = Combinators.combine(
                        amounts(), shares(), payers.injectNull(0.5))
                .as((taxable, eligibleShare, payer) -> {
                    BigDecimal amount = payer == null ? taxable : taxable.min(payer.taxableDividendsPaid());
                    return InvestmentIncomeModel.Received.builder()
                            .taxable(amount)
                            .eligible(amount.multiply(eligibleShare))
                            .payer(payer)
                            .build();
                });
        return Combinators.combine(
                        Combinators.combine(amounts(), amounts(), amounts(), amounts(), shares())
                                .as(List::of),
                        received.list().ofMaxSize(3),
                        Combinators.combine(amounts(), amounts(), shares(), amounts(), amounts())
                                .as(List::of),
                        Combinators.combine(amounts(), amounts(), amounts(), amounts())
                                .as(List::of))
                .as((income, dividends, paid, prior) -> InvestmentIncomeModel.Case.builder()
                        .taxableIncome(income.get(0))
                        .smallBusinessIncome(income.get(1).min(income.get(0)))
                        .aggregateInvestmentIncome(income.get(2))
                        .foreignInvestmentIncome(income.get(2).multiply(income.get(4)))
                        .foreignNonBusinessIncomeTaxCredit(
                                income.get(2).multiply(income.get(4)).multiply(new BigDecimal("0.15")))
                        .partITax(income.get(3))
                        .received(dividends)
                        .lossesClaimed(paid.get(3))
                        .taxableDividendsPaid(paid.get(0))
                        .eligibleDividendsPaid(paid.get(0).multiply(paid.get(2)))
                        .erdtohPrior(prior.get(0))
                        .eligibleRefundPrior(prior.get(1).min(prior.get(0)))
                        .nerdtohPrior(prior.get(2))
                        .nonEligibleRefundPrior(prior.get(3).min(prior.get(2)))
                        .build());
    }
}
