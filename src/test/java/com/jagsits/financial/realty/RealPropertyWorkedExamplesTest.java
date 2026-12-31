package com.jagsits.financial.realty;

import static com.jagsits.financial.realty.RealPropertyTestUtils.CALCULATOR;
import static com.jagsits.financial.realty.RealPropertyTestUtils.NORMALIZER;
import static com.jagsits.financial.realty.RealPropertyTestUtils.dollars;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.realty.RealPropertyCalculator.Building;
import com.jagsits.financial.realty.RealPropertyCalculator.ChangeOfUse;
import com.jagsits.financial.realty.RealPropertyCalculator.ClassAddition;
import com.jagsits.financial.realty.RealPropertyCalculator.DepreciableClass;
import com.jagsits.financial.realty.RealPropertyCalculator.DesignationBox;
import com.jagsits.financial.realty.RealPropertyCalculator.Disposition;
import com.jagsits.financial.realty.RealPropertyCalculator.Owner;
import com.jagsits.financial.realty.RealPropertyCalculator.OwnerType;
import com.jagsits.financial.realty.RealPropertyCalculator.Property;
import com.jagsits.financial.realty.RealPropertyCalculator.PropertyType;
import com.jagsits.financial.realty.RealPropertyCalculator.RealPropertyRequest;
import com.jagsits.financial.realty.RealPropertyCalculator.Rental;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Worked numerical examples for the real property calculator (non-verbatim figures beyond published CRA quotes). */
class RealPropertyWorkedExamplesTest implements WithAssertions {

    /**
     * Worked numerical extension of T4037 (2025), Chapter 6, "Example" (three properties disposed of in 2025: Property
     * 1 acquired 2000 designated 2000-2005, Property 2 acquired 2006 designated 2006-2010, Property 3 acquired 2011
     * designated 2011-2025 -> box 3 on line 17900), asserting all three properties' exemptions and taxable gains.
     */
    @Test
    void t4037ThreePropertiesDisposedIn2025WorkedExemptionsAndGains() {
        var request = NORMALIZER.normalize(RealPropertyRequest.builder()
                .year(Year.of(2025))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("property-1")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(true)
                                .acquisitionDate(LocalDate.parse("2000-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2025-06-01"))
                                        .proceedsOfDisposition(dollars(460_000))
                                        .build())
                                .yearsDesignated(IntStream.rangeClosed(2000, 2005)
                                        .boxed()
                                        .toList())
                                .build(),
                        Property.builder()
                                .id("property-2")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(true)
                                .acquisitionDate(LocalDate.parse("2006-01-01"))
                                .adjustedCostBase(dollars(300_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2025-06-01"))
                                        .proceedsOfDisposition(dollars(500_000))
                                        .build())
                                .yearsDesignated(IntStream.rangeClosed(2006, 2010)
                                        .boxed()
                                        .toList())
                                .build(),
                        Property.builder()
                                .id("property-3")
                                .type(PropertyType.HOUSING_UNIT)
                                .personalUse(true)
                                .acquisitionDate(LocalDate.parse("2011-01-01"))
                                .adjustedCostBase(dollars(400_000))
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2025-06-01"))
                                        .proceedsOfDisposition(dollars(800_000))
                                        .build())
                                .yearsDesignated(IntStream.rangeClosed(2011, 2025)
                                        .boxed()
                                        .toList())
                                .build()))
                .build());

        var result = CALCULATOR.calculate(request);

        assertThat(result.designationBox()).isEqualTo(DesignationBox.MULTIPLE_PROPERTIES);
        assertThat(result.dispositions()).hasSize(3);
        // Property 1: 26 years owned, 6 designated + 1 = 7 -> 7/26 of $260,000 = $70,000 exempt, $190,000 gain
        assertThat(result.dispositions().get(0).principalResidenceExemption().exemption())
                .isEqualTo(dollars(70_000));
        assertThat(result.dispositions().get(0).capitalGain()).isEqualTo(dollars(190_000));
        // Property 2: 20 years owned, 5 designated + 1 = 6 -> 6/20 of $200,000 = $60,000 exempt, $140,000 gain
        assertThat(result.dispositions().get(1).principalResidenceExemption().exemption())
                .isEqualTo(dollars(60_000));
        assertThat(result.dispositions().get(1).capitalGain()).isEqualTo(dollars(140_000));
        // Property 3: 15 years owned, all 15 designated -> fully exempt
        assertThat(result.dispositions().get(2).principalResidenceExemption().exemption())
                .isEqualTo(dollars(400_000));
        assertThat(result.dispositions().get(2).capitalGain()).isEqualTo(dollars(0));
    }

    /**
     * Rental income and Class 1 CCA (4%): net rental income before CCA is $6,000, maximum Class 1 CCA on $200,000 UCC
     * is $8,000, so Reg. 1100(11) caps the claim at $6,000 (leaving $194,000 closing UCC and nil net rental income).
     */
    @Test
    void rentalIncomeAndClass1CcaRespectsRentalIncomeCap() {
        var request = NORMALIZER.normalize(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("rental-1")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .building(Building.builder()
                                .classId("c1")
                                .capitalCost(dollars(220_000))
                                .build())
                        .rental(Rental.builder()
                                .grossRents(dollars(24_000))
                                .propertyTaxes(dollars(4_000))
                                .interestAndBankCharges(dollars(10_000))
                                .repairsAndMaintenance(dollars(4_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(200_000))
                        .capitalCostAllowanceClaimed(dollars(6_000))
                        .build()))
                .build());

        var result = CALCULATOR.calculate(request);

        assertThat(result.t776()).isNotNull();
        assertThat(result.t776().grossRentalIncome()).isEqualTo(dollars(24_000));
        assertThat(result.t776().netBeforeAdjustments()).isEqualTo(dollars(6_000));
        assertThat(result.t776().capitalCostAllowance()).isEqualTo(dollars(6_000));
        assertThat(result.t776().netRentalIncome()).isEqualTo(Money.ZERO);
        assertThat(result.classes().getFirst().maximumCapitalCostAllowance()).isEqualTo(dollars(8_000));
        assertThat(result.classes().getFirst().closingUndepreciatedCapitalCost())
                .isEqualTo(dollars(194_000));
    }

    /**
     * Change of use: non-elected personal-to-rental applies ITA s. 13(7)(b) deemed capital cost (lesser of FMV and
     * cost + 1/2 gain); elected s. 45(3) rental-to-personal still triggers s. 13(7)(a) deemed building disposition and
     * recapture under s. 13(1) when FMV exceeds UCC.
     */
    @Test
    void changeOfUseNonElectedToRentalAndElectedToPersonal() {
        var toRental = CALCULATOR.calculate(NORMALIZER.normalize(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("home")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(true)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(400_000))
                        .changeOfUse(ChangeOfUse.builder()
                                .toIncome(true)
                                .date(LocalDate.parse("2026-07-01"))
                                .fairMarketValue(dollars(600_000))
                                .buildingFairMarketValue(dollars(450_000))
                                .election(false)
                                .build())
                        .yearsDesignated(List.of(2020, 2021, 2022, 2023, 2024, 2025))
                        .build()))
                .build()));

        assertThat(toRental.changeOfUseResults()).hasSize(1);
        assertThat(toRental.changeOfUseResults().getFirst().newAdjustedCostBase())
                .isEqualTo(dollars(600_000));
        // s. 13(7)(b): min(building FMV $450k, cost $400k + 1/2 * $50k) = $425k
        assertThat(toRental.changeOfUseResults().getFirst().newBuildingCapitalCost())
                .isEqualTo(dollars(425_000));
        assertThat(toRental.dispositions().getFirst().capitalGain()).isEqualTo(Money.ZERO);

        var toPersonal = CALCULATOR.calculate(NORMALIZER.normalize(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("rental")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        // Acquired before 1985 with pre-1985 CCA only, so ITA s. 45(4) does not bar s. 45(3).
                        .acquisitionDate(LocalDate.parse("1983-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .building(Building.builder()
                                .classId("c1")
                                .capitalCost(dollars(200_000))
                                .build())
                        .changeOfUse(ChangeOfUse.builder()
                                .toIncome(false)
                                .date(LocalDate.parse("2026-07-01"))
                                .fairMarketValue(dollars(400_000))
                                .buildingFairMarketValue(dollars(220_000))
                                .election(true)
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(160_000))
                        .build()))
                .build()));

        // s. 45(3) defers capital gain on land/building, but s. 13(7)(a) still triggers $40,000 recapture (200k -
        // 160k).
        assertThat(toPersonal.dispositions()).isEmpty();
        assertThat(toPersonal.classes().getFirst().recapturedCapitalCostAllowance())
                .isEqualTo(dollars(40_000));
    }

    /**
     * ITA s. 13(21.1)(a): building sold at a loss (proceeds $120k vs cost $200k, UCC $180k) together with subjacent
     * land sold at a gain (proceeds $200k vs ACB $100k): $60,000 of land gain is reallocated to building proceeds
     * ($120k -> $180k), eliminating the terminal loss and reducing land gain from $100k to $40k.
     */
    @Test
    void section13Sub211aReallocatesBuildingLossToSubjacentLand() {
        var result = CALCULATOR.calculate(NORMALIZER.normalize(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(Property.builder()
                        .id("rental")
                        .type(PropertyType.HOUSING_UNIT)
                        .personalUse(false)
                        .acquisitionDate(LocalDate.parse("2020-01-01"))
                        .adjustedCostBase(dollars(300_000))
                        .building(Building.builder()
                                .classId("c1")
                                .capitalCost(dollars(200_000))
                                .build())
                        .disposition(Disposition.builder()
                                .date(LocalDate.parse("2026-06-01"))
                                .proceedsOfDisposition(dollars(320_000))
                                .buildingProceeds(dollars(120_000))
                                .build())
                        .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(180_000))
                        .build()))
                .build()));

        assertThat(result.classes().getFirst().proceedsOfDispositions()).isEqualTo(dollars(180_000));
        assertThat(result.classes().getFirst().terminalLoss()).isEqualTo(Money.ZERO);
        assertThat(result.dispositions().getFirst().capitalGain()).isEqualTo(dollars(40_000));
    }

    /**
     * ITA s. 248(1) "cost amount" (a) & s. 13(21.1)(b): two equal-cost buildings ($200k each) in one pooled Class 1
     * with $240k UCC; selling one building at $90k while retaining the subjacent land gives costAmount = 200/400 *
     * $240k = $120k (not $240k), so s. 13(21.1)(b) deemed proceeds = $90k + ($120k - $90k)/2 = $105,000.
     */
    @Test
    void pooledClassPartialDispositionUsesTotalUndisposedClassCapitalCost() {
        var result = CALCULATOR.calculate(NORMALIZER.normalize(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("bldg-sold")
                                .type(PropertyType.OTHER_BUILDING)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .building(Building.builder()
                                        .classId("c1")
                                        .capitalCost(dollars(200_000))
                                        .subjacentLandId("land-retained")
                                        .build())
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(90_000))
                                        .buildingProceeds(dollars(90_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("bldg-kept")
                                .type(PropertyType.OTHER_BUILDING)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .building(Building.builder()
                                        .classId("c1")
                                        .capitalCost(dollars(200_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("land-retained")
                                .type(PropertyType.LAND)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(100_000))
                                .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(240_000))
                        .build()))
                .build()));

        assertThat(result.classes().getFirst().proceedsOfDispositions()).isEqualTo(dollars(105_000));
        assertThat(result.classes().getFirst().terminalLoss()).isEqualTo(Money.ZERO);
        assertThat(result.classes().getFirst().closingUndepreciatedCapitalCost())
                .isEqualTo(dollars(135_000));
    }

    /**
     * ITA s. 248(1) "cost amount" (a) with a current-year building listed in both {@code properties} and
     * {@code depreciableClasses[].additions}: bldg-old ($200k, 2018, sold for $90k, retained subjacent land) +
     * bldg-new ($200k, 2026 addition), opening UCC $140k -> undepreciated $340k, total class capital cost $400k (not
     * double-counted as $600k), costAmount = 200/400 * $340k = $170k, s. 13(21.1)(b) deemed proceeds = $90k +
     * ($170k - $90k)/2 = $130,000.
     */
    @Test
    void pooledClassPartialDispositionDoesNotDoubleCountCurrentYearAddition() {
        var result = CALCULATOR.calculate(NORMALIZER.normalize(RealPropertyRequest.builder()
                .year(Year.of(2026))
                .owner(Owner.builder().type(OwnerType.INDIVIDUAL).build())
                .properties(List.of(
                        Property.builder()
                                .id("bldg-old")
                                .type(PropertyType.OTHER_BUILDING)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(200_000))
                                .building(Building.builder()
                                        .classId("c1")
                                        .capitalCost(dollars(200_000))
                                        .subjacentLandId("land-retained")
                                        .build())
                                .disposition(Disposition.builder()
                                        .date(LocalDate.parse("2026-06-01"))
                                        .proceedsOfDisposition(dollars(90_000))
                                        .buildingProceeds(dollars(90_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("bldg-new")
                                .type(PropertyType.OTHER_BUILDING)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2026-02-01"))
                                .adjustedCostBase(dollars(200_000))
                                .building(Building.builder()
                                        .classId("c1")
                                        .capitalCost(dollars(200_000))
                                        .build())
                                .build(),
                        Property.builder()
                                .id("land-retained")
                                .type(PropertyType.LAND)
                                .personalUse(false)
                                .acquisitionDate(LocalDate.parse("2018-01-01"))
                                .adjustedCostBase(dollars(100_000))
                                .build()))
                .depreciableClasses(List.of(DepreciableClass.builder()
                        .id("c1")
                        .classNumber(1)
                        .undepreciatedCapitalCost(dollars(140_000))
                        .additions(List.of(ClassAddition.builder()
                                .cost(dollars(200_000))
                                .availableForUse(LocalDate.parse("2026-02-01"))
                                .build()))
                        .build()))
                .build()));

        assertThat(result.classes().getFirst().proceedsOfDispositions()).isEqualTo(dollars(130_000));
        assertThat(result.classes().getFirst().closingUndepreciatedCapitalCost())
                .isEqualTo(dollars(210_000));
    }
}
