package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.notional;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Optimum;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CarryBack;
import com.jagsits.financial.corporate.tax.Claims;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxElections;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.PayerYear;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.TaxableDividendReceived;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Asking;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.CapitalDividendFound;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.CapitalDividendSearcher;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.ClassPart;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Filed;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Filing;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Held;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.LevelledOutcome;
import com.jagsits.financial.estate.FinalReturnsFiler.FinalReturnFiling;
import com.jagsits.financial.estate.PayoutSplit.PayoutHolder;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distribution;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distributions;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Estate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FinalReturnElections;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaim;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.LifeInsurancePolicy;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OutsideAssociate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Redemption;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SubsidiaryWoundUp;
import com.jagsits.financial.estate.SharesAtDeathCalculator.WindUpElections;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Pure JUnit branch coverage for the shares-at-death core orchestration and helper classes without Spring.
 */
class SharesAtDeathCoreOrchestrationTest implements WithAssertions {

    private static final Year Y2026 = Year.of(2026);
    private static final LocalDate DEATH = LocalDate.parse("2026-06-30");
    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId LIVING = PersonId.of("living");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OTHER_CORP = CorporationId.of("other");
    private static final CorporationId NEWCO = CorporationId.of("newco");
    private static final ShareClassId COMMON = ShareClassId.of("common");
    private static final ShareClassId PREF = ShareClassId.of("pref");

    @Test
    void estateReturnsTriedAndOtherIncomeTax() {
        var corp = corp(OPCO, 20_000, 0);
        var request = singleRequest(person(ALEX, 70, DEATH, 50_000), corp, holding(ALEX, OPCO, 0, Way.DOUBLE_TAX))
                .withEstates(List.of(Estate.builder()
                        .deceasedId(ALEX)
                        .eligibleDividends(Money.of(100_000))
                        .build()));
        var withoutShares = PersonalTaxEngineTestUtils.calculator().calculate(request.getFinalReturns());

        var askingPure = new Asking();
        var pureReturns = new EstateReturns(
                runContext(request, askingPure, false),
                EstateIncomeTaxTestUtils.CALCULATOR,
                InflationIndex.of(Y2026, Rate.ZERO));
        var t3Req = pureReturns.estateReturnRequest(ALEX, Province.DEFAULT, List.of(), Money.ZERO, withoutShares);
        var first = pureReturns.estateReturnTried(t3Req);
        assertThat(askingPure.estateReturnsCache).containsKey(t3Req);
        assertThat(pureReturns.estateReturnTried(t3Req)).isSameAs(first);
        assertThat(pureReturns.otherIncomeTax(ALEX, Province.DEFAULT, withoutShares))
                .isGreaterThanOrEqualTo(Money.ZERO);
        assertThat(askingPure.otherIncomeTaxCache).containsKey(ALEX);

        var askingChoosing = new Asking();
        var choosingReturns = new EstateReturns(
                runContext(request, askingChoosing, true),
                EstateIncomeTaxTestUtils.CALCULATOR,
                InflationIndex.of(Y2026, Rate.ZERO));
        choosingReturns.estateReturnTried(t3Req);
        assertThat(askingChoosing.estateReturnsCache).isEmpty();

        var nonEligibleReq = request.withEstates(List.of(Estate.builder()
                .deceasedId(ALEX)
                .nonEligibleDividends(Money.of(50_000))
                .build()));
        var nonEligibleAsking = new Asking();
        var nonEligibleReturns = new EstateReturns(
                runContext(nonEligibleReq, nonEligibleAsking, false),
                EstateIncomeTaxTestUtils.CALCULATOR,
                InflationIndex.of(Y2026, Rate.ZERO));
        assertThat(nonEligibleReturns.otherIncomeTax(ALEX, Province.DEFAULT, withoutShares))
                .isGreaterThan(Money.ZERO);

        var nilReq =
                request.withEstates(List.of(Estate.builder().deceasedId(ALEX).build()));
        var nilAsking = new Asking();
        var nilReturns = new EstateReturns(
                runContext(nilReq, nilAsking, false),
                EstateIncomeTaxTestUtils.CALCULATOR,
                InflationIndex.of(Y2026, Rate.ZERO));
        assertThat(nilReturns.otherIncomeTax(ALEX, Province.DEFAULT, withoutShares))
                .isEqualTo(Money.ZERO);
        assertThat(nilAsking.otherIncomeTaxCache).isEmpty();
    }

    @Test
    void payoutSplitErrorsListsEveryAndOutsideShare() {
        var classedCorp = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(Money.of(10_000))
                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                .id(COMMON)
                                .issuedShares(BigDecimal.valueOf(100))
                                .build()))
                        .otherShareholders(List.of(
                                WindUpYear.OtherShareholder.builder()
                                        .holderId(ALEX)
                                        .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                        .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                .shareClassId(COMMON)
                                                .shares(BigDecimal.valueOf(50))
                                                .build()))
                                        .build(),
                                WindUpYear.OtherShareholder.builder()
                                        .holderId(SAM)
                                        .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                        .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                .shareClassId(COMMON)
                                                .shares(BigDecimal.valueOf(50))
                                                .build()))
                                        .build()))
                        .build())
                .build();
        var whole = corporateTax(classedCorp).getWindUp();
        assertThat(whole.shareClasses()).isNotEmpty();

        var otherUnlisted = OtherHolding.builder()
                .corporationId(OPCO)
                .payoutShare(Rate.of("0.5"))
                .build();
        var reqEmptyOtherHolder = SharesAtDeathRequest.builder()
                .year(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 0)))
                .corporations(List.of(classedCorp))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.DOUBLE_TAX).withPayoutShare(Rate.of("0.5"))))
                .otherHoldings(List.of(otherUnlisted))
                .build();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> PayoutHolder.of(reqEmptyOtherHolder, holding(SAM, OPCO, 0, Way.DOUBLE_TAX)));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> PayoutHolder.of(
                        reqEmptyOtherHolder, otherUnlisted.toBuilder().build()));
        assertThat(PayoutSplit.payout(reqEmptyOtherHolder, OPCO, whole)).containsKey(PayoutHolder.OUTSIDE);

        var reqNotListed = SharesAtDeathRequest.builder()
                .year(Y2026)
                .finalReturns(singleReturns(person(LIVING, 70, DEATH, 0)))
                .corporations(List.of(classedCorp))
                .holdings(List.of(holding(LIVING, OPCO, 0, Way.DOUBLE_TAX)))
                .build();
        assertThat(PayoutSplit.payout(reqNotListed, OPCO, whole)).containsKey(PayoutHolder.OUTSIDE);

        var reqDuplicateHolder = SharesAtDeathRequest.builder()
                .year(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 0), person(SAM, 70, DEATH, 0)))
                .corporations(List.of(classedCorp))
                .holdings(List.of(
                        holding(ALEX, OPCO, 0, Way.DOUBLE_TAX)
                                .withPayoutShare(Rate.of("0.5"))
                                .withWindUpHolderIds(List.of(ALEX)),
                        holding(SAM, OPCO, 0, Way.DOUBLE_TAX)
                                .withPayoutShare(Rate.of("0.5"))
                                .withWindUpHolderIds(List.of(ALEX))))
                .build();
        assertThat(PayoutSplit.payout(reqDuplicateHolder, OPCO, whole)).containsKey(PayoutHolder.OUTSIDE);

        var overAllocated = SharesAtDeathRequest.builder()
                .year(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 0), person(SAM, 70, DEATH, 0)))
                .corporations(List.of(corp(OPCO, 10_000, 0)))
                .holdings(List.of(
                        holding(ALEX, OPCO, 0, Way.DOUBLE_TAX).withPayoutShare(Rate.of("0.7")),
                        holding(SAM, OPCO, 0, Way.DOUBLE_TAX).withPayoutShare(Rate.of("0.6"))))
                .build();
        assertThat(PayoutSplit.outsideShare(overAllocated, OPCO)).isEqualTo(Ratio.ZERO);
    }

    @Test
    void spouseRolloversReindexAndNonWoundUpOtherHoldings() {
        var req = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), livingSpouse(SAM, 68)))
                .corporations(List.of(corp(OPCO, 20_000, 0)))
                .holdings(List.of(
                        Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OTHER_CORP)
                                .passesTo(PassesTo.SPOUSE)
                                .shares(BigDecimal.valueOf(50))
                                .issuedShares(BigDecimal.valueOf(100))
                                .sharesFairMarketValue(Money.of(10_000))
                                .subsection70_5ElectedShares(BigDecimal.ZERO)
                                .build(),
                        holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                                .withFiftyPercentSolutionCapitalDividend(Money.of(999_999))))
                .otherHoldings(List.of(
                        OtherHolding.builder()
                                .corporationId(OTHER_CORP)
                                .payoutShare(Rate.of("0.5"))
                                .build(),
                        OtherHolding.builder()
                                .corporationId(OPCO)
                                .payoutShare(Rate.of("0.0"))
                                .build()))
                .build();

        var toEstate = SpouseRollovers.toTheEstate(req, Map.of());
        assertThat(toEstate.holdings()).containsExactly(1);
        assertThat(toEstate.others()).containsExactly(1);

        var reindexed = toEstate.onTheRequest(new InvalidRequestException(List.of(
                ValidationError.of("holdings[0].fiftyPercentSolutionCapitalDividend", "too high"),
                ValidationError.of("otherHoldings[0].payoutShare", "bad share"),
                ValidationError.of("corporations[0].windUp.cash", "bad cash"))));
        assertThat(reindexed.getErrors())
                .extracting(ValidationError::field)
                .containsExactlyInAnyOrder(
                        "holdings[1].fiftyPercentSolutionCapitalDividend",
                        "otherHoldings[1].payoutShare",
                        "corporations[0].windUp.cash");

        var paidOther = SharesAtDeath.OtherHolding.builder()
                .corporationId(OPCO)
                .paid(dist(0, 0, 0, 100))
                .dividendRefundForgone(Money.ZERO)
                .partIII1Tax(Money.ZERO)
                .build();
        var restored = SpouseRollovers.others(req, toEstate, List.of(paidOther));
        assertThat(restored).hasSize(2);
        assertThat(restored.get(0).corporationId()).isEqualTo(OTHER_CORP);
        assertThat(restored.get(0).paid().paidOut()).isEqualTo(Money.ZERO);
        assertThat(restored.get(1)).isEqualTo(paidOther);

        var endToEnd = req.withOtherHoldings(List.of());
        assertThatThrownBy(() -> SharesAtDeathTestUtils.calculator().calculate(endToEnd))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("holdings[1].fiftyPercentSolutionCapitalDividend"));
    }

    @Test
    void sharesAtDeathRecordHelpers() {
        var req = pipelineRequest(false, Money.of(50_000), false, Way.PIPELINE);
        var result = SharesAtDeathTestUtils.calculator().calculate(req);
        var deceased = getRequired(result.deceased(), ALEX);
        var outcome = deceased.outcome(Way.PIPELINE);
        var h = getRequired(deceased.holdings(), OPCO);

        for (var way : Way.values()) {
            var updated = deceased.withOutcome(way, outcome);
            assertThat(updated.findOutcome(way)).contains(outcome);
        }
        assertThat(h.payout(Way.PIPELINE)).isGreaterThan(Money.ZERO);
        assertThat(h.payout(Way.DOUBLE_TAX)).isGreaterThan(Money.ZERO);
        assertThat(h.paidToEstate(Way.PIPELINE)).isGreaterThan(Money.ZERO);
        assertThat(h.paidToEstate(Way.DOUBLE_TAX)).isGreaterThan(Money.ZERO);

        var saleDisp = SharesAtDeathRules.WindUpDisposition.builder()
                .proceedsOfDisposition(Money.of(900))
                .adjustedCostBase(Money.of(1_000))
                .stopLossReduction(Money.ZERO)
                .capitalGain(Money.of(-100))
                .build();
        var saleOnly = outcome.toBuilder()
                .saleDisposition(saleDisp)
                .saleCapitalLossesTransferred(null)
                .build();
        assertThat(saleOnly.capitalLossesTransferable())
                .isEqualTo(outcome.estateDisposition().carriedBack());

        var saleAndTransferred = outcome.toBuilder()
                .saleDisposition(saleDisp)
                .saleCapitalLossesTransferred(Money.of(40))
                .build();
        assertThat(saleAndTransferred.capitalLossesTransferable()).isGreaterThanOrEqualTo(Money.of(100));

        var noSale = outcome.toBuilder()
                .saleDisposition(null)
                .saleCapitalLossesTransferred(null)
                .build();
        assertThat(noSale.capitalLossesTransferable())
                .isEqualTo(outcome.estateDisposition().carriedBack());
    }

    @Test
    void corporationRefundSettlerIsNoOpAndTwoCycle() {
        var plainYear = corp(OPCO, 63, 0);
        var plainTax = corporateTax(plainYear);
        var ownCap63 = dist(0, 63, 0, 0);
        var payeeCap63 = RefundKept.Payee.builder()
                .corporationId(OPCO)
                .paid(ownCap63)
                .residual(Money.of(63))
                .residualShare(Ratio.ONE)
                .build();

        var plainCapTarget = CorporationRefundSettler.Target.builder()
                .year(Y2026)
                .corporation(OPCO)
                .tax(plainTax)
                .corporationYear(plainYear)
                .ownDistribution(ownCap63)
                .build();
        assertThat(CorporationRefundSettler.prepare(
                                plainCapTarget,
                                CorporationRefundSettler.Changes.builder()
                                        .grip(Money.of(100))
                                        .build(),
                                List.of(0),
                                List.of(payeeCap63))
                        .isNoOp())
                .isFalse();
        assertThat(CorporationRefundSettler.prepare(
                                plainCapTarget,
                                CorporationRefundSettler.Changes.builder()
                                        .capital(Money.of(100))
                                        .build(),
                                List.of(0),
                                List.of(payeeCap63))
                        .isNoOp())
                .isFalse();

        var rdtohYear = corp(OPCO, 10_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.ZERO, Money.of(1_000), Money.of(10_000)))
                        .build());
        var rdtohTax = corporateTax(rdtohYear);
        var ownAllCap = dist(0, 10_000, 0, 0);
        var payeeNonElig = RefundKept.Payee.builder()
                .corporationId(OPCO)
                .paid(dist(0, 0, 0, 10_000))
                .residual(Money.of(10_000))
                .residualShare(Ratio.ONE)
                .build();
        assertThat(CorporationRefundSettler.prepare(
                                CorporationRefundSettler.Target.builder()
                                        .year(Y2026)
                                        .corporation(OPCO)
                                        .tax(rdtohTax)
                                        .corporationYear(rdtohYear)
                                        .ownDistribution(ownAllCap)
                                        .build(),
                                CorporationRefundSettler.Changes.NONE,
                                List.of(0),
                                List.of(payeeNonElig))
                        .isNoOp())
                .isFalse();

        // E = $63 eligible with GRIP = 0, RDTOH = 0, given = true creates an exact 2-cycle between $10 and $11.
        var payeeElig63 = RefundKept.Payee.builder()
                .corporationId(OPCO)
                .paid(dist(0, 0, 63, 0))
                .residual(Money.of(63))
                .residualShare(Ratio.ONE)
                .given(true)
                .build();
        var settledEven = CorporationRefundSettler.prepare(
                        plainCapTarget.toBuilder().rounds(4).build(),
                        CorporationRefundSettler.Changes.NONE,
                        List.of(0),
                        List.of(payeeElig63))
                .settle();
        assertThat(settledEven.warning()).isNull();
        assertThat(settledEven.off()).containsExactly(Money.of(11));

        var settledOdd = CorporationRefundSettler.prepare(
                        plainCapTarget.toBuilder().rounds(5).build(),
                        CorporationRefundSettler.Changes.NONE,
                        List.of(0),
                        List.of(payeeElig63))
                .settle();
        assertThat(settledOdd.warning()).isNull();
        assertThat(settledOdd.off()).containsExactly(Money.of(11));

        var unsettled = CorporationRefundSettler.prepare(
                        plainCapTarget.toBuilder().rounds(1).build(),
                        CorporationRefundSettler.Changes.NONE,
                        List.of(0),
                        List.of(payeeElig63))
                .settle();
        assertThat(unsettled.warning()).isNotNull();
    }

    @Test
    void refundKeptConnectedWithDividendsReceivedAndDividendPools() {
        var opcoYear = corp(OPCO, 20_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.of(20_000), Money.ZERO, Money.of(2_000), Money.ZERO))
                        .build());
        var opcoTax = corporateTax(opcoYear);
        var holdcoBase = corp(HOLDCO, 10_000, 0);
        var holdcoStandaloneTax = corporateTax(holdcoBase);
        var holdcoYear = holdcoBase.toBuilder()
                .dividendsReceived(List.of(
                        TaxableDividendReceived.builder()
                                .fromCorporationId(OTHER_CORP)
                                .dividends(Dividends.builder()
                                        .capital(Money.ZERO)
                                        .eligible(Money.of(500))
                                        .nonEligible(Money.ZERO)
                                        .build())
                                .build(),
                        TaxableDividendReceived.builder()
                                .fromCorporationId(OPCO)
                                .payer(PayerYear.builder()
                                        .taxYearEnd(LocalDate.parse("2025-12-31"))
                                        .build())
                                .dividends(Dividends.builder()
                                        .capital(Money.ZERO)
                                        .eligible(Money.of(200))
                                        .nonEligible(Money.ZERO)
                                        .build())
                                .build(),
                        TaxableDividendReceived.builder()
                                .fromCorporationId(OPCO)
                                .dividends(Dividends.builder()
                                        .capital(Money.ZERO)
                                        .eligible(Money.of(300))
                                        .nonEligible(Money.ZERO)
                                        .build())
                                .build()))
                .windUp(holdcoBase.getWindUp().toBuilder()
                        .subsidiaries(List.of(Subsidiary.builder()
                                .corporationId(OPCO)
                                .payoutShare(Rate.ONE)
                                .build()))
                        .build())
                .build();

        var received = RefundKept.Received.of(Money.of(1_000), Money.of(1_000));
        var refundLines = opcoTax.dividendRefund();
        var payer = RefundKept.PayerSettlement.builder()
                .taxable(Money.of(1_000))
                .eligiblePaid(Money.of(1_000))
                .refund(refundLines)
                .build();

        // connectedWith branches: own == null, own.findWindUp().isEmpty(), out == null; and partIVCharged row == null.
        var rkNoPayerYear = new RefundKept(
                Y2026, Map.of(HOLDCO, holdcoStandaloneTax), Map.of(HOLDCO, holdcoYear), RefundKept.ROUNDS);
        assertThat(rkNoPayerYear.holderPartIVChange(OPCO, HOLDCO, received, received, payer))
                .isNotNull();
        assertThat(rkNoPayerYear.receivedBefore(OPCO, HOLDCO).eligible()).isEqualTo(Money.of(300));

        var rkPayerNoWindUp = new RefundKept(
                Y2026,
                Map.of(HOLDCO, holdcoStandaloneTax),
                Map.of(HOLDCO, holdcoYear, OPCO, opcoYear.withWindUp(null)),
                RefundKept.ROUNDS);
        assertThat(rkPayerNoWindUp.holderPartIVChange(OPCO, HOLDCO, received, received, payer))
                .isNotNull();
        assertThat(rkPayerNoWindUp.receivedBefore(OPCO, HOLDCO).eligible()).isEqualTo(Money.of(300));

        var rkNoPayerWound = new RefundKept(
                Y2026,
                Map.of(HOLDCO, holdcoStandaloneTax),
                Map.of(HOLDCO, holdcoYear, OPCO, opcoYear),
                RefundKept.ROUNDS);
        assertThat(rkNoPayerWound.holderPartIVChange(OPCO, HOLDCO, received, received, payer))
                .isNotNull();

        var rkBoth = new RefundKept(
                Y2026,
                Map.of(HOLDCO, holdcoStandaloneTax, OPCO, opcoTax),
                Map.of(HOLDCO, holdcoYear, OPCO, opcoYear),
                RefundKept.ROUNDS);
        assertThat(rkBoth.receivedBefore(OPCO, HOLDCO).eligible()).isEqualTo(Money.of(300));

        // Trigger gripLineChange loop over holderYear.getDividendsReceived() when HoldCo's received eligible changes.
        var opcoPayeeCut = RefundKept.Payee.builder()
                .corporationId(OPCO)
                .holderCorporationId(HOLDCO)
                .paid(dist(0, 0, 25_000, 0))
                .residual(Money.of(25_000))
                .residualShare(Ratio.ONE)
                .given(true)
                .build();
        var holdcoPayee = RefundKept.Payee.builder()
                .corporationId(HOLDCO)
                .paid(RefundKeptSettling.distribution(holdcoStandaloneTax.getWindUp()))
                .residual(holdcoStandaloneTax.getWindUp().fundsDistributed())
                .residualShare(Ratio.ONE)
                .build();
        var settled = rkBoth.settle(
                List.of(opcoPayeeCut, holdcoPayee),
                Map.of(
                        OPCO,
                        RefundKeptSettling.distribution(opcoTax.getWindUp()),
                        HOLDCO,
                        RefundKeptSettling.distribution(holdcoStandaloneTax.getWindUp())),
                List.of(OPCO, HOLDCO),
                Set.of());
        assertThat(settled.paid()).hasSize(2);

        // byExactShares with zero shares total.
        assertThat(RefundKept.next(Money.of(-100), List.of(Money.ZERO), List.of(Money.of(100)), List.of(Ratio.ZERO)))
                .containsExactly(Money.ZERO);

        // DividendPools: artificial givenPast (equal and unequal), designated extra on one of two payees,
        // and redesignate with mixed given=[true, false].
        var artificialPools = RefundKept.DividendPools.builder()
                .capital(Money.ZERO)
                .grip(Money.ZERO)
                .elected(Money.ZERO)
                .earlierEligible(Money.ZERO)
                .earlierElected(Money.ZERO)
                .earlierPartIII1Tax(Money.ZERO)
                .artificial(true)
                .build();
        assertThat(artificialPools.givenPast(List.of(dist(0, 0, 100, 0)), List.of(true), dist(0, 0, 100, 0)))
                .isFalse();
        assertThat(artificialPools.givenPast(List.of(dist(0, 0, 200, 0)), List.of(true), dist(0, 0, 100, 0)))
                .isTrue();

        var normalPools = artificialPools.toBuilder().artificial(false).build();
        var extraDesignated = normalPools.designated(
                List.of(dist(0, 0, 0, 100), dist(0, 0, 0, 100)),
                List.of(false, false),
                List.of(Money.of(-50), Money.ZERO));
        assertThat(extraDesignated.paid().get(0).nonEligible()).isEqualTo(Money.of(150));
        assertThat(extraDesignated.paid().get(1).nonEligible()).isEqualTo(Money.of(100));

        var mixedRedesignated = normalPools.designated(
                List.of(dist(0, 0, 50, 0), dist(0, 0, 100, 0)), List.of(true, false), List.of(Money.ZERO, Money.ZERO));
        assertThat(mixedRedesignated.paid().get(0).eligible()).isEqualTo(Money.of(50));
        assertThat(mixedRedesignated.paid().get(1).eligible()).isEqualTo(Money.ZERO);
        assertThat(mixedRedesignated.paid().get(1).nonEligible()).isEqualTo(Money.of(100));
    }

    @Test
    void refundKeptSettlingRedeemedCutCyclicPayersAndExistingDistributions() {
        var rdtohCorp = corp(OPCO, 20_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.ZERO, Money.of(3_000), Money.ZERO))
                        .build());
        var redeemedCorp = corp(OTHER_CORP, 10_000, 0);
        // Alex holds OPCO (with given wind-up distribution causing a refund cut, so cutHere=true and existing!=null)
        // AND OTHER_CORP (redeemed, so given.isRedeemed()=true on Settled and held.redemption()!=null on paidAs).
        var req = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 40_000)))
                .corporations(List.of(rdtohCorp, redeemedCorp))
                .holdings(List.of(
                        holding(ALEX, OPCO, 0, Way.DOUBLE_TAX)
                                .withDistributions(Distributions.builder()
                                        .windUp(dist(0, 0, 0, 5_000))
                                        .build()),
                        Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OTHER_CORP)
                                .way(Way.DOUBLE_TAX)
                                .redemption(Redemption.builder()
                                        .date(LocalDate.parse("2027-01-01"))
                                        .subsection83_2Elected(false)
                                        .eligibleDividendDesignated(Money.ZERO)
                                        .affiliatedImmediatelyAfter(false)
                                        .build())
                                .build()))
                .build();
        var result = SharesAtDeathTestUtils.calculator().calculate(req);
        assertThat(getRequired(result.deceased(), ALEX).holdings()).containsKeys(OPCO, OTHER_CORP);

        // Cyclic otherHoldings (OPCO holds HOLDCO and HOLDCO holds OPCO) hits !visiting.add(corporation) in
        // payersFirst.
        var c1 = corp(OPCO, 10_000, 0);
        var c2 = corp(HOLDCO, 10_000, 0);
        var t1 = corporateTax(c1);
        var t2 = corporateTax(c2);
        var cyclicReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 0)))
                .corporations(List.of(c1, c2))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.DOUBLE_TAX).withPayoutShare(Rate.of("0.5"))))
                .otherHoldings(List.of(
                        OtherHolding.builder()
                                .corporationId(OPCO)
                                .holderCorporationId(HOLDCO)
                                .payoutShare(Rate.of("0.5"))
                                .build(),
                        OtherHolding.builder()
                                .corporationId(HOLDCO)
                                .holderCorporationId(OPCO)
                                .payoutShare(Rate.of("0.5"))
                                .build()))
                .build();
        var held1 = Held.builder()
                .corporationId(OPCO)
                .value(Money.of(5_000))
                .adjustedCostBase(Money.ZERO)
                .gain(Money.of(5_000))
                .windUp(t1.getWindUp())
                .limitedWindUp(t1.getWindUp())
                .windUpClasses(List.of())
                .limitedClasses(List.of())
                .wholeTax(t1)
                .limitedGroup(Map.of(OPCO, t1))
                .residual(Money.of(5_000))
                .limitedResidual(Money.of(5_000))
                .residualShare(Ratio.of(Rate.of("0.5")))
                .build();
        var cyclicSettlement = RefundKeptSettling.kept(
                cyclicReq,
                Map.of(OPCO, t1, HOLDCO, t2),
                Map.of(ALEX, List.of(held1)),
                Map.of(ALEX, Way.DOUBLE_TAX),
                RefundKept.ROUNDS);
        assertThat(cyclicSettlement.paid()).isNotEmpty();
    }

    @Test
    void finalReturnsFilerPrecedingTaxCachedTriedAndRefusals() {
        var prior = PersonalTaxRequest.builder()
                .year(Year.of(2025))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .name("Alex")
                        .age(69)
                        .interestAndInvestmentIncome(Money.of(60_000))
                        .build()))
                .build();
        var baseReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Y2026)
                        .people(List.of(person(ALEX, 70, DEATH, 40_000)))
                        .precedingYears(List.of(prior))
                        .build())
                .corporations(List.of(corp(OPCO, 10_000, 0)))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.DOUBLE_TAX)))
                .build();
        var personal = PersonalTaxEngineTestUtils.calculator();

        var asking = new Asking();
        var filer = new FinalReturnsFiler(runContext(baseReq, asking, false), List.of(), personal);
        Money firstPriorTax = filer.precedingTotalTax();
        assertThat(firstPriorTax).isGreaterThan(Money.ZERO);
        assertThat(filer.precedingTotalTax()).isEqualTo(firstPriorTax);

        var noPriorReq = baseReq.withFinalReturns(baseReq.getFinalReturns().withPrecedingYears(List.of()));
        var noPriorFiler = new FinalReturnsFiler(runContext(noPriorReq, new Asking(), false), List.of(), personal);
        assertThat(noPriorFiler.precedingTotalTax()).isEqualTo(Money.ZERO);

        var freshFiler = new FinalReturnsFiler(runContext(noPriorReq, new Asking(), false), List.of(), personal);
        assertThat(freshFiler.finalReturnsCached(
                        Map.of(),
                        FinalReturnFiling.WITHOUT_SHARES,
                        PersonalTaxElections.builder().build()))
                .isNotNull();

        assertThat(freshFiler.finalReturnsTried(Map.of(), FinalReturnFiling.WITHOUT_SHARES))
                .isNotNull();
        assertThat(freshFiler.finalReturnsTried(Map.of(), FinalReturnFiling.WITHOUT_SHARES, Map.of()))
                .isNotNull();

        var choosingFiler = new FinalReturnsFiler(runContext(noPriorReq, new Asking(), true), List.of(), personal);
        assertThat(choosingFiler.finalReturnsTried(Map.of(), FinalReturnFiling.WITHOUT_SHARES))
                .isNotNull();
        assertThat(choosingFiler.finalReturnsTried(Map.of(), FinalReturnFiling.WITHOUT_SHARES, Map.of()))
                .isNotNull();

        // filedAsChosen throwing InvalidRequestException.
        var throwingChosen = new DelegatingPersonalTax(personal) {
            @Override
            public OptimizedAndGiven optimizedAndGiven(
                    PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
                throw new InvalidRequestException(List.of(ValidationError.of("people[0].age", "bad age")));
            }
        };
        var failingChosenFiler =
                new FinalReturnsFiler(runContext(noPriorReq, new Asking(), false), List.of(), throwingChosen);
        assertThatThrownBy(() -> failingChosenFiler.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("finalReturns.people[0].age"));

        // filedAsGiven throwing a mix of non-election, election-not-given-by-entry, and election-given-by-entry errors.
        var baseElections = PersonalTaxElections.of(
                personal.optimized(noPriorReq.getFinalReturns()).request().request());
        var entryElections = baseElections.withPeople(baseElections.getPeople().stream()
                .map(p -> p.withGiftsClaimed(null).withForeignNonBusinessIncomeTaxDeducted(Money.ZERO))
                .toList());
        var entry = FinalReturnElections.builder().elections(entryElections).build();
        var withEntryReq = noPriorReq.withFinalReturnElections(List.of(entry));
        var throwingGiven = new DelegatingPersonalTax(personal) {
            @Override
            public PersonalTaxResponse calculate(Elected<PersonalTaxRequest> request) {
                throw new InvalidRequestException(List.of(
                        ValidationError.of("people[0].age", "non-election"),
                        ValidationError.of("people[0].giftsClaimed", "election not in entry"),
                        ValidationError.of("people[0].foreignNonBusinessIncomeTaxDeducted", "election in entry")));
            }
        };
        var refusalAsking = new Asking();
        var refusalFiler =
                new FinalReturnsFiler(runContext(withEntryReq, refusalAsking, false), List.of(entry), throwingGiven);
        refusalFiler.finalReturns(Map.of(), FinalReturnFiling.WITHOUT_SHARES);
        assertThatThrownBy(refusalAsking::refuseFinalReturns)
                .isInstanceOfSatisfying(InvalidRequestException.class, e -> {
                    assertThat(e.getErrors())
                            .extracting(ValidationError::field)
                            .containsExactlyInAnyOrder(
                                    "finalReturns.people[0].age",
                                    "finalReturns.people[0].giftsClaimed",
                                    "finalReturnElections[0].elections.people[0].foreignNonBusinessIncomeTaxDeducted");
                    assertThat(e.getErrors())
                            .filteredOn(err -> err.field().equals("finalReturns.people[0].age"))
                            .singleElement()
                            .satisfies(err -> assertThat(err.message()).endsWith("(finalReturnElections[0])"));
                });
    }

    @Test
    void valueAtDeathClassValueCarryBacksAndPolicies() {
        var plainCorp = corp(OPCO, 20_000, 0);
        var classHolding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .passesTo(PassesTo.SPOUSE)
                .shareClassId(COMMON)
                .shares(BigDecimal.valueOf(100))
                .issuedShares(BigDecimal.valueOf(100))
                .subsection70_5ElectedShares(BigDecimal.valueOf(100))
                .build();
        var classReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 0), livingSpouse(SAM, 68)))
                .corporations(List.of(plainCorp))
                .holdings(List.of(classHolding))
                .build();
        var classValues = valueAtDeath(classReq, Y2026);
        assertThat(classValues.classValueAtDeath(classHolding)).isEqualTo(Money.of(20_000));

        // claimsWithinTheLosses: parent-only carry-back (anyLeaf=false, anyParent=true) and mixed leaves/parents.
        var leafNoCb = corp(CorporationId.of("leaf1"), 10_000, 0);
        var leafWithCb = corp(CorporationId.of("leaf2"), 10_000, 0)
                .withActiveBusinessIncome(Money.of(-5_000))
                .withClaims(Claims.builder()
                        .carryBack(CarryBack.ZERO.withNonCapitalLossToFirstYear(Money.of(5_000)))
                        .build());
        var parentWithCb = corp(HOLDCO, 10_000, 0)
                .withActiveBusinessIncome(Money.of(-5_000))
                .withClaims(Claims.builder()
                        .carryBack(CarryBack.ZERO.withNonCapitalLossToFirstYear(Money.of(5_000)))
                        .build())
                .withWindUp(WindUpYear.builder()
                        .cash(Money.of(10_000))
                        .subsidiaries(List.of(Subsidiary.builder()
                                .corporationId(leafNoCb.getId())
                                .payoutShare(Rate.ONE)
                                .build()))
                        .build());
        var parentNoCb = corp(CorporationId.of("parent2"), 10_000, 0)
                .withWindUp(WindUpYear.builder()
                        .cash(Money.of(10_000))
                        .subsidiaries(List.of(Subsidiary.builder()
                                .corporationId(leafWithCb.getId())
                                .payoutShare(Rate.ONE)
                                .build()))
                        .build());
        var preceding = List.of(CorporateTaxRequest.builder()
                .year(Year.of(2025))
                .corporations(List.of(
                        CorporateTaxYear.builder()
                                .id(HOLDCO)
                                .name("HoldCo")
                                .activeBusinessIncome(Money.of(50_000))
                                .build(),
                        CorporateTaxYear.builder()
                                .id(leafWithCb.getId())
                                .name("Leaf2")
                                .activeBusinessIncome(Money.of(50_000))
                                .build()))
                .build());
        var cbValues = valueAtDeath(
                singleRequest(person(ALEX, 70, DEATH, 0), parentWithCb, holding(ALEX, HOLDCO, 0, Way.DOUBLE_TAX)),
                Y2026);
        assertThat(cbValues.claimsWithinTheLosses(List.of(leafNoCb, parentWithCb), Y2026, preceding))
                .hasSize(2);
        assertThat(cbValues.claimsWithinTheLosses(
                        List.of(leafNoCb, leafWithCb, parentNoCb, parentWithCb), Y2026, preceding))
                .hasSize(4);

        // policiesBefore: preceding-year receipt (openingCredit > 0, receipts empty, proceeds > 0).
        var pol1 = PolicyId.of("pol1");
        var corp2027 = corp(OPCO, 50_000, 0)
                .withWindUp(WindUpYear.builder()
                        .cash(Money.of(50_000))
                        .capitalDividendElected(Money.of(10_000))
                        .build());
        var precedingReceipt = CorporateTaxRequest.builder()
                .year(Y2026)
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                                .id(pol1)
                                .date(LocalDate.parse("2026-12-31"))
                                .proceeds(Money.of(30_000))
                                .adjustedCostBasis(Money.of(5_000))
                                .build()))
                        .build()))
                .build();
        var prevReceiptReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Year.of(2027))
                .finalReturns(singleReturns(person(ALEX, 70, LocalDate.parse("2026-12-31"), 0)))
                .corporations(List.of(corp2027))
                .precedingYears(List.of(precedingReceipt))
                .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                        .corporationId(OPCO)
                        .insuredId(ALEX)
                        .lifeInsuranceId(pol1)
                        .cashSurrenderValue(Money.of(4_000))
                        .adjustedCostBasis(Money.of(2_000))
                        .build()))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.DOUBLE_TAX)))
                .build();
        var prevBefore = valueAtDeath(prevReceiptReq, Year.of(2027)).policiesBefore(corp2027, ALEX);
        assertThat(prevBefore.getLifeInsurance()).hasSize(1);
        assertThat(prevBefore.getWindUp().findCapitalDividendElected()).isEmpty();

        // policiesBefore: policy on deceased with NO receipt anywhere (receipt empty).
        var noReceiptReq = singleRequest(person(ALEX, 70, DEATH, 0), corp2027, holding(ALEX, OPCO, 0, Way.DOUBLE_TAX))
                .withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                        .corporationId(OPCO)
                        .insuredId(ALEX)
                        .cashSurrenderValue(Money.of(4_000))
                        .adjustedCostBasis(Money.of(2_000))
                        .build()));
        var noReceiptBefore = valueAtDeath(noReceiptReq, Y2026).policiesBefore(corp2027, ALEX);
        assertThat(noReceiptBefore.getWindUp().getLifeInsurancePolicies()).hasSize(1);
        assertThat(noReceiptBefore.getWindUp().findCapitalDividendElected()).contains(Money.of(10_000));

        // policiesBefore: earlier deceased's receipt skipped (L289 continue); living arm's-length FMV != CSV (L293,
        // L302);
        // living non-arm's-length (L293); withoutProceeds with others > 0 and others == 0 (L345).
        var earlierReceiptCorp = corp2027.withLifeInsurance(List.of(CorporateLifeInsurance.builder()
                .id(pol1)
                .date(LocalDate.parse("2026-03-01"))
                .proceeds(Money.of(10_000))
                .adjustedCostBasis(Money.of(1_000))
                .build()));
        var multiPolicyReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .finalReturns(coupleReturns(
                        person(ALEX, 70, LocalDate.parse("2026-03-01"), 0),
                        person(SAM, 70, LocalDate.parse("2026-09-01"), 0)))
                .corporations(List.of(earlierReceiptCorp))
                .lifeInsurancePolicies(List.of(
                        LifeInsurancePolicy.builder()
                                .corporationId(OPCO)
                                .insuredId(ALEX)
                                .lifeInsuranceId(pol1)
                                .cashSurrenderValue(Money.of(2_000))
                                .adjustedCostBasis(Money.of(1_000))
                                .build(),
                        LifeInsurancePolicy.builder()
                                .corporationId(OPCO)
                                .insuredId(LIVING)
                                .cashSurrenderValue(Money.of(5_000))
                                .adjustedCostBasis(Money.of(1_000))
                                .fairMarketValue(Money.of(12_000))
                                .build(),
                        LifeInsurancePolicy.builder()
                                .corporationId(OPCO)
                                .insuredId(PersonId.of("relative"))
                                .notAtArmsLengthWith(List.of(SAM))
                                .cashSurrenderValue(Money.of(3_000))
                                .adjustedCostBasis(Money.of(1_000))
                                .fairMarketValue(Money.of(9_000))
                                .build()))
                .holdings(List.of(
                        holding(ALEX, OPCO, 0, Way.DOUBLE_TAX).withPayoutShare(Rate.of("0.5")),
                        holding(SAM, OPCO, 0, Way.DOUBLE_TAX).withPayoutShare(Rate.of("0.5"))))
                .build();
        var samBefore = valueAtDeath(multiPolicyReq, Y2026).policiesBefore(earlierReceiptCorp, SAM);
        assertThat(samBefore.getWindUp().getLifeInsurancePolicies()).hasSize(2);
        assertThat(samBefore.getWindUp().getLifeInsurancePolicies().get(0).findFairMarketValue())
                .contains(Money.of(12_000));
        assertThat(samBefore.getWindUp().getLifeInsurancePolicies().get(1).findFairMarketValue())
                .isEmpty();

        // withoutProceeds: others > 0 (investments have gain) and others == 0 (investments at cost).
        var withGainInv = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                        .id(pol1)
                        .date(DEATH)
                        .proceeds(Money.of(40_000))
                        .adjustedCostBasis(Money.of(1_000))
                        .build()))
                .windUp(WindUpYear.builder()
                        .cash(Money.ZERO)
                        .investments(Money.of(50_000))
                        .investmentsCostBase(Money.of(20_000))
                        .build())
                .build();
        var invReq = singleRequest(person(ALEX, 70, DEATH, 0), withGainInv, holding(ALEX, OPCO, 0, Way.DOUBLE_TAX))
                .withLifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                        .corporationId(OPCO)
                        .insuredId(ALEX)
                        .lifeInsuranceId(pol1)
                        .cashSurrenderValue(Money.of(5_000))
                        .adjustedCostBasis(Money.of(1_000))
                        .build()));
        var afterGainInv = valueAtDeath(invReq, Y2026).policiesBefore(withGainInv, ALEX);
        assertThat(afterGainInv.getWindUp().getInvestments()).isEqualTo(Money.of(15_000));

        var atCostInv = withGainInv
                .withLifeInsurance(List.of(CorporateLifeInsurance.builder()
                        .id(pol1)
                        .date(DEATH)
                        .proceeds(Money.of(20_000))
                        .adjustedCostBasis(Money.of(1_000))
                        .build()))
                .withWindUp(WindUpYear.builder()
                        .cash(Money.ZERO)
                        .investments(Money.of(50_000))
                        .investmentsCostBase(Money.of(50_000))
                        .build());
        var atCostReq = invReq.withCorporations(List.of(atCostInv));
        var afterAtCostInv = valueAtDeath(atCostReq, Y2026).policiesBefore(atCostInv, ALEX);
        assertThat(afterAtCostInv.getWindUp().getInvestments()).isEqualTo(Money.of(35_000));
    }

    @Test
    void redemptionsRefuseHoldsClassesAndPrecedingYears() {
        var emptyClass = ShareClassId.of("empty");
        var common2 = ShareClassId.of("common2");
        var redCorp = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .opening(Opening.builder()
                        .notional(notional(Money.of(100_000), Money.ZERO, Money.ZERO, Money.of(5_000)))
                        .build())
                .windUp(WindUpYear.builder()
                        .cash(Money.of(30_000))
                        .shareClasses(List.of(
                                WindUpYear.ClassOfShares.builder()
                                        .id(PREF)
                                        .issuedShares(BigDecimal.valueOf(100))
                                        .paidUpCapital(Money.of(1_000))
                                        .redemptionValue(Money.of(10_000))
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(emptyClass)
                                        .issuedShares(BigDecimal.ZERO)
                                        .paidUpCapital(Money.ZERO)
                                        .redemptionValue(Money.of(100))
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .issuedShares(BigDecimal.valueOf(100))
                                        .paidUpCapital(Money.of(100))
                                        .build()))
                        .build())
                .build();
        var otherCorp = corp(OTHER_CORP, 10_000, 0);
        var claimOnOther = FixedClaim.builder()
                .id("otherClaim")
                .corporationId(OTHER_CORP)
                .redemptionValue(Money.of(1_000))
                .build();
        var claimClassed = FixedClaim.builder()
                .id("prefClaim")
                .corporationId(OPCO)
                .shareClassId(PREF)
                .redemptionValue(Money.of(10_000))
                .build();
        var claimUnclassed = FixedClaim.builder()
                .id("unclassedClaim")
                .corporationId(OPCO)
                .redemptionValue(Money.of(5_000))
                .build();

        var alexRedHolding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .payoutShare(Rate.ONE)
                .sharesAdjustedCostBase(Money.of(1_100))
                .sharesPaidUpCapital(Money.of(1_100))
                .fixedClaimShares(List.of(
                        FixedClaimShare.builder()
                                .claimId("prefClaim")
                                .share(Rate.ONE)
                                .sharesAdjustedCostBase(Money.of(1_000))
                                .sharesPaidUpCapital(Money.of(1_000))
                                .build(),
                        FixedClaimShare.builder()
                                .claimId("unclassedClaim")
                                .share(Rate.ONE)
                                .sharesAdjustedCostBase(Money.ZERO)
                                .sharesPaidUpCapital(Money.ZERO)
                                .build()))
                .redemption(Redemption.builder()
                        .date(LocalDate.parse("2027-01-01"))
                        .subsection83_2Elected(false)
                        .eligibleDividendDesignated(Money.of(50_000))
                        .affiliatedImmediatelyAfter(false)
                        .build())
                .build();
        var baseReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 0), person(SAM, 70, DEATH, 0)))
                .corporations(List.of(redCorp, otherCorp))
                .precedingYears(List.of(
                        CorporateTaxRequest.builder()
                                .year(Year.of(2025))
                                .corporations(List.of(CorporateTaxYear.builder()
                                        .id(OPCO)
                                        .name("OpCo")
                                        .activeBusinessIncome(Money.of(10_000))
                                        .build()))
                                .build(),
                        CorporateTaxRequest.builder()
                                .year(Year.of(2024))
                                .corporations(List.of(CorporateTaxYear.builder()
                                        .id(OTHER_CORP)
                                        .name("Other")
                                        .activeBusinessIncome(Money.of(10_000))
                                        .build()))
                                .build()))
                .fixedClaims(List.of(claimOnOther, claimClassed, claimUnclassed))
                .holdings(List.of(
                        holding(SAM, OTHER_CORP, 0, Way.DOUBLE_TAX),
                        holding(ALEX, OTHER_CORP, 0, Way.DOUBLE_TAX),
                        alexRedHolding))
                .build();

        // refuse(): eligibleDividendDesignated > taxable (with plenty of GRIP) AND claims loop over other corps/claims.
        var redemptions = redemptions(baseReq, null);
        assertThatThrownBy(redemptions::refuse)
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("holdings[2].redemption.eligibleDividendDesignated"));

        // refuse(): designated present while elected=true skips eligible check.
        var electedWithDesig = baseReq.withHoldings(List.of(
                baseReq.getHoldings().get(0),
                baseReq.getHoldings().get(1),
                alexRedHolding.withRedemption(
                        alexRedHolding.findRedemption().orElseThrow().withSubsection83_2Elected(true))));
        assertThatCode(() -> redemptions(electedWithDesig, null).refuse()).doesNotThrowAnyException();

        // held() with 1 residual class (restClasses empty -> L495 true) and 2 residual classes (L495 false).
        var validHolding = alexRedHolding.withRedemption(
                alexRedHolding.findRedemption().orElseThrow().withEligibleDividendDesignated(Money.of(1_000)));
        var validReq = baseReq.withHoldings(
                List.of(baseReq.getHoldings().get(0), baseReq.getHoldings().get(1), validHolding));
        var held1Res = redemptions(validReq, null).held(validHolding);
        assertThat(requireNonNull(held1Res.redemption()).classes().getLast().shareClassId())
                .isEqualTo(COMMON);

        var twoResClasses = new ArrayList<>(redCorp.getWindUp().getShareClasses());
        twoResClasses.add(WindUpYear.ClassOfShares.builder()
                .id(common2)
                .issuedShares(BigDecimal.valueOf(50))
                .build());
        var twoResCorp = redCorp.withWindUp(redCorp.getWindUp().toBuilder()
                .shareClasses(List.copyOf(twoResClasses))
                .build());
        var twoResReq = validReq.withCorporations(List.of(twoResCorp, otherCorp));
        var held2Res = redemptions(twoResReq, null).held(validHolding);
        assertThat(requireNonNull(held2Res.redemption()).classes().getLast().shareClassId())
                .isNull();

        // onTheDay(): test all 6 conditions of holds(rest, restCapital) on a payoutShare=0 holding.
        var zeroOut = WindUpPaidOut.builder()
                .capitalGain(Money.ZERO)
                .fundsDistributed(Money.ZERO)
                .paidUpCapitalReturned(Money.ZERO)
                .capitalDividend(Money.ZERO)
                .eligibleDividend(Money.ZERO)
                .nonEligibleDividend(Money.ZERO)
                .dividendRefund(Money.ZERO)
                .build();
        var claimPart = ClassPart.builder()
                .value(Money.of(10_000))
                .gain(Money.of(9_000))
                .dividends(
                        zeroOut.toBuilder().fundsDistributed(Money.of(10_000)).build())
                .capitalReceivedByTheEstate(Money.ZERO)
                .taxableReceivedByTheEstate(Money.ZERO)
                .build();
        var nilRest = ClassPart.builder()
                .value(Money.ZERO)
                .gain(Money.ZERO)
                .dividends(zeroOut)
                .capitalReceivedByTheEstate(Money.ZERO)
                .taxableReceivedByTheEstate(Money.ZERO)
                .build();
        var zeroPayoutHolding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .payoutShare(Rate.ZERO)
                .sharesFairMarketValue(Money.of(10_000))
                .sharesPaidUpCapital(Money.of(1_000))
                .fixedClaimShares(List.of(FixedClaimShare.builder()
                        .claimId("prefClaim")
                        .share(Rate.ONE)
                        .sharesAdjustedCostBase(Money.of(1_000))
                        .sharesPaidUpCapital(Money.of(1_000))
                        .build()))
                .redemption(validHolding.findRedemption().orElseThrow())
                .build();
        var holdsReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 0)))
                .corporations(List.of(redCorp))
                .fixedClaims(List.of(claimClassed))
                .holdings(List.of(zeroPayoutHolding))
                .build();

        assertThat(redemptions(holdsReq, restWork(claimPart, nilRest))
                        .onTheDay(zeroPayoutHolding)
                        .classes())
                .hasSize(1);
        for (var nonEmptyRest : List.of(
                nilRest.toBuilder().value(Money.DOLLAR).build(),
                nilRest.toBuilder().gain(Money.DOLLAR).build(),
                nilRest.toBuilder()
                        .dividends(zeroOut.toBuilder()
                                .fundsDistributed(Money.DOLLAR)
                                .build())
                        .build(),
                nilRest.toBuilder().capitalReceivedByTheEstate(Money.DOLLAR).build(),
                nilRest.toBuilder().taxableReceivedByTheEstate(Money.DOLLAR).build())) {
            assertThat(redemptions(holdsReq, restWork(claimPart, nonEmptyRest))
                            .onTheDay(zeroPayoutHolding)
                            .classes())
                    .hasSize(2);
        }
        var extraPucHolding = zeroPayoutHolding.withSharesPaidUpCapital(Money.of(1_100));
        assertThat(redemptions(holdsReq.withHoldings(List.of(extraPucHolding)), restWork(claimPart, nilRest))
                        .onTheDay(extraPucHolding)
                        .classes())
                .hasSize(2);
    }

    @Test
    void windUpFilerEdgesBaseElectionsErrorsAndPipeline() {
        var corpTax = CorporateTaxTestUtils.calculator();

        // refuseLine100OnNoDistribution on unvalidated redeemed holding with line 100 set; filings/capitalDividendsLeft
        // on $0 payout.
        var emptyCorp = corp(OPCO, 0, 0);
        var redWithLine100 = Holding.builder()
                .holderId(ALEX)
                .corporationId(OTHER_CORP)
                .fiftyPercentSolutionCapitalDividend(Money.of(100))
                .redemption(Redemption.builder()
                        .date(LocalDate.parse("2027-01-01"))
                        .subsection83_2Elected(false)
                        .affiliatedImmediatelyAfter(false)
                        .build())
                .build();
        var zeroDistReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 0)))
                .corporations(List.of(emptyCorp, corp(OTHER_CORP, 10_000, 0)))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.DOUBLE_TAX), redWithLine100))
                .build();
        var zeroFiler = windUpFiler(zeroDistReq, new Asking(), true, corpTax);
        assertThat(zeroFiler.filings())
                .containsExactly(Filing.builder().corporationId(OPCO).build());
        assertThat(zeroFiler.capitalDividendsLeft(zeroFiler.windUp())).isEmpty();

        // Diamond subsidiary graph: HOLDCO -> SUB_A, SUB_B -> LEAF hits addWithSubsidiaries group.containsKey(id).
        var leafId = CorporationId.of("leaf");
        var subAId = CorporationId.of("suba");
        var subBId = CorporationId.of("subb");
        var leaf = corp(leafId, 10_000, 0);
        var subA = corp(subAId, 1_000, 0)
                .withWindUp(WindUpYear.builder()
                        .cash(Money.of(1_000))
                        .subsidiaries(List.of(Subsidiary.builder()
                                .corporationId(leafId)
                                .payoutShare(Rate.of("0.5"))
                                .build()))
                        .build());
        var subB = corp(subBId, 1_000, 0)
                .withWindUp(WindUpYear.builder()
                        .cash(Money.of(1_000))
                        .subsidiaries(List.of(Subsidiary.builder()
                                .corporationId(leafId)
                                .payoutShare(Rate.of("0.5"))
                                .build()))
                        .build());
        var topDiamond = corp(HOLDCO, 1_000, 0)
                .withWindUp(WindUpYear.builder()
                        .cash(Money.of(1_000))
                        .subsidiaries(List.of(
                                Subsidiary.builder()
                                        .corporationId(subAId)
                                        .payoutShare(Rate.ONE)
                                        .build(),
                                Subsidiary.builder()
                                        .corporationId(subBId)
                                        .payoutShare(Rate.ONE)
                                        .build()))
                        .build());
        var diamondReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 0)))
                .corporations(List.of(leaf, subA, subB, topDiamond))
                .holdings(List.of(holding(ALEX, HOLDCO, 0, Way.DOUBLE_TAX)))
                .build();
        assertThat(windUpFiler(diamondReq, new Asking(), true, corpTax).windUp())
                .containsKey(HOLDCO);

        // chosenWindUp with choosing=false throws on regular filing and pipeline filing.
        var simpleReq = singleRequest(
                person(ALEX, 70, DEATH, 0),
                corp(OPCO, 20_000, 0)
                        .withOpening(Opening.builder()
                                .notional(notional(Money.ZERO, Money.ZERO, Money.ZERO, Money.of(5_000)))
                                .build()),
                holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION));
        var pureRegularFiler = windUpFiler(simpleReq, new Asking(), false, corpTax);
        assertThatThrownBy(() -> pureRegularFiler.filed(
                        Filing.builder().corporationId(OPCO).build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("windUpElections"));

        var pipeReq = pipelineRequest(false, Money.of(10_000), false, Way.PIPELINE);
        var purePipeFiler = windUpFiler(pipeReq, new Asking(), false, corpTax);
        assertThatThrownBy(() -> purePipeFiler.filed(
                        Filing.builder().corporationId(NEWCO).build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("windUpElections"));

        // withWholeBaseElections branches: whole==null, size mismatch, elected==null, top windUp==null,
        // sub windUp==null / fundsDistributed==null, sub eligibleRdtoh>0, top dividendsPaid.capital>0, top
        // sharesDistributed.
        var fiftyFiling = Filing.builder()
                .corporationId(OPCO)
                .fiftyPercentSolutionCapitalDividend(Money.of(1_000))
                .build();
        var wholeFiling = Filing.builder().corporationId(OPCO).build();
        var wholeTaxResp = corpTax.optimized(CorporateTaxRequest.builder()
                .year(Y2026)
                .corporations(List.of(simpleReq.getCorporations().getFirst()))
                .build());
        var wholeReqCorp = wholeTaxResp.request().request().getCorporations().getFirst();

        // whole == null
        assertThat(windUpFiler(simpleReq, new Asking(), true, corpTax).filed(fiftyFiling))
                .isNotNull();

        // wholeCorps.size() != asked.size()
        var sizeMismatchAsking = new Asking();
        sizeMismatchAsking.filedCache.put(
                wholeFiling,
                Filed.builder()
                        .request(CorporateTaxRequest.builder().year(Y2026).build())
                        .response(wholeTaxResp.result())
                        .build());
        assertThat(windUpFiler(simpleReq, sizeMismatchAsking, true, corpTax).filed(fiftyFiling))
                .isNotNull();

        // elected == null (different corp id in cached whole)
        var diffIdAsking = new Asking();
        diffIdAsking.filedCache.put(
                wholeFiling,
                Filed.builder()
                        .request(CorporateTaxRequest.builder()
                                .year(Y2026)
                                .corporations(List.of(CorporateTaxYear.builder()
                                        .id(OTHER_CORP)
                                        .name("Other")
                                        .build()))
                                .build())
                        .response(wholeTaxResp.result())
                        .build());
        assertThat(windUpFiler(simpleReq, diffIdAsking, true, corpTax).filed(fiftyFiling))
                .isNotNull();

        // top windUp == null
        var topNoWindUpAsking = new Asking();
        topNoWindUpAsking.filedCache.put(
                wholeFiling,
                Filed.builder()
                        .request(CorporateTaxRequest.builder()
                                .year(Y2026)
                                .corporations(List.of(wholeReqCorp.withWindUp(null)))
                                .build())
                        .response(wholeTaxResp.result())
                        .build());
        assertThat(windUpFiler(simpleReq, topNoWindUpAsking, true, corpTax).filed(fiftyFiling))
                .isNotNull();

        // top dividendsPaid.capital > 0
        var capPaidReq = simpleReq.withCorporations(List.of(simpleReq.getCorporations().getFirst().toBuilder()
                .dividendsPaid(Dividends.builder()
                        .capital(Money.of(100))
                        .eligible(Money.ZERO)
                        .nonEligible(Money.ZERO)
                        .build())
                .build()));
        var capPaidAsking = new Asking();
        var capPaidFiler = windUpFiler(capPaidReq, capPaidAsking, true, corpTax);
        capPaidFiler.filed(wholeFiling);
        assertThat(capPaidFiler.filed(fiftyFiling)).isNotNull();

        // top sharesDistributed non-empty
        var sharesDistCorp = simpleReq.getCorporations().getFirst();
        var sharesDistReq = simpleReq.withCorporations(List.of(sharesDistCorp.withWindUp(sharesDistCorp
                .getWindUp()
                .withSharesDistributed(List.of(WindUpYear.SharesDistributed.builder()
                        .corporationId(OTHER_CORP)
                        .shares(BigDecimal.TEN)
                        .adjustedCostBase(Money.of(1_000))
                        .fairMarketValue(Money.of(2_000))
                        .build())))));
        var sharesDistAsking = new Asking();
        var sharesDistFiler = windUpFiler(sharesDistReq, sharesDistAsking, true, corpTax);
        sharesDistFiler.filed(wholeFiling);
        assertThat(sharesDistFiler.filed(fiftyFiling)).isNotNull();

        // Subsidiary with eligibleRdtoh > 0, and cached sub with windUp==null / fundsDistributed==null.
        var subRdtoh = corp(OTHER_CORP, 10_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.of(1_000), Money.ZERO, Money.ZERO))
                        .build());
        var parentWithSub = corp(OPCO, 10_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.ZERO, Money.ZERO, Money.of(5_000)))
                        .build())
                .withWindUp(WindUpYear.builder()
                        .cash(Money.of(10_000))
                        .subsidiaries(List.of(Subsidiary.builder()
                                .corporationId(OTHER_CORP)
                                .payoutShare(Rate.ONE)
                                .build()))
                        .build());
        var subReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 0)))
                .corporations(List.of(subRdtoh, parentWithSub))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)))
                .build();
        var subAsking = new Asking();
        var subFiler = windUpFiler(subReq, subAsking, true, corpTax);
        subFiler.filed(wholeFiling);
        assertThat(subFiler.filed(fiftyFiling)).isNotNull();

        var subCached = requireNonNull(subAsking.filedCache.get(wholeFiling));
        var subCorpElected = subCached.request().getCorporations().getFirst();
        var topCorpElected = subCached.request().getCorporations().getLast();
        for (var variantSub : List.of(
                subCorpElected.withWindUp(null),
                subCorpElected.withWindUp(subCorpElected.getWindUp().withFundsDistributed(null)))) {
            var variantAsking = new Asking();
            variantAsking.filedCache.put(
                    wholeFiling,
                    subCached.toBuilder()
                            .request(subCached.request().withCorporations(List.of(variantSub, topCorpElected)))
                            .build());
            assertThat(windUpFiler(subReq, variantAsking, true, corpTax).filed(fiftyFiling))
                    .isNotNull();
        }

        // onTheRequest error mapping: whole filing (limit==null), 50% with multiple holdings, 50% with no matching
        // holding, and filedAsGiven (place != null) on both capitalDividendElected and another field.
        var errToThrow = new AtomicReference<InvalidRequestException>();
        var throwingCorpTax = new DelegatingCorporateTax(corpTax) {
            @Override
            public Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized(CorporateTaxRequest request) {
                var err = errToThrow.get();
                if (err != null) {
                    throw err;
                }
                return super.optimized(request);
            }

            @Override
            public CorporateTaxResponse calculate(Elected<CorporateTaxRequest> request) {
                var err = errToThrow.get();
                if (err != null) {
                    throw err;
                }
                return super.calculate(request);
            }
        };
        var multiHoldReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 0), person(SAM, 70, DEATH, 0)))
                .corporations(List.of(
                        corp(OTHER_CORP, 10_000, 0), simpleReq.getCorporations().getFirst()))
                .holdings(List.of(
                        holding(ALEX, OTHER_CORP, 0, Way.DOUBLE_TAX),
                        holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION).withPayoutShare(Rate.of("0.5")),
                        holding(SAM, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                                .withPayoutShare(Rate.of("0.5"))
                                .withFiftyPercentSolutionCapitalDividend(Money.of(1_000))))
                .build();
        errToThrow.set(
                new InvalidRequestException(List.of(ValidationError.of("corporations[0].windUp.cash", "bad cash"))));
        assertThatThrownBy(() -> windUpFiler(multiHoldReq, new Asking(), true, throwingCorpTax)
                        .filed(wholeFiling))
                .isInstanceOf(InvalidRequestException.class);

        errToThrow.set(new InvalidRequestException(List.of(
                ValidationError.of("corporations[0].windUp.capitalDividendElected", "bad cda"),
                ValidationError.of("corporations[0].windUp.cash", "bad cash"))));
        assertThatThrownBy(() -> windUpFiler(multiHoldReq, new Asking(), true, throwingCorpTax)
                        .filed(fiftyFiling))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "holdings[2].fiftyPercentSolutionCapitalDividend",
                                        "corporations[1].windUp.cash"));

        var unmatchedFifty = Filing.builder()
                .corporationId(OPCO)
                .fiftyPercentSolutionCapitalDividend(Money.of(999))
                .build();
        assertThatThrownBy(() -> windUpFiler(multiHoldReq, new Asking(), true, throwingCorpTax)
                        .filed(unmatchedFifty))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .contains("corporations[1].windUp.capitalDividendElected"));

        var fiftyEntry = WindUpElections.builder()
                .corporationId(OPCO)
                .fiftyPercentSolutionCapitalDividend(Money.of(1_000))
                .corporations(List.of(CorporateTaxElections.of(wholeReqCorp)
                        .withWindUp(CorporateTaxElections.of(wholeReqCorp)
                                .findWindUp()
                                .orElseThrow()
                                .withCapitalDividendElected(null))))
                .build();
        var withFiftyEntryReq = multiHoldReq.withWindUpElections(List.of(fiftyEntry));
        assertThatThrownBy(() -> windUpFiler(withFiftyEntryReq, new Asking(), false, throwingCorpTax)
                        .filed(fiftyFiling))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "holdings[2].fiftyPercentSolutionCapitalDividend",
                                        "corporations[1].windUp.cash"));

        // filedAsGiven cache miss when known != null && !known.request().equals(asked) for regular corp.
        errToThrow.set(null);
        var wholeEntry = WindUpElections.builder()
                .corporationId(OPCO)
                .corporations(List.of(CorporateTaxElections.of(wholeReqCorp)))
                .build();
        var regularGivenReq = simpleReq.withWindUpElections(List.of(wholeEntry));
        var staleAsking = new Asking();
        staleAsking.filedCache.put(
                wholeFiling,
                Filed.builder()
                        .request(CorporateTaxRequest.builder().year(Y2026).build())
                        .response(wholeTaxResp.result())
                        .build());
        assertThat(windUpFiler(regularGivenReq, staleAsking, false, corpTax).filed(wholeFiling))
                .isNotNull();

        // filedAsGiven for pipeline holding: cache miss, cache hit, stale cache miss, notGiven, and error mapping.
        var pure = pure(corpTax);
        var pipeElected = pure.withWindUpElections(pipeReq, new Asking());
        var pipeEntry = pipeElected.getWindUpElections().stream()
                .filter(e -> e.getCorporationId().equals(NEWCO))
                .findFirst()
                .orElseThrow();
        var pipeGivenReq = pipeReq.withWindUpElections(List.of(pipeEntry));
        var newcoFiling = Filing.builder().corporationId(NEWCO).build();
        var pipeAsking = new Asking();
        var pipeGivenFiler = windUpFiler(pipeGivenReq, pipeAsking, false, corpTax);
        var pipeResp = pipeGivenFiler.filed(newcoFiling);
        assertThat(pipeGivenFiler.filed(newcoFiling)).isSameAs(pipeResp);
        pipeAsking.filedCache.put(
                newcoFiling,
                Filed.builder()
                        .request(CorporateTaxRequest.builder().year(Y2026).build())
                        .response(pipeResp)
                        .build());
        assertThat(pipeGivenFiler.filed(newcoFiling)).isNotNull();

        var incompletePipeEntry = pipeEntry.withCorporations(pipeEntry.getCorporations().stream()
                .map(c -> c.getId().equals(NEWCO)
                        ? c.withWindUp(c.findWindUp().orElseThrow().withFundsDistributed(null))
                        : c)
                .toList());
        var incompletePipeReq = pipeReq.withWindUpElections(List.of(incompletePipeEntry));
        assertThatThrownBy(() -> windUpFiler(incompletePipeReq, new Asking(), false, corpTax)
                        .filed(newcoFiling))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("windUpElections[0]"));

        errToThrow.set(new InvalidRequestException(
                List.of(ValidationError.of("corporations[1].windUp.cash", "bad purchaser cash"))));
        assertThatThrownBy(() -> windUpFiler(pipeGivenReq, new Asking(), false, throwingCorpTax)
                        .filed(newcoFiling))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("holdings[0].pipeline"));

        // Direct mapPipelineErrors across every path shape and place/holdingIndex combination.
        var pipeHolding = pipeReq.getHoldings().getFirst();
        var pipeAsked = CorporateTaxRequest.builder()
                .year(Y2026)
                .corporations(List.of(pipeReq.getCorporations().getFirst(), corp(NEWCO, 10_000, 0)))
                .build();
        var mappedAll = pipeGivenFiler.mapPipelineErrors(
                new InvalidRequestException(List.of(
                        ValidationError.of("year", "bad year"),
                        ValidationError.of("corporations[]", "empty index"),
                        ValidationError.of("corporations[99]", "out of range"),
                        ValidationError.of("corporations[-1].windUp.cash", "negative"),
                        ValidationError.of("corporations[0].windUp.cash", "on opco"),
                        ValidationError.of("corporations[1].windUp.cash", "on purchaser fact"),
                        ValidationError.of("corporations[1].windUp.fundsDistributed", "on purchaser election"))),
                pipeHolding,
                pipeAsked,
                0);
        assertThat(mappedAll.getErrors())
                .extracting(ValidationError::field)
                .containsExactlyInAnyOrder(
                        "year",
                        "corporations[]",
                        "corporations[99]",
                        "corporations[-1].windUp.cash",
                        "corporations[0].windUp.cash",
                        "holdings[0].pipeline",
                        "windUpElections[0].corporations[1].windUp.fundsDistributed");

        var mappedNullPlace = pipeGivenFiler.mapPipelineErrors(
                new InvalidRequestException(List.of(
                        ValidationError.of("year", "bad year"),
                        ValidationError.of("corporations[1].windUp.fundsDistributed", "on purchaser"))),
                pipeHolding,
                pipeAsked,
                null);
        assertThat(mappedNullPlace.getErrors())
                .extracting(ValidationError::field)
                .containsExactlyInAnyOrder("year", "holdings[0].pipeline");

        var mappedAlienHolding = pipeGivenFiler.mapPipelineErrors(
                new InvalidRequestException(List.of(ValidationError.of("corporations[1].windUp.cash", "alien"))),
                pipeHolding.withSharesAdjustedCostBase(Money.of(123)),
                pipeAsked,
                null);
        assertThat(mappedAlienHolding.getErrors())
                .extracting(ValidationError::field)
                .containsExactly("corporations[1].windUp.cash");
    }

    @Test
    void electingSharesAtDeathEdgesAndSearches() {
        var calc = SharesAtDeathTestUtils.calculator();

        // Two spouse-rollover holdings: one gives subsection70_5ElectedShares, one leaves it out (L138).
        var spouseTwoReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), livingSpouse(SAM, 68)))
                .holdings(List.of(
                        Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OPCO)
                                .passesTo(PassesTo.SPOUSE)
                                .shares(BigDecimal.valueOf(50))
                                .issuedShares(BigDecimal.valueOf(100))
                                .sharesFairMarketValue(Money.of(10_000))
                                .subsection70_5ElectedShares(BigDecimal.ZERO)
                                .build(),
                        Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OTHER_CORP)
                                .passesTo(PassesTo.SPOUSE)
                                .shares(BigDecimal.valueOf(50))
                                .issuedShares(BigDecimal.valueOf(100))
                                .sharesFairMarketValue(Money.of(10_000))
                                .build()))
                .build();
        var spouseTwoResp = calc.calculate(spouseTwoReq);
        assertThat(getRequired(spouseTwoResp.rolledOver(), ALEX)).hasSize(2);

        // Redeemed holding with both s. 83(2) choices refused (lossCarriedBack past excess -> L236, L246).
        var redCorp = corp(OPCO, 20_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.of(5_000), Money.ZERO, Money.ZERO, Money.of(10_000)))
                        .build());
        var redOpenHolding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .way(Way.LOSS_CARRY_BACK)
                .redemption(Redemption.builder()
                        .date(LocalDate.parse("2027-01-01"))
                        .affiliatedImmediatelyAfter(false)
                        .build())
                .build();
        var redAllRefused = singleRequest(person(ALEX, 70, DEATH, 40_000), redCorp, redOpenHolding)
                .withEstates(List.of(Estate.builder()
                        .deceasedId(ALEX)
                        .lossCarriedBack(Money.of(500_000))
                        .build()));
        assertThatThrownBy(() -> calc.calculate(redAllRefused)).isInstanceOf(InvalidRequestException.class);

        // Redeemed holding with nil CDA (false ties true -> L240 false branch) and with CDA (L240 true branch),
        // plus eligibleDividendDesignated given while subsection83_2Elected is left out (L280, L282).
        var nilCdaRed = singleRequest(person(ALEX, 70, DEATH, 40_000), corp(OPCO, 20_000, 0), redOpenHolding);
        assertThat(calc.calculate(nilCdaRed).deceased()).containsKey(ALEX);
        var withCdaRed = singleRequest(person(ALEX, 70, DEATH, 40_000), redCorp, redOpenHolding);
        assertThat(calc.calculate(withCdaRed).deceased()).containsKey(ALEX);
        var givenEligRed = singleRequest(
                person(ALEX, 70, DEATH, 40_000),
                redCorp,
                redOpenHolding.withRedemption(
                        redOpenHolding.findRedemption().orElseThrow().withEligibleDividendDesignated(Money.ZERO)));
        assertThat(requireNonNull(getRequired(
                                        getRequired(calc.calculate(givenEligRed).deceased(), ALEX)
                                                .holdings(),
                                        OPCO)
                                .redemption())
                        .subsection83_2Elected())
                .isFalse();

        // Two deceased: Alex redeemed, Sam wound-up -> redeemedEstates checks both holderId match and mismatch (L303).
        var twoDecRed = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), person(SAM, 70, DEATH, 40_000)))
                .corporations(List.of(redCorp, corp(HOLDCO, 20_000, 0)))
                .holdings(List.of(redOpenHolding, holding(SAM, HOLDCO, 0, Way.DOUBLE_TAX)))
                .build();
        assertThat(calc.calculate(twoDecRed).deceased()).containsKeys(ALEX, SAM);

        // Two subsidiaries in subsidiariesWoundUp (one given, one open -> L336, L424) + family & non-family
        // otherHoldings (L387).
        var sub1Id = CorporationId.of("sub1");
        var sub2Id = CorporationId.of("sub2");
        var sub1 = CorporateTaxYear.builder()
                .id(sub1Id)
                .name("Sub1")
                .windUp(WindUpYear.builder()
                        .cash(Money.of(10_000))
                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                .id(COMMON)
                                .issuedShares(BigDecimal.valueOf(100))
                                .build()))
                        .shareholders(List.of(WindUpYear.Shareholder.builder()
                                .corporationId(HOLDCO)
                                .holdings(List.of(WindUpYear.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(100))
                                        .build()))
                                .build()))
                        .build())
                .build();
        var sub2 = sub1.withId(sub2Id).withName("Sub2");
        var routeParent = CorporateTaxYear.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .windUp(WindUpYear.builder()
                        .cash(Money.of(10_000))
                        .subsidiaries(List.of(
                                Subsidiary.builder().corporationId(sub1Id).build(),
                                Subsidiary.builder().corporationId(sub2Id).build()))
                        .build())
                .build();
        var twoSubsReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 40_000)))
                .corporations(List.of(routeParent, sub1, sub2))
                .subsidiariesWoundUp(List.of(
                        SubsidiaryWoundUp.builder()
                                .corporationId(sub1Id)
                                .propertyDistributed(false)
                                .build(),
                        SubsidiaryWoundUp.builder().corporationId(sub2Id).build()))
                .holdings(List.of(holding(ALEX, HOLDCO, 0, Way.DOUBLE_TAX).withPayoutShare(Rate.of("0.5"))))
                .otherHoldings(List.of(
                        OtherHolding.builder()
                                .corporationId(HOLDCO)
                                .payoutShare(Rate.of("0.25"))
                                .family(true)
                                .build(),
                        OtherHolding.builder()
                                .corporationId(HOLDCO)
                                .payoutShare(Rate.of("0.25"))
                                .family(false)
                                .build(),
                        OtherHolding.builder()
                                .corporationId(sub1Id)
                                .holderCorporationId(HOLDCO)
                                .payoutShare(Rate.ONE)
                                .build(),
                        OtherHolding.builder()
                                .corporationId(sub2Id)
                                .holderCorporationId(HOLDCO)
                                .payoutShare(Rate.ONE)
                                .build()))
                .build();
        assertThat(calc.calculate(twoSubsReq).corporations()).containsKeys(HOLDCO, sub1Id, sub2Id);

        // Static search helpers: searchCapitalDividend(ceiling=null),
        // searchCapitalDividendBounded(ceiling=null/non-null),
        // searchPipelineNote(levelled=true/false, ceiling=null/non-null, ceilingOnward=null/non-null),
        // capitalDividendBand(payoutShare=0).
        var hZero = holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION).withPayoutShare(Rate.ZERO);
        assertThat(ElectingSharesAtDeathCalculator.capitalDividendBand(hZero, WorkingMoney.ZERO))
                .isGreaterThan(WorkingMoney.ZERO);

        var hOne = holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION);
        var foundCd = ElectingSharesAtDeathCalculator.searchCapitalDividend(
                hOne,
                WorkingMoney.ZERO,
                Money.of("0.05"),
                null,
                50,
                x -> LevelledOutcome.builder()
                        .value(Money.of(100).minus(x).toWorking())
                        .level(List.of(x))
                        .tooth(Money.ZERO)
                        .build());
        assertThat(foundCd.value()).isEqualTo(Money.ZERO);

        Optimum.Bounds trivialBounds = new Optimum.Bounds() {
            @Override
            public Optimum.Bounded at(Money x) {
                return Optimum.Bounded.builder()
                        .value(Money.of(-100).toWorking())
                        .tooth(Money.ZERO)
                        .build();
            }

            @Override
            public @Nullable WorkingMoney floorOnward(Money x) {
                return null;
            }

            @Override
            public void tighter(Money x, WorkingMoney wanted) {}

            @Override
            public boolean holds() {
                return true;
            }
        };
        for (var ceiling : new @Nullable Money[] {null, Money.of(100)}) {
            var bounded = ElectingSharesAtDeathCalculator.searchCapitalDividendBounded(
                    hOne,
                    WorkingMoney.ZERO,
                    Money.of("0.05"),
                    ceiling,
                    50,
                    ElectingSharesAtDeathCalculator.BoundedCapitalDividend.builder()
                            .ceilings(trivialBounds)
                            .toHeirs(x -> Money.of(100).minus(x).toWorking())
                            .anchoring(Optimum.Anchoring.builder()
                                    .anchors(List.of(Money.ZERO))
                                    .within(WorkingMoney.of(BigDecimal.ONE))
                                    .build())
                            .lossCarriedBackMargin(WorkingMoney.ZERO)
                            .build());
            assertThat(bounded.value()).isEqualTo(Money.ZERO);
        }

        var pipeBase = DefaultSharesAtDeathCalculator.PipelineNoteSearchScope.builder()
                .holding(hOne)
                .filingNoise(WorkingMoney.ZERO)
                .low(Money.ZERO)
                .high(Money.of("0.05"))
                .levelled(true)
                .limit(50)
                .build();
        var pipeNullCeil = ElectingSharesAtDeathCalculator.searchPipelineNote(
                pipeBase,
                x -> LevelledOutcome.builder()
                        .value(Money.of(100).minus(x).toWorking())
                        .level(List.of(x))
                        .tooth(Money.ZERO)
                        .ceilingOnward(x.isPositive() ? Money.of(100).toWorking() : null)
                        .build());
        assertThat(pipeNullCeil.value()).isEqualTo(Money.ZERO);

        var pipeWithCeil = ElectingSharesAtDeathCalculator.searchPipelineNote(
                pipeBase.toBuilder().ceiling(Money.of(100)).build(),
                x -> LevelledOutcome.builder()
                        .value(Money.of(100).minus(x).toWorking())
                        .level(List.of(x))
                        .tooth(Money.ZERO)
                        .build());
        assertThat(pipeWithCeil.value()).isEqualTo(Money.ZERO);

        var pipeToothed = ElectingSharesAtDeathCalculator.searchPipelineNote(
                pipeBase.toBuilder().levelled(false).build(),
                x -> LevelledOutcome.builder()
                        .value(Money.of(100).minus(x).toWorking())
                        .level(List.of(x))
                        .tooth(Money.ZERO)
                        .build());
        assertThat(pipeToothed.value()).isEqualTo(Money.ZERO);
    }

    @Test
    void filingNoiseNonMonotoneClassedOutsideAssociatesAndWrittenCacheMiss() {
        var personal = PersonalTaxEngineTestUtils.calculator();

        // filingNoise: missing person in withoutShares (L288), provincialTuitionCarriedForward (L313), lawChanges
        // (L316).
        var noiseReq = PersonalTaxRequest.builder()
                .year(Y2026)
                .lawChanges(LawChanges.builder()
                        .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                                .from(Y2026)
                                .rate(Rate.of("0.6666666666666667"))
                                .lowerRateUpTo(Money.of(250_000))
                                .lowerRate(Rate.of("0.5"))
                                .build())
                        .build())
                .people(List.of(person(ALEX, 70, DEATH, 0).toBuilder()
                        .provincialTuitionCarriedForward(Money.of(1_000))
                        .build()))
                .build();
        var emptyPeopleResp = personal.calculate(singleReturns(person(SAM, 70, DEATH, 0)));
        assertThat(DefaultSharesAtDeathCalculator.filingNoise(noiseReq, emptyPeopleResp, personal))
                .isEqualTo(DefaultSharesAtDeathCalculator.tuitionNoise(personal, Province.DEFAULT)
                        .plus(DefaultSharesAtDeathCalculator.LAW_CHANGE_NOISE));

        // hasNonMonotoneFeature: employmentIncomeOwedAtDeath (L345), donationsCarriedForward (L349),
        // ownGiftsCarriedForward (L353), couple medicalExpenses (L362), couple dependant without medicalExpenses
        // (L364).
        assertThat(DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(
                        singleReturns(person(ALEX, 70, DEATH, 0).toBuilder()
                                .employmentIncomeOwedAtDeath(Money.of(500))
                                .build())))
                .isTrue();
        assertThat(DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(
                        singleReturns(person(ALEX, 70, DEATH, 0)).toBuilder()
                                .donationsCarriedForward(Map.of(Year.of(2025), Money.of(500)))
                                .build()))
                .isTrue();
        assertThat(DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(
                        singleReturns(person(ALEX, 70, DEATH, 0).toBuilder()
                                .ownGiftsCarriedForward(Map.of(Year.of(2025), Money.of(500)))
                                .build())))
                .isTrue();
        assertThat(DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(coupleReturns(
                        person(ALEX, 40, DEATH, 0).toBuilder()
                                .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                        .amount(Money.of(500))
                                        .build()))
                                .build(),
                        livingSpouse(SAM, 40))))
                .isTrue();
        assertThat(DefaultSharesAtDeathCalculator.hasNonMonotoneFeature(
                        coupleReturns(person(ALEX, 40, DEATH, 0), livingSpouse(SAM, 40)).toBuilder()
                                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                                        .id(PersonId.of("kid"))
                                        .age(8)
                                        .build()))
                                .build()))
                .isFalse();

        // classed(): 2 corps (one with shareClasses including a 0-issued class, one without),
        // otherHoldings on both (L466), fixedClaims without shareClassId (L517/L523/L524) and with 0-issued class
        // (L524).
        var zeroIssuedClass = ShareClassId.of("zero");
        var classedCorp = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(Money.of(20_000))
                        .shareClasses(List.of(
                                WindUpYear.ClassOfShares.builder()
                                        .id(zeroIssuedClass)
                                        .issuedShares(BigDecimal.ZERO)
                                        .paidUpCapital(Money.of(100))
                                        .redemptionValue(Money.of(1_000))
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(PREF)
                                        .issuedShares(BigDecimal.valueOf(100))
                                        .paidUpCapital(Money.of(500))
                                        .redemptionValue(Money.of(5_000))
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .issuedShares(BigDecimal.valueOf(100))
                                        .paidUpCapital(Money.of(100))
                                        .build()))
                        .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                .holderId(ALEX)
                                .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                .holdings(List.of(
                                        WindUpYear.SharesOfAClass.builder()
                                                .shareClassId(PREF)
                                                .shares(BigDecimal.valueOf(100))
                                                .build(),
                                        WindUpYear.SharesOfAClass.builder()
                                                .shareClassId(COMMON)
                                                .shares(BigDecimal.valueOf(100))
                                                .build()))
                                .build()))
                        .build())
                .build();
        var classedReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 0)))
                .corporations(List.of(classedCorp, corp(OTHER_CORP, 10_000, 0)))
                .fixedClaims(List.of(
                        FixedClaim.builder()
                                .id("unclassed")
                                .corporationId(OPCO)
                                .redemptionValue(Money.of(1_000))
                                .build(),
                        FixedClaim.builder()
                                .id("zeroClaim")
                                .corporationId(OPCO)
                                .shareClassId(zeroIssuedClass)
                                .build(),
                        FixedClaim.builder()
                                .id("prefClaim")
                                .corporationId(OPCO)
                                .shareClassId(PREF)
                                .build()))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.DOUBLE_TAX)
                        .withFixedClaimShares(List.of(
                                FixedClaimShare.builder()
                                        .claimId("unclassed")
                                        .share(Rate.ONE)
                                        .build(),
                                FixedClaimShare.builder()
                                        .claimId("zeroClaim")
                                        .share(Rate.ONE)
                                        .build(),
                                FixedClaimShare.builder()
                                        .claimId("prefClaim")
                                        .share(Rate.ONE)
                                        .build()))))
                .otherHoldings(List.of(
                        OtherHolding.builder()
                                .corporationId(OTHER_CORP)
                                .payoutShare(Rate.of("0.5"))
                                .build(),
                        OtherHolding.builder()
                                .corporationId(OPCO)
                                .holderId(SAM)
                                .payoutShare(Rate.ZERO)
                                .build()))
                .build();
        var classed = DefaultSharesAtDeathCalculator.classed(classedReq);
        assertThat(classed.getHoldings().getFirst().findSharesPaidUpCapital()).contains(Money.of(600));

        // withOutsideAssociates: duplicate group name in group (L628), sibling outside group + unrelated (L636),
        // all 3 combinations of outside.isEmpty() && others.isEmpty() (L640).
        var cA = corp(CorporationId.of("a"), 1_000, 0).withAssociatedGroup("g1");
        var cB = corp(CorporationId.of("b"), 1_000, 0).withAssociatedGroup("g1");
        var cC = corp(CorporationId.of("c"), 1_000, 0).withAssociatedGroup("g1");
        var cD = corp(CorporationId.of("d"), 1_000, 0).withAssociatedGroup("g2");
        var cE = corp(CorporationId.of("e"), 1_000, 0).withAssociatedGroup("g3");
        var cF = corp(CorporationId.of("f"), 1_000, 0);
        var assocReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 0)))
                .corporations(List.of(cA, cB, cC, cD, cE, cF))
                .outsideAssociates(List.of(OutsideAssociate.builder()
                        .corporationId(CorporationId.of("ext"))
                        .associatedGroup("g2")
                        .taxableCapital(Money.of(1_000_000))
                        .build()))
                .holdings(List.of(holding(ALEX, cA.getId(), 0, Way.DOUBLE_TAX)))
                .build();
        var withAssoc = DefaultSharesAtDeathCalculator.withOutsideAssociates(assocReq, List.of(cA, cB, cD, cE, cF));
        assertThat(withAssoc.get(0).findOutsideAssociates()).isPresent();
        assertThat(withAssoc.get(1).findOutsideAssociates()).isEmpty();
        assertThat(withAssoc.get(2).findOutsideAssociates()).isPresent();
        assertThat(withAssoc.get(3).findOutsideAssociates()).isEmpty();
        assertThat(withAssoc.get(4).findOutsideAssociates()).isEmpty();

        // calculate(Elected, Asking) when asking.finalReturnsWritten is non-null but for a different request (L673).
        var pure = pure(CorporateTaxTestUtils.calculator());
        var simple = singleRequest(
                person(ALEX, 70, DEATH, 20_000), corp(OPCO, 10_000, 0), holding(ALEX, OPCO, 0, Way.DOUBLE_TAX));
        var asking = new Asking();
        var withWindUps = pure.withWindUpElections(simple, asking);
        var written = pure.withFinalReturnElections(withWindUps, asking);
        assertThat(pure.calculate(Elected.of(written, List.of()), asking)).isNotNull();
        var altered = written.withHoldings(
                List.of(written.getHoldings().getFirst().withSharesAdjustedCostBase(Money.of(100))));
        assertThat(pure.calculate(Elected.of(altered, List.of()), asking)).isNotNull();
    }

    @Test
    void withCapitalDividendsAlignmentAndReRun() {
        var pure = pure(CorporateTaxTestUtils.calculator());
        CapitalDividendSearcher fastSearcher = (h, noise, high, ceiling, limit, eval) -> {
            Money pick = h.getPayoutShare().equals(Rate.of("0.4"))
                    ? Money.of(300)
                    : h.getSharesAdjustedCostBase().isPositive() ? Money.of(150) : Money.of(250);
            return CapitalDividendFound.builder()
                    .value(pick.min(high))
                    .convergence(Convergence.NONE)
                    .build();
        };
        var cdaCorp = corp(OPCO, 10_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.ZERO, Money.ZERO, Money.of(5_000)))
                        .build());

        // 1. One deceased redeemed, one wound-up -> withCapitalDividends skips redeemed person (L913).
        var mixRedReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), person(SAM, 70, DEATH, 40_000)))
                .corporations(List.of(corp(OTHER_CORP, 10_000, 0), cdaCorp))
                .holdings(List.of(
                        Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OTHER_CORP)
                                .way(Way.DOUBLE_TAX)
                                .redemption(Redemption.builder()
                                        .date(LocalDate.parse("2027-01-01"))
                                        .subsection83_2Elected(false)
                                        .eligibleDividendDesignated(Money.ZERO)
                                        .affiliatedImmediatelyAfter(false)
                                        .build())
                                .build(),
                        holding(SAM, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)))
                .build();
        var mixRes = pure.withCapitalDividends(mixRedReq, new Asking(), fastSearcher);
        assertThat(mixRes.getHoldings().get(1).findFiftyPercentSolutionCapitalDividend())
                .isPresent();

        // 2. Two holdings on same corp with different given line 100s -> alignCoHoldersLine100 skips (L987).
        var conflictReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), person(SAM, 70, DEATH, 40_000)))
                .corporations(List.of(cdaCorp))
                .holdings(List.of(
                        holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                                .withPayoutShare(Rate.of("0.5"))
                                .withFiftyPercentSolutionCapitalDividend(Money.of(100)),
                        holding(SAM, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                                .withPayoutShare(Rate.of("0.5"))
                                .withFiftyPercentSolutionCapitalDividend(Money.of(200))))
                .build();
        assertThat(pure.withCapitalDividends(conflictReq, new Asking(), fastSearcher)
                        .getHoldings()
                        .get(0)
                        .findFiftyPercentSolutionCapitalDividend())
                .contains(Money.of(100));

        // 3. Three holdings on same corp (Alex x1 + Sam x2, all open) with different optimal line 100s ->
        // hits L991 false, L994, L996 (binding==null, limit<binding, limit>=binding), L1005 (true & false).
        // Also two open holdings on a 0-CDA corp -> hits L996 (limit==null) and L1001 (binding==null).
        var noCdaCorp = corp(OTHER_CORP, 10_000, 0);
        var threeOpenReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), person(SAM, 70, DEATH, 40_000)))
                .corporations(List.of(cdaCorp, noCdaCorp))
                .holdings(List.of(
                        holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION).withPayoutShare(Rate.of("0.4")),
                        holding(SAM, OPCO, 2_500, Way.FIFTY_PERCENT_SOLUTION).withPayoutShare(Rate.of("0.3")),
                        holding(SAM, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION).withPayoutShare(Rate.of("0.3")),
                        holding(ALEX, OTHER_CORP, 0, Way.FIFTY_PERCENT_SOLUTION).withPayoutShare(Rate.of("0.5")),
                        holding(SAM, OTHER_CORP, 0, Way.FIFTY_PERCENT_SOLUTION).withPayoutShare(Rate.of("0.5"))))
                .build();
        var alignedOpen = pure.withCapitalDividends(threeOpenReq, new Asking(), fastSearcher);
        var l0 = alignedOpen.getHoldings().get(0).findFiftyPercentSolutionCapitalDividend();
        var l1 = alignedOpen.getHoldings().get(1).findFiftyPercentSolutionCapitalDividend();
        var l2 = alignedOpen.getHoldings().get(2).findFiftyPercentSolutionCapitalDividend();
        assertThat(l0).isPresent().isEqualTo(l1).isEqualTo(l2);

        // 4. Multi-holding re-run (L934 false, L943, L946 all 4 branches):
        // Alex holds OPCO (shared with Sam who gives line 100 = $100 -> Alex aligned & in changed),
        // HOLDCO (CDA, open -> limit!=null && left.contains), OTHER_CORP (0 CDA -> limit==null),
        // and corpD (CDA, line 100 given -> !left.contains).
        var corpB = corp(HOLDCO, 10_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.ZERO, Money.ZERO, Money.of(4_000)))
                        .build());
        var corpDId = CorporationId.of("corpd");
        var corpD = corp(corpDId, 10_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.ZERO, Money.ZERO, Money.of(4_000)))
                        .build());
        var reRunReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), person(SAM, 70, DEATH, 40_000)))
                .corporations(List.of(cdaCorp, corpB, noCdaCorp, corpD))
                .holdings(List.of(
                        holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION).withPayoutShare(Rate.of("0.5")),
                        holding(ALEX, HOLDCO, 0, Way.FIFTY_PERCENT_SOLUTION),
                        holding(ALEX, OTHER_CORP, 0, Way.FIFTY_PERCENT_SOLUTION),
                        holding(ALEX, corpDId, 0, Way.FIFTY_PERCENT_SOLUTION)
                                .withFiftyPercentSolutionCapitalDividend(Money.of(200)),
                        holding(SAM, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                                .withPayoutShare(Rate.of("0.5"))
                                .withFiftyPercentSolutionCapitalDividend(Money.of(100))))
                .build();
        var reRunAligned = pure.withCapitalDividends(reRunReq, new Asking(), fastSearcher);
        assertThat(reRunAligned.getHoldings().get(0).findFiftyPercentSolutionCapitalDividend())
                .contains(Money.of(100));
        assertThat(reRunAligned.getHoldings().get(1).findFiftyPercentSolutionCapitalDividend())
                .isPresent();
    }

    @Test
    void pipelineRoutesNotesLossCarriedBackRedemptionAndWindUpHelpers() {
        var pure = pure(CorporateTaxTestUtils.calculator());

        // withPipelineRoutes & withPipelineNotes: 3 holdings (no pipeline, pipeline given, pipeline open -> L1051,
        // L1085).
        var c1 = corp(OPCO, 20_000, 1_000);
        var c2 = corp(HOLDCO, 20_000, 1_000);
        var c3 = corp(OTHER_CORP, 20_000, 1_000);
        var pipeMixedReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), person(SAM, 70, DEATH, 40_000)))
                .corporations(List.of(c1, c2, c3))
                .holdings(List.of(
                        holding(SAM, OTHER_CORP, 0, Way.DOUBLE_TAX),
                        holding(ALEX, OPCO, 0, Way.PIPELINE)
                                .withPipeline(Holding.Pipeline.builder()
                                        .purchaserCorporationId(NEWCO)
                                        .distributedOnWindingUp(false)
                                        .propertyDistributed(false)
                                        .note(Money.of(10_000))
                                        .build()),
                        holding(ALEX, HOLDCO, 0, Way.PIPELINE)
                                .withPipeline(Holding.Pipeline.builder()
                                        .purchaserCorporationId(CorporationId.of("newco2"))
                                        .distributedOnWindingUp(false)
                                        .build())))
                .build();
        var pipeAsking = new Asking();
        var routesFilled = pure.withPipelineRoutes(
                pipeMixedReq,
                pipeAsking,
                ElectingSharesAtDeathCalculator::searchCapitalDividend,
                ElectingSharesAtDeathCalculator::searchLossCarriedBack,
                ElectingSharesAtDeathCalculator::searchPipelineNote);
        assertThat(routesFilled
                        .getHoldings()
                        .get(2)
                        .findPipeline()
                        .orElseThrow()
                        .findPropertyDistributed())
                .isPresent();
        var notesFilled = pure.withPipelineNotes(
                routesFilled,
                pipeAsking,
                ElectingSharesAtDeathCalculator::searchCapitalDividend,
                ElectingSharesAtDeathCalculator::searchLossCarriedBack,
                ElectingSharesAtDeathCalculator::searchPipelineNote);
        assertThat(notesFilled.getHoldings().get(2).findPipeline().orElseThrow().findNote())
                .isPresent();

        // Pre-populated asking.heldCache with pipeline!=null and empty pipelineRoutes/pipelineNotes -> L1055 & L1089
        // null.
        var openPipeReq = pipelineRequest(null, null, false, Way.PIPELINE);
        var emptyChoiceAsking = new Asking();
        var fullPipeAsking = new Asking();
        pure.withPipelineNotes(
                openPipeReq,
                fullPipeAsking,
                ElectingSharesAtDeathCalculator::searchCapitalDividend,
                ElectingSharesAtDeathCalculator::searchLossCarriedBack,
                ElectingSharesAtDeathCalculator::searchPipelineNote);
        var cachedHeld = fullPipeAsking.heldCache.get(ALEX);
        if (cachedHeld == null) {
            var tax = corporateTax(openPipeReq.getCorporations().getFirst());
            var dummyPipe = DefaultSharesAtDeathCalculator.PipelineHeld.builder()
                    .purchaserCorporationId(NEWCO)
                    .distributedOnWindingUp(false)
                    .propertyDistributed(false)
                    .hardCost(Money.ZERO)
                    .adjustedCostBase(Money.ZERO)
                    .note(Money.ZERO)
                    .paidUpCapital(Money.ZERO)
                    .paidUpCapitalDeducted(Money.ZERO)
                    .costs(Money.ZERO)
                    .noteRepaid(Money.ZERO)
                    .group(Map.of(NEWCO, tax))
                    .purchaserYear(openPipeReq.getCorporations().getFirst())
                    .purchaserPaid(tax.getWindUp())
                    .build();
            cachedHeld = List.of(Held.builder()
                    .corporationId(OPCO)
                    .value(Money.of(10_000))
                    .adjustedCostBase(Money.ZERO)
                    .gain(Money.of(10_000))
                    .windUp(tax.getWindUp())
                    .limitedWindUp(tax.getWindUp())
                    .windUpClasses(List.of())
                    .limitedClasses(List.of())
                    .wholeTax(tax)
                    .limitedGroup(Map.of(OPCO, tax))
                    .residual(Money.of(10_000))
                    .limitedResidual(Money.of(10_000))
                    .residualShare(Ratio.ONE)
                    .pipeline(dummyPipe)
                    .build());
        }
        emptyChoiceAsking.heldCache.put(ALEX, cachedHeld);
        assertThat(pure.withPipelineRoutes(
                                openPipeReq,
                                emptyChoiceAsking,
                                ElectingSharesAtDeathCalculator::searchCapitalDividend,
                                ElectingSharesAtDeathCalculator::searchLossCarriedBack,
                                ElectingSharesAtDeathCalculator::searchPipelineNote)
                        .getHoldings()
                        .getFirst()
                        .findPipeline()
                        .orElseThrow()
                        .findPropertyDistributed())
                .isEmpty();
        assertThat(pure.withPipelineNotes(
                                openPipeReq,
                                emptyChoiceAsking,
                                ElectingSharesAtDeathCalculator::searchCapitalDividend,
                                ElectingSharesAtDeathCalculator::searchLossCarriedBack,
                                ElectingSharesAtDeathCalculator::searchPipelineNote)
                        .getHoldings()
                        .getFirst()
                        .findPipeline()
                        .orElseThrow()
                        .findNote())
                .isEmpty();

        // lossCarriedBackLeft: unvalidated person with holding 0 = LOSS_CARRY_BACK and holding 1 = DOUBLE_TAX (L1130),
        // and answeredWays with settled.cut() == true (L1145).
        var rdtohCorp = corp(OPCO, 20_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.ZERO, Money.of(3_000), Money.ZERO))
                        .build());
        var cutLcbReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 40_000)).withDonations(Money.of(1_000)))
                .corporations(List.of(rdtohCorp))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.LOSS_CARRY_BACK)
                        .withDistributions(Distributions.builder()
                                .windUp(dist(0, 0, 0, 5_000))
                                .build())))
                .build();
        assertThat(pure.lossCarriedBackLeft(
                        cutLcbReq, new Asking(), ElectingSharesAtDeathCalculator::searchLossCarriedBack))
                .isEmpty();

        var mixedWaysUnval = cutLcbReq.withHoldings(List.of(
                holding(ALEX, OPCO, 0, Way.LOSS_CARRY_BACK).withPayoutShare(Rate.of("0.5")),
                holding(ALEX, OPCO, 0, Way.DOUBLE_TAX).withPayoutShare(Rate.of("0.5"))));
        assertThat(pure.lossCarriedBackLeft(
                        mixedWaysUnval, new Asking(), ElectingSharesAtDeathCalculator::searchLossCarriedBack))
                .isEmpty();

        // withLossCarriedBack: one deceased DOUBLE_TAX (L1160 false), another LOSS_CARRY_BACK with lossCarriedBack
        // given (L1161 false), plus partial carry-back with 2 estates (one picked, one not -> L1173 true & false).
        var twoWayLcb = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), person(SAM, 70, DEATH, 40_000)))
                .corporations(List.of(corp(OPCO, 20_000, 0), corp(HOLDCO, 20_000, 0)))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.DOUBLE_TAX), holding(SAM, HOLDCO, 0, Way.LOSS_CARRY_BACK)))
                .estates(List.of(Estate.builder()
                        .deceasedId(SAM)
                        .lossCarriedBack(Money.of(1_000))
                        .build()))
                .build();
        assertThat(pure.withLossCarriedBack(
                        twoWayLcb, new Asking(), ElectingSharesAtDeathCalculator::searchLossCarriedBack))
                .isEqualTo(twoWayLcb);

        var child = PersonId.of("child");
        var partialCouple = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Y2026)
                        .couple(true)
                        .supportingPersons(true)
                        .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                                .id(child)
                                .age(5)
                                .build()))
                        .people(List.of(
                                person(ALEX, 40, DEATH, 100_000),
                                PersonalTaxRequest.Taxpayer.builder()
                                        .id(SAM)
                                        .name("Sam")
                                        .age(40)
                                        .birthDate(LocalDate.parse("1986-01-01"))
                                        .dateOfDeath(DEATH)
                                        .employmentIncome(Money.of(163_000))
                                        .pensionableEarnings(Money.of(163_000))
                                        .pensionableMonths(6)
                                        .childCarePayments(List.of(PersonalTaxRequest.ChildCarePayment.builder()
                                                .dependantId(child)
                                                .amount(Money.of(8_000))
                                                .build()))
                                        .build()))
                        .build())
                .corporations(List.of(corp(OPCO, 320_000, 120_000), corp(HOLDCO, 20_000, 0)))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.LOSS_CARRY_BACK), holding(SAM, HOLDCO, 0, Way.DOUBLE_TAX)))
                .estates(List.of(
                        Estate.builder().deceasedId(SAM).build(),
                        Estate.builder().deceasedId(ALEX).build()))
                .build();
        var withPartial = pure.withLossCarriedBack(
                partialCouple, new Asking(), ElectingSharesAtDeathCalculator::searchLossCarriedBack);
        assertThat(withPartial.getEstates().get(1).findLossCarriedBack()).isPresent();
        assertThat(withPartial.getEstates().get(0).findLossCarriedBack()).isEmpty();

        // withRedemptionEligibleDividends: 2 redeemed holdings (one open & not elected, one elected -> L1200).
        var redEligibleReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 0)))
                .corporations(List.of(corp(OPCO, 10_000, 0), corp(HOLDCO, 10_000, 0)))
                .holdings(List.of(
                        Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OPCO)
                                .redemption(Redemption.builder()
                                        .date(LocalDate.parse("2027-01-01"))
                                        .subsection83_2Elected(false)
                                        .affiliatedImmediatelyAfter(false)
                                        .build())
                                .build(),
                        Holding.builder()
                                .holderId(ALEX)
                                .corporationId(HOLDCO)
                                .redemption(Redemption.builder()
                                        .date(LocalDate.parse("2027-01-01"))
                                        .subsection83_2Elected(true)
                                        .affiliatedImmediatelyAfter(false)
                                        .build())
                                .build()))
                .build();
        var withRedElig = pure.withRedemptionEligibleDividends(redEligibleReq, new Asking());
        assertThat(withRedElig
                        .getHoldings()
                        .get(0)
                        .findRedemption()
                        .orElseThrow()
                        .findEligibleDividendDesignated())
                .isPresent();
        assertThat(withRedElig
                        .getHoldings()
                        .get(1)
                        .findRedemption()
                        .orElseThrow()
                        .findEligibleDividendDesignated())
                .isEmpty();

        // withWindUpElections: whole already given (L1266 continue), 50% cached with windUp==null (L1282 false).
        var cdaCorp = corp(OPCO, 10_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.ZERO, Money.ZERO, Money.of(5_000)))
                        .build());
        var fiftyReq = singleRequest(
                person(ALEX, 70, DEATH, 0),
                cdaCorp,
                holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                        .withFiftyPercentSolutionCapitalDividend(Money.of(1_000)));
        var wholeOpt = CorporateTaxTestUtils.calculator()
                .optimized(CorporateTaxRequest.builder()
                        .year(Y2026)
                        .corporations(List.of(cdaCorp))
                        .build());
        var wholeEntry = WindUpElections.builder()
                .corporationId(OPCO)
                .corporations(List.of(CorporateTaxElections.of(
                        wholeOpt.request().request().getCorporations().getFirst())))
                .build();
        var partialWuReq = fiftyReq.withWindUpElections(List.of(wholeEntry));
        var wuAsking = new Asking();
        wuAsking.filedCache.put(
                Filing.builder()
                        .corporationId(OPCO)
                        .fiftyPercentSolutionCapitalDividend(Money.of(1_000))
                        .build(),
                Filed.builder()
                        .request(CorporateTaxRequest.builder()
                                .year(Y2026)
                                .corporations(List.of(cdaCorp.withWindUp(null)))
                                .build())
                        .response(wholeOpt.result())
                        .build());
        assertThat(pure.withWindUpElections(partialWuReq, wuAsking).getWindUpElections())
                .hasSize(2);

        // refuseLossCarriedBack with an estate entry for a PersonId not in reported (L2015).
        var ghostEstateReq = singleRequest(
                        person(ALEX, 70, DEATH, 20_000), corp(OPCO, 10_000, 0), holding(ALEX, OPCO, 0, Way.DOUBLE_TAX))
                .withEstates(List.of(Estate.builder()
                        .deceasedId(PersonId.of("ghost"))
                        .lossCarriedBack(Money.of(100))
                        .build()));
        var ghostAsking = new Asking();
        var ghostReady =
                pure.withFinalReturnElections(pure.withWindUpElections(ghostEstateReq, ghostAsking), ghostAsking);
        assertThat(pure.calculated(ghostReady, new Asking()).deceased()).containsKey(ALEX);
    }

    @Test
    void settledEachWayOnTheWindUpsClaimedAndJointlyFiled() {
        var calc = SharesAtDeathTestUtils.calculator();

        // settledEachWay L2187: (a) notPaid > 0 with kept==0 && partIII1==0; (b) redesignated==true with
        // kept==partIII1==notPaid==0.
        var pastMeansReq = singleRequest(
                person(ALEX, 70, DEATH, 40_000),
                corp(OPCO, 10_000, 0),
                holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                        .withDistributions(Distributions.builder()
                                .windUp(dist(0, 0, 0, 12_000))
                                .build()));
        assertThat(calc.calculate(pastMeansReq).deceased()).containsKey(ALEX);

        var redesignatedReq = singleRequest(
                person(ALEX, 70, DEATH, 40_000),
                corp(OPCO, 10_000, 0).withExcessiveDesignationElected(Money.of(5_000)),
                holding(ALEX, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                        .withDistributions(Distributions.builder()
                                .windUp(dist(0, 0, 5_000, 5_000))
                                .build()));
        assertThat(calc.calculate(redesignatedReq).deceased()).containsKey(ALEX);

        // settledEachWay -> paidAs case PIPELINE (L2226) with distributedOnWindingUp=true and false (L2244).
        for (boolean distOnWindUp : new boolean[] {true, false}) {
            var pipeCutReq = pipelineRequest(false, Money.of(10_000), distOnWindUp, Way.DOUBLE_TAX);
            var cutHolding = pipeCutReq
                    .getHoldings()
                    .getFirst()
                    .withDistributions(Distributions.builder()
                            .pipeline(dist(0, 0, 0, 100_000))
                            .build());
            assertThat(calc.calculate(pipeCutReq.withHoldings(List.of(cutHolding)))
                            .deceased())
                    .containsKey(ALEX);
        }

        // onTheWindUps: L2404 (givenByOtherFifty != null), L2410 (limitedByOthers != null), L2426 (paid != own on j=1).
        var cdaA = corp(OPCO, 10_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.ZERO, Money.ZERO, Money.of(5_000)))
                        .build());
        var cdaB = corp(HOLDCO, 10_000, 0)
                .withOpening(Opening.builder()
                        .notional(notional(Money.ZERO, Money.ZERO, Money.ZERO, Money.of(5_000)))
                        .build());
        var multiGivenFifty = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), person(SAM, 70, DEATH, 40_000)))
                .corporations(List.of(cdaA, cdaB))
                .holdings(List.of(
                        holding(ALEX, OPCO, 0, Way.DOUBLE_TAX).withPayoutShare(Rate.of("0.5")),
                        holding(ALEX, HOLDCO, 0, Way.DOUBLE_TAX).withPayoutShare(Rate.of("0.5")),
                        holding(SAM, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                                .withPayoutShare(Rate.of("0.25"))
                                .withFiftyPercentSolutionCapitalDividend(Money.of(500)),
                        holding(SAM, OPCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                                .withPayoutShare(Rate.of("0.25"))
                                .withFiftyPercentSolutionCapitalDividend(Money.of(500)),
                        holding(SAM, HOLDCO, 0, Way.FIFTY_PERCENT_SOLUTION)
                                .withPayoutShare(Rate.of("0.5"))
                                .withFiftyPercentSolutionCapitalDividend(Money.of(500))))
                .build();
        assertThat(calc.calculate(multiGivenFifty).deceased()).containsKeys(ALEX, SAM);

        // onTheWindUps L2436 (paid != own on j=1 when limitedByOthers != null and givenByFifty == null):
        // during withWaysOut, givenByFifty is null while Sam's FIFTY_PERCENT_SOLUTION limits both OPCO and HOLDCO.
        var chosenLimitedTwo = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(person(ALEX, 70, DEATH, 40_000), person(SAM, 70, DEATH, 40_000)))
                .corporations(List.of(cdaA, cdaB))
                .holdings(List.of(
                        holding(ALEX, OPCO, 0, null).withPayoutShare(Rate.of("0.5")),
                        holding(ALEX, HOLDCO, 0, null).withPayoutShare(Rate.of("0.5")),
                        holding(SAM, OPCO, 4_000, Way.FIFTY_PERCENT_SOLUTION).withPayoutShare(Rate.of("0.5")),
                        holding(SAM, HOLDCO, 4_000, Way.FIFTY_PERCENT_SOLUTION).withPayoutShare(Rate.of("0.5"))))
                .build();
        assertThat(calc.calculate(chosenLimitedTwo).deceased()).containsKeys(ALEX, SAM);

        // Run.claimed: fixedClaim on another corp (L2628), 2 fixedClaims on same corp (L2629), missing claimId (L2627).
        var claimedReq = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 0)))
                .corporations(List.of(corp(OTHER_CORP, 10_000, 0), corp(OPCO, 20_000, 0)))
                .fixedClaims(List.of(
                        FixedClaim.builder()
                                .id("otherC")
                                .corporationId(OTHER_CORP)
                                .redemptionValue(Money.of(1_000))
                                .build(),
                        FixedClaim.builder()
                                .id("c1")
                                .corporationId(OPCO)
                                .redemptionValue(Money.of(2_000))
                                .build(),
                        FixedClaim.builder()
                                .id("c2")
                                .corporationId(OPCO)
                                .redemptionValue(Money.of(3_000))
                                .build()))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.DOUBLE_TAX)
                        .withSharesPaidUpCapital(Money.ZERO)
                        .withFixedClaimShares(List.of(
                                FixedClaimShare.builder()
                                        .claimId("c2")
                                        .share(Rate.ONE)
                                        .sharesAdjustedCostBase(Money.ZERO)
                                        .sharesPaidUpCapital(Money.ZERO)
                                        .build(),
                                FixedClaimShare.builder()
                                        .claimId("missing")
                                        .share(Rate.ONE)
                                        .sharesAdjustedCostBase(Money.ZERO)
                                        .sharesPaidUpCapital(Money.ZERO)
                                        .build()))))
                .build();
        assertThat(calc.calculate(claimedReq).deceased()).containsKey(ALEX);

        // jointlyFiled: (1) Alex no gifts (L2989 true), Sam lost gifts on T3 -> raises jointly (L2994 false, L3008
        // true, L3012 true).
        var jointlyRaised = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(
                        person(ALEX, 70, DEATH, 40_000),
                        person(SAM, 70, DEATH, 100_000).toBuilder()
                                .estateGifts(Money.of(150_000))
                                .build()))
                .corporations(List.of(corp(OPCO, 20_000, 0), corp(HOLDCO, 110_000, 100_000)))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.DOUBLE_TAX), holding(SAM, HOLDCO, 50_000, Way.DOUBLE_TAX)))
                .estates(List.of(Estate.builder()
                        .deceasedId(SAM)
                        .donations(Money.of(200_000))
                        .build()))
                .build();
        assertThat(calc.calculate(jointlyRaised).finalReturns().people()).containsKeys(ALEX, SAM);

        // jointlyFiled: (2) Alex small estateGifts fully claimed on final return (estateLeft == 0 -> L2994 true),
        // Sam estateGifts left after final return fully absorbed by T3 (lost == 0 -> L3008 false, L3012 false).
        var jointlyAbsorbed = SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(coupleReturns(
                        person(ALEX, 70, DEATH, 100_000).toBuilder()
                                .estateGifts(Money.of(1_000))
                                .build(),
                        person(SAM, 70, DEATH, 10_000).toBuilder()
                                .estateGifts(Money.of(20_000))
                                .build()))
                .corporations(List.of(corp(OPCO, 20_000, 0), corp(HOLDCO, 100_000, 0)))
                .holdings(List.of(holding(ALEX, OPCO, 0, Way.DOUBLE_TAX), holding(SAM, HOLDCO, 90_000, Way.DOUBLE_TAX)))
                .estates(List.of(
                        Estate.builder()
                                .deceasedId(ALEX)
                                .donations(Money.of(1_000))
                                .build(),
                        Estate.builder()
                                .deceasedId(SAM)
                                .donations(Money.of(20_000))
                                .build()))
                .build();
        assertThat(calc.calculate(jointlyAbsorbed).finalReturns().people()).containsKeys(ALEX, SAM);
    }

    private static DefaultSharesAtDeathCalculator pure(CorporateTaxCalculator corporate) {
        return new DefaultSharesAtDeathCalculator(
                PersonalTaxEngineTestUtils.calculator(),
                EstateIncomeTaxTestUtils.CALCULATOR,
                corporate,
                SharesAtDeathTestUtils.rules(),
                "test");
    }

    private static RunContext runContext(SharesAtDeathRequest request, Asking asking, boolean choosing) {
        var holdings = new LinkedHashMap<PersonId, List<Holding>>();
        for (var h : request.getHoldings()) {
            holdings.computeIfAbsent(h.getHolderId(), _ -> new ArrayList<>()).add(h);
        }
        return RunContext.builder()
                .request(request)
                .asking(asking)
                .choosing(choosing)
                .holdings(holdings)
                .build();
    }

    private static ValueAtDeath valueAtDeath(SharesAtDeathRequest request, Year windUpYear) {
        var ctx = runContext(request, new Asking(), false);
        return new ValueAtDeath(ctx, new PayoutParts(ctx), windUpYear, CorporateTaxTestUtils.calculator());
    }

    private static Redemptions redemptions(SharesAtDeathRequest request, Redemptions.@Nullable Work work) {
        var ctx = runContext(request, new Asking(), false);
        var values = new ValueAtDeath(
                ctx, new PayoutParts(ctx), request.getWindUpYear(), CorporateTaxTestUtils.calculator());
        Redemptions.Work effective = work != null
                ? work
                : new Redemptions.Work() {
                    @Override
                    public List<ClassPart> classes(Holding holding, WindUpPaidOut paid, Money value) {
                        var list = new ArrayList<ClassPart>();
                        for (var s : holding.getFixedClaimShares()) {
                            Money claimVal = request.getFixedClaims().stream()
                                    .filter(c -> c.getCorporationId().equals(holding.getCorporationId())
                                            && c.getId().equals(s.getClaimId()))
                                    .map(c -> c.findRedemptionValue().orElse(Money.ZERO))
                                    .findFirst()
                                    .orElse(Money.ZERO);
                            list.add(ClassPart.builder()
                                    .value(claimVal)
                                    .gain(claimVal.minus(
                                            s.findSharesAdjustedCostBase().orElse(Money.ZERO)))
                                    .dividends(paid.toBuilder()
                                            .fundsDistributed(claimVal)
                                            .build())
                                    .capitalReceivedByTheEstate(Money.ZERO)
                                    .taxableReceivedByTheEstate(Money.ZERO)
                                    .build());
                        }
                        Money restVal = value.minus(
                                        list.stream().map(ClassPart::value).collect(Money.summing()))
                                .atLeastZero();
                        list.add(ClassPart.builder()
                                .value(restVal)
                                .gain(restVal)
                                .dividends(paid.toBuilder()
                                        .fundsDistributed(restVal)
                                        .build())
                                .capitalReceivedByTheEstate(Money.ZERO)
                                .taxableReceivedByTheEstate(Money.ZERO)
                                .build());
                        return list;
                    }

                    @Override
                    public Money gainAtDeath(Holding holding, Money value) {
                        return value.minus(holding.getSharesAdjustedCostBase());
                    }
                };
        return new Redemptions(
                ctx,
                values,
                CorporateTaxTestUtils.calculator(),
                SharesAtDeathTestUtils.rules(),
                request.getWindUpYear(),
                effective);
    }

    private static Redemptions.Work restWork(ClassPart claimPart, ClassPart restPart) {
        return new Redemptions.Work() {
            @Override
            public List<ClassPart> classes(Holding holding, WindUpPaidOut paid, Money value) {
                return List.of(claimPart, restPart);
            }

            @Override
            public Money gainAtDeath(Holding holding, Money value) {
                return value.minus(holding.getSharesAdjustedCostBase());
            }
        };
    }

    private static WindUpFiler windUpFiler(
            SharesAtDeathRequest request, Asking asking, boolean choosing, CorporateTaxCalculator corpTax) {
        var ctx = runContext(request, asking, choosing);
        WindUpFiler.Pipelines pipelines = (h, entry) -> {
            var opCo = request.getCorporations().stream()
                    .filter(c -> c.getId().equals(h.getCorporationId()))
                    .findFirst()
                    .orElseThrow();
            var group = new LinkedHashMap<>(PipelineRules.group(
                    request,
                    h,
                    request.getWindUpYear(),
                    PipelineRules.GroupSpec.builder()
                            .death(ctx.deathOf(h.getHolderId()).orElseThrow())
                            .opCoAtDeath(opCo)
                            .valueAtDeath(opCo.getWindUp().getCash())
                            .note(h.findPipeline().orElseThrow().findNote().orElse(Money.ZERO))
                            .newCoPuc(h.findPipeline().orElseThrow().getPaidUpCapital())
                            .route(h.findPipeline()
                                    .orElseThrow()
                                    .findPropertyDistributed()
                                    .orElse(false))
                            .includeControlAndClosing(true)
                            .build()));
            if (entry != null) {
                entry.getCorporations().forEach(e -> group.computeIfPresent(e.getId(), (_, c) -> e.applyTo(c)));
            }
            return CorporateTaxRequest.builder()
                    .year(request.getWindUpYear())
                    .corporations(List.copyOf(group.values()))
                    .build();
        };
        return new WindUpFiler(ctx, request.getWindUpElections(), request.getWindUpYear(), corpTax, pipelines);
    }

    private static SharesAtDeathRequest pipelineRequest(
            @Nullable Boolean route, @Nullable Money note, boolean distributedOnWindingUp, Way way) {
        return SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(person(ALEX, 70, DEATH, 40_000)))
                .corporations(List.of(corp(OPCO, 60_000, 1_000)))
                .holdings(List.of(holding(ALEX, OPCO, 1_000, way)
                        .withPipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(distributedOnWindingUp)
                                .propertyDistributed(route)
                                .note(note)
                                .build())))
                .build();
    }

    private static SharesAtDeathRequest singleRequest(PersonalTaxRequest.Taxpayer p, CorporateTaxYear c, Holding h) {
        return SharesAtDeathRequest.builder()
                .year(Y2026)
                .windUpYear(Y2026)
                .finalReturns(singleReturns(p))
                .corporations(List.of(c))
                .holdings(List.of(h))
                .build();
    }

    private static PersonalTaxRequest singleReturns(PersonalTaxRequest.Taxpayer p) {
        return PersonalTaxRequest.builder().year(Y2026).people(List.of(p)).build();
    }

    private static PersonalTaxRequest coupleReturns(
            PersonalTaxRequest.Taxpayer first, PersonalTaxRequest.Taxpayer second) {
        return PersonalTaxRequest.builder()
                .year(Y2026)
                .couple(true)
                .people(List.of(first, second))
                .build();
    }

    private static PersonalTaxRequest.Taxpayer person(PersonId id, int age, LocalDate death, long interest) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(id)
                .name(id.value())
                .age(age)
                .dateOfDeath(death)
                .interestAndInvestmentIncome(Money.of(interest))
                .build();
    }

    private static PersonalTaxRequest.Taxpayer livingSpouse(PersonId id, int age) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(id)
                .name(id.value())
                .age(age)
                .build();
    }

    private static CorporateTaxYear corp(CorporationId id, long cash, long puc) {
        return CorporateTaxYear.builder()
                .id(id)
                .name(id.value())
                .windUp(WindUpYear.builder()
                        .cash(Money.of(cash))
                        .paidUpCapital(Money.of(puc))
                        .build())
                .build();
    }

    private static Holding holding(PersonId holder, CorporationId corp, long acb, @Nullable Way way) {
        return Holding.builder()
                .holderId(holder)
                .corporationId(corp)
                .sharesAdjustedCostBase(Money.of(acb))
                .way(way)
                .build();
    }

    private static Distribution dist(long puc, long capital, long eligible, long nonEligible) {
        return Distribution.builder()
                .paidUpCapital(Money.of(puc))
                .capital(Money.of(capital))
                .eligible(Money.of(eligible))
                .nonEligible(Money.of(nonEligible))
                .build();
    }

    private static CorporateTax corporateTax(CorporateTaxYear year) {
        var response = CorporateTaxTestUtils.calculator()
                .calculate(CorporateTaxRequest.builder()
                        .year(Y2026)
                        .corporations(List.of(year))
                        .build());
        return getRequired(response.corporations(), year.getId());
    }

    @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
    private abstract static class DelegatingPersonalTax implements PersonalTaxCalculator {

        private final PersonalTaxCalculator delegate;

        @Override
        public PersonalTaxResponse calculate(PersonalTaxRequest request) {
            return delegate.calculate(request);
        }

        @Override
        public Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(PersonalTaxRequest request) {
            return delegate.optimized(request);
        }

        @Override
        public Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(
                PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
            return delegate.optimized(request, estateGiftsClaimedByEstate);
        }

        @Override
        public Money pensionSplitMargin(Province giver, Province receiver) {
            return delegate.pensionSplitMargin(giver, receiver);
        }

        @Override
        public ProvincialSolverBounds solverBounds(Province province) {
            return delegate.solverBounds(province);
        }

        @Override
        public OptimizedAndGiven optimizedAndGiven(PersonalTaxRequest request) {
            return optimizedAndGiven(request, Map.of());
        }

        @Override
        public OptimizedAndGiven optimizedAndGiven(
                PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
            return delegate.optimizedAndGiven(request, estateGiftsClaimedByEstate);
        }

        @Override
        public PersonalTaxResponse calculate(Elected<PersonalTaxRequest> request) {
            return delegate.calculate(request);
        }

        @Override
        public MarginalRates marginalRates(Year year, Province province, int age) {
            return delegate.marginalRates(year, province, age);
        }

        @Override
        public TablesUsed tablesUsed(Year year) {
            return delegate.tablesUsed(year);
        }
    }

    @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
    private abstract static class DelegatingCorporateTax implements CorporateTaxCalculator {

        private final CorporateTaxCalculator delegate;

        @Override
        public Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized(CorporateTaxRequest request) {
            return delegate.optimized(request);
        }

        @Override
        public CorporateTaxResponse tried(CorporateTaxRequest request, Set<CorporationId> tried) {
            return delegate.tried(request, tried);
        }

        @Override
        public CorporateTaxResponse calculate(Elected<CorporateTaxRequest> request) {
            return delegate.calculate(request);
        }

        @Override
        public TablesUsed tablesUsed(Year year) {
            return delegate.tablesUsed(year);
        }
    }
}
