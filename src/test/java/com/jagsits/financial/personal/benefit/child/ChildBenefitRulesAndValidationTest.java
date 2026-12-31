package com.jagsits.financial.personal.benefit.child;

import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.Child;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.MaritalStatusChange;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.MaritalStatusChange.Status;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.Spouse;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.Refunded;
import jakarta.validation.ConstraintValidatorContext;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit, boundary, statutory-rule, and validation tests for {@link ChildBenefitCalculator} and
 * {@link ChildBenefitRules}.
 */
class ChildBenefitRulesAndValidationTest implements WithAssertions {

    private static final Year Y2026 = Year.of(2026);
    private static final BenefitYear BY2026 = BenefitYear.starting(Y2026);
    private static final Child CHILD_UNDER_6 =
            Child.builder().birthDate(LocalDate.parse("2023-03-15")).build();
    private static final Child CHILD_6_TO_17 =
            Child.builder().birthDate(LocalDate.parse("2016-05-10")).build();

    private static ChildBenefitRequest baseRequest() {
        return ChildBenefitRequest.builder()
                .benefitYear(BY2026)
                .netIncome(Money.of(30000))
                .province(Province.ON)
                .children(List.of(CHILD_6_TO_17))
                .build();
    }

    @Nested
    class CalculationRules {

        @Test
        void noChildrenReturnsZeroAndNoTablesUsed() {
            var req = ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(30000))
                    .province(Province.ON)
                    .build();
            var resp = ChildBenefitsTestUtils.calculate(req);
            assertThat(resp.annual().canadaChildBenefit()).isEqualTo(Money.ZERO);
            assertThat(resp.annual().childDisabilityBenefit()).isEqualTo(Money.ZERO);
            assertThat(resp.annual().provincialChildBenefit()).isEqualTo(Money.ZERO);
            assertThat(resp.engine().tablesUsed()).isEqualTo(TablesUsed.NONE);
            assertThat(ChildBenefitsTestUtils.CALCULATOR.tablesUsed(Y2026)).isNotEqualTo(TablesUsed.NONE);
        }

        @Test
        void phaseReductionsCustomPricesAndChildDisabilityBenefit() {
            // 2 disabled children (one under 6, one 6-17) above second threshold with custom prices
            var req = ChildBenefitRequest.builder()
                    .benefitYear(BenefitYear.starting(Year.of(2028)))
                    .netIncome(Money.of(120000))
                    .province(Province.ON)
                    .prices(InflationIndexRequest.builder()
                            .base(Y2026)
                            .rate(Rate.of("0.02"))
                            .rates(Map.of(Year.of(2027), Rate.of("0.03")))
                            .build())
                    .children(List.of(
                            CHILD_UNDER_6.withDisabilityTaxCredit(true),
                            CHILD_6_TO_17.withDisabilityTaxCreditYears(List.of(Year.of(2028), Year.of(2029)))))
                    .build();
            var resp = ChildBenefitsTestUtils.calculate(req);
            assertThat(resp.annual().canadaChildBenefit().isPositive()).isTrue();
            assertThat(resp.annual().childDisabilityBenefit().isPositive()).isTrue();

            // 1 disabled child exercises oneChildRate vs 2 disabled children moreChildrenRate
            var oneDisabled = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(90000))
                    .province(Province.ON)
                    .children(List.of(CHILD_6_TO_17.withDisabilityTaxCredit(true)))
                    .build());
            var twoDisabled = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(90000))
                    .province(Province.ON)
                    .children(List.of(
                            CHILD_6_TO_17.withDisabilityTaxCredit(true), CHILD_UNDER_6.withDisabilityTaxCredit(true)))
                    .build());
            assertThat(twoDisabled.annual().childDisabilityBenefit())
                    .isGreaterThan(oneDisabled.annual().childDisabilityBenefit());
        }

        @Test
        void sharedCustodyHalvesFederalAndProvincialIncrementalAmounts() {
            var fullTime = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(20000))
                    .province(Province.ON)
                    .children(List.of(CHILD_6_TO_17.withDisabilityTaxCredit(true)))
                    .build());
            var shared = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(20000))
                    .province(Province.ON)
                    .children(List.of(CHILD_6_TO_17
                            .withDisabilityTaxCredit(true)
                            .withSharedCustody(List.of(MonthPeriod.builder()
                                    .from(YearMonth.parse("2026-07"))
                                    .build()))))
                    .build());
            // Single shared child -> exactly half of full-time CCB, CDB, and OCB
            assertThat(shared.annual().canadaChildBenefit().amount())
                    .isEqualByComparingTo(
                            fullTime.annual().canadaChildBenefit().dividedBy(2).amount());
            assertThat(shared.annual().childDisabilityBenefit().amount())
                    .isEqualByComparingTo(fullTime.annual()
                            .childDisabilityBenefit()
                            .dividedBy(2)
                            .amount());
            assertThat(shared.annual().provincialChildBenefit().amount())
                    .isEqualByComparingTo(fullTime.annual()
                            .provincialChildBenefit()
                            .dividedBy(2)
                            .amount());
        }

        @Test
        void lumpSumPaysAnnualInJulyAndHandlesLaterIncreaseAndDeparture() {
            // High income where monthly CCB is positive and < $20 -> paid as July lump sum
            var lump = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(200000))
                    .province(Province.ON)
                    .children(List.of(CHILD_6_TO_17))
                    .build());
            assertThat(lump.months().getFirst().monthly().canadaChildBenefit())
                    .isEqualTo(lump.annual().canadaChildBenefit());
            assertThat(lump.months().getFirst().monthly().canadaChildBenefit().isPositive())
                    .isTrue();
            for (int i = 1; i < 12; i++) {
                assertThat(lump.months().get(i).monthly().canadaChildBenefit()).isEqualTo(Money.ZERO);
            }

            // Leaving Canada in July makes recipient non-resident at Aug 1 -> expected later months barred -> only July
            // paid
            var leavesInJuly = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(200000))
                    .province(Province.ON)
                    .leftCanada(LocalDate.parse("2026-07-15"))
                    .children(List.of(CHILD_6_TO_17))
                    .build());
            assertThat(leavesInJuly.annual().canadaChildBenefit())
                    .isLessThan(lump.annual().canadaChildBenefit());
            assertThat(leavesInJuly.annual().canadaChildBenefit().isPositive()).isTrue();

            // Marital separation in Oct drops income after July lump sum -> Nov-Jun pay the positive excess
            var sepAfterLump = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(30000))
                    .spouse(Spouse.builder().netIncome(Money.of(170000)).build())
                    .maritalStatusChanges(List.of(MaritalStatusChange.builder()
                            .status(Status.SEPARATED)
                            .date(LocalDate.parse("2026-10-15"))
                            .build()))
                    .province(Province.ON)
                    .children(List.of(CHILD_6_TO_17))
                    .build());
            assertThat(sepAfterLump
                            .months()
                            .get(4)
                            .monthly()
                            .canadaChildBenefit()
                            .isPositive())
                    .isTrue();

            // Lump sum with a shared child (eligible Jul-Sep only) and a child who died in June (exercises Child.asAt)
            var lumpSharedAndDied = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BenefitYear.starting(Year.of(2025)))
                    .netIncome(Money.of(195000))
                    .province(Province.ON)
                    .children(List.of(
                            CHILD_6_TO_17
                                    .withEligible(List.of(MonthPeriod.builder()
                                            .from(YearMonth.parse("2025-07"))
                                            .to(YearMonth.parse("2025-09"))
                                            .build()))
                                    .withSharedCustody(List.of(MonthPeriod.builder()
                                            .from(YearMonth.parse("2025-07"))
                                            .to(YearMonth.parse("2025-09"))
                                            .build())),
                            Child.builder()
                                    .birthDate(LocalDate.parse("2016-05-10"))
                                    .died(LocalDate.parse("2025-06-15"))
                                    .build()))
                    .build());
            assertThat(lumpSharedAndDied
                            .months()
                            .getFirst()
                            .monthly()
                            .canadaChildBenefit()
                            .isPositive())
                    .isTrue();
        }

        @Test
        void lumpSumReconcilesCombinedFederalExcessAcrossCcbAndCdb() {
            // Jul-Dec 2026: 3 disabled children (6-17), couple AFNI $262,847 -> CCB = $0/mo, CDB = $15.00/mo
            // ($10,440 - 5.7% * $180,000 = $180/yr). Under $20/mo -> July 2026 pays $180.00 CDB lump sum.
            // Jan-Jun 2027: the 3 disabled children leave care, 1 non-disabled child (6-17) enters care, and
            // separation on 2026-12-15 drops AFNI to recipient's own netIncome.
            var julToDec = List.of(MonthPeriod.builder()
                    .from(YearMonth.parse("2026-07"))
                    .to(YearMonth.parse("2026-12"))
                    .build());
            var janToJun = List.of(MonthPeriod.builder()
                    .from(YearMonth.parse("2027-01"))
                    .to(YearMonth.parse("2027-06"))
                    .build());
            var children = List.of(
                    Child.builder()
                            .birthDate(LocalDate.parse("2016-05-10"))
                            .disabilityTaxCredit(true)
                            .eligible(julToDec)
                            .build(),
                    Child.builder()
                            .birthDate(LocalDate.parse("2015-05-10"))
                            .disabilityTaxCredit(true)
                            .eligible(julToDec)
                            .build(),
                    Child.builder()
                            .birthDate(LocalDate.parse("2014-05-10"))
                            .disabilityTaxCredit(true)
                            .eligible(julToDec)
                            .build(),
                    Child.builder()
                            .birthDate(LocalDate.parse("2017-05-10"))
                            .eligible(janToJun)
                            .build());
            var separation = List.of(MaritalStatusChange.builder()
                    .status(Status.SEPARATED)
                    .date(LocalDate.parse("2026-12-15"))
                    .build());

            // 1. Jan-Jun switches to CCB $10.00/mo + CDB $0/mo (AFNI $196,597): combined federal ($10) <= expected
            //    ($15), so excess is $0/mo and nothing more is paid.
            var belowExpected = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(196597))
                    .spouse(Spouse.builder().netIncome(Money.of(66250)).build())
                    .maritalStatusChanges(separation)
                    .province(Province.ON)
                    .children(children)
                    .build());
            assertThat(belowExpected.months().getFirst().monthly().childDisabilityBenefit())
                    .isEqualTo(Money.of(180));
            assertThat(belowExpected.annual().canadaChildBenefit()).isEqualTo(Money.ZERO);
            assertThat(belowExpected.annual().childDisabilityBenefit()).isEqualTo(Money.of(180));
            for (int i = 6; i < 12; i++) {
                assertThat(belowExpected.months().get(i).monthly().canadaChildBenefit())
                        .isEqualTo(Money.ZERO);
                assertThat(belowExpected.months().get(i).monthly().childDisabilityBenefit())
                        .isEqualTo(Money.ZERO);
            }

            // 2. Jan-Jun switches to CCB $25.00/mo + CDB $0/mo (AFNI $190,972): combined excess is $25 - $15 =
            //    $10.00/mo in CCB ($60 total across Jan-Jun), not $25.00/mo.
            var aboveExpected = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(190972))
                    .spouse(Spouse.builder().netIncome(Money.of(71875)).build())
                    .maritalStatusChanges(separation)
                    .province(Province.ON)
                    .children(children)
                    .build());
            assertThat(aboveExpected.months().getFirst().monthly().childDisabilityBenefit())
                    .isEqualTo(Money.of(180));
            assertThat(aboveExpected.annual().canadaChildBenefit()).isEqualTo(Money.of(60));
            assertThat(aboveExpected.annual().childDisabilityBenefit()).isEqualTo(Money.of(180));
            for (int i = 6; i < 12; i++) {
                assertThat(aboveExpected.months().get(i).monthly().canadaChildBenefit())
                        .isEqualTo(Money.of(10));
                assertThat(aboveExpected.months().get(i).monthly().childDisabilityBenefit())
                        .isEqualTo(Money.ZERO);
            }
        }

        @Test
        void maritalStatusChangesFollowSubsections5To8AndAdjustedVsNetIncome() {
            // Change before June 2026 (firstMonth < July 2026) is ignored for 2026 benefit year;
            // separation in Sept switches to recipient's netIncome (not adjustedIncome);
            // marriage in Dec switches to recipient's adjustedIncome + new spouse's adjustedIncome.
            var req = ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(40000))
                    .adjustedIncome(Money.of(35000))
                    .spouse(Spouse.builder()
                            .netIncome(Money.of(60000))
                            .adjustedIncome(Money.of(55000))
                            .build())
                    .maritalStatusChanges(List.of(
                            MaritalStatusChange.builder()
                                    .status(Status.WIDOWED)
                                    .date(LocalDate.parse("2026-03-10"))
                                    .build(),
                            MaritalStatusChange.builder()
                                    .status(Status.LIVING_COMMON_LAW)
                                    .date(LocalDate.parse("2026-04-10"))
                                    .spouse(Spouse.builder()
                                            .netIncome(Money.of(50000))
                                            .build())
                                    .build(),
                            MaritalStatusChange.builder()
                                    .status(Status.SEPARATED)
                                    .date(LocalDate.parse("2026-09-15"))
                                    .build(),
                            MaritalStatusChange.builder()
                                    .status(Status.MARRIED)
                                    .date(LocalDate.parse("2026-12-10"))
                                    .spouse(Spouse.builder()
                                            .netIncome(Money.of(80000))
                                            .adjustedIncome(Money.of(75000))
                                            .build())
                                    .build()))
                    .province(Province.ON)
                    .children(List.of(CHILD_6_TO_17))
                    .build();
            var resp = ChildBenefitsTestUtils.calculate(req);
            // Jul-Sep use base couple income (90k), Oct-Dec use own netIncome (40k -> higher), Jan-Jun use 35k+75k=110k
            // (lower)
            Money jul = resp.months().get(0).monthly().canadaChildBenefit();
            Money oct = resp.months().get(3).monthly().canadaChildBenefit();
            Money jan = resp.months().get(6).monthly().canadaChildBenefit();
            assertThat(oct).isGreaterThan(jul);
            assertThat(jul).isGreaterThan(jan);
        }

        @Test
        void childDeathDeemsSixMonthsCarriesDtcAndRespectsResidenceAndCutoff() {
            // 1. Child dies Aug 15, 2026 -> deemed Sep 2026 through Feb 2027 (6 months), stops in Mar 2027.
            //    DTC in 2026 carries into Jan-Feb 2027 under s. 122.62(12).
            var diedAug = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(20000))
                    .province(Province.ON)
                    .children(List.of(Child.builder()
                            .birthDate(LocalDate.parse("2016-05-10"))
                            .died(LocalDate.parse("2026-08-15"))
                            .disabilityTaxCreditYears(List.of(Y2026))
                            .build()))
                    .build());
            assertThat(diedAug.months().get(7).month()).isEqualTo(YearMonth.parse("2027-02"));
            assertThat(diedAug.months().get(7).children()).isEqualTo(1);
            assertThat(diedAug.months()
                            .get(7)
                            .monthly()
                            .childDisabilityBenefit()
                            .isPositive())
                    .isTrue();
            assertThat(diedAug.months().get(8).month()).isEqualTo(YearMonth.parse("2027-03"));
            assertThat(diedAug.months().get(8).children()).isEqualTo(0);

            // 2. Child died while recipient was non-resident -> theirsAtDeath overrides
            // eligibleImmediatelyBeforeDeath=true
            var abroadAtDeath = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(20000))
                    .province(Province.ON)
                    .leftCanada(LocalDate.parse("2026-07-10"))
                    .returnedToCanada(LocalDate.parse("2026-09-01"))
                    .children(List.of(Child.builder()
                            .birthDate(LocalDate.parse("2016-05-10"))
                            .died(LocalDate.parse("2026-08-15"))
                            .eligibleImmediatelyBeforeDeath(true)
                            .build()))
                    .build());
            assertThat(abroadAtDeath.months().get(3).children()).isEqualTo(0);

            // 3. Child died on or before deathsDeemedAfter (2024-12-31) -> never deemed
            var beforeCutoff = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(20000))
                    .province(Province.ON)
                    .children(List.of(Child.builder()
                            .birthDate(LocalDate.parse("2016-05-10"))
                            .died(LocalDate.parse("2024-12-31"))
                            .build()))
                    .build());
            assertThat(beforeCutoff.annual().canadaChildBenefit()).isEqualTo(Money.ZERO);

            // 4. Child turning 18 within the 6 deemed months stops being counted on 18th birthday month
            var turns18 = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(20000))
                    .province(Province.ON)
                    .children(List.of(Child.builder()
                            .birthDate(LocalDate.parse("2008-11-01"))
                            .died(LocalDate.parse("2026-08-15"))
                            .build()))
                    .build());
            assertThat(turns18.months().get(3).month()).isEqualTo(YearMonth.parse("2026-10"));
            assertThat(turns18.months().get(3).children()).isEqualTo(1);
            assertThat(turns18.months().get(4).month()).isEqualTo(YearMonth.parse("2026-11"));
            assertThat(turns18.months().get(4).children()).isEqualTo(0);

            // 5. Non-resident in deemed month before deathResidenceTestFrom (2025-09) -> still deemed federally, $0 OCB
            var nonResBeforeCutoff = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BenefitYear.starting(Year.of(2025)))
                    .netIncome(Money.of(20000))
                    .province(Province.ON)
                    .leftCanada(LocalDate.parse("2025-07-15"))
                    .children(List.of(Child.builder()
                            .birthDate(LocalDate.parse("2016-05-10"))
                            .died(LocalDate.parse("2025-06-15"))
                            .build()))
                    .build());
            assertThat(nonResBeforeCutoff.months().get(1).month()).isEqualTo(YearMonth.parse("2025-08"));
            assertThat(nonResBeforeCutoff.months().get(1).children()).isEqualTo(1);
            assertThat(nonResBeforeCutoff.months().get(1).monthly().provincialChildBenefit())
                    .isEqualTo(Money.ZERO);
        }

        @Test
        void ontarioSmallestYearAndRepaymentThresholdAndOverpaid() {
            // 1. Ontario smallestYear: tiny OCB (< $10/year) is zeroed across all months
            //    At 2026 OCB max ~$1,758, threshold ~$26,364, 8% rate -> zero around $48,339;
            //    just below phase-out gives < $10/yr -> zeroed!
            var tinyOcb = ChildBenefitsTestUtils.calculate(ChildBenefitRequest.builder()
                    .benefitYear(BY2026)
                    .netIncome(Money.of(48850))
                    .province(Province.ON)
                    .children(List.of(CHILD_6_TO_17))
                    .build());
            assertThat(tinyOcb.annual().provincialChildBenefit()).isEqualTo(Money.ZERO);

            // 2. Overpaid: OCB excess <= $2 -> repayable $0; > $2 -> exact excess; shortfall -> negative
            var withSmallOverpay = ChildBenefitsTestUtils.calculate(baseRequest()
                    .withRefunded(Refunded.builder()
                            .through(YearMonth.parse("2026-09"))
                            .canadaChildBenefit(Money.of(2000))
                            .childDisabilityBenefit(Money.of(100))
                            .provincialChildBenefit(
                                    ChildBenefitsTestUtils.calculate(baseRequest()).months().subList(0, 3).stream()
                                            .map(m -> m.monthly().provincialChildBenefit())
                                            .collect(Money.summing())
                                            .plus(Money.of("1.50")))
                            .build()));
            assertThat(withSmallOverpay.findOverpaid()).isPresent();
            assertThat(withSmallOverpay.findOverpaid().get().provincialChildBenefit())
                    .isEqualTo(Money.ZERO);
            assertThat(withSmallOverpay.findOverpaid().get().childDisabilityBenefit())
                    .isEqualTo(Money.of(100));

            var withLargeOverpay = ChildBenefitsTestUtils.calculate(baseRequest()
                    .withRefunded(Refunded.builder()
                            .through(YearMonth.parse("2026-09"))
                            .canadaChildBenefit(Money.of(2000))
                            .childDisabilityBenefit(Money.ZERO)
                            .provincialChildBenefit(Money.of(1000))
                            .build()));
            assertThat(withLargeOverpay
                            .findOverpaid()
                            .get()
                            .provincialChildBenefit()
                            .isPositive())
                    .isTrue();

            var withShortfall = ChildBenefitsTestUtils.calculate(baseRequest()
                    .withRefunded(Refunded.builder()
                            .through(YearMonth.parse("2026-09"))
                            .canadaChildBenefit(Money.ZERO)
                            .childDisabilityBenefit(Money.ZERO)
                            .provincialChildBenefit(Money.ZERO)
                            .build()));
            assertThat(withShortfall
                            .findOverpaid()
                            .get()
                            .provincialChildBenefit()
                            .isNegative())
                    .isTrue();
        }

        @Test
        void childBenefitRulesQualifiedDependantAndCountedMonths() {
            var living = ChildBenefitsTestUtils.RULES.qualifiedDependantMonths(LocalDate.parse("2020-05-10"));
            assertThat(living.getFrom()).isEqualTo(YearMonth.parse("2020-06"));
            assertThat(living.findTo()).contains(YearMonth.parse("2038-05"));

            // Died before cutoff in birth month -> never a qualified dependant
            var diedAtBirthBeforeCutoff = ChildBenefitsTestUtils.RULES.qualifiedDependantMonths(
                    LocalDate.parse("2020-05-10"), LocalDate.parse("2020-05-12"));
            assertThat(diedAtBirthBeforeCutoff).isEmpty();

            // Died after cutoff in birth month -> deemed for 6 months after death
            var diedAtBirthAfterCutoff = ChildBenefitsTestUtils.RULES.qualifiedDependantMonths(
                    LocalDate.parse("2026-05-10"), LocalDate.parse("2026-05-12"));
            assertThat(diedAtBirthAfterCutoff).isPresent();
            assertThat(diedAtBirthAfterCutoff.get().getFrom()).isEqualTo(YearMonth.parse("2026-06"));
            assertThat(diedAtBirthAfterCutoff.get().findTo()).contains(YearMonth.parse("2026-11"));

            // countedMonths respects residence
            var residentReq = ChildBenefitRequest.builder()
                    .netIncome(Money.ZERO)
                    .leftCanada(LocalDate.parse("2026-06-15"))
                    .returnedToCanada(LocalDate.parse("2026-08-15"))
                    .build();
            var months = ChildBenefitsTestUtils.RULES.countedMonths(
                    residentReq,
                    Child.builder()
                            .birthDate(LocalDate.parse("2026-05-10"))
                            .died(LocalDate.parse("2026-05-12"))
                            .build());
            assertThat(months).doesNotContain(YearMonth.parse("2026-07"), YearMonth.parse("2026-08"));
            assertThat(months).contains(YearMonth.parse("2026-06"), YearMonth.parse("2026-09"));
        }
    }

    @Nested
    class NormalizationAndValidation {

        @Test
        void normalizerDefaultsBenefitYearAndChildDefaults() {
            var noYear = ChildBenefitRequest.builder()
                    .netIncome(Money.ZERO)
                    .children(List.of(CHILD_6_TO_17.withDied(LocalDate.parse("2026-08-10"))))
                    .build();
            var norm = ChildBenefitsTestUtils.NORMALIZER.normalize(noYear);
            // Clock is 2026-06-01 -> benefit year 2025 (July 2025 - June 2026)
            assertThat(norm.getBenefitYear()).isEqualTo(BenefitYear.starting(Year.of(2025)));
            assertThat(norm.getChildren().getFirst().findEligibleImmediatelyBeforeDeath())
                    .contains(true);

            // Child.withDefaults leaves eligibleImmediatelyBeforeDeath unset when an eligible run is missing from
            var badRun = CHILD_6_TO_17
                    .withDied(LocalDate.parse("2026-08-10"))
                    .withEligible(Arrays.asList(null, MonthPeriod.builder().build()));
            assertThat(badRun.withDefaults().findEligibleImmediatelyBeforeDeath())
                    .isEmpty();
            assertThatThrownBy(() -> badRun.wasEligibleImmediatelyBeforeDeath())
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> ChildBenefitRequest.builder()
                            .netIncome(Money.ZERO)
                            .build()
                            .getBenefitYear())
                    .isInstanceOf(IllegalStateException.class);
        }

        private static Set<ValidationError> errors(ChildBenefitRequest request) {
            try {
                ChildBenefitsTestUtils.NORMALIZER.normalize(request);
                return Set.of();
            } catch (InvalidRequestException e) {
                return e.getErrors();
            }
        }

        private static ValidationError error(String field, String message) {
            return ValidationError.of(field, message);
        }

        @Test
        void refusesInvalidRequestsWithExactFieldAndMessage() {
            var base = baseRequest();
            var spouse = Spouse.builder().netIncome(Money.of(10000)).build();

            // Year before first stored table
            assertThat(errors(base.withBenefitYear(BenefitYear.starting(Year.of(2024)))))
                    .containsExactly(
                            error("benefitYear", "must be 2025 or later: no earlier year's figures are stored"));

            // Field bounds and child constraints
            assertThat(errors(ChildBenefitRequest.builder()
                            .benefitYear(BY2026)
                            .netIncome(Money.of(-1))
                            .inflationRate(Rate.of("0.5"))
                            .children(List.of(
                                    Child.builder().build(),
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2020-05-10"))
                                            .died(LocalDate.parse("2020-05-09"))
                                            .build(),
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2021-02-03"))
                                            .eligibleImmediatelyBeforeDeath(true)
                                            .build(),
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2021-02-03"))
                                            .disabilityTaxCredit(true)
                                            .disabilityTaxCreditYears(List.of(Y2026))
                                            .build(),
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2021-02-03"))
                                            .died(LocalDate.parse("2026-08-01"))
                                            .disabilityTaxCreditYears(List.of(Y2026, Year.of(2027)))
                                            .build()))
                            .build()))
                    .containsExactlyInAnyOrder(
                            error("children[0].birthDate", "must not be null"),
                            error("inflationRate", "must be less than or equal to 0.2"),
                            error("children[1].died", "must not be before the birth date"),
                            error("netIncome", "must be greater than or equal to 0"),
                            error("children[2].eligibleImmediatelyBeforeDeath", "must be left out without died"),
                            error("children[3].disabilityTaxCreditYears", "must be left out with disabilityTaxCredit"),
                            error("children[4].disabilityTaxCreditYears", "must not be after the year of died"));

            // Eligible months period order
            assertThat(errors(base.withChildren(List.of(CHILD_6_TO_17.withEligible(List.of(
                            ChildBenefitsTestUtils.months("2026-07", "2026-09"),
                            ChildBenefitsTestUtils.months("2027-03", "2027-01"),
                            ChildBenefitsTestUtils.monthsFrom("2027-02")))))))
                    .containsExactly(error("children[0].eligible[1].to", "must not be before from"));

            // Shared custody overlap, reversed bounds, and outside eligible months
            assertThat(errors(base.withChildren(List.of(
                            CHILD_6_TO_17.withSharedCustody(List.of(
                                    ChildBenefitsTestUtils.months("2026-09", "2027-03"),
                                    ChildBenefitsTestUtils.monthsFrom("2027-02"))),
                            Child.builder()
                                    .birthDate(LocalDate.parse("2018-02-20"))
                                    .sharedCustody(List.of(ChildBenefitsTestUtils.months("2027-03", "2027-01")))
                                    .build(),
                            Child.builder()
                                    .birthDate(LocalDate.parse("2019-01-15"))
                                    .eligible(List.of(ChildBenefitsTestUtils.months("2026-07", "2026-12")))
                                    .sharedCustody(List.of(
                                            ChildBenefitsTestUtils.months("2026-08", "2026-10"),
                                            ChildBenefitsTestUtils.monthsFrom("2026-11")))
                                    .build()))))
                    .containsExactlyInAnyOrder(
                            error("children[0].sharedCustody[1].from", "must be after the period before it ends"),
                            error("children[1].sharedCustody[0].to", "must not be before from"),
                            error("children[2].sharedCustody[1]", "must be within the eligible months"));

            // Marital status changes
            assertThat(errors(base.withNetIncome(Money.of(50000))
                            .withSpouse(spouse)
                            .withMaritalStatusChanges(List.of(
                                    MaritalStatusChange.builder()
                                            .status(Status.MARRIED)
                                            .date(LocalDate.parse("2026-08-01"))
                                            .spouse(Spouse.builder()
                                                    .netIncome(Money.of(20000))
                                                    .build())
                                            .build(),
                                    MaritalStatusChange.builder()
                                            .status(Status.SEPARATED)
                                            .date(LocalDate.parse("2025-12-01"))
                                            .build(),
                                    MaritalStatusChange.builder()
                                            .status(Status.WIDOWED)
                                            .date(LocalDate.parse("2026-09-01"))
                                            .spouse(Spouse.builder()
                                                    .netIncome(Money.of(1))
                                                    .build())
                                            .build(),
                                    MaritalStatusChange.builder()
                                            .status(Status.LIVING_COMMON_LAW)
                                            .date(LocalDate.parse("2026-08-15"))
                                            .build()))))
                    .containsExactlyInAnyOrder(
                            error(
                                    "maritalStatusChanges[0].status",
                                    "must be SEPARATED or WIDOWED while living with a spouse"),
                            error(
                                    "maritalStatusChanges[1].date",
                                    "must be after the base year, 2025: its last day's spouse is the spouse"),
                            error(
                                    "maritalStatusChanges[2].spouse",
                                    "must be left out but for a marriage or a common-law partnership"),
                            error(
                                    "maritalStatusChanges[2].status",
                                    "must be MARRIED or LIVING_COMMON_LAW while not living with a spouse"),
                            error("maritalStatusChanges[3].date", "must not be before the change before it"),
                            error(
                                    "maritalStatusChanges[3].spouse",
                                    "must be given for a marriage or a common-law partnership"));

            // Refunded through outside benefit year
            assertThat(errors(base.withRefunded(Refunded.builder()
                            .through(YearMonth.parse("2027-07"))
                            .canadaChildBenefit(Money.of(500))
                            .build())))
                    .containsExactly(
                            error("refunded.through", "must be a month of the benefit year, 2026-07 to 2027-06"));

            // Residence return on/before departure and return without departure
            assertThat(errors(base.withLeftCanada(LocalDate.parse("2026-10-15"))
                            .withReturnedToCanada(LocalDate.parse("2026-10-15"))))
                    .containsExactly(error("returnedToCanada", "must be after leftCanada"));
            assertThat(errors(base.withReturnedToCanada(LocalDate.parse("2026-10-15"))))
                    .containsExactly(error("returnedToCanada", "must be left out without leftCanada"));
        }

        @Test
        void rejectsInvalidRequestsAcrossAllValidators() {
            var base = baseRequest();
            var spouse = Spouse.builder().netIncome(Money.of(10000)).build();

            // 1. CohabitingStatusChanges: on/before base year end, out of order, invalid status transitions, spouse
            // mismatch
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(
                            base.withMaritalStatusChanges(List.of(MaritalStatusChange.builder()
                                    .status(Status.MARRIED)
                                    .date(LocalDate.parse("2025-12-31"))
                                    .spouse(spouse)
                                    .build()))))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(base.withMaritalStatusChanges(List.of(
                            MaritalStatusChange.builder()
                                    .status(Status.MARRIED)
                                    .date(LocalDate.parse("2026-05-10"))
                                    .spouse(spouse)
                                    .build(),
                            MaritalStatusChange.builder()
                                    .status(Status.SEPARATED)
                                    .date(LocalDate.parse("2026-04-10"))
                                    .build()))))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(base.withSpouse(spouse)
                            .withMaritalStatusChanges(List.of(MaritalStatusChange.builder()
                                    .status(Status.MARRIED)
                                    .date(LocalDate.parse("2026-05-10"))
                                    .build()))))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(
                            base.withMaritalStatusChanges(List.of(MaritalStatusChange.builder()
                                    .status(Status.SEPARATED)
                                    .date(LocalDate.parse("2026-05-10"))
                                    .spouse(spouse)
                                    .build()))))
                    .isInstanceOf(InvalidRequestException.class);

            // 2. DisabilityTaxCreditGivenOnce
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(base.withChildren(List.of(
                            CHILD_6_TO_17.withDisabilityTaxCredit(true).withDisabilityTaxCreditYears(List.of(Y2026))))))
                    .isInstanceOf(InvalidRequestException.class);

            // 3. DisabilityTaxCreditYearsNotAfterDeath
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(base.withChildren(List.of(CHILD_6_TO_17
                            .withDied(LocalDate.parse("2026-08-10"))
                            .withDisabilityTaxCreditYears(List.of(Year.of(2027)))))))
                    .isInstanceOf(InvalidRequestException.class);

            // 4. GivenWithDeath
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(
                            base.withChildren(List.of(CHILD_6_TO_17.withEligibleImmediatelyBeforeDeath(true)))))
                    .isInstanceOf(InvalidRequestException.class);

            // 5. RefundedInBenefitYear (before July and after June)
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(base.withRefunded(Refunded.builder()
                            .through(YearMonth.parse("2026-06"))
                            .canadaChildBenefit(Money.ZERO)
                            .childDisabilityBenefit(Money.ZERO)
                            .provincialChildBenefit(Money.ZERO)
                            .build())))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(base.withRefunded(Refunded.builder()
                            .through(YearMonth.parse("2027-07"))
                            .canadaChildBenefit(Money.ZERO)
                            .childDisabilityBenefit(Money.ZERO)
                            .provincialChildBenefit(Money.ZERO)
                            .build())))
                    .isInstanceOf(InvalidRequestException.class);

            // 6. ReturnedAfterLeaving (without leftCanada, and on/before leftCanada)
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(
                            base.withReturnedToCanada(LocalDate.parse("2026-08-01"))))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> ChildBenefitsTestUtils.NORMALIZER.normalize(
                            base.withLeftCanada(LocalDate.parse("2026-08-01"))
                                    .withReturnedToCanada(LocalDate.parse("2026-08-01"))))
                    .isInstanceOf(InvalidRequestException.class);
        }

        @Test
        void validatorNullGuardsReturnTrue() {
            var ctx = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);
            assertThat(new CohabitingStatusChanges.Validator().isValid(null, ctx))
                    .isTrue();
            assertThat(new CohabitingStatusChanges.Validator()
                            .isValid(
                                    ChildBenefitRequest.builder()
                                            .netIncome(Money.ZERO)
                                            .build()
                                            .withMaritalStatusChanges(null),
                                    ctx))
                    .isTrue();
            assertThat(new CohabitingStatusChanges.Validator()
                            .isValid(
                                    ChildBenefitRequest.builder()
                                            .netIncome(Money.ZERO)
                                            .build()
                                            .withMaritalStatusChanges(Arrays.asList(
                                                    null,
                                                    MaritalStatusChange.builder()
                                                            .build())),
                                    ctx))
                    .isTrue();

            assertThat(new DisabilityTaxCreditGivenOnce.Validator().isValid(null, ctx))
                    .isTrue();
            assertThat(new DisabilityTaxCreditGivenOnce.Validator()
                            .isValid(
                                    CHILD_6_TO_17.withDisabilityTaxCredit(true).withDisabilityTaxCreditYears(null),
                                    ctx))
                    .isTrue();

            assertThat(new DisabilityTaxCreditYearsNotAfterDeath.Validator().isValid(null, ctx))
                    .isTrue();
            assertThat(new DisabilityTaxCreditYearsNotAfterDeath.Validator()
                            .isValid(CHILD_6_TO_17.withDisabilityTaxCreditYears(null), ctx))
                    .isTrue();
            assertThat(new DisabilityTaxCreditYearsNotAfterDeath.Validator()
                            .isValid(
                                    CHILD_6_TO_17
                                            .withDied(LocalDate.parse("2026-08-10"))
                                            .withDisabilityTaxCreditYears(Arrays.asList(null, Y2026)),
                                    ctx))
                    .isTrue();

            assertThat(new GivenWithDeath.Validator().isValid(null, ctx)).isTrue();

            assertThat(new RefundedInBenefitYear.Validator().isValid(null, ctx)).isTrue();
            assertThat(new RefundedInBenefitYear.Validator()
                            .isValid(
                                    ChildBenefitRequest.builder()
                                            .netIncome(Money.ZERO)
                                            .build(),
                                    ctx))
                    .isTrue();
            assertThat(new RefundedInBenefitYear.Validator()
                            .isValid(
                                    baseRequest()
                                            .withRefunded(Refunded.builder().build()),
                                    ctx))
                    .isTrue();

            assertThat(new ReturnedAfterLeaving.Validator().isValid(null, ctx)).isTrue();

            // Normalizer handles null children list and null child element without throwing NPE before validation
            var normNullChildren = new DefaultChildBenefitNormalizer(
                            mock(jakarta.validation.Validator.class), ChildBenefitsTestUtils.CLOCK)
                    .complete(ChildBenefitRequest.builder()
                            .benefitYear(BY2026)
                            .netIncome(Money.ZERO)
                            .build()
                            .withChildren(null));
            assertThat(normNullChildren.getChildren()).isNull();
            var normNullElem = new DefaultChildBenefitNormalizer(
                            mock(jakarta.validation.Validator.class), ChildBenefitsTestUtils.CLOCK)
                    .complete(ChildBenefitRequest.builder()
                            .benefitYear(BY2026)
                            .netIncome(Money.ZERO)
                            .build()
                            .withChildren(Arrays.asList((Child) null)));
            assertThat(normNullElem.getChildren()).containsExactly((Child) null);
        }
    }
}
