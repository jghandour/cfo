package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.corporate.tax.CorporateTaxElections;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.AtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Estate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FinalReturnElections;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathCalculator.WindUpElections;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.Taxpayer;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Post-mortem pipeline unit tests ({@link Way#PIPELINE}, ss. 84.1, 88(1), 84(2), 40(3.4)/(3.61), 112(3.2), 164(6),
 * 256(7), and 257).
 */
class PipelineSharesAtDeathTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId OPCO_2 = CorporationId.of("opco2");
    private static final CorporationId NEWCO = CorporationId.of("newco");
    private static final CorporationId NEWCO_2 = CorporationId.of("newco2");
    private static final LocalDate DEATH = LocalDate.parse("2026-06-15");

    private static SharesAtDeath calculate(SharesAtDeathRequest request) {
        return SharesAtDeathTestUtils.calculate(request);
    }

    private static CorporateTaxYear getNewCo(java.util.Map<CorporationId, CorporateTaxYear> group) {
        return requireNonNull(group.get(NEWCO));
    }

    @Test
    void mostToEstateNoteCutsBelowHardCostWhenRdtohRefundOutweighsEstateTax() {
        var opCo = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .opening(Opening.builder()
                        .notional(Opening.builder().build().getNotional().toBuilder()
                                .nonEligibleRdtoh(Money.of(10_000))
                                .build())
                        .build())
                .windUp(WindUpYear.builder()
                        .cash(Money.of(50_000))
                        .paidUpCapital(Money.of(100))
                        .build())
                .build();
        var base = SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .corporations(List.of(opCo))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .build())
                        .build()));

        var upToHardCost = calculate(base.policy(SharesAtDeathPolicy.builder()
                        .pipelineNote(SharesAtDeathPolicy.PipelineNote.UP_TO_THE_HARD_COST)
                        .build())
                .build());
        var mostToEstate = calculate(base.policy(SharesAtDeathPolicy.DEFAULT).build());

        var fullPipeline = requireNonNull(
                upToHardCost.deceased().get(ALEX).holdings().get(OPCO).pipeline());
        var fullOutcome = requireNonNull(upToHardCost.deceased().get(ALEX).pipeline());
        var optPipeline = requireNonNull(
                mostToEstate.deceased().get(ALEX).holdings().get(OPCO).pipeline());
        var optOutcome = requireNonNull(mostToEstate.deceased().get(ALEX).pipeline());

        assertThat(fullPipeline.note()).isEqualByComparingTo(Money.of("60000.00"));
        assertThat(fullPipeline.purchaserWindUp().nonEligibleDividend()).isEqualByComparingTo(Money.ZERO);
        assertThat(optPipeline.note()).isLessThan(fullPipeline.note());
        assertThat(optOutcome.toHeirs()).isGreaterThan(fullOutcome.toHeirs());
        assertThat(optPipeline.elections())
                .anySatisfy(e -> assertThat(e.election()).isEqualTo(SharesAtDeathCalculator.PIPELINE_NOTE_ELECTION));
    }

    @Test
    void section164_6CarriesBackSaleCostsAndNewCoLossWithoutFiftyPercentCarveOut() {
        // Case A: sale costs with a full note create a capital loss released under s. 40(3.4)(b) / s. 40(3.61) and
        // carried back under s. 164(6)(c).
        var withCostsReq = SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .otherIncome(Money.of(300_000))
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(100_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .note(Money.of(100_000))
                                .outlaysAndExpenses(Money.of(4_000))
                                .build())
                        .build()))
                .build();
        var withCosts = calculate(withCostsReq);
        var costsOutcome = requireNonNull(withCosts.deceased().get(ALEX).pipeline());
        assertThat(costsOutcome.estateDisposition().outlaysAndExpenses()).isEqualByComparingTo(Money.of("4000.00"));
        assertThat(costsOutcome.estateDisposition().capitalGain()).isEqualByComparingTo(Money.of("-4000.00"));
        assertThat(costsOutcome.capitalLossesTransferred()).isEqualByComparingTo(Money.of("4000.00"));
        assertThat(costsOutcome.capitalGain().minus(costsOutcome.capitalLossesTransferred()))
                .isEqualByComparingTo(Money.of("95900.00"));
        assertThat(costsOutcome.toHeirs())
                .isEqualByComparingTo(
                        Money.of(100_000).minus(costsOutcome.taxOnShares()).minus(Money.of(4_000)));

        // Case B: NewCo shares were issued on the s. 84.1 sale (not on death), so s. 112(3.2)(a)(iii)'s 50% carve-out
        // does not apply: CDA eliminates the full $59,900 loss on NewCo's shares.
        var cdaWindUp = calculate(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .opening(Opening.builder()
                                .notional(Opening.builder().build().getNotional().toBuilder()
                                        .cda(Money.of(60_000))
                                        .cdaNetGains(Money.of(60_000))
                                        .build())
                                .build())
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(100_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .note(Money.of(40_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .build());
        var cdaOutcome = requireNonNull(cdaWindUp.deceased().get(ALEX).pipeline());
        // The year's line 3 with the sale's own row (proceeds and cost the $100,000 value at death, no outlays).
        assertThat(cdaOutcome.estateDisposition().adjustedCostBase()).isEqualByComparingTo(Money.of("160000.00"));
        assertThat(cdaOutcome.estateDisposition().proceedsOfDisposition()).isEqualByComparingTo(Money.of("100100.00"));
        assertThat(cdaOutcome.estateDisposition().stopLossReduction()).isEqualByComparingTo(Money.of("59900.00"));
        assertThat(cdaOutcome.estateDisposition().capitalGain()).isEqualByComparingTo(Money.ZERO);

        // Case C: When NewCo distributes taxable dividends (no CDA), the loss on NewCo's shares IS eligible for
        // s. 164(6)(c) carry-back (up to net capital loss excess), and an explicit excess is refused.
        var taxableReq = SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .otherIncome(Money.of(300_000))
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(100_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .note(Money.of(40_000))
                                .outlaysAndExpenses(Money.of(2_000))
                                .build())
                        .build()))
                .policy(SharesAtDeathPolicy.builder()
                        .lossCarriedBack(SharesAtDeathPolicy.LossCarriedBack.IN_FULL)
                        .build())
                .build();
        var taxable = calculate(taxableReq);
        var taxableOutcome = requireNonNull(taxable.deceased().get(ALEX).pipeline());
        assertThat(taxableOutcome.estateDisposition().stopLossReduction()).isEqualByComparingTo(Money.ZERO);
        assertThat(taxableOutcome.estateDisposition().capitalGain()).isEqualByComparingTo(Money.of("-62000.00"));
        assertThat(taxableOutcome.capitalLossesTransferred()).isEqualByComparingTo(Money.of("62000.00"));
        assertThat(taxableOutcome.capitalGain().minus(taxableOutcome.capitalLossesTransferred()))
                .isEqualByComparingTo(Money.of("37900.00"));

        var partialCarried = calculate(taxableReq.toBuilder()
                .estates(List.of(Estate.builder()
                        .deceasedId(ALEX)
                        .lossCarriedBack(Money.of(10_000))
                        .build()))
                .build());
        assertThat(requireNonNull(partialCarried.deceased().get(ALEX).pipeline())
                        .capitalLossesTransferred())
                .isEqualByComparingTo(Money.of("10000.00"));

        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> calculate(taxableReq.toBuilder()
                        .estates(List.of(Estate.builder()
                                .deceasedId(ALEX)
                                .lossCarriedBack(Money.of(63_000))
                                .build()))
                        .build()))
                .satisfies(e ->
                        assertThat(e.getErrors()).anyMatch(err -> err.field().equals("estates[0].lossCarriedBack")));
    }

    @Test
    void theSalesYearIsTheClosingsWhereTheClosingsYearCanBeginAtTheDeath() {
        // Death June 15, 2026; OpCo closes March 1, 2027, within twelve months of it. Whether the sale, immediately
        // after the death, shares the closing's taxation year turns on where that year ends, not on the closing day:
        // a year of at most twelve months (s. 249(5)) ending more than twelve months after the death began after it.
        var request = SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2027))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .otherIncome(Money.of(300_000))
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2027-03-01"))
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(100_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .note(Money.of(100_000))
                                .outlaysAndExpenses(Money.of(2_000))
                                .build())
                        .build()))
                .build();

        // The closing's T3 year ending December 31, 2027 began on January 1, 2027 at the earliest, so the sale is in
        // an earlier one, the first.
        var calendar = requireNonNull(calculate(withEstateYearEnd(request, "2027-12-31"))
                .deceased()
                .get(ALEX)
                .pipeline());
        assertThat(requireNonNull(calendar.saleDisposition()).capitalGain()).isEqualByComparingTo(Money.of("-2000.00"));
        // The closing's year has NewCo's row alone: its shares' cost the value at death less the note, nil.
        assertThat(calendar.estateDisposition().adjustedCostBase()).isEqualByComparingTo(Money.ZERO);

        // The closing's year ending June 14, 2027, twelve months from the death: the first, with the sale in it.
        var twelveMonths = requireNonNull(calculate(request.toBuilder()
                        .estates(List.of(Estate.builder()
                                .deceasedId(ALEX)
                                .taxYearEnd(LocalDate.parse("2027-06-14"))
                                .build()))
                        .build())
                .deceased()
                .get(ALEX)
                .pipeline());
        assertThat(twelveMonths.saleDisposition()).isNull();
        assertThat(twelveMonths.estateDisposition().adjustedCostBase()).isEqualByComparingTo(Money.of("100000.00"));
        assertThat(twelveMonths.estateDisposition().outlaysAndExpenses()).isEqualByComparingTo(Money.of("2000.00"));
        // No taxYearEnd: the twelve months from the death holding the closing, the same year.
        assertThat(calculate(request).deceased().get(ALEX).pipeline()).isEqualTo(twelveMonths);

        // A year of at most twelve months holds the closing only where it ends on or after it and less than twelve
        // months after it (s. 249(5)): one ending February 29, 2028 began March 1, 2027 at the earliest; one ending
        // March 1, 2028 began after the closing, and one ending February 28, 2027 before it.
        assertThat(SharesAtDeathTestUtils.validator().validate(withEstateYearEnd(request, "2028-02-29")))
                .isEmpty();
        assertViolation(withEstateYearEnd(request, "2028-03-01"), "estates[0].taxYearEnd");
        assertViolation(withEstateYearEnd(request, "2027-02-28"), "estates[0].taxYearEnd");
    }

    private static SharesAtDeathRequest withEstateYearEnd(SharesAtDeathRequest request, String end) {
        return request.toBuilder()
                .estates(List.of(Estate.builder()
                        .deceasedId(ALEX)
                        .taxYearEnd(LocalDate.parse(end))
                        .build()))
                .build();
    }

    @Test
    void hardCostGrindsFloorAtZeroSplitRefusalsPucReductionAndShortCashLossDenied() {
        // V-day excess past valueAtDeath floors s. 84.1(2)(a.1) ACB at zero (s. 257), leaving hardCost = OpCo PUC.
        var floored = calculate(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(100_000))
                                .paidUpCapital(Money.of(5_000))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .valuationDayExcess(Money.of(250_000))
                                .note(Money.of(5_000))
                                .build())
                        .build()))
                .build());
        var flooredPipe =
                requireNonNull(floored.deceased().get(ALEX).holdings().get(OPCO).pipeline());
        assertThat(flooredPipe.adjustedCostBase()).isEqualByComparingTo(Money.ZERO);
        assertThat(flooredPipe.hardCost()).isEqualByComparingTo(Money.of("5000.00"));

        // Split refusals: past FMV (s. 69(1)(b)) when OpCo PUC > valueAtDeath vs past hardCost (s. 84.1(1)(b)) when
        // ground ACB < valueAtDeath.
        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> calculate(SharesAtDeathRequest.builder()
                        .year(Year.of(2026))
                        .finalReturns(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(Taxpayer.builder()
                                        .id(ALEX)
                                        .name("Alex")
                                        .age(80)
                                        .dateOfDeath(DEATH)
                                        .build()))
                                .build())
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(OPCO)
                                .name("OpCo")
                                .taxYearEnd(LocalDate.parse("2026-12-31"))
                                .windUp(WindUpYear.builder()
                                        .cash(Money.of(100_000))
                                        .paidUpCapital(Money.of(200_000))
                                        .build())
                                .build()))
                        .holdings(List.of(Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OPCO)
                                .sharesAdjustedCostBase(Money.of(100))
                                .pipeline(Holding.Pipeline.builder()
                                        .purchaserCorporationId(NEWCO)
                                        .distributedOnWindingUp(false)
                                        .note(Money.of(120_000))
                                        .build())
                                .build()))
                        .build()))
                .satisfies(e -> assertThat(e.getErrors()).singleElement().satisfies(err -> {
                    assertThat(err.field()).isEqualTo("holdings[0].pipeline.note");
                    assertThat(err.message())
                            .isEqualTo("must be at most the shares' value at death: a note past it isn't covered"
                                    + " (docs/model/README.md, Scope): $100000.00");
                }));

        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> calculate(SharesAtDeathRequest.builder()
                        .year(Year.of(2026))
                        .finalReturns(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(Taxpayer.builder()
                                        .id(ALEX)
                                        .name("Alex")
                                        .age(80)
                                        .dateOfDeath(DEATH)
                                        .build()))
                                .build())
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(OPCO)
                                .name("OpCo")
                                .taxYearEnd(LocalDate.parse("2026-12-31"))
                                .windUp(WindUpYear.builder()
                                        .cash(Money.of(100_000))
                                        .paidUpCapital(Money.of(100))
                                        .build())
                                .build()))
                        .holdings(List.of(Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OPCO)
                                .sharesAdjustedCostBase(Money.of(100))
                                .pipeline(Holding.Pipeline.builder()
                                        .purchaserCorporationId(NEWCO)
                                        .distributedOnWindingUp(false)
                                        .capitalGainsDeductionClaimed(Money.of(30_000))
                                        .note(Money.of(80_000))
                                        .build())
                                .build()))
                        .build()))
                .satisfies(e -> assertThat(e.getErrors()).singleElement().satisfies(err -> {
                    assertThat(err.field()).isEqualTo("holdings[0].pipeline.note");
                    assertThat(err.message())
                            .isEqualTo("must be at most the shares' hard cost (s. 84.1(1)(b)): $70000.00");
                }));

        // s. 84.1(1)(a) PUC reduction: E = 70,000, D = 60,000 -> B = 10,000, A = 20,000 -> F = 10,000, NewCo PUC =
        // 10,000.
        var pucReduced = calculate(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(100_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .capitalGainsDeductionClaimed(Money.of(30_000))
                                .note(Money.of(60_000))
                                .paidUpCapital(Money.of(20_000))
                                .build())
                        .build()))
                .build());
        var pucPipe = requireNonNull(
                pucReduced.deceased().get(ALEX).holdings().get(OPCO).pipeline());
        assertThat(pucPipe.paidUpCapital()).isEqualByComparingTo(Money.of("20000.00"));
        assertThat(pucPipe.paidUpCapitalDeducted()).isEqualByComparingTo(Money.of("10000.00"));
        assertThat(pucPipe.purchaserWindUp().paidUpCapitalReturned()).isEqualByComparingTo(Money.of("10000.00"));

        // Short cash after death (s. 40(2)(g)(ii)): valueAtDeath $100,000, closing cash $70,000 -> noteRepaid = $70,000
        // and unpaid $30,000 creates no capital loss.
        var shortCash = calculate(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2027))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .otherIncome(Money.of(300_000))
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .estates(List.of(Estate.builder()
                        .deceasedId(ALEX)
                        .taxYearEnd(LocalDate.parse("2027-06-14"))
                        .build()))
                .atDeath(AtDeath.builder()
                        .windUpYear(Year.of(2026))
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(OPCO)
                                .name("OpCo")
                                .taxYearEnd(LocalDate.parse("2026-12-31"))
                                .windUp(WindUpYear.builder()
                                        .cash(Money.of(100_000))
                                        .paidUpCapital(Money.of(100))
                                        .build())
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2027-06-01"))
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(70_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .note(Money.of(100_000))
                                .build())
                        .build()))
                .build());
        var shortPipe = requireNonNull(
                shortCash.deceased().get(ALEX).holdings().get(OPCO).pipeline());
        var shortOut = requireNonNull(shortCash.deceased().get(ALEX).pipeline());
        assertThat(shortPipe.note()).isEqualByComparingTo(Money.of("100000.00"));
        assertThat(shortPipe.noteRepaid()).isEqualByComparingTo(Money.of("70000.00"));
        assertThat(shortOut.estateDisposition().capitalGain()).isEqualByComparingTo(Money.ZERO);
        assertThat(shortOut.toHeirs()).isEqualByComparingTo(Money.of(70_000).minus(shortOut.taxOnShares()));
    }

    @Test
    void hardCostReadsThePaidUpCapitalAtTheDeath() {
        // s. 84.1(1)(b) E(i): the paid-up capital "immediately before the disposition", the sale just after the death:
        // the corporation as it stood then ($40,000), not at the closing ($100). The grind leaves the cost nil.
        var response = calculate(SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2027))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .atDeath(AtDeath.builder()
                        .windUpYear(Year.of(2026))
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(OPCO)
                                .name("OpCo")
                                .taxYearEnd(LocalDate.parse("2026-12-31"))
                                .windUp(WindUpYear.builder()
                                        .cash(Money.of(100_000))
                                        .paidUpCapital(Money.of(40_000))
                                        .build())
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2027-06-01"))
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(100_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .valuationDayExcess(Money.of(100_000))
                                .note(Money.ZERO)
                                .build())
                        .build()))
                .build());
        var pipeline = requireNonNull(
                response.deceased().get(ALEX).holdings().get(OPCO).pipeline());
        assertThat(pipeline.adjustedCostBase()).isEqualByComparingTo(Money.ZERO);
        assertThat(pipeline.hardCost()).isEqualByComparingTo(Money.of("40000.00"));
    }

    @Test
    void bumpProratesStillHeldWhenInvestmentsDroppedAndPreservesNonCapitalLossesUnderSection256_7() {
        // At death: investments FMV = $100,000, ACB = $20,000; during hold half was sold, so closing has
        // investments FMV = $50,000, ACB = $10,000 and non-capital losses = $10,000 (intact under s. 256(7)(a)).
        var req = SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2027))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .estates(List.of(Estate.builder()
                        .deceasedId(ALEX)
                        .taxYearEnd(LocalDate.parse("2027-06-14"))
                        .build()))
                .atDeath(AtDeath.builder()
                        .windUpYear(Year.of(2026))
                        .corporations(List.of(CorporateTaxYear.builder()
                                .id(OPCO)
                                .name("OpCo")
                                .taxYearEnd(LocalDate.parse("2026-12-31"))
                                .windUp(WindUpYear.builder()
                                        .investments(Money.of(100_000))
                                        .investmentsCostBase(Money.of(20_000))
                                        .paidUpCapital(Money.of(100))
                                        .build())
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2027-06-01"))
                        .opening(Opening.builder()
                                .nonCapitalLosses(Money.of(10_000))
                                .build())
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(10_000))
                                .investments(Money.of(50_000))
                                .investmentsCostBase(Money.of(10_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .propertyDistributed(true)
                                .note(Money.of(80_000))
                                .build())
                        .build()))
                .build();

        var response = calculate(req);
        // s. 88(1)(d) bump on NewCo is capped at pro-rated death FMV $50,000 less cost $10,000 = $40,000, leaving
        // NewCo's capital gain at $0 instead of triggering WindingUp.lossesAfterControlAcquired refusal.
        var newCo = requireNonNull(response.corporations().get(NEWCO));
        assertThat(newCo.getWindUp().capitalGain()).isEqualByComparingTo(Money.ZERO);
        assertThat(newCo.elections()).anySatisfy(e -> {
            assertThat(e.election()).contains("88(1)(d)");
            assertThat(e.amount()).isEqualByComparingTo(Money.of("40000.00"));
        });
        // Even exceeding the pro-rated bump ($40,000) in explicit windUpElections is refused at $40,000.
        var valueAtDeath = requireNonNull(
                        response.deceased().get(ALEX).holdings().get(OPCO).pipeline())
                .hardCost();
        var atDeathOpCo = req.findAtDeath().orElseThrow().getCorporations().getFirst();
        var dummyGroup = PipelineRules.group(
                req,
                req.getHoldings().getFirst(),
                Year.of(2027),
                PipelineRules.GroupSpec.builder()
                        .death(DEATH)
                        .opCoAtDeath(atDeathOpCo)
                        .valueAtDeath(valueAtDeath)
                        .note(Money.of(80_000))
                        .route(true)
                        .includeControlAndClosing(true)
                        .build());
        var builtNewCo = getNewCo(dummyGroup);
        var optimizedGroup = CorporateTaxTestUtils.calculator()
                .optimized(CorporateTaxRequest.builder()
                        .year(Year.of(2027))
                        .corporations(List.of(requireNonNull(dummyGroup.get(OPCO)), builtNewCo))
                        .build())
                .request()
                .request()
                .getCorporations();
        var opCoElections = CorporateTaxElections.of(optimizedGroup.getFirst());
        var optNewCo = optimizedGroup.getLast();
        var bump45NewCo = CorporateTaxElections.of(optNewCo.withWindUp(optNewCo.getWindUp().toBuilder()
                .subsidiaries(List.of(
                        optNewCo.getWindUp().getSubsidiaries().getFirst().withBumpDesignated(Money.of(45_000))))
                .build()));
        var excessBumpReq = req.toBuilder()
                .windUpElections(List.of(WindUpElections.builder()
                        .corporationId(NEWCO)
                        .corporations(List.of(opCoElections, bump45NewCo))
                        .build()))
                .build();
        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> calculate(excessBumpReq))
                .satisfies(e ->
                        assertThat(e.getErrors()).anyMatch(err -> err.field().endsWith("bumpDesignated")));
    }

    @Test
    void validatesPipelineOwnershipDatesRoutesAndIdentifiers() {
        var validPerson = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .age(80)
                .dateOfDeath(DEATH)
                .build();
        var validCorp = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .windUp(WindUpYear.builder()
                        .cash(Money.of(100_000))
                        .paidUpCapital(Money.of(100))
                        .build())
                .build();

        // Classed shares 100% held by Alex via windUpHolderId are accepted.
        var classedValid = SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(validPerson))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(100_000))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(ShareClassId.of("common"))
                                        .issuedShares(BigDecimal.ONE)
                                        .paidUpCapital(Money.of(100))
                                        .remainingProperty(true)
                                        .build()))
                                .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                        .holderId(PartyId.of(ALEX.value()))
                                        .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                        .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                .shareClassId(ShareClassId.of("common"))
                                                .shares(BigDecimal.ONE)
                                                .build()))
                                        .build()))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .way(Way.PIPELINE)
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .build())
                        .build()))
                .build();
        assertThat(SharesAtDeathTestUtils.validator().validate(classedValid)).isEmpty();
        assertThat(calculate(classedValid).deceased().get(ALEX).pipeline()).isNotNull();

        // Closing on or before death is refused.
        assertViolation(
                SharesAtDeathRequest.builder()
                        .year(Year.of(2026))
                        .finalReturns(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(Taxpayer.builder()
                                        .id(ALEX)
                                        .name("Alex")
                                        .age(80)
                                        .dateOfDeath(LocalDate.parse("2026-12-31"))
                                        .build()))
                                .build())
                        .corporations(List.of(validCorp))
                        .holdings(List.of(Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OPCO)
                                .sharesAdjustedCostBase(Money.of(100))
                                .pipeline(Holding.Pipeline.builder()
                                        .purchaserCorporationId(NEWCO)
                                        .distributedOnWindingUp(false)
                                        .build())
                                .build()))
                        .build(),
                "holdings[0].pipeline");

        // Co-holder (OtherHolding) or second holding lacking pipeline or duplicate purchaserCorporationId refused.
        assertViolation(
                SharesAtDeathRequest.builder()
                        .year(Year.of(2026))
                        .finalReturns(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(
                                        validPerson,
                                        Taxpayer.builder()
                                                .id(SAM)
                                                .name("Sam")
                                                .age(78)
                                                .build()))
                                .build())
                        .corporations(List.of(validCorp))
                        .holdings(List.of(Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OPCO)
                                .payoutShare(Rate.of("0.5"))
                                .pipeline(Holding.Pipeline.builder()
                                        .purchaserCorporationId(NEWCO)
                                        .distributedOnWindingUp(false)
                                        .build())
                                .build()))
                        .otherHoldings(List.of(OtherHolding.builder()
                                .corporationId(OPCO)
                                .holderId(PartyId.of(SAM.value()))
                                .payoutShare(Rate.of("0.5"))
                                .build()))
                        .build(),
                "holdings[0].pipeline");

        assertViolation(
                SharesAtDeathRequest.builder()
                        .year(Year.of(2026))
                        .finalReturns(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(validPerson))
                                .build())
                        .corporations(
                                List.of(validCorp, validCorp.withId(OPCO_2).withName("OpCo2")))
                        .holdings(List.of(
                                Holding.builder()
                                        .holderId(ALEX)
                                        .corporationId(OPCO)
                                        .pipeline(Holding.Pipeline.builder()
                                                .purchaserCorporationId(NEWCO)
                                                .distributedOnWindingUp(false)
                                                .build())
                                        .build(),
                                Holding.builder()
                                        .holderId(ALEX)
                                        .corporationId(OPCO_2)
                                        .build()))
                        .build(),
                "holdings[1].pipeline");

        assertViolation(
                SharesAtDeathRequest.builder()
                        .year(Year.of(2026))
                        .finalReturns(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(validPerson))
                                .build())
                        .corporations(
                                List.of(validCorp, validCorp.withId(OPCO_2).withName("OpCo2")))
                        .holdings(List.of(
                                Holding.builder()
                                        .holderId(ALEX)
                                        .corporationId(OPCO)
                                        .pipeline(Holding.Pipeline.builder()
                                                .purchaserCorporationId(NEWCO)
                                                .distributedOnWindingUp(false)
                                                .build())
                                        .build(),
                                Holding.builder()
                                        .holderId(ALEX)
                                        .corporationId(OPCO_2)
                                        .pipeline(Holding.Pipeline.builder()
                                                .purchaserCorporationId(NEWCO)
                                                .distributedOnWindingUp(false)
                                                .build())
                                        .build()))
                        .build(),
                "holdings[1].pipeline.purchaserCorporationId");

        // Route conflict: bumpDesignated > 0 alongside propertyDistributed: false.
        assertViolation(
                SharesAtDeathRequest.builder()
                        .year(Year.of(2026))
                        .finalReturns(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(validPerson))
                                .build())
                        .corporations(List.of(validCorp))
                        .holdings(List.of(Holding.builder()
                                .holderId(ALEX)
                                .corporationId(OPCO)
                                .pipeline(Holding.Pipeline.builder()
                                        .purchaserCorporationId(NEWCO)
                                        .distributedOnWindingUp(false)
                                        .propertyDistributed(false)
                                        .build())
                                .build()))
                        .windUpElections(List.of(WindUpElections.builder()
                                .corporationId(NEWCO)
                                .corporations(List.of(CorporateTaxElections.of(CorporateTaxYear.builder()
                                        .id(NEWCO)
                                        .name("NewCo")
                                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                                        .windUp(WindUpYear.builder()
                                                .subsidiaries(List.of(Subsidiary.builder()
                                                        .corporationId(OPCO)
                                                        .payoutShare(Rate.ONE)
                                                        .propertyDistributed(true)
                                                        .bumpDesignated(Money.of(100))
                                                        .build()))
                                                .build())
                                        .build())))
                                .build()))
                        .build(),
                "holdings[0].pipeline.propertyDistributed");
    }

    @Test
    void waysPoliciesAndGivenElectionsRoundTripWithPipeline() {
        var req = SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(ALEX)
                                .name("Alex")
                                .age(80)
                                .otherIncome(Money.of(250_000))
                                .dateOfDeath(DEATH)
                                .build()))
                        .build())
                .corporations(List.of(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .windUp(WindUpYear.builder()
                                .cash(Money.of(200_000))
                                .paidUpCapital(Money.of(100))
                                .build())
                        .build()))
                .holdings(List.of(Holding.builder()
                        .holderId(ALEX)
                        .corporationId(OPCO)
                        .sharesAdjustedCostBase(Money.of(100))
                        .pipeline(Holding.Pipeline.builder()
                                .purchaserCorporationId(NEWCO)
                                .distributedOnWindingUp(false)
                                .build())
                        .build()))
                .build();

        var heirs = calculate(req);
        assertThat(heirs.deceased().get(ALEX).way()).isEqualTo(Way.PIPELINE);
        var leastTax = calculate(req.toBuilder()
                .policy(SharesAtDeathPolicy.builder()
                        .wayOut(SharesAtDeathPolicy.WayOut.LEAST_TAX)
                        .build())
                .build());
        assertThat(leastTax.deceased().get(ALEX).way()).isEqualTo(Way.PIPELINE);

        // Two corporations held alone by Alex get distinct NewCos and both pipeline elections can round-trip.
        var corporations = new ArrayList<>(req.getCorporations());
        corporations.add(CorporateTaxYear.builder()
                .id(OPCO_2)
                .name("OpCo2")
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .windUp(WindUpYear.builder()
                        .cash(Money.of(50_000))
                        .paidUpCapital(Money.of(100))
                        .build())
                .build());
        var holdings = new ArrayList<>(req.getHoldings());
        holdings.add(Holding.builder()
                .holderId(ALEX)
                .corporationId(OPCO_2)
                .sharesAdjustedCostBase(Money.of(100))
                .pipeline(Holding.Pipeline.builder()
                        .purchaserCorporationId(NEWCO_2)
                        .distributedOnWindingUp(false)
                        .build())
                .build());
        var multiReq =
                req.toBuilder().corporations(corporations).holdings(holdings).build();
        var multi = calculate(multiReq);
        assertThat(multi.corporations()).containsKeys(OPCO, OPCO_2, NEWCO, NEWCO_2);

        // Passing explicit FinalReturnElections for PIPELINE filings leaves finalReturns identical.
        var pTax = PersonalTaxEngineTestUtils.calculator()
                .optimized(multiReq.getFinalReturns().toBuilder()
                        .people(List.of(multiReq.getFinalReturns()
                                .getPeople()
                                .getFirst()
                                .withSharesGainOrLoss(multi.deceased().get(ALEX).capitalGain())))
                        .build())
                .request()
                .request();
        var withFinal = calculate(multiReq.toBuilder()
                .finalReturnElections(List.of(
                        FinalReturnElections.builder()
                                .elections(PersonalTaxElections.of(multiReq.getFinalReturns()))
                                .build(),
                        FinalReturnElections.builder()
                                .deceasedId(ALEX)
                                .way(Way.DOUBLE_TAX)
                                .elections(PersonalTaxElections.of(pTax))
                                .build(),
                        FinalReturnElections.builder()
                                .deceasedId(ALEX)
                                .way(Way.LOSS_CARRY_BACK)
                                .elections(PersonalTaxElections.of(multiReq.getFinalReturns()))
                                .build(),
                        FinalReturnElections.builder()
                                .deceasedId(ALEX)
                                .way(Way.FIFTY_PERCENT_SOLUTION)
                                .elections(PersonalTaxElections.of(multiReq.getFinalReturns()))
                                .build(),
                        FinalReturnElections.builder()
                                .deceasedId(ALEX)
                                .way(Way.PIPELINE)
                                .elections(PersonalTaxElections.of(pTax))
                                .build()))
                .build());
        assertThat(requireNonNull(withFinal.deceased().get(ALEX).pipeline()).taxOnShares())
                .isEqualByComparingTo(
                        requireNonNull(multi.deceased().get(ALEX).pipeline()).taxOnShares());
    }

    private void assertViolation(SharesAtDeathRequest request, String field) {
        var paths = SharesAtDeathTestUtils.validator().validate(request).stream()
                .map(v -> v.getPropertyPath().toString())
                .toList();
        assertThat(paths).contains(field);
    }
}
