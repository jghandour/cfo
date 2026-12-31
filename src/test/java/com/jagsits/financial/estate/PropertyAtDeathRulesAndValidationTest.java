package com.jagsits.financial.estate;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.ChildOrGrandchild;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.ChildOrGrandchildTransfer;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.DepreciableClass;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.IncomeFrom;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.Property;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.Spouse;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.SpouseTransfer;
import java.time.LocalDate;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Direct unit and validation tests for {@link PropertyAtDeathCalculator}, {@link PropertyAtDeathNormalizer},
 * {@link PropertyAtDeathRules}, and {@link PassesAsTheLawAllows}.
 */
class PropertyAtDeathRulesAndValidationTest implements WithAssertions {

    private static final LocalDate DEATH_2025 = LocalDate.parse("2025-06-15");
    private static final LocalDate DEATH_2026 = LocalDate.parse("2026-06-15");
    private static final LocalDate DEATH_2030 = LocalDate.parse("2030-06-15");

    private static Spouse residentSpouse(LocalDate birthDate) {
        return Spouse.builder()
                .residentInCanadaImmediatelyBeforeDeath(true)
                .birthDate(birthDate)
                .build();
    }

    private static PropertyAtDeathRequest.PropertyAtDeathRequestBuilder baseRequest() {
        return PropertyAtDeathRequest.builder().dateOfDeath(DEATH_2025).residentInCanadaImmediatelyBeforeDeath(true);
    }

    private static List<String> violationFields(PropertyAtDeathRequest request) {
        try {
            PropertyAtDeathTestUtils.NORMALIZER.normalize(request);
            return List.of();
        } catch (InvalidRequestException e) {
            return e.getErrors().stream().map(err -> err.field()).toList();
        }
    }

    @Nested
    class CapitalAndResidence {

        @Test
        void capitalPropertyDeemedSoldAndRolledOver() {
            var request = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("1960-01-01")))
                    .properties(List.of(
                            Property.builder()
                                    .id("stock-gain")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("100000"))
                                    .adjustedCostBase(Money.of("40000"))
                                    .deceasedShare(Rate.of("0.5"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("stock-loss")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("20000"))
                                    .adjustedCostBase(Money.of("30000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("spouse-rollover")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("80000"))
                                    .adjustedCostBase(Money.of("50000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .build(),
                            Property.builder()
                                    .id("trust-rollover")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("70000"))
                                    .adjustedCostBase(Money.of("40000"))
                                    .passesTo(PassesTo.SPOUSE_TRUST)
                                    .build(),
                            Property.builder()
                                    .id("elected-out")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("90000"))
                                    .adjustedCostBase(Money.of("60000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .subsection70_5Elected(true)
                                    .build(),
                            Property.builder()
                                    .id("not-vested")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("50000"))
                                    .adjustedCostBase(Money.of("30000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .vestedIndefeasibly(false)
                                    .build()))
                    .build();

            var result = PropertyAtDeathTestUtils.calculate(request);
            assertThat(result.properties().get(0).capitalGain()).isEqualByComparingTo(Money.of("30000.00"));
            assertThat(result.properties().get(0).toEstate()).isEqualByComparingTo(Money.of("50000.00"));
            assertThat(result.properties().get(1).capitalGain()).isEqualByComparingTo(Money.of("-10000.00"));
            assertThat(result.properties().get(2).rolledOver()).isTrue();
            assertThat(result.properties().get(2).capitalGain()).isEqualByComparingTo(Money.ZERO);
            assertThat(result.properties().get(2).recipientCost()).isEqualByComparingTo(Money.of("50000.00"));
            assertThat(result.properties().get(3).rolledOver()).isTrue();
            assertThat(result.properties().get(3).toSpouse()).isEqualByComparingTo(Money.of("70000.00"));
            assertThat(result.properties().get(4).rolledOver()).isFalse();
            assertThat(result.properties().get(4).capitalGain()).isEqualByComparingTo(Money.of("30000.00"));
            assertThat(result.properties().get(5).rolledOver()).isFalse();
            assertThat(result.properties().get(5).capitalGain()).isEqualByComparingTo(Money.of("20000.00"));
            assertThat(result.finalReturn().totalCapitalGains()).isEqualByComparingTo(Money.of("70000.00"));
            assertThat(result.finalReturn().taxableCapitalGains()).isEqualByComparingTo(Money.of("35000.00"));
        }

        @Test
        void nonResidentDeceasedOrSpouseBlocksRollover() {
            var nonResDeceased = baseRequest()
                    .residentInCanadaImmediatelyBeforeDeath(false)
                    .spouse(residentSpouse(LocalDate.parse("1960-01-01")))
                    .properties(List.of(Property.builder()
                            .id("p1")
                            .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                            .fairMarketValue(Money.of("50000"))
                            .adjustedCostBase(Money.of("20000"))
                            .passesTo(PassesTo.SPOUSE)
                            .build()))
                    .build();
            assertThat(PropertyAtDeathTestUtils.calculate(nonResDeceased)
                            .properties()
                            .getFirst()
                            .rolledOver())
                    .isFalse();

            var nonResSpouse = baseRequest()
                    .spouse(Spouse.builder()
                            .residentInCanadaImmediatelyBeforeDeath(false)
                            .birthDate(LocalDate.parse("1960-01-01"))
                            .build())
                    .properties(List.of(Property.builder()
                            .id("p2")
                            .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                            .fairMarketValue(Money.of("50000"))
                            .adjustedCostBase(Money.of("20000"))
                            .passesTo(PassesTo.SPOUSE)
                            .build()))
                    .build();
            assertThat(PropertyAtDeathTestUtils.calculate(nonResSpouse)
                            .properties()
                            .getFirst()
                            .rolledOver())
                    .isFalse();
        }

        @Test
        void principalResidenceExemptionFloorLossAndNonResidentAcquisition() {
            var request = baseRequest()
                    .properties(List.of(
                            // Full exemption with 1+ rule (resident in acquisition year)
                            Property.builder()
                                    .id("home")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of("500000"))
                                    .adjustedCostBase(Money.of("200000"))
                                    .yearsOwned(4)
                                    .designatedYears(List.of(Year.of(2022), Year.of(2023), Year.of(2024)))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            // Not resident in acquisition year: no +1
                            Property.builder()
                                    .id("cottage")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of("300000"))
                                    .adjustedCostBase(Money.of("100000"))
                                    .yearsOwned(4)
                                    .designatedYears(List.of(Year.of(2025)))
                                    .residentInCanadaInAcquisitionYear(false)
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            // No designated years -> no exemption
                            Property.builder()
                                    .id("undesignated")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of("150000"))
                                    .adjustedCostBase(Money.of("100000"))
                                    .yearsOwned(2)
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            // Personal-use loss is nil (s. 40(2)(g)(iii)) and s. 46(1) $1,000 floor applies
                            Property.builder()
                                    .id("tiny-loss")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of("500"))
                                    .adjustedCostBase(Money.of("1500"))
                                    .yearsOwned(2)
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            // s. 46(1) $1,000 floor raises ACB to $1,000
                            Property.builder()
                                    .id("tiny-gain")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of("1200"))
                                    .adjustedCostBase(Money.of("400"))
                                    .yearsOwned(2)
                                    .passesTo(PassesTo.ESTATE)
                                    .build()))
                    .build();

            var result = PropertyAtDeathTestUtils.calculate(request);
            assertThat(result.properties().get(0).principalResidenceExemption())
                    .isEqualByComparingTo(Money.of("300000.00"));
            assertThat(result.properties().get(0).capitalGain()).isEqualByComparingTo(Money.ZERO);
            // 200,000 * 1 / 4 = 50,000 exemption -> 150,000 gain
            assertThat(result.properties().get(1).principalResidenceExemption())
                    .isEqualByComparingTo(Money.of("50000.00"));
            assertThat(result.properties().get(1).capitalGain()).isEqualByComparingTo(Money.of("150000.00"));
            assertThat(result.properties().get(2).principalResidenceExemption()).isEqualByComparingTo(Money.ZERO);
            assertThat(result.properties().get(2).capitalGain()).isEqualByComparingTo(Money.of("50000.00"));
            assertThat(result.properties().get(3).capitalGain()).isEqualByComparingTo(Money.ZERO);
            assertThat(result.properties().get(4).capitalGain()).isEqualByComparingTo(Money.of("200.00"));
        }

        @Test
        void partialIncomeUseResidenceSplitsIntoThreeParts() {
            var request = baseRequest()
                    .childrenOrGrandchildren(List.of(ChildOrGrandchild.builder()
                            .id("c1")
                            .birthDate(LocalDate.parse("2000-01-01"))
                            .previousYearIncome(Money.of("50000"))
                            .build()))
                    .depreciableClasses(List.of(DepreciableClass.builder()
                            .id("cls-1")
                            .classNumber("1")
                            .incomeFrom(IncomeFrom.RENTAL)
                            .undepreciatedCapitalCost(Money.of("80000"))
                            .build()))
                    .properties(List.of(Property.builder()
                            .id("duplex")
                            .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                            .fairMarketValue(Money.of("600000"))
                            .adjustedCostBase(Money.of("400000"))
                            .yearsOwned(3)
                            .designatedYears(List.of(Year.of(2023), Year.of(2024), Year.of(2025)))
                            .incomeUseShare(Rate.of("0.4"))
                            .classId("cls-1")
                            .capitalCost(Money.of("250000"))
                            .buildingFairMarketValue(Money.of("300000"))
                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                            .childOrGrandchildId("c1")
                            .build()))
                    .build();

            var result = PropertyAtDeathTestUtils.calculate(request);
            assertThat(result.properties()).hasSize(3);
            assertThat(result.properties().get(0).type()).isEqualTo(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE);
            assertThat(result.properties().get(1).type())
                    .isEqualTo(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY);
            assertThat(result.properties().get(2).type()).isEqualTo(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY);
            assertThat(result.properties().get(1).capitalGain()).isEqualByComparingTo(Money.of("20000.00"));
            assertThat(result.properties().get(0).toChildOrGrandchild()).isEqualByComparingTo(Money.of("360000.00"));
        }
    }

    @Nested
    class DepreciableProperty {

        @Test
        void recaptureTerminalLossSubjacentLandAndNotAtArmsLength() {
            var request = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("1960-01-01")))
                    .depreciableClasses(List.of(
                            DepreciableClass.builder()
                                    .id("rental-1")
                                    .classNumber("1")
                                    .incomeFrom(IncomeFrom.RENTAL)
                                    .undepreciatedCapitalCost(Money.of("150000"))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("biz-1")
                                    .classNumber("1")
                                    .incomeFrom(IncomeFrom.BUSINESS)
                                    .businessName("Shop")
                                    .undepreciatedCapitalCost(Money.of("120000"))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("prof-1")
                                    .classNumber("8")
                                    .incomeFrom(IncomeFrom.PROFESSION)
                                    .businessName("Practice")
                                    .undepreciatedCapitalCost(Money.of("20000"))
                                    .additions(Money.of("5000"))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("comm-1")
                                    .classNumber("8")
                                    .incomeFrom(IncomeFrom.COMMISSION)
                                    .businessName("Sales")
                                    .undepreciatedCapitalCost(Money.of("10000"))
                                    .build()))
                    .properties(List.of(
                            // Building with subjacent land (s. 13(21.1)(a)) and capitalGainsWithinThreeYears
                            Property.builder()
                                    .id("land")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("200000"))
                                    .adjustedCostBase(Money.of("100000"))
                                    .capitalGainsWithinThreeYears(Money.of("20000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("bldg-land")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("rental-1")
                                    .building(true)
                                    .subjacentLandId("land")
                                    .fairMarketValue(Money.of("100000"))
                                    .capitalCost(Money.of("180000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            // Building without land, subjacentLandOwnedNotAtArmsLength (s. 13(21.1)(b))
                            Property.builder()
                                    .id("bldg-nal")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("biz-1")
                                    .building(true)
                                    .subjacentLandOwnedNotAtArmsLength(true)
                                    .fairMarketValue(Money.of("80000"))
                                    .capitalCost(Money.of("100000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            // Profession equipment rolled over to spouse (s. 70(6)(d)(i))
                            Property.builder()
                                    .id("prof-eq")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("prof-1")
                                    .fairMarketValue(Money.of("40000"))
                                    .capitalCost(Money.of("30000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .build(),
                            // Commission equipment with zero capital cost (costAmount == 0 branch)
                            Property.builder()
                                    .id("comm-eq")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("comm-1")
                                    .fairMarketValue(Money.of("5000"))
                                    .capitalCost(Money.ZERO)
                                    .passesTo(PassesTo.ESTATE)
                                    .build()))
                    .build();

            var result = PropertyAtDeathTestUtils.calculate(request);
            // bldg-land: FMV 100k, least = min(180k, 150k) = 150k; land gain shifts 50k -> proceeds 150k, land
            // proceeds 150k
            assertThat(result.properties().get(1).deemedProceeds()).isEqualByComparingTo(Money.of("150000.00"));
            assertThat(result.properties().get(1).recipientCapitalCost()).isEqualByComparingTo(Money.of("180000.00"));
            assertThat(result.properties().get(1).depreciationDeemedAllowed())
                    .isEqualByComparingTo(Money.of("30000.00"));
            assertThat(result.properties().get(0).deemedProceeds()).isEqualByComparingTo(Money.of("150000.00"));
            // bldg-nal: FMV 80k, costAmount 120k, capitalCost 100k -> s. 13(21.1)(b): 80k + (120k - 80k)/2 = 100k
            assertThat(result.properties().get(2).deemedProceeds()).isEqualByComparingTo(Money.of("100000.00"));
            assertThat(result.properties().get(2).recipientCapitalCost()).isEqualByComparingTo(Money.of("80000.00"));
            // prof-eq: rolled over at min(30k, 25k) = 25k
            assertThat(result.properties().get(3).rolledOver()).isTrue();
            assertThat(result.properties().get(3).deemedProceeds()).isEqualByComparingTo(Money.of("25000.00"));
            assertThat(result.finalReturn().professionalIncome()).isEqualByComparingTo(Money.ZERO);
            assertThat(result.finalReturn().commissionIncome()).isEqualByComparingTo(Money.of("-10000.00"));
            assertThat(result.finalReturn().businessIncome()).isEqualByComparingTo(Money.of("-20000.00"));
            assertThat(result.finalReturn().rentalIncome()).isEqualByComparingTo(Money.ZERO);
        }
    }

    @Nested
    class RegisteredPlans {

        @Test
        void rrspRrifTfsaFhsaToSpouseEstateTrustAndChildren() {
            var request = PropertyAtDeathRequest.builder()
                    .dateOfDeath(DEATH_2026)
                    .residentInCanadaImmediatelyBeforeDeath(true)
                    .spouse(residentSpouse(LocalDate.parse("1960-01-01")))
                    .childrenOrGrandchildren(List.of(
                            ChildOrGrandchild.builder()
                                    .id("minor")
                                    .birthDate(LocalDate.parse("2015-05-01"))
                                    .previousYearIncome(Money.ZERO)
                                    .build(),
                            ChildOrGrandchild.builder()
                                    .id("infirm")
                                    .birthDate(LocalDate.parse("1990-05-01"))
                                    .infirm(true)
                                    .previousYearIncome(Money.of("10000"))
                                    .build(),
                            ChildOrGrandchild.builder()
                                    .id("adult")
                                    .birthDate(LocalDate.parse("1995-05-01"))
                                    .previousYearIncome(Money.of("90000"))
                                    .build()))
                    .properties(List.of(
                            Property.builder()
                                    .id("rrsp-spouse-rrsp")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("50000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .spouseTransfersTo(SpouseTransfer.RRSP)
                                    .build(),
                            Property.builder()
                                    .id("rrsp-spouse-notransfer")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("10000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .build(),
                            Property.builder()
                                    .id("rrsp-trust")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("20000"))
                                    .passesTo(PassesTo.SPOUSE_TRUST)
                                    .build(),
                            Property.builder()
                                    .id("rrif-successor")
                                    .type(PropertyAtDeathCalculator.Type.RRIF)
                                    .fairMarketValue(Money.of("40000"))
                                    .passesTo(PassesTo.SUCCESSOR)
                                    .build(),
                            Property.builder()
                                    .id("rrif-spouse-rrif")
                                    .type(PropertyAtDeathCalculator.Type.RRIF)
                                    .fairMarketValue(Money.of("30000"))
                                    .minimumAmount(Money.of("5000"))
                                    .receivedInTheYear(Money.of("2000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .spouseTransfersTo(SpouseTransfer.RRIF)
                                    .build(),
                            Property.builder()
                                    .id("rrif-estate")
                                    .type(PropertyAtDeathCalculator.Type.RRIF)
                                    .fairMarketValue(Money.of("15000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("rrsp-minor")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("25000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("minor")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build(),
                            Property.builder()
                                    .id("rrif-minor")
                                    .type(PropertyAtDeathCalculator.Type.RRIF)
                                    .fairMarketValue(Money.of("12000"))
                                    .minimumAmount(Money.of("2000"))
                                    .receivedInTheYear(Money.ZERO)
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("minor")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build(),
                            Property.builder()
                                    .id("rrsp-infirm-rrsp")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("18000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("infirm")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.RRSP)
                                    .build(),
                            Property.builder()
                                    .id("rrif-infirm-annuity")
                                    .type(PropertyAtDeathCalculator.Type.RRIF)
                                    .fairMarketValue(Money.of("16000"))
                                    .minimumAmount(Money.of("1000"))
                                    .receivedInTheYear(Money.of("1000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("infirm")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.ANNUITY)
                                    .build(),
                            Property.builder()
                                    .id("rrsp-infirm-notransfer")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("4000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("infirm")
                                    .build(),
                            Property.builder()
                                    .id("rrsp-adult")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("9000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("adult")
                                    .build(),
                            Property.builder()
                                    .id("rrif-adult")
                                    .type(PropertyAtDeathCalculator.Type.RRIF)
                                    .fairMarketValue(Money.of("8000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("adult")
                                    .build(),
                            Property.builder()
                                    .id("tfsa-successor")
                                    .type(PropertyAtDeathCalculator.Type.TFSA)
                                    .fairMarketValue(Money.of("50000"))
                                    .passesTo(PassesTo.SUCCESSOR)
                                    .build(),
                            Property.builder()
                                    .id("tfsa-estate")
                                    .type(PropertyAtDeathCalculator.Type.TFSA)
                                    .fairMarketValue(Money.of("10000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("fhsa-successor")
                                    .type(PropertyAtDeathCalculator.Type.FHSA)
                                    .fairMarketValue(Money.of("16000"))
                                    .passesTo(PassesTo.SUCCESSOR)
                                    .build(),
                            Property.builder()
                                    .id("fhsa-spouse-transfer")
                                    .type(PropertyAtDeathCalculator.Type.FHSA)
                                    .fairMarketValue(Money.of("14000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .spouseTransfersTo(SpouseTransfer.FHSA)
                                    .build(),
                            Property.builder()
                                    .id("fhsa-spouse-taxed")
                                    .type(PropertyAtDeathCalculator.Type.FHSA)
                                    .fairMarketValue(Money.of("12000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .build(),
                            Property.builder()
                                    .id("fhsa-child-taxed")
                                    .type(PropertyAtDeathCalculator.Type.FHSA)
                                    .fairMarketValue(Money.of("7000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("adult")
                                    .build(),
                            Property.builder()
                                    .id("fhsa-zero")
                                    .type(PropertyAtDeathCalculator.Type.FHSA)
                                    .fairMarketValue(Money.ZERO)
                                    .passesTo(PassesTo.SPOUSE)
                                    .build(),
                            Property.builder()
                                    .id("fhsa-child-zero")
                                    .type(PropertyAtDeathCalculator.Type.FHSA)
                                    .fairMarketValue(Money.ZERO)
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("minor")
                                    .build()))
                    .build();

            var result = PropertyAtDeathTestUtils.calculate(request);
            assertThat(result.spouse().rrspIncome()).isEqualByComparingTo(Money.of("60000.00"));
            assertThat(result.spouse().pensionIncome()).isEqualByComparingTo(Money.of("30000.00"));
            assertThat(result.spouse().rrspDeduction()).isEqualByComparingTo(Money.of("50000.00"));
            assertThat(result.spouse().otherDeductions()).isEqualByComparingTo(Money.of("27000.00"));
            assertThat(result.spouse().fhsaOtherIncome()).isEqualByComparingTo(Money.of("12000.00"));

            var minor = result.childrenOrGrandchildren().get("minor");
            assertThat(minor.rrspIncome()).isEqualByComparingTo(Money.of("25000.00"));
            assertThat(minor.otherIncome()).isEqualByComparingTo(Money.of("12000.00"));
            // Term-to-18 cap: 37,000 - (12,000 - 10,000) = 35,000
            assertThat(minor.otherDeductions()).isEqualByComparingTo(Money.of("35000.00"));
            assertThat(minor.fhsaOtherIncome()).isNull();

            var infirm = result.childrenOrGrandchildren().get("infirm");
            assertThat(infirm.rrspIncome()).isEqualByComparingTo(Money.of("22000.00"));
            assertThat(infirm.otherIncome()).isEqualByComparingTo(Money.of("16000.00"));
            assertThat(infirm.rrspDeduction()).isEqualByComparingTo(Money.of("18000.00"));
            assertThat(infirm.otherDeductions()).isEqualByComparingTo(Money.of("16000.00"));

            var adult = result.childrenOrGrandchildren().get("adult");
            assertThat(adult.rrspIncome()).isEqualByComparingTo(Money.ZERO);
            assertThat(adult.otherIncome()).isEqualByComparingTo(Money.ZERO);
            assertThat(adult.fhsaOtherIncome()).isEqualByComparingTo(Money.of("7000.00"));

            // Deceased final return: rrsp-trust (20k) + rrsp-adult (9k) = 29k; rrif-estate (15k) + rrif-adult (8k) =
            // 23k
            assertThat(result.finalReturn().rrspIncome()).isEqualByComparingTo(Money.of("29000.00"));
            assertThat(result.finalReturn().otherIncome()).isEqualByComparingTo(Money.of("23000.00"));
        }

        @Test
        void rulesThresholdsForStoredAndProjectedYears() {
            assertThat(PropertyAtDeathTestUtils.RULES.supports(Year.of(2024))).isFalse();
            assertThat(PropertyAtDeathTestUtils.RULES.supports(Year.of(2025))).isTrue();
            assertThat(PropertyAtDeathTestUtils.RULES.supports(Year.of(2026))).isTrue();
            assertThat(PropertyAtDeathTestUtils.RULES.supports(Year.of(2030))).isTrue();

            var idx2025 = baseRequest().build().inflationIndex();
            Money nonInfirm2025 =
                    PropertyAtDeathTestUtils.RULES.financialDependencyThreshold(Year.of(2025), idx2025, false);
            Money infirm2025 =
                    PropertyAtDeathTestUtils.RULES.financialDependencyThreshold(Year.of(2025), idx2025, true);
            assertThat(infirm2025).isGreaterThan(nonInfirm2025);
            assertThat(PropertyAtDeathTestUtils.RULES
                            .financialDependencyTablesUsed(Year.of(2025))
                            .read())
                    .isNotEmpty();

            var projected = PropertyAtDeathRequest.builder()
                    .dateOfDeath(DEATH_2030)
                    .prices(InflationIndexRequest.builder()
                            .base(Year.of(2026))
                            .rate(Rate.of("0.02"))
                            .rates(Map.of(Year.of(2027), Rate.of("0.03")))
                            .build())
                    .childrenOrGrandchildren(List.of(ChildOrGrandchild.builder()
                            .id("c")
                            .birthDate(LocalDate.parse("2015-01-01"))
                            .infirm(true)
                            .previousYearIncome(Money.of("20000"))
                            .build()))
                    .properties(List.of(Property.builder()
                            .id("r")
                            .type(PropertyAtDeathCalculator.Type.RRSP)
                            .fairMarketValue(Money.of("10000"))
                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                            .childOrGrandchildId("c")
                            .build()))
                    .build();
            var result = PropertyAtDeathTestUtils.calculate(projected);
            assertThat(result.childrenOrGrandchildren().get("c").rrspIncome())
                    .isEqualByComparingTo(Money.of("10000.00"));
            assertThat(PropertyAtDeathTestUtils.RULES
                            .financialDependencyTablesUsed(Year.of(2030))
                            .read())
                    .isNotEmpty();
        }
    }

    @Nested
    class ValidationAndNormalizer {

        @Test
        void normalizerHandlesMissingDateAndNullChild() {
            assertThat(violationFields(PropertyAtDeathRequest.builder().build()))
                    .contains("dateOfDeath");
            assertThat(violationFields(baseRequest()
                            .childrenOrGrandchildren(Arrays.asList((ChildOrGrandchild) null))
                            .build()))
                    .contains("childrenOrGrandchildren[0]");
            assertThat(violationFields(baseRequest().properties(null).build())).contains("properties");
            assertThat(violationFields(baseRequest()
                            .properties(Arrays.asList((Property) null))
                            .build()))
                    .contains("properties[0]");
        }

        @Test
        void spouseAndChildrenValidationErrors() {
            // Spouse birthDate after death
            assertThat(violationFields(baseRequest()
                            .spouse(residentSpouse(LocalDate.parse("2026-01-01")))
                            .build()))
                    .contains("spouse.birthDate");
            // Spouse age mismatch
            assertThat(violationFields(baseRequest()
                            .spouse(Spouse.builder()
                                    .birthDate(LocalDate.parse("1960-01-01"))
                                    .age(50)
                                    .build())
                            .build()))
                    .contains("spouse.age");
            // Duplicate child id, child birthDate after death, child age mismatch
            assertThat(violationFields(baseRequest()
                            .childrenOrGrandchildren(List.of(
                                    ChildOrGrandchild.builder()
                                            .id("c1")
                                            .birthDate(LocalDate.parse("2026-01-01"))
                                            .build(),
                                    ChildOrGrandchild.builder()
                                            .id("c1")
                                            .birthDate(LocalDate.parse("2010-01-01"))
                                            .age(10)
                                            .build()))
                            .build()))
                    .contains(
                            "childrenOrGrandchildren[0].birthDate",
                            "childrenOrGrandchildren[1].id",
                            "childrenOrGrandchildren[1].age");
        }

        @Test
        void passesToAndTransferValidationErrors() {
            // No spouse
            assertThat(violationFields(baseRequest()
                            .properties(List.of(Property.builder()
                                    .id("p")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("1000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .build()))
                            .build()))
                    .contains("properties[0].passesTo");
            // Successor on capital property
            assertThat(violationFields(baseRequest()
                            .spouse(residentSpouse(LocalDate.parse("1960-01-01")))
                            .properties(List.of(Property.builder()
                                    .id("p")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("1000"))
                                    .passesTo(PassesTo.SUCCESSOR)
                                    .build()))
                            .build()))
                    .contains("properties[0].passesTo");
            // childOrGrandchildId missing / unknown / stray
            assertThat(violationFields(baseRequest()
                            .properties(List.of(
                                    Property.builder()
                                            .id("p0")
                                            .type(PropertyAtDeathCalculator.Type.RRSP)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                            .build(),
                                    Property.builder()
                                            .id("p1")
                                            .type(PropertyAtDeathCalculator.Type.RRSP)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                            .childOrGrandchildId("missing")
                                            .build(),
                                    Property.builder()
                                            .id("p2")
                                            .type(PropertyAtDeathCalculator.Type.RRSP)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.ESTATE)
                                            .childOrGrandchildId("c1")
                                            .build()))
                            .build()))
                    .contains(
                            "properties[0].childOrGrandchildId",
                            "properties[1].childOrGrandchildId",
                            "properties[2].childOrGrandchildId");
            // spouseTransfersTo errors: wrong type, FHSA on RRSP, RRSP over 71
            assertThat(violationFields(baseRequest()
                            .spouse(residentSpouse(LocalDate.parse("1950-01-01")))
                            .properties(List.of(
                                    Property.builder()
                                            .id("p0")
                                            .type(PropertyAtDeathCalculator.Type.TFSA)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .spouseTransfersTo(SpouseTransfer.RRSP)
                                            .build(),
                                    Property.builder()
                                            .id("p1")
                                            .type(PropertyAtDeathCalculator.Type.RRSP)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .spouseTransfersTo(SpouseTransfer.FHSA)
                                            .build(),
                                    Property.builder()
                                            .id("p2")
                                            .type(PropertyAtDeathCalculator.Type.RRSP)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.SPOUSE)
                                            .spouseTransfersTo(SpouseTransfer.RRSP)
                                            .build()))
                            .build()))
                    .contains(
                            "properties[0].spouseTransfersTo",
                            "properties[1].spouseTransfersTo",
                            "properties[2].spouseTransfersTo");
        }

        @Test
        void duplicatePropertyIdsAreRejected() {
            var duplicate = baseRequest()
                    .properties(List.of(
                            Property.builder()
                                    .id("dup")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("50000"))
                                    .adjustedCostBase(Money.of("20000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("dup")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of("80000"))
                                    .adjustedCostBase(Money.of("30000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build()))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(duplicate))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactly(new ValidationError(
                                            "properties[1].id", "must be another property's: each property once")));
        }

        @Test
        void spouseFhsaTransferRequiresSpouseAge18To71() {
            var fhsa = Property.builder()
                    .id("fhsa")
                    .type(PropertyAtDeathCalculator.Type.FHSA)
                    .fairMarketValue(Money.of("10000"))
                    .passesTo(PassesTo.SPOUSE)
                    .spouseTransfersTo(SpouseTransfer.FHSA)
                    .build();
            var expectedError = new ValidationError(
                    "properties[0].spouseTransfersTo",
                    "must not be FHSA: a spouse under 18 or over 71 at the end of the year cannot transfer to an"
                            + " FHSA (s. 146.6(1), (16)(a)(i))");

            // Spouse age 17 at year-end (2025 - 2008 = 17): rejected
            var age17 = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("2008-06-01")))
                    .properties(List.of(fhsa))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(age17))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors()).containsExactly(expectedError));

            // Spouse age 18 at year-end (2025 - 2007 = 18): accepted
            var age18 = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("2007-06-01")))
                    .properties(List.of(fhsa))
                    .build();
            assertThat(violationFields(age18)).isEmpty();

            // Spouse age 71 at year-end (2025 - 1954 = 71): accepted
            var age71 = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("1954-06-01")))
                    .properties(List.of(fhsa))
                    .build();
            assertThat(violationFields(age71)).isEmpty();

            // Spouse age 72 at year-end (2025 - 1953 = 72): rejected
            var age72 = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("1953-06-01")))
                    .properties(List.of(fhsa))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(age72))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors()).containsExactly(expectedError));

            // Spouse with no age/birthDate: accepted; missing dateOfDeath: only dateOfDeath reported
            assertThat(violationFields(baseRequest()
                            .spouse(Spouse.builder().build())
                            .properties(List.of(fhsa))
                            .build()))
                    .isEmpty();
            assertThat(violationFields(PropertyAtDeathRequest.builder()
                            .spouse(residentSpouse(LocalDate.parse("1953-06-01")))
                            .properties(List.of(fhsa))
                            .build()))
                    .containsExactly("dateOfDeath");
        }

        @Test
        void fhsaSuccessorRequiresSpouseAge18To71() {
            var fhsa = Property.builder()
                    .id("fhsa")
                    .type(PropertyAtDeathCalculator.Type.FHSA)
                    .fairMarketValue(Money.of("10000"))
                    .passesTo(PassesTo.SUCCESSOR)
                    .build();
            var expectedError = new ValidationError(
                    "properties[0].passesTo",
                    "must not be SUCCESSOR: a spouse under 18 at death or over 71 at the end of the year cannot become"
                            + " an FHSA successor holder (s. 146.6(1), (13)(b), (16)(a)(i))");
            var nonResidentError = new ValidationError(
                    "properties[0].passesTo",
                    "must not be SUCCESSOR: a non-resident spouse is not a qualifying individual and cannot become an"
                            + " FHSA successor holder (s. 146.6(1), (13)(b))");

            // Spouse age 17 at year-end (2025 - 2008 = 17): rejected
            var age17 = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("2008-06-01")))
                    .properties(List.of(fhsa))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(age17))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors()).containsExactly(expectedError));

            // Spouse turning 18 after dateOfDeath (2025-06-15) in the same year (born 2007-09-01 -> 17 at death):
            // rejected under s. 146.6(13)(b)
            var turns18AfterDeath = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("2007-09-01")))
                    .properties(List.of(fhsa))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(turns18AfterDeath))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors()).containsExactly(expectedError));

            // Spouse turning 18 on dateOfDeath (2025-06-15): accepted
            var turns18OnDeath = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("2007-06-15")))
                    .properties(List.of(fhsa))
                    .build();
            assertThat(violationFields(turns18OnDeath)).isEmpty();

            // Spouse with age-only (no birthDate): age 17 rejected, age 18 accepted
            var ageOnly17 = baseRequest()
                    .spouse(Spouse.builder().age(17).build())
                    .properties(List.of(fhsa))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(ageOnly17))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors()).containsExactly(expectedError));
            assertThat(violationFields(baseRequest()
                            .spouse(Spouse.builder().age(18).build())
                            .properties(List.of(fhsa))
                            .build()))
                    .isEmpty();

            // Non-resident surviving spouse (age 40): rejected under s. 146.6(1) "qualifying individual" (a), (13)(b)
            var nonResident = baseRequest()
                    .spouse(Spouse.builder()
                            .residentInCanadaImmediatelyBeforeDeath(false)
                            .birthDate(LocalDate.parse("1985-06-01"))
                            .build())
                    .properties(List.of(fhsa))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(nonResident))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors()).containsExactly(nonResidentError));

            // Spouse age 18 before death (born 2007-06-01): accepted
            var age18 = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("2007-06-01")))
                    .properties(List.of(fhsa))
                    .build();
            assertThat(violationFields(age18)).isEmpty();

            // Spouse age 71 at year-end (2025 - 1954 = 71): accepted
            var age71 = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("1954-06-01")))
                    .properties(List.of(fhsa))
                    .build();
            assertThat(violationFields(age71)).isEmpty();

            // Spouse age 72 at year-end (2025 - 1953 = 72): rejected
            var age72 = baseRequest()
                    .spouse(residentSpouse(LocalDate.parse("1953-06-01")))
                    .properties(List.of(fhsa))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(age72))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors()).containsExactly(expectedError));

            // Spouse with no age/birthDate: accepted; missing dateOfDeath: only dateOfDeath reported
            assertThat(violationFields(baseRequest()
                            .spouse(Spouse.builder().build())
                            .properties(List.of(fhsa))
                            .build()))
                    .isEmpty();
            assertThat(violationFields(PropertyAtDeathRequest.builder()
                            .spouse(residentSpouse(LocalDate.parse("1953-06-01")))
                            .properties(List.of(fhsa))
                            .build()))
                    .containsExactly("dateOfDeath");

            // RRIF and TFSA successors are not restricted by the FHSA 18-71 age bounds
            assertThat(violationFields(baseRequest()
                            .spouse(residentSpouse(LocalDate.parse("1953-06-01")))
                            .properties(List.of(
                                    Property.builder()
                                            .id("rrif")
                                            .type(PropertyAtDeathCalculator.Type.RRIF)
                                            .fairMarketValue(Money.of("10000"))
                                            .passesTo(PassesTo.SUCCESSOR)
                                            .build(),
                                    Property.builder()
                                            .id("tfsa")
                                            .type(PropertyAtDeathCalculator.Type.TFSA)
                                            .fairMarketValue(Money.of("10000"))
                                            .passesTo(PassesTo.SUCCESSOR)
                                            .build()))
                            .build()))
                    .isEmpty();
        }

        @Test
        void childTransferValidationErrors() {
            assertThat(violationFields(baseRequest()
                            .childrenOrGrandchildren(List.of(
                                    ChildOrGrandchild.builder()
                                            .id("not-dep")
                                            .birthDate(LocalDate.parse("2015-01-01"))
                                            .previousYearIncome(Money.of("50000"))
                                            .build(),
                                    ChildOrGrandchild.builder()
                                            .id("minor")
                                            .birthDate(LocalDate.parse("2015-01-01"))
                                            .previousYearIncome(Money.ZERO)
                                            .build(),
                                    ChildOrGrandchild.builder()
                                            .id("adult-dep")
                                            .birthDate(LocalDate.parse("2000-01-01"))
                                            .previousYearIncome(Money.ZERO)
                                            .build(),
                                    ChildOrGrandchild.builder()
                                            .id("infirm-old")
                                            .birthDate(LocalDate.parse("1950-01-01"))
                                            .infirm(true)
                                            .previousYearIncome(Money.ZERO)
                                            .build()))
                            .properties(List.of(
                                    // Wrong type
                                    Property.builder()
                                            .id("p0")
                                            .type(PropertyAtDeathCalculator.Type.TFSA)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                            .childOrGrandchildId("minor")
                                            .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                            .build(),
                                    // Not financially dependent
                                    Property.builder()
                                            .id("p1")
                                            .type(PropertyAtDeathCalculator.Type.RRSP)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                            .childOrGrandchildId("not-dep")
                                            .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                            .build(),
                                    // Non-infirm to RRSP
                                    Property.builder()
                                            .id("p2")
                                            .type(PropertyAtDeathCalculator.Type.RRSP)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                            .childOrGrandchildId("minor")
                                            .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.RRSP)
                                            .build(),
                                    // Non-infirm >= 18 to TERM_TO_18_ANNUITY
                                    Property.builder()
                                            .id("p3")
                                            .type(PropertyAtDeathCalculator.Type.RRSP)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                            .childOrGrandchildId("adult-dep")
                                            .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                            .build(),
                                    // Infirm > 71 to RRSP
                                    Property.builder()
                                            .id("p4")
                                            .type(PropertyAtDeathCalculator.Type.RRSP)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                            .childOrGrandchildId("infirm-old")
                                            .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.RRSP)
                                            .build(),
                                    // Infirm >= 18 to TERM_TO_18_ANNUITY
                                    Property.builder()
                                            .id("p5")
                                            .type(PropertyAtDeathCalculator.Type.RRSP)
                                            .fairMarketValue(Money.of("1000"))
                                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                            .childOrGrandchildId("infirm-old")
                                            .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                            .build()))
                            .build()))
                    .contains(
                            "properties[0].childOrGrandchildTransfersTo",
                            "properties[1].childOrGrandchildTransfersTo",
                            "properties[2].childOrGrandchildTransfersTo",
                            "properties[3].childOrGrandchildTransfersTo",
                            "properties[4].childOrGrandchildTransfersTo",
                            "properties[5].childOrGrandchildTransfersTo");
        }

        @Test
        void describesResidenceAndInflationValidationErrors() {
            // Invalid inflation & prices (covers validInflation false branches)
            assertThat(violationFields(
                            baseRequest().inflationRate(Rate.of("0.5")).build()))
                    .contains("inflationRate");
            assertThat(violationFields(baseRequest()
                            .prices(InflationIndexRequest.builder()
                                    .base(Year.of(2026))
                                    .rate(Rate.of("0.5"))
                                    .build())
                            .build()))
                    .contains("prices.rate");
            assertThat(violationFields(baseRequest()
                            .prices(InflationIndexRequest.builder()
                                    .base(Year.of(2026))
                                    .rate(Rate.of("0.02"))
                                    .rates(Map.of(Year.of(2027), Rate.of("-1")))
                                    .build())
                            .build()))
                    .isNotEmpty();

            // Non-residence with residence fields, non-rollover with election/vesting, non-RRIF with minimum/received,
            // non-capital with ACB/share
            assertThat(violationFields(baseRequest()
                            .properties(List.of(Property.builder()
                                    .id("rrsp")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("1000"))
                                    .adjustedCostBase(Money.of("100"))
                                    .deceasedShare(Rate.of("0.5"))
                                    .passesTo(PassesTo.ESTATE)
                                    .yearsOwned(5)
                                    .designatedYears(List.of(Year.of(2025)))
                                    .residentInCanadaInAcquisitionYear(true)
                                    .subsection70_5Elected(true)
                                    .vestedIndefeasibly(false)
                                    .minimumAmount(Money.of("100"))
                                    .receivedInTheYear(Money.of("50"))
                                    .incomeUseShare(Rate.of("0.2"))
                                    .buildingFairMarketValue(Money.of("500"))
                                    .classId("c")
                                    .capitalCost(Money.of("100"))
                                    .subjacentLandId("l")
                                    .building(true)
                                    .subjacentLandOwnedNotAtArmsLength(true)
                                    .capitalGainsWithinThreeYears(Money.of("10"))
                                    .build()))
                            .build()))
                    .contains(
                            "properties[0].yearsOwned",
                            "properties[0].designatedYears",
                            "properties[0].residentInCanadaInAcquisitionYear",
                            "properties[0].subsection70_5Elected",
                            "properties[0].vestedIndefeasibly",
                            "properties[0].minimumAmount",
                            "properties[0].receivedInTheYear",
                            "properties[0].adjustedCostBase",
                            "properties[0].deceasedShare",
                            "properties[0].incomeUseShare",
                            "properties[0].buildingFairMarketValue",
                            "properties[0].classId",
                            "properties[0].capitalCost",
                            "properties[0].subjacentLandId",
                            "properties[0].building",
                            "properties[0].subjacentLandOwnedNotAtArmsLength",
                            "properties[0].capitalGainsWithinThreeYears");

            // Residence: missing yearsOwned, pre-1982, designated outside range, duplicate designated year
            assertThat(violationFields(baseRequest()
                            .properties(List.of(
                                    Property.builder()
                                            .id("r0")
                                            .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                            .fairMarketValue(Money.of("100000"))
                                            .passesTo(PassesTo.ESTATE)
                                            .build(),
                                    Property.builder()
                                            .id("r1")
                                            .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                            .fairMarketValue(Money.of("100000"))
                                            .yearsOwned(50)
                                            .passesTo(PassesTo.ESTATE)
                                            .build(),
                                    Property.builder()
                                            .id("r2")
                                            .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                            .fairMarketValue(Money.of("100000"))
                                            .yearsOwned(2)
                                            .designatedYears(List.of(Year.of(2020)))
                                            .passesTo(PassesTo.ESTATE)
                                            .build(),
                                    Property.builder()
                                            .id("r3")
                                            .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                            .fairMarketValue(Money.of("100000"))
                                            .yearsOwned(2)
                                            .designatedYears(List.of(Year.of(2025)))
                                            .passesTo(PassesTo.ESTATE)
                                            .build(),
                                    Property.builder()
                                            .id("r4")
                                            .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                            .fairMarketValue(Money.of("100000"))
                                            .yearsOwned(2)
                                            .designatedYears(List.of(Year.of(2025)))
                                            .passesTo(PassesTo.ESTATE)
                                            .build()))
                            .build()))
                    .contains(
                            "properties[0].yearsOwned",
                            "properties[1].yearsOwned",
                            "properties[2].designatedYears",
                            "properties[4].designatedYears");
        }

        @Test
        void depreciableIncomeUseAndClassesValidationErrors() {
            // Income-use residence errors
            assertThat(violationFields(baseRequest()
                            .depreciableClasses(List.of(DepreciableClass.builder()
                                    .id("cls-shared")
                                    .classNumber("1")
                                    .incomeFrom(IncomeFrom.RENTAL)
                                    .undepreciatedCapitalCost(Money.of("100000"))
                                    .build()))
                            .properties(List.of(
                                    Property.builder()
                                            .id("res-missing")
                                            .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                            .fairMarketValue(Money.of("200000"))
                                            .adjustedCostBase(Money.of("100000"))
                                            .yearsOwned(2)
                                            .incomeUseShare(Rate.of("0.6"))
                                            .subjacentLandId("land")
                                            .building(true)
                                            .passesTo(PassesTo.ESTATE)
                                            .build(),
                                    Property.builder()
                                            .id("res-over")
                                            .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                            .fairMarketValue(Money.of("200000"))
                                            .adjustedCostBase(Money.of("100000"))
                                            .yearsOwned(2)
                                            .incomeUseShare(Rate.of("0.6"))
                                            .classId("unknown")
                                            .capitalCost(Money.of("150000"))
                                            .buildingFairMarketValue(Money.of("250000"))
                                            .passesTo(PassesTo.ESTATE)
                                            .build(),
                                    Property.builder()
                                            .id("res-own-1")
                                            .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                            .fairMarketValue(Money.of("300000"))
                                            .adjustedCostBase(Money.of("200000"))
                                            .yearsOwned(2)
                                            .incomeUseShare(Rate.of("0.6"))
                                            .classId("cls-shared")
                                            .capitalCost(Money.of("150000"))
                                            .buildingFairMarketValue(Money.of("200000"))
                                            .passesTo(PassesTo.ESTATE)
                                            .build(),
                                    Property.builder()
                                            .id("res-own-2")
                                            .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                            .classId("cls-shared")
                                            .building(true)
                                            .fairMarketValue(Money.of("100000"))
                                            .capitalCost(Money.of("100000"))
                                            .passesTo(PassesTo.ESTATE)
                                            .build()))
                            .build()))
                    .contains(
                            "properties[0].classId",
                            "properties[0].capitalCost",
                            "properties[0].buildingFairMarketValue",
                            "properties[0].subjacentLandId",
                            "properties[0].building",
                            "properties[1].classId",
                            "properties[1].capitalCost",
                            "properties[1].buildingFairMarketValue",
                            "properties[2].classId",
                            "properties[3].classId");

            // Depreciable property & classes errors
            assertThat(violationFields(baseRequest()
                            .depreciableClasses(List.of(
                                    DepreciableClass.builder()
                                            .id("c-bad")
                                            .classNumber("10.1")
                                            .incomeFrom(IncomeFrom.RENTAL)
                                            .businessName("Nope")
                                            .undepreciatedCapitalCost(Money.of("1000"))
                                            .build(),
                                    DepreciableClass.builder()
                                            .id("c-dup")
                                            .classNumber("8")
                                            .incomeFrom(IncomeFrom.BUSINESS)
                                            .undepreciatedCapitalCost(Money.of("1000"))
                                            .build(),
                                    DepreciableClass.builder()
                                            .id("c-dup")
                                            .classNumber("8")
                                            .incomeFrom(IncomeFrom.RENTAL)
                                            .undepreciatedCapitalCost(Money.of("1000"))
                                            .build(),
                                    DepreciableClass.builder()
                                            .id("c-pool-1")
                                            .classNumber("8")
                                            .incomeFrom(IncomeFrom.RENTAL)
                                            .undepreciatedCapitalCost(Money.of("1000"))
                                            .build(),
                                    DepreciableClass.builder()
                                            .id("c-pool-2")
                                            .classNumber("8")
                                            .incomeFrom(IncomeFrom.RENTAL)
                                            .undepreciatedCapitalCost(Money.of("1000"))
                                            .build()))
                            .properties(List.of(
                                    Property.builder()
                                            .id("d0")
                                            .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                            .fairMarketValue(Money.of("5000"))
                                            .adjustedCostBase(Money.of("1000"))
                                            .subjacentLandOwnedNotAtArmsLength(true)
                                            .capitalGainsWithinThreeYears(Money.of("100"))
                                            .subjacentLandId("missing-land")
                                            .passesTo(PassesTo.ESTATE)
                                            .build(),
                                    Property.builder()
                                            .id("d1")
                                            .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                            .classId("unknown")
                                            .building(true)
                                            .subjacentLandId("missing-land")
                                            .capitalCost(Money.of("1000"))
                                            .fairMarketValue(Money.of("5000"))
                                            .passesTo(PassesTo.ESTATE)
                                            .build(),
                                    Property.builder()
                                            .id("d2")
                                            .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                            .classId("c-pool-1")
                                            .capitalCost(Money.of("1000"))
                                            .fairMarketValue(Money.of("5000"))
                                            .passesTo(PassesTo.ESTATE)
                                            .build(),
                                    Property.builder()
                                            .id("d3")
                                            .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                            .classId("c-pool-2")
                                            .capitalCost(Money.of("1000"))
                                            .fairMarketValue(Money.of("5000"))
                                            .passesTo(PassesTo.ESTATE)
                                            .build()))
                            .build()))
                    .contains(
                            "depreciableClasses[0].classNumber",
                            "depreciableClasses[0].businessName",
                            "depreciableClasses[0].id",
                            "depreciableClasses[1].businessName",
                            "depreciableClasses[2].id",
                            "depreciableClasses[4].classNumber",
                            "properties[0].capitalCost",
                            "properties[0].adjustedCostBase",
                            "properties[0].classId",
                            "properties[0].subjacentLandOwnedNotAtArmsLength",
                            "properties[0].capitalGainsWithinThreeYears",
                            "properties[0].subjacentLandId",
                            "properties[1].classId",
                            "properties[1].subjacentLandId");
        }

        @Test
        void partialIncomeResidenceRefusesSubjacentLandOwnedNotAtArmsLength() {
            var request = baseRequest()
                    .depreciableClasses(List.of(DepreciableClass.builder()
                            .id("cls-1")
                            .classNumber("1")
                            .incomeFrom(IncomeFrom.RENTAL)
                            .undepreciatedCapitalCost(Money.of("80000"))
                            .build()))
                    .properties(List.of(Property.builder()
                            .id("duplex")
                            .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                            .fairMarketValue(Money.of("600000"))
                            .adjustedCostBase(Money.of("400000"))
                            .yearsOwned(3)
                            .incomeUseShare(Rate.of("0.25"))
                            .classId("cls-1")
                            .capitalCost(Money.of("200000"))
                            .buildingFairMarketValue(Money.of("250000"))
                            .subjacentLandOwnedNotAtArmsLength(true)
                            .passesTo(PassesTo.ESTATE)
                            .build()))
                    .build();

            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(request))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactly(new ValidationError(
                                            "properties[0].subjacentLandOwnedNotAtArmsLength",
                                            "must be false: a residence's land is disposed of with its building under"
                                                    + " s. 13(21.1)(a), so s. 13(21.1)(b) cannot apply")));
        }

        @Test
        void nullAndEdgeGuardsInValidatorAndNormalizer() {
            // Missing dateOfDeath with spouse, child, residence, and transfers exercises death == null paths
            var noDeath = PropertyAtDeathRequest.builder()
                    .spouse(Spouse.builder().age(65).build())
                    .childrenOrGrandchildren(List.of(
                            ChildOrGrandchild.builder()
                                    .id("c1")
                                    .age(10)
                                    .birthDate(LocalDate.parse("2015-01-01"))
                                    .previousYearIncome(Money.ZERO)
                                    .build(),
                            ChildOrGrandchild.builder().id(" ").build()))
                    .properties(List.of(
                            Property.builder()
                                    .id("p-null-type")
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("p-null-passes")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .build(),
                            Property.builder()
                                    .id("p-res")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of("100000"))
                                    .yearsOwned(5)
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("p-rrsp-spouse")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("1000"))
                                    .passesTo(PassesTo.SPOUSE)
                                    .spouseTransfersTo(SpouseTransfer.RRSP)
                                    .build(),
                            Property.builder()
                                    .id("p-rrsp-child")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("1000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("c1")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build()))
                    .build();
            assertThat(violationFields(noDeath)).contains("dateOfDeath");

            // Null lists & null fields inside children/classes/properties
            var nullLists = baseRequest()
                    .inflationRate(null)
                    .childrenOrGrandchildren(null)
                    .depreciableClasses(null)
                    .spouse(Spouse.builder()
                            .birthDate(LocalDate.parse("1960-01-01"))
                            .age(65)
                            .build())
                    .properties(List.of(
                            Property.builder()
                                    .id("p-rrsp-null-children")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("1000"))
                                    .adjustedCostBase(null)
                                    .deceasedShare(null)
                                    .minimumAmount(null)
                                    .receivedInTheYear(null)
                                    .capitalGainsWithinThreeYears(null)
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("c1")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build(),
                            Property.builder()
                                    .id("p-res-null-money")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(null)
                                    .adjustedCostBase(null)
                                    .yearsOwned(3)
                                    .designatedYears(Arrays.asList(null, Year.of(2030)))
                                    .incomeUseShare(Rate.of("0.4"))
                                    .classId("c1")
                                    .capitalCost(Money.of("10000"))
                                    .buildingFairMarketValue(Money.of("10000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("p-dep-null-classes")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("c1")
                                    .building(true)
                                    .subjacentLandId("p-res-null-money")
                                    .subjacentLandOwnedNotAtArmsLength(true)
                                    .capitalCost(Money.of("10000"))
                                    .fairMarketValue(Money.of("10000"))
                                    .adjustedCostBase(null)
                                    .capitalGainsWithinThreeYears(null)
                                    .passesTo(PassesTo.ESTATE)
                                    .build()))
                    .build();
            assertThat(violationFields(nullLists))
                    .contains("inflationRate", "childrenOrGrandchildren", "depreciableClasses");

            // Invalid inflation lower bound, prices null fields, explicit financiallyDependent=false, null class fields
            var moreGuards = baseRequest()
                    .inflationRate(Rate.of("-0.2"))
                    .prices(InflationIndexRequest.builder()
                            .base(null)
                            .rate(null)
                            .build())
                    .childrenOrGrandchildren(List.of(
                            ChildOrGrandchild.builder()
                                    .id("explicit-not-dep")
                                    .age(10)
                                    .financiallyDependent(false)
                                    .previousYearIncome(Money.of("-100"))
                                    .build(),
                            ChildOrGrandchild.builder()
                                    .id("neg-inc")
                                    .age(10)
                                    .previousYearIncome(null)
                                    .build()))
                    .depreciableClasses(Arrays.asList(
                            null,
                            DepreciableClass.builder()
                                    .id(null)
                                    .classNumber(null)
                                    .incomeFrom(null)
                                    .undepreciatedCapitalCost(Money.ZERO)
                                    .build(),
                            DepreciableClass.builder()
                                    .id("cls-small")
                                    .classNumber("1")
                                    .incomeFrom(IncomeFrom.RENTAL)
                                    .undepreciatedCapitalCost(Money.of("10000"))
                                    .build()))
                    .properties(List.of(
                            Property.builder()
                                    .id("p-not-dep-transfer")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("1000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("explicit-not-dep")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build(),
                            Property.builder()
                                    .id("p-missing-child-transfer")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("1000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("no-such")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build(),
                            Property.builder()
                                    .id("p-small-bldg-1")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("cls-small")
                                    .building(true)
                                    .capitalCost(Money.of("20000"))
                                    .fairMarketValue(Money.of("20000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("p-small-bldg-2")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("cls-small")
                                    .building(true)
                                    .capitalCost(Money.of("20000"))
                                    .fairMarketValue(Money.of("20000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build()))
                    .build();
            assertThat(violationFields(moreGuards)).isNotEmpty();

            // Explicit financiallyDependent=false with valid inflation triggers dependency refusal even with 0 income
            var depRefused = baseRequest()
                    .childrenOrGrandchildren(List.of(ChildOrGrandchild.builder()
                            .id("c1")
                            .age(10)
                            .financiallyDependent(false)
                            .build()))
                    .properties(List.of(Property.builder()
                            .id("r1")
                            .type(PropertyAtDeathCalculator.Type.RRSP)
                            .fairMarketValue(Money.of("1000"))
                            .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                            .childOrGrandchildId("c1")
                            .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                            .build()))
                    .build();
            assertThat(violationFields(depRefused)).contains("properties[0].childOrGrandchildTransfersTo");

            // Prices with rate < -0.1, base != null with rate == null, and valid rates map entry
            assertThat(violationFields(baseRequest()
                            .prices(InflationIndexRequest.builder()
                                    .base(Year.of(2026))
                                    .rate(Rate.of("-0.2"))
                                    .build())
                            .build()))
                    .contains("prices.rate");
            assertThat(violationFields(baseRequest()
                            .prices(InflationIndexRequest.builder()
                                    .base(Year.of(2026))
                                    .rate(null)
                                    .build())
                            .build()))
                    .contains("prices.rate");
            // Direct validator call without normalizer (tests spouse/child with birthDate and age == null)
            var unnormalized = baseRequest()
                    .prices(InflationIndexRequest.builder()
                            .base(Year.of(2026))
                            .rate(Rate.of("0.02"))
                            .rates(Map.of(Year.of(2027), Rate.of("0.03")))
                            .build())
                    .spouse(Spouse.builder()
                            .birthDate(LocalDate.parse("1960-01-01"))
                            .build())
                    .childrenOrGrandchildren(List.of(ChildOrGrandchild.builder()
                            .id("infirm-young")
                            .birthDate(LocalDate.parse("2015-01-01"))
                            .infirm(true)
                            .previousYearIncome(Money.ZERO)
                            .build()))
                    .depreciableClasses(List.of(
                            DepreciableClass.builder()
                                    .id("biz-blank")
                                    .classNumber("8")
                                    .incomeFrom(IncomeFrom.BUSINESS)
                                    .businessName(" ")
                                    .undepreciatedCapitalCost(Money.ZERO)
                                    .build(),
                            DepreciableClass.builder()
                                    .id("rent-null-share")
                                    .classNumber("1")
                                    .incomeFrom(IncomeFrom.RENTAL)
                                    .undepreciatedCapitalCost(Money.of("100000"))
                                    .build()))
                    .properties(List.of(
                            Property.builder()
                                    .id("p-blank-child")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("1000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId(" ")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build(),
                            Property.builder()
                                    .id("p-infirm-t18-ok")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("1000"))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("infirm-young")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build(),
                            Property.builder()
                                    .id("p-estate-transfers")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of("1000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .spouseTransfersTo(SpouseTransfer.RRSP)
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build(),
                            Property.builder()
                                    .id("p-nonbldg-nal")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("biz-blank")
                                    .building(false)
                                    .subjacentLandOwnedNotAtArmsLength(true)
                                    .capitalCost(Money.of("1000"))
                                    .fairMarketValue(Money.of("1000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build(),
                            Property.builder()
                                    .id("p-bldg-null-share")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("rent-null-share")
                                    .building(true)
                                    .deceasedShare(null)
                                    .capitalCost(Money.of("60000"))
                                    .fairMarketValue(Money.of("60000"))
                                    .passesTo(PassesTo.ESTATE)
                                    .build()))
                    .build();
            assertThat(PropertyAtDeathTestUtils.VALIDATOR.validate(unnormalized))
                    .isNotEmpty();
        }

        @Test
        void refusalsReportExactFieldsAndMessages() {
            // 1. invalid-age-limits
            var ageLimits = PropertyAtDeathRequest.builder()
                    .dateOfDeath(DEATH_2026)
                    .spouse(Spouse.builder().age(72).build())
                    .childrenOrGrandchildren(List.of(
                            ChildOrGrandchild.builder()
                                    .id("infirm-senior")
                                    .age(72)
                                    .infirm(true)
                                    .previousYearIncome(Money.ZERO)
                                    .build(),
                            ChildOrGrandchild.builder()
                                    .id("adult-18")
                                    .age(18)
                                    .infirm(false)
                                    .previousYearIncome(Money.ZERO)
                                    .build(),
                            ChildOrGrandchild.builder()
                                    .id("minor")
                                    .age(14)
                                    .infirm(false)
                                    .previousYearIncome(Money.ZERO)
                                    .build(),
                            ChildOrGrandchild.builder()
                                    .id("independent-minor")
                                    .age(15)
                                    .infirm(false)
                                    .previousYearIncome(Money.of(30_000))
                                    .build()))
                    .properties(List.of(
                            Property.builder()
                                    .id("spouse-rrsp-over-71")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of(50_000))
                                    .passesTo(PassesTo.SPOUSE)
                                    .spouseTransfersTo(SpouseTransfer.RRSP)
                                    .build(),
                            Property.builder()
                                    .id("child-rrsp-over-71")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of(50_000))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("infirm-senior")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.RRSP)
                                    .build(),
                            Property.builder()
                                    .id("child-18-term18")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of(50_000))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("adult-18")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build(),
                            Property.builder()
                                    .id("minor-non-infirm-to-rrsp")
                                    .type(PropertyAtDeathCalculator.Type.RRIF)
                                    .fairMarketValue(Money.of(50_000))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("minor")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.RRSP)
                                    .build(),
                            Property.builder()
                                    .id("non-dependent-transfer")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of(50_000))
                                    .passesTo(PassesTo.CHILD_OR_GRANDCHILD)
                                    .childOrGrandchildId("independent-minor")
                                    .childOrGrandchildTransfersTo(ChildOrGrandchildTransfer.TERM_TO_18_ANNUITY)
                                    .build()))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(ageLimits))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactlyInAnyOrder(
                                            new ValidationError(
                                                    "properties[0].spouseTransfersTo",
                                                    "must not be RRSP: a spouse over 71 at the end of the year cannot"
                                                            + " transfer to an RRSP (s. 146(2)(b.4))"),
                                            new ValidationError(
                                                    "properties[1].childOrGrandchildTransfersTo",
                                                    "must not be RRSP: a child or grandchild over 71 at the end of the"
                                                            + " year cannot transfer to an RRSP (s. 146(2)(b.4))"),
                                            new ValidationError(
                                                    "properties[2].childOrGrandchildTransfersTo",
                                                    "must be empty: a term-to-18 annuity requires the child or"
                                                            + " grandchild to be under 18 (s. 60(l)(ii)(B))"),
                                            new ValidationError(
                                                    "properties[3].childOrGrandchildTransfersTo",
                                                    "must be TERM_TO_18_ANNUITY: a non-infirm child or grandchild may"
                                                            + " only transfer to a term-to-18 annuity"
                                                            + " (s. 60(l)(v)(B.1))"),
                                            new ValidationError(
                                                    "properties[4].childOrGrandchildTransfersTo",
                                                    "must be empty: the child or grandchild is not financially"
                                                            + " dependent (s. 146(1.1))")));

            // 2. invalid-depreciable
            var depreciable = PropertyAtDeathRequest.builder()
                    .dateOfDeath(LocalDate.parse("2026-06-30"))
                    .depreciableClasses(List.of(
                            DepreciableClass.builder()
                                    .id("buildings")
                                    .classNumber("1")
                                    .undepreciatedCapitalCost(Money.of(150_000))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("car")
                                    .classNumber("10.1")
                                    .undepreciatedCapitalCost(Money.of(20_000))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("electric-car")
                                    .classNumber("54")
                                    .undepreciatedCapitalCost(Money.of(30_000))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("fridges")
                                    .classNumber("8")
                                    .undepreciatedCapitalCost(Money.of(3_000))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("stoves")
                                    .classNumber("8")
                                    .undepreciatedCapitalCost(Money.of(2_000))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("appliances")
                                    .classNumber("8")
                                    .undepreciatedCapitalCost(Money.of(5_000))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("buildings")
                                    .classNumber("1")
                                    .undepreciatedCapitalCost(Money.ZERO)
                                    .build(),
                            DepreciableClass.builder()
                                    .id("shop-tools")
                                    .classNumber("8")
                                    .incomeFrom(IncomeFrom.BUSINESS)
                                    .undepreciatedCapitalCost(Money.of(1_000))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("rental-tools")
                                    .classNumber("12")
                                    .businessName("Alex's Bakery")
                                    .undepreciatedCapitalCost(Money.ZERO)
                                    .build(),
                            DepreciableClass.builder()
                                    .id("shop-building")
                                    .classNumber("1")
                                    .incomeFrom(IncomeFrom.BUSINESS)
                                    .businessName("Alex's Bakery")
                                    .undepreciatedCapitalCost(Money.of(90_000))
                                    .build()))
                    .properties(List.of(
                            Property.builder()
                                    .id("building-without-cost")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("buildings")
                                    .building(true)
                                    .fairMarketValue(Money.of(300_000))
                                    .adjustedCostBase(Money.of(1_000))
                                    .subjacentLandId("shares")
                                    .build(),
                            Property.builder()
                                    .id("electric-car")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("electric-car")
                                    .capitalCost(Money.of(40_000))
                                    .fairMarketValue(Money.of(25_000))
                                    .build(),
                            Property.builder()
                                    .id("fridge")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("fridges")
                                    .capitalCost(Money.of(4_000))
                                    .fairMarketValue(Money.of(2_000))
                                    .build(),
                            Property.builder()
                                    .id("stove")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("stoves")
                                    .capitalCost(Money.of(3_000))
                                    .fairMarketValue(Money.of(1_000))
                                    .build(),
                            Property.builder()
                                    .id("building-of-no-class")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("class-3")
                                    .building(true)
                                    .capitalCost(Money.of(1_000))
                                    .fairMarketValue(Money.of(1_000))
                                    .build(),
                            Property.builder()
                                    .id("car")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("car")
                                    .capitalCost(Money.of(40_000))
                                    .fairMarketValue(Money.of(20_000))
                                    .subjacentLandId("land")
                                    .subjacentLandOwnedNotAtArmsLength(true)
                                    .build(),
                            Property.builder()
                                    .id("shares")
                                    .type(PropertyAtDeathCalculator.Type.TFSA)
                                    .fairMarketValue(Money.of(1_000))
                                    .classId("buildings")
                                    .capitalCost(Money.of(1_000))
                                    .building(true)
                                    .build(),
                            Property.builder()
                                    .id("building-sharing-its-class")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("buildings")
                                    .building(true)
                                    .capitalCost(Money.of(100_000))
                                    .deceasedShare(Rate.of("0.5"))
                                    .fairMarketValue(Money.of(120_000))
                                    .build(),
                            Property.builder()
                                    .id("land")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of(50_000))
                                    .adjustedCostBase(Money.of(50_000))
                                    .build(),
                            Property.builder()
                                    .id("land-under-no-building")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of(50_000))
                                    .adjustedCostBase(Money.of(50_000))
                                    .capitalGainsWithinThreeYears(Money.of(1_000))
                                    .build(),
                            Property.builder()
                                    .id("tool")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("shop-tools")
                                    .capitalCost(Money.of(1_000))
                                    .fairMarketValue(Money.of(500))
                                    .build(),
                            Property.builder()
                                    .id("rental-tool")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("rental-tools")
                                    .capitalCost(Money.of(400))
                                    .fairMarketValue(Money.of(100))
                                    .build(),
                            Property.builder()
                                    .id("shop")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("shop-building")
                                    .building(true)
                                    .capitalCost(Money.of(100_000))
                                    .fairMarketValue(Money.of(120_000))
                                    .build(),
                            Property.builder()
                                    .id("shop-shelving")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("shop-building")
                                    .capitalCost(Money.of(2_000))
                                    .fairMarketValue(Money.of(1_000))
                                    .build()))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(depreciable))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactlyInAnyOrder(
                                            new ValidationError(
                                                    "depreciableClasses[8].businessName",
                                                    "must be empty: only a business's class has one"),
                                            new ValidationError("properties[0].capitalCost", "must not be null"),
                                            new ValidationError(
                                                    "properties[6].classId",
                                                    "must be empty: only depreciable property has one"),
                                            new ValidationError(
                                                    "depreciableClasses[1].classNumber",
                                                    "isn't covered: Class 10.1, 14.1 and 54 have rules of their own"
                                                            + " (s. 13(2), 20(16.1)(a); s. 70(5.1); s. 13(7)(i))"),
                                            new ValidationError(
                                                    "depreciableClasses[2].classNumber",
                                                    "isn't covered: Class 10.1, 14.1 and 54 have rules of their own"
                                                            + " (s. 13(2), 20(16.1)(a); s. 70(5.1); s. 13(7)(i))"),
                                            new ValidationError(
                                                    "depreciableClasses[6].id",
                                                    "must be another class's: each class once"),
                                            new ValidationError(
                                                    "properties[6].capitalCost",
                                                    "must be empty: only depreciable property has one"),
                                            new ValidationError(
                                                    "properties[6].building",
                                                    "must be false: only depreciable property is one"),
                                            new ValidationError(
                                                    "properties[5].subjacentLandOwnedNotAtArmsLength",
                                                    "must be false: only a building without subjacentLandId has it"
                                                            + " (s. 13(21.1)(b))"),
                                            new ValidationError(
                                                    "depreciableClasses[5].id",
                                                    "must have property: all of a class is disposed of at the death"),
                                            new ValidationError(
                                                    "properties[0].adjustedCostBase",
                                                    "must be 0: depreciable property's is its capital cost"
                                                            + " (s. 54 \"adjusted cost base\" (a))"),
                                            new ValidationError(
                                                    "properties[7].classId",
                                                    "must be a class of its own: a rental building costing $50,000 or"
                                                            + " more is (Reg. 1101(1ac))"),
                                            new ValidationError(
                                                    "depreciableClasses[7].businessName",
                                                    "must not be blank: each business's classes are apart"
                                                            + " (Reg. 1101(1))"),
                                            new ValidationError(
                                                    "properties[0].subjacentLandId",
                                                    "must name a CAPITAL_PROPERTY among the properties"),
                                            new ValidationError(
                                                    "depreciableClasses[4].classNumber",
                                                    "must be another number: the rental's property of one number is"
                                                            + " one class, and each business's (Reg. 1101(1)), but"
                                                            + " for each rental building costing $50,000 or more"
                                                            + " (Reg. 1101(1ac)); a separate class elected"
                                                            + " (Reg. 1101(5b.1), (5p), (5s)) isn't covered"),
                                            new ValidationError(
                                                    "properties[9].capitalGainsWithinThreeYears",
                                                    "must be 0: only a building's land has them"
                                                            + " (s. 13(21.1)(a)(i)(B))"),
                                            new ValidationError(
                                                    "properties[4].classId",
                                                    "must be the id of one of depreciableClasses"),
                                            new ValidationError(
                                                    "properties[5].subjacentLandId",
                                                    "must be empty: only a building has one")));

            // 3. invalid-fields
            var invalidFields = PropertyAtDeathRequest.builder()
                    .dateOfDeath(DEATH_2026)
                    .spouse(Spouse.builder().build())
                    .properties(List.of(
                            Property.builder()
                                    .id("alex-rrsp")
                                    .type(PropertyAtDeathCalculator.Type.RRSP)
                                    .fairMarketValue(Money.of(100_000))
                                    .adjustedCostBase(Money.of(5_000))
                                    .deceasedShare(Rate.of("0.5"))
                                    .passesTo(PassesTo.SPOUSE_TRUST)
                                    .build(),
                            Property.builder()
                                    .id("alex-home")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of(500_000))
                                    .build(),
                            Property.builder()
                                    .id("alex-cottage")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of(500_000))
                                    .yearsOwned(5)
                                    .designatedYears(List.of(Year.of(2019)))
                                    .build(),
                            Property.builder()
                                    .id("alex-tfsa")
                                    .type(PropertyAtDeathCalculator.Type.TFSA)
                                    .fairMarketValue(Money.of(10_000))
                                    .passesTo(PassesTo.SPOUSE)
                                    .spouseTransfersTo(SpouseTransfer.RRSP)
                                    .minimumAmount(Money.of(10))
                                    .vestedIndefeasibly(false)
                                    .build(),
                            Property.builder()
                                    .id("alex-shares")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of(-1))
                                    .passesTo(PassesTo.SUCCESSOR)
                                    .yearsOwned(3)
                                    .residentInCanadaInAcquisitionYear(false)
                                    .subsection70_5Elected(true)
                                    .build()))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(invalidFields))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactlyInAnyOrder(
                                            new ValidationError(
                                                    "properties[2].designatedYears",
                                                    "must be years owned, 2022 to 2026: 2019 isn't"),
                                            new ValidationError(
                                                    "properties[0].adjustedCostBase",
                                                    "must be 0: only capital property has one"),
                                            new ValidationError(
                                                    "properties[4].residentInCanadaInAcquisitionYear",
                                                    "must be empty: only a principal residence has one"),
                                            new ValidationError(
                                                    "properties[4].yearsOwned",
                                                    "must be empty: only a principal residence has one"),
                                            new ValidationError(
                                                    "properties[3].spouseTransfersTo",
                                                    "must be empty: only an RRSP, RRIF or FHSA paid to the spouse"),
                                            new ValidationError(
                                                    "properties[0].deceasedShare",
                                                    "must be 1: the plan is the deceased's alone"),
                                            new ValidationError(
                                                    "properties[4].passesTo",
                                                    "must not be SUCCESSOR: only a RRIF's, TFSA's or FHSA's is"),
                                            new ValidationError("properties[1].yearsOwned", "must not be null"),
                                            new ValidationError(
                                                    "properties[3].minimumAmount", "must be 0: only a RRIF has one"),
                                            new ValidationError(
                                                    "properties[3].vestedIndefeasibly",
                                                    "must be true: only capital property passing to the spouse or a"
                                                            + " spouse trust rolls over (s. 70(6), (6.2))"),
                                            new ValidationError(
                                                    "properties[4].subsection70_5Elected",
                                                    "must be false: only capital property passing to the spouse or a"
                                                            + " spouse trust rolls over (s. 70(6), (6.2))"),
                                            new ValidationError(
                                                    "properties[4].fairMarketValue",
                                                    "must be greater than or equal to 0")));

            // 4. invalid-no-spouse
            var noSpouse = PropertyAtDeathRequest.builder()
                    .properties(List.of(Property.builder()
                            .id("alex-rrif")
                            .type(PropertyAtDeathCalculator.Type.RRIF)
                            .fairMarketValue(Money.of(100_000))
                            .passesTo(PassesTo.SUCCESSOR)
                            .build()))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(noSpouse))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactlyInAnyOrder(
                                            new ValidationError(
                                                    "properties[0].passesTo",
                                                    "must be ESTATE: the request has no spouse"),
                                            new ValidationError("dateOfDeath", "must not be null")));

            // 5. invalid-residences
            var residences = PropertyAtDeathRequest.builder()
                    .dateOfDeath(DEATH_2026)
                    .properties(List.of(
                            Property.builder()
                                    .id("alex-old-home")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of(900_000))
                                    .adjustedCostBase(Money.of(60_000))
                                    .yearsOwned(46)
                                    .build(),
                            Property.builder()
                                    .id("alex-home")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of(800_000))
                                    .adjustedCostBase(Money.of(300_000))
                                    .yearsOwned(10)
                                    .designatedYears(List.of(Year.of(2020), Year.of(2021)))
                                    .build(),
                            Property.builder()
                                    .id("alex-cottage")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of(400_000))
                                    .adjustedCostBase(Money.of(200_000))
                                    .yearsOwned(10)
                                    .designatedYears(List.of(Year.of(2022), Year.of(2021)))
                                    .build(),
                            Property.builder()
                                    .id("duplex-home")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of(800_000))
                                    .adjustedCostBase(Money.of(400_000))
                                    .yearsOwned(5)
                                    .incomeUseShare(Rate.of("0.6"))
                                    .classId("duplex")
                                    .capitalCost(Money.of(450_000))
                                    .buildingFairMarketValue(Money.of(900_000))
                                    .building(true)
                                    .build(),
                            Property.builder()
                                    .id("duplex-furnace")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("duplex")
                                    .capitalCost(Money.of(5_000))
                                    .fairMarketValue(Money.of(1_000))
                                    .build(),
                            Property.builder()
                                    .id("cottage")
                                    .type(PropertyAtDeathCalculator.Type.PRINCIPAL_RESIDENCE)
                                    .fairMarketValue(Money.of(300_000))
                                    .adjustedCostBase(Money.of(100_000))
                                    .yearsOwned(5)
                                    .incomeUseShare(Rate.of("0.2"))
                                    .build(),
                            Property.builder()
                                    .id("lot")
                                    .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                                    .fairMarketValue(Money.of(50_000))
                                    .incomeUseShare(Rate.of("0.5"))
                                    .buildingFairMarketValue(Money.of(1_000))
                                    .build(),
                            Property.builder()
                                    .id("garage")
                                    .type(PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY)
                                    .classId("duplex-too")
                                    .capitalCost(Money.of(2_000))
                                    .fairMarketValue(Money.of(1_000))
                                    .build()))
                    .depreciableClasses(List.of(
                            DepreciableClass.builder()
                                    .id("duplex")
                                    .classNumber("1")
                                    .undepreciatedCapitalCost(Money.of(100_000))
                                    .build(),
                            DepreciableClass.builder()
                                    .id("duplex-too")
                                    .classNumber("3")
                                    .undepreciatedCapitalCost(Money.of(1_000))
                                    .build()))
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(residences))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactlyInAnyOrder(
                                            new ValidationError(
                                                    "properties[6].buildingFairMarketValue",
                                                    "must be empty: only a residence with incomeUseShare"),
                                            new ValidationError(
                                                    "properties[5].classId",
                                                    "must not be null: its building's income share has a class"),
                                            new ValidationError(
                                                    "properties[5].buildingFairMarketValue",
                                                    "must not be null: its building's"),
                                            new ValidationError(
                                                    "properties[3].classId",
                                                    "must be a class of its own: a rental building costing $50,000 or"
                                                            + " more is (Reg. 1101(1ac))"),
                                            new ValidationError(
                                                    "properties[0].yearsOwned",
                                                    "s. 40(6): a residence owned before 1982 isn't covered"),
                                            new ValidationError(
                                                    "properties[2].designatedYears",
                                                    "2021 is designated on properties[1] too: one principal residence"
                                                            + " a year (s. 54 \"principal residence\" (c)(ii))"),
                                            new ValidationError(
                                                    "properties[6].incomeUseShare",
                                                    "must be empty: only a principal residence has one"),
                                            new ValidationError(
                                                    "properties[3].building",
                                                    "must be false: a residence's building is its own"),
                                            new ValidationError(
                                                    "properties[5].capitalCost", "must not be null: its building's"),
                                            new ValidationError(
                                                    "properties[3].capitalCost",
                                                    "must be at most adjustedCostBase: the building's part of it"),
                                            new ValidationError(
                                                    "properties[3].buildingFairMarketValue",
                                                    "must be at most fairMarketValue: part of it")));

            // 6. invalid-year-before-first-stored-table
            var earlyYear = PropertyAtDeathRequest.builder()
                    .dateOfDeath(LocalDate.parse("2020-06-15"))
                    .properties(List.of())
                    .build();
            assertThatThrownBy(() -> PropertyAtDeathTestUtils.NORMALIZER.normalize(earlyYear))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactly(new ValidationError(
                                            "dateOfDeath",
                                            "must be 2025 or later: no earlier year's figures are stored")));
        }
    }
}
