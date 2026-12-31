package com.jagsits.financial.realty;

import static com.jagsits.financial.realty.RealPropertyTestUtils.CALCULATOR;
import static com.jagsits.financial.realty.RealPropertyTestUtils.NORMALIZER;
import static com.jagsits.financial.realty.RealPropertyTestUtils.dollars;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.realty.RealPropertyCalculator.Building;
import com.jagsits.financial.realty.RealPropertyCalculator.ChangeOfUse;
import com.jagsits.financial.realty.RealPropertyCalculator.ClassAddition;
import com.jagsits.financial.realty.RealPropertyCalculator.DepreciableClass;
import com.jagsits.financial.realty.RealPropertyCalculator.DesignationBox;
import com.jagsits.financial.realty.RealPropertyCalculator.Disposition;
import com.jagsits.financial.realty.RealPropertyCalculator.DispositionKind;
import com.jagsits.financial.realty.RealPropertyCalculator.FlippedPropertyEvent;
import com.jagsits.financial.realty.RealPropertyCalculator.Owner;
import com.jagsits.financial.realty.RealPropertyCalculator.OwnerType;
import com.jagsits.financial.realty.RealPropertyCalculator.Property;
import com.jagsits.financial.realty.RealPropertyCalculator.PropertyType;
import com.jagsits.financial.realty.RealPropertyCalculator.RealPropertyRequest;
import com.jagsits.financial.realty.RealPropertyCalculator.Rental;
import com.jagsits.financial.realty.RealPropertyCalculator.ResidenceCandidate;
import com.jagsits.financial.realty.RealPropertyCalculator.RolledOverFrom;
import java.time.LocalDate;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Unit, property, optimality, and validation tests for {@link RealPropertyCalculator}, Spring-free. */
class RealPropertyCalculatorTest implements WithAssertions {

    private final RealPropertyDispositions dispositions = new RealtyBeanConfig().realPropertyDispositions();

    @Test
    void fullExemptionUsesPlusOneRuleAndSavesLastYear() {
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2020-03-01"))
                        .adjustedCostBase(dollars(500_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(850_000))
                                .outlaysAndExpenses(dollars(35_000))
                                .build())
                        .build()))
                .build());

        assertThat(CALCULATOR.tablesUsed(Year.of(2026))).isNotNull();
        assertThat(result.dispositions()).hasSize(1);
        var d = result.dispositions().getFirst();
        assertThat(d.capitalGain()).isEqualTo(Money.ZERO);
        assertThat(d.principalResidenceExemption().gainBeforeExemption()).isEqualTo(dollars(315_000));
        assertThat(d.principalResidenceExemption().yearsOwned()).isEqualTo(7);
        assertThat(d.principalResidenceExemption().yearsDesignated())
                .containsExactly(2020, 2021, 2022, 2023, 2024, 2025);
        assertThat(d.principalResidenceExemption().numerator()).isEqualTo(7);
        assertThat(d.principalResidenceExemption().exemption()).isEqualTo(dollars(315_000));
        assertThat(result.designationBox()).isEqualTo(DesignationBox.ALL_OR_ALL_BUT_ONE_YEAR);
        assertThat(result.personalUseGain()).isEqualTo(Money.ZERO);
        assertThat(result.realEstateGain()).isEqualTo(Money.ZERO);
        assertThat(result.elections()).hasSize(1);
        assertThat(result.elections().getFirst().election()).isEqualTo("T2091(IND)");
        assertThat(result.elections().getFirst().policy()).isEqualTo("MOST_GAIN_PER_YEAR_FIRST");
    }

    @Test
    void singleYearOwnershipStillNeedsOneDesignatedYearForExemption() {
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2026-01-10"))
                        .adjustedCostBase(dollars(400_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-08-01"))
                                .proceedsOfDisposition(dollars(450_000))
                                .flippedPropertyEvent(FlippedPropertyEvent.ELIGIBLE_RELOCATION)
                                .build())
                        .build()))
                .build());

        var d = result.dispositions().getFirst();
        assertThat(d.principalResidenceExemption().yearsDesignated()).containsExactly(2026);
        assertThat(d.capitalGain()).isEqualTo(Money.ZERO);
    }

    @Test
    void nonResidentInAcquisitionYearLosesPlusOneRuleAndNonResidentYearsExcluded() {
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder()
                        .type(OwnerType.INDIVIDUAL)
                        .nonResidentYears(Set.of(Year.of(2022), Year.of(2023)))
                        .build())
                .properties(List.of(Property.builder()
                        .id("home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2022-05-01"))
                        .adjustedCostBase(dollars(500_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-05-01"))
                                .proceedsOfDisposition(dollars(750_000))
                                .build())
                        .build()))
                .build());

        var pre = result.dispositions().getFirst().principalResidenceExemption();
        // Owned 5 years (2022-2026); resident only 2024, 2025, 2026; non-resident in 2022 -> no +1
        assertThat(pre.yearsDesignated()).containsExactly(2024, 2025, 2026);
        assertThat(pre.numerator()).isEqualTo(3);
        assertThat(pre.exemption()).isEqualTo(dollars(150_000));
        assertThat(result.dispositions().getFirst().capitalGain()).isEqualTo(dollars(100_000));
        assertThat(result.designationBox()).isEqualTo(DesignationBox.SOME_YEARS);
    }

    @Test
    void explicitEmptyYearsDesignatedGivesZeroExemptionAndNullBox() {
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("cottage")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-07-01"))
                                .proceedsOfDisposition(dollars(420_000))
                                .build())
                        .yearsDesignated(List.of())
                        .build()))
                .build());

        var d = result.dispositions().getFirst();
        assertThat(d.principalResidenceExemption().numerator()).isEqualTo(0);
        assertThat(d.principalResidenceExemption().exemption()).isEqualTo(Money.ZERO);
        assertThat(d.capitalGain()).isEqualTo(dollars(120_000));
        assertThat(result.designationBox()).isNull();
        assertThat(result.elections()).isEmpty();
    }

    @Test
    void personalUseFloorAndLossDenialApply() {
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("tiny-cabin")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(true)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(500))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(2_500))
                                        .build())
                                .yearsDesignated(List.of())
                                .build(),
                        Property.builder()
                                .id("loss-cottage")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(true)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(400_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(350_000))
                                        .build())
                                .build()))
                .build());

        // s. 46(1): $2,500 - max($500, $1,000) = $1,500
        assertThat(result.dispositions().get(0).capitalGain()).isEqualTo(dollars(1_500));
        // s. 40(2)(g)(iii): loss deemed nil; electing calculator does not waste years on a loss
        assertThat(result.dispositions().get(1).capitalGain()).isEqualTo(Money.ZERO);
        assertThat(result.dispositions().get(1).principalResidenceExemption().yearsDesignated())
                .isEmpty();
        assertThat(result.personalUseGain()).isEqualTo(dollars(1_500));
    }

    @Test
    void nonPersonalUseInvestmentLandAllowsCapitalLossAndReportsOnRealEstateLines() {
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("land-loss")
                                .type(PropertyType.LAND)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(180_000))
                                        .outlaysAndExpenses(dollars(5_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("undisposed")
                                .type(PropertyType.LAND)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2021-01-01"))
                                .adjustedCostBase(dollars(100_000))
                                .build()))
                .build());

        assertThat(result.dispositions()).hasSize(1);
        assertThat(result.realEstateProceeds()).isEqualTo(dollars(180_000));
        assertThat(result.realEstateGain()).isEqualTo(dollars(-25_000));
        assertThat(result.personalUseGain()).isEqualTo(Money.ZERO);
    }

    @Test
    void nonPersonalUseRentalHousingUnitAllowsCapitalLossAndNoExemptionWhenNotInhabited() {
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("rental-condo")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .ordinarilyInhabited(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(500_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(470_000))
                                .build())
                        .build()))
                .build());

        assertThat(result.realEstateGain()).isEqualTo(dollars(-30_000));
        assertThat(result.dispositions().getFirst().principalResidenceExemption())
                .isNull();
    }

    @Test
    void corporationGetsNoPrincipalResidenceExemption() {
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.CORPORATION).build())
                .properties(List.of(Property.builder()
                        .id("corp-unit")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(550_000))
                                .build())
                        .build()))
                .build());

        assertThat(result.ownerType()).isEqualTo(OwnerType.CORPORATION);
        assertThat(result.dispositions().getFirst().principalResidenceExemption())
                .isNull();
        assertThat(result.realEstateGain()).isEqualTo(dollars(150_000));
        assertThat(result.elections()).isEmpty();
    }

    @Test
    void spousalRolloverUnderSection40Sub4CarriesAcquisitionDateAndDeemedYears() {
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .familyUnitYearsDesignated(Set.of(2015, 2016))
                .properties(List.of(Property.builder()
                        .id("inherited-home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2022-04-01"))
                        .adjustedCostBase(dollars(250_000))
                        .rolledOverFrom(RolledOverFrom.builder()
                                .acquisitionDate(LocalDate.parse("2015-01-01"))
                                .deemedPrincipalResidenceYears(List.of(
                                        Year.of(2015),
                                        Year.of(2016),
                                        Year.of(2017),
                                        Year.of(2018),
                                        Year.of(2019),
                                        Year.of(2020),
                                        Year.of(2021)))
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(850_000))
                                .kind(DispositionKind.DEATH)
                                .build())
                        .build()))
                .build());

        var pre = result.dispositions().getFirst().principalResidenceExemption();
        // Deemed owned 2015..2026 = 12 years; 2015 & 2016 spent in familyUnitYearsDesignated -> 10 open years
        // (2017..2026), +1 = 11/12 of $600,000 = $550,000 exempt, $50,000 gain
        assertThat(pre.yearsOwned()).isEqualTo(12);
        assertThat(pre.yearsDesignated()).containsExactly(2017, 2018, 2019, 2020, 2021, 2022, 2023, 2024, 2025, 2026);
        assertThat(pre.numerator()).isEqualTo(11);
        assertThat(pre.exemption()).isEqualTo(dollars(550_000));
        assertThat(result.dispositions().getFirst().capitalGain()).isEqualTo(dollars(50_000));
        assertThat(result.elections().getFirst().election()).isEqualTo("T1255");
    }

    @Test
    void mostGainPerYearFirstLeavesOverlapYearsForHigherGainPropertyAndUsesSoloYearsFirst() {
        // Cottage acquired 2017, sold 2026 (10 years owned, gain $100,000 -> $10,000/yr).
        // Home in familyUnit acquired 2020, projected gain $350,000 over 7 years -> $50,000/yr.
        // Overlap years 2020-2026 go to home; cottage takes solo years 2017-2019 (+1 = 4/10 -> $40,000 exempt).
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("cottage")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2017-01-01"))
                        .adjustedCostBase(dollars(200_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(300_000))
                                .build())
                        .build()))
                .familyUnit(List.of(
                        ResidenceCandidate.builder()
                                .propertyId("cottage")
                                .acquisitionDate(LocalDate.parse("2017-01-01"))
                                .projectedGain(dollars(100_000))
                                .eligibleYears(List.of(
                                        Year.of(2017),
                                        Year.of(2018),
                                        Year.of(2019),
                                        Year.of(2020),
                                        Year.of(2021),
                                        Year.of(2022),
                                        Year.of(2023),
                                        Year.of(2024),
                                        Year.of(2025),
                                        Year.of(2026)))
                                .build(),
                        ResidenceCandidate.builder()
                                .propertyId("home")
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .projectedGain(dollars(350_000))
                                .eligibleYears(List.of(
                                        Year.of(2020),
                                        Year.of(2021),
                                        Year.of(2022),
                                        Year.of(2023),
                                        Year.of(2024),
                                        Year.of(2025),
                                        Year.of(2026)))
                                .build()))
                .build());

        var pre = result.dispositions().getFirst().principalResidenceExemption();
        assertThat(pre.yearsDesignated()).containsExactly(2017, 2018, 2019);
        assertThat(pre.exemption()).isEqualTo(dollars(40_000));
        assertThat(result.dispositions().getFirst().capitalGain()).isEqualTo(dollars(60_000));
    }

    @Test
    void mostGainPerYearFirstTakesSoloYearsBeforeWonOverlapYearsToReleaseOverlap() {
        // Home acquired 2018, sold 2026 (9 years owned, needed = 8, gain $450,000 -> $50,000/yr).
        // Cottage acquired 2022, gain $50,000 over 5 years -> $10,000/yr (home outbids cottage on 2022-2026).
        // Home has 4 solo years (2018-2021) + 5 won overlap years (2022-2026). Needs 8: takes all 4 solo + 4 won
        // overlap (2022-2025), releasing 2026 for the cottage.
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2018-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(850_000))
                                .build())
                        .build()))
                .familyUnit(List.of(ResidenceCandidate.builder()
                        .propertyId("cottage")
                        .acquisitionDate(LocalDate.parse("2022-01-01"))
                        .projectedGain(dollars(50_000))
                        .eligibleYears(
                                List.of(Year.of(2022), Year.of(2023), Year.of(2024), Year.of(2025), Year.of(2026)))
                        .build()))
                .build());

        var pre = result.dispositions().getFirst().principalResidenceExemption();
        assertThat(pre.yearsDesignated()).containsExactly(2018, 2019, 2020, 2021, 2022, 2023, 2024, 2025);
        assertThat(result.dispositions().getFirst().capitalGain()).isEqualTo(Money.ZERO);
    }

    @Test
    void propertySoldFirstTakesAllOpenYearsIgnoringFamilyUnit() {
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .policy(RealPropertyPolicy.builder()
                        .principalResidenceDesignation(
                                RealPropertyPolicy.PrincipalResidenceDesignation.PROPERTY_SOLD_FIRST)
                        .build())
                .properties(List.of(Property.builder()
                        .id("cottage")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(200_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(300_000))
                                .build())
                        .build()))
                .familyUnit(List.of(ResidenceCandidate.builder()
                        .propertyId("home")
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .projectedGain(dollars(500_000))
                        .eligibleYears(List.of(
                                Year.of(2020),
                                Year.of(2021),
                                Year.of(2022),
                                Year.of(2023),
                                Year.of(2024),
                                Year.of(2025),
                                Year.of(2026)))
                        .build()))
                .build());

        assertThat(result.dispositions().getFirst().capitalGain()).isEqualTo(Money.ZERO);
        assertThat(result.elections().getFirst().policy()).isEqualTo("PROPERTY_SOLD_FIRST");
    }

    @Test
    void flippedPropertyAtGainIsBusinessIncomeAndAtLossStaysCapitalOrNil() {
        // Housing unit held < 365 days and sold at a gain without a s. 12(13)(b) life event: deemed business income
        // under s. 12(12) (proceeds - cost - outlays), zero capital gain, no PRE, excluded from Schedule 3 totals.
        var flipGain = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("flip")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2026-01-01"))
                        .adjustedCostBase(dollars(500_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-12-31"))
                                .proceedsOfDisposition(dollars(570_000))
                                .outlaysAndExpenses(dollars(20_000))
                                .build())
                        .build()))
                .build());
        assertThat(flipGain.flippedPropertyBusinessIncome()).isEqualTo(dollars(50_000));
        assertThat(flipGain.realEstateProceeds()).isEqualTo(Money.ZERO);
        assertThat(flipGain.realEstateGain()).isEqualTo(Money.ZERO);
        assertThat(flipGain.personalUseGain()).isEqualTo(Money.ZERO);
        assertThat(flipGain.designationBox()).isNull();
        var flipDisp = flipGain.dispositions().getFirst();
        assertThat(flipDisp.flippedProperty()).isTrue();
        assertThat(flipDisp.businessIncome()).isEqualTo(dollars(50_000));
        assertThat(flipDisp.capitalGain()).isEqualTo(Money.ZERO);
        assertThat(flipDisp.principalResidenceExemption()).isNull();

        // Rental housing unit with a depreciable class (including same-year addition) flipped at a gain:
        // deemed inventory throughout ownership (s. 12(12)(b), Reg. 1102(1)(b)), so excluded from additions,
        // CCA, recapture, terminal loss, and s. 13(21.1).
        var flipRentalWithClass = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.CORPORATION).build())
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(350_000))
                        .additions(List.of(ClassAddition.builder()
                                .cost(dollars(350_000))
                                .availableForUse(LocalDate.parse("2026-01-01"))
                                .build()))
                        .build()))
                .properties(List.of(Property.builder()
                        .id("corp-flip")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2026-01-01"))
                        .adjustedCostBase(dollars(500_000))
                        .building(Building.builder()
                                .classId("c1")
                                .capitalCost(dollars(350_000))
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(560_000))
                                .buildingProceeds(dollars(380_000))
                                .outlaysAndExpenses(dollars(10_000))
                                .build())
                        .build()))
                .build());
        assertThat(flipRentalWithClass.flippedPropertyBusinessIncome()).isEqualTo(dollars(50_000));
        assertThat(flipRentalWithClass.realEstateGain()).isEqualTo(Money.ZERO);
        var flippedClassRes = flipRentalWithClass.classes().getFirst();
        assertThat(flippedClassRes.additions()).isEqualTo(Money.ZERO);
        assertThat(flippedClassRes.recapturedCapitalCostAllowance()).isEqualTo(Money.ZERO);
        assertThat(flippedClassRes.terminalLoss()).isEqualTo(Money.ZERO);
        assertThat(flippedClassRes.capitalCostAllowanceClaimed()).isEqualTo(Money.ZERO);

        // Multi-property depreciable class mixing a flipped property with another building is refused.
        var mixedFlippedClass = NORMALIZER.normalize(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.CORPORATION).build())
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(500_000))
                        .build()))
                .properties(List.of(
                        Property.builder()
                                .id("kept")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(300_000))
                                .building(Building.builder()
                                        .classId("c1")
                                        .capitalCost(dollars(200_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("flip")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2026-01-01"))
                                .adjustedCostBase(dollars(400_000))
                                .building(Building.builder()
                                        .classId("c1")
                                        .capitalCost(dollars(300_000))
                                        .build())
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(450_000))
                                        .build())
                                .build()))
                .build());
        assertThatThrownBy(() -> CALCULATOR.calculate(mixedFlippedClass))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactly(new ValidationError(
                                        "depreciableClasses[0]",
                                        "a depreciable class cannot mix a flipped property (ITA s. 12(12)) with other"
                                                + " buildings")));

        // Housing unit located outside Canada (s. 12(13)(a)(i)) is NOT flipped property
        var foreignShortHold = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("us-condo")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .locatedInCanada(false)
                        .acquisitionDate(LocalDate.parse("2026-01-01"))
                        .adjustedCostBase(dollars(500_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(550_000))
                                .build())
                        .build()))
                .build());
        assertThat(foreignShortHold.flippedPropertyBusinessIncome()).isEqualTo(Money.ZERO);
        assertThat(foreignShortHold.realEstateGain()).isEqualTo(dollars(50_000));
        assertThat(foreignShortHold.dispositions().getFirst().flippedProperty()).isFalse();

        // s. 46(1) $1,000 personal-use floor tests pre-exemption gain, while s. 12(12) taxes actual profit without
        // floor
        var smallPersonalFlip = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("tiny-flip")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2026-01-01"))
                        .adjustedCostBase(dollars(500))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(1_200))
                                .build())
                        .build()))
                .build());
        assertThat(smallPersonalFlip.flippedPropertyBusinessIncome()).isEqualTo(dollars(700));
        assertThat(smallPersonalFlip.personalUseGain()).isEqualTo(Money.ZERO);

        // Mixed-use housing unit flipped at a gain reports full profit as business income
        var mixedUseFlip = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("mixed-flip")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .incomeUseShare(Rate.of("0.5"))
                        .acquisitionDate(LocalDate.parse("2026-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(460_000))
                                .build())
                        .build()))
                .build());
        assertThat(mixedUseFlip.flippedPropertyBusinessIncome()).isEqualTo(dollars(60_000));
        assertThat(mixedUseFlip.realEstateGain()).isEqualTo(Money.ZERO);
        assertThat(mixedUseFlip.personalUseGain()).isEqualTo(Money.ZERO);

        // 365 days is NOT flipped
        var held365 = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("not-flip")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .ordinarilyInhabited(false)
                        .acquisitionDate(LocalDate.parse("2025-06-01"))
                        .adjustedCostBase(dollars(500_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(550_000))
                                .build())
                        .build()))
                .build());
        assertThat(held365.realEstateGain()).isEqualTo(dollars(50_000));
        assertThat(held365.flippedPropertyBusinessIncome()).isEqualTo(Money.ZERO);

        // Capital rental housing unit sold at a loss within 365 days stays capital property: s. 12(12) triggers only
        // at a gain, so s. 12(14) business-loss denial does not apply.
        var flipLoss = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("flip-loss")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2026-01-01"))
                        .adjustedCostBase(dollars(500_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(480_000))
                                .build())
                        .build()))
                .build());
        assertThat(flipLoss.realEstateGain()).isEqualTo(dollars(-20_000));
        assertThat(flipLoss.flippedPropertyBusinessIncome()).isEqualTo(Money.ZERO);

        // Personal-use housing unit sold at a loss within 365 days still has nil loss under s. 40(2)(g)(iii)
        var personalFlipLoss = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("personal-flip-loss")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2026-01-01"))
                        .adjustedCostBase(dollars(500_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(480_000))
                                .build())
                        .build()))
                .build());
        assertThat(personalFlipLoss.personalUseGain()).isEqualTo(Money.ZERO);
        assertThat(personalFlipLoss.flippedPropertyBusinessIncome()).isEqualTo(Money.ZERO);

        // Pre-2023 disposition (< 2023-01-01): S.C. 2022, c. 19, s. 2(4) and S.C. 2023, c. 26, s. 4(4) do not apply
        var pre2023 = run(RealPropertyRequest.builder()
                .year(Year.of(2022))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("pre-2023")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2022-01-01"))
                        .adjustedCostBase(dollars(500_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2022-06-01"))
                                .proceedsOfDisposition(dollars(550_000))
                                .build())
                        .build()))
                .build());
        assertThat(pre2023.realEstateGain()).isEqualTo(dollars(50_000));
        assertThat(pre2023.flippedPropertyBusinessIncome()).isEqualTo(Money.ZERO);

        // Non-elected CHANGE_OF_USE within 365 days on/after 2023-01-01 at a gain reports flipped business income
        var flipChangeOfUse = run(RealPropertyRequest.builder()
                .year(Year.of(2023))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .policy(RealPropertyPolicy.DEFAULT.withChangeOfUse(RealPropertyPolicy.ChangeOfUse.NOT_ELECTED))
                .properties(List.of(Property.builder()
                        .id("flip-cou")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2022-06-01"))
                        .adjustedCostBase(dollars(500_000))
                        .changeOfUse(ChangeOfUse.builder()
                                .date(LocalDate.parse("2023-01-01"))
                                .toIncome(true)
                                .fairMarketValue(dollars(560_000))
                                .build())
                        .build()))
                .build());
        assertThat(flipChangeOfUse.flippedPropertyBusinessIncome()).isEqualTo(dollars(60_000));
        assertThat(flipChangeOfUse.personalUseGain()).isEqualTo(Money.ZERO);
        var couRes = flipChangeOfUse.changeOfUseResults().getFirst();
        assertThat(couRes.newBuildingCapitalCost()).isEqualTo(dollars(530_000));
        var couDisp = couRes.deemedDisposition();
        assertThat(couDisp).isNotNull();
        assertThat(couDisp.flippedProperty()).isTrue();
        assertThat(couDisp.businessIncome()).isEqualTo(dollars(60_000));
        assertThat(couDisp.capitalGain()).isEqualTo(Money.ZERO);

        // Non-elected CHANGE_OF_USE within 365 days at a loss is not refused
        var flipChangeOfUseLoss = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .policy(RealPropertyPolicy.DEFAULT.withChangeOfUse(RealPropertyPolicy.ChangeOfUse.NOT_ELECTED))
                .properties(List.of(Property.builder()
                        .id("flip-cou-loss")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2026-01-01"))
                        .adjustedCostBase(dollars(500_000))
                        .changeOfUse(ChangeOfUse.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .toIncome(false)
                                .fairMarketValue(dollars(470_000))
                                .build())
                        .build()))
                .build());
        assertThat(flipChangeOfUseLoss.realEstateGain()).isEqualTo(dollars(-30_000));
    }

    @Test
    void pureCalculatorRefusesFamilyUnit() {
        var rules = ReferenceDataTestUtils.of()
                .read(
                        com.jagsits.financial.common.reference.ReferenceTable.of(
                                com.jagsits.financial.common.reference.ReferenceTable.Type.REAL_PROPERTY_RULES,
                                com.jagsits.financial.common.Jurisdiction.FEDERAL),
                        "tax/realty/federal.json",
                        RealPropertyRules.class);
        var pure = new DefaultRealPropertyCalculator(dispositions, rules.file(), rules.used(), "test");
        var req = RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .familyUnit(List.of())
                .build();
        assertThatThrownBy(() -> pure.calculate(Elected.of(req, List.of())))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("familyUnit");
    }

    @Test
    void validationRefusesInvalidRequests() {
        // Null property in list
        assertInvalid(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(Arrays.asList((Property) null))
                .build());

        // Duplicate id
        var p = Property.builder()
                .id("dup")
                .type(PropertyType.LAND)
                .acquisitionDate(LocalDate.parse("2020-01-01"))
                .adjustedCostBase(dollars(100_000))
                .build();
        assertInvalid(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(p, p))
                .build());

        // Housing unit acquired before 1982 (s. 40(6))
        assertInvalid(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("old")
                        .type(PropertyType.HOUSING_UNIT)
                        .acquisitionDate(LocalDate.parse("1981-12-31"))
                        .adjustedCostBase(dollars(50_000))
                        .build()))
                .build());

        // Corporation with rolledOverFrom and yearsDesignated
        assertInvalidWithMessage(
                RealPropertyRequest.builder()
                        .year(Year.of(2026))
                        .owner(Owner.builder().type(OwnerType.CORPORATION).build())
                        .properties(List.of(Property.builder()
                                .id("corp")
                                .type(PropertyType.HOUSING_UNIT)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(500_000))
                                .rolledOverFrom(RolledOverFrom.builder()
                                        .acquisitionDate(LocalDate.parse("2015-01-01"))
                                        .build())
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(600_000))
                                        .build())
                                .yearsDesignated(List.of(2020))
                                .build()))
                        .build(),
                "spousal rollover",
                "corporation cannot designate");

        // RolledOverFrom before 1982 and after acquisitionDate
        assertInvalidWithMessage(
                RealPropertyRequest.builder()
                        .year(Year.of(2026))
                        .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                        .properties(List.of(
                                Property.builder()
                                        .id("r1")
                                        .type(PropertyType.HOUSING_UNIT)
                                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                                        .adjustedCostBase(dollars(500_000))
                                        .rolledOverFrom(RolledOverFrom.builder()
                                                .acquisitionDate(LocalDate.parse("1980-01-01"))
                                                .build())
                                        .build(),
                                Property.builder()
                                        .id("r2")
                                        .type(PropertyType.HOUSING_UNIT)
                                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                                        .adjustedCostBase(dollars(500_000))
                                        .rolledOverFrom(RolledOverFrom.builder()
                                                .acquisitionDate(LocalDate.parse("2021-01-01"))
                                                .build())
                                        .build()))
                        .build(),
                "before 1982",
                "must not be after acquisitionDate");

        // Disposition wrong year & before acquisitionDate
        assertInvalidWithMessage(
                RealPropertyRequest.builder()
                        .year(Year.of(2026))
                        .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                        .properties(List.of(Property.builder()
                                .id("bad-disp")
                                .type(PropertyType.LAND)
                                .acquisitionDate(LocalDate.parse("2026-06-01"))
                                .adjustedCostBase(dollars(100_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2025-06-01"))
                                        .proceedsOfDisposition(dollars(120_000))
                                        .build())
                                .build()))
                        .build(),
                "taxation year 2026",
                "must not be before acquisitionDate");

        // yearsDesignated on LAND, without disposition, null/duplicate/ineligible/familyUnit conflict/two-property
        // conflict
        assertInvalidWithMessage(
                RealPropertyRequest.builder()
                        .year(Year.of(2026))
                        .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                        .familyUnitYearsDesignated(Set.of(2022))
                        .properties(List.of(
                                Property.builder()
                                        .id("land-des")
                                        .type(PropertyType.LAND)
                                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                                        .adjustedCostBase(dollars(100_000))
                                        .yearsDesignated(List.of(2020))
                                        .build(),
                                Property.builder()
                                        .id("no-disp-des")
                                        .type(PropertyType.HOUSING_UNIT)
                                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                                        .adjustedCostBase(dollars(100_000))
                                        .yearsDesignated(List.of(2020))
                                        .build(),
                                Property.builder()
                                        .id("bad-years")
                                        .type(PropertyType.HOUSING_UNIT)
                                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                                        .adjustedCostBase(dollars(100_000))
                                        .disposition(Disposition.builder()
                                                .date(LocalDate.parse("2026-06-01"))
                                                .proceedsOfDisposition(dollars(200_000))
                                                .build())
                                        .yearsDesignated(Arrays.asList(null, 2020, 2020, 2019, 2022, 2023))
                                        .build(),
                                Property.builder()
                                        .id("overlap-prop")
                                        .type(PropertyType.HOUSING_UNIT)
                                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                                        .adjustedCostBase(dollars(100_000))
                                        .disposition(Disposition.builder()
                                                .date(LocalDate.parse("2026-06-01"))
                                                .proceedsOfDisposition(dollars(200_000))
                                                .build())
                                        .yearsDesignated(List.of(2023))
                                        .build()))
                        .build(),
                "only a housing unit",
                "only be given when the property is disposed of",
                "must not contain null",
                "duplicate designated year",
                "not eligible for designation",
                "already designated to another property");
    }

    @Test
    void designatingMoreYearsNeverIncreasesTaxableGain() {
        var base = Property.builder()
                .id("home")
                .type(PropertyType.HOUSING_UNIT)
                .personalUse(true)
                .acquisitionDate(LocalDate.parse("2020-01-01"))
                .adjustedCostBase(dollars(400_000))
                .disposition(Disposition.builder()
                        .date(LocalDate.parse("2026-06-01"))
                        .proceedsOfDisposition(Money.of("650000.01"))
                        .build())
                .build();

        Money previousGain = dollars(1_000_000);
        for (int count = 0; count <= 7; count++) {
            var years =
                    java.util.stream.IntStream.range(2020, 2020 + count).boxed().toList();
            var result = run(RealPropertyRequest.builder()
                    .year(Year.of(2026))
                    .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                    .properties(List.of(base.withYearsDesignated(years)))
                    .build());
            Money gain = result.dispositions().getFirst().capitalGain();
            assertThat(gain).isLessThanOrEqualTo(previousGain);
            previousGain = gain;
        }
        assertThat(previousGain).isEqualTo(Money.ZERO);
    }

    @Test
    void personalUseLandAndSoloYearsExceedingNeededAndRolledOverOutOfRangeYears() {
        // Personal-use land (not HOUSING_UNIT): s. 46(1) floor and s. 40(2)(g)(iii) loss denial apply
        var landResult = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("personal-land")
                        .type(PropertyType.LAND)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(50_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(40_000))
                                .build())
                        .build()))
                .build());
        assertThat(landResult.personalUseGain()).isEqualTo(Money.ZERO);

        // Solo years exceed needed: home owned 2015-2026 (12 yrs, needed = 11), cottage only 2026 -> 11 solo years
        // (2015-2025) fill needed without touching 2026; test also exercises rolledOver out-of-range deemed years
        var soloResult = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2025-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .rolledOverFrom(RolledOverFrom.builder()
                                .acquisitionDate(LocalDate.parse("2015-01-01"))
                                .deemedPrincipalResidenceYears(List.of(
                                        Year.of(2014),
                                        Year.of(2015),
                                        Year.of(2016),
                                        Year.of(2017),
                                        Year.of(2018),
                                        Year.of(2019),
                                        Year.of(2020),
                                        Year.of(2021),
                                        Year.of(2022),
                                        Year.of(2023),
                                        Year.of(2024),
                                        Year.of(2027)))
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(600_000))
                                .build())
                        .build()))
                .familyUnit(List.of(ResidenceCandidate.builder()
                        .propertyId("cottage")
                        .acquisitionDate(LocalDate.parse("2026-01-01"))
                        .projectedGain(dollars(10_000))
                        .eligibleYears(List.of(Year.of(2026)))
                        .build()))
                .build());
        assertThat(soloResult.dispositions().getFirst().capitalGain()).isEqualTo(Money.ZERO);
        assertThat(soloResult
                        .dispositions()
                        .getFirst()
                        .principalResidenceExemption()
                        .yearsDesignated())
                .hasSize(11)
                .doesNotContain(2014, 2026, 2027);

        // Year before 1982, missing year/owner/acquisitionDate/disposition.date/rolledOver.acquisitionDate
        assertInvalid(RealPropertyRequest.builder()
                .year(Year.of(1981))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .build());
        assertInvalid(RealPropertyRequest.builder()
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .build());
        assertInvalid(RealPropertyRequest.builder().year(Year.of(2026)).build());
        assertInvalid(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .type(PropertyType.LAND)
                                .adjustedCostBase(dollars(10_000))
                                .build(),
                        Property.builder()
                                .id("land-rollover")
                                .type(PropertyType.LAND)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(10_000))
                                .rolledOverFrom(RolledOverFrom.builder().build())
                                .disposition(Disposition.builder()
                                        .proceedsOfDisposition(dollars(20_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("home-null-disp-date")
                                .type(PropertyType.HOUSING_UNIT)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(10_000))
                                .disposition(Disposition.builder()
                                        .proceedsOfDisposition(dollars(20_000))
                                        .build())
                                .yearsDesignated(List.of(2020))
                                .build()))
                .build());
    }

    @Test
    void explicitAndElectedPropertiesShareFamilyUnitAnd1982BoundaryAndEqualGainPerYearTie() {
        // Year 1982 boundary is valid (both request year and acquisitionDate / rolledOverFrom in 1982)
        var y1982 = run(RealPropertyRequest.builder()
                .year(Year.of(1982))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("h82")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("1982-01-01"))
                        .adjustedCostBase(dollars(50_000))
                        .rolledOverFrom(RolledOverFrom.builder()
                                .acquisitionDate(LocalDate.parse("1982-01-01"))
                                .deemedPrincipalResidenceYears(List.of(Year.of(1982)))
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("1982-12-31"))
                                .proceedsOfDisposition(dollars(60_000))
                                .flippedPropertyEvent(FlippedPropertyEvent.DEATH)
                                .build())
                        .build()))
                .build());
        assertThat(y1982.dispositions().getFirst().capitalGain()).isEqualTo(Money.ZERO);

        // Explicit years on prop1 reserve those years so elected prop2 does not collide;
        // also equal gain/year tie with familyUnit candidate goes to sold property (not strictly outbid)
        var mixed = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("prop1")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(true)
                                .acquisitionDate(LocalDate.parse("2022-01-01"))
                                .adjustedCostBase(dollars(300_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(400_000))
                                        .build())
                                .yearsDesignated(List.of(2022, 2023))
                                .build(),
                        Property.builder()
                                .id("prop2")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(true)
                                .acquisitionDate(LocalDate.parse("2022-01-01"))
                                .adjustedCostBase(dollars(300_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(400_000))
                                        .build())
                                .build()))
                .familyUnit(List.of(ResidenceCandidate.builder()
                        .propertyId("other")
                        .acquisitionDate(LocalDate.parse("2022-01-01"))
                        .projectedGain(dollars(100_000))
                        .eligibleYears(List.of(Year.of(2024), Year.of(2025), Year.of(2026)))
                        .build()))
                .build());
        assertThat(mixed.dispositions().get(1).principalResidenceExemption().yearsDesignated())
                .containsExactly(2024, 2025, 2026);
    }

    @Test
    void rentalIncomeExpensesPersonalPortionCoOwnerAndClass1Cca() {
        // Gross = 36,000 + 1,000 = 37,000; Expenses = 12,000 (interest 6,000 + taxes 3,000 + insurance 1,500 + repairs
        // 1,500)
        // Personal portion from incomeUseShare 0.75 -> 25% of 12,000 = 3,000; deductible = 9,000; net before adj =
        // 28,000
        // Co-owner share 0.5 -> 14,000; co-owner other expenses = 500 -> income before CCA = 13,500
        // Class 1 UCC 300,000 -> max CCA 4% = 12,000 <= 13,500 -> claimed 12,000 -> net rental = 1,500; closing UCC =
        // 288,000
        var result = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("duplex")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .incomeUseShare(Rate.of("0.75"))
                        .building(Building.builder()
                                .capitalCost(dollars(320_000))
                                .classId("c1")
                                .build())
                        .rental(Rental.builder()
                                .grossRents(dollars(36_000))
                                .otherIncome(dollars(1_000))
                                .interestAndBankCharges(dollars(6_000))
                                .propertyTaxes(dollars(3_000))
                                .insurance(dollars(1_500))
                                .repairsAndMaintenance(dollars(1_500))
                                .coOwnerShare(Rate.of("0.5"))
                                .coOwnerOtherExpenses(dollars(500))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(300_000))
                        .build()))
                .build());

        var t776 = result.t776();
        assertThat(t776).isNotNull();
        assertThat(t776.grossRentalIncome()).isEqualTo(dollars(37_000));
        assertThat(t776.rentals().getFirst().personalPortion()).isEqualTo(dollars(3_000));
        assertThat(t776.rentals().getFirst().deductibleExpenses()).isEqualTo(dollars(9_000));
        assertThat(t776.netBeforeAdjustments()).isEqualTo(dollars(28_000));
        assertThat(t776.coOwnerNetIncome()).isEqualTo(dollars(14_000));
        assertThat(t776.coOwnerOtherExpenses()).isEqualTo(dollars(500));
        assertThat(t776.capitalCostAllowance()).isEqualTo(dollars(12_000));
        assertThat(t776.netRentalIncome()).isEqualTo(dollars(1_500));
        assertThat(result.corporateRentalIncome()).isNull();

        var cls = result.classes().getFirst();
        assertThat(cls.maximumCapitalCostAllowance()).isEqualTo(dollars(12_000));
        assertThat(cls.capitalCostAllowanceClaimed()).isEqualTo(dollars(12_000));
        assertThat(cls.closingUndepreciatedCapitalCost()).isEqualTo(dollars(288_000));
    }

    @Test
    void riipBefore2030And2030To2033AndHalfYearRuleAndShortYearAndClasses3And6() {
        // Class 3 (5%): opening 0, RIIP addition 100,000 in 2026 (< 2030) -> +50,000 adj -> base 150,000 -> max 7,500
        // Class 6 (10%): opening 0, non-RIIP addition 100,000 in 2026 -> -50,000 half-year -> base 50,000 -> max 5,000
        // Short year 180 days: Class 3 prorated 7,500 * 180 / 365 = 3,698.63; Class 6 prorated 5,000 * 180 / 365 =
        // 2,465.75
        var result2026 = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .taxationYearDays(180)
                .owner(Owner.builder()
                        .type(OwnerType.CORPORATION)
                        .principalBusinessRealProperty(true)
                        .build())
                .properties(List.of(Property.builder()
                        .id("bldg")
                        .type(PropertyType.OTHER_BUILDING)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2026-01-01"))
                        .adjustedCostBase(dollars(200_000))
                        .rental(Rental.builder().grossRents(dollars(2_000)).build())
                        .build()))
                .depreciableClasses(List.of(
                        DepreciableClass.builder()
                                .id("c3")
                                .classNumber(3)
                                .undepreciatedCapitalCost(Money.ZERO)
                                .additions(List.of(ClassAddition.builder()
                                        .cost(dollars(100_000))
                                        .availableForUse(LocalDate.parse("2026-03-01"))
                                        .reacceleratedInvestmentIncentiveProperty(true)
                                        .build()))
                                .build(),
                        DepreciableClass.builder()
                                .id("c6")
                                .classNumber(6)
                                .undepreciatedCapitalCost(Money.ZERO)
                                .additions(List.of(ClassAddition.builder()
                                        .cost(dollars(100_000))
                                        .availableForUse(LocalDate.parse("2026-03-01"))
                                        .reacceleratedInvestmentIncentiveProperty(false)
                                        .build()))
                                .build()))
                .build());

        // Principal-business corp bypasses Reg. 1100(11) cap -> full CCA creates a rental loss
        assertThat(result2026.t776()).isNull();
        assertThat(result2026.classes().get(0).uccAdjustment()).isEqualTo(dollars(50_000));
        assertThat(result2026.classes().get(0).maximumCapitalCostAllowance()).isEqualTo(Money.of("3698.63"));
        assertThat(result2026.classes().get(1).uccAdjustment()).isEqualTo(dollars(-50_000));
        assertThat(result2026.classes().get(1).maximumCapitalCostAllowance()).isEqualTo(Money.of("2465.75"));
        assertThat(result2026.corporateRentalIncome()).isEqualTo(Money.of("-4164.38"));

        // 2030 RIIP: A.1 is nil, excluded from half-year rule C -> uccAdjustment = 0, base = 100,000, Class 1 (4%) =
        // 4,000
        var result2030 = run(RealPropertyRequest.builder()
                .year(Year.of(2030))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("r30")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2030-01-01"))
                        .adjustedCostBase(dollars(100_000))
                        .rental(Rental.builder().grossRents(dollars(20_000)).build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(Money.ZERO)
                        .additions(List.of(ClassAddition.builder()
                                .cost(dollars(100_000))
                                .availableForUse(LocalDate.parse("2030-02-01"))
                                .reacceleratedInvestmentIncentiveProperty(true)
                                .build()))
                        .build()))
                .build());
        assertThat(result2030.classes().getFirst().uccAdjustment()).isEqualTo(Money.ZERO);
        assertThat(result2030.classes().getFirst().maximumCapitalCostAllowance())
                .isEqualTo(dollars(4_000));
    }

    @Test
    void reg1100Sub11CapsCcaAtNetRentalIncomeAndNonePolicyClaimsZero() {
        var req = RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("rental")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .rental(Rental.builder()
                                .grossRents(dollars(15_000))
                                .propertyTaxes(dollars(10_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(250_000))
                        .build()))
                .build();

        // Max CCA is 10,000 (4% of 250,000), but net rental income before CCA is 5,000 -> capped at 5,000
        var capped = run(req);
        assertThat(capped.classes().getFirst().maximumCapitalCostAllowance()).isEqualTo(dollars(10_000));
        assertThat(capped.classes().getFirst().capitalCostAllowanceClaimed()).isEqualTo(dollars(5_000));
        assertThat(capped.t776().netRentalIncome()).isEqualTo(Money.ZERO);

        // Policy NOT_ELECTED claims 0
        var none = run(req.withPolicy(RealPropertyPolicy.DEFAULT.withCapitalCostAllowance(
                RealPropertyPolicy.CapitalCostAllowance.NOT_ELECTED)));
        assertThat(none.classes().getFirst().capitalCostAllowanceClaimed()).isEqualTo(Money.ZERO);
        assertThat(none.t776().netRentalIncome()).isEqualTo(dollars(5_000));

        // Explicit claim exceeding Reg. 1100(11) or class max is refused
        var overLimit = req.withDepreciableClasses(List.of(DepreciableClass.builder()
                .id("c1")
                .classNumber(1)
                .undepreciatedCapitalCost(dollars(250_000))
                .capitalCostAllowanceClaimed(dollars(6_000))
                .build()));
        assertThatThrownBy(() -> run(overLimit))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Reg. 1100(11)");

        var overClassMax = req.withDepreciableClasses(List.of(DepreciableClass.builder()
                .id("c1")
                .classNumber(1)
                .undepreciatedCapitalCost(dollars(250_000))
                .capitalCostAllowanceClaimed(dollars(12_000))
                .build()));
        assertThatThrownBy(() -> run(overClassMax))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("exceeds maximum allowed");
    }

    @Test
    void recaptureTerminalLossAndSection13Sub21Point1ReallocationOnBuildingSale() {
        // 1. Recapture: UCC 150,000, capitalCost 200,000, sold building for 250,000 -> element F = min(250k, 200k) =
        // 200k
        //    UCC after = 150k - 200k = -50k -> recapture 50,000, closing UCC 0, capital gain 50,000
        var recaptureResult = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("bldg")
                        .type(PropertyType.OTHER_BUILDING)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2018-01-01"))
                        .adjustedCostBase(dollars(200_000))
                        .building(Building.builder()
                                .capitalCost(dollars(200_000))
                                .classId("c1")
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(250_000))
                                .buildingProceeds(dollars(250_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(150_000))
                        .build()))
                .build());
        assertThat(recaptureResult.classes().getFirst().recapturedCapitalCostAllowance())
                .isEqualTo(dollars(50_000));
        assertThat(recaptureResult.classes().getFirst().terminalLoss()).isEqualTo(Money.ZERO);
        assertThat(recaptureResult.classes().getFirst().closingUndepreciatedCapitalCost())
                .isEqualTo(Money.ZERO);
        assertThat(recaptureResult.t776().recapturedCapitalCostAllowance()).isEqualTo(dollars(50_000));
        assertThat(recaptureResult.t776().netRentalIncome()).isEqualTo(dollars(50_000));
        assertThat(recaptureResult.realEstateGain()).isEqualTo(dollars(50_000));

        // 2. Terminal loss + s. 13(21.1): Building UCC 180k, cost 200k, building proceeds 140k;
        //    Subjacent land ACB 100k, land proceeds 160k (60k land gain).
        //    s. 13(21.1)(a) reallocates 40k from land to building (raising building proceeds to 180k = cost amount),
        //    eliminating terminal loss (0) and reducing land proceeds to 120k (20k land gain).
        var reallocated = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("land")
                                .type(PropertyType.LAND)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(100_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(160_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("bldg")
                                .type(PropertyType.OTHER_BUILDING)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .building(Building.builder()
                                        .capitalCost(dollars(200_000))
                                        .classId("c1")
                                        .subjacentLandId("land")
                                        .build())
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(140_000))
                                        .buildingProceeds(dollars(140_000))
                                        .build())
                                .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(180_000))
                        .build()))
                .build());
        assertThat(reallocated.classes().getFirst().terminalLoss()).isEqualTo(Money.ZERO);
        var landDisp = reallocated.dispositions().get(0);
        assertThat(landDisp.landReallocated()).isEqualTo(dollars(40_000));
        assertThat(landDisp.proceedsOfDisposition()).isEqualTo(dollars(120_000));
        assertThat(landDisp.capitalGain()).isEqualTo(dollars(20_000));
        var bldgDisp = reallocated.dispositions().get(1);
        assertThat(bldgDisp.buildingProceeds()).isEqualTo(dollars(180_000));
        assertThat(bldgDisp.proceedsOfDisposition()).isEqualTo(dollars(180_000));
        assertThat(bldgDisp.capitalGain()).isEqualTo(Money.ZERO);
        assertThat(reallocated.realEstateProceeds()).isEqualTo(dollars(300_000));
        assertThat(reallocated.realEstateGain()).isEqualTo(dollars(20_000));

        // 3. Pure terminal loss (no land): UCC 180k, building sold for 140k -> terminal loss 40,000, capital loss nil
        // under s. 39(1)(b)(i)
        var terminalLoss = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("bldg")
                        .type(PropertyType.OTHER_BUILDING)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2018-01-01"))
                        .adjustedCostBase(dollars(200_000))
                        .building(Building.builder()
                                .capitalCost(dollars(200_000))
                                .classId("c1")
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(140_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(180_000))
                        .build()))
                .build());
        assertThat(terminalLoss.classes().getFirst().terminalLoss()).isEqualTo(dollars(40_000));
        assertThat(terminalLoss.t776().terminalLoss()).isEqualTo(dollars(40_000));
        assertThat(terminalLoss.t776().netRentalIncome()).isEqualTo(dollars(-40_000));
        assertThat(terminalLoss.dispositions().getFirst().capitalGain()).isEqualTo(Money.ZERO);
        assertThat(terminalLoss.realEstateGain()).isEqualTo(Money.ZERO);
    }

    @Test
    void changeOfUseElectedAndNotElectedAndSection45Sub4BarAndSection13Sub7B() {
        // 1. Home -> Rental with default policy (ELECTED): no deemed disposition, no gain
        var homeToRentalElected = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .changeOfUse(ChangeOfUse.builder()
                                .date(LocalDate.parse("2026-07-01"))
                                .toIncome(true)
                                .fairMarketValue(dollars(600_000))
                                .build())
                        .build()))
                .build());
        assertThat(homeToRentalElected.changeOfUseResults()).hasSize(1);
        assertThat(homeToRentalElected.changeOfUseResults().getFirst().elected())
                .isTrue();
        assertThat(homeToRentalElected.dispositions()).isEmpty();
        assertThat(homeToRentalElected.elections().getFirst().election()).isEqualTo("ITA s. 45(2)");

        // 2. Home -> Rental NOT_ELECTED: deemed disposition at 600k (PRE shelters gain), s. 13(7)(b) building cost =
        // 400k + 1/2*(600k-400k) = 500k
        var homeToRentalNotElected = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .policy(RealPropertyPolicy.DEFAULT.withChangeOfUse(RealPropertyPolicy.ChangeOfUse.NOT_ELECTED))
                .properties(List.of(Property.builder()
                        .id("home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .changeOfUse(ChangeOfUse.builder()
                                .date(LocalDate.parse("2026-07-01"))
                                .toIncome(true)
                                .fairMarketValue(dollars(600_000))
                                .build())
                        .build()))
                .build());
        var cou = homeToRentalNotElected.changeOfUseResults().getFirst();
        assertThat(cou.elected()).isFalse();
        assertThat(cou.deemedProceeds()).isEqualTo(dollars(600_000));
        assertThat(cou.newAdjustedCostBase()).isEqualTo(dollars(600_000));
        assertThat(cou.newBuildingCapitalCost()).isEqualTo(dollars(500_000));
        assertThat(cou.deemedDisposition().capitalGain()).isEqualTo(Money.ZERO);

        // 3. Rental -> Home when CCA was claimed after 1984 (s. 45(4) bars s. 45(3)): policy ELECTED falls back to
        // NOT_ELECTED
        //    Deemed disposition triggers recapture on building class and capital gain on property
        var rentalToHomeBarred = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("rental")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .ordinarilyInhabited(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .building(Building.builder()
                                .capitalCost(dollars(300_000))
                                .classId("c1")
                                .build())
                        .changeOfUse(ChangeOfUse.builder()
                                .date(LocalDate.parse("2026-07-01"))
                                .toIncome(false)
                                .fairMarketValue(dollars(500_000))
                                .buildingFairMarketValue(dollars(350_000))
                                .capitalCostAllowanceAllowedAfter1984(true)
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(260_000))
                        .build()))
                .build());
        assertThat(rentalToHomeBarred.changeOfUseResults().getFirst().elected()).isFalse();
        assertThat(rentalToHomeBarred.classes().getFirst().recapturedCapitalCostAllowance())
                .isEqualTo(dollars(40_000));
        assertThat(rentalToHomeBarred.realEstateGain()).isEqualTo(dollars(100_000));
    }

    @Test
    void rentalCcaAndChangeOfUseValidationRefusals() {
        // Individual with principalBusinessRealProperty
        assertInvalidWithMessage(
                RealPropertyRequest.builder()
                        .year(Year.of(2026))
                        .owner(Owner.builder()
                                .type(OwnerType.INDIVIDUAL)
                                .principalBusinessRealProperty(true)
                                .build())
                        .build(),
                "principalBusinessRealProperty");

        // taxationYearDays out of range
        assertInvalidWithMessage(
                RealPropertyRequest.builder()
                        .year(Year.of(2026))
                        .taxationYearDays(400)
                        .owner(Owner.builder().type(OwnerType.CORPORATION).build())
                        .build(),
                "1 and 365");

        // Unsupported CCA class number & duplicate class id & addition wrong year
        assertInvalidWithMessage(
                RealPropertyRequest.builder()
                        .year(Year.of(2026))
                        .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                        .depreciableClasses(List.of(
                                DepreciableClass.builder()
                                        .id("c10")
                                        .classNumber(10)
                                        .undepreciatedCapitalCost(Money.ZERO)
                                        .additions(List.of(ClassAddition.builder()
                                                .cost(dollars(10_000))
                                                .availableForUse(LocalDate.parse("2025-01-01"))
                                                .build()))
                                        .build(),
                                DepreciableClass.builder()
                                        .id("c10")
                                        .classNumber(1)
                                        .undepreciatedCapitalCost(Money.ZERO)
                                        .build()))
                        .build(),
                "unsupported building CCA class",
                "duplicate class id",
                "taxation year 2026");

        // Unknown classId, unknown/non-LAND subjacentLandId, buildingProceeds > proceeds, s. 45(4) explicit election
        assertInvalidWithMessage(
                RealPropertyRequest.builder()
                        .year(Year.of(2026))
                        .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                        .properties(List.of(Property.builder()
                                .id("b1")
                                .type(PropertyType.HOUSING_UNIT)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .incomeUseShare(Rate.of("1.5"))
                                .building(Building.builder()
                                        .capitalCost(dollars(150_000))
                                        .classId("missing")
                                        .subjacentLandId("missing-land")
                                        .build())
                                .rental(Rental.builder().coOwnerShare(Rate.ZERO).build())
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(100_000))
                                        .buildingProceeds(dollars(120_000))
                                        .build())
                                .changeOfUse(ChangeOfUse.builder()
                                        .date(LocalDate.parse("2025-06-01"))
                                        .toIncome(false)
                                        .fairMarketValue(dollars(250_000))
                                        .election(true)
                                        .capitalCostAllowanceAllowedAfter1984(true)
                                        .build())
                                .build()))
                        .build(),
                "between 0 and 1",
                "unknown depreciable class id",
                "unknown subjacent land property id",
                "greater than 0 and at most 1",
                "must not exceed proceedsOfDisposition",
                "both disposition and changeOfUse",
                "ITA s. 45(4)");
    }

    @Test
    void edgeCasesForRentalsCcaChangeOfUseAndValidation() {
        // 1. Rental -> Home s. 45(3) elected by policy when no CCA allowed after 1984;
        //    also explicit changeOfUse.election(false) on a corp property;
        //    also building with null classId, RIIP in 2034 (falls back to half-year), taxationYearDays = 365,
        //    mixed explicit + elected CCA classes, and 1 of 2 properties in a class disposed (property remains -> no
        // terminal loss)
        var s45Sub3 = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .taxationYearDays(365)
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("r2h")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(300_000))
                                .building(Building.builder()
                                        .capitalCost(dollars(200_000))
                                        .build())
                                .changeOfUse(ChangeOfUse.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .toIncome(false)
                                        .fairMarketValue(dollars(400_000))
                                        .capitalCostAllowanceAllowedAfter1984(false)
                                        .build())
                                .build(),
                        Property.builder()
                                .id("b1")
                                .type(PropertyType.OTHER_BUILDING)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .building(Building.builder()
                                        .capitalCost(dollars(200_000))
                                        .classId("shared")
                                        .build())
                                .rental(Rental.builder()
                                        .grossRents(dollars(20_000))
                                        .build())
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(100_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("b2")
                                .type(PropertyType.OTHER_BUILDING)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .building(Building.builder()
                                        .capitalCost(dollars(200_000))
                                        .classId("shared")
                                        .build())
                                .build()))
                .depreciableClasses(List.of(
                        DepreciableClass.builder()
                                .id("shared")
                                .classNumber(1)
                                .undepreciatedCapitalCost(dollars(300_000))
                                .capitalCostAllowanceClaimed(dollars(1_000))
                                .build(),
                        DepreciableClass.builder()
                                .id("c3")
                                .classNumber(3)
                                .undepreciatedCapitalCost(dollars(100_000))
                                .build()))
                .build());
        assertThat(s45Sub3.changeOfUseResults().getFirst().elected()).isTrue();
        assertThat(s45Sub3.classes().get(0).terminalLoss()).isEqualTo(Money.ZERO);
        assertThat(s45Sub3.classes().get(0).capitalCostAllowanceClaimed()).isEqualTo(dollars(1_000));
        assertThat(s45Sub3.classes().get(1).capitalCostAllowanceClaimed()).isEqualTo(dollars(5_000));

        // 2. RIIP in 2034 (outside < 2034 window -> half-year rule applies) + corp changeOfUse !toIncome (cannot elect
        // s. 45(3))
        var corp2034 = run(RealPropertyRequest.builder()
                .year(Year.of(2034))
                .owner(Owner.builder().type(OwnerType.CORPORATION).build())
                .properties(List.of(
                        Property.builder()
                                .id("corp-bldg")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2030-01-01"))
                                .adjustedCostBase(dollars(300_000))
                                .rental(Rental.builder()
                                        .grossRents(dollars(20_000))
                                        .build())
                                .changeOfUse(ChangeOfUse.builder()
                                        .date(LocalDate.parse("2034-06-01"))
                                        .toIncome(false)
                                        .fairMarketValue(dollars(350_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("other")
                                .type(PropertyType.LAND)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2030-01-01"))
                                .adjustedCostBase(dollars(100_000))
                                .changeOfUse(ChangeOfUse.builder()
                                        .date(LocalDate.parse("2034-06-01"))
                                        .toIncome(true)
                                        .fairMarketValue(dollars(120_000))
                                        .election(true)
                                        .build())
                                .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(Money.ZERO)
                        .additions(List.of(ClassAddition.builder()
                                .cost(dollars(100_000))
                                .availableForUse(LocalDate.parse("2034-02-01"))
                                .reacceleratedInvestmentIncentiveProperty(true)
                                .build()))
                        .build()))
                .build());
        assertThat(corp2034.classes().getFirst().uccAdjustment()).isEqualTo(dollars(-50_000));
        assertThat(corp2034.changeOfUseResults().get(0).elected()).isFalse();
        assertThat(corp2034.changeOfUseResults().get(1).elected()).isTrue();

        // 3. Individual LAND !toIncome cannot elect s. 45(3) under policy ELECTED
        var landCou = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("land")
                        .type(PropertyType.LAND)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(100_000))
                        .changeOfUse(ChangeOfUse.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .toIncome(false)
                                .fairMarketValue(dollars(120_000))
                                .build())
                        .build()))
                .build());
        assertThat(landCou.changeOfUseResults().getFirst().elected()).isFalse();

        // 4. Extra validation branches: taxationYearDays = 0, null class/addition, negative incomeUseShare,
        //    non-LAND subjacentLandId, coOwnerShare > 1, changeOfUse before acquisitionDate, corp/LAND s. 45(3)
        assertInvalidWithMessage(
                RealPropertyRequest.builder()
                        .year(Year.of(2026))
                        .taxationYearDays(0)
                        .owner(Owner.builder().type(OwnerType.CORPORATION).build())
                        .depreciableClasses(Arrays.asList(
                                null,
                                DepreciableClass.builder()
                                        .id("c1")
                                        .classNumber(1)
                                        .undepreciatedCapitalCost(Money.ZERO)
                                        .additions(Arrays.asList(
                                                null,
                                                ClassAddition.builder()
                                                        .cost(dollars(1_000))
                                                        .build()))
                                        .build()))
                        .properties(List.of(Property.builder()
                                .id("not-land")
                                .type(PropertyType.HOUSING_UNIT)
                                .acquisitionDate(LocalDate.parse("2026-06-01"))
                                .adjustedCostBase(dollars(100_000))
                                .incomeUseShare(Rate.of("-0.1"))
                                .building(Building.builder()
                                        .capitalCost(dollars(80_000))
                                        .subjacentLandId("not-land")
                                        .build())
                                .rental(Rental.builder()
                                        .coOwnerShare(Rate.of("1.5"))
                                        .build())
                                .changeOfUse(ChangeOfUse.builder()
                                        .date(LocalDate.parse("2026-03-01"))
                                        .toIncome(false)
                                        .fairMarketValue(dollars(120_000))
                                        .election(true)
                                        .build())
                                .build()))
                        .build(),
                "1 and 365",
                "type LAND",
                "before acquisitionDate",
                "s. 45(3)");

        assertInvalidWithMessage(
                RealPropertyRequest.builder()
                        .year(Year.of(2026))
                        .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                        .properties(List.of(Property.builder()
                                .id("land-45-3")
                                .type(PropertyType.LAND)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(100_000))
                                .changeOfUse(ChangeOfUse.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .toIncome(false)
                                        .fairMarketValue(dollars(120_000))
                                        .election(true)
                                        .build())
                                .build()))
                        .build(),
                "s. 45(3)");
    }

    @Test
    void mixedUseSplitsDispositionAndDepreciableClassAndSkipsPreOnFullIncomeProperty() {
        // 1. Mixed-use duplex (40% rental, 60% personal): s. 45(1)(b) and s. 13(7)(c) split proceeds, ACB, outlays,
        //    and building capital cost/proceeds proportionally.
        var duplex = run(RealPropertyRequest.builder()
                .year(Year.of(2025))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("duplex")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .incomeUseShare(Rate.of("0.4"))
                        .acquisitionDate(LocalDate.parse("1988-11-01"))
                        .adjustedCostBase(dollars(125_000))
                        .building(Building.builder()
                                .capitalCost(dollars(93_750))
                                .classId("c1")
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2025-07-28"))
                                .proceedsOfDisposition(dollars(175_000))
                                .outlaysAndExpenses(dollars(10_500))
                                .buildingProceeds(dollars(140_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(34_728))
                        .build()))
                .build());
        assertThat(duplex.designationBox()).isEqualTo(DesignationBox.ALL_OR_ALL_BUT_ONE_YEAR);
        assertThat(duplex.personalUseGain()).isEqualTo(Money.ZERO);
        assertThat(duplex.realEstateProceeds()).isEqualTo(dollars(70_000));
        assertThat(duplex.realEstateGain()).isEqualTo(dollars(15_800));
        assertThat(duplex.classes().getFirst().proceedsOfDispositions()).isEqualTo(dollars(37_500));
        assertThat(duplex.classes().getFirst().recapturedCapitalCostAllowance()).isEqualTo(dollars(2_772));
        assertThat(duplex.dispositions()
                        .getFirst()
                        .principalResidenceExemption()
                        .gainBeforeExemption())
                .isEqualTo(dollars(23_700));
        assertThat(duplex.dispositions().getFirst().capitalGain()).isEqualTo(dollars(15_800));

        // 2. 100% income-use housing unit with gain: PRE is skipped completely (no T2091(IND) election).
        var fullRental = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("full-rental")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .ordinarilyInhabited(true)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(550_000))
                                .build())
                        .build()))
                .build());
        assertThat(fullRental.dispositions().getFirst().principalResidenceExemption())
                .isNull();
        assertThat(fullRental.realEstateGain()).isEqualTo(dollars(150_000));
        assertThat(fullRental.elections()).isEmpty();

        // 3. Mixed-use property under MOST_GAIN_PER_YEAR_FIRST compares only its personal-use gain/year against
        //    other family-unit candidates: total gain is $200k over 4 years ($50k/yr), but 50% personal-use gain is
        //    $100k ($25k/yr), which is outbid by a candidate with $35k/yr over the overlapping years.
        var familyMixed = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("mixed-home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .incomeUseShare(Rate.of("0.5"))
                        .acquisitionDate(LocalDate.parse("2023-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(600_000))
                                .build())
                        .build()))
                .familyUnit(List.of(ResidenceCandidate.builder()
                        .propertyId("other-home")
                        .acquisitionDate(LocalDate.parse("2023-01-01"))
                        .projectedGain(dollars(140_000))
                        .eligibleYears(List.of(Year.of(2023), Year.of(2024), Year.of(2025), Year.of(2026)))
                        .build()))
                .build());
        assertThat(familyMixed
                        .dispositions()
                        .getFirst()
                        .principalResidenceExemption()
                        .yearsDesignated())
                .isEmpty();
        assertThat(familyMixed.personalUseGain()).isEqualTo(dollars(100_000));
        assertThat(familyMixed.realEstateGain()).isEqualTo(dollars(100_000));
    }

    @Test
    void depreciableBuildingLossDeniedUnderSection39Sub1BAndSection13Sub21Point1UsesPreOutlayFmv() {
        // 1. Bundled property: building sold at a loss (250k vs 300k), land sold at a gain (150k vs 100k),
        //    outlays $20k allocated 250/400 = $12,500 to building and $7,500 to land -> building gain floored at 0,
        //    land gain = 50k - 7.5k = $42,500.
        var bundled = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("bundled")
                        .type(PropertyType.OTHER_BUILDING)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2018-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .building(
                                Building.builder().capitalCost(dollars(300_000)).build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(400_000))
                                .buildingProceeds(dollars(250_000))
                                .outlaysAndExpenses(dollars(20_000))
                                .build())
                        .build()))
                .build());
        assertThat(bundled.realEstateGain()).isEqualTo(dollars(42_500));

        // 2. Building disposed for zero proceeds with outlays: capital gain floored at 0 (no division by zero).
        var zeroProceeds = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("demolished")
                        .type(PropertyType.OTHER_BUILDING)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2018-01-01"))
                        .adjustedCostBase(dollars(200_000))
                        .building(
                                Building.builder().capitalCost(dollars(200_000)).build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(Money.ZERO)
                                .outlaysAndExpenses(dollars(5_000))
                                .build())
                        .build()))
                .build());
        assertThat(zeroProceeds.realEstateGain()).isEqualTo(Money.ZERO);

        // 3. s. 13(21.1)(a) with outlays: pre-outlay FMV ($140k building, $160k land) reallocates $40k from land to
        //    building regardless of $5k outlays on each; land capital gain = $120k - $100k - $5k = $15k, building
        //    capital gain = max(0, $180k - $200k - $5k) = $0.
        var withOutlays = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("land")
                                .type(PropertyType.LAND)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(100_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(160_000))
                                        .outlaysAndExpenses(dollars(5_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("bldg")
                                .type(PropertyType.OTHER_BUILDING)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .building(Building.builder()
                                        .capitalCost(dollars(200_000))
                                        .classId("c1")
                                        .subjacentLandId("land")
                                        .build())
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(140_000))
                                        .buildingProceeds(dollars(140_000))
                                        .outlaysAndExpenses(dollars(5_000))
                                        .build())
                                .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(180_000))
                        .build()))
                .build());
        // ITA s. 13(21) element F: min($180k - $5k outlays, $200k cost) = $175k -> terminal loss = $5k.
        assertThat(withOutlays.classes().getFirst().terminalLoss()).isEqualTo(dollars(5_000));
        assertThat(withOutlays.dispositions().get(0).landReallocated()).isEqualTo(dollars(40_000));
        assertThat(withOutlays.dispositions().get(0).capitalGain()).isEqualTo(dollars(15_000));
        assertThat(withOutlays.dispositions().get(1).proceedsOfDisposition()).isEqualTo(dollars(180_000));
        assertThat(withOutlays.dispositions().get(1).capitalGain()).isEqualTo(Money.ZERO);
    }

    @Test
    void principalResidencePlusOneAppliesWhenDesignatedOnlyForNonResidentYear() {
        // 1. Resident in acquisition year (2022), non-resident 2023-2025; 2022 already designated to another property.
        //    Electing calculator designates one non-resident year (2023), unlocking +1 -> 1/4 of $200,000 = $50,000.
        var electedNonRes = run(RealPropertyRequest.builder()
                .year(Year.of(2025))
                .owner(Owner.builder()
                        .type(OwnerType.INDIVIDUAL)
                        .nonResidentYears(Set.of(Year.of(2023), Year.of(2024), Year.of(2025)))
                        .build())
                .familyUnitYearsDesignated(Set.of(2022))
                .properties(List.of(Property.builder()
                        .id("home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2022-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2025-06-01"))
                                .proceedsOfDisposition(dollars(600_000))
                                .build())
                        .build()))
                .build());
        var pre = electedNonRes.dispositions().getFirst().principalResidenceExemption();
        assertThat(pre.yearsDesignated()).containsExactly(2023);
        assertThat(pre.numerator()).isEqualTo(1);
        assertThat(pre.exemption()).isEqualTo(dollars(50_000));
        assertThat(electedNonRes.personalUseGain()).isEqualTo(dollars(150_000));

        // 2. Non-resident in acquisition year (2022) and all other years: designating a non-resident year gives 0 + 0.
        var nonResAcq = run(RealPropertyRequest.builder()
                .year(Year.of(2025))
                .owner(Owner.builder()
                        .type(OwnerType.INDIVIDUAL)
                        .nonResidentYears(Set.of(Year.of(2022), Year.of(2023), Year.of(2024), Year.of(2025)))
                        .build())
                .properties(List.of(Property.builder()
                        .id("home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2022-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2025-06-01"))
                                .proceedsOfDisposition(dollars(600_000))
                                .build())
                        .yearsDesignated(List.of(2023))
                        .build()))
                .build());
        assertThat(nonResAcq
                        .dispositions()
                        .getFirst()
                        .principalResidenceExemption()
                        .numerator())
                .isEqualTo(0);
        assertThat(nonResAcq
                        .dispositions()
                        .getFirst()
                        .principalResidenceExemption()
                        .exemption())
                .isEqualTo(Money.ZERO);
        assertThat(nonResAcq.personalUseGain()).isEqualTo(dollars(200_000));
    }

    @Test
    void depreciableDispositionSubtractsOutlaysFromUccElementFWhileSection13Sub21Dot1UsesPreOutlayFmv() {
        // 1. Building sold below capital cost with outlays: UCC element F = min(proceeds - outlays, capitalCost)
        //    Proceeds $180k, outlays $10k, capital cost $200k, opening UCC $150k -> F = $170k, recapture = $20k.
        var belowCost = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("bldg")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .ordinarilyInhabited(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(200_000))
                        .building(Building.builder()
                                .capitalCost(dollars(200_000))
                                .classId("c1")
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(180_000))
                                .outlaysAndExpenses(dollars(10_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(150_000))
                        .build()))
                .build());
        var cls1 = belowCost.classes().getFirst();
        assertThat(cls1.proceedsOfDispositions()).isEqualTo(dollars(170_000));
        assertThat(cls1.recapturedCapitalCostAllowance()).isEqualTo(dollars(20_000));
        assertThat(belowCost.realEstateGain()).isEqualTo(Money.ZERO);

        // 2. Building + subjacent land with s. 13(21.1)(a) reallocation AND outlays:
        //    Building: cost $200k, opening UCC $180k, pre-outlay FMV $150k, outlays $10k.
        //    Land: ACB $100k, FMV $150k (gain $50k).
        //    s. 13(21.1)(a) uses pre-outlay FMV ($150k vs least($200k, $180k) = $180k): shortfall $30k <= land gain
        // $50k,
        //    so deemed building proceeds = $180k, land reallocated = $30k.
        //    UCC element F = min($180k - $10k, $200k) = $170k -> terminal loss = $180k - $170k = $10k.
        var withLandAndOutlays = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("land")
                                .type(PropertyType.LAND)
                                .personalUse(false)
                                .ordinarilyInhabited(false)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(100_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(150_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("bldg")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(false)
                                .ordinarilyInhabited(false)
                                .acquisitionDate(LocalDate.parse("2020-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .building(Building.builder()
                                        .capitalCost(dollars(200_000))
                                        .classId("c1")
                                        .subjacentLandId("land")
                                        .build())
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(150_000))
                                        .outlaysAndExpenses(dollars(10_000))
                                        .build())
                                .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(180_000))
                        .build()))
                .build());
        var cls2 = withLandAndOutlays.classes().getFirst();
        assertThat(cls2.proceedsOfDispositions()).isEqualTo(dollars(170_000));
        assertThat(cls2.terminalLoss()).isEqualTo(dollars(10_000));
        var landDisp = withLandAndOutlays.dispositions().stream()
                .filter(d -> d.propertyId().equals("land"))
                .findFirst()
                .orElseThrow();
        assertThat(landDisp.landReallocated()).isEqualTo(dollars(30_000));
        assertThat(landDisp.capitalGain()).isEqualTo(dollars(20_000));

        // 3. Zero-proceeds depreciable building with outlays (buildingOutlays fallback) + unclassed personal-use
        //    property with explicit buildingProceeds + non-resident acquisition year with no resident years open.
        var zeroProceeds = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("abandoned")
                        .type(PropertyType.OTHER_BUILDING)
                        .personalUse(false)
                        .ordinarilyInhabited(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(100_000))
                        .building(Building.builder()
                                .capitalCost(dollars(100_000))
                                .classId("c1")
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(Money.ZERO)
                                .outlaysAndExpenses(dollars(2_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(80_000))
                        .build()))
                .build());
        assertThat(zeroProceeds.classes().getFirst().terminalLoss()).isEqualTo(dollars(80_000));
        assertThat(zeroProceeds.realEstateGain()).isEqualTo(Money.ZERO);

        var unclassedPersonal = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder()
                        .type(OwnerType.INDIVIDUAL)
                        .nonResidentYears(
                                Set.of(Year.of(2022), Year.of(2023), Year.of(2024), Year.of(2025), Year.of(2026)))
                        .build())
                .properties(List.of(Property.builder()
                        .id("cottage")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2022-01-01"))
                        .adjustedCostBase(dollars(200_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(300_000))
                                .buildingProceeds(dollars(200_000))
                                .build())
                        .build()))
                .build());
        assertThat(unclassedPersonal.dispositions().getFirst().buildingProceeds())
                .isEqualTo(dollars(200_000));
        assertThat(unclassedPersonal.personalUseGain()).isEqualTo(dollars(100_000));

        var unclassedMixed = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("duplex")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .incomeUseShare(Rate.of("0.4"))
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(200_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(300_000))
                                .buildingProceeds(dollars(200_000))
                                .build())
                        .build()))
                .build());
        assertThat(unclassedMixed.dispositions().getFirst().buildingProceeds()).isEqualTo(dollars(80_000));

        // 4. Personal-use land (not HOUSING_UNIT -> skips PRE) and elected s. 45(3) rental->home on a classed building.
        var personalLand = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("vacant")
                        .type(PropertyType.LAND)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(50_000))
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(70_000))
                                .build())
                        .build()))
                .build());
        assertThat(personalLand.dispositions().getFirst().principalResidenceExemption())
                .isNull();
        assertThat(personalLand.personalUseGain()).isEqualTo(dollars(20_000));

        var electedRentalToHome = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("rental")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .ordinarilyInhabited(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .building(Building.builder()
                                .capitalCost(dollars(200_000))
                                .classId("c1")
                                .build())
                        .changeOfUse(ChangeOfUse.builder()
                                .date(LocalDate.parse("2026-07-01"))
                                .toIncome(false)
                                .fairMarketValue(dollars(400_000))
                                .election(true)
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(200_000))
                        .build()))
                .build());
        assertThat(electedRentalToHome.changeOfUseResults().getFirst().elected())
                .isTrue();
        // ITA s. 45(3) defers the capital disposition, but s. 13(7)(a) still deems the building disposed of at FMV
        // ($400k -> element F capped at $200k capital cost, clearing UCC to $0 with no recapture or terminal loss).
        assertThat(electedRentalToHome.dispositions()).isEmpty();
        assertThat(electedRentalToHome.classes().getFirst().proceedsOfDispositions())
                .isEqualTo(dollars(200_000));
        assertThat(electedRentalToHome.classes().getFirst().closingUndepreciatedCapitalCost())
                .isEqualTo(Money.ZERO);
    }

    @Test
    void combinedBuildingAndLandReallocatesUnderSection13Sub21Point1A() {
        // 1. Full reallocation: combined property ACB $300k (building $200k, land $100k), opening UCC $180k,
        //    sold for $300k (buildingProceeds $140k, embedded land $160k -> $60k land gain).
        //    s. 13(21.1)(a) reallocates $40k from embedded land to building: terminal loss $0, building proceeds $180k,
        //    embedded land proceeds $120k, land capital gain $20k, total proceeds conserved at $300k.
        var fullRealloc = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("combined")
                        .type(PropertyType.OTHER_BUILDING)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2018-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .building(Building.builder()
                                .capitalCost(dollars(200_000))
                                .classId("c1")
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(300_000))
                                .buildingProceeds(dollars(140_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(180_000))
                        .build()))
                .build());
        assertThat(fullRealloc.classes().getFirst().terminalLoss()).isEqualTo(Money.ZERO);
        assertThat(fullRealloc.classes().getFirst().proceedsOfDispositions()).isEqualTo(dollars(180_000));
        var disp1 = fullRealloc.dispositions().getFirst();
        assertThat(disp1.buildingProceeds()).isEqualTo(dollars(180_000));
        assertThat(disp1.landReallocated()).isEqualTo(dollars(40_000));
        assertThat(disp1.proceedsOfDisposition()).isEqualTo(dollars(300_000));
        assertThat(disp1.capitalGain()).isEqualTo(dollars(20_000));
        assertThat(fullRealloc.realEstateProceeds()).isEqualTo(dollars(300_000));
        assertThat(fullRealloc.realEstateGain()).isEqualTo(dollars(20_000));

        // 2. Partial reallocation with outlays: combined property ACB $300k (building $200k, land $100k), UCC $180k,
        //    sold for $260k (building $140k, land $120k -> $20k land gain < $40k shortfall), outlays $13k ($7k
        // building,
        //    $6k land). Pre-outlay s. 13(21.1)(a) reallocates $20k -> building deemed proceeds $160k, element F =
        //    $160k - $7k = $153k -> terminal loss $27k; land proceeds $100k -> land capital loss -$6k; total proceeds
        //    conserved at $260k.
        var partialWithOutlays = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("combined-partial")
                        .type(PropertyType.OTHER_BUILDING)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2018-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .building(Building.builder()
                                .capitalCost(dollars(200_000))
                                .classId("c1")
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(260_000))
                                .buildingProceeds(dollars(140_000))
                                .outlaysAndExpenses(dollars(13_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(180_000))
                        .build()))
                .build());
        assertThat(partialWithOutlays.classes().getFirst().proceedsOfDispositions())
                .isEqualTo(dollars(153_000));
        assertThat(partialWithOutlays.classes().getFirst().terminalLoss()).isEqualTo(dollars(27_000));
        var disp2 = partialWithOutlays.dispositions().getFirst();
        assertThat(disp2.buildingProceeds()).isEqualTo(dollars(160_000));
        assertThat(disp2.landReallocated()).isEqualTo(dollars(20_000));
        assertThat(disp2.proceedsOfDisposition()).isEqualTo(dollars(260_000));
        assertThat(disp2.capitalGain()).isEqualTo(dollars(-6_000));
        assertThat(partialWithOutlays.realEstateProceeds()).isEqualTo(dollars(260_000));
        assertThat(partialWithOutlays.realEstateGain()).isEqualTo(dollars(-6_000));

        // 3. Mixed-use combined property (50% rental, 50% personal): total ACB $500k (building $300k), total proceeds
        //    $500k (buildingProceeds $200k), income UCC $125k -> income building cost $150k, income building proceeds
        //    $100k, income land ACB $100k, income land proceeds $150k ($50k gain). Reallocates $25k from embedded
        //    income land to building -> terminal loss $0, income land gain $25k, total proceeds conserved at $500k.
        var mixedCombined = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("mixed-combined")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .incomeUseShare(Rate.of("0.5"))
                        .acquisitionDate(LocalDate.parse("2018-01-01"))
                        .adjustedCostBase(dollars(500_000))
                        .building(Building.builder()
                                .capitalCost(dollars(300_000))
                                .classId("c1")
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(500_000))
                                .buildingProceeds(dollars(200_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(125_000))
                        .build()))
                .build());
        assertThat(mixedCombined.classes().getFirst().terminalLoss()).isEqualTo(Money.ZERO);
        var disp3 = mixedCombined.dispositions().getFirst();
        assertThat(disp3.buildingProceeds()).isEqualTo(dollars(125_000));
        assertThat(disp3.landReallocated()).isEqualTo(dollars(25_000));
        assertThat(disp3.proceedsOfDisposition()).isEqualTo(dollars(500_000));
        assertThat(mixedCombined.realEstateProceeds()).isEqualTo(dollars(250_000));
        assertThat(mixedCombined.realEstateGain()).isEqualTo(dollars(25_000));
        assertThat(mixedCombined.personalUseGain()).isEqualTo(Money.ZERO);

        // 4. Separate subjacentLandId retained (not disposed of): s. 13(21.1)(b) halves the terminal loss.
        //    Building UCC $180k, cost $200k, sold for $140k -> deemed proceeds $140k + 1/2 * ($180k - $140k) = $160k,
        //    terminal loss $20k.
        var retainedSeparateLand = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("land")
                                .type(PropertyType.LAND)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(100_000))
                                .build(),
                        Property.builder()
                                .id("bldg")
                                .type(PropertyType.OTHER_BUILDING)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .building(Building.builder()
                                        .capitalCost(dollars(200_000))
                                        .classId("c1")
                                        .subjacentLandId("land")
                                        .build())
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(140_000))
                                        .build())
                                .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(180_000))
                        .build()))
                .build());
        assertThat(retainedSeparateLand.classes().getFirst().proceedsOfDispositions())
                .isEqualTo(dollars(160_000));
        assertThat(retainedSeparateLand.classes().getFirst().terminalLoss()).isEqualTo(dollars(20_000));
    }

    @Test
    void section45Sub3ElectionDoesNotSuppressSection13Sub7ADeemedBuildingDisposition() {
        // 1. Recapture under s. 13(7)(a) with s. 45(3) elected (pre-1985 CCA allowed, so s. 45(4) does not bar):
        //    Building cost $200k, opening UCC $150k, property FMV $450k, building FMV $240k.
        //    s. 45(3) suspends s. 45(1)(a) (no capital gain / no Schedule 3 disposition), while s. 13(7)(a) deems
        //    building disposed of at $240k -> element F = min($240k, $200k) = $200k -> recapture $50k, closing UCC $0.
        var recapture = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("rental-recapture")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .ordinarilyInhabited(false)
                        .acquisitionDate(LocalDate.parse("1983-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .building(Building.builder()
                                .capitalCost(dollars(200_000))
                                .classId("c1")
                                .build())
                        .changeOfUse(ChangeOfUse.builder()
                                .date(LocalDate.parse("2026-07-01"))
                                .toIncome(false)
                                .fairMarketValue(dollars(450_000))
                                .buildingFairMarketValue(dollars(240_000))
                                .capitalCostAllowanceAllowedAfter1984(false)
                                .election(true)
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(150_000))
                        .build()))
                .build());
        assertThat(recapture.changeOfUseResults().getFirst().elected()).isTrue();
        assertThat(recapture.dispositions()).isEmpty();
        assertThat(recapture.realEstateGain()).isEqualTo(Money.ZERO);
        assertThat(recapture.classes().getFirst().proceedsOfDispositions()).isEqualTo(dollars(200_000));
        assertThat(recapture.classes().getFirst().recapturedCapitalCostAllowance())
                .isEqualTo(dollars(50_000));
        assertThat(recapture.classes().getFirst().terminalLoss()).isEqualTo(Money.ZERO);
        assertThat(recapture.classes().getFirst().closingUndepreciatedCapitalCost())
                .isEqualTo(Money.ZERO);
        assertThat(recapture.t776()).isNotNull();
        assertThat(recapture.t776().recapturedCapitalCostAllowance()).isEqualTo(dollars(50_000));
        assertThat(recapture.t776().netRentalIncome()).isEqualTo(dollars(50_000));

        // 2. Terminal loss under s. 13(7)(a) + s. 13(21.1)(b) with s. 45(3) elected (no CCA ever claimed):
        //    Building cost $200k, opening UCC $200k, property FMV $400k, building FMV $140k.
        //    s. 45(3) prevents any land disposition, so s. 13(21.1)(b) applies:
        //    deemed building proceeds = $140k + 1/2 * (max($200k, $140k) - $140k) = $170k -> terminal loss $30k.
        var terminalLoss = run(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("rental-loss")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .ordinarilyInhabited(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .building(Building.builder()
                                .capitalCost(dollars(200_000))
                                .classId("c1")
                                .build())
                        .changeOfUse(ChangeOfUse.builder()
                                .date(LocalDate.parse("2026-07-01"))
                                .toIncome(false)
                                .fairMarketValue(dollars(400_000))
                                .buildingFairMarketValue(dollars(140_000))
                                .capitalCostAllowanceAllowedAfter1984(false)
                                .election(true)
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(200_000))
                        .build()))
                .build());
        assertThat(terminalLoss.changeOfUseResults().getFirst().elected()).isTrue();
        assertThat(terminalLoss.dispositions()).isEmpty();
        assertThat(terminalLoss.realEstateGain()).isEqualTo(Money.ZERO);
        assertThat(terminalLoss.classes().getFirst().proceedsOfDispositions()).isEqualTo(dollars(170_000));
        assertThat(terminalLoss.classes().getFirst().recapturedCapitalCostAllowance())
                .isEqualTo(Money.ZERO);
        assertThat(terminalLoss.classes().getFirst().terminalLoss()).isEqualTo(dollars(30_000));
        assertThat(terminalLoss.classes().getFirst().closingUndepreciatedCapitalCost())
                .isEqualTo(Money.ZERO);
        assertThat(terminalLoss.t776()).isNotNull();
        assertThat(terminalLoss.t776().terminalLoss()).isEqualTo(dollars(30_000));
        assertThat(terminalLoss.t776().netRentalIncome()).isEqualTo(dollars(-30_000));
    }

    private RealPropertyCalculator.RealProperty run(RealPropertyRequest request) {
        return RealPropertyTestUtils.calculate(request);
    }

    private void assertInvalid(RealPropertyRequest request) {
        assertThatThrownBy(() -> NORMALIZER.normalize(request)).isInstanceOf(InvalidRequestException.class);
    }

    private void assertInvalidWithMessage(RealPropertyRequest request, String... substrings) {
        assertThatThrownBy(() -> NORMALIZER.normalize(request))
                .isInstanceOf(InvalidRequestException.class)
                .satisfies(ex -> {
                    for (String sub : substrings) {
                        assertThat(ex.getMessage()).contains(sub);
                    }
                });
    }
}
