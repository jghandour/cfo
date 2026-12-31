package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.calculate;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.deceased;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.holdingOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.lossCarriedBack;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.opening;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.sharesAtDeath;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.windingUp;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.AtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distribution;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distributions;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Estate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding.Pipeline;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Post-mortem pipeline worked examples from ITA ss. 70(5), 84.1, 88(1), 84(2), 40(3.3)–(3.61), 112(3.2), and 164(6):
 * optimal note split with outlays and {@code MOST_TO_HEIRS} vs {@code cheapest}, {@code distributedOnWindingUp}
 * (s. 84(2)), given pipeline distributions, s. 84.1(2)(a.1) hard-cost grind and PUC reduction, s. 88(1)(a)/(d) in-kind
 * bump with same-day s. 88(1.1) loss timing, and sale in an earlier estate taxation year than closing.
 */
class SharesAtDeathPipelineWorkedExamplesTest implements WithAssertions {

    private static final PersonId P1 = PersonId.of("p1");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId NEWCO = CorporationId.of("newco");

    private static SharesAtDeathRequest.SharesAtDeathRequestBuilder alexWithOpCo(String dateOfDeath) {
        return sharesAtDeath(deceased("p1", "Alex", 80, dateOfDeath)
                .otherIncome(money("300000"))
                .build());
    }

    private static CorporateTaxYear opcoCash100k() {
        return windingUp("opco", "OpCo", "100000", "100")
                .taxYearEnd(day("2026-12-31"))
                .build();
    }

    private static Holding.HoldingBuilder p1OpCoHolding() {
        return holdingOf("p1", "opco").sharesAdjustedCostBase(money("100"));
    }

    private static SharesAtDeath.Holding holding(SharesAtDeath response) {
        return requireNonNull(
                requireNonNull(response.deceased().get(P1)).holdings().get(OPCO));
    }

    private static SharesAtDeath.Holding.Pipeline pipelineResult(SharesAtDeath response) {
        return requireNonNull(holding(response).pipeline());
    }

    /**
     * Alex ($300,000 other income) dies June 15, 2026 owning all of OpCo ($100,000 cash, $100 PUC, $100 ACB), with
     * $2,000 pipeline outlays and both {@code way} and {@code note} omitted. Death gain $99,900; {@code hardCost} E =
     * $100,000, {@code paidUpCapitalDeducted} = $0, {@code payoutToEstate} = $98,000. {@code PIPELINE} has the lowest
     * {@code taxOnShares} ({@code cheapest = PIPELINE}), but {@code LOSS_CARRY_BACK} leaves more after the $2,000
     * outlays so {@code MOST_TO_HEIRS} chooses {@code way = LOSS_CARRY_BACK}. The default T3 year ends June 14, 2027
     * (2027 tables, regression {@code note = $6,306.14}, {@code capitalLossesTransferred = $95,693.86}).
     */
    @Test
    void optimalNoteSplitAndOutlaysMakePipelineCheapestButLossCarryBackLeavesMore() {
        var response = calculate(alexWithOpCo("2026-06-15")
                .corporations(List.of(opcoCash100k()))
                .holdings(List.of(p1OpCoHolding()
                        .pipeline(Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .outlaysAndExpenses(money("2000"))
                                .build())
                        .build())));

        var deceased = requireNonNull(response.deceased().get(P1));
        assertThat(deceased.capitalGain()).isEqualTo(money("99900"));
        assertThat(deceased.cheapest()).isEqualTo(Way.PIPELINE);
        assertThat(deceased.way()).isEqualTo(Way.LOSS_CARRY_BACK);
        var pipe = pipelineResult(response);
        assertThat(pipe.hardCost()).isEqualTo(money("100000"));
        assertThat(pipe.paidUpCapitalDeducted()).isEqualTo(money("0"));
        assertThat(pipe.payoutToEstate()).isEqualTo(money("98000"));
        assertThat(pipe.note()).isEqualTo(money("6306.14"));
        var pipeOutcome = requireNonNull(deceased.pipeline());
        assertThat(pipeOutcome.capitalLossesTransferred()).isEqualTo(money("95693.86"));
        assertThat(pipeOutcome.estateDisposition().outlaysAndExpenses()).isEqualTo(money("2000"));
    }

    /**
     * {@code distributedOnWindingUp = true} with $40,000 opening CDA, $50,000 note, $100 NewCo PUC: s. 84.1 leaves
     * {@code paidUpCapitalDeducted = $0} and NewCo shares ACB = $50,000; s. 84(2) treats all $100,000 as wind-up
     * distributions ($100 PUC, $40,000 capital dividend, $59,900 non-eligible dividend, {@code noteRepaid = $50,000}
     * not double-counted). NewCo share loss $49,900 has {@code stopLossReduction = min($40,000, max(0, $49,900 −
     * $59,900)) = $0}, so all $49,900 carries back under s. 164(6)(c).
     */
    @Test
    void distributedOnWindingUpTaxesFullDistributionUnderSection84_2() {
        var response = calculate(alexWithOpCo("2026-06-15")
                .corporations(List.of(windingUp("opco", "OpCo", "100000", "100")
                        .taxYearEnd(day("2026-12-31"))
                        .opening(opening("40000", "0"))
                        .build()))
                .holdings(List.of(p1OpCoHolding()
                        .way(Way.PIPELINE)
                        .pipeline(Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(true)
                                .note(money("50000"))
                                .paidUpCapital(money("100"))
                                .build())
                        .build())));

        var pipe = pipelineResult(response);
        assertThat(pipe.hardCost()).isEqualTo(money("100000"));
        assertThat(pipe.paidUpCapitalDeducted()).isEqualTo(money("0"));
        assertThat(pipe.noteRepaid()).isEqualTo(money("50000"));
        assertThat(pipe.payoutToEstate()).isEqualTo(money("100000"));
        var paid = requireNonNull(holding(response).paid());
        assertThat(paid.paidUpCapital()).isEqualTo(money("100"));
        assertThat(paid.capital()).isEqualTo(money("40000"));
        assertThat(paid.nonEligible()).isEqualTo(money("59900"));
        var outcome = requireNonNull(requireNonNull(response.deceased().get(P1)).pipeline());
        assertThat(outcome.estateDisposition().stopLossReduction()).isEqualTo(money("0"));
        assertThat(outcome.capitalLossesTransferred()).isEqualTo(money("49900"));
    }

    /**
     * Given {@code distributions.pipeline} ($100 PUC, $40,000 non-eligible = $40,100 paid vs NewCo's own $50,000):
     * NewCo has nil RDTOH so {@code dividendRefundForgone = $0} and settlement leaves $40,100 paid as given; estate
     * loss $50,000 − $100 = $49,900 carries back in full, and {@code paidToEstate = $50,000 + $40,100 = $90,100}.
     */
    @Test
    void givenPipelineDistributionsKeepUndistributedCashOutOfPayout() {
        var response = calculate(alexWithOpCo("2026-06-15")
                .corporations(List.of(opcoCash100k()))
                .holdings(List.of(p1OpCoHolding()
                        .way(Way.PIPELINE)
                        .pipeline(Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .note(money("50000"))
                                .paidUpCapital(money("100"))
                                .build())
                        .distributions(Distributions.builder()
                                .pipeline(Distribution.builder()
                                        .paidUpCapital(money("100"))
                                        .capital(money("0"))
                                        .eligible(money("0"))
                                        .nonEligible(money("40000"))
                                        .build())
                                .build())
                        .build())));

        var pipe = pipelineResult(response);
        assertThat(pipe.noteRepaid()).isEqualTo(money("50000"));
        assertThat(pipe.paidToEstate()).isEqualTo(money("90100"));
        assertThat(holding(response).dividendRefundForgone()).isEqualTo(money("0"));
        var outcome = requireNonNull(requireNonNull(response.deceased().get(P1)).pipeline());
        assertThat(outcome.capitalLossesTransferred()).isEqualTo(money("49900"));
    }

    /**
     * Hard-cost grind (s. 84.1(2)(a.1)) and PUC reduction (s. 84.1(1)(a)): $25,000 V-day excess + $15,000 CGE claimed
     * grind ACB to $60,000 ({@code hardCost} E = $60,000). With D = $50,000 and A = $50,000 (OBCA s. 24(4) limit), B =
     * $60,000 − $50,000 = $10,000 and F = $50,000 − $10,000 = $40,000 ({@code paidUpCapitalDeducted}), leaving NewCo
     * PUC = $10,000. NewCo distributes $10,000 PUC + $40,000 non-eligible dividend; estate loss $40,000 carries back.
     */
    @Test
    void hardCostGrindReducesNewCoPaidUpCapitalUnderSection84_1() {
        var response = calculate(alexWithOpCo("2026-06-15")
                .corporations(List.of(opcoCash100k()))
                .holdings(List.of(p1OpCoHolding()
                        .way(Way.PIPELINE)
                        .pipeline(Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .valuationDayExcess(money("25000"))
                                .capitalGainsDeductionClaimed(money("15000"))
                                .paidUpCapital(money("50000"))
                                .note(money("50000"))
                                .build())
                        .build())));

        var pipe = pipelineResult(response);
        assertThat(pipe.adjustedCostBase()).isEqualTo(money("60000"));
        assertThat(pipe.hardCost()).isEqualTo(money("60000"));
        assertThat(pipe.paidUpCapitalDeducted()).isEqualTo(money("40000"));
        var paid = requireNonNull(holding(response).paid());
        assertThat(paid.paidUpCapital()).isEqualTo(money("10000"));
        assertThat(paid.nonEligible()).isEqualTo(money("40000"));
        var outcome = requireNonNull(requireNonNull(response.deceased().get(P1)).pipeline());
        assertThat(outcome.capitalLossesTransferred()).isEqualTo(money("40000"));
    }

    /**
     * In-kind s. 88(1)(a)/(d) bump and same-day s. 88(1.1) loss timing: OpCo holds $100,000 investments (ACB $20,000,
     * PUC $100) and $5,000 opening non-capital loss. Death FMV (from {@code atDeath}) is $92,200 (gain $92,100), so
     * {@code hardCost} = $92,200; note $90,000 leaves NewCo shares ACB $2,200. Bump raises NewCo investments ACB by
     * $72,200 to $92,200; NewCo sells for $100,000 ($7,800 gain, $3,900 CDA; OpCo's $5,000 loss passes unapplied on
     * same-day wind-up under s. 88(1.1)), pays $761 net corporate tax, leaving $99,239 cash ($90,000 note + $3,900
     * capital + $5,339 non-eligible dividend). Estate 2027 GRE T3 tax $493.25; $2,200 loss carries back in full
     * (stop-loss $0); {@code finalReturnTax = $24,061.55}, {@code taxOnShares = $24,554.80}, {@code toHeirs =
     * $74,684.20}.
     */
    @Test
    void inKindBumpRaisesNewCoBasisAndSameDayWindUpLeavesOpCoLossUnapplied() {
        var opcoAtDeath = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(day("2026-12-31"))
                .windUp(WindUpYear.builder()
                        .investments(money("100000"))
                        .investmentsCostBase(money("20000"))
                        .paidUpCapital(money("100"))
                        .build())
                .build();
        var response = calculate(alexWithOpCo("2026-06-15")
                .windUpYear(Year.of(2027))
                .estates(List.of(Estate.builder()
                        .deceasedId(P1)
                        .taxYearEnd(day("2027-06-14"))
                        .build()))
                .atDeath(AtDeath.builder()
                        .windUpYear(Year.of(2026))
                        .corporations(List.of(opcoAtDeath))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(day("2027-06-01"))
                        .opening(Opening.builder()
                                .nonCapitalLosses(money("5000"))
                                .build())
                        .windUp(WindUpYear.builder()
                                .investments(money("100000"))
                                .investmentsCostBase(money("20000"))
                                .paidUpCapital(money("100"))
                                .build())
                        .build()))
                .holdings(List.of(p1OpCoHolding()
                        .way(Way.PIPELINE)
                        .pipeline(Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .propertyDistributed(true)
                                .note(money("90000"))
                                .build())
                        .build())));

        assertThat(holding(response).proceedsOfDisposition()).isEqualTo(money("92200"));
        assertThat(pipelineResult(response).payoutToEstate()).isEqualTo(money("99239"));
        var paid = requireNonNull(holding(response).paid());
        assertThat(paid.capital()).isEqualTo(money("3900"));
        assertThat(paid.nonEligible()).isEqualTo(money("5339"));
        var outcome = requireNonNull(requireNonNull(response.deceased().get(P1)).pipeline());
        assertThat(outcome.capitalLossesTransferred()).isEqualTo(money("2200"));
        assertThat(outcome.estateTax()).isEqualTo(money("493.25"));
        assertThat(outcome.taxOnShares()).isEqualTo(money("24554.80"));
        assertThat(outcome.toHeirs()).isEqualTo(money("74684.20"));
    }

    /**
     * Sale to NewCo in an earlier estate taxation year (ending Jan 14, 2027) than the closing (June 30, 2027, in year
     * ending Dec 31, 2027) with $2,000 outlays and $1,500 {@code lossCarriedBack}: {@code saleDisposition} carries the
     * −$2,000 loss (s. 40(1), 40(3.3)/(3.4)); $1,500 is elected from the sale's year ({@code
     * saleCapitalLossesTransferred = $1,500}, s. 40(3.61)), and the remaining $500 is released at closing (s.
     * 40(3.4)(b)(i), 40(3.5)(c)(ii)) as the closing year's −$500 capital loss. Final return tax on $98,400 gain is
     * $26,336.56, estate tax $0, {@code toHeirs = $100,000 − $2,000 − $26,336.56 = $71,663.44}.
     */
    @Test
    void saleInEarlierEstateYearSplitsCarriedBackAndReleasedOutlaysLoss() {
        var response = calculate(alexWithOpCo("2026-01-15")
                .windUpYear(Year.of(2027))
                .corporations(List.of(windingUp("opco", "OpCo", "100000", "100")
                        .taxYearEnd(day("2027-06-30"))
                        .build()))
                .holdings(List.of(p1OpCoHolding()
                        .way(Way.PIPELINE)
                        .pipeline(Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .note(money("100000"))
                                .propertyDistributed(false)
                                .outlaysAndExpenses(money("2000"))
                                .build())
                        .build()))
                .estates(List.of(lossCarriedBack("p1", "1500"))));

        var outcome = requireNonNull(requireNonNull(response.deceased().get(P1)).pipeline());
        var sale = requireNonNull(outcome.saleDisposition());
        assertThat(sale.proceedsOfDisposition()).isEqualTo(money("100000"));
        assertThat(sale.adjustedCostBase()).isEqualTo(money("100000"));
        assertThat(sale.outlaysAndExpenses()).isEqualTo(money("2000"));
        assertThat(sale.capitalGain()).isEqualTo(money("-2000"));
        assertThat(outcome.saleCapitalLossesTransferred()).isEqualTo(money("1500"));
        assertThat(outcome.capitalLossesTransferred()).isEqualTo(money("1500"));
        assertThat(outcome.estateDisposition().outlaysAndExpenses()).isEqualTo(money("500"));
        assertThat(outcome.estateDisposition().capitalGain()).isEqualTo(money("-500"));
        assertThat(outcome.estateTax()).isEqualTo(money("0"));
        assertThat(outcome.taxOnShares()).isEqualTo(money("26336.56"));
        assertThat(outcome.toHeirs()).isEqualTo(money("71663.44"));
    }
}
