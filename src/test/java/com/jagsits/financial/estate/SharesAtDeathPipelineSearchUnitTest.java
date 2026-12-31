package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxElections;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxTestDouble;
import com.jagsits.financial.corporate.tax.CorporateTaxTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.DividendRefundLines;
import com.jagsits.financial.corporate.tax.NotionalAccountYear;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Asking;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.CapitalDividendFound;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Filed;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Filing;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Held;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.HoldingKey;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineBasis;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineHeld;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineNoteSearcher;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distribution;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distributions;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Estate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OutsideAssociate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SubsidiaryWoundUp;
import com.jagsits.financial.estate.SharesAtDeathCalculator.WindUpElections;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.Taxpayer;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import com.jagsits.financial.personal.tax.PersonalTaxTestDouble;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Pure-JUnit 5 unit tests for the Layer 2 calculator stubs and the post-mortem pipeline search and rules
 * ({@link PipelineRules}, {@link PipelineNoteEvaluations}, {@link PipelineNoteSearch}, {@link Pipeline}).
 */
class SharesAtDeathPipelineSearchUnitTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final LocalDate DEATH = LocalDate.parse("2026-06-15");
    private static final LocalDate YEAR_END = LocalDate.parse("2026-12-31");
    private static final PersonId ALEX = PersonId.of("p1");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId OPCO_2 = CorporationId.of("opco2");
    private static final CorporationId SUBCO = CorporationId.of("subco");
    private static final CorporationId NEWCO = CorporationId.of("newco");
    private static final CorporationId NEWCO_2 = CorporationId.of("newco2");
    private static final CorporationId OTHER_CORP = CorporationId.of("other");
    private static final ShareClassId PREF = ShareClassId.of("pref");
    private static final ShareClassId COMMON = ShareClassId.of("common");
    private static final ShareClassId COMMON_B = ShareClassId.of("commonB");

    private static final CorporateTax BASE_CORP_TAX = CorporateTaxTestUtils.calculator()
            .calculate(CorporateTaxRequest.builder()
                    .year(YEAR)
                    .corporations(List.of(CorporateTaxYear.builder()
                            .id(OPCO)
                            .name("OpCo")
                            .taxYearEnd(YEAR_END)
                            .windUp(WindUpYear.builder()
                                    .cash(Money.of(100_000))
                                    .paidUpCapital(Money.of(100))
                                    .build())
                            .build()))
                    .build())
            .corporations()
            .get(OPCO);

    private static final PersonalTaxResponse BASE_PERSONAL_RESPONSE = PersonalTaxEngineTestUtils.calculator()
            .calculate(PersonalTaxRequest.builder()
                    .year(YEAR)
                    .people(List.of(taxpayer(ALEX, Money.ZERO)))
                    .build());

    private static final EstateIncomeTaxCalculator.EstateIncomeTax BASE_ESTATE_TAX =
            EstateIncomeTaxTestUtils.calculate(EstateIncomeTaxRequest.builder()
                    .year(YEAR)
                    .dateOfDeath(DEATH)
                    .taxYearEnd(YEAR_END)
                    .build());

    private static final SharesAtDeath.Outcome BASE_OUTCOME = SharesAtDeath.Outcome.builder()
            .finalReturn(BASE_PERSONAL_RESPONSE.people().get(ALEX).tax())
            .estate(BASE_ESTATE_TAX.tax())
            .estateDisposition(SharesAtDeathRules.WindUpDisposition.builder()
                    .proceedsOfDisposition(Money.ZERO)
                    .adjustedCostBase(Money.ZERO)
                    .outlaysAndExpenses(Money.ZERO)
                    .capitalGain(Money.ZERO)
                    .stopLossReduction(Money.ZERO)
                    .build())
            .capitalDividend(Money.ZERO)
            .capitalLossesTransferred(Money.ZERO)
            .capitalGain(Money.ZERO)
            .estateTax(Money.ZERO)
            .taxOnShares(Money.ZERO)
            .toHeirs(Money.ZERO)
            .dividendRefundForgone(Money.ZERO)
            .partIII1Tax(Money.ZERO)
            .finalReturnElections(PersonalTaxElections.builder().build())
            .build();

    private static Taxpayer taxpayer(PersonId id, Money otherIncome) {
        return Taxpayer.builder()
                .id(id)
                .name("Alex")
                .age(75)
                .otherIncome(otherIncome)
                .dateOfDeath(DEATH)
                .build();
    }

    private static CorporateTaxYear simpleOpCo(CorporationId id, Money cash, Money puc) {
        return CorporateTaxYear.builder()
                .id(id)
                .name("OpCo " + id.value())
                .taxYearEnd(YEAR_END)
                .windUp(WindUpYear.builder().cash(cash).paidUpCapital(puc).build())
                .build();
    }

    private static Holding.Pipeline.PipelineBuilder simplePipeline(CorporationId purchaser, boolean distributed) {
        return Holding.Pipeline.builder().purchaserCorporationId(purchaser).distributedOnWindingUp(distributed);
    }

    private static SharesAtDeath calculate(SharesAtDeathRequest request) {
        return SharesAtDeathTestUtils.calculate(request);
    }

    private static WindUpPaidOut windUp(
            Money funds, Money pucRet, Money cap, Money elig, Money nonElig, Money divRefund) {
        return WindUpPaidOut.builder()
                .capitalGain(Money.ZERO)
                .fundsDistributed(funds)
                .paidUpCapitalReturned(pucRet)
                .capitalDividend(cap)
                .eligibleDividend(elig)
                .nonEligibleDividend(nonElig)
                .dividendRefund(divRefund)
                .build();
    }

    private static CorporateTax corpTax(
            WindUpPaidOut windUp, Money partIIITax, Money eligRdtohOpen, Money nonEligRdtohOpen, Money divRefundTotal) {
        var er = NotionalAccountYear.builder()
                .opening(eligRdtohOpen)
                .additions(Money.ZERO)
                .reductions(Money.ZERO)
                .closing(eligRdtohOpen)
                .build();
        var ner = NotionalAccountYear.builder()
                .opening(nonEligRdtohOpen)
                .additions(Money.ZERO)
                .reductions(Money.ZERO)
                .closing(nonEligRdtohOpen)
                .build();
        var refund = DividendRefundLines.builder()
                .eligible(Money.ZERO)
                .nonEligible(divRefundTotal)
                .additionalNonEligible(Money.ZERO)
                .build();
        return requireNonNull(BASE_CORP_TAX).toBuilder()
                .partIIITax(partIIITax)
                .eligibleRdtoh(er)
                .nonEligibleRdtoh(ner)
                .dividendRefund(refund)
                .windUp(windUp)
                .build();
    }

    private static PipelineHeld syntheticPipelineHeld(
            Money note,
            Money noteRepaid,
            Money givenPuc,
            Money hardCost,
            boolean distributed,
            boolean given,
            CorporateTax purchaserTax,
            Map<CorporationId, CorporateTax> others) {
        var group = new LinkedHashMap<CorporationId, CorporateTax>(others);
        group.put(NEWCO, purchaserTax);
        Money newCoPuc = givenPuc.min(hardCost.minus(note).atLeastZero());
        var purchaserYear = CorporateTaxYear.builder()
                .id(NEWCO)
                .name("NewCo")
                .taxYearEnd(YEAR_END)
                .windUp(WindUpYear.builder()
                        .cash(distributed ? Money.ZERO : note.negate())
                        .paidUpCapital(newCoPuc)
                        .build())
                .build();
        return PipelineHeld.builder()
                .purchaserCorporationId(NEWCO)
                .distributedOnWindingUp(distributed)
                .propertyDistributed(false)
                .hardCost(hardCost)
                .adjustedCostBase(hardCost)
                .note(note)
                .paidUpCapital(givenPuc)
                .paidUpCapitalDeducted(givenPuc.minus(newCoPuc))
                .costs(Money.ZERO)
                .noteRepaid(noteRepaid)
                .group(group)
                .purchaserYear(purchaserYear)
                .purchaserPaid(purchaserTax.getWindUp())
                .given(given)
                .build();
    }

    private static Held syntheticHeld(CorporationId corpId, Money value, Money acb, @Nullable PipelineHeld pipeline) {
        var emptyWindUp = windUp(value, Money.of(100), Money.ZERO, Money.ZERO, value.minus(Money.of(100)), Money.ZERO);
        var tax = corpTax(emptyWindUp, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        return Held.builder()
                .corporationId(corpId)
                .value(value)
                .adjustedCostBase(acb)
                .gain(value.minus(acb))
                .windUp(emptyWindUp)
                .limitedWindUp(emptyWindUp)
                .windUpClasses(List.of())
                .limitedClasses(List.of())
                .wholeTax(tax)
                .limitedGroup(Map.of(corpId, tax))
                .residual(value)
                .limitedResidual(value)
                .residualShare(Ratio.ONE)
                .windUpGiven(false)
                .limitedGiven(false)
                .pipeline(pipeline)
                .affiliated(false)
                .build();
    }

    private static SharesAtDeath.Outcome outcomeWith(Money taxOnShares, Money toHeirs) {
        return BASE_OUTCOME.toBuilder()
                .taxOnShares(taxOnShares)
                .toHeirs(toHeirs)
                .build();
    }

    // -------------------------------------------------------------------------
    // 1. Layer 2 Stubs wiring & recording tests
    // -------------------------------------------------------------------------

    @Test
    void stubsRecordAndInterceptCallsWithElectingAndPureCalculators() {
        var personalStub = PersonalTaxTestDouble.delegatingToTestEngine();
        var corporateStub = CorporateTaxTestDouble.delegatingToTestCorporateTax();
        var estateStub = EstateIncomeTaxTestDouble.delegatingToTestEstate();

        var pure = new DefaultSharesAtDeathCalculator(
                personalStub, estateStub, corporateStub, SharesAtDeathTestUtils.rules(), "test");
        var electing = new ElectingSharesAtDeathCalculator(pure);

        var request = SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer(ALEX, Money.of(50_000))))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(YEAR_END)
                        .opening(Opening.builder()
                                .notional(NotionalAccounts.builder()
                                        .grip(Money.ZERO)
                                        .eligibleRdtoh(Money.ZERO)
                                        .nonEligibleRdtoh(Money.of(5_000))
                                        .cda(Money.ZERO)
                                        .cdaNetGains(Money.ZERO)
                                        .cdaLifeInsurance(Money.ZERO)
                                        .cdaCapitalDividendsReceived(Money.ZERO)
                                        .cdaCapitalDividendsPaid(Money.ZERO)
                                        .build())
                                .build())
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(60_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false).build())
                        .build()))
                .build();

        var normalized = SharesAtDeathTestUtils.normalizer().normalize(request);
        var fromStubs = electing.calculate(normalized);
        var fromReal = SharesAtDeathTestUtils.calculate(request);

        assertThat(fromStubs).isEqualTo(fromReal);
        assertThat(personalStub.allRequests()).isNotEmpty();
        assertThat(personalStub.optimizedAndGivenRequests()).isNotEmpty();
        assertThat(corporateStub.allRequests()).isNotEmpty();
        assertThat(corporateStub.optimizedRequests()).isNotEmpty();
        assertThat(estateStub.requests()).isNotEmpty();
        assertThat(electing.tablesUsed(YEAR))
                .isEqualTo(SharesAtDeathTestUtils.calculator().tablesUsed(YEAR));

        // Pure path refusal when windUpElections leaves out NewCo's elections.
        var completeRouteAndNote = normalized.withHoldings(List.of(normalized
                .getHoldings()
                .getFirst()
                .withPipeline(normalized
                        .getHoldings()
                        .getFirst()
                        .findPipeline()
                        .orElseThrow()
                        .withPropertyDistributed(false)
                        .withNote(Money.of(20_000)))));
        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> pure.calculate(Elected.of(completeRouteAndNote, List.of())))
                .satisfies(e ->
                        assertThat(e.getErrors()).anyMatch(err -> err.field().equals("windUpElections")));

        personalStub.clearRecorded();
        corporateStub.clearRecorded();
        estateStub.clearRecorded();
        assertThat(personalStub.allRequests()).isEmpty();
        assertThat(corporateStub.allRequests()).isEmpty();
        assertThat(estateStub.requests()).isEmpty();
    }

    @Test
    void stubsWorkStandaloneAndEnforceUnconfiguredHandlers() {
        var emptyPersonal = PersonalTaxTestDouble.create();
        var personalReq = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(taxpayer(ALEX, Money.ZERO)))
                .build();
        assertThatThrownBy(() -> emptyPersonal.calculate(personalReq))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> emptyPersonal.optimized(personalReq))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> emptyPersonal.optimized(personalReq, Map.of()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> emptyPersonal.optimizedAndGiven(personalReq))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> emptyPersonal.optimizedAndGiven(personalReq, Map.of()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> emptyPersonal.calculate(Elected.of(personalReq, List.of())))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> emptyPersonal.marginalRates(YEAR, Province.ON, 65))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(emptyPersonal.pensionSplitMargin(Province.ON, Province.ON)).isEqualTo(Money.ZERO);
        assertThat(emptyPersonal.tablesUsed(YEAR)).isEqualTo(TablesUsed.NONE);

        var programmedPersonal = PersonalTaxTestDouble.builder()
                .onCalculate(r -> BASE_PERSONAL_RESPONSE)
                .onPensionSplitMargin((g, r) -> Money.of("0.50"))
                .onTablesUsed(y -> TablesUsed.NONE)
                .build();
        assertThat(programmedPersonal.calculate(personalReq)).isSameAs(BASE_PERSONAL_RESPONSE);
        assertThat(programmedPersonal.optimized(personalReq).result()).isSameAs(BASE_PERSONAL_RESPONSE);
        assertThat(programmedPersonal
                        .optimized(personalReq, Map.of(ALEX, Money.of(100)))
                        .result())
                .isSameAs(BASE_PERSONAL_RESPONSE);
        assertThat(programmedPersonal.optimizedAndGiven(personalReq).given()).isSameAs(BASE_PERSONAL_RESPONSE);
        assertThat(programmedPersonal
                        .optimizedAndGiven(personalReq, Map.of(ALEX, Money.of(50)))
                        .given())
                .isSameAs(BASE_PERSONAL_RESPONSE);
        assertThat(programmedPersonal.calculate(Elected.of(personalReq, List.of())))
                .isSameAs(BASE_PERSONAL_RESPONSE);
        assertThat(programmedPersonal.pensionSplitMargin(Province.ON, Province.ON))
                .isEqualTo(Money.of("0.50"));
        assertThat(programmedPersonal.calculateRequests()).hasSize(1);
        assertThat(programmedPersonal.optimizedRequests()).hasSize(1);
        assertThat(programmedPersonal.optimizedWithEstateGiftsCalls()).hasSize(1);
        assertThat(programmedPersonal.optimizedAndGivenRequests()).hasSize(1);
        assertThat(programmedPersonal.optimizedAndGivenWithEstateGiftsCalls()).hasSize(1);
        assertThat(programmedPersonal.electedRequests()).hasSize(1);
        assertThat(programmedPersonal.allRequests()).hasSize(6);

        var emptyCorp = CorporateTaxTestDouble.create();
        var corpReq = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(simpleOpCo(OPCO, Money.of(10_000), Money.of(100))))
                .build();
        assertThatThrownBy(() -> emptyCorp.optimized(corpReq)).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> emptyCorp.tried(corpReq, Set.of(OPCO)))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> emptyCorp.calculate(Elected.of(corpReq, List.of())))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(emptyCorp.tablesUsed(YEAR)).isEqualTo(TablesUsed.NONE);

        var realCorpResp = CorporateTaxTestUtils.calculator().calculate(corpReq);
        var programmedCorp = CorporateTaxTestDouble.builder()
                .onOptimized(r -> Optimized.<CorporateTaxRequest, CorporateTaxResponse>builder()
                        .request(Elected.of(r, List.of()))
                        .result(realCorpResp)
                        .elections(List.of())
                        .build())
                .onTablesUsed(y -> TablesUsed.NONE)
                .build();
        assertThat(programmedCorp.calculate(corpReq)).isSameAs(realCorpResp);
        assertThat(programmedCorp.tried(corpReq, Set.of(OPCO))).isSameAs(realCorpResp);
        assertThat(programmedCorp.calculate(Elected.of(corpReq, List.of()))).isSameAs(realCorpResp);
        assertThat(programmedCorp.optimizedRequests()).hasSize(1);
        assertThat(programmedCorp.triedCalls()).hasSize(1);
        assertThat(programmedCorp.electedRequests()).hasSize(1);

        var emptyEstate = EstateIncomeTaxTestDouble.create();
        var estateReq = EstateIncomeTaxRequest.builder()
                .year(YEAR)
                .dateOfDeath(DEATH)
                .taxYearEnd(YEAR_END)
                .build();
        assertThatThrownBy(() -> emptyEstate.calculate(estateReq)).isInstanceOf(UnsupportedOperationException.class);
        assertThat(emptyEstate.tablesUsed(YEAR)).isEqualTo(TablesUsed.NONE);

        var programmedEstate = EstateIncomeTaxTestDouble.builder()
                .onCalculate(r -> BASE_ESTATE_TAX)
                .onTablesUsed(y -> TablesUsed.NONE)
                .build();
        assertThat(programmedEstate.calculate(estateReq)).isSameAs(BASE_ESTATE_TAX);
        assertThat(programmedEstate.requests()).containsExactly(estateReq);
    }

    // -------------------------------------------------------------------------
    // 2. PipelineRules branch coverage
    // -------------------------------------------------------------------------

    @Test
    void pipelineRulesFindRouteFixedCoversAllElectionCombinations() {
        var noPipelineHolding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .sharesAdjustedCostBase(Money.of(100))
                .build();
        var pipelineHolding =
                noPipelineHolding.withPipeline(simplePipeline(NEWCO, false).build());
        var baseReq = SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer(ALEX, Money.ZERO)))
                        .build())
                .corporations(List.of(simpleOpCo(OPCO, Money.of(50_000), Money.of(100))))
                .holdings(List.of(pipelineHolding))
                .build();

        assertThat(PipelineRules.findRouteFixed(baseReq, noPipelineHolding)).isEmpty();
        assertThat(PipelineRules.findRouteFixed(baseReq, pipelineHolding)).isEmpty();

        // Non-matching purchaser entry is ignored; matching entry with wrong sub id or zero/null bump yields empty.
        var nonMatchingAndZeroBump = baseReq.toBuilder()
                .windUpElections(List.of(
                        WindUpElections.builder()
                                .corporationId(OTHER_CORP)
                                .corporations(List.of(CorporateTaxElections.builder()
                                        .id(OTHER_CORP)
                                        .build()))
                                .build(),
                        WindUpElections.builder()
                                .corporationId(NEWCO)
                                .corporations(List.of(CorporateTaxElections.builder()
                                        .id(NEWCO)
                                        .windUp(CorporateTaxElections.WindUp.builder()
                                                .subsidiaries(List.of(
                                                        CorporateTaxElections.Bump.builder()
                                                                .corporationId(SUBCO)
                                                                .bumpDesignated(Money.of(1_000))
                                                                .build(),
                                                        CorporateTaxElections.Bump.builder()
                                                                .corporationId(OPCO)
                                                                .bumpDesignated(Money.ZERO)
                                                                .build(),
                                                        CorporateTaxElections.Bump.builder()
                                                                .corporationId(OPCO)
                                                                .build()))
                                                .build())
                                        .build()))
                                .build()))
                .build();
        assertThat(PipelineRules.findRouteFixed(nonMatchingAndZeroBump, pipelineHolding))
                .isEmpty();

        // Positive bump on purchaser -> Optional.of(true).
        var bumpEntry = WindUpElections.builder()
                .corporationId(NEWCO)
                .corporations(List.of(CorporateTaxElections.builder()
                        .id(NEWCO)
                        .windUp(CorporateTaxElections.WindUp.builder()
                                .subsidiaries(List.of(CorporateTaxElections.Bump.builder()
                                        .corporationId(OPCO)
                                        .bumpDesignated(Money.of(5_000))
                                        .build()))
                                .build())
                        .build()))
                .build();
        assertThat(PipelineRules.findRouteFixed(
                        baseReq.toBuilder().windUpElections(List.of(bumpEntry)).build(), pipelineHolding))
                .contains(true);

        // OpCo payout elected -> Optional.of(false).
        var payoutEntry = WindUpElections.builder()
                .corporationId(NEWCO)
                .corporations(List.of(CorporateTaxElections.builder()
                        .id(OPCO)
                        .windUp(CorporateTaxElections.WindUp.builder()
                                .fundsDistributed(Money.of(50_000))
                                .build())
                        .build()))
                .build();
        assertThat(PipelineRules.findRouteFixed(
                        baseReq.toBuilder()
                                .windUpElections(List.of(payoutEntry))
                                .build(),
                        pipelineHolding))
                .contains(false);

        // Both bump AND OpCo payout elected -> conflict -> Optional.empty().
        var bothReq = baseReq.toBuilder()
                .windUpElections(List.of(bumpEntry, payoutEntry))
                .build();
        assertThat(PipelineRules.findRouteFixed(bothReq, pipelineHolding)).isEmpty();
    }

    @Test
    void pipelineRulesGroupGuardsSubsidiaryAssociatedGroupAndDates() {
        var noPipelineHolding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .sharesAdjustedCostBase(Money.of(100))
                .build();
        var pipelineHolding =
                noPipelineHolding.withPipeline(simplePipeline(NEWCO, false).build());
        var baseFinal = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(taxpayer(ALEX, Money.ZERO)))
                .build();

        var missingCorpReq = SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(baseFinal)
                .holdings(List.of(pipelineHolding))
                .build();
        var basicSpec = PipelineRules.GroupSpec.builder()
                .death(DEATH)
                .valueAtDeath(Money.of(50_000))
                .includeControlAndClosing(true)
                .build();
        assertThat(PipelineRules.group(missingCorpReq, noPipelineHolding, YEAR, basicSpec))
                .isEmpty();
        assertThat(PipelineRules.group(missingCorpReq, pipelineHolding, YEAR, basicSpec))
                .isEmpty();

        // OpCo without windUp -> empty.
        var noWindUpCorp = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(YEAR_END)
                .build();
        var noWindUpReq =
                missingCorpReq.toBuilder().corporations(List.of(noWindUpCorp)).build();
        assertThat(PipelineRules.group(noWindUpReq, pipelineHolding, YEAR, basicSpec))
                .isEmpty();

        // OpCo with subsidiary, distributedOnWindingUp=true, associatedGroup, businessLimitShare, short fiscal year.
        var subDiffGroup = CorporateTaxYear.builder()
                .id(SUBCO)
                .name("SubCo")
                .taxYearEnd(YEAR_END)
                .associatedGroup("other-group")
                .businessLimitShare(Rate.ONE)
                .windUp(WindUpYear.builder()
                        .cash(Money.of(20_000))
                        .paidUpCapital(Money.of(100))
                        .build())
                .build();
        var opCoWithSub = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearStart(LocalDate.parse("2026-11-01"))
                .taxYearEnd(YEAR_END)
                .associatedGroup("grp-a")
                .windUp(WindUpYear.builder()
                        .cash(Money.of(50_000))
                        .paidUpCapital(Money.of(100))
                        .distributedOnWindingUp(true)
                        .subsidiaries(List.of(Subsidiary.builder()
                                .corporationId(SUBCO)
                                .payoutShare(Rate.ONE)
                                .build()))
                        .build())
                .build();
        var reqNoShare = SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(baseFinal)
                .corporations(List.of(subDiffGroup, opCoWithSub))
                .holdings(List.of(pipelineHolding))
                .build();

        // SubCo in different associatedGroup with businessLimitShare -> NewCo gets NO businessLimitShare;
        // openingDay (Nov 1) > afterDeath (Jun 16) -> start = Nov 1; route=false preserves distributedOnWindingUp=true.
        var subSpec = PipelineRules.GroupSpec.builder()
                .death(DEATH)
                .opCoAtDeath(noWindUpCorp)
                .valueAtDeath(Money.of(70_000))
                .note(Money.of(10_000))
                .includeControlAndClosing(true)
                .build();
        var groupNoShare = PipelineRules.group(reqNoShare, pipelineHolding, YEAR, subSpec);
        assertThat(groupNoShare).containsKeys(SUBCO, OPCO, NEWCO);
        assertThat(groupNoShare.get(OPCO).getWindUp().isDistributedOnWindingUp())
                .isTrue();
        assertThat(groupNoShare.get(NEWCO).findBusinessLimitShare()).isEmpty();
        assertThat(groupNoShare.get(NEWCO).findTaxYearStart()).contains(LocalDate.parse("2026-11-01"));

        // includeControlAndClosing=false + route=true clears distributedOnWindingUp; opCoAtDeath with no windUp
        // skipped.
        var groupNoClosing = PipelineRules.group(
                reqNoShare,
                pipelineHolding,
                YEAR,
                subSpec.toBuilder().route(true).includeControlAndClosing(false).build());
        assertThat(groupNoClosing.get(OPCO).getWindUp().isDistributedOnWindingUp())
                .isFalse();
        assertThat(groupNoClosing.get(NEWCO).findTaxYearEnd()).isEmpty();

        // route=true with includeControlAndClosing=true and opCoAtDeath=null, death=null -> afterDeath = closingDay -
        // 1.
        var groupNullDeath = PipelineRules.group(
                reqNoShare.withCorporations(
                        List.of(subDiffGroup.withAssociatedGroup("grp-a"), opCoWithSub.withTaxYearStart(null))),
                pipelineHolding,
                YEAR,
                subSpec.toBuilder().death(null).opCoAtDeath(null).route(true).build());
        assertThat(groupNullDeath.get(NEWCO).findBusinessLimitShare()).contains(Rate.ZERO);
        assertThat(groupNullDeath.get(NEWCO).findTaxYearStart()).contains(LocalDate.parse("2026-12-30"));

        // death == closingDay -> death.plusDays(1).isBefore(closingDay) is false -> afterDeath = closingDay - 1.
        var groupDeathOnClosing = PipelineRules.group(
                reqNoShare.withCorporations(List.of(opCoWithSub.withTaxYearStart(null))),
                pipelineHolding,
                YEAR,
                subSpec.toBuilder().death(YEAR_END).route(true).build());
        assertThat(groupDeathOnClosing.get(NEWCO).findTaxYearStart()).contains(LocalDate.parse("2026-12-30"));
    }

    @Test
    void pipelineRulesShareHoldingsForPurchaserCoversClassedFixedAndResidualBranches() {
        var pipelineHolding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .sharesAdjustedCostBase(Money.of(100))
                .pipeline(simplePipeline(NEWCO, false).build())
                .build();
        var baseFinal = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(taxpayer(ALEX, Money.ZERO)))
                .build();

        // Case 1: anyRemainingGiven = true, 3 classes: pref (fixed, remaining=false), common (remaining=true,
        // issuedShares null -> reads shareholders + otherShareholders), commonB (remaining=null, issuedShares=0 -> 1).
        var opCo1 = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(YEAR_END)
                .windUp(WindUpYear.builder()
                        .cash(Money.of(100_000))
                        .shareClasses(List.of(
                                WindUpYear.ClassOfShares.builder()
                                        .id(PREF)
                                        .issuedShares(BigDecimal.valueOf(100))
                                        .paidUpCapital(Money.of(1_000))
                                        .redemptionValue(Money.of(30_000))
                                        .remainingProperty(false)
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(Money.of(100))
                                        .remainingProperty(true)
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(COMMON_B)
                                        .issuedShares(BigDecimal.ZERO)
                                        .paidUpCapital(Money.ZERO)
                                        .build()))
                        .shareholders(List.of(WindUpYear.Shareholder.builder()
                                .corporationId(OTHER_CORP)
                                .holdings(List.of(WindUpYear.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(40))
                                        .build()))
                                .build()))
                        .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                .holderId(ALEX)
                                .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(60))
                                        .build()))
                                .build()))
                        .build())
                .build();
        var classedSpec = PipelineRules.GroupSpec.builder()
                .death(DEATH)
                .valueAtDeath(Money.of(100_000))
                .includeControlAndClosing(true)
                .build();
        var g1 = PipelineRules.group(
                SharesAtDeathRequest.builder()
                        .year(YEAR)
                        .finalReturns(baseFinal)
                        .corporations(List.of(opCo1))
                        .holdings(List.of(pipelineHolding))
                        .build(),
                pipelineHolding,
                YEAR,
                classedSpec);
        var holdings1 = g1.get(OPCO).getWindUp().getShareholders().getFirst().getHoldings();
        assertThat(holdings1).hasSize(3);
        assertThat(holdings1.get(0).getAdjustedCostBase()).isEqualTo(Money.of(30_000));
        assertThat(holdings1.get(1).getAdjustedCostBase()).isEqualTo(Money.of(70_000));
        assertThat(holdings1.get(1).getShares()).isEqualByComparingTo("100");
        assertThat(holdings1.get(2).getShares()).isEqualByComparingTo("1");

        // Case 2: anyRemainingGiven = false, single class with redemptionValue -> classes.size() == 1 makes it
        // residual.
        var opCoSingleFixed = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(YEAR_END)
                .windUp(WindUpYear.builder()
                        .cash(Money.of(100_000))
                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                .id(PREF)
                                .issuedShares(BigDecimal.TEN)
                                .paidUpCapital(Money.of(100))
                                .redemptionValue(Money.of(30_000))
                                .build()))
                        .build())
                .build();
        var g2 = PipelineRules.group(
                SharesAtDeathRequest.builder()
                        .year(YEAR)
                        .finalReturns(baseFinal)
                        .corporations(List.of(opCoSingleFixed))
                        .holdings(List.of(pipelineHolding))
                        .build(),
                pipelineHolding,
                YEAR,
                classedSpec);
        assertThat(g2.get(OPCO)
                        .getWindUp()
                        .getShareholders()
                        .getFirst()
                        .getHoldings()
                        .getFirst()
                        .getAdjustedCostBase())
                .isEqualTo(Money.of(100_000));

        // Case 3: anyRemainingGiven = false, two classes (one fixed, one non-fixed) -> redemption.isEmpty() decides.
        var opCoTwo = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(YEAR_END)
                .windUp(WindUpYear.builder()
                        .cash(Money.of(100_000))
                        .shareClasses(List.of(
                                WindUpYear.ClassOfShares.builder()
                                        .id(PREF)
                                        .issuedShares(BigDecimal.TEN)
                                        .paidUpCapital(Money.of(100))
                                        .redemptionValue(Money.of(40_000))
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .issuedShares(BigDecimal.TEN)
                                        .paidUpCapital(Money.of(100))
                                        .build()))
                        .build())
                .build();
        var g3 = PipelineRules.group(
                SharesAtDeathRequest.builder()
                        .year(YEAR)
                        .finalReturns(baseFinal)
                        .corporations(List.of(opCoTwo))
                        .holdings(List.of(pipelineHolding))
                        .build(),
                pipelineHolding,
                YEAR,
                classedSpec);
        var holdings3 = g3.get(OPCO).getWindUp().getShareholders().getFirst().getHoldings();
        assertThat(holdings3.get(0).getAdjustedCostBase()).isEqualTo(Money.of(40_000));
        assertThat(holdings3.get(1).getAdjustedCostBase()).isEqualTo(Money.of(60_000));

        // Case 4: residualIndices.isEmpty() (remainingProperty=false on all classes).
        var opCoNoResidual = opCoSingleFixed.withWindUp(opCoSingleFixed.getWindUp().toBuilder()
                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                        .id(PREF)
                        .issuedShares(BigDecimal.TEN)
                        .paidUpCapital(Money.of(100))
                        .redemptionValue(Money.of(30_000))
                        .remainingProperty(false)
                        .build()))
                .build());
        var g4 = PipelineRules.group(
                SharesAtDeathRequest.builder()
                        .year(YEAR)
                        .finalReturns(baseFinal)
                        .corporations(List.of(opCoNoResidual))
                        .holdings(List.of(pipelineHolding))
                        .build(),
                pipelineHolding,
                YEAR,
                classedSpec);
        assertThat(g4.get(OPCO)
                        .getWindUp()
                        .getShareholders()
                        .getFirst()
                        .getHoldings()
                        .getFirst()
                        .getAdjustedCostBase())
                .isEqualTo(Money.of(30_000));

        // Case 5: residualIndices non-empty, but fixedClaims >= valueAtDeath so residualValue == 0.
        var g5 = PipelineRules.group(
                SharesAtDeathRequest.builder()
                        .year(YEAR)
                        .finalReturns(baseFinal)
                        .corporations(List.of(opCoTwo))
                        .holdings(List.of(pipelineHolding))
                        .build(),
                pipelineHolding,
                YEAR,
                classedSpec.toBuilder().valueAtDeath(Money.of(30_000)).build());
        var holdings5 = g5.get(OPCO).getWindUp().getShareholders().getFirst().getHoldings();
        assertThat(holdings5.get(0).getAdjustedCostBase()).isEqualTo(Money.of(30_000));
        assertThat(holdings5.get(1).getAdjustedCostBase()).isEqualTo(Money.ZERO);
    }

    // -------------------------------------------------------------------------
    // 3. PipelineNoteEvaluations branch coverage
    // -------------------------------------------------------------------------

    @Test
    void pipelineNoteEvaluationsDerivedWindUpsCheckedMatchesAndDetectsMismatch() {
        var hardCost = Money.of(100_000);
        var givenPuc = Money.of(10_000);
        var basis = PipelineBasis.builder()
                .valueAtDeath(hardCost)
                .paidUpCapital(Money.of(100))
                .groundAcb(hardCost)
                .hardCost(hardCost)
                .noteLimit(Money.of(90_000))
                .build();
        var pipe = simplePipeline(NEWCO, false).paidUpCapital(givenPuc).build();
        var opCoTax = corpTax(
                windUp(hardCost, Money.of(100), Money.ZERO, Money.ZERO, Money.of(99_900), Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        Function<Money, PipelineHeld> cleanFiler = note -> {
            Money funds = hardCost.minus(note);
            Money puc = givenPuc.min(hardCost.minus(note));
            var w = windUp(funds, puc, Money.ZERO, Money.ZERO, funds.minus(puc), Money.ZERO);
            return syntheticPipelineHeld(
                    note,
                    note,
                    givenPuc,
                    hardCost,
                    false,
                    false,
                    corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                    Map.of(OPCO, opCoTax));
        };

        // derivedWindUpsChecked = true, matching filer -> succeeds cleanly.
        var checkedOk = new PipelineNoteEvaluations(OPCO, basis, pipe, false, true, cleanFiler);
        checkedOk.at(Money.of(10_000));
        checkedOk.at(Money.of(30_000));
        var derived = checkedOk.at(Money.of(20_000));
        assertThat(derived.purchaserWhole().fundsDistributed()).isEqualTo(Money.of(80_000));
        // Cache hit on filed note.
        assertThat(checkedOk.at(Money.of(10_000)).note()).isEqualTo(Money.of(10_000));

        // Mismatch in purchaserWhole -> throws IllegalStateException.
        var badWhole = new PipelineNoteEvaluations(OPCO, basis, pipe, false, true, note -> {
            var ok = cleanFiler.apply(note);
            if (note.equals(Money.of(20_000))) {
                var diffW = ok.purchaserWhole().toBuilder()
                        .nonEligibleDividend(
                                ok.purchaserWhole().nonEligibleDividend().plus(Money.DOLLAR))
                        .build();
                var diffTax = ok.purchaserTax().withWindUp(diffW);
                var g = new LinkedHashMap<>(ok.group());
                g.put(NEWCO, diffTax);
                return ok.toBuilder().group(g).purchaserPaid(diffW).build();
            }
            return ok;
        });
        badWhole.at(Money.of(10_000));
        badWhole.at(Money.of(30_000));
        assertThatIllegalStateException().isThrownBy(() -> badWhole.at(Money.of(20_000)));

        // Matching purchaserWhole, mismatch in noteRepaid -> throws IllegalStateException.
        var badNoteRepaid = new PipelineNoteEvaluations(OPCO, basis, pipe, false, true, note -> {
            var ok = cleanFiler.apply(note);
            return note.equals(Money.of(20_000))
                    ? ok.toBuilder().noteRepaid(Money.of(19_999)).build()
                    : ok;
        });
        badNoteRepaid.at(Money.of(10_000));
        badNoteRepaid.at(Money.of(30_000));
        assertThatIllegalStateException().isThrownBy(() -> badNoteRepaid.at(Money.of(20_000)));
    }

    @Test
    void pipelineNoteEvaluationsIsInvariantNonDistributedTailCoversAllGuards() {
        var hardCost = Money.of(100_000);
        var givenPuc = Money.of(100_000);
        var basis = PipelineBasis.builder()
                .valueAtDeath(hardCost)
                .paidUpCapital(Money.of(100))
                .groundAcb(hardCost)
                .hardCost(hardCost)
                .noteLimit(hardCost)
                .build();
        var pipe = simplePipeline(NEWCO, false).paidUpCapital(givenPuc).build();
        var opCoTax = corpTax(
                windUp(hardCost, Money.of(100), Money.ZERO, Money.ZERO, Money.of(99_900), Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        var evals = new PipelineNoteEvaluations(OPCO, basis, pipe, false, false, note -> {
            throw new AssertionError("not called");
        });

        Money aNote = Money.of(20_000);
        Money bNote = Money.of(40_000);
        // Full PUC match: funds = 100k - note, pucRet = 100k - note, no dividends.
        var aFull = syntheticPipelineHeld(
                aNote,
                aNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(80_000), Money.of(80_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        var bFull = syntheticPipelineHeld(
                bNote,
                bNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(60_000), Money.of(60_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        assertThat(evals.isInvariantNonDistributedTail(aNote, aFull, bNote, bFull))
                .isTrue();

        // Short PUC match: funds = 70k - note < hardCost - note, pucRet == funds, cap == 0.
        var aShort = syntheticPipelineHeld(
                aNote,
                aNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(50_000), Money.of(50_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        var bShort = syntheticPipelineHeld(
                bNote,
                bNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(30_000), Money.of(30_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        assertThat(evals.isInvariantNonDistributedTail(aNote, aShort, bNote, bShort))
                .isTrue();

        // Guard 1 & 2: noteRepaid != note on a, then on b.
        assertThat(evals.isInvariantNonDistributedTail(
                        aNote, aFull.toBuilder().noteRepaid(Money.of(19_000)).build(), bNote, bFull))
                .isFalse();
        assertThat(evals.isInvariantNonDistributedTail(
                        aNote,
                        aFull,
                        bNote,
                        bFull.toBuilder().noteRepaid(Money.of(39_000)).build()))
                .isFalse();

        // Guard 3: different non-purchaser group.
        var diffOpCoTax = corpTax(
                windUp(Money.of(90_000), Money.of(100), Money.ZERO, Money.ZERO, Money.of(89_900), Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        var bDiffGroup = syntheticPipelineHeld(
                bNote, bNote, givenPuc, hardCost, false, false, bFull.purchaserTax(), Map.of(OPCO, diffOpCoTax));
        assertThat(evals.isInvariantNonDistributedTail(aNote, aFull, bNote, bDiffGroup))
                .isFalse();

        // Guard 4: purchaser netTax differs.
        var bDiffNetTax = syntheticPipelineHeld(
                bNote,
                bNote,
                givenPuc,
                hardCost,
                false,
                false,
                bFull.purchaserTax().toBuilder().partIIITax(Money.of(10)).build(),
                Map.of(OPCO, opCoTax));
        assertThat(evals.isInvariantNonDistributedTail(aNote, aFull, bNote, bDiffNetTax))
                .isFalse();

        // Guard 5: fixedPipelineWindUp differs (capitalDividend differs).
        var bDiffFixed = syntheticPipelineHeld(
                bNote,
                bNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(60_000), Money.of(59_000), Money.of(1_000), Money.ZERO, Money.ZERO, Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        assertThat(evals.isInvariantNonDistributedTail(aNote, aFull, bNote, bDiffFixed))
                .isFalse();

        // Guard 6: funds + note mismatch.
        var bDiffFunds = syntheticPipelineHeld(
                bNote,
                bNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(55_000), Money.of(55_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        assertThat(evals.isInvariantNonDistributedTail(aNote, aFull, bNote, bDiffFunds))
                .isFalse();

        // Guard 7: nonEligibleDividend differs.
        var bDiffNonElig = syntheticPipelineHeld(
                bNote,
                bNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(60_000), Money.of(59_000), Money.ZERO, Money.ZERO, Money.of(1_000), Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        assertThat(evals.isInvariantNonDistributedTail(aNote, aFull, bNote, bDiffNonElig))
                .isFalse();

        // Guard 8 & 9: nonEligMatches false on a, then on b.
        var aBadNonElig = syntheticPipelineHeld(
                aNote,
                aNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(80_000), Money.of(79_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        var bBadNonElig = syntheticPipelineHeld(
                bNote,
                bNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(60_000), Money.of(59_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        assertThat(evals.isInvariantNonDistributedTail(aNote, aBadNonElig, bNote, bFull))
                .isFalse();
        assertThat(evals.isInvariantNonDistributedTail(aNote, aFull, bNote, bBadNonElig))
                .isFalse();

        // Guard 10: opCo fundsDistributed differs (when opCo is NEWCO so sameNonPurchaserGroup passes? Use opCoId=NEWCO
        // with same non-purchaser group to isolate opCoWhole check at L85).
        var evalsSelf = new PipelineNoteEvaluations(NEWCO, basis, pipe, false, false, note -> {
            throw new AssertionError("not called");
        });
        assertThat(evalsSelf.isInvariantNonDistributedTail(aNote, aFull, bNote, bFull))
                .isFalse();

        // fullPuc partial: aNote = 90k (aPuc = 10k == aw.pucRet), bNote = 110k (bPuc = 0 != bw.pucRet = -10k),
        // with funds + note == 100k on both so it reaches L93 (bw.pucRet != bPuc) and L94-98 (shortPuc true!).
        var aPastEdge = syntheticPipelineHeld(
                Money.of(90_000),
                Money.of(90_000),
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(10_000), Money.of(10_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        var bPastEdge = syntheticPipelineHeld(
                Money.of(110_000),
                Money.of(110_000),
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(Money.of(-10_000), Money.of(-10_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        assertThat(evals.isInvariantNonDistributedTail(Money.of(90_000), aPastEdge, Money.of(110_000), bPastEdge))
                .isTrue();

        // shortPuc fails at L94 (aw.pucRet != aw.funds).
        var aShortCap = syntheticPipelineHeld(
                aNote,
                aNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(
                                Money.of(50_000),
                                Money.of(40_000),
                                Money.of(10_000),
                                Money.ZERO,
                                Money.ZERO,
                                Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        var bShortCap = syntheticPipelineHeld(
                bNote,
                bNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(
                                Money.of(30_000),
                                Money.of(20_000),
                                Money.of(10_000),
                                Money.ZERO,
                                Money.ZERO,
                                Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        assertThat(evals.isInvariantNonDistributedTail(aNote, aShortCap, bNote, bShortCap))
                .isFalse();

        // shortPuc fails at L96 (aw.capDiv > 0 while aw.pucRet == aw.funds and nonElig == -capDiv).
        var aCapZeroNet = syntheticPipelineHeld(
                aNote,
                aNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(
                                Money.of(50_000),
                                Money.of(50_000),
                                Money.of(1_000),
                                Money.ZERO,
                                Money.of(-1_000),
                                Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        var bCapZeroNet = syntheticPipelineHeld(
                bNote,
                bNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(
                        windUp(
                                Money.of(30_000),
                                Money.of(30_000),
                                Money.of(1_000),
                                Money.ZERO,
                                Money.of(-1_000),
                                Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO, opCoTax));
        assertThat(evals.isInvariantNonDistributedTail(aNote, aCapZeroNet, bNote, bCapZeroNet))
                .isFalse();
    }

    @Test
    void pipelineNoteEvaluationsOtherCorpsIndependentAndCorpRefundCanTurnByNote() {
        var hardCost = Money.of(100_000);
        var basis = PipelineBasis.builder()
                .valueAtDeath(hardCost)
                .paidUpCapital(Money.of(100))
                .groundAcb(hardCost)
                .hardCost(hardCost)
                .noteLimit(hardCost)
                .build();
        var pipe = simplePipeline(NEWCO, false).build();
        var evals = new PipelineNoteEvaluations(OPCO, basis, pipe, false, false, note -> {
            throw new AssertionError("not called");
        });

        var baseW = windUp(Money.of(50_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(50_000), Money.ZERO);
        var noRdtohPurchaser = corpTax(baseW, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        var eligRdtohPurchaser = corpTax(baseW, Money.ZERO, Money.of(500), Money.ZERO, Money.ZERO);
        var nonEligRdtohPurchaser = corpTax(baseW, Money.ZERO, Money.ZERO, Money.of(500), Money.ZERO);

        assertThat(PipelineNoteEvaluations.noPurchaserRdtoh(noRdtohPurchaser)).isTrue();
        assertThat(PipelineNoteEvaluations.noPurchaserRdtoh(eligRdtohPurchaser)).isFalse();
        assertThat(PipelineNoteEvaluations.noPurchaserRdtoh(nonEligRdtohPurchaser))
                .isFalse();

        // sameNonPurchaserGroup size mismatch vs equal.
        var p1 = syntheticPipelineHeld(
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                hardCost,
                false,
                false,
                noRdtohPurchaser,
                Map.of(OPCO, noRdtohPurchaser));
        var p2 = syntheticPipelineHeld(
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                hardCost,
                false,
                false,
                noRdtohPurchaser,
                Map.of(OPCO, noRdtohPurchaser, SUBCO, noRdtohPurchaser));
        assertThat(PipelineNoteEvaluations.sameNonPurchaserGroup(p1, p2)).isFalse();
        assertThat(evals.otherCorpsIndependentOfNote(p1)).isTrue();

        // Purchaser has RDTOH: test every corpRefundCanTurnByNote branch.
        // 1) Other corp has windUp == null -> independent (true).
        var noWindUpTax = noRdtohPurchaser.toBuilder().windUp(null).build();
        assertThat(evals.otherCorpsIndependentOfNote(syntheticPipelineHeld(
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        hardCost,
                        false,
                        false,
                        eligRdtohPurchaser,
                        Map.of(OPCO, noWindUpTax))))
                .isTrue();

        // 2) Other corp has windUp with dividendRefund == 0 -> independent (true).
        assertThat(evals.otherCorpsIndependentOfNote(syntheticPipelineHeld(
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        hardCost,
                        false,
                        false,
                        nonEligRdtohPurchaser,
                        Map.of(OPCO, noRdtohPurchaser))))
                .isTrue();

        // 3) Non-OpCo subsidiary has positive dividendRefund -> NOT independent (false).
        var subWithRefund = corpTax(
                windUp(Money.of(20_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(20_000), Money.of(500)),
                Money.ZERO,
                Money.ZERO,
                Money.of(500),
                Money.of(500));
        assertThat(evals.otherCorpsIndependentOfNote(syntheticPipelineHeld(
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        hardCost,
                        false,
                        false,
                        eligRdtohPurchaser,
                        Map.of(OPCO, noRdtohPurchaser, SUBCO, subWithRefund))))
                .isFalse();

        // 4) OpCo has positive dividendRefund, elig == 0, tax.dividendRefund.total == windUp.dividendRefund ->
        // independent (true).
        assertThat(evals.otherCorpsIndependentOfNote(syntheticPipelineHeld(
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        hardCost,
                        false,
                        false,
                        eligRdtohPurchaser,
                        Map.of(OPCO, subWithRefund))))
                .isTrue();

        // 5) OpCo has elig > 0, nonElig == 0 -> independent (true).
        var opCoEligOnly = corpTax(
                windUp(Money.of(20_000), Money.ZERO, Money.ZERO, Money.of(20_000), Money.ZERO, Money.of(500)),
                Money.ZERO,
                Money.of(500),
                Money.ZERO,
                Money.of(500));
        assertThat(evals.otherCorpsIndependentOfNote(syntheticPipelineHeld(
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        hardCost,
                        false,
                        false,
                        eligRdtohPurchaser,
                        Map.of(OPCO, opCoEligOnly))))
                .isTrue();

        // 6) OpCo has elig > 0, nonElig = $10 (> $2) -> independent (true).
        var opCoBothLarge = corpTax(
                windUp(Money.of(20_000), Money.ZERO, Money.ZERO, Money.of(19_990), Money.of(10), Money.of(500)),
                Money.ZERO,
                Money.of(500),
                Money.ZERO,
                Money.of(500));
        assertThat(evals.otherCorpsIndependentOfNote(syntheticPipelineHeld(
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        hardCost,
                        false,
                        false,
                        eligRdtohPurchaser,
                        Map.of(OPCO, opCoBothLarge))))
                .isTrue();

        // 7) OpCo has elig > 0, nonElig = $1 (<= $2) -> oneTypeMoves false -> NOT independent (false).
        var opCoBothTiny = corpTax(
                windUp(Money.of(20_000), Money.ZERO, Money.ZERO, Money.of(19_999), Money.of(1), Money.of(500)),
                Money.ZERO,
                Money.of(500),
                Money.ZERO,
                Money.of(500));
        assertThat(evals.otherCorpsIndependentOfNote(syntheticPipelineHeld(
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        hardCost,
                        false,
                        false,
                        eligRdtohPurchaser,
                        Map.of(OPCO, opCoBothTiny))))
                .isFalse();

        // 8) OpCo has tax.dividendRefund.total != windUp.dividendRefund -> NOT independent (false).
        var opCoExtraRefund = corpTax(
                windUp(Money.of(20_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(20_000), Money.of(500)),
                Money.ZERO,
                Money.ZERO,
                Money.of(800),
                Money.of(800));
        assertThat(evals.otherCorpsIndependentOfNote(syntheticPipelineHeld(
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        hardCost,
                        false,
                        false,
                        eligRdtohPurchaser,
                        Map.of(OPCO, opCoExtraRefund))))
                .isFalse();
    }

    @Test
    void pipelineNoteEvaluationsDeriveWithinGuardsAndDistributedBranches() {
        var hardCost = Money.of(100_000);
        var givenPuc = Money.of(30_000);
        var basis = PipelineBasis.builder()
                .valueAtDeath(hardCost)
                .paidUpCapital(Money.of(100))
                .groundAcb(hardCost)
                .hardCost(hardCost)
                .noteLimit(Money.of(70_000))
                .build();
        var opCoTax = corpTax(
                windUp(hardCost, Money.of(100), Money.ZERO, Money.ZERO, Money.of(99_900), Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);

        // Helper verifying whether deriveWithin succeeded (filer NOT called on mid) or returned null (filer called).
        var midNote = Money.of(20_000);
        var aNote = Money.of(10_000);
        var bNote = Money.of(30_000);

        // 1) Guards returning null: aVal.given, bVal.given, group size mismatch, non-purchaser mismatch,
        // purchaserCanRefund on bTax with turning sub, shareholders/parentId/transferredToParent on a/b,
        // netTax mismatch, fixedPipelineWindUpBase mismatch, crossing pucThreshold (70k).
        var cleanW = windUp(Money.of(50_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(20_000), Money.ZERO);
        var cleanTax = corpTax(cleanW, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        var aClean =
                syntheticPipelineHeld(aNote, aNote, givenPuc, hardCost, true, false, cleanTax, Map.of(OPCO, opCoTax));
        var bClean =
                syntheticPipelineHeld(bNote, bNote, givenPuc, hardCost, true, false, cleanTax, Map.of(OPCO, opCoTax));

        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean.toBuilder().given(true).build(),
                bNote,
                bClean,
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean,
                bNote,
                bClean.toBuilder().given(true).build(),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean,
                bNote,
                syntheticPipelineHeld(
                        bNote, bNote, givenPuc, hardCost, true, false, cleanTax, Map.of(OPCO, opCoTax, SUBCO, opCoTax)),
                midNote);

        var subTurning = corpTax(
                windUp(Money.of(20_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(20_000), Money.of(500)),
                Money.ZERO,
                Money.ZERO,
                Money.of(500),
                Money.of(500));
        var bWithRdtoh = corpTax(cleanW, Money.ZERO, Money.of(500), Money.ZERO, Money.ZERO);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                syntheticPipelineHeld(
                        aNote,
                        aNote,
                        givenPuc,
                        hardCost,
                        true,
                        false,
                        cleanTax,
                        Map.of(OPCO, opCoTax, SUBCO, subTurning)),
                bNote,
                syntheticPipelineHeld(
                        bNote,
                        bNote,
                        givenPuc,
                        hardCost,
                        true,
                        false,
                        bWithRdtoh,
                        Map.of(OPCO, opCoTax, SUBCO, subTurning)),
                midNote);

        var sh = WindUpPaidOut.Shareholder.builder()
                .corporationId(OTHER_CORP)
                .paidUpCapitalReturned(Money.ZERO)
                .capitalDividend(Money.ZERO)
                .eligibleDividend(Money.ZERO)
                .nonEligibleDividend(Money.ZERO)
                .sharesGainOrLoss(Money.ZERO)
                .parent(false)
                .windUpDividendsExcluded(false)
                .sharesReceived(List.of())
                .build();
        var ttp = WindUpPaidOut.TransferredToParent.builder()
                .eligibleRdtoh(Money.ZERO)
                .nonEligibleRdtoh(Money.ZERO)
                .capitalGains(Money.ZERO)
                .capitalDividendsReceived(Money.ZERO)
                .lifeInsurance(Money.ZERO)
                .capitalDividendsPayable(Money.ZERO)
                .gripAddition(Money.ZERO)
                .capitalLosses(Money.ZERO)
                .build();
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                withPurchaserWindUp(
                        aClean, cleanW.toBuilder().shareholders(List.of(sh)).build()),
                bNote,
                bClean,
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean,
                bNote,
                withPurchaserWindUp(
                        bClean, cleanW.toBuilder().shareholders(List.of(sh)).build()),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                withPurchaserWindUp(
                        aClean, cleanW.toBuilder().parentId(OTHER_CORP).build()),
                bNote,
                bClean,
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean,
                bNote,
                withPurchaserWindUp(
                        bClean, cleanW.toBuilder().parentId(OTHER_CORP).build()),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                withPurchaserWindUp(
                        aClean, cleanW.toBuilder().transferredToParent(ttp).build()),
                bNote,
                bClean,
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean,
                bNote,
                withPurchaserWindUp(
                        bClean, cleanW.toBuilder().transferredToParent(ttp).build()),
                midNote);

        // netTax mismatch and fixedPipelineWindUpBase mismatch.
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean,
                bNote,
                syntheticPipelineHeld(
                        bNote,
                        bNote,
                        givenPuc,
                        hardCost,
                        true,
                        false,
                        cleanTax.toBuilder().partIIITax(Money.of(100)).build(),
                        Map.of(OPCO, opCoTax)),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean,
                bNote,
                withPurchaserWindUp(
                        bClean, cleanW.toBuilder().capitalGain(Money.of(500)).build()),
                midNote);

        // Crossing pucThreshold = hardCost - givenPuc = 70_000 (aKey < 70k < bKey).
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                Money.of(60_000),
                aClean,
                Money.of(80_000),
                bClean,
                Money.of(70_000));

        // 2) Distributed = true branches:
        // Successful normal distributed derivation (aClean/bClean both have funds=50k, pucRet=30k, nonElig=20k).
        var distDerived = assertDerives(true, OPCO, basis, true, givenPuc, aNote, aClean, bNote, bClean, midNote);
        assertThat(distDerived.purchaserYear().getWindUp().getCash()).isEqualTo(Money.ZERO);
        assertThat(distDerived.noteRepaid()).isEqualTo(midNote);

        // Distributed guards: funds mismatch, !nonEligMatches(aw), !nonEligMatches(bw).
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean,
                bNote,
                withPurchaserWindUp(
                        bClean,
                        windUp(Money.of(49_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(19_000), Money.ZERO)),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                withPurchaserWindUp(
                        aClean,
                        windUp(Money.of(50_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(19_000), Money.ZERO)),
                bNote,
                bClean,
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean,
                bNote,
                withPurchaserWindUp(
                        bClean,
                        windUp(Money.of(50_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(19_000), Money.ZERO)),
                midNote);

        // Distributed short-PUC success (funds=20k <= newCoPuc=30k, pucRet=20k, all divs 0).
        var shortDistW = windUp(Money.of(20_000), Money.of(20_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        var aShortDist = withPurchaserWindUp(aClean, shortDistW);
        var bShortDist = withPurchaserWindUp(bClean, shortDistW);
        var derivedShortDist =
                assertDerives(true, OPCO, basis, true, givenPuc, aNote, aShortDist, bNote, bShortDist, midNote);
        assertThat(derivedShortDist.purchaserWhole().paidUpCapitalReturned()).isEqualTo(Money.of(20_000));

        // Distributed short-PUC sub-clauses failing -> falls to else branch (pucRet != aNewCoPuc / bNewCoPuc /
        // derivedFunds < derivedPucRet):
        // bw.pucRet != bw.funds
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aShortDist,
                bNote,
                withPurchaserWindUp(
                        bClean,
                        windUp(
                                Money.of(20_000),
                                Money.of(10_000),
                                Money.ZERO,
                                Money.ZERO,
                                Money.of(10_000),
                                Money.ZERO)),
                midNote);
        // aw.funds > aNewCoPuc (aNewCoPuc=30k, funds=35k, pucRet=35k)
        var fundsPastPuc = windUp(Money.of(35_000), Money.of(35_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                withPurchaserWindUp(aClean, fundsPastPuc),
                bNote,
                withPurchaserWindUp(bClean, fundsPastPuc),
                midNote);
        // bw.funds > bNewCoPuc when note > pucThreshold=70k: aKey=75k (aPuc=25k), bKey=85k (bPuc=15k), funds=20k <=
        // aPuc but > bPuc.
        var funds20 = windUp(Money.of(20_000), Money.of(20_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                Money.of(75_000),
                withPurchaserWindUp(aClean, funds20),
                Money.of(85_000),
                withPurchaserWindUp(bClean, funds20),
                Money.of(80_000));
        // Distributed short-PUC with non-zero cap/elig/nonElig on a and b (with nonEligMatches true via opposite sign).
        var capBoth = windUp(Money.of(20_000), Money.of(20_000), Money.of(100), Money.ZERO, Money.of(-100), Money.ZERO);
        var eligBoth =
                windUp(Money.of(20_000), Money.of(20_000), Money.ZERO, Money.of(100), Money.of(-100), Money.ZERO);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                withPurchaserWindUp(aClean, capBoth),
                bNote,
                bShortDist,
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aShortDist,
                bNote,
                withPurchaserWindUp(bClean, capBoth),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                withPurchaserWindUp(aClean, eligBoth),
                bNote,
                bShortDist,
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aShortDist,
                bNote,
                withPurchaserWindUp(bClean, eligBoth),
                midNote);
        // Distributed else: aw.pucRet == aNewCoPuc && bw.pucRet == bNewCoPuc, but derivedFunds < derivedPucRet (L219).
        var fundsBelowPuc = windUp(Money.of(20_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(-10_000), Money.ZERO);
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                withPurchaserWindUp(aClean, fundsBelowPuc),
                bNote,
                withPurchaserWindUp(bClean, fundsBelowPuc),
                midNote);
        // Distributed else: aw.pucRet == aNewCoPuc, bw.pucRet != bNewCoPuc (L215).
        assertDerives(
                false,
                OPCO,
                basis,
                true,
                givenPuc,
                aNote,
                aClean,
                bNote,
                withPurchaserWindUp(
                        bClean,
                        windUp(
                                Money.of(50_000),
                                Money.of(25_000),
                                Money.ZERO,
                                Money.ZERO,
                                Money.of(25_000),
                                Money.ZERO)),
                midNote);
    }

    @Test
    void pipelineNoteEvaluationsDeriveWithinNonDistributedAndDividendSplitBranches() {
        var hardCost = Money.of(100_000);
        var givenPuc = Money.of(30_000);
        var basis = PipelineBasis.builder()
                .valueAtDeath(hardCost)
                .paidUpCapital(Money.of(100))
                .groundAcb(hardCost)
                .hardCost(hardCost)
                .noteLimit(Money.of(70_000))
                .build();
        var opCoTax = corpTax(
                windUp(hardCost, Money.of(100), Money.ZERO, Money.ZERO, Money.of(99_900), Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        var aNote = Money.of(10_000);
        var midNote = Money.of(20_000);
        var bNote = Money.of(30_000);

        Function<WindUpPaidOut, PipelineHeld> mkA = w -> syntheticPipelineHeld(
                aNote,
                aNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                Map.of(OPCO, opCoTax));
        Function<WindUpPaidOut, PipelineHeld> mkB = w -> syntheticPipelineHeld(
                bNote,
                bNote,
                givenPuc,
                hardCost,
                false,
                false,
                corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                Map.of(OPCO, opCoTax));

        // 1) Zero funds on both sides: matching noteRepaid succeeds; mismatching returns null.
        var zeroW = windUp(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        var aZero = mkA.apply(zeroW).toBuilder().noteRepaid(Money.of(5_000)).build();
        var bZero = mkB.apply(zeroW).toBuilder().noteRepaid(Money.of(5_000)).build();
        var derivedZero = assertDerives(true, OPCO, basis, false, givenPuc, aNote, aZero, bNote, bZero, midNote);
        assertThat(derivedZero.noteRepaid()).isEqualTo(Money.of(5_000));
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                aZero,
                bNote,
                bZero.toBuilder().noteRepaid(Money.of(6_000)).build(),
                midNote);

        // aw.funds == 0, bw.funds > 0 -> hits L223 & L241; aw.funds > 0, bw.funds == 0 -> hits L242.
        var aPosW = windUp(Money.of(90_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(60_000), Money.ZERO);
        var bPosW = windUp(Money.of(70_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(40_000), Money.ZERO);
        assertDerives(false, OPCO, basis, false, givenPuc, aNote, aZero, bNote, mkB.apply(bPosW), midNote);
        assertDerives(false, OPCO, basis, false, givenPuc, aNote, mkA.apply(aPosW), bNote, bZero, midNote);

        // 2) shortPuc = true: matching funds+key succeeds; mismatching funds+key returns null.
        var aShortW = windUp(Money.of(25_000), Money.of(25_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        var bShortW = windUp(Money.of(5_000), Money.of(5_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        var derivedShort = assertDerives(
                true, OPCO, basis, false, givenPuc, aNote, mkA.apply(aShortW), bNote, mkB.apply(bShortW), midNote);
        assertThat(derivedShort.purchaserWhole().paidUpCapitalReturned()).isEqualTo(Money.of(15_000));
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(aShortW),
                bNote,
                mkB.apply(windUp(Money.of(6_000), Money.of(6_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO)),
                midNote);

        // shortPuc sub-clauses failing (L185-194):
        assertDerives(false, OPCO, basis, false, givenPuc, aNote, mkA.apply(aShortW), bNote, mkB.apply(bPosW), midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(Money.of(35_000), Money.of(35_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO)),
                bNote,
                mkB.apply(windUp(Money.of(15_000), Money.of(15_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO)),
                midNote);
        // bw.funds > bNewCoPuc while aw.funds <= aNewCoPuc (above pucThreshold=70k: aKey=75k aPuc=25k, bKey=85k
        // bPuc=15k).
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                Money.of(75_000),
                syntheticPipelineHeld(
                        Money.of(75_000),
                        Money.of(75_000),
                        givenPuc,
                        hardCost,
                        false,
                        false,
                        corpTax(
                                windUp(
                                        Money.of(25_000),
                                        Money.of(25_000),
                                        Money.ZERO,
                                        Money.ZERO,
                                        Money.ZERO,
                                        Money.ZERO),
                                Money.ZERO,
                                Money.ZERO,
                                Money.ZERO,
                                Money.ZERO),
                        Map.of(OPCO, opCoTax)),
                Money.of(85_000),
                syntheticPipelineHeld(
                        Money.of(85_000),
                        Money.of(85_000),
                        givenPuc,
                        hardCost,
                        false,
                        false,
                        corpTax(
                                windUp(
                                        Money.of(16_000),
                                        Money.of(16_000),
                                        Money.ZERO,
                                        Money.ZERO,
                                        Money.ZERO,
                                        Money.ZERO),
                                Money.ZERO,
                                Money.ZERO,
                                Money.ZERO,
                                Money.ZERO),
                        Map.of(OPCO, opCoTax)),
                Money.of(80_000));
        // cap/elig/nonElig non-zero on a/b while pucRet == funds (hits L189-194).
        var capShort = windUp(Money.of(25_000), Money.of(25_000), Money.of(100), Money.ZERO, Money.ZERO, Money.ZERO);
        var eligShort = windUp(Money.of(25_000), Money.of(25_000), Money.ZERO, Money.of(100), Money.ZERO, Money.ZERO);
        var nonEligShort =
                windUp(Money.of(25_000), Money.of(25_000), Money.ZERO, Money.ZERO, Money.of(100), Money.ZERO);
        var capShortB = windUp(Money.of(5_000), Money.of(5_000), Money.of(100), Money.ZERO, Money.ZERO, Money.ZERO);
        var eligShortB = windUp(Money.of(5_000), Money.of(5_000), Money.ZERO, Money.of(100), Money.ZERO, Money.ZERO);
        var nonEligShortB = windUp(Money.of(5_000), Money.of(5_000), Money.ZERO, Money.ZERO, Money.of(100), Money.ZERO);
        assertDerives(
                false, OPCO, basis, false, givenPuc, aNote, mkA.apply(capShort), bNote, mkB.apply(bShortW), midNote);
        assertDerives(
                false, OPCO, basis, false, givenPuc, aNote, mkA.apply(aShortW), bNote, mkB.apply(capShortB), midNote);
        assertDerives(
                false, OPCO, basis, false, givenPuc, aNote, mkA.apply(eligShort), bNote, mkB.apply(bShortW), midNote);
        assertDerives(
                false, OPCO, basis, false, givenPuc, aNote, mkA.apply(aShortW), bNote, mkB.apply(eligShortB), midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(nonEligShort),
                bNote,
                mkB.apply(bShortW),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(aShortW),
                bNote,
                mkB.apply(nonEligShortB),
                midNote);

        // 3) Normal non-distributed guards (L245-255):
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(aPosW),
                bNote,
                mkB.apply(windUp(Money.of(69_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(39_000), Money.ZERO)),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(
                        Money.of(90_000), Money.of(25_000), Money.ZERO, Money.ZERO, Money.of(65_000), Money.ZERO)),
                bNote,
                mkB.apply(bPosW),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(aPosW),
                bNote,
                mkB.apply(windUp(
                        Money.of(70_000), Money.of(25_000), Money.ZERO, Money.ZERO, Money.of(45_000), Money.ZERO)),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(Money.of(90_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(59_000), Money.ZERO)),
                bNote,
                mkB.apply(bPosW),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(aPosW),
                bNote,
                mkB.apply(windUp(Money.of(70_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(39_000), Money.ZERO)),
                midNote);
        // derivedFunds < derivedPucRet (L254): funds=25k, pucRet=30k, nonElig=-5k.
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(Money.of(25_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(-5_000), Money.ZERO)),
                bNote,
                mkB.apply(windUp(Money.of(5_000), givenPuc, Money.ZERO, Money.ZERO, Money.of(-25_000), Money.ZERO)),
                midNote);

        // 4) Dividend split branches (L259-288):
        // Branch 1: constant cap & elig -> nonElig derived.
        var derivedNonElig = assertDerives(
                true,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(
                        Money.of(90_000), givenPuc, Money.of(5_000), Money.of(10_000), Money.of(45_000), Money.ZERO)),
                bNote,
                mkB.apply(windUp(
                        Money.of(70_000), givenPuc, Money.of(5_000), Money.of(10_000), Money.of(25_000), Money.ZERO)),
                midNote);
        assertThat(derivedNonElig.purchaserWhole().nonEligibleDividend()).isEqualTo(Money.of(35_000));

        // Branch 1 with derivedNonElig < 0 (L285 third clause): cap + elig > deemed.
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(
                        Money.of(90_000), givenPuc, Money.of(50_000), Money.of(20_000), Money.of(-10_000), Money.ZERO)),
                bNote,
                mkB.apply(windUp(
                        Money.of(70_000), givenPuc, Money.of(50_000), Money.of(20_000), Money.of(-30_000), Money.ZERO)),
                midNote);
        // Branch 1 with derivedCap < 0 (L285 first clause).
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(Money.of(90_000), givenPuc, Money.of(-100), Money.ZERO, Money.of(60_100), Money.ZERO)),
                bNote,
                mkB.apply(windUp(Money.of(70_000), givenPuc, Money.of(-100), Money.ZERO, Money.of(40_100), Money.ZERO)),
                midNote);

        // Branch 2: all deemed is capital dividend (aw.cap != bw.cap).
        var derivedCap = assertDerives(
                true,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(Money.of(90_000), givenPuc, Money.of(60_000), Money.ZERO, Money.ZERO, Money.ZERO)),
                bNote,
                mkB.apply(windUp(Money.of(70_000), givenPuc, Money.of(40_000), Money.ZERO, Money.ZERO, Money.ZERO)),
                midNote);
        assertThat(derivedCap.purchaserWhole().capitalDividend()).isEqualTo(Money.of(50_000));

        // Branch 2 sub-clause failures -> fall through to else (null):
        // aw.elig > 0, bw.elig > 0, aw.nonElig > 0, bw.nonElig > 0.
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(
                        windUp(Money.of(90_000), givenPuc, Money.of(50_000), Money.of(10_000), Money.ZERO, Money.ZERO)),
                bNote,
                mkB.apply(windUp(Money.of(70_000), givenPuc, Money.of(40_000), Money.ZERO, Money.ZERO, Money.ZERO)),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(Money.of(90_000), givenPuc, Money.of(60_000), Money.ZERO, Money.ZERO, Money.ZERO)),
                bNote,
                mkB.apply(
                        windUp(Money.of(70_000), givenPuc, Money.of(30_000), Money.of(10_000), Money.ZERO, Money.ZERO)),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(
                        windUp(Money.of(90_000), givenPuc, Money.of(50_000), Money.ZERO, Money.of(10_000), Money.ZERO)),
                bNote,
                mkB.apply(windUp(Money.of(70_000), givenPuc, Money.of(40_000), Money.ZERO, Money.ZERO, Money.ZERO)),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(Money.of(90_000), givenPuc, Money.of(60_000), Money.ZERO, Money.ZERO, Money.ZERO)),
                bNote,
                mkB.apply(
                        windUp(Money.of(70_000), givenPuc, Money.of(30_000), Money.ZERO, Money.of(10_000), Money.ZERO)),
                midNote);

        // Branch 3: constant cap, varying eligible (nonElig == 0 on both).
        var derivedElig = assertDerives(
                true,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(
                        windUp(Money.of(90_000), givenPuc, Money.of(10_000), Money.of(50_000), Money.ZERO, Money.ZERO)),
                bNote,
                mkB.apply(
                        windUp(Money.of(70_000), givenPuc, Money.of(10_000), Money.of(30_000), Money.ZERO, Money.ZERO)),
                midNote);
        assertThat(derivedElig.purchaserWhole().eligibleDividend()).isEqualTo(Money.of(40_000));

        // Branch 3 sub-clause failures (aw.nonElig > 0, bw.nonElig > 0) and derivedElig < 0 (L285 second clause).
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(
                        Money.of(90_000), givenPuc, Money.of(10_000), Money.of(40_000), Money.of(10_000), Money.ZERO)),
                bNote,
                mkB.apply(
                        windUp(Money.of(70_000), givenPuc, Money.of(10_000), Money.of(30_000), Money.ZERO, Money.ZERO)),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(
                        windUp(Money.of(90_000), givenPuc, Money.of(10_000), Money.of(50_000), Money.ZERO, Money.ZERO)),
                bNote,
                mkB.apply(windUp(
                        Money.of(70_000), givenPuc, Money.of(10_000), Money.of(20_000), Money.of(10_000), Money.ZERO)),
                midNote);
        assertDerives(
                false,
                OPCO,
                basis,
                false,
                givenPuc,
                aNote,
                mkA.apply(windUp(
                        Money.of(90_000), givenPuc, Money.of(70_000), Money.of(-10_000), Money.ZERO, Money.ZERO)),
                bNote,
                mkB.apply(windUp(
                        Money.of(70_000), givenPuc, Money.of(70_000), Money.of(-30_000), Money.ZERO, Money.ZERO)),
                midNote);
    }

    private static PipelineHeld withPurchaserWindUp(PipelineHeld base, WindUpPaidOut w) {
        var g = new LinkedHashMap<>(base.group());
        g.put(base.purchaserCorporationId(), base.purchaserTax().withWindUp(w));
        return base.toBuilder().group(g).purchaserPaid(w).build();
    }

    private PipelineHeld assertDerives(
            boolean expectDerived,
            CorporationId opCoId,
            PipelineBasis basis,
            boolean distributed,
            Money givenPuc,
            Money aNote,
            PipelineHeld aVal,
            Money bNote,
            PipelineHeld bVal,
            Money midNote) {
        var pipe = simplePipeline(NEWCO, distributed).paidUpCapital(givenPuc).build();
        var midCalls = new AtomicInteger();
        var evals = new PipelineNoteEvaluations(opCoId, basis, pipe, distributed, false, note -> {
            if (note.equals(aNote)) {
                return aVal;
            }
            if (note.equals(bNote)) {
                return bVal;
            }
            midCalls.incrementAndGet();
            return aVal.toBuilder().note(note).build();
        });
        evals.at(aNote);
        evals.at(bNote);
        var result = evals.at(midNote);
        if (expectDerived) {
            assertThat(midCalls.get()).isZero();
        } else {
            assertThat(midCalls.get()).isEqualTo(1);
        }
        return result;
    }

    // -------------------------------------------------------------------------
    // 4. PipelineNoteSearch direct unit tests
    // -------------------------------------------------------------------------

    private static LossCarriedBackChosen lossCarriedBackFor(SharesAtDeathRequest request) {
        var holdings = new LinkedHashMap<PersonId, List<Holding>>();
        request.getHoldings()
                .forEach(h -> holdings.computeIfAbsent(h.getHolderId(), _ -> new ArrayList<>())
                        .add(h));
        var ctx = RunContext.builder()
                .request(request)
                .asking(new Asking())
                .choosing(true)
                .holdings(holdings)
                .build();
        var filer = new FinalReturnsFiler(ctx, List.of(), PersonalTaxEngineTestUtils.calculator());
        var estateReturns = new EstateReturns(
                ctx, EstateIncomeTaxTestUtils.CALCULATOR, InflationIndex.of(YEAR, request.getInflationRate()));
        return new LossCarriedBackChosen(
                ctx, filer, estateReturns, ElectingSharesAtDeathCalculator::searchLossCarriedBack);
    }

    private static SharesAtDeathRequest simpleSearchRequest(boolean nonMonotone) {
        var tp = nonMonotone
                ? taxpayer(ALEX, Money.of(50_000)).withEmploymentIncomeOwedAtDeath(Money.of(1_000))
                : taxpayer(ALEX, Money.of(50_000));
        return SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(tp))
                        .build())
                .corporations(List.of(simpleOpCo(OPCO, Money.of(100_000), Money.of(100))))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .pipeline(simplePipeline(NEWCO, false).build())
                        .build()))
                .build();
    }

    private static PipelineNoteSearch newSearch(
            Holding holding,
            Money value,
            PipelineBasis basis,
            boolean distributed,
            boolean anyGiven,
            boolean monotoneFinal,
            boolean noPreceding,
            Money withoutTax,
            Money maxPrecedingRefund,
            List<Held> best,
            int index,
            PipelineNoteSearcher searcher,
            int limit,
            LossCarriedBackChosen lcb,
            Function<Money, PipelineHeld> filer,
            Function<Money, SharesAtDeath.Outcome> outcomeFn) {
        var pipe = holding.findPipeline().orElseThrow();
        var evals = new PipelineNoteEvaluations(holding.getCorporationId(), basis, pipe, distributed, false, filer);
        var evaluator = new PipelineNoteSearch.Evaluator() {
            @Override
            public SharesAtDeath.Outcome raw(List<Held> trial) {
                var note = requireNonNull(trial.get(index).pipeline()).note();
                return outcomeFn.apply(note);
            }

            @Override
            public Money adjustedToHeirs(List<Held> trial, SharesAtDeath.Outcome raw) {
                return raw.toHeirs();
            }
        };
        return new PipelineNoteSearch(
                evals,
                holding,
                value,
                basis,
                pipe,
                distributed,
                anyGiven,
                monotoneFinal,
                ALEX,
                BASE_PERSONAL_RESPONSE,
                best,
                index,
                searcher,
                limit,
                noPreceding,
                withoutTax,
                maxPrecedingRefund,
                WorkingMoney.ZERO,
                WorkingMoney.ZERO,
                SharesAtDeathTestUtils.rules(),
                lcb,
                evaluator);
    }

    private static PipelineNoteSearcher endpointSearcher(int steps, Money missed) {
        return (scope, eval) -> {
            var lo = eval.apply(scope.low());
            var hi = eval.apply(scope.high());
            Money pick = !hi.value().isLessThan(lo.value()) ? scope.high() : scope.low();
            return CapitalDividendFound.builder()
                    .value(pick)
                    .convergence(Convergence.builder()
                            .measure(Convergence.Measure.UNEXPLORED)
                            .steps(steps)
                            .limit(scope.limit())
                            .missed(missed)
                            .build())
                    .build();
        };
    }

    @Test
    void pipelineNoteSearchNonDistributedFastPathsInvariantTailAndPastCap() {
        var lcb = lossCarriedBackFor(simpleSearchRequest(false));
        var value = Money.of(100_000);
        var givenPuc = Money.of(60_000);
        var basis = PipelineBasis.builder()
                .valueAtDeath(value)
                .paidUpCapital(Money.of(100))
                .groundAcb(value)
                .hardCost(value)
                .noteLimit(Money.of(100_000))
                .build();
        var holding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .sharesAdjustedCostBase(Money.of(100))
                .pipeline(simplePipeline(NEWCO, false).paidUpCapital(givenPuc).build())
                .build();
        var opCoZero = corpTax(
                windUp(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        var opCo80 = corpTax(
                windUp(Money.of(80_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(80_000), Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        var zeroPurch = corpTax(
                windUp(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        var best = List.of(syntheticHeld(
                OPCO,
                value,
                Money.of(100),
                syntheticPipelineHeld(
                        Money.ZERO, Money.ZERO, givenPuc, value, false, false, zeroPurch, Map.of(OPCO, opCoZero))));

        // 1) atZeroFunds == 0 && zeroCap == 0 -> largestNoteTying with heirs dropping past $50,000 (hits L117 & L530).
        var resZero = newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        best,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        n -> syntheticPipelineHeld(
                                n, Money.ZERO, givenPuc, value, false, false, zeroPurch, Map.of(OPCO, opCoZero)),
                        n -> outcomeWith(
                                Money.ZERO, n.isGreaterThan(Money.of(50_000)) ? Money.of(900) : Money.of(1_000)))
                .choose(Money.of(80_000));
        assertThat(resZero).isEqualTo(Money.of(50_000));

        // 2) Full invariant tail [tailLeft=40k, tailRight=80k], cap=80_001 < noteLimit=100k, monotoneFinal=true,
        // hCap >= chosen.heirs -> largestNoteTying(cap, noteLimit, hCap) (hits L124, L129, L133, L153, L175, L177
        // true).
        Function<Money, PipelineHeld> tailFiler = n -> {
            Money funds = Money.of(80_000).minus(n).atLeastZero();
            Money puc = givenPuc.min(value.minus(n).atLeastZero());
            Money pucRet = funds.min(puc);
            Money nonElig = funds.minus(pucRet);
            var w = windUp(funds, pucRet, Money.ZERO, Money.ZERO, nonElig, Money.ZERO);
            return syntheticPipelineHeld(
                    n,
                    n.min(Money.of(80_000)),
                    givenPuc,
                    value,
                    false,
                    false,
                    corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                    Map.of(OPCO, opCo80));
        };
        var resTailFull = newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        best,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        tailFiler,
                        n -> outcomeWith(Money.ZERO, Money.of(80_000)))
                .choose(Money.of(100_000));
        assertThat(resTailFull).isEqualTo(Money.of(100_000));

        // 3) Same invariant tail, but hCap < chosen.heirs (hits L177 false & BestNote.betterOf branches L45).
        var resTailLowerCap = newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        best,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        tailFiler,
                        n -> outcomeWith(
                                Money.ZERO,
                                n.isGreaterThan(Money.of(80_000))
                                        ? Money.of(70_000)
                                        : n.isLessThan(Money.of(40_000)) ? Money.of(82_000) : Money.of(80_000)))
                .choose(Money.of(100_000));
        assertThat(resTailLowerCap).isEqualTo(Money.of(20_000));

        // 4) Same invariant tail with monotoneFinal=false -> searchPastCap takes searchNoteRange(cap, noteLimit) (L175
        // false, L182).
        var resTailNonMono = newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        false,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        best,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        tailFiler,
                        n -> outcomeWith(Money.ZERO, n.equals(Money.of(100_000)) ? Money.of(90_000) : Money.of(80_000)))
                .choose(Money.of(100_000));
        assertThat(resTailNonMono).isEqualTo(Money.of(100_000));

        // 5) Partial invariant tail: invariant up to $60,000, breaks above $60,000 -> hits Threshold.greatest (L156,
        // L158 true)
        // AND cap == noteLimit (L172 false) AND tailLeft == 0 (when givenPuc == value, L129 false).
        var fullPucHolding = holding.withPipeline(
                simplePipeline(NEWCO, false).paidUpCapital(value).build());
        var resPartialTail = newSearch(
                        fullPucHolding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        best,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        n -> {
                            var base = tailFiler.apply(n);
                            if (n.isGreaterThan(Money.of(60_000))) {
                                var diffTax = base.purchaserTax().toBuilder()
                                        .partIIITax(Money.of(50))
                                        .build();
                                var g = new LinkedHashMap<>(base.group());
                                g.put(NEWCO, diffTax);
                                return base.toBuilder().group(g).build();
                            }
                            return base;
                        },
                        n -> outcomeWith(Money.ZERO, Money.of(80_000)))
                .choose(Money.of(80_000));
        assertThat(resPartialTail).isEqualTo(Money.of(80_000));

        // 6) findInvariantTail where tailLeft + $0.01 == tailRight (L156 false) and where tailLeft + $0.01 fails (L158
        // false),
        // and where cap < noteLimit with invariantTail == null (L140 true), and noteLimit == 0 with atZeroFunds > 0
        // (L187 true).
        var tightPucHolding = holding.withPipeline(
                simplePipeline(NEWCO, false).paidUpCapital(Money.of("20000.01")).build());
        // pucStart = 100k - 20000.01 = 79999.99, zeroCap = 80000.00 -> tailLeft + 0.01 == tailRight!
        var resTight = newSearch(
                        tightPucHolding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        best,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        n -> {
                            var base = tailFiler.apply(n);
                            if (n.equals(Money.of(80_000))) {
                                var diffTax = base.purchaserTax().toBuilder()
                                        .partIIITax(Money.of(10))
                                        .build();
                                var g = new LinkedHashMap<>(base.group());
                                g.put(NEWCO, diffTax);
                                return base.toBuilder().group(g).build();
                            }
                            return base;
                        },
                        n -> outcomeWith(Money.ZERO, Money.of(80_000)))
                .choose(Money.of(90_000));
        assertThat(resTight).isNotNull();

        // tailLeft + $0.01 fails invariant (L158 false):
        var resBrokenAtStart = newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        best,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        n -> {
                            var base = tailFiler.apply(n);
                            if (n.isGreaterThan(Money.of(40_000))) {
                                var diffTax = base.purchaserTax().toBuilder()
                                        .partIIITax(Money.of(10))
                                        .build();
                                var g = new LinkedHashMap<>(base.group());
                                g.put(NEWCO, diffTax);
                                return base.toBuilder().group(g).build();
                            }
                            return base;
                        },
                        n -> outcomeWith(Money.ZERO, Money.of(80_000)))
                .choose(Money.of(80_000));
        assertThat(resBrokenAtStart).isNotNull();

        // noteLimit == 0 with atZeroFunds > 0 hits L187 (!low.isLessThan(high)).
        var resZeroLimit = newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        best,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        tailFiler,
                        n -> outcomeWith(Money.ZERO, Money.of(80_000)))
                .choose(Money.ZERO);
        assertThat(resZeroLimit).isEqualTo(Money.ZERO);
    }

    @Test
    void pipelineNoteSearchPurePucIntervalCoversAllGuardsAndRecursion() {
        var lcb = lossCarriedBackFor(simpleSearchRequest(false));
        var value = Money.of(100_000);
        var reqPuc = Money.of(20_000);
        var basis = PipelineBasis.builder()
                .valueAtDeath(value)
                .paidUpCapital(Money.of(100))
                .groundAcb(value)
                .hardCost(value)
                .noteLimit(Money.of(50_000))
                .build();
        var holding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .sharesAdjustedCostBase(Money.of(100))
                .pipeline(simplePipeline(NEWCO, false).paidUpCapital(reqPuc).build())
                .build();
        var opCoTax = corpTax(
                windUp(Money.of(50_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(50_000), Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        var subTurning = corpTax(
                windUp(Money.of(10_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(10_000), Money.of(500)),
                Money.ZERO,
                Money.ZERO,
                Money.of(500),
                Money.of(500));
        var dummyBest = List.of(syntheticHeld(OPCO, value, Money.of(100), null));

        // 1) Pure PUC interval hits with low < zLow (30k) < zHigh (50k) < high (50_001) AND buffer = 0 (L194, L209,
        // L218, L238, L242).
        // Payout = $50,000, reqPuc = $20,000 -> zHigh = 50k, zLow = 30k.
        Function<Money, PipelineHeld> purePucFiler = n -> {
            Money funds = Money.of(50_000).minus(n).atLeastZero();
            Money pucRet = funds.min(reqPuc);
            Money nonElig = funds.minus(pucRet);
            var w = windUp(funds, pucRet, Money.ZERO, Money.ZERO, nonElig, Money.ZERO);
            return syntheticPipelineHeld(
                    n,
                    n.min(Money.of(50_000)),
                    reqPuc,
                    value,
                    false,
                    false,
                    corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                    Map.of(OPCO, opCoTax));
        };
        var resPure = newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        dummyBest,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        purePucFiler,
                        n -> outcomeWith(Money.ZERO, Money.of(50_000)))
                .choose(Money.of(50_001));
        assertThat(resPure).isEqualTo(Money.of(50_001));

        // 2) Same with !otherCorpsIndependentOfNote -> buffer = $10 (L218 false), and zLow == low (when payout <=
        // reqPuc) & zHigh == high.
        var resBuffered = newSearch(
                        holding.withPipeline(simplePipeline(NEWCO, false)
                                .paidUpCapital(Money.of(60_000))
                                .build()),
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        dummyBest,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        n -> {
                            Money funds = Money.of(50_000).minus(n).atLeastZero();
                            var w = windUp(funds, funds, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
                            return syntheticPipelineHeld(
                                    n,
                                    n.min(Money.of(50_000)),
                                    Money.of(60_000),
                                    value,
                                    false,
                                    false,
                                    corpTax(w, Money.ZERO, Money.of(500), Money.ZERO, Money.ZERO),
                                    Map.of(OPCO, opCoTax, SUBCO, subTurning));
                        },
                        n -> outcomeWith(Money.ZERO, Money.of(50_000)))
                .choose(Money.of(40_000));
        assertThat(resBuffered).isEqualTo(Money.of(40_000));

        // 3) zHigh <= low (payout == 0 at high -> L206); zLow >= zHigh (reqPuc == 0 -> L220).
        var resZHighZero = newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        dummyBest,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        n -> n.isZero()
                                ? purePucFiler.apply(n)
                                : syntheticPipelineHeld(
                                        n,
                                        Money.ZERO,
                                        reqPuc,
                                        value,
                                        false,
                                        false,
                                        corpTax(
                                                windUp(
                                                        Money.ZERO,
                                                        Money.ZERO,
                                                        Money.ZERO,
                                                        Money.ZERO,
                                                        Money.ZERO,
                                                        Money.ZERO),
                                                Money.ZERO,
                                                Money.ZERO,
                                                Money.ZERO,
                                                Money.ZERO),
                                        Map.of(OPCO, opCoTax)),
                        n -> outcomeWith(Money.ZERO, Money.of(50_000)))
                .choose(Money.of(40_000));
        assertThat(resZHighZero).isNotNull();

        var resZeroPuc = newSearch(
                        holding.withPipeline(simplePipeline(NEWCO, false)
                                .paidUpCapital(Money.ZERO)
                                .build()),
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        dummyBest,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        n -> syntheticPipelineHeld(
                                n,
                                n,
                                Money.ZERO,
                                value,
                                false,
                                false,
                                corpTax(
                                        windUp(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                                        Money.ZERO,
                                        Money.ZERO,
                                        Money.ZERO,
                                        Money.ZERO),
                                Map.of(OPCO, opCoTax)),
                        n -> outcomeWith(Money.ZERO, Money.of(50_000)))
                .choose(Money.of(40_000));
        assertThat(resZeroPuc).isNotNull();

        // 4) Trigger each of the 5 atZHigh guard failures (L211-215) & each of the 9 atZLow guard failures (L226-234).
        // Each runs against a 40k cap where zHigh = 40k, zLow = 30k (payout=50k, reqPuc=20k).
        List<Function<PipelineHeld, PipelineHeld>> zHighMutations = List.of(
                p -> withPurchaserWindUp(
                                p,
                                windUp(
                                        Money.of(10_001),
                                        Money.of(10_001),
                                        Money.ZERO,
                                        Money.ZERO,
                                        Money.ZERO,
                                        Money.ZERO))
                        .toBuilder()
                        .noteRepaid(Money.of(39_999))
                        .build(),
                p -> withPurchaserWindUp(
                        p,
                        p.purchaserWhole().toBuilder()
                                .capitalDividend(Money.of(100))
                                .build()),
                p -> withPurchaserWindUp(
                        p,
                        p.purchaserWhole().toBuilder()
                                .eligibleDividend(Money.of(100))
                                .build()),
                p -> withPurchaserWindUp(
                        p,
                        p.purchaserWhole().toBuilder()
                                .nonEligibleDividend(Money.of(100))
                                .build()),
                p -> withPurchaserWindUp(
                        p,
                        p.purchaserWhole().toBuilder()
                                .paidUpCapitalReturned(Money.of(1))
                                .build()));
        for (var mutate : zHighMutations) {
            newSearch(
                            holding,
                            value,
                            basis,
                            false,
                            false,
                            true,
                            true,
                            Money.ZERO,
                            Money.ZERO,
                            dummyBest,
                            0,
                            endpointSearcher(1, Money.ZERO),
                            200,
                            lcb,
                            n -> {
                                var p = purePucFiler.apply(n);
                                return n.equals(Money.of(40_000)) ? mutate.apply(p) : p;
                            },
                            n -> outcomeWith(Money.ZERO, Money.of(50_000)))
                    .choose(Money.of(40_000));
        }

        List<Function<PipelineHeld, PipelineHeld>> zLowMutations = List.of(
                p -> p.toBuilder().noteRepaid(Money.of(1)).build(),
                p -> withPurchaserWindUp(
                        p,
                        p.purchaserWhole().toBuilder()
                                .capitalDividend(Money.of(100))
                                .build()),
                p -> withPurchaserWindUp(
                        p,
                        p.purchaserWhole().toBuilder()
                                .eligibleDividend(Money.of(100))
                                .build()),
                p -> withPurchaserWindUp(
                        p,
                        p.purchaserWhole().toBuilder()
                                .nonEligibleDividend(Money.of(100))
                                .build()),
                p -> withPurchaserWindUp(
                        p,
                        p.purchaserWhole().toBuilder()
                                .paidUpCapitalReturned(Money.of(1))
                                .build()),
                p -> withPurchaserWindUp(
                        p, windUp(Money.of(19_000), Money.of(19_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO)),
                p -> {
                    var t = p.purchaserTax().toBuilder()
                            .partIIITax(Money.of(10))
                            .build();
                    var g = new LinkedHashMap<>(p.group());
                    g.put(NEWCO, t);
                    return p.toBuilder().group(g).build();
                },
                p -> {
                    var g = new LinkedHashMap<>(p.group());
                    g.put(SUBCO, opCoTax);
                    return p.toBuilder().group(g).build();
                });
        for (var mutate : zLowMutations) {
            newSearch(
                            holding,
                            value,
                            basis,
                            false,
                            false,
                            true,
                            true,
                            Money.ZERO,
                            Money.ZERO,
                            dummyBest,
                            0,
                            endpointSearcher(1, Money.ZERO),
                            200,
                            lcb,
                            n -> {
                                var p = purePucFiler.apply(n);
                                return n.equals(Money.of(30_000)) ? mutate.apply(p) : p;
                            },
                            n -> outcomeWith(Money.ZERO, Money.of(50_000)))
                    .choose(Money.of(40_000));
        }

        // L234 (zLowPuc.minus(atZLowW.fundsDistributed()).isLessThan(buffer)) with buffer = $10:
        // At zHigh=40k: payout=50k, reqPuc=20k, buffer=10 -> zLow = 30010, funds=19990, zLowPuc=20000 -> diff=10.
        // Raise funds at zLow to 19995 (pucRet=19995, noteRepaid=30005? Keep noteRepaid=30010 and funds=19995 -> diff=5
        // < 10!).
        newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        dummyBest,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        n -> {
                            Money funds = n.equals(Money.of(30_010))
                                    ? Money.of(19_995)
                                    : Money.of(50_000).minus(n).atLeastZero();
                            Money pucRet = funds.min(reqPuc);
                            Money nonElig = funds.minus(pucRet);
                            var w = windUp(funds, pucRet, Money.ZERO, Money.ZERO, nonElig, Money.ZERO);
                            var t = corpTax(w, Money.ZERO, Money.of(500), Money.ZERO, Money.ZERO);
                            var p = syntheticPipelineHeld(
                                    n, n, reqPuc, value, false, false, t, Map.of(OPCO, opCoTax, SUBCO, subTurning));
                            if (n.equals(Money.of(30_010))) {
                                // Keep payout equal to 50_000 so L231 passes and L234 is reached!
                                return p.toBuilder().costs(Money.of(5)).build();
                            }
                            return p;
                        },
                        n -> outcomeWith(Money.ZERO, Money.of(50_000)))
                .choose(Money.of(40_000));
    }

    @Test
    void pipelineNoteSearchZeroTaxableDividendIntervalCoversAllGuardsAndThreshold() {
        var lcb = lossCarriedBackFor(simpleSearchRequest(false));
        var value = Money.of(100_000);
        var reqPuc = Money.of(20_000);
        var basis = PipelineBasis.builder()
                .valueAtDeath(value)
                .paidUpCapital(Money.of(100))
                .groundAcb(value)
                .hardCost(value)
                .noteLimit(Money.of(80_000))
                .build();
        var holding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .sharesAdjustedCostBase(Money.of(100))
                .pipeline(simplePipeline(NEWCO, false).paidUpCapital(reqPuc).build())
                .build();
        var opCoTax = corpTax(
                windUp(Money.of(90_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(90_000), Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        var subTurning = corpTax(
                windUp(Money.of(10_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(10_000), Money.of(500)),
                Money.ZERO,
                Money.ZERO,
                Money.of(500),
                Money.of(500));
        var dummyBest = List.of(syntheticHeld(OPCO, value, Money.of(100), null));

        // Pure PUC fails because capitalDividend > 0! Then zeroTaxableDividendInterval kicks in!
        // Funds = 90k - note; pucRet = 20k; CDA = 60k; above CDA is nonElig.
        // For note in [10k, 70k], funds in [20k, 80k], deemed in [0, 60k] -> all capitalDividend, zero taxable!
        // At note=80k (initial safeHigh), funds=10k < reqPuc=20k -> target = 80k + 10k - 20k = 70k (adjusts safeHigh!
        // hits L259, L264).
        Function<Money, PipelineHeld> cdaFiler = n -> {
            Money funds = Money.of(90_000).minus(n).atLeastZero();
            Money pucRet = funds.min(reqPuc);
            Money deemed = funds.minus(pucRet);
            Money cap = deemed.min(Money.of(60_000));
            Money nonElig = deemed.minus(cap);
            var w = windUp(funds, pucRet, cap, Money.ZERO, nonElig, Money.ZERO);
            return syntheticPipelineHeld(
                    n,
                    n.min(Money.of(90_000)),
                    reqPuc,
                    value,
                    false,
                    false,
                    corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                    Map.of(OPCO, opCoTax));
        };

        // 1) Runs Threshold.leastGivenHigh (atLow has nonElig=10k > 0) -> flatStart = 10k, safeHigh = 70k < high = 80k
        // (L198, L259, L264, L287, L313, L317).
        var resThreshold = newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        dummyBest,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        cdaFiler,
                        n -> outcomeWith(Money.ZERO, Money.of(90_000)))
                .choose(Money.of(80_000));
        assertThat(resThreshold).isEqualTo(Money.of(80_000));

        // 2) atLow already has zero taxable dividends -> flatStart = low (L280-285) AND safeHigh == high (L317 false,
        // L313 false).
        Function<Money, PipelineHeld> allCdaFiler = n -> {
            Money funds = Money.of(90_000).minus(n).atLeastZero();
            Money pucRet = funds.min(reqPuc);
            Money cap = funds.minus(pucRet);
            var w = windUp(funds, pucRet, cap, Money.ZERO, Money.ZERO, Money.ZERO);
            return syntheticPipelineHeld(
                    n,
                    n.min(Money.of(90_000)),
                    reqPuc,
                    value,
                    false,
                    false,
                    corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                    Map.of(OPCO, opCoTax));
        };
        var resAllCda = newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        dummyBest,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        allCdaFiler,
                        n -> outcomeWith(Money.ZERO, Money.of(90_000)))
                .choose(Money.of(60_000));
        assertThat(resAllCda).isEqualTo(Money.of(60_000));

        // 3) !otherCorpsIndependentOfNote && flatStart > low -> adds $10 buffer (L305 true).
        newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        dummyBest,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        n -> {
                            var base = cdaFiler.apply(n);
                            var t = base.purchaserTax().toBuilder()
                                    .eligibleRdtoh(NotionalAccountYear.builder()
                                            .opening(Money.of(500))
                                            .additions(Money.ZERO)
                                            .reductions(Money.ZERO)
                                            .closing(Money.of(500))
                                            .build())
                                    .build();
                            var g = new LinkedHashMap<>(base.group());
                            g.put(NEWCO, t);
                            g.put(SUBCO, subTurning);
                            return base.toBuilder().group(g).build();
                        },
                        n -> outcomeWith(Money.ZERO, Money.of(90_000)))
                .choose(Money.of(60_000));

        // 4) safeHigh <= low (L253: reqPuc == value -> pucStart == 0).
        newSearch(
                        holding.withPipeline(simplePipeline(NEWCO, false)
                                .paidUpCapital(value)
                                .build()),
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        dummyBest,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        allCdaFiler,
                        n -> outcomeWith(Money.ZERO, Money.of(90_000)))
                .choose(Money.of(60_000));

        // 5) target <= low and target >= safeHigh (L264 both false) and atSafe 5 guard failures (L271-275).
        List<Function<PipelineHeld, PipelineHeld>> atSafeMutations = List.of(
                // target = 0 + 10k - 20k = -10k <= low -> no adjust, hits L264 first false & L271!
                p -> withPurchaserWindUp(
                                p,
                                windUp(
                                        Money.of(10_000),
                                        Money.of(10_000),
                                        Money.ZERO,
                                        Money.ZERO,
                                        Money.ZERO,
                                        Money.ZERO))
                        .toBuilder()
                        .noteRepaid(Money.ZERO)
                        .build(),
                // target = 55k + 30k - 20k = 65k >= safeHigh (60k) -> no adjust, hits L264 second false & L271!
                p ->
                        withPurchaserWindUp(
                                        p,
                                        windUp(
                                                Money.of(30_000),
                                                reqPuc,
                                                Money.of(10_000),
                                                Money.ZERO,
                                                Money.ZERO,
                                                Money.ZERO))
                                .toBuilder()
                                .noteRepaid(Money.of(55_000))
                                .build(),
                // hits L272 (!nonElig.isZero())
                p -> withPurchaserWindUp(
                        p, windUp(Money.of(30_000), reqPuc, Money.ZERO, Money.ZERO, Money.of(10_000), Money.ZERO)),
                // hits L273 (!elig.isZero())
                p -> withPurchaserWindUp(
                        p, windUp(Money.of(30_000), reqPuc, Money.ZERO, Money.of(10_000), Money.ZERO, Money.ZERO)),
                // hits L275 (!nonEligMatches)
                p -> withPurchaserWindUp(
                        p, windUp(Money.of(30_000), reqPuc, Money.of(5_000), Money.ZERO, Money.ZERO, Money.ZERO)));
        for (var mutate : atSafeMutations) {
            newSearch(
                            holding,
                            value,
                            basis,
                            false,
                            false,
                            true,
                            true,
                            Money.ZERO,
                            Money.ZERO,
                            dummyBest,
                            0,
                            endpointSearcher(1, Money.ZERO),
                            200,
                            lcb,
                            n -> {
                                var p = allCdaFiler.apply(n);
                                return n.equals(Money.of(60_000)) ? mutate.apply(p) : p;
                            },
                            n -> outcomeWith(Money.ZERO, Money.of(90_000)))
                    .choose(Money.of(60_000));
        }
        // hits L274 (atSafeW.fundsDistributed().isLessThan(reqPuc) even after target adjustment)
        newSearch(
                        holding,
                        value,
                        basis,
                        false,
                        false,
                        true,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        dummyBest,
                        0,
                        endpointSearcher(1, Money.ZERO),
                        200,
                        lcb,
                        n -> {
                            var p = allCdaFiler.apply(n);
                            return n.isPositive()
                                    ? withPurchaserWindUp(
                                            p,
                                            windUp(
                                                    Money.of(10_000),
                                                    Money.of(10_000),
                                                    Money.ZERO,
                                                    Money.ZERO,
                                                    Money.ZERO,
                                                    Money.ZERO))
                                    : p;
                        },
                        n -> outcomeWith(Money.ZERO, Money.of(90_000)))
                .choose(Money.of(60_000));

        // 6) atLow individual failures (L280-284) & Threshold predicate failures (L293-300: noteRepaid, elig,
        // funds<reqPuc, netTax, sameGroup).
        List<Function<PipelineHeld, PipelineHeld>> lowAndMidMutations = List.of(
                p -> p.toBuilder().noteRepaid(Money.of(1)).build(),
                p -> withPurchaserWindUp(
                        p,
                        windUp(Money.of(60_000), reqPuc, Money.of(30_000), Money.of(10_000), Money.ZERO, Money.ZERO)),
                p -> withPurchaserWindUp(
                        p, windUp(Money.of(15_000), Money.of(15_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO)),
                p -> {
                    var t = p.purchaserTax().toBuilder()
                            .partIIITax(Money.of(10))
                            .build();
                    var g = new LinkedHashMap<>(p.group());
                    g.put(NEWCO, t);
                    return p.toBuilder().group(g).build();
                },
                p -> {
                    var g = new LinkedHashMap<>(p.group());
                    g.put(SUBCO, opCoTax);
                    return p.toBuilder().group(g).build();
                });
        for (var mutate : lowAndMidMutations) {
            newSearch(
                            holding,
                            value,
                            basis,
                            false,
                            false,
                            true,
                            true,
                            Money.ZERO,
                            Money.ZERO,
                            dummyBest,
                            0,
                            endpointSearcher(1, Money.ZERO),
                            200,
                            lcb,
                            n -> {
                                var p = allCdaFiler.apply(n);
                                return n.isLessThan(Money.of(30_000)) ? mutate.apply(p) : p;
                            },
                            n -> outcomeWith(Money.ZERO, Money.of(90_000)))
                    .choose(Money.of(60_000));
        }
    }

    @Test
    void pipelineNoteSearchDistributedMonotoneCoversAllBranches() {
        var lcb = lossCarriedBackFor(simpleSearchRequest(false));
        var value = Money.of(100_000);
        var givenPuc = Money.of(40_000);
        var basis = PipelineBasis.builder()
                .valueAtDeath(value)
                .paidUpCapital(Money.of(100))
                .groundAcb(value)
                .hardCost(value)
                .noteLimit(Money.of(100_000))
                .build();
        var holding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .sharesAdjustedCostBase(Money.of(100))
                .pipeline(simplePipeline(NEWCO, true).paidUpCapital(givenPuc).build())
                .build();
        var opCoTax = corpTax(
                windUp(value, Money.ZERO, Money.ZERO, Money.ZERO, value, Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        var dummyBest = List.of(syntheticHeld(OPCO, value, Money.of(100), null));

        // 1) atZero.funds == 0 (L333).
        assertThat(newSearch(
                                holding,
                                value,
                                basis,
                                true,
                                false,
                                true,
                                true,
                                Money.ZERO,
                                Money.ZERO,
                                dummyBest,
                                0,
                                endpointSearcher(1, Money.ZERO),
                                200,
                                lcb,
                                n -> syntheticPipelineHeld(
                                        n,
                                        Money.ZERO,
                                        givenPuc,
                                        value,
                                        true,
                                        false,
                                        corpTax(
                                                windUp(
                                                        Money.ZERO,
                                                        Money.ZERO,
                                                        Money.ZERO,
                                                        Money.ZERO,
                                                        Money.ZERO,
                                                        Money.ZERO),
                                                Money.ZERO,
                                                Money.ZERO,
                                                Money.ZERO,
                                                Money.ZERO),
                                        Map.of(OPCO, opCoTax)),
                                n -> outcomeWith(Money.ZERO, Money.of(100)))
                        .choose(Money.of(50_000)))
                .isEqualTo(Money.of(50_000));

        // 2) atZero.funds > 0, atLimit.funds <= minPuc (L334).
        // noteLimit=50k -> minPuc=40k, funds=30k <= 40k.
        assertThat(newSearch(
                                holding,
                                value,
                                basis,
                                true,
                                false,
                                true,
                                true,
                                Money.ZERO,
                                Money.ZERO,
                                dummyBest,
                                0,
                                endpointSearcher(1, Money.ZERO),
                                200,
                                lcb,
                                n -> syntheticPipelineHeld(
                                        n,
                                        n.min(Money.of(30_000)),
                                        givenPuc,
                                        value,
                                        true,
                                        false,
                                        corpTax(
                                                windUp(
                                                        Money.of(30_000),
                                                        Money.of(30_000),
                                                        Money.ZERO,
                                                        Money.ZERO,
                                                        Money.ZERO,
                                                        Money.ZERO),
                                                Money.ZERO,
                                                Money.ZERO,
                                                Money.ZERO,
                                                Money.ZERO),
                                        Map.of(OPCO, opCoTax)),
                                n -> outcomeWith(Money.ZERO, Money.of(30_000)))
                        .choose(Money.of(50_000)))
                .isEqualTo(Money.of(50_000));

        // 3) pucStart == noteLimit (L337: pucStart = 60k, noteLimit = 50k -> pucStart.min(noteLimit) == noteLimit).
        Function<Money, PipelineHeld> distTaxableFiler = n -> {
            Money funds = Money.of(80_000);
            Money newPuc = givenPuc.min(value.minus(n).atLeastZero());
            Money pucRet = funds.min(newPuc);
            var w = windUp(funds, pucRet, Money.ZERO, Money.ZERO, funds.minus(pucRet), Money.ZERO);
            return syntheticPipelineHeld(
                    n,
                    n.min(funds),
                    givenPuc,
                    value,
                    true,
                    false,
                    corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                    Map.of(OPCO, opCoTax));
        };
        assertThat(newSearch(
                                holding,
                                value,
                                basis,
                                true,
                                false,
                                true,
                                true,
                                Money.ZERO,
                                Money.ZERO,
                                dummyBest,
                                0,
                                endpointSearcher(1, Money.ZERO),
                                200,
                                lcb,
                                distTaxableFiler,
                                n -> outcomeWith(Money.ZERO, Money.of(80_000)))
                        .choose(Money.of(50_000)))
                .isEqualTo(Money.of(50_000));

        // 4) !anyGiven && atLimit.elig == 0 && atLimit.nonElig == 0 (all CDA at limit -> L338-340).
        assertThat(newSearch(
                                holding,
                                value,
                                basis,
                                true,
                                false,
                                true,
                                true,
                                Money.ZERO,
                                Money.ZERO,
                                dummyBest,
                                0,
                                endpointSearcher(1, Money.ZERO),
                                200,
                                lcb,
                                n -> {
                                    Money funds = Money.of(80_000);
                                    Money newPuc = givenPuc.min(value.minus(n).atLeastZero());
                                    var w = windUp(
                                            funds, newPuc, funds.minus(newPuc), Money.ZERO, Money.ZERO, Money.ZERO);
                                    return syntheticPipelineHeld(
                                            n,
                                            n.min(funds),
                                            givenPuc,
                                            value,
                                            true,
                                            false,
                                            corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                                            Map.of(OPCO, opCoTax));
                                },
                                n -> outcomeWith(Money.ZERO, Money.of(80_000)))
                        .choose(Money.of(90_000)))
                .isEqualTo(Money.of(90_000));

        // 5) atZero has zero dividends -> noDivEnd block (L344-367):
        // givenPuc = 40k, funds = 25k -> pucStart = 60k, noDivEnd = 100k - 25k = 75k > 60k.
        // At noteLimit = 90k -> minPuc = 10k < 25k, atLimit has nonElig = 15k > 0!
        Function<Money, PipelineHeld> noDivAdvanceFiler = n -> {
            Money funds = Money.of(25_000);
            Money newPuc = givenPuc.min(value.minus(n).atLeastZero());
            Money pucRet = funds.min(newPuc);
            var w = windUp(funds, pucRet, Money.ZERO, Money.ZERO, funds.minus(pucRet), Money.ZERO);
            return syntheticPipelineHeld(
                    n,
                    n.min(funds),
                    givenPuc,
                    value,
                    true,
                    false,
                    corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                    Map.of(OPCO, opCoTax));
        };
        // 5a) h0 == hStart -> returns searchNoteRange(searchStart, noteLimit) (L368, L371 true).
        assertThat(newSearch(
                                holding,
                                value,
                                basis,
                                true,
                                false,
                                true,
                                true,
                                Money.ZERO,
                                Money.ZERO,
                                dummyBest,
                                0,
                                endpointSearcher(1, Money.ZERO),
                                200,
                                lcb,
                                noDivAdvanceFiler,
                                n -> outcomeWith(Money.ZERO, Money.of(25_000)))
                        .choose(Money.of(90_000)))
                .isEqualTo(Money.of(90_000));

        // 5b) searchStart advances to noteLimit (noteLimit=75k, atLimit has elig > 0 so L339 false, noDivEnd=75k ->
        // L365 true!).
        assertThat(newSearch(
                                holding,
                                value,
                                basis,
                                true,
                                false,
                                true,
                                true,
                                Money.ZERO,
                                Money.ZERO,
                                dummyBest,
                                0,
                                endpointSearcher(1, Money.ZERO),
                                200,
                                lcb,
                                n -> {
                                    Money funds = Money.of(25_000);
                                    Money newPuc = givenPuc.min(value.minus(n).atLeastZero());
                                    Money pucRet = funds.min(newPuc);
                                    var w = n.equals(Money.of(75_000))
                                            ? windUp(
                                                    funds,
                                                    Money.of(24_000),
                                                    Money.ZERO,
                                                    Money.of(1_000),
                                                    Money.ZERO,
                                                    Money.ZERO)
                                            : windUp(funds, pucRet, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
                                    return syntheticPipelineHeld(
                                            n,
                                            n.min(funds),
                                            givenPuc,
                                            value,
                                            true,
                                            false,
                                            corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                                            Map.of(OPCO, opCoTax));
                                },
                                n -> outcomeWith(Money.ZERO, Money.of(25_000)))
                        .choose(Money.of(75_000)))
                .isNotNull();

        // 5c) noDivEnd == noteLimit (searchStart advances to 75k when noteLimit=75k and atNoDiv passes cleanly).
        assertThat(newSearch(
                                holding,
                                value,
                                basis,
                                true,
                                true, // anyGiven=true bypasses L338 & L344!
                                true,
                                true,
                                Money.ZERO,
                                Money.ZERO,
                                dummyBest,
                                0,
                                endpointSearcher(1, Money.ZERO),
                                200,
                                lcb,
                                noDivAdvanceFiler,
                                n -> outcomeWith(Money.ZERO, Money.of(25_000)))
                        .choose(Money.of(90_000)))
                .isNotNull();

        // 5d) h0 != hStart: right >= h0 (L376 true) AND right < h0 (L376 false -> returns bestLeft).
        assertThat(newSearch(
                                holding,
                                value,
                                basis,
                                true,
                                false,
                                true,
                                true,
                                Money.ZERO,
                                Money.ZERO,
                                dummyBest,
                                0,
                                endpointSearcher(1, Money.ZERO),
                                200,
                                lcb,
                                noDivAdvanceFiler,
                                n -> outcomeWith(
                                        Money.ZERO,
                                        n.isZero()
                                                ? Money.of(24_000)
                                                : n.equals(Money.of(90_000)) ? Money.of(26_000) : Money.of(23_000)))
                        .choose(Money.of(90_000)))
                .isEqualTo(Money.of(90_000));

        assertThat(newSearch(
                                holding,
                                value,
                                basis,
                                true,
                                false,
                                true,
                                true,
                                Money.ZERO,
                                Money.ZERO,
                                dummyBest,
                                0,
                                endpointSearcher(1, Money.ZERO),
                                200,
                                lcb,
                                noDivAdvanceFiler,
                                n -> outcomeWith(Money.ZERO, n.isZero() ? Money.of(26_000) : Money.of(23_000)))
                        .choose(Money.of(90_000)))
                .isEqualTo(Money.ZERO);

        // 5e) Each of atZero (cap/elig/nonElig) and atNoDiv (cap/elig/nonElig/funds/sameGroup) failing (L345-360).
        List<Function<PipelineHeld, PipelineHeld>> noDivMutators = List.of(
                p -> withPurchaserWindUp(
                        p,
                        windUp(
                                Money.of(25_000),
                                Money.of(24_000),
                                Money.of(1_000),
                                Money.ZERO,
                                Money.ZERO,
                                Money.ZERO)),
                p -> withPurchaserWindUp(
                        p,
                        windUp(
                                Money.of(25_000),
                                Money.of(24_000),
                                Money.ZERO,
                                Money.of(1_000),
                                Money.ZERO,
                                Money.ZERO)),
                p -> withPurchaserWindUp(
                        p,
                        windUp(
                                Money.of(25_000),
                                Money.of(24_000),
                                Money.ZERO,
                                Money.ZERO,
                                Money.of(1_000),
                                Money.ZERO)),
                p -> withPurchaserWindUp(
                        p, windUp(Money.of(24_000), Money.of(24_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO)),
                p -> {
                    var g = new LinkedHashMap<>(p.group());
                    g.put(SUBCO, opCoTax);
                    return p.toBuilder().group(g).build();
                });
        for (var m : noDivMutators) {
            newSearch(
                            holding,
                            value,
                            basis,
                            true,
                            false,
                            true,
                            true,
                            Money.ZERO,
                            Money.ZERO,
                            dummyBest,
                            0,
                            endpointSearcher(1, Money.ZERO),
                            200,
                            lcb,
                            n -> {
                                var p = noDivAdvanceFiler.apply(n);
                                return n.equals(Money.of(75_000)) ? m.apply(p) : p;
                            },
                            n -> outcomeWith(Money.ZERO, Money.of(25_000)))
                    .choose(Money.of(90_000));
        }
        // atZero cap > 0, elig > 0, nonElig > 0 (L345-347), and searchStart == 0 (L368 false when givenPuc == value).
        for (var m : noDivMutators.subList(0, 3)) {
            newSearch(
                            holding,
                            value,
                            basis,
                            true,
                            false,
                            true,
                            true,
                            Money.ZERO,
                            Money.ZERO,
                            dummyBest,
                            0,
                            endpointSearcher(1, Money.ZERO),
                            200,
                            lcb,
                            n -> {
                                var p = noDivAdvanceFiler.apply(n);
                                return n.isZero() ? m.apply(p) : p;
                            },
                            n -> outcomeWith(Money.ZERO, Money.of(25_000)))
                    .choose(Money.of(90_000));
        }
        // searchStart == 0 (pucStart == 0 when givenPuc == value, funds > givenPuc so noDivEnd == 0 -> L352 false &
        // L368 false).
        assertThat(newSearch(
                                holding.withPipeline(simplePipeline(NEWCO, true)
                                        .paidUpCapital(value)
                                        .build()),
                                value,
                                basis,
                                true,
                                false,
                                true,
                                true,
                                Money.ZERO,
                                Money.ZERO,
                                dummyBest,
                                0,
                                endpointSearcher(1, Money.ZERO),
                                200,
                                lcb,
                                n -> {
                                    Money funds = Money.of(110_000);
                                    Money newPuc = value.minus(n).atLeastZero();
                                    var w = windUp(
                                            funds, newPuc, Money.ZERO, Money.ZERO, funds.minus(newPuc), Money.ZERO);
                                    return syntheticPipelineHeld(
                                            n,
                                            n,
                                            value,
                                            value,
                                            true,
                                            false,
                                            corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                                            Map.of(OPCO, opCoTax));
                                },
                                n -> outcomeWith(Money.ZERO, Money.of(80_000)))
                        .choose(Money.of(50_000)))
                .isEqualTo(Money.of(50_000));
    }

    @Test
    void pipelineNoteSearchNoteRangeLevelledCeilingAndRetryPaths() {
        var monoLcb = lossCarriedBackFor(simpleSearchRequest(false));
        var nonMonoLcb = lossCarriedBackFor(simpleSearchRequest(true));
        var value = Money.of(100_000);
        var basis = PipelineBasis.builder()
                .valueAtDeath(value)
                .paidUpCapital(Money.of(100))
                .groundAcb(value)
                .hardCost(value)
                .noteLimit(Money.of(50_000))
                .build();
        var holding = Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO)
                .sharesAdjustedCostBase(Money.of(100))
                .pipeline(simplePipeline(NEWCO, true).build())
                .build();
        var opCoTax = corpTax(
                windUp(value, Money.ZERO, Money.ZERO, Money.ZERO, value, Money.ZERO),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                Money.ZERO);
        var subTurning = corpTax(
                windUp(Money.of(10_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(10_000), Money.of(500)),
                Money.ZERO,
                Money.ZERO,
                Money.of(500),
                Money.of(500));

        // Second holding in `best` exercises the j != index loop (L391-398).
        var otherPipe = syntheticPipelineHeld(
                Money.of(5_000),
                Money.of(5_000),
                Money.ZERO,
                Money.of(20_000),
                false,
                false,
                corpTax(
                        windUp(Money.of(15_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(15_000), Money.ZERO),
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO,
                        Money.ZERO),
                Map.of(OPCO_2, opCoTax));
        var twoHoldings = List.of(
                syntheticHeld(OPCO_2, Money.of(20_000), Money.of(100), otherPipe),
                syntheticHeld(OPCO, value, Money.of(100), null));

        Function<Money, PipelineHeld> distFiler = n -> {
            var w = windUp(Money.of(80_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.of(80_000), Money.ZERO);
            return syntheticPipelineHeld(
                    n,
                    n,
                    Money.ZERO,
                    value,
                    true,
                    false,
                    corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                    Map.of(OPCO, opCoTax));
        };

        // 1) anyGiven = true -> goes straight to searcher(..., false, ...) (L85, L438).
        var resGiven = newSearch(
                        holding,
                        value,
                        basis,
                        true,
                        true,
                        false,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        twoHoldings,
                        1,
                        endpointSearcher(2, Money.ZERO),
                        200,
                        nonMonoLcb,
                        distFiler,
                        n -> outcomeWith(Money.of(10_000), Money.of(70_000)))
                .choose(Money.of(50_000));
        assertThat(resGiven).isEqualTo(Money.of(50_000));

        // 2) levelled = false via !otherCorpsIndependent(atLow), !otherCorpsIndependent(atHigh), !sameNonPurchaserGroup
        // (L385-387, L400, L418).
        for (int mode = 0; mode < 3; mode++) {
            int m = mode;
            newSearch(
                            holding,
                            value,
                            basis,
                            true,
                            false,
                            false,
                            false, // noPreceding = false (hits L454, L457, L468, L481 false!)
                            Money.of(5_000),
                            Money.of(2_000),
                            twoHoldings,
                            1,
                            endpointSearcher(2, Money.ZERO),
                            200,
                            nonMonoLcb,
                            n -> {
                                var p = distFiler.apply(n);
                                boolean turn = (m == 0 && n.isZero()) || (m == 1 && n.equals(Money.of(50_000)));
                                if (turn) {
                                    var t = p.purchaserTax().toBuilder()
                                            .eligibleRdtoh(NotionalAccountYear.builder()
                                                    .opening(Money.of(500))
                                                    .additions(Money.ZERO)
                                                    .reductions(Money.ZERO)
                                                    .closing(Money.of(500))
                                                    .build())
                                            .build();
                                    var g = new LinkedHashMap<>(p.group());
                                    g.put(NEWCO, t);
                                    g.put(SUBCO, subTurning);
                                    return p.toBuilder().group(g).build();
                                }
                                if (m == 2 && n.equals(Money.of(50_000))) {
                                    var g = new LinkedHashMap<>(p.group());
                                    g.put(SUBCO, opCoTax);
                                    return p.toBuilder().group(g).build();
                                }
                                return p;
                            },
                            n -> outcomeWith(Money.of(10_000), Money.of(70_000)))
                    .choose(Money.of(50_000));
        }

        // 3) cheapLeastTax = true (monoLcb) -> atTheBestUnreachable = true -> found == null -> retry runs (L454-467,
        // L481, L484, L493 both distributed=true & false!).
        var searchCalls = new AtomicInteger();
        PipelineNoteSearcher countingSearcher = (scope, eval) -> {
            searchCalls.incrementAndGet();
            var lo = eval.apply(scope.low());
            var hi = eval.apply(scope.high());
            return CapitalDividendFound.builder()
                    .value(!hi.value().isLessThan(lo.value()) ? scope.high() : scope.low())
                    .convergence(Convergence.builder()
                            .measure(Convergence.Measure.UNEXPLORED)
                            .steps(5)
                            .limit(scope.limit())
                            .missed(Money.ZERO)
                            .build())
                    .build();
        };
        newSearch(
                        holding,
                        value,
                        basis,
                        true,
                        false,
                        false,
                        true,
                        Money.of(5_000),
                        Money.ZERO,
                        twoHoldings,
                        1,
                        countingSearcher,
                        200,
                        monoLcb,
                        distFiler,
                        n -> outcomeWith(Money.of(10_000), Money.of(70_000)))
                .choose(Money.of(50_000));
        assertThat(searchCalls.get()).isEqualTo(1); // Skipped first search, ran retry!

        // Also distributed = false inside retry lambda (L493 false) + pipelineLevel (L523 false).
        newSearch(
                        holding.withPipeline(simplePipeline(NEWCO, false).build()),
                        value,
                        basis,
                        false,
                        false,
                        false,
                        true,
                        Money.of(5_000),
                        Money.ZERO,
                        twoHoldings,
                        1,
                        countingSearcher,
                        200,
                        monoLcb,
                        n -> {
                            Money funds = Money.of(80_000).minus(n).atLeastZero();
                            var w = windUp(funds, Money.ZERO, Money.ZERO, Money.ZERO, funds, Money.ZERO);
                            return syntheticPipelineHeld(
                                    n,
                                    n,
                                    Money.ZERO,
                                    value,
                                    false,
                                    false,
                                    corpTax(w, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
                                    Map.of(OPCO, opCoTax));
                        },
                        n -> outcomeWith(Money.of(10_000), Money.of(70_000)))
                .choose(Money.of(50_000));
        assertThat(searchCalls.get()).isEqualTo(2);

        // 4) cheapLeastTax = false (nonMonoLcb):
        // 4a) !endLow.taxOnShares.isPositive() && ceiling > endLow.value -> atTheBestUnreachable = true (L460-462).
        // 4b) endLow.taxOnShares > 0, !endHigh.taxOnShares.isPositive() && ceiling > endHigh.value ->
        // atTheBestUnreachable = true (L463-465).
        // 4c) atTheBestUnreachable = false, withoutTax > 0 -> firstLimit = min(limit, 100) (L468 true), missed > 0 ->
        // retry when tighter < ceiling (L485 true),
        //     and retry when tighter >= ceiling && steps < limit (L486 true),
        //     and NO retry when tighter >= ceiling && steps >= limit (L486 false)!
        newSearch(
                        holding,
                        value,
                        basis,
                        true,
                        false,
                        false,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        twoHoldings,
                        1,
                        endpointSearcher(10, Money.ZERO),
                        200,
                        nonMonoLcb,
                        distFiler,
                        n -> outcomeWith(n.isZero() ? Money.ZERO : Money.of(5_000), Money.of(60_000)))
                .choose(Money.of(50_000));

        newSearch(
                        holding,
                        value,
                        basis,
                        true,
                        false,
                        false,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        twoHoldings,
                        1,
                        endpointSearcher(10, Money.ZERO),
                        200,
                        nonMonoLcb,
                        distFiler,
                        n -> outcomeWith(n.isZero() ? Money.of(5_000) : Money.ZERO, Money.of(60_000)))
                .choose(Money.of(50_000));

        // Both taxOnShares > 0, withoutTax > 0 -> firstLimit = 100; missed = $5, steps = 50 < 200 -> retries (L468,
        // L481, L485/486).
        var retryCount = new AtomicInteger();
        PipelineNoteSearcher missingSearcher = (scope, eval) -> {
            int c = retryCount.incrementAndGet();
            var unusedLow = eval.apply(scope.low());
            var unusedHigh = eval.apply(scope.high());
            return CapitalDividendFound.builder()
                    .value(scope.high())
                    .convergence(Convergence.builder()
                            .measure(Convergence.Measure.UNEXPLORED)
                            .steps(c == 1 ? 50 : 10)
                            .limit(scope.limit())
                            .missed(c == 1 ? Money.of(5) : Money.ZERO)
                            .build())
                    .build();
        };
        newSearch(
                        holding,
                        value,
                        basis,
                        true,
                        false,
                        false,
                        true,
                        Money.of(5_000),
                        Money.ZERO,
                        twoHoldings,
                        1,
                        missingSearcher,
                        200,
                        nonMonoLcb,
                        distFiler,
                        n -> outcomeWith(Money.of(5_000), Money.of(70_000)))
                .choose(Money.of(50_000));
        assertThat(retryCount.get()).isEqualTo(2);

        // Zero-income taxpayer so least.least() == 0 -> tighter == ceiling; steps == limit -> L485 false & L486 false
        // (skips retry)!
        var zeroIncomeLcb = lossCarriedBackFor(SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer(ALEX, Money.ZERO).withEmploymentIncomeOwedAtDeath(Money.of(100))))
                        .build())
                .corporations(List.of(simpleOpCo(OPCO, Money.of(100_000), Money.of(100))))
                .holdings(List.of(holding))
                .build());
        var noRetryCount = new AtomicInteger();
        PipelineNoteSearcher maxedSearcher = (scope, eval) -> {
            noRetryCount.incrementAndGet();
            var unusedLow = eval.apply(scope.low());
            var unusedHigh = eval.apply(scope.high());
            return CapitalDividendFound.builder()
                    .value(scope.high())
                    .convergence(Convergence.builder()
                            .measure(Convergence.Measure.UNEXPLORED)
                            .steps(scope.limit())
                            .limit(scope.limit())
                            .missed(Money.of(5))
                            .build())
                    .build();
        };
        newSearch(
                        holding,
                        value,
                        basis,
                        true,
                        false,
                        false,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        twoHoldings,
                        1,
                        maxedSearcher,
                        100,
                        zeroIncomeLcb,
                        distFiler,
                        n -> outcomeWith(Money.of(5_000), Money.of(70_000)))
                .choose(Money.of(50_000));
        assertThat(noRetryCount.get()).isEqualTo(1);

        // Same zero-income taxpayer (tighter == ceiling), steps < limit -> L485 false, L486 true (runs retry!).
        var stepsRetryCount = new AtomicInteger();
        PipelineNoteSearcher shortStepsSearcher = (scope, eval) -> {
            stepsRetryCount.incrementAndGet();
            var unusedLow = eval.apply(scope.low());
            var unusedHigh = eval.apply(scope.high());
            return CapitalDividendFound.builder()
                    .value(scope.high())
                    .convergence(Convergence.builder()
                            .measure(Convergence.Measure.UNEXPLORED)
                            .steps(10)
                            .limit(scope.limit())
                            .missed(Money.of(5))
                            .build())
                    .build();
        };
        newSearch(
                        holding,
                        value,
                        basis,
                        true,
                        false,
                        false,
                        true,
                        Money.ZERO,
                        Money.ZERO,
                        twoHoldings,
                        1,
                        shortStepsSearcher,
                        200,
                        zeroIncomeLcb,
                        distFiler,
                        n -> outcomeWith(Money.of(5_000), Money.of(70_000)))
                .choose(Money.of(50_000));
        assertThat(stepsRetryCount.get()).isEqualTo(2);
    }

    // -------------------------------------------------------------------------
    // 5. Pipeline end-to-end & direct branch coverage
    // -------------------------------------------------------------------------

    @Test
    void pipelineChoosesRouteByMostToHeirsAndLeastTaxMultiHoldingAndPrecedingYears() {
        // Appreciated investments in OpCo: s. 88(1)(d) bump eliminates corporate capital gains tax on route=true,
        // so route=true beats route=false under BOTH MOST_TO_HEIRS and LEAST_TAX (hits L255, L277 true, L306)!
        var appreciatedOpCo = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(YEAR_END)
                .windUp(WindUpYear.builder()
                        .investments(Money.of(100_000))
                        .investmentsCostBase(Money.of(20_000))
                        .paidUpCapital(Money.of(100))
                        .build())
                .build();
        var routeReq = SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer(ALEX, Money.of(200_000))))
                        .build())
                .corporations(List.of(appreciatedOpCo))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false).build())
                        .build()))
                .build();

        var byHeirs = calculate(routeReq.withPolicy(SharesAtDeathPolicy.builder()
                .propertyDistributed(SharesAtDeathPolicy.PropertyDistributed.MOST_TO_HEIRS)
                .build()));
        var byLeastTax = calculate(routeReq.withPolicy(SharesAtDeathPolicy.builder()
                .propertyDistributed(SharesAtDeathPolicy.PropertyDistributed.LEAST_TAX)
                .build()));
        assertThat(requireNonNull(byHeirs.deceased()
                                .get(ALEX)
                                .holdings()
                                .get(OPCO)
                                .pipeline())
                        .elections())
                .anySatisfy(e -> {
                    assertThat(e.election()).isEqualTo(SharesAtDeathCalculator.ROUTE_ELECTION);
                    assertThat(e.option()).isEqualTo("true");
                });
        assertThat(requireNonNull(byLeastTax
                                .deceased()
                                .get(ALEX)
                                .holdings()
                                .get(OPCO)
                                .pipeline())
                        .elections())
                .anySatisfy(e -> {
                    assertThat(e.election()).isEqualTo(SharesAtDeathCalculator.ROUTE_ELECTION);
                    assertThat(e.option()).isEqualTo("true");
                });

        // Two pipeline holdings: first has route & note given (h.pipeline() != null -> hits L217 true),
        // second searches note (loop j != index -> hits L396), plus policy.lossCarriedBack=IN_FULL (L412) and
        // explicit estate.lossCarriedBack (L413) and precedingYears non-empty (L416, L417, L420).
        var twoPipeBase = SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer(ALEX, Money.of(100_000))))
                        .precedingYears(List.of(PersonalTaxRequest.builder()
                                .year(Year.of(2025))
                                .people(List.of(Taxpayer.builder()
                                        .id(ALEX)
                                        .name("Alex")
                                        .age(74)
                                        .otherIncome(Money.of(80_000))
                                        .sharesGainOrLoss(Money.of(20_000))
                                        .build()))
                                .build()))
                        .build())
                .corporations(List.of(
                        simpleOpCo(OPCO, Money.of(50_000), Money.of(100)),
                        simpleOpCo(OPCO_2, Money.of(40_000), Money.of(100))))
                .holdings(List.of(
                        Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OPCO)
                                .sharesAdjustedCostBase(Money.of(100))
                                .way(Way.PIPELINE)
                                .pipeline(simplePipeline(NEWCO, false)
                                        .propertyDistributed(false)
                                        .note(Money.of(50_000))
                                        .build())
                                .build(),
                        Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OPCO_2)
                                .sharesAdjustedCostBase(Money.of(100))
                                .way(Way.PIPELINE)
                                .pipeline(simplePipeline(NEWCO_2, false)
                                        .propertyDistributed(false)
                                        .build())
                                .build()))
                .build();

        var withPreceding = calculate(twoPipeBase);
        assertThat(withPreceding.deceased().get(ALEX).pipeline()).isNotNull();

        var withGivenLoss = calculate(twoPipeBase.toBuilder()
                .estates(List.of(Estate.builder()
                        .deceasedId(ALEX)
                        .lossCarriedBack(Money.ZERO)
                        .build()))
                .build());
        assertThat(withGivenLoss.deceased().get(ALEX).pipeline()).isNotNull();

        var withInFull = calculate(twoPipeBase.withPolicy(SharesAtDeathPolicy.builder()
                .lossCarriedBack(SharesAtDeathPolicy.LossCarriedBack.IN_FULL)
                .build()));
        assertThat(withInFull.deceased().get(ALEX).pipeline()).isNotNull();

        // noteLimit == 0 with MOST_TO_ESTATE -> returns noteLimit immediately (L389).
        var zeroLimitResp = calculate(SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer(ALEX, Money.ZERO)))
                        .build())
                .corporations(List.of(simpleOpCo(OPCO, Money.of(50_000), Money.ZERO)))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.ZERO)
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false)
                                .propertyDistributed(false)
                                .valuationDayExcess(Money.of(50_000))
                                .build())
                        .build()))
                .build());
        assertThat(requireNonNull(zeroLimitResp
                                .deceased()
                                .get(ALEX)
                                .holdings()
                                .get(OPCO)
                                .pipeline())
                        .note())
                .isEqualTo(Money.ZERO);
    }

    @Test
    void pipelineDirectCacheRouteNoteAndNullSearcherBranches() {
        var req = SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer(ALEX, Money.of(50_000))))
                        .build())
                .corporations(List.of(simpleOpCo(OPCO, Money.of(50_000), Money.of(100))))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false).build())
                        .build()))
                .build();
        var norm = SharesAtDeathTestUtils.normalizer().normalize(req);
        var holding = norm.getHoldings().getFirst();
        var key = HoldingKey.of(ALEX, OPCO);
        var asking = new Asking();
        var ctx = RunContext.builder()
                .request(norm)
                .asking(asking)
                .choosing(true)
                .holdings(Map.of(ALEX, List.of(holding)))
                .build();
        var parts = new PayoutParts(ctx);
        var values = new ValueAtDeath(ctx, parts, YEAR, CorporateTaxTestUtils.calculator());
        var filer = new FinalReturnsFiler(ctx, List.of(), PersonalTaxEngineTestUtils.calculator());
        var estateReturns = new EstateReturns(
                ctx, EstateIncomeTaxTestUtils.CALCULATOR, InflationIndex.of(YEAR, norm.getInflationRate()));
        var lcb = new LossCarriedBackChosen(
                ctx, filer, estateReturns, ElectingSharesAtDeathCalculator::searchLossCarriedBack);
        Pipeline.Work dummyWork = new Pipeline.Work() {
            @Override
            public Held held(Holding h, Map<CorporationId, CorporateTax> wound) {
                return syntheticHeld(h.getCorporationId(), Money.of(50_000), Money.of(100), null);
            }

            @Override
            public Held paidAs(Holding h, Held held, Way way, Distribution paid) {
                return held;
            }

            @Override
            public SharesAtDeath.Outcome outcome(
                    Way way,
                    PersonId person,
                    List<Held> holdings,
                    Province province,
                    PersonalTaxResponse withoutShares) {
                return outcomeWith(Money.ZERO, Money.of(50_000));
            }

            @Override
            public WorkingMoney filingNoise() {
                return WorkingMoney.ZERO;
            }

            @Override
            public WorkingMoney baseReturnNoise(PersonId person, Province province) {
                return WorkingMoney.ZERO;
            }
        };
        var windUpFiler = new WindUpFiler(ctx, List.of(), YEAR, CorporateTaxTestUtils.calculator(), (h, e) -> {
            throw new AssertionError("not called");
        });
        var pipeNoSearcher = new Pipeline(
                ctx,
                windUpFiler,
                values,
                estateReturns,
                lcb,
                SharesAtDeathTestUtils.rules(),
                CorporateTaxTestUtils.calculator(),
                null,
                YEAR,
                200,
                false,
                RefundKept.ROUNDS,
                dummyWork);

        // pipelineHeldIfReady: route == null -> null; route set & note null -> null; both set -> non-null (L478).
        assertThat(pipeNoSearcher.pipelineHeldIfReady(holding, Money.of(50_000)))
                .isNull();
        asking.pipelineRoutes.put(key, false);
        assertThat(pipeNoSearcher.pipelineHeldIfReady(holding, Money.of(50_000)))
                .isNull();

        // choosePipelineFor with pipelineRoutes present but pipelineNotes absent -> misses cache (L245) and hits
        // noteSearcher == null (L392)!
        var byHolder = new LinkedHashMap<PersonId, List<Held>>();
        byHolder.put(ALEX, List.of(syntheticHeld(OPCO, Money.of(50_000), Money.of(100), null)));
        assertThatIllegalStateException()
                .isThrownBy(() -> pipeNoSearcher.choosePipelineFor(byHolder, BASE_PERSONAL_RESPONSE));

        // Now populate pipelineNotes -> cache hit (L240, L241, L245)!
        asking.pipelineNotes.put(key, Money.of(50_000));
        assertThat(pipeNoSearcher.pipelineHeldIfReady(holding, Money.of(50_000)))
                .isNotNull();
        var byHolderHit = new LinkedHashMap<PersonId, List<Held>>();
        byHolderHit.put(ALEX, List.of(syntheticHeld(OPCO, Money.of(50_000), Money.of(100), null)));
        pipeNoSearcher.choosePipelineFor(byHolderHit, BASE_PERSONAL_RESPONSE);
        assertThat(byHolderHit.get(ALEX).getFirst().pipeline()).isNotNull();

        // With givenRoute matching cached route (L241 false, L244 true -> cache hit!)
        // and givenRoute differing from cached route (L244 false -> cache miss!).
        var holdingRouteFalse =
                holding.withPipeline(holding.findPipeline().orElseThrow().withPropertyDistributed(false));
        var ctxMatch = ctx.toBuilder()
                .holdings(Map.of(ALEX, List.of(holdingRouteFalse)))
                .build();
        var pipeMatch = new Pipeline(
                ctxMatch,
                windUpFiler,
                values,
                estateReturns,
                lcb,
                SharesAtDeathTestUtils.rules(),
                CorporateTaxTestUtils.calculator(),
                ElectingSharesAtDeathCalculator::searchPipelineNote,
                YEAR,
                200,
                false,
                RefundKept.ROUNDS,
                dummyWork);
        var byHolderMatch = new LinkedHashMap<PersonId, List<Held>>();
        byHolderMatch.put(ALEX, List.of(syntheticHeld(OPCO, Money.of(50_000), Money.of(100), null)));
        pipeMatch.choosePipelineFor(byHolderMatch, BASE_PERSONAL_RESPONSE);
        assertThat(requireNonNull(byHolderMatch.get(ALEX).getFirst().pipeline()).propertyDistributed())
                .isFalse();

        var holdingRouteTrue =
                holding.withPipeline(holding.findPipeline().orElseThrow().withPropertyDistributed(true));
        var ctxDiff = ctx.toBuilder()
                .holdings(Map.of(ALEX, List.of(holdingRouteTrue)))
                .build();
        var pipeDiff = new Pipeline(
                ctxDiff,
                windUpFiler,
                values,
                estateReturns,
                lcb,
                SharesAtDeathTestUtils.rules(),
                CorporateTaxTestUtils.calculator(),
                ElectingSharesAtDeathCalculator::searchPipelineNote,
                YEAR,
                200,
                false,
                RefundKept.ROUNDS,
                dummyWork);
        var byHolderDiff = new LinkedHashMap<PersonId, List<Held>>();
        byHolderDiff.put(ALEX, List.of(syntheticHeld(OPCO, Money.of(50_000), Money.of(100), null)));
        pipeDiff.choosePipelineFor(byHolderDiff, BASE_PERSONAL_RESPONSE);
        assertThat(requireNonNull(byHolderDiff.get(ALEX).getFirst().pipeline()).propertyDistributed())
                .isTrue();
    }

    @Test
    void pipelineGivenDistributionTriggersAdjustedForPipelineKeptAndRedesignation() {
        // OpCo with RDTOH + GRIP winding up into NewCo; given distributions.pipeline triggers RefundKept branches
        // inside adjustedForPipelineKept (L355, L357, L362, L366):
        // 1) Distribution with excessive eligible dividend -> Part III.1 tax or redesignation!
        // 2) Distribution past NewCo's means -> pastMeans / redesignation (L355 true, L366 true)!
        var opCo = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(YEAR_END)
                .opening(Opening.builder()
                        .notional(NotionalAccounts.builder()
                                .grip(Money.of(10_000))
                                .eligibleRdtoh(Money.ZERO)
                                .nonEligibleRdtoh(Money.of(5_000))
                                .cda(Money.ZERO)
                                .cdaNetGains(Money.ZERO)
                                .cdaLifeInsurance(Money.ZERO)
                                .cdaCapitalDividendsReceived(Money.ZERO)
                                .cdaCapitalDividendsPaid(Money.ZERO)
                                .build())
                        .build())
                .windUp(WindUpYear.builder()
                        .cash(Money.of(50_000))
                        .paidUpCapital(Money.of(100))
                        .build())
                .build();

        // Distribution leaving refund forgone (no taxable dividend paid on NewCo -> dividendRefundForgone > 0, no
        // redesignation)
        // AND distribution exceeding NewCo's funds (pastMeans -> redesignated = true).
        var base = SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer(ALEX, Money.of(100_000))))
                        .build())
                .corporations(List.of(opCo))
                .build();

        // Case A: zero taxable dividend on NewCo with route searched -> keeps refund forgone (L357 false, L366 false).
        var keptResp = calculate(base.toBuilder()
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .distributions(Distributions.builder()
                                .pipeline(Distribution.builder()
                                        .paidUpCapital(Money.ZERO)
                                        .capital(Money.ZERO)
                                        .eligible(Money.ZERO)
                                        .nonEligible(Money.of(1_000))
                                        .build())
                                .build())
                        .pipeline(simplePipeline(NEWCO, false)
                                .note(Money.of(20_000))
                                .build())
                        .build()))
                .build());
        assertThat(keptResp.deceased().get(ALEX).pipeline()).isNotNull();

        // Case B: distribution with eligible dividend exceeding NewCo's GRIP and funds -> redesignated (L355 true, L366
        // true).
        var redesignatedResp = calculate(base.toBuilder()
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .distributions(Distributions.builder()
                                .pipeline(Distribution.builder()
                                        .paidUpCapital(Money.ZERO)
                                        .capital(Money.ZERO)
                                        .eligible(Money.of(50_000))
                                        .nonEligible(Money.of(50_000))
                                        .build())
                                .build())
                        .pipeline(simplePipeline(NEWCO, false)
                                .note(Money.of(20_000))
                                .build())
                        .build()))
                .build());
        assertThat(redesignatedResp.deceased().get(ALEX).pipeline()).isNotNull();

        // Case C: no RDTOH, exact matching non-eligible dividend -> kept == 0, partIII1 == 0, notPaid == 0,
        // !redesignated (L357 true).
        var exactResp = calculate(SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer(ALEX, Money.of(100_000))))
                        .build())
                .corporations(List.of(simpleOpCo(OPCO, Money.of(50_000), Money.of(100))))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .distributions(Distributions.builder()
                                .pipeline(Distribution.builder()
                                        .paidUpCapital(Money.ZERO)
                                        .capital(Money.ZERO)
                                        .eligible(Money.ZERO)
                                        .nonEligible(Money.of(30_000))
                                        .build())
                                .build())
                        .pipeline(simplePipeline(NEWCO, false)
                                .note(Money.of(20_000))
                                .build())
                        .build()))
                .build());
        assertThat(exactResp.deceased().get(ALEX).pipeline()).isNotNull();
    }

    @Test
    void pipelineExplicitWindUpElectionsIncompleteRefusedAndCompleteCached() {
        var opCo = simpleOpCo(OPCO, Money.of(50_000), Money.of(100));
        var baseReq = SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(PersonalTaxRequest.builder()
                        .year(YEAR)
                        .people(List.of(taxpayer(ALEX, Money.ZERO)))
                        .build())
                .corporations(List.of(opCo))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false)
                                .propertyDistributed(false)
                                .note(Money.of(20_000))
                                .build())
                        .build()))
                .build();

        // Incomplete windUpElections entry for NewCo -> refused at L559 on windUpElections[0]!
        var incompleteReq = baseReq.toBuilder()
                .windUpElections(List.of(WindUpElections.builder()
                        .corporationId(NEWCO)
                        .corporations(List.of(
                                CorporateTaxElections.builder().id(OPCO).build(),
                                CorporateTaxElections.builder().id(NEWCO).build()))
                        .build()))
                .build();
        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> calculate(incompleteReq))
                .satisfies(e ->
                        assertThat(e.getErrors()).anyMatch(err -> err.field().equals("windUpElections[0]")));

        // Complete windUpElections entry for NewCo -> hits L551 & L555 (cache lookup & reuse)!
        var group = PipelineRules.group(
                baseReq,
                baseReq.getHoldings().getFirst(),
                YEAR,
                PipelineRules.GroupSpec.builder()
                        .death(DEATH)
                        .opCoAtDeath(opCo)
                        .valueAtDeath(Money.of(50_000))
                        .note(Money.of(20_000))
                        .includeControlAndClosing(true)
                        .build());
        var optCorp = CorporateTaxTestUtils.calculator()
                .optimized(CorporateTaxRequest.builder()
                        .year(YEAR)
                        .corporations(List.of(requireNonNull(group.get(OPCO)), requireNonNull(group.get(NEWCO))))
                        .build());
        var completeEntry = WindUpElections.builder()
                .corporationId(NEWCO)
                .corporations(optCorp.request().request().getCorporations().stream()
                        .map(CorporateTaxElections::of)
                        .toList())
                .build();
        var completeReq =
                baseReq.toBuilder().windUpElections(List.of(completeEntry)).build();
        var completeResp = calculate(completeReq);
        assertThat(completeResp.deceased().get(ALEX).pipeline()).isNotNull();

        // Direct test of filedCache hit (L551) vs pipelineFiledCache hit (L555) when place != null!
        var withEntry = SharesAtDeathTestUtils.normalizer().normalize(completeReq);
        var asking = new Asking();
        var h = withEntry.getHoldings().getFirst();
        var ctx = RunContext.builder()
                .request(withEntry)
                .asking(asking)
                .choosing(true)
                .holdings(Map.of(ALEX, List.of(h)))
                .build();
        var parts = new PayoutParts(ctx);
        var values = new ValueAtDeath(ctx, parts, YEAR, CorporateTaxTestUtils.calculator());
        var filer = new FinalReturnsFiler(ctx, List.of(), PersonalTaxEngineTestUtils.calculator());
        var estateReturns = new EstateReturns(
                ctx, EstateIncomeTaxTestUtils.CALCULATOR, InflationIndex.of(YEAR, withEntry.getInflationRate()));
        var lcb = new LossCarriedBackChosen(ctx, filer, estateReturns, null);
        var windUpFiler = new WindUpFiler(
                ctx, withEntry.getWindUpElections(), YEAR, CorporateTaxTestUtils.calculator(), (holding, e) -> {
                    throw new AssertionError("not called");
                });
        var pipe = new Pipeline(
                ctx,
                windUpFiler,
                values,
                estateReturns,
                lcb,
                SharesAtDeathTestUtils.rules(),
                CorporateTaxTestUtils.calculator(),
                null,
                YEAR,
                200,
                false,
                RefundKept.ROUNDS,
                new Pipeline.Work() {
                    @Override
                    public Held held(Holding holding, Map<CorporationId, CorporateTax> wound) {
                        throw new AssertionError("not called");
                    }

                    @Override
                    public Held paidAs(Holding holding, Held held, Way way, Distribution paid) {
                        throw new AssertionError("not called");
                    }

                    @Override
                    public SharesAtDeath.Outcome outcome(
                            Way way,
                            PersonId person,
                            List<Held> holdings,
                            Province province,
                            PersonalTaxResponse withoutShares) {
                        throw new AssertionError("not called");
                    }

                    @Override
                    public WorkingMoney filingNoise() {
                        return WorkingMoney.ZERO;
                    }

                    @Override
                    public WorkingMoney baseReturnNoise(PersonId person, Province province) {
                        return WorkingMoney.ZERO;
                    }
                });
        // First call computes & puts into pipelineFiledCache; second call hits pipelineFiledCache (L555 true)!
        assertThat(pipe.pipelineHeldIfReady(h, Money.of(50_000))).isNotNull();
        assertThat(pipe.pipelineHeldIfReady(h, Money.of(50_000))).isNotNull();
        // Put matching entry into filedCache -> hits L551 true!
        var asked = pipe.askedPipeline(h, Money.of(50_000), false, Money.of(20_000), Money.ZERO, completeEntry);
        asking.filedCache.put(
                Filing.builder().corporationId(NEWCO).build(),
                Filed.builder().request(asked).response(optCorp.result()).build());
        assertThat(pipe.pipelineHeldIfReady(h, Money.of(50_000))).isNotNull();
    }

    @Test
    void pipelineBaseElectionsWithPurchaserRdtohOutsideAssociateDividendsPaidAndSubsidiary() {
        var finalReturns = PersonalTaxRequest.builder()
                .year(YEAR)
                .people(List.of(taxpayer(ALEX, Money.of(100_000))))
                .build();

        // Case 1: OpCo has ERDTOH + NERDTOH + GRIP (pays both eligible and non-eligible > $2 to NewCo, giving NewCo
        // Part IV RDTOH!) plus an outsideAssociate (no windUp -> hits L671) -> opCoSingleMove == true (L676-683).
        var opCoBothDivs = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(YEAR_END)
                .associatedGroup("g1")
                .opening(Opening.builder()
                        .notional(NotionalAccounts.builder()
                                .grip(Money.of(1_000))
                                .eligibleRdtoh(Money.of(200))
                                .nonEligibleRdtoh(Money.of(300))
                                .cda(Money.ZERO)
                                .cdaNetGains(Money.ZERO)
                                .cdaLifeInsurance(Money.ZERO)
                                .cdaCapitalDividendsReceived(Money.ZERO)
                                .cdaCapitalDividendsPaid(Money.ZERO)
                                .build())
                        .build())
                .windUp(WindUpYear.builder()
                        .cash(Money.of(5_000))
                        .paidUpCapital(Money.of(100))
                        .build())
                .build();
        var resp1 = calculate(SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(finalReturns)
                .corporations(List.of(opCoBothDivs))
                .outsideAssociates(List.of(OutsideAssociate.builder()
                        .corporationId(OTHER_CORP)
                        .associatedGroup("g1")
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false)
                                .propertyDistributed(false)
                                .build())
                        .build()))
                .build());
        assertThat(resp1.deceased().get(ALEX).pipeline()).isNotNull();

        // Case 2: Same OpCo ALSO paid eligible dividend before wind-up (hits L679 false -> returns null -> L610 false).
        var resp2 = calculate(SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(finalReturns)
                .corporations(
                        List.of(opCoBothDivs.withDividendsPaid(Dividends.of(DividendType.ELIGIBLE, Money.of(50)))))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false)
                                .propertyDistributed(false)
                                .build())
                        .build()))
                .build());
        assertThat(resp2.deceased().get(ALEX).pipeline()).isNotNull();

        // Case 3: Same OpCo ALSO paid non-eligible dividend before wind-up (hits L680 false -> returns null).
        var resp3 = calculate(SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(finalReturns)
                .corporations(
                        List.of(opCoBothDivs.withDividendsPaid(Dividends.of(DividendType.NON_ELIGIBLE, Money.of(50)))))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false)
                                .propertyDistributed(false)
                                .build())
                        .build()))
                .build());
        assertThat(resp3.deceased().get(ALEX).pipeline()).isNotNull();

        // Case 4: OpCo has GRIP just $1 below its deemed dividend (so eligible > 0 and non-eligible == $1 <= $2 -> L678
        // false -> returns null).
        var opCoTinyNonElig = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(YEAR_END)
                .opening(Opening.builder()
                        .notional(NotionalAccounts.builder()
                                .grip(Money.of(5_399))
                                .eligibleRdtoh(Money.of(500))
                                .nonEligibleRdtoh(Money.ZERO)
                                .cda(Money.ZERO)
                                .cdaNetGains(Money.ZERO)
                                .cdaLifeInsurance(Money.ZERO)
                                .cdaCapitalDividendsReceived(Money.ZERO)
                                .cdaCapitalDividendsPaid(Money.ZERO)
                                .build())
                        .build())
                .windUp(WindUpYear.builder()
                        .cash(Money.of(5_000))
                        .paidUpCapital(Money.of(100))
                        .build())
                .build();
        var resp4 = calculate(SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(finalReturns)
                .corporations(List.of(opCoTinyNonElig))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false)
                                .propertyDistributed(false)
                                .build())
                        .build()))
                .build());
        assertThat(resp4.deceased().get(ALEX).pipeline()).isNotNull();

        // Case 5: OpCo has a subsidiary SUBCO with NERDTOH winding up into OpCo (s. 84(2)), and OpCo winds up into
        // NewCo
        // giving NewCo Part IV RDTOH -> SUBCO hits L674 (!c.getId().equals(opCoId)) -> returns null!
        var subWithRdtoh = CorporateTaxYear.builder()
                .id(SUBCO)
                .name("SubCo")
                .taxYearEnd(YEAR_END)
                .opening(Opening.builder()
                        .notional(NotionalAccounts.builder()
                                .grip(Money.ZERO)
                                .eligibleRdtoh(Money.ZERO)
                                .nonEligibleRdtoh(Money.of(200))
                                .cda(Money.ZERO)
                                .cdaNetGains(Money.ZERO)
                                .cdaLifeInsurance(Money.ZERO)
                                .cdaCapitalDividendsReceived(Money.ZERO)
                                .cdaCapitalDividendsPaid(Money.ZERO)
                                .build())
                        .build())
                .windUp(WindUpYear.builder()
                        .cash(Money.of(2_000))
                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                .id(COMMON)
                                .paidUpCapital(Money.of(100))
                                .build()))
                        .shareholders(List.of(WindUpYear.Shareholder.builder()
                                .corporationId(OPCO)
                                .holdings(List.of(WindUpYear.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(100))
                                        .adjustedCostBase(Money.of(100))
                                        .build()))
                                .build()))
                        .build())
                .build();
        var parentOpCo = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(YEAR_END)
                .windUp(WindUpYear.builder()
                        .cash(Money.of(3_000))
                        .paidUpCapital(Money.of(100))
                        .subsidiaries(List.of(
                                Subsidiary.builder().corporationId(SUBCO).build()))
                        .build())
                .build();
        var resp5 = calculate(SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(finalReturns)
                .corporations(List.of(subWithRdtoh, parentOpCo))
                .subsidiariesWoundUp(List.of(SubsidiaryWoundUp.builder()
                        .corporationId(SUBCO)
                        .propertyDistributed(false)
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false)
                                .propertyDistributed(false)
                                .build())
                        .build()))
                .otherHoldings(List.of(OtherHolding.builder()
                        .corporationId(SUBCO)
                        .holderCorporationId(OPCO)
                        .payoutShare(Rate.ONE)
                        .build()))
                .build());
        assertThat(resp5.deceased().get(ALEX).pipeline()).isNotNull();

        // Case 6: SUBCO with ZERO RDTOH winding up into OpCo (which has RDTOH -> gives NewCo Part IV RDTOH),
        // so SUBCO hits L681/L682 false!
        var subNoRdtoh = CorporateTaxYear.builder()
                .id(SUBCO)
                .name("SubCo")
                .taxYearEnd(YEAR_END)
                .windUp(WindUpYear.builder()
                        .cash(Money.of(1_000))
                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                .id(COMMON)
                                .paidUpCapital(Money.of(100))
                                .build()))
                        .shareholders(List.of(WindUpYear.Shareholder.builder()
                                .corporationId(OPCO)
                                .holdings(List.of(WindUpYear.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(100))
                                        .adjustedCostBase(Money.of(100))
                                        .build()))
                                .build()))
                        .build())
                .build();
        var opCoWithRdtohAndSub = opCoBothDivs.withWindUp(opCoBothDivs.getWindUp().toBuilder()
                .subsidiaries(List.of(Subsidiary.builder().corporationId(SUBCO).build()))
                .build());
        var resp6 = calculate(SharesAtDeathRequest.builder()
                .year(YEAR)
                .finalReturns(finalReturns)
                .corporations(List.of(subNoRdtoh, opCoWithRdtohAndSub))
                .subsidiariesWoundUp(List.of(SubsidiaryWoundUp.builder()
                        .corporationId(SUBCO)
                        .propertyDistributed(false)
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(simplePipeline(NEWCO, false)
                                .propertyDistributed(false)
                                .build())
                        .build()))
                .otherHoldings(List.of(OtherHolding.builder()
                        .corporationId(SUBCO)
                        .holderCorporationId(OPCO)
                        .payoutShare(Rate.ONE)
                        .build()))
                .build());
        assertThat(resp6.deceased().get(ALEX).pipeline()).isNotNull();
    }
}
