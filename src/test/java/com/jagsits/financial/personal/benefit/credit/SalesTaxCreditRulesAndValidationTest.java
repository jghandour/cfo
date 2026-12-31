package com.jagsits.financial.personal.benefit.credit;

import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Child;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Payments;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.ProvincialResidence;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Refunded;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Residence;
import jakarta.validation.ConstraintValidatorContext;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Unit, boundary, statutory-rule, and validation tests for {@link SalesTaxCreditCalculator} and
 * {@link OntarioSalesTaxCredit}.
 */
class SalesTaxCreditRulesAndValidationTest implements WithAssertions {

    private static final Year Y2025 = Year.of(2025);
    private static final Year Y2026 = Year.of(2026);
    private static final BenefitYear BY2025 = BenefitYear.starting(Y2025);
    private static final BenefitYear BY2026 = BenefitYear.starting(Y2026);

    private static Person adult(Money netIncome) {
        return Person.builder()
                .birthDate(LocalDate.parse("1990-05-10"))
                .netIncome(netIncome)
                .province(Province.ON)
                .build();
    }

    private static Person senior(Money netIncome) {
        return Person.builder()
                .birthDate(LocalDate.parse("1955-05-10"))
                .netIncome(netIncome)
                .province(Province.ON)
                .build();
    }

    private static Residence ontarioRent(Money rent, OntarioResidence ontario) {
        return Residence.builder().rent(rent).provincial(ontario).build();
    }

    @Nested
    class FederalAndPaymentRules {

        @Test
        void january2026AdditionalPaymentSharedCustodyAndPostIncreaseYear() {
            // 1. 2025 benefit year has the January 2026 additional payment (s. 122.5(3.004));
            //    with a shared-custody child it also exercises s. 122.5(3.05).
            var sharedChild = Child.builder()
                    .birthDate(LocalDate.parse("2018-03-10"))
                    .sharedCustody(List.of(MonthPeriod.builder()
                            .from(YearMonth.parse("2025-07"))
                            .build()))
                    .build();
            var shared2025 = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2025)
                    .individual(adult(Money.of(25000)).withChildren(List.of(sharedChild)))
                    .build());
            assertThat(shared2025.paid().groceriesAndEssentials().isPositive()).isTrue();

            // 2. Spouse designated claims federal in 2025 -> individual's additional payment is $0
            var spouseDesignated2025 = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2025)
                    .individual(adult(Money.of(20000)))
                    .spouse(adult(Money.of(20000)))
                    .spouseDesignated(true)
                    .build());
            assertThat(spouseDesignated2025.paid().groceriesAndEssentials()).isEqualTo(Money.ZERO);

            // 3. Benefit year after increase.lastYear (2032) -> withoutIncrease() and projected senior threshold via
            // GIS/OAS
            var projectedSenior = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BenefitYear.starting(Year.of(2032)))
                    .inflationRate(Rate.of("0.02"))
                    .individual(senior(Money.of(30000)))
                    .spouse(senior(Money.of(10000)))
                    .build());
            assertThat(projectedSenior.paid().provincialBenefit().isPositive()).isTrue();
            assertThat(SalesTaxCreditsTestUtils.CALCULATOR.tablesUsed(Year.of(2032)))
                    .isNotEqualTo(TablesUsed.NONE);
            assertThat(SalesTaxCreditsTestUtils.CALCULATOR.tablesUsed(Y2026)).isNotEqualTo(TablesUsed.NONE);
        }

        @Test
        void smallQuarterlyAdvanceMonthWindowOverpaidAndChildLifeEvents() {
            // 1. Small quarterly GST/groceries (< $50/quarter) paid in July lump sum, plus month window + refunded
            // overpaid
            var smallQuarter = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .firstMonth(YearMonth.parse("2026-07"))
                    .lastMonth(YearMonth.parse("2027-06"))
                    .individual(adult(Money.of(52000)))
                    .refunded(Refunded.builder()
                            .groceriesAndEssentials(Money.of(500))
                            .provincialBenefit(Money.of("1.50"))
                            .build())
                    .build());
            assertThat(smallQuarter.findOverpaid()).isPresent();
            assertThat(smallQuarter
                            .findOverpaid()
                            .get()
                            .groceriesAndEssentials()
                            .isPositive())
                    .isTrue();
            // <= $2 provincial excess is forgiven under s. 103.15(2)
            assertThat(smallQuarter.findOverpaid().get().provincialBenefit()).isEqualTo(Money.ZERO);

            // Large provincial excess (> $2) is repayable; shortfall is negative
            var largeExcess = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(52000)))
                    .refunded(Refunded.builder()
                            .groceriesAndEssentials(Money.ZERO)
                            .provincialBenefit(Money.of(200))
                            .build())
                    .build());
            assertThat(largeExcess.findOverpaid().get().provincialBenefit()).isEqualTo(Money.of(200));

            // 2. Under-19 recipient eligible via marriedOrParentSince, child born mid-year, child died mid-year
            var youngParent = Person.builder()
                    .birthDate(LocalDate.parse("2009-05-10"))
                    .marriedOrParentSince(LocalDate.parse("2026-08-15"))
                    .netIncome(Money.of(10000))
                    .province(Province.ON)
                    .children(List.of(
                            Child.builder()
                                    .birthDate(LocalDate.parse("2026-08-15"))
                                    .build(),
                            Child.builder()
                                    .birthDate(LocalDate.parse("2024-01-10"))
                                    .died(LocalDate.parse("2026-09-15"))
                                    .build()))
                    .build();
            var youngResp = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(youngParent)
                    .build());
            assertThat(youngResp.paid().groceriesAndEssentials().isPositive()).isTrue();
        }
    }

    @Nested
    class OntarioTrilliumAndResidenceRules {

        @Test
        void singlePaymentRevocationMinimumPaymentAndNilThreshold() {
            // 1. Annual OTB > $500 with singlePayment=true -> paid at once in June 2027
            var singlePay = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withSinglePayment(true)
                            .withResidence(ontarioRent(
                                    Money.of(12000), OntarioResidence.builder().build())))
                    .build());
            assertThat(singlePay.months().get(11).provincialBenefit().paid().isPositive())
                    .isTrue();
            assertThat(singlePay.months().getFirst().provincialBenefit().paid()).isEqualTo(Money.ZERO);

            // 2. singlePayment revoked when recipient dies or leaves Canada during benefit year -> paid monthly
            var revokedByDeath = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withSinglePayment(true)
                            .withDied(LocalDate.parse("2026-11-10"))
                            .withResidence(ontarioRent(
                                    Money.of(12000), OntarioResidence.builder().build())))
                    .build());
            assertThat(revokedByDeath
                            .months()
                            .getFirst()
                            .provincialBenefit()
                            .paid()
                            .isPositive())
                    .isTrue();

            var revokedByDeparture = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withSinglePayment(true)
                            .withLeftCanada(LocalDate.parse("2026-11-10"))
                            .withResidence(ontarioRent(
                                    Money.of(12000), OntarioResidence.builder().build())))
                    .build());
            assertThat(revokedByDeparture
                            .months()
                            .getFirst()
                            .provincialBenefit()
                            .paid()
                            .isPositive())
                    .isTrue();

            // 3. Annual OTB between $2 and $10 -> bumped to $10 minimum single payment; <= $2 -> nil
            //    Single 2026 OSTC max $378, threshold $29,023, 4% reduction -> zero at $38,473.
            //    At $38,350 -> ~$4.92 -> bumped to $10; at $38,450 -> ~$0.92 -> $0.
            var minTen = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(38350)))
                    .build());
            assertThat(minTen.paid().provincialBenefit()).isEqualTo(Money.of(10));

            var nilSmall = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(38450)))
                    .build());
            assertThat(nilSmall.paid().provincialBenefit()).isEqualTo(Money.ZERO);
        }

        @Test
        void coupleDesignationSeniorGrantContinuityOccupancyAndNorthernCredits() {
            // 1. Senior spouse + non-senior individual -> Ontario designates spouse;
            //    individual receives seniorHomeownersGrantForBaseYear -> individual designated for residence credits.
            var mixedAge = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(20000))
                            .withResidence(ontarioRent(
                                    Money.of(10000),
                                    OntarioResidence.builder()
                                            .seniorHomeownersGrantForBaseYear(true)
                                            .northern(true)
                                            .leftNorth(LocalDate.parse("2026-10-15"))
                                            .build())))
                    .spouse(senior(Money.of(10000))
                            .withResidence(Residence.builder()
                                    .propertyTax(Money.of(2000))
                                    .heldAtYearEnd(false)
                                    .provincial(OntarioResidence.builder()
                                            .reserveEnergyCosts(Money.of(500))
                                            .build())
                                    .build()))
                    .build());
            assertThat(mixedAge.paid().provincialBenefit().isPositive()).isTrue();

            // 2. Spouse has seniorHomeownersGrantForBaseYear -> spouse designated; also exercises
            // spouseClaimsResidenceCredits
            var spouseGrant = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(senior(Money.of(15000)))
                    .spouse(senior(Money.of(15000))
                            .withResidence(Residence.builder()
                                    .propertyTax(Money.of(3000))
                                    .provincial(OntarioResidence.builder()
                                            .seniorHomeownersGrantForBaseYear(true)
                                            .seniorHomeownersGrant(Money.of(500))
                                            .longTermCare(Money.of(4000))
                                            .northern(true)
                                            .build())
                                    .build()))
                    .spouseDesignated(true)
                    .spouseClaimsResidenceCredits(true)
                    .build());
            assertThat(spouseGrant.paid().provincialBenefit()).isEqualTo(Money.ZERO);

            // 3. Individual dies after base year with surviving spouse -> s. 103.14 continuity keeps OTB alive
            var continuesAfterDeath = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(senior(Money.of(15000))
                            .withDied(LocalDate.parse("2026-08-15"))
                            .withResidence(ontarioRent(
                                    Money.of(12000), OntarioResidence.builder().build())))
                    .spouse(adult(Money.of(10000)))
                    .build());
            assertThat(continuesAfterDeath.paid().provincialBenefit().isPositive())
                    .isTrue();

            // 4. Couple married mid-base-year (baseYearMonthsRelated = 6) with paidWhileRelated + studentResidence +
            // northern LTC/reserve
            var midYearUnion = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .cohabitingFrom(LocalDate.parse("2025-07-01"))
                    .individual(adult(Money.of(15000))
                            .withResidence(Residence.builder()
                                    .rent(Money.of(6000))
                                    .paidWhileRelated(Payments.builder()
                                            .rent(Money.of(3000))
                                            .build())
                                    .provincial(OntarioResidence.builder()
                                            .northern(true)
                                            .studentResidence(true)
                                            .build())
                                    .build()))
                    .spouse(adult(Money.of(10000))
                            .withResidence(Residence.builder()
                                    .propertyTax(Money.of(2000))
                                    .paidWhileRelated(Payments.builder()
                                            .propertyTax(Money.of(1000))
                                            .build())
                                    .provincial(OntarioResidence.builder()
                                            .reserveEnergyCosts(Money.of(800))
                                            .longTermCare(Money.of(2000))
                                            .northern(true)
                                            .build())
                                    .build()))
                    .build());
            assertThat(midYearUnion.paid().provincialBenefit().isPositive()).isTrue();

            // 5. Fallback to other spouse when designated spouse is non-resident / ineligible, plus shared-only single
            // parent
            var fallback = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withResidence(ontarioRent(
                                    Money.of(8000), OntarioResidence.builder().build())))
                    .spouse(adult(Money.of(10000)).withLeftCanada(LocalDate.parse("2026-01-01")))
                    .spouseDesignated(true)
                    .spouseClaimsResidenceCredits(true)
                    .build());
            assertThat(fallback.paid().provincialBenefit().isPositive()).isTrue();

            var northernLtcOnly = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withResidence(Residence.builder()
                                    .provincial(OntarioResidence.builder()
                                            .northern(true)
                                            .longTermCare(Money.of(5000))
                                            .build())
                                    .build()))
                    .build());
            assertThat(northernLtcOnly.paid().provincialBenefit().isPositive()).isTrue();

            var northernReserveOnly = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withResidence(Residence.builder()
                                    .provincial(OntarioResidence.builder()
                                            .northern(true)
                                            .reserveEnergyCosts(Money.of(1000))
                                            .build())
                                    .build()))
                    .build());
            assertThat(northernReserveOnly.paid().provincialBenefit().isPositive())
                    .isTrue();

            // Individual has no residence, inherits spouse's residence (with spouse's LTC zeroed)
            var inheritedResidence = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000)))
                    .spouse(adult(Money.of(10000))
                            .withResidence(Residence.builder()
                                    .rent(Money.of(10000))
                                    .provincial(OntarioResidence.builder()
                                            .longTermCare(Money.of(5000))
                                            .build())
                                    .build()))
                    .build());
            assertThat(inheritedResidence.paid().provincialBenefit().isPositive())
                    .isTrue();
        }
    }

    @Nested
    class NormalizationAndValidation {

        @Test
        void normalizerDefaultsBenefitYearProvinceAdjustedIncomeAndEligibleDependants() {
            var req = SalesTaxCreditsRequest.builder()
                    .individual(adult(Money.of(20000))
                            .withChildren(List.of(
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2020-01-01"))
                                            .build(),
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2026-03-01"))
                                            .build(),
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2018-01-01"))
                                            .eligibleDependant(false)
                                            .build())))
                    .spouse(adult(Money.of(10000))
                            .withBaseYearProvince(Province.ON)
                            .withAdjustedIncome(Money.of(9000)))
                    .build();
            var norm = SalesTaxCreditsTestUtils.NORMALIZER.normalize(req);
            // Clock is 2026-06-01 -> benefit year 2025 (base year 2024)
            assertThat(norm.getBenefitYear()).isEqualTo(BY2025);
            assertThat(norm.getIndividual().getBaseYearProvince()).isEqualTo(Province.ON);
            assertThat(norm.getIndividual().getAdjustedIncome()).isEqualTo(Money.of(20000));
            assertThat(norm.getIndividual().getChildren().get(0).isEligibleDependant())
                    .isTrue();
            assertThat(norm.getIndividual().getChildren().get(1).isEligibleDependant())
                    .isFalse();
            assertThat(norm.getIndividual().getChildren().get(2).isEligibleDependant())
                    .isFalse();

            // Null guards inside DefaultSalesTaxCreditNormalizer.complete
            var rawNorm = new DefaultSalesTaxCreditNormalizer(
                    mock(jakarta.validation.Validator.class), SalesTaxCreditsTestUtils.CLOCK);
            assertThat(rawNorm.complete(SalesTaxCreditsRequest.builder().build())
                            .getIndividual())
                    .isNull();
            var partialPerson = Person.builder()
                    .birthDate(LocalDate.parse("1990-01-01"))
                    .build()
                    .withProvince(null)
                    .withNetIncome(null)
                    .withChildren(null);
            assertThat(rawNorm.complete(SalesTaxCreditsRequest.builder()
                                    .benefitYear(BY2026)
                                    .individual(partialPerson)
                                    .build())
                            .getIndividual()
                            .getChildren())
                    .isNull();
            var nullChildElem = adult(Money.ZERO)
                    .withChildren(Arrays.asList(null, Child.builder().build()));
            assertThat(rawNorm.complete(SalesTaxCreditsRequest.builder()
                                    .benefitYear(BY2026)
                                    .individual(nullChildElem)
                                    .build())
                            .getIndividual()
                            .getChildren())
                    .hasSize(2);
        }

        @Test
        void rejectsInvalidRequestsAcrossAllValidators() {
            // 1. PaidWhileRelatedGiven: married mid-base-year with rent/tax but missing paidWhileRelated
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(SalesTaxCreditsRequest.builder()
                            .benefitYear(BY2026)
                            .cohabitingFrom(LocalDate.parse("2025-07-01"))
                            .individual(adult(Money.of(20000))
                                    .withResidence(Residence.builder()
                                            .rent(Money.of(6000))
                                            .build()))
                            .spouse(adult(Money.of(10000))
                                    .withResidence(Residence.builder()
                                            .propertyTax(Money.of(2000))
                                            .build()))
                            .build()))
                    .isInstanceOf(InvalidRequestException.class);

            // 2. ResidenceInProvince: provincial residence with null province is ignored (only ON exists)
            var otherProv = mock(ProvincialResidence.class);
            when(otherProv.province()).thenReturn(null);
            assertThat(new ResidenceInProvince.Validator()
                            .isValid(
                                    adult(Money.of(20000))
                                            .withResidence(Residence.builder()
                                                    .provincial(otherProv)
                                                    .build()),
                                    mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS)))
                    .isTrue();

            // 3. UnionNotAfterDeath: cohabitingFrom after individual.died and/or spouse.died
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(SalesTaxCreditsRequest.builder()
                            .benefitYear(BY2026)
                            .cohabitingFrom(LocalDate.parse("2025-06-01"))
                            .individual(adult(Money.of(20000)).withDied(LocalDate.parse("2025-05-01")))
                            .spouse(adult(Money.of(10000)).withDied(LocalDate.parse("2025-05-15")))
                            .build()))
                    .isInstanceOf(InvalidRequestException.class);

            // 4. ValidMonths: firstMonth outside, lastMonth outside, lastMonth before firstMonth
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(SalesTaxCreditsRequest.builder()
                            .benefitYear(BY2026)
                            .firstMonth(YearMonth.parse("2026-06"))
                            .lastMonth(YearMonth.parse("2027-07"))
                            .individual(adult(Money.of(20000)))
                            .build()))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(SalesTaxCreditsRequest.builder()
                            .benefitYear(BY2026)
                            .firstMonth(YearMonth.parse("2026-10"))
                            .lastMonth(YearMonth.parse("2026-09"))
                            .individual(adult(Money.of(20000)))
                            .build()))
                    .isInstanceOf(InvalidRequestException.class);

            // 5. ReturnedAfterLeaving: returnedToCanada on/before leftCanada, or without leftCanada
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(SalesTaxCreditsRequest.builder()
                            .benefitYear(BY2026)
                            .individual(adult(Money.of(20000))
                                    .withLeftCanada(LocalDate.parse("2025-06-01"))
                                    .withReturnedToCanada(LocalDate.parse("2025-06-01")))
                            .build()))
                    .isInstanceOf(InvalidRequestException.class)
                    .satisfies(e -> assertThat(((InvalidRequestException) e).getErrors())
                            .containsExactly(
                                    ValidationError.of("individual.returnedToCanada", "must be after leftCanada")));
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(SalesTaxCreditsRequest.builder()
                            .benefitYear(BY2026)
                            .individual(adult(Money.of(20000)))
                            .spouse(adult(Money.of(10000)).withReturnedToCanada(LocalDate.parse("2025-12-31")))
                            .build()))
                    .isInstanceOf(InvalidRequestException.class)
                    .satisfies(e -> assertThat(((InvalidRequestException) e).getErrors())
                            .containsExactly(ValidationError.of(
                                    "spouse.returnedToCanada", "must be left out without leftCanada")));
        }

        @Test
        void validatorNullGuardsReturnTrue() {
            var ctx = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);

            assertThat(new ReturnedAfterLeaving.Validator().isValid(null, ctx)).isTrue();

            assertThat(new PaidWhileRelatedGiven.Validator().isValid(null, ctx)).isTrue();
            assertThat(new PaidWhileRelatedGiven.Validator()
                            .isValid(SalesTaxCreditsRequest.builder().build(), ctx))
                    .isTrue();
            assertThat(new PaidWhileRelatedGiven.Validator()
                            .isValid(
                                    SalesTaxCreditsRequest.builder()
                                            .benefitYear(BY2026)
                                            .build(),
                                    ctx))
                    .isTrue();
            assertThat(new PaidWhileRelatedGiven.Validator()
                            .isValid(
                                    SalesTaxCreditsRequest.builder()
                                            .benefitYear(BY2026)
                                            .individual(Person.builder().build())
                                            .build(),
                                    ctx))
                    .isTrue();
            assertThat(new PaidWhileRelatedGiven.Validator()
                            .isValid(
                                    SalesTaxCreditsRequest.builder()
                                            .benefitYear(BY2026)
                                            .individual(adult(Money.ZERO))
                                            .spouse(Person.builder().build())
                                            .build(),
                                    ctx))
                    .isTrue();

            assertThat(new ResidenceInProvince.Validator().isValid(null, ctx)).isTrue();
            assertThat(new ResidenceInProvince.Validator()
                            .isValid(Person.builder().build().withProvince(null), ctx))
                    .isTrue();

            assertThat(new UnionNotAfterDeath.Validator().isValid(null, ctx)).isTrue();
            assertThat(new UnionNotAfterDeath.Validator()
                            .isValid(
                                    SalesTaxCreditsRequest.builder()
                                            .cohabitingFrom(LocalDate.parse("2025-06-01"))
                                            .build(),
                                    ctx))
                    .isTrue();

            assertThat(new ValidMonths.Validator().isValid(null, ctx)).isTrue();
            assertThat(new ValidMonths.Validator()
                            .isValid(SalesTaxCreditsRequest.builder().build(), ctx))
                    .isTrue();
        }

        @Test
        void exercisesRemainingBranchCases() {
            var ctx = mock(
                    org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext.class,
                    RETURNS_DEEP_STUBS);
            when(ctx.unwrap(org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext.class))
                    .thenReturn(ctx);

            // 1. Recipient.keepsSinglePaymentThrough: died/leftCanada before and after benefit year
            var diedBefore = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withSinglePayment(true)
                            .withDied(LocalDate.parse("2026-06-15"))
                            .withResidence(ontarioRent(
                                    Money.of(12000), OntarioResidence.builder().build())))
                    .spouse(adult(Money.of(10000)))
                    .build());
            assertThat(diedBefore.paid().provincialBenefit().isPositive()).isTrue();

            var diedAndLeftAfter = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withSinglePayment(true)
                            .withDied(LocalDate.parse("2027-08-01"))
                            .withLeftCanada(LocalDate.parse("2027-07-15"))
                            .withResidence(ontarioRent(
                                    Money.of(12000), OntarioResidence.builder().build())))
                    .build());
            assertThat(diedAndLeftAfter
                            .months()
                            .get(11)
                            .provincialBenefit()
                            .paid()
                            .isPositive())
                    .isTrue();

            var leftBeforeAndReturned = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withSinglePayment(true)
                            .withLeftCanada(LocalDate.parse("2025-02-01"))
                            .withReturnedToCanada(LocalDate.parse("2026-06-01"))
                            .withResidence(ontarioRent(
                                    Money.of(12000), OntarioResidence.builder().build())))
                    .build());
            assertThat(leftBeforeAndReturned.paid().provincialBenefit().isPositive())
                    .isTrue();

            // Returning to Canada on Dec 31 of the base year (2025-12-31 for BY2026) qualifies for OEPTC
            // (Taxation Act, 2007 s. 103.9(2) para. 4: resident in Ontario on the base year's last day), whereas
            // leaving on Dec 31 of the base year without returning does not.
            var returnedOnDec31 = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withLeftCanada(LocalDate.parse("2025-06-01"))
                            .withReturnedToCanada(LocalDate.parse("2025-12-31"))
                            .withResidence(ontarioRent(
                                    Money.of(12000), OntarioResidence.builder().build())))
                    .build());
            var returnedBenefit =
                    (OntarioTrilliumBenefit) returnedOnDec31.months().getFirst().provincialBenefit();
            assertThat(returnedBenefit.findEnergyAndPropertyTaxCredit()).isPresent();
            assertThat(returnedBenefit
                            .findEnergyAndPropertyTaxCredit()
                            .get()
                            .annual()
                            .isPositive())
                    .isTrue();

            var leftOnDec31 = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withLeftCanada(LocalDate.parse("2025-12-31"))
                            .withReturnedToCanada(LocalDate.parse("2026-06-01"))
                            .withResidence(ontarioRent(
                                    Money.of(12000), OntarioResidence.builder().build())))
                    .build());
            var leftBenefit =
                    (OntarioTrilliumBenefit) leftOnDec31.months().getFirst().provincialBenefit();
            assertThat(leftBenefit.findEnergyAndPropertyTaxCredit()).isEmpty();

            // Benefit year 2025 (2024 base year): $360 small-annual threshold (O. Reg. 468/11 s. 2):
            // $360 ($28,781 income -> $371 - 4% * $275 = $360) is paid in one payment; $371 is paid monthly.
            var at360 = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2025)
                    .individual(adult(Money.of(28781)))
                    .build());
            assertThat(at360.months().getFirst().provincialBenefit().paid()).isEqualTo(Money.of(360));
            assertThat(at360.months().get(1).provincialBenefit().paid()).isEqualTo(Money.ZERO);

            // 2. Separated couple, child with eligible runs, childOfBoth staying when spouse dies/leaves,
            //    and child turning 18 / dying before baseYearEnd / born after asked month
            var childWithRuns = Child.builder()
                    .birthDate(LocalDate.parse("2018-03-10"))
                    .eligible(List.of(MonthPeriod.builder()
                            .from(YearMonth.parse("2026-07"))
                            .to(YearMonth.parse("2026-10"))
                            .build()))
                    .childOfBoth(true)
                    .build();
            var childAlready18 =
                    Child.builder().birthDate(LocalDate.parse("2007-01-01")).build();
            var childDiedBaseYear = Child.builder()
                    .birthDate(LocalDate.parse("2019-01-01"))
                    .died(LocalDate.parse("2025-06-01"))
                    .build();
            var spouseDyingMidYear = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(senior(Money.of(20000))
                            .withChildren(List.of(childAlready18, childDiedBaseYear))
                            .withResidence(Residence.builder()
                                    .rent(Money.of(8000))
                                    .heldAtYearEnd(false)
                                    .provincial(OntarioResidence.builder().build())
                                    .build()))
                    .spouse(adult(Money.of(15000))
                            .withDied(LocalDate.parse("2026-09-15"))
                            .withChildren(List.of(childWithRuns))
                            .withResidence(Residence.builder()
                                    .rent(Money.of(4000))
                                    .heldAtYearEnd(true)
                                    .provincial(OntarioResidence.builder()
                                            .studentResidence(true)
                                            .build())
                                    .build()))
                    .spouseDesignated(true)
                    .build());
            assertThat(spouseDyingMidYear.paid().groceriesAndEssentials().isPositive())
                    .isTrue();

            // 3. Separated before base year end + northern with $0 payments + shortfall overpaid (negative)
            var separatedCouple = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .cohabitingFrom(LocalDate.parse("2020-01-01"))
                    .separated(LocalDate.parse("2025-10-01"))
                    .individual(adult(Money.of(15000))
                            .withResidence(Residence.builder()
                                    .paidWhileRelated(Payments.NONE)
                                    .provincial(OntarioResidence.builder()
                                            .northern(true)
                                            .build())
                                    .build()))
                    .spouse(adult(Money.of(15000)).withDied(LocalDate.parse("2025-11-01")))
                    .refunded(Refunded.builder()
                            .groceriesAndEssentials(Money.ZERO)
                            .provincialBenefit(Money.ZERO)
                            .build())
                    .build());
            assertThat(separatedCouple.findOverpaid().get().provincialBenefit().isNegative())
                    .isTrue();

            // 4. Couple where spouse died before base year end & spouse left Canada before base year end
            //    + OntarioSalesTaxCredit.paid(empty)
            var spouseAbroadBaseYear = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withResidence(Residence.builder()
                                    .rent(Money.of(10000))
                                    .paidWhileRelated(Payments.builder()
                                            .rent(Money.of(5000))
                                            .build())
                                    .provincial(OntarioResidence.builder().build())
                                    .build()))
                    .spouse(senior(Money.of(10000)).withLeftCanada(LocalDate.parse("2025-06-01")))
                    .build());
            assertThat(spouseAbroadBaseYear.paid().provincialBenefit().isPositive())
                    .isTrue();
            assertThat(SalesTaxCreditsTestUtils.ONTARIO.paid(
                            new java.util.TreeMap<>(),
                            Recipient.builder().person(adult(Money.ZERO)).build()))
                    .isEmpty();

            // 5. Couple separated mid-benefit-year (exercises qualifiedRelation false via separated & cohabits false)
            var sepMidBenefitYear = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .separated(LocalDate.parse("2026-10-15"))
                    .individual(adult(Money.of(15000))
                            .withDied(LocalDate.parse("2026-08-15"))
                            .withResidence(ontarioRent(
                                    Money.of(10000), OntarioResidence.builder().build())))
                    .spouse(adult(Money.of(10000)))
                    .build());
            assertThat(sepMidBenefitYear.paid().provincialBenefit().isPositive())
                    .isTrue();

            // 6. Validator edge branches: PaidWhileRelatedGiven null rent/tax & zero payments;
            //    UnionNotAfterDeath individual-only, spouse-only, and valid; ValidMonths lastMonth-only
            assertThat(new PaidWhileRelatedGiven.Validator()
                            .isValid(
                                    SalesTaxCreditsRequest.builder()
                                            .benefitYear(BY2026)
                                            .cohabitingFrom(LocalDate.parse("2025-07-01"))
                                            .individual(adult(Money.ZERO)
                                                    .withResidence(Residence.builder()
                                                            .build()
                                                            .withRent(null)))
                                            .spouse(adult(Money.ZERO)
                                                    .withResidence(Residence.builder()
                                                            .build()
                                                            .withPropertyTax(null)))
                                            .build(),
                                    ctx))
                    .isTrue();
            assertThat(new UnionNotAfterDeath.Validator()
                            .isValid(
                                    SalesTaxCreditsRequest.builder()
                                            .cohabitingFrom(LocalDate.parse("2025-06-01"))
                                            .individual(adult(Money.ZERO).withDied(LocalDate.parse("2025-05-01")))
                                            .spouse(adult(Money.ZERO))
                                            .build(),
                                    ctx))
                    .isFalse();
            assertThat(new UnionNotAfterDeath.Validator()
                            .isValid(
                                    SalesTaxCreditsRequest.builder()
                                            .cohabitingFrom(LocalDate.parse("2025-06-01"))
                                            .individual(adult(Money.ZERO))
                                            .spouse(adult(Money.ZERO).withDied(LocalDate.parse("2025-05-01")))
                                            .build(),
                                    ctx))
                    .isFalse();
            assertThat(new ValidMonths.Validator()
                            .isValid(
                                    SalesTaxCreditsRequest.builder()
                                            .benefitYear(BY2026)
                                            .lastMonth(YearMonth.parse("2027-06"))
                                            .build(),
                                    ctx))
                    .isTrue();
            assertThat(SalesTaxCreditsRequest.baseYearMonthsRelated(
                            Y2025,
                            adult(Money.ZERO).withLeftCanada(LocalDate.parse("2025-06-01")),
                            adult(Money.ZERO).withLeftCanada(LocalDate.parse("2025-08-01")),
                            LocalDate.parse("2025-02-01"),
                            LocalDate.parse("2025-11-01")))
                    .isEqualTo(4);

            // 7. Recipient.keepsSinglePaymentThrough boundaries + ineligible young spouse + individual died in base
            // year
            var yearMonths = BY2026.months();
            assertThat(Recipient.builder()
                            .person(adult(Money.ZERO).withSinglePayment(true).withDied(LocalDate.parse("2026-06-30")))
                            .build()
                            .keepsSinglePaymentThrough(yearMonths))
                    .isTrue();
            assertThat(Recipient.builder()
                            .person(adult(Money.ZERO).withSinglePayment(true).withDied(LocalDate.parse("2027-07-01")))
                            .build()
                            .keepsSinglePaymentThrough(yearMonths))
                    .isTrue();
            assertThat(Recipient.builder()
                            .person(adult(Money.ZERO)
                                    .withSinglePayment(true)
                                    .withLeftCanada(LocalDate.parse("2026-06-30")))
                            .build()
                            .keepsSinglePaymentThrough(yearMonths))
                    .isTrue();
            assertThat(Recipient.builder()
                            .person(adult(Money.ZERO)
                                    .withSinglePayment(true)
                                    .withLeftCanada(LocalDate.parse("2027-07-01")))
                            .build()
                            .keepsSinglePaymentThrough(yearMonths))
                    .isTrue();

            var youngIneligibleSpouse = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withDied(LocalDate.parse("2025-11-01"))
                            .withResidence(Residence.builder()
                                    .rent(Money.of(8000))
                                    .paidWhileRelated(Payments.builder()
                                            .rent(Money.of(7000))
                                            .build())
                                    .provincial(OntarioResidence.builder().build())
                                    .build()))
                    .spouse(Person.builder()
                            .birthDate(LocalDate.parse("2010-01-01"))
                            .netIncome(Money.ZERO)
                            .province(Province.ON)
                            .build())
                    .spouseDesignated(true)
                    .build());
            assertThat(youngIneligibleSpouse.paid().groceriesAndEssentials()).isEqualTo(Money.ZERO);

            var bothDieMidYear = SalesTaxCreditsTestUtils.calculate(SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(adult(Money.of(15000))
                            .withDied(LocalDate.parse("2026-08-15"))
                            .withResidence(ontarioRent(
                                    Money.of(8000), OntarioResidence.builder().build())))
                    .spouse(adult(Money.of(10000))
                            .withDied(LocalDate.parse("2026-10-15"))
                            .withLeftCanada(LocalDate.parse("2026-09-15")))
                    .build());
            assertThat(bothDieMidYear.paid().provincialBenefit().isPositive()).isTrue();
        }

        @Test
        void refusalsReportExactFieldsAndMessages() {
            // 1. invalid-fields
            var invalidFields = SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(Person.builder()
                            .netIncome(Money.of(20_000))
                            .children(List.of(
                                    Child.builder().build(),
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2020-05-10"))
                                            .died(LocalDate.parse("2020-05-09"))
                                            .build()))
                            .build())
                    .spouse(Person.builder()
                            .birthDate(LocalDate.parse("1980-01-01"))
                            .died(LocalDate.parse("1979-12-31"))
                            .build())
                    .firstMonth(YearMonth.parse("2026-05"))
                    .lastMonth(YearMonth.parse("2027-08"))
                    .inflationRate(Rate.of("0.5"))
                    .build();
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(invalidFields))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactlyInAnyOrder(
                                            new ValidationError("individual.children[0].birthDate", "must not be null"),
                                            new ValidationError("inflationRate", "must be less than or equal to 0.2"),
                                            new ValidationError("spouse.netIncome", "must not be null"),
                                            new ValidationError(
                                                    "firstMonth",
                                                    "must be a month of the benefit year, 2026-07 to 2027-06"),
                                            new ValidationError(
                                                    "individual.children[1].died", "must not be before the birth date"),
                                            new ValidationError("individual.birthDate", "must not be null"),
                                            new ValidationError("spouse.died", "must not be before the birth date"),
                                            new ValidationError(
                                                    "lastMonth",
                                                    "must be a month of the benefit year, 2026-07 to 2027-06")));

            // 2. invalid-months-order
            var badMonthsOrder = SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(Person.builder()
                            .birthDate(LocalDate.parse("1990-02-10"))
                            .netIncome(Money.of(-5))
                            .build())
                    .firstMonth(YearMonth.parse("2027-03"))
                    .lastMonth(YearMonth.parse("2026-12"))
                    .build();
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(badMonthsOrder))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactlyInAnyOrder(
                                            new ValidationError(
                                                    "lastMonth", "must not be before the first month, 2027-03"),
                                            new ValidationError(
                                                    "individual.adjustedIncome", "must be greater than or equal to 0"),
                                            new ValidationError(
                                                    "individual.netIncome", "must be greater than or equal to 0")));

            // 3. invalid-shared-custody
            var badSharedCustody = SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(Person.builder()
                            .birthDate(LocalDate.parse("1985-04-01"))
                            .netIncome(Money.of(16_714))
                            .children(List.of(
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2015-06-01"))
                                            .sharedCustody(List.of(MonthPeriod.builder()
                                                    .from(YearMonth.parse("2026-10"))
                                                    .to(YearMonth.parse("2026-08"))
                                                    .build()))
                                            .build(),
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2017-03-01"))
                                            .eligible(List.of(
                                                    MonthPeriod.builder()
                                                            .from(YearMonth.parse("2026-07"))
                                                            .to(YearMonth.parse("2026-12"))
                                                            .build(),
                                                    MonthPeriod.builder()
                                                            .from(YearMonth.parse("2026-12"))
                                                            .build()))
                                            .sharedCustody(List.of(
                                                    MonthPeriod.builder()
                                                            .from(YearMonth.parse("2027-01"))
                                                            .build(),
                                                    MonthPeriod.builder()
                                                            .from(YearMonth.parse("2026-09"))
                                                            .to(YearMonth.parse("2026-11"))
                                                            .build()))
                                            .build(),
                                    Child.builder()
                                            .birthDate(LocalDate.parse("2019-01-15"))
                                            .eligible(List.of(MonthPeriod.builder()
                                                    .from(YearMonth.parse("2026-07"))
                                                    .to(YearMonth.parse("2026-12"))
                                                    .build()))
                                            .sharedCustody(List.of(
                                                    MonthPeriod.builder()
                                                            .from(YearMonth.parse("2026-08"))
                                                            .to(YearMonth.parse("2026-10"))
                                                            .build(),
                                                    MonthPeriod.builder()
                                                            .from(YearMonth.parse("2026-11"))
                                                            .build()))
                                            .build()))
                            .build())
                    .build();
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(badSharedCustody))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactlyInAnyOrder(
                                            new ValidationError(
                                                    "individual.children[0].sharedCustody[0].to",
                                                    "must not be before from"),
                                            new ValidationError(
                                                    "individual.children[1].sharedCustody[1].from",
                                                    "must be after the period before it ends"),
                                            new ValidationError(
                                                    "individual.children[2].sharedCustody[1]",
                                                    "must be within the eligible months"),
                                            new ValidationError(
                                                    "individual.children[1].eligible[1].from",
                                                    "must be after the period before it ends")));

            // 4. invalid-union-after-death
            var unionAfterDeath = SalesTaxCreditsRequest.builder()
                    .benefitYear(BY2026)
                    .individual(Person.builder()
                            .birthDate(LocalDate.parse("1980-01-01"))
                            .netIncome(Money.of(20_000))
                            .build())
                    .spouse(Person.builder()
                            .birthDate(LocalDate.parse("1981-01-01"))
                            .netIncome(Money.of(10_000))
                            .died(LocalDate.parse("2026-08-01"))
                            .build())
                    .cohabitingFrom(LocalDate.parse("2026-09-01"))
                    .build();
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(unionAfterDeath))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactly(
                                            new ValidationError("cohabitingFrom", "must not be after spouse.died")));

            // 5. invalid-year-before-first-stored-table
            var earlyYear = SalesTaxCreditsRequest.builder()
                    .benefitYear(BenefitYear.starting(Year.of(2024)))
                    .individual(Person.builder()
                            .birthDate(LocalDate.parse("1970-03-01"))
                            .netIncome(Money.ZERO)
                            .build())
                    .build();
            assertThatThrownBy(() -> SalesTaxCreditsTestUtils.NORMALIZER.normalize(earlyYear))
                    .isInstanceOfSatisfying(
                            InvalidRequestException.class,
                            ex -> assertThat(ex.getErrors())
                                    .containsExactly(new ValidationError(
                                            "benefitYear",
                                            "must be 2026 or later: no earlier year's figures are stored")));
        }
    }
}
