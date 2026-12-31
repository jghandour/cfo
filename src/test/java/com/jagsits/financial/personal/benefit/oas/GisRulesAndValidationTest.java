package com.jagsits.financial.personal.benefit.oas;

import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import jakarta.validation.ConstraintValidatorContext;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Pure JUnit tests for GIS, Allowance, Allowance for the Survivor, Ontario GAINS, s. 14 / GAIA s. 6 statements of
 * estimated income, s. 18 / s. 37 / GAIA s. 8 reassessments and recoveries, eligibility from facts, normalizer
 * defaults, and all request validators.
 */
class GisRulesAndValidationTest implements WithAssertions {

    private static final YearMonth JAN_2026 = YearMonth.parse("2026-01");
    private static final YearMonth JUL_2026 = YearMonth.parse("2026-07");
    private static final YearMonth OCT_2026 = YearMonth.parse("2026-10");

    private static GisRequest singleBase(YearMonth month, Money income) {
        return GisRequest.builder()
                .month(month)
                .province(Province.ON)
                .income(income)
                .build();
    }

    @Nested
    class ReassessmentsAndRecoveries {

        @Test
        void section18OverpaymentShortfallAndSection37SpouseExcessAcrossBothYears() {
            // 1. Applicant income rose (ABOVE_SHOWN): s. 18(a) deducted > 0, GAIA s. 8(1)(a) recovery > 0.
            // Paid in Nov 2025 (other calendar year of Jul 2025 - Jun 2026 period) and Jan 2026 (asked year).
            var paidOnLow = OasTestUtils.calculateGis(singleBase(JAN_2026, Money.of(1000)));
            var janPaid = paidOnLow.month(JAN_2026);
            var paidMonths = List.of(
                    GisRequest.PaidMonth.builder()
                            .month(YearMonth.parse("2025-11"))
                            .supplement(janPaid.gis().total())
                            .provincialSupplement(janPaid.provincialSupplement())
                            .build(),
                    GisRequest.PaidMonth.builder()
                            .month(JAN_2026)
                            .supplement(janPaid.gis().total())
                            .provincialSupplement(janPaid.provincialSupplement())
                            .build());
            var higherIncome = singleBase(JAN_2026, Money.of(12000))
                    .withPaid(GisRequest.Paid.builder()
                            .months(paidMonths)
                            .income(Money.of(1000))
                            .build());
            var above = OasTestUtils.calculateGis(higherIncome);
            assertThat(above.findOverpaid()).isPresent();
            assertThat(above.findOverpaid().get().supplement().deducted().isPositive())
                    .isTrue();
            assertThat(above.findOverpaid().get().supplement().paid().isZero()).isTrue();
            assertThat(above.findOverpaid().get().provincialSupplement()).isNotNull();
            assertThat(above.findOverpaid()
                            .get()
                            .provincialSupplement()
                            .recovery()
                            .isPositive())
                    .isTrue();

            // 2. Applicant income fell (BELOW_SHOWN): s. 18(b) paid > 0, GAIA s. 8(1)(b) payment >= $5.
            var paidOnHigh = OasTestUtils.calculateGis(singleBase(JAN_2026, Money.of(12000)));
            var highJan = paidOnHigh.month(JAN_2026);
            var lowerIncome = singleBase(JAN_2026, Money.of(1000))
                    .withPaid(GisRequest.Paid.builder()
                            .months(List.of(GisRequest.PaidMonth.builder()
                                    .month(JAN_2026)
                                    .supplement(highJan.gis().total())
                                    .provincialSupplement(highJan.provincialSupplement())
                                    .build()))
                            .income(Money.of(12000))
                            .build());
            var below = OasTestUtils.calculateGis(lowerIncome);
            assertThat(below.findOverpaid()).isPresent();
            assertThat(below.findOverpaid().get().supplement().paid().isPositive())
                    .isTrue();
            assertThat(below.findOverpaid().get().supplement().deducted().isZero())
                    .isTrue();
            assertThat(below.findOverpaid()
                            .get()
                            .provincialSupplement()
                            .payment()
                            .isPositive())
                    .isTrue();

            // 3. Small GAINS shortfall (< $5) waived under GAIA s. 8(1)(b).
            var tinyShortfall = OasTestUtils.ONTARIO_GAINS.adjustments(
                    Map.of(JAN_2026, Money.of(88)),
                    Map.of(JAN_2026, Money.of(90)),
                    ProvincialGisSupplement.ActualIncome.BELOW_SHOWN);
            assertThat(tinyShortfall.getFirst().payment()).isEqualTo(Money.ZERO);

            // 4. AS_SHOWN on applicant, spouse income rose -> s. 37(1) excess > 0, s. 18 deducted == 0.
            var coupleBase = GisRequest.builder()
                    .month(JAN_2026)
                    .province(Province.ON)
                    .spouse(GisRequest.Spouse.RECEIVES_OAS)
                    .income(Money.of(2000))
                    .spouseIncome(Money.of(2000))
                    .build();
            var couplePaid = OasTestUtils.calculateGis(coupleBase).month(JAN_2026);
            var spouseRose = coupleBase
                    .withSpouseIncome(Money.of(14000))
                    .withPaid(GisRequest.Paid.onTheIncomesOf(
                            coupleBase,
                            List.of(
                                    GisRequest.PaidMonth.builder()
                                            .month(YearMonth.parse("2025-11"))
                                            .supplement(couplePaid.gis().total())
                                            .provincialSupplement(couplePaid.provincialSupplement())
                                            .build(),
                                    GisRequest.PaidMonth.builder()
                                            .month(JAN_2026)
                                            .supplement(couplePaid.gis().total())
                                            .provincialSupplement(couplePaid.provincialSupplement())
                                            .build())));
            var spouseResp = OasTestUtils.calculateGis(spouseRose);
            assertThat(spouseResp.findOverpaid().get().supplement().deducted()).isEqualTo(Money.ZERO);
            assertThat(spouseResp.findOverpaid().get().supplement().excess().isPositive())
                    .isTrue();

            // 5. ActualIncome.of equality / greater / less
            assertThat(ProvincialGisSupplement.ActualIncome.of(Money.of(10), Money.of(10)))
                    .isEqualTo(ProvincialGisSupplement.ActualIncome.AS_SHOWN);
            assertThat(ProvincialGisSupplement.ActualIncome.of(Money.of(20), Money.of(10)))
                    .isEqualTo(ProvincialGisSupplement.ActualIncome.ABOVE_SHOWN);
            assertThat(ProvincialGisSupplement.ActualIncome.of(Money.of(5), Money.of(10)))
                    .isEqualTo(ProvincialGisSupplement.ActualIncome.BELOW_SHOWN);
        }

        @Test
        void withholdingsCoverSupplementAllowancePensionAndMultipleProvincialRecoveries() {
            // Asking in July 2026: months before July have Withheld.NONE; federal recovery spills into OAS pension;
            // provincial recoveries include: (a) expired not-begun (skipped & dropped), (b) begun past deductionBy
            // (continues under GAIA s. 8(2)(b)), (c) active within window.
            var request = singleBase(JUL_2026, Money.ZERO)
                    .withRecovering(GisRequest.Recovering.builder()
                            .federal(Money.of(20000))
                            .provincial(List.of(
                                    GisRequest.ProvincialRecovery.builder()
                                            .amount(Money.of(50))
                                            .deductionBy(YearMonth.parse("2026-06"))
                                            .begun(false)
                                            .build(),
                                    GisRequest.ProvincialRecovery.builder()
                                            .amount(Money.of(100))
                                            .deductionBy(YearMonth.parse("2026-06"))
                                            .begun(true)
                                            .build(),
                                    GisRequest.ProvincialRecovery.builder()
                                            .amount(Money.of(5000))
                                            .deductionBy(YearMonth.parse("2027-06"))
                                            .begun(false)
                                            .build()))
                            .build());
            var resp = OasTestUtils.calculateGis(request);
            assertThat(resp.month(JAN_2026).withheld().supplement()).isEqualTo(Money.ZERO);
            assertThat(resp.month(JUL_2026).withheld().supplement().isPositive())
                    .isTrue();
            assertThat(resp.month(JUL_2026).withheld().pension().isPositive()).isTrue();
            assertThat(resp.month(JUL_2026).withheld().provincialSupplement().isPositive())
                    .isTrue();
            assertThat(resp.findRecovering()).isPresent();
            assertThat(resp.findRecovering().get().getProvincial()).hasSize(1);
            assertThat(resp.findRecovering().get().getProvincial().getFirst().isBegun())
                    .isTrue();
        }

        @Test
        void reassessmentDeductsEmploymentExemptionForFederalAndOntarioGains() {
            // 1. Shortfall-denied bug: gross income unchanged (or higher), employment income rises -> counted income
            // falls (BELOW_SHOWN), so both s. 18(b) supplement shortfall and GAIA s. 8(1)(b) GAINS shortfall are paid.
            var shownNoEmp = singleBase(JUL_2026, Money.of(8000));
            var paidNoEmp = OasTestUtils.calculateGis(shownNoEmp).month(JUL_2026);
            var shortfallSameGross = singleBase(JUL_2026, Money.of(8000))
                    .withEmploymentIncome(Money.of(5000))
                    .withPaid(GisRequest.Paid.builder()
                            .months(List.of(GisRequest.PaidMonth.builder()
                                    .month(JUL_2026)
                                    .supplement(paidNoEmp.gis().total())
                                    .provincialSupplement(paidNoEmp.provincialSupplement())
                                    .build()))
                            .income(Money.of(8000))
                            .build());
            var shortfallResp = OasTestUtils.calculateGis(shortfallSameGross);
            assertThat(shortfallResp
                            .findOverpaid()
                            .orElseThrow()
                            .supplement()
                            .paid()
                            .isPositive())
                    .isTrue();
            assertThat(shortfallResp.findOverpaid().orElseThrow().supplement().deducted())
                    .isEqualTo(Money.ZERO);
            assertThat(shortfallResp
                            .findOverpaid()
                            .orElseThrow()
                            .provincialSupplement()
                            .payment()
                            .isPositive())
                    .isTrue();
            assertThat(shortfallResp
                            .findOverpaid()
                            .orElseThrow()
                            .provincialSupplement()
                            .recovery())
                    .isEqualTo(Money.ZERO);

            var shortfallHigherGross =
                    shortfallSameGross.withIncome(Money.of(9000)).withEmploymentIncome(Money.of(6000));
            var higherGrossResp = OasTestUtils.calculateGis(shortfallHigherGross);
            assertThat(higherGrossResp
                            .findOverpaid()
                            .orElseThrow()
                            .supplement()
                            .paid()
                            .isPositive())
                    .isTrue();
            assertThat(higherGrossResp
                            .findOverpaid()
                            .orElseThrow()
                            .provincialSupplement()
                            .payment()
                            .isPositive())
                    .isTrue();

            // 2. Recovery-missed bug: gross income unchanged (or lower), employment income drops -> counted income
            // rises (ABOVE_SHOWN), so both s. 18(a) supplement deduction and GAIA s. 8(1)(a) GAINS recovery trigger.
            var shownWithEmp = singleBase(JUL_2026, Money.of(8000)).withEmploymentIncome(Money.of(5000));
            var paidWithEmp = OasTestUtils.calculateGis(shownWithEmp).month(JUL_2026);
            var recoverySameGross = singleBase(JUL_2026, Money.of(8000))
                    .withPaid(GisRequest.Paid.builder()
                            .months(List.of(GisRequest.PaidMonth.builder()
                                    .month(JUL_2026)
                                    .supplement(paidWithEmp.gis().total())
                                    .provincialSupplement(paidWithEmp.provincialSupplement())
                                    .build()))
                            .income(Money.of(8000))
                            .employmentIncome(Money.of(5000))
                            .build());
            var recoveryResp = OasTestUtils.calculateGis(recoverySameGross);
            assertThat(recoveryResp
                            .findOverpaid()
                            .orElseThrow()
                            .supplement()
                            .deducted()
                            .isPositive())
                    .isTrue();
            assertThat(recoveryResp.findOverpaid().orElseThrow().supplement().paid())
                    .isEqualTo(Money.ZERO);
            assertThat(recoveryResp
                            .findOverpaid()
                            .orElseThrow()
                            .provincialSupplement()
                            .recovery()
                            .isPositive())
                    .isTrue();
            assertThat(recoveryResp
                            .findOverpaid()
                            .orElseThrow()
                            .provincialSupplement()
                            .payment())
                    .isEqualTo(Money.ZERO);

            var recoveryLowerGross = recoverySameGross.withIncome(Money.of(7000));
            var lowerGrossResp = OasTestUtils.calculateGis(recoveryLowerGross);
            assertThat(lowerGrossResp
                            .findOverpaid()
                            .orElseThrow()
                            .supplement()
                            .deducted()
                            .isPositive())
                    .isTrue();
            assertThat(lowerGrossResp
                            .findOverpaid()
                            .orElseThrow()
                            .provincialSupplement()
                            .recovery()
                            .isPositive())
                    .isTrue();

            // 3. Ontario statement of estimated income: InPlace.employmentIncome exemption deducted in provincialIncome
            var estWithEmp = OntarioEstimatedIncome.builder()
                    .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                    .month(YearMonth.parse("2026-05"))
                    .employmentIncome(Money.of(4000))
                    .otherIncome(Money.of(1000))
                    .build();
            var estNoEmp = OntarioEstimatedIncome.builder()
                    .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                    .month(YearMonth.parse("2026-05"))
                    .employmentIncome(Money.ZERO)
                    .otherIncome(Money.of(5000))
                    .build();
            var paidEstWithEmp = OasTestUtils.calculateGis(
                            singleBase(JUL_2026, Money.of(10000)).withProvincialEstimatedIncome(estWithEmp))
                    .month(JUL_2026);
            var provRecovery = OasTestUtils.calculateGis(singleBase(JUL_2026, Money.of(10000))
                    .withProvincialEstimatedIncome(estNoEmp)
                    .withPaid(GisRequest.Paid.builder()
                            .months(List.of(GisRequest.PaidMonth.builder()
                                    .month(JUL_2026)
                                    .supplement(paidEstWithEmp.gis().total())
                                    .provincialSupplement(paidEstWithEmp.provincialSupplement())
                                    .build()))
                            .income(Money.of(10000))
                            .provincialEstimatedIncome(estWithEmp)
                            .build()));
            assertThat(provRecovery
                            .findOverpaid()
                            .orElseThrow()
                            .provincialSupplement()
                            .recovery()
                            .isPositive())
                    .isTrue();

            var paidEstNoEmp = OasTestUtils.calculateGis(
                            singleBase(JUL_2026, Money.of(10000)).withProvincialEstimatedIncome(estNoEmp))
                    .month(JUL_2026);
            var provShortfall = OasTestUtils.calculateGis(singleBase(JUL_2026, Money.of(10000))
                    .withProvincialEstimatedIncome(estWithEmp)
                    .withPaid(GisRequest.Paid.builder()
                            .months(List.of(GisRequest.PaidMonth.builder()
                                    .month(JUL_2026)
                                    .supplement(paidEstNoEmp.gis().total())
                                    .provincialSupplement(paidEstNoEmp.provincialSupplement())
                                    .build()))
                            .income(Money.of(10000))
                            .provincialEstimatedIncome(estNoEmp)
                            .build()));
            assertThat(provShortfall
                            .findOverpaid()
                            .orElseThrow()
                            .provincialSupplement()
                            .payment()
                            .isPositive())
                    .isTrue();
        }
    }

    @Nested
    class StatementsAndProvincialRules {

        @Test
        void federalStatementsCoverAllSubsectionsAndOutOfPeriod() {
            var period = BenefitYear.of(JUL_2026);
            // s. 14(2) cessation in period (not Dec)
            var s14_2 = StatementOfEstimatedIncome.in(
                    period,
                    GisRequest.EstimatedIncome.builder()
                            .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                            .month(YearMonth.parse("2026-09"))
                            .pensionIncome(Money.of(3000))
                            .otherEmploymentIncome(Money.ZERO)
                            .otherBaseYearIncome(Money.of(1000))
                            .build());
            assertThat(s14_2.get().shown().subsection()).isEqualTo(GisCalculator.Subsection.S14_2);

            // s. 14(3) December cessation
            var s14_3 = StatementOfEstimatedIncome.in(
                    period,
                    GisRequest.EstimatedIncome.builder()
                            .event(GisRequest.EstimatedIncome.Event.CEASED_BUSINESS)
                            .month(YearMonth.parse("2026-12"))
                            .pensionIncome(Money.of(6000))
                            .otherEmploymentIncome(Money.ZERO)
                            .otherBaseYearIncome(Money.of(500))
                            .build());
            assertThat(s14_3.get().shown().subsection()).isEqualTo(GisCalculator.Subsection.S14_3);

            // s. 14(4) pension loss in period
            var s14_4 = StatementOfEstimatedIncome.in(
                    period,
                    GisRequest.EstimatedIncome.builder()
                            .event(GisRequest.EstimatedIncome.Event.PENSION_REDUCED)
                            .month(YearMonth.parse("2026-08"))
                            .pensionIncome(Money.of(2500))
                            .otherEmploymentIncome(Money.ZERO)
                            .otherBaseYearIncome(Money.ZERO)
                            .build());
            assertThat(s14_4.get().shown().subsection()).isEqualTo(GisCalculator.Subsection.S14_4);

            // s. 14(5)(a) base year cessation & s. 14(6)(a) base year pension loss
            var s14_5a = StatementOfEstimatedIncome.in(
                    period,
                    GisRequest.EstimatedIncome.builder()
                            .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                            .month(YearMonth.parse("2025-05"))
                            .pensionIncome(Money.of(4000))
                            .otherEmploymentIncome(Money.ZERO)
                            .otherBaseYearIncome(Money.ZERO)
                            .build());
            assertThat(s14_5a.get().shown().subsection()).isEqualTo(GisCalculator.Subsection.S14_5_A);
            var s14_6a = StatementOfEstimatedIncome.in(
                    period,
                    GisRequest.EstimatedIncome.builder()
                            .event(GisRequest.EstimatedIncome.Event.PENSION_REDUCED)
                            .month(YearMonth.parse("2025-05"))
                            .pensionIncome(Money.of(4000))
                            .otherEmploymentIncome(Money.ZERO)
                            .otherBaseYearIncome(Money.ZERO)
                            .build());
            assertThat(s14_6a.get().shown().subsection()).isEqualTo(GisCalculator.Subsection.S14_6_A);

            // s. 14(5)(b) Jan-Jun cessation & s. 14(6)(b) Jan-Jun pension loss
            var s14_5b = StatementOfEstimatedIncome.in(
                    period,
                    GisRequest.EstimatedIncome.builder()
                            .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                            .month(YearMonth.parse("2026-03"))
                            .pensionIncome(Money.of(3000))
                            .otherEmploymentIncome(Money.ZERO)
                            .otherBaseYearIncome(Money.ZERO)
                            .build());
            assertThat(s14_5b.get().shown().subsection()).isEqualTo(GisCalculator.Subsection.S14_5_B);
            var s14_6b = StatementOfEstimatedIncome.in(
                    period,
                    GisRequest.EstimatedIncome.builder()
                            .event(GisRequest.EstimatedIncome.Event.PENSION_REDUCED)
                            .month(YearMonth.parse("2026-03"))
                            .pensionIncome(Money.of(3000))
                            .otherEmploymentIncome(Money.ZERO)
                            .otherBaseYearIncome(Money.ZERO)
                            .build());
            assertThat(s14_6b.get().shown().subsection()).isEqualTo(GisCalculator.Subsection.S14_6_B);

            // Out of period -> empty
            var tooEarly = StatementOfEstimatedIncome.in(
                    period,
                    GisRequest.EstimatedIncome.builder()
                            .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                            .month(YearMonth.parse("2024-12"))
                            .pensionIncome(Money.ZERO)
                            .otherEmploymentIncome(Money.ZERO)
                            .otherBaseYearIncome(Money.ZERO)
                            .build());
            assertThat(tooEarly).isEmpty();
        }

        @Test
        void ontarioGainsSpouseWithoutGainsDeflationIndexingAndStatements() {
            // Spouse receives OAS without GAINS -> GAINS is $0
            var noGainsSpouse = GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .spouse(GisRequest.Spouse.RECEIVES_OAS)
                    .spouseReceivesProvincialSupplement(false)
                    .income(Money.ZERO)
                    .build();
            assertThat(OasTestUtils.calculateGis(noGainsSpouse)
                            .provincialSupplement()
                            .monthly())
                    .isEqualTo(Money.ZERO);

            // Deflation followed by recovery exercises GAIA s. 1.1(5) stoppedBySubsectionFive and s. 1.1(6)
            var deflation = InflationIndex.of(Year.of(2026), Rate.of("-0.05"));
            assertThat(OasTestUtils.ONTARIO_GAINS
                            .maximumMonthly(YearMonth.parse("2029-07"), deflation)
                            .isPositive())
                    .isTrue();

            // Ontario statements: s. 6(2) Dec cessation, s. 6(3) private vs non-private pension loss,
            // s. 6(4)(a)/(b) and s. 6(5)(a)/(b), and Jan-Mar returning empty
            var fiscal = BenefitYear.of(JUL_2026);
            var decCessation = OntarioEstimatedIncome.builder()
                    .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                    .month(YearMonth.parse("2026-12"))
                    .definedIncome(Money.ZERO)
                    .otherIncome(Money.of(1000))
                    .build();
            assertThat(OasTestUtils.ONTARIO_GAINS.estimate(fiscal, decCessation))
                    .isPresent();

            var nonPrivateLoss = OntarioEstimatedIncome.builder()
                    .event(GisRequest.EstimatedIncome.Event.PENSION_REDUCED)
                    .month(YearMonth.parse("2026-08"))
                    .privatePensionLoss(false)
                    .definedIncome(Money.of(500))
                    .otherIncome(Money.of(1000))
                    .build();
            assertThat(OasTestUtils.ONTARIO_GAINS.estimate(fiscal, nonPrivateLoss))
                    .isEmpty();

            var aprJunLoss =
                    nonPrivateLoss.withMonth(YearMonth.parse("2026-05")).withPrivatePensionLoss(true);
            assertThat(OasTestUtils.ONTARIO_GAINS.estimate(fiscal, aprJunLoss)).isPresent();

            var janMarEvent = decCessation.withMonth(YearMonth.parse("2026-02"));
            assertThat(OasTestUtils.ONTARIO_GAINS.estimate(fiscal, janMarEvent)).isEmpty();

            var baseYearLoss =
                    nonPrivateLoss.withMonth(YearMonth.parse("2025-06")).withPrivatePensionLoss(true);
            assertThat(OasTestUtils.ONTARIO_GAINS.estimate(fiscal, baseYearLoss))
                    .isPresent();

            // OntarioEstimatedIncome via GisRequest (including spouse provincial estimate)
            var withProvEst = GisRequest.builder()
                    .month(OCT_2026)
                    .province(Province.ON)
                    .spouse(GisRequest.Spouse.RECEIVES_OAS)
                    .income(Money.of(5000))
                    .spouseIncome(Money.of(5000))
                    .provincialEstimatedIncome(decCessation.withMonth(YearMonth.parse("2026-08")))
                    .spouseProvincialEstimatedIncome(aprJunLoss)
                    .build();
            var provResp = OasTestUtils.calculateGis(withProvEst);
            assertThat(provResp.provincialSupplement().monthly().isPositive()).isTrue();

            // EstimatedYear.fell
            assertThat(ProvincialGisSupplement.EstimatedYear.fell(Money.of(100), Money.of(50)))
                    .isTrue();
            assertThat(ProvincialGisSupplement.EstimatedYear.fell(Money.ZERO, Money.ZERO))
                    .isFalse();
            assertThat(ProvincialGisSupplement.EstimatedYear.fell(Money.of(50), Money.of(100)))
                    .isFalse();
        }
    }

    @Nested
    class EligibilityAndCalculatorEdges {

        @Test
        void eligibilityCoversAllowanceApprovalReceivedJointCarryoverAbroadAndRemarriage() {
            // 1. Survivor with allowanceApproved before death vs after death, and marriedSinceDeath
            var survivor = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1963-03-10"))
                    .residencyYears(15)
                    .allowanceApproved(YearMonth.parse("2025-06"))
                    .marriedSinceDeath(LocalDate.parse("2026-09-15"))
                    .build();
            var req = GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .income(Money.ZERO)
                    .personalInformation(survivor)
                    .deceasedSpouse(GisRequest.DeceasedSpouse.builder()
                            .dateOfDeath(LocalDate.parse("2025-11-10"))
                            .oasPensionFrom(YearMonth.parse("2024-01"))
                            .build())
                    .build();
            var resp = OasTestUtils.calculateGis(req);
            // Eligible in July-Sept 2026 (marries Sept 15 -> ceases after Sept), nil in Oct 2026
            assertThat(resp.month(JUL_2026).findSurvivorAllowance()).isPresent();
            assertThat(resp.month(OCT_2026).findSurvivorAllowance()).isEmpty();

            // 2. allowanceApproved AFTER death
            var afterDeath = req.withPersonalInformation(
                    survivor.withAllowanceApproved(YearMonth.parse("2026-02")).withMarriedSinceDeath(null));
            var afterResp = OasTestUtils.calculateGis(afterDeath);
            assertThat(afterResp.month(JAN_2026).findSurvivorAllowance()).isEmpty();
            assertThat(afterResp.month(YearMonth.parse("2026-03")).findSurvivorAllowance())
                    .isPresent();

            // 3. allowanceApplicationReceived on/after death (no joint carryover) + temporary absence + return
            var receivedAfterDeath = req.withPersonalInformation(GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1963-03-10"))
                    .residencyYears(15)
                    .allowanceApplicationReceived(LocalDate.parse("2026-01-15"))
                    .periodsAbroad(List.of(
                            PeriodAbroad.builder()
                                    .from(LocalDate.parse("2022-01-01"))
                                    .to(LocalDate.parse("2023-06-01"))
                                    .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                                    .country("US")
                                    .build(),
                            PeriodAbroad.builder()
                                    .from(LocalDate.parse("2024-01-01"))
                                    .to(LocalDate.parse("2024-08-01"))
                                    .type(PeriodAbroad.Type.ABSENT)
                                    .country("US")
                                    .build()))
                    .build());
            assertThat(OasTestUtils.calculateGis(receivedAfterDeath)
                            .month(JUL_2026)
                            .findSurvivorAllowance())
                    .isPresent();

            // 4. Unended CEASED_TO_RESIDE with <20 years residence -> ineligible for Allowance
            var unendedAbroad = req.withPersonalInformation(GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1963-03-10"))
                    .residencyYears(15)
                    .periodsAbroad(List.of(PeriodAbroad.builder()
                            .from(LocalDate.parse("2020-01-01"))
                            .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                            .country("US")
                            .build()))
                    .build());
            assertThat(OasTestUtils.calculateGis(unendedAbroad).month(JUL_2026).findSurvivorAllowance())
                    .isEmpty();

            // 5. Couple where applicant is < 65 (not eligible) and spouse has < 10 residency years (SQF)
            var withOtherBase = GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .spouse(GisRequest.Spouse.RECEIVES_ALLOWANCE)
                    .income(Money.of(1000))
                    .spouseIncome(Money.of(1000))
                    .spouseResidencyYears(7)
                    .otherBaseYear(GisRequest.BaseYearIncome.builder()
                            .income(Money.of(5000))
                            .spouseIncome(Money.of(5000))
                            .build())
                    .build();
            var otherResp = OasTestUtils.calculateGis(withOtherBase);
            assertThat(otherResp.month(JAN_2026).gis().total())
                    .isNotEqualTo(otherResp.month(JUL_2026).gis().total());
            assertThat(OasTestUtils.GIS_CALCULATOR.tablesUsed(Year.of(2026))).isNotNull();
            var warned = otherResp.withAmountsTaken(List.of(Warning.builder()
                    .code("test")
                    .about(List.of())
                    .message("msg")
                    .build()));
            assertThat(warned.warnings()).hasSize(1);
        }
    }

    @Nested
    class NormalizationAndValidation {

        @Test
        void normalizerDefaultsMonthFromClockOrYear() {
            var noMonthNoYear = GisRequest.builder().income(Money.ZERO).build();
            var norm1 = OasTestUtils.GIS_NORMALIZER.normalize(noMonthNoYear);
            assertThat(norm1.getMonth()).isEqualTo(YearMonth.parse("2026-06"));

            var yearOnly =
                    GisRequest.builder().year(Year.of(2026)).income(Money.ZERO).build();
            var norm2 = OasTestUtils.GIS_NORMALIZER.normalize(yearOnly);
            assertThat(norm2.askedMonth()).isEqualTo(JAN_2026);
        }

        private static Set<ValidationError> errors(GisRequest request) {
            try {
                OasTestUtils.GIS_NORMALIZER.normalize(request);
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
            // Year and month before first stored table
            var baseReturn = GisRequest.BaseYearReturn.builder()
                    .netIncome(Money.of(20_000))
                    .oasPension(Money.of(9_000))
                    .build();
            assertThat(errors(GisRequest.builder()
                            .year(Year.of(2025))
                            .baseYearReturn(baseReturn)
                            .build()))
                    .containsExactly(error("year", "must be 2026 or later: no earlier year's figures are stored"));
            assertThat(errors(GisRequest.builder()
                            .month(YearMonth.parse("2025-09"))
                            .baseYearReturn(baseReturn)
                            .build()))
                    .containsExactly(error("month", "must be 2026 or later: no earlier year's figures are stored"));

            // Field bounds and missing income
            assertThat(errors(GisRequest.builder()
                            .year(Year.of(2026))
                            .employmentIncome(Money.of(-1))
                            .inflationRate(Rate.of("0.5"))
                            .build()))
                    .containsExactlyInAnyOrder(
                            error("inflationRate", "must be less than or equal to 0.2"),
                            error("employmentIncome", "must be greater than or equal to 0"),
                            error("income", "must not be null"));

            // Allowance application received: after year asked, before birthDate, and given with allowanceApproved
            assertThat(errors(GisRequest.builder()
                            .month(JAN_2026)
                            .income(Money.ZERO)
                            .personalInformation(GisRequest.PersonalInformation.builder()
                                    .birthDate(LocalDate.parse("1964-07-15"))
                                    .allowanceApplicationReceived(LocalDate.parse("2027-03-10"))
                                    .build())
                            .spouseInformation(GisRequest.PersonalInformation.builder()
                                    .birthDate(LocalDate.parse("1955-02-01"))
                                    .oasPensionFrom(YearMonth.parse("2020-03"))
                                    .allowanceApplicationReceived(LocalDate.parse("1950-01-01"))
                                    .build())
                            .build()))
                    .containsExactlyInAnyOrder(
                            error(
                                    "personalInformation.allowanceApplicationReceived",
                                    "must not be after the year asked"),
                            error("spouseInformation.allowanceApplicationReceived", "must not be before birthDate"));
            assertThat(errors(GisRequest.builder()
                            .month(JAN_2026)
                            .income(Money.ZERO)
                            .personalInformation(GisRequest.PersonalInformation.builder()
                                    .birthDate(LocalDate.parse("1964-07-15"))
                                    .allowanceApproved(YearMonth.parse("2026-03"))
                                    .allowanceApplicationReceived(LocalDate.parse("2026-03-10"))
                                    .build())
                            .spouseInformation(GisRequest.PersonalInformation.builder()
                                    .birthDate(LocalDate.parse("1955-02-01"))
                                    .oasPensionFrom(YearMonth.parse("2020-03"))
                                    .build())
                            .build()))
                    .containsExactly(error(
                            "personalInformation.allowanceApplicationReceived",
                            "must be empty when allowanceApproved is given"));

            // Estimated income out of period and spouseEstimatedIncome without spouse / missing fields
            assertThat(errors(GisRequest.builder()
                            .month(OCT_2026)
                            .income(Money.of(10_000))
                            .estimatedIncome(GisRequest.EstimatedIncome.builder()
                                    .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                                    .month(YearMonth.parse("2024-12"))
                                    .pensionIncome(Money.ZERO)
                                    .otherEmploymentIncome(Money.ZERO)
                                    .otherBaseYearIncome(Money.ZERO)
                                    .build())
                            .spouseEstimatedIncome(GisRequest.EstimatedIncome.builder()
                                    .event(GisRequest.EstimatedIncome.Event.PENSION_REDUCED)
                                    .month(YearMonth.parse("2026-08"))
                                    .build())
                            .build()))
                    .containsExactlyInAnyOrder(
                            error(
                                    "estimatedIncome.month",
                                    "must be from 2025-01 to 2027-06: the payment period of the month asked or the 18"
                                            + " months before it (OAS Act s. 14(2) to (6))"),
                            error("spouseEstimatedIncome", "needs a spouse"),
                            error("spouseEstimatedIncome.pensionIncome", "must not be null"),
                            error("spouseEstimatedIncome.otherEmploymentIncome", "must not be null"),
                            error("spouseEstimatedIncome.otherBaseYearIncome", "must not be null"));

            // Period abroad country not US
            assertThat(errors(GisRequest.builder()
                            .month(JAN_2026)
                            .income(Money.ZERO)
                            .personalInformation(GisRequest.PersonalInformation.builder()
                                    .birthDate(LocalDate.parse("1955-02-01"))
                                    .oasPensionFrom(YearMonth.parse("2020-03"))
                                    .periodsAbroad(List.of(PeriodAbroad.builder()
                                            .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                                            .from(LocalDate.parse("2026-03-10"))
                                            .country("FR")
                                            .build()))
                                    .build())
                            .spouseInformation(GisRequest.PersonalInformation.builder()
                                    .birthDate(LocalDate.parse("1956-05-01"))
                                    .oasPensionFrom(YearMonth.parse("2021-06"))
                                    .periodsAbroad(List.of(
                                            PeriodAbroad.builder()
                                                    .type(PeriodAbroad.Type.ABSENT)
                                                    .from(LocalDate.parse("2025-01-10"))
                                                    .to(LocalDate.parse("2025-09-01"))
                                                    .country("US")
                                                    .build(),
                                            PeriodAbroad.builder()
                                                    .type(PeriodAbroad.Type.ABSENT)
                                                    .from(LocalDate.parse("2026-01-10"))
                                                    .country("MX")
                                                    .build()))
                                    .build())
                            .build()))
                    .containsExactlyInAnyOrder(
                            error(
                                    "personalInformation.periodsAbroad[0].country",
                                    "must be US: only the Canada-United States agreement is modelled"),
                            error(
                                    "spouseInformation.periodsAbroad[1].country",
                                    "must be US: only the Canada-United States agreement is modelled"));

            // Provincial estimated income: month outside GAIA months and missing privatePensionLoss
            assertThat(errors(GisRequest.builder()
                            .month(OCT_2026)
                            .income(Money.of(4_000))
                            .spouse(GisRequest.Spouse.WITHOUT_OAS)
                            .provincialEstimatedIncome(OntarioEstimatedIncome.builder()
                                    .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                                    .month(YearMonth.parse("2026-02"))
                                    .build())
                            .spouseProvincialEstimatedIncome(OntarioEstimatedIncome.builder()
                                    .event(GisRequest.EstimatedIncome.Event.PENSION_REDUCED)
                                    .month(YearMonth.parse("2026-09"))
                                    .build())
                            .build()))
                    .containsExactlyInAnyOrder(
                            error(
                                    "spouseProvincialEstimatedIncome.privatePensionLoss",
                                    "must not be null for a pension's loss (s. 6(3), (5): a loss of private pension"
                                            + " income)"),
                            error(
                                    "provincialEstimatedIncome.month",
                                    "is in none of the months for which the province's Act gives a statement for the"
                                            + " payment period from 2026-07"));

            // Recovering provincial entries: missing deductionBy and non-positive amount
            assertThat(errors(GisRequest.builder()
                            .month(YearMonth.parse("2027-01"))
                            .income(Money.of(4_000))
                            .recovering(GisRequest.Recovering.builder()
                                    .federal(Money.of(100))
                                    .provincial(List.of(
                                            GisRequest.ProvincialRecovery.builder()
                                                    .amount(Money.of(50))
                                                    .deductionBy(YearMonth.parse("2027-06"))
                                                    .build(),
                                            GisRequest.ProvincialRecovery.builder()
                                                    .amount(Money.of(40))
                                                    .build(),
                                            GisRequest.ProvincialRecovery.builder()
                                                    .amount(Money.ZERO)
                                                    .deductionBy(YearMonth.parse("2028-06"))
                                                    .build()))
                                    .build())
                            .build()))
                    .containsExactlyInAnyOrder(
                            error("recovering.provincial[2].amount", "must be greater than 0"),
                            error("recovering.provincial[1].deductionBy", "must not be null"));
        }

        @Test
        void rejectsInvalidRequestsAcrossAllValidators() {
            var base = singleBase(JUL_2026, Money.of(1000));
            var pi = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1960-01-01"))
                    .build();

            // 1. SurvivorWithoutSpouse
            assertThatThrownBy(() ->
                            OasTestUtils.GIS_NORMALIZER.normalize(base.withApplicant(GisRequest.Applicant.SURVIVOR)
                                    .withSpouse(GisRequest.Spouse.RECEIVES_OAS)))
                    .isInstanceOf(InvalidRequestException.class);

            // 2. SpouseEstimateWithSpouse
            var est = GisRequest.EstimatedIncome.builder()
                    .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                    .month(JUL_2026)
                    .pensionIncome(Money.ZERO)
                    .otherEmploymentIncome(Money.ZERO)
                    .otherBaseYearIncome(Money.ZERO)
                    .build();
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(base.withSpouseEstimatedIncome(est)))
                    .isInstanceOf(InvalidRequestException.class);

            // 3. EstimatedIncomeForPeriod (out of period for applicant and spouse)
            var badEst = est.withMonth(YearMonth.parse("2024-01"));
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(base.withEstimatedIncome(badEst)))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(
                            base.withSpouse(GisRequest.Spouse.RECEIVES_OAS).withSpouseEstimatedIncome(badEst)))
                    .isInstanceOf(InvalidRequestException.class);

            // 4. CaseFromPersonalInformation
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(base.withSpouseInformation(pi)))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(
                            base.withDeceasedSpouse(GisRequest.DeceasedSpouse.builder()
                                    .dateOfDeath(LocalDate.parse("2025-01-01"))
                                    .build())))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(base.withPersonalInformation(pi)
                            .withApplicant(GisRequest.Applicant.SURVIVOR)
                            .withSpouse(GisRequest.Spouse.WITHOUT_OAS)
                            .withSpousePensionFrom(OCT_2026)
                            .withSpouseBenefitInPeriod(true)
                            .withSpouseInformation(pi)
                            .withDeceasedSpouse(GisRequest.DeceasedSpouse.builder()
                                    .dateOfDeath(LocalDate.parse("2025-01-01"))
                                    .build())))
                    .isInstanceOf(InvalidRequestException.class);

            // 5. AllowanceApplication: received with approved, before birthDate, after asked year
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(
                            base.withPersonalInformation(pi.withAllowanceApproved(JUL_2026)
                                    .withAllowanceApplicationReceived(LocalDate.parse("2026-01-01")))))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(base.withPersonalInformation(
                            pi.withAllowanceApplicationReceived(LocalDate.parse("1959-01-01")))))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(base.withPersonalInformation(
                            pi.withAllowanceApplicationReceived(LocalDate.parse("2027-01-01")))))
                    .isInstanceOf(InvalidRequestException.class);

            // 6. KnownCountriesAbroad: non-US country in personalInformation & spouseInformation
            var badCountry = PeriodAbroad.builder()
                    .from(LocalDate.parse("2020-01-01"))
                    .to(LocalDate.parse("2021-01-01"))
                    .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                    .country("GB")
                    .build();
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(
                            base.withPersonalInformation(pi.withPeriodsAbroad(List.of(badCountry)))
                                    .withSpouseInformation(pi.withPeriodsAbroad(List.of(badCountry)))))
                    .isInstanceOf(InvalidRequestException.class);

            // 7. IncomeOrReturn: missing income, both income and return, employmentIncome with return,
            // spouseIncome/spouseEmploymentIncome with spouseBaseYearReturn, missing otherBaseYearIncome,
            // missing netIncomeWithoutEmploymentBusinessOrPension, paid missing/both income
            var ret = GisRequest.BaseYearReturn.builder()
                    .netIncome(Money.of(1000))
                    .build();
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(base.withIncome(null)))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(base.withBaseYearReturn(ret)
                            .withEmploymentIncome(Money.of(100))
                            .withSpouseBaseYearReturn(ret)
                            .withSpouseIncome(Money.of(100))
                            .withSpouseEmploymentIncome(Money.of(100))
                            .withPaid(GisRequest.Paid.builder()
                                    .months(List.of(GisRequest.PaidMonth.builder()
                                            .month(JUL_2026)
                                            .build()))
                                    .income(Money.of(100))
                                    .baseYearReturn(ret)
                                    .build())))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(
                            base.withEstimatedIncome(est.withOtherBaseYearIncome(null))
                                    .withSpouse(GisRequest.Spouse.RECEIVES_OAS)
                                    .withSpouseEstimatedIncome(est.withOtherBaseYearIncome(null))
                                    .withPaid(GisRequest.Paid.builder()
                                            .months(List.of(GisRequest.PaidMonth.builder()
                                                    .month(JUL_2026)
                                                    .build()))
                                            .build())))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(base.withIncome(null)
                            .withBaseYearReturn(ret)
                            .withSpouse(GisRequest.Spouse.RECEIVES_OAS)
                            .withSpouseBaseYearReturn(ret)
                            .withEstimatedIncome(est.withOtherBaseYearIncome(null))
                            .withSpouseEstimatedIncome(est.withOtherBaseYearIncome(null))))
                    .isInstanceOf(InvalidRequestException.class);

            // 8. OntarioPrivatePensionLossGiven + ProvincialEstimateInProvince
            var missingPrivateFlag = OntarioEstimatedIncome.builder()
                    .event(GisRequest.EstimatedIncome.Event.PENSION_REDUCED)
                    .month(JUL_2026)
                    .definedIncome(Money.ZERO)
                    .otherIncome(Money.ZERO)
                    .build();
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(
                            base.withProvincialEstimatedIncome(missingPrivateFlag)))
                    .isInstanceOf(InvalidRequestException.class);
            var outOfPeriodProv = OntarioEstimatedIncome.builder()
                    .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                    .month(YearMonth.parse("2026-02"))
                    .definedIncome(Money.ZERO)
                    .otherIncome(Money.ZERO)
                    .build();
            assertThatThrownBy(() ->
                            OasTestUtils.GIS_NORMALIZER.normalize(base.withProvincialEstimatedIncome(outOfPeriodProv)
                                    .withSpouse(GisRequest.Spouse.RECEIVES_OAS)
                                    .withSpouseProvincialEstimatedIncome(outOfPeriodProv)))
                    .isInstanceOf(InvalidRequestException.class);
            var otherProvStatement = mock(GisRequest.ProvincialEstimatedIncome.class);
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(
                            base.withProvincialEstimatedIncome(otherProvStatement)))
                    .isInstanceOf(InvalidRequestException.class);

            // 9. isPaidInThePeriod: paid month in another benefit year
            assertThatThrownBy(() -> OasTestUtils.GIS_NORMALIZER.normalize(base.withPaid(GisRequest.Paid.builder()
                            .months(List.of(GisRequest.PaidMonth.builder()
                                    .month(JAN_2026)
                                    .build()))
                            .income(Money.of(1000))
                            .build())))
                    .isInstanceOf(InvalidRequestException.class);
        }

        @Test
        void validatorNullGuardsReturnTrue() {
            var ctx = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);
            assertThat(new AllowanceApplication.Validator().isValid(null, ctx)).isTrue();
            assertThat(new CaseFromPersonalInformation.Validator().isValid(null, ctx))
                    .isTrue();
            assertThat(new EstimatedIncomeForPeriod.Validator().isValid(null, ctx))
                    .isTrue();
            assertThat(new IncomeOrReturn.Validator().isValid(null, ctx)).isTrue();
            assertThat(new KnownCountriesAbroad.Validator(OasTestUtils.RULES).isValid(null, ctx))
                    .isTrue();
            assertThat(new OntarioPrivatePensionLossGiven.Validator().isValid(null, ctx))
                    .isTrue();
            assertThat(new ProvincialEstimateInProvince.Validator().isValid(null, ctx))
                    .isTrue();
            assertThat(new SpouseEstimateWithSpouse.Validator().isValid(null, ctx))
                    .isTrue();
            assertThat(new SurvivorWithoutSpouse.Validator().isValid(null, ctx)).isTrue();

            var noDates = GisRequest.builder().income(Money.ZERO).build();
            assertThat(noDates.isPaidInThePeriod()).isTrue();
            var withNullPaidMonth = singleBase(JUL_2026, Money.ZERO)
                    .withPaid(GisRequest.Paid.builder()
                            .months(Arrays.asList(
                                    null, GisRequest.PaidMonth.builder().build()))
                            .income(Money.ZERO)
                            .build());
            assertThat(withNullPaidMonth.isPaidInThePeriod()).isTrue();

            // Additional null-field branches on validators
            var piNullBirth = GisRequest.PersonalInformation.builder()
                    .allowanceApplicationReceived(LocalDate.parse("2026-01-01"))
                    .build();
            assertThat(new AllowanceApplication.Validator()
                            .isValid(
                                    GisRequest.builder()
                                            .personalInformation(piNullBirth)
                                            .build(),
                                    ctx))
                    .isTrue();
            assertThat(new KnownCountriesAbroad.Validator(OasTestUtils.RULES)
                            .isValid(
                                    singleBase(JUL_2026, Money.ZERO)
                                            .withPersonalInformation(GisRequest.PersonalInformation.builder()
                                                    .birthDate(LocalDate.parse("1960-01-01"))
                                                    .periodsAbroad(Arrays.asList(
                                                            null,
                                                            PeriodAbroad.builder()
                                                                    .from(LocalDate.parse("2020-01-01"))
                                                                    .type(PeriodAbroad.Type.ABSENT)
                                                                    .build()))
                                                    .build()),
                                    ctx))
                    .isTrue();
            assertThat(new OntarioPrivatePensionLossGiven.Validator()
                            .isValid(OntarioEstimatedIncome.builder().build(), ctx))
                    .isTrue();
            assertThat(new SurvivorWithoutSpouse.Validator()
                            .isValid(
                                    singleBase(JUL_2026, Money.ZERO)
                                            .withApplicant(GisRequest.Applicant.SURVIVOR)
                                            .withSpouse(null),
                                    ctx))
                    .isTrue();
            var nullDateProv = GisRequest.builder()
                    .province(Province.ON)
                    .provincialEstimatedIncome(OntarioEstimatedIncome.builder()
                            .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                            .month(JUL_2026)
                            .build())
                    .build();
            assertThat(new ProvincialEstimateInProvince.Validator().isValid(nullDateProv, ctx))
                    .isTrue();
            assertThat(new ProvincialEstimateInProvince.Validator()
                            .isValid(GisRequest.builder().province(null).build(), ctx))
                    .isTrue();
            assertThat(new ProvincialEstimateInProvince.Validator()
                            .isValid(
                                    singleBase(JUL_2026, Money.ZERO)
                                            .withProvincialEstimatedIncome(OntarioEstimatedIncome.builder()
                                                    .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                                                    .build()),
                                    ctx))
                    .isTrue();
        }

        @Test
        void paidValidationEnforcesIncomeReturnExclusionsAndProvincialEstimate() {
            var ret = GisRequest.BaseYearReturn.builder()
                    .netIncome(Money.of(10_000))
                    .build();
            var paidMonth =
                    List.of(GisRequest.PaidMonth.builder().month(OCT_2026).build());

            // Valid: paid with baseYearReturn + spouseBaseYearReturn and zero direct amounts, plus valid ON estimate
            var validPaid = GisRequest.Paid.builder()
                    .months(paidMonth)
                    .baseYearReturn(ret)
                    .spouseBaseYearReturn(ret)
                    .provincialEstimatedIncome(OntarioEstimatedIncome.builder()
                            .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                            .month(YearMonth.parse("2026-08"))
                            .build())
                    .build();
            assertThat(errors(singleBase(OCT_2026, Money.of(5_000))
                            .withSpouse(GisRequest.Spouse.RECEIVES_OAS)
                            .withPaid(validPaid)))
                    .isEmpty();

            // Invalid: paid.employmentIncome with baseYearReturn; paid.spouseIncome and paid.spouseEmploymentIncome
            // with spouseBaseYearReturn
            assertThat(errors(singleBase(OCT_2026, Money.of(5_000))
                            .withSpouse(GisRequest.Spouse.RECEIVES_OAS)
                            .withPaid(GisRequest.Paid.builder()
                                    .months(paidMonth)
                                    .baseYearReturn(ret)
                                    .employmentIncome(Money.of(1_000))
                                    .spouseBaseYearReturn(ret)
                                    .spouseIncome(Money.of(2_000))
                                    .spouseEmploymentIncome(Money.of(500))
                                    .build())))
                    .containsExactlyInAnyOrder(
                            error("paid.employmentIncome", "must be left out with baseYearReturn"),
                            error("paid.spouseIncome", "must be left out with spouseBaseYearReturn"),
                            error("paid.spouseEmploymentIncome", "must be left out with spouseBaseYearReturn"));

            // Invalid: paid.provincialEstimatedIncome out of period
            assertThat(errors(singleBase(OCT_2026, Money.of(5_000))
                            .withPaid(GisRequest.Paid.builder()
                                    .months(paidMonth)
                                    .income(Money.of(5_000))
                                    .provincialEstimatedIncome(OntarioEstimatedIncome.builder()
                                            .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                                            .month(YearMonth.parse("2026-02"))
                                            .build())
                                    .build())))
                    .containsExactly(error(
                            "paid.provincialEstimatedIncome.month",
                            "is in none of the months for which the province's Act gives a statement for the payment"
                                    + " period from 2026-07"));

            // Invalid: paid.provincialEstimatedIncome for another province
            var otherProvStatement = mock(GisRequest.ProvincialEstimatedIncome.class);
            assertThat(errors(singleBase(OCT_2026, Money.of(5_000))
                            .withPaid(GisRequest.Paid.builder()
                                    .months(paidMonth)
                                    .income(Money.of(5_000))
                                    .provincialEstimatedIncome(otherProvStatement)
                                    .build())))
                    .containsExactly(error("paid.provincialEstimatedIncome", "must be the request's province's, ON"));
        }

        @Test
        void exercisesRemainingCalculatorEligibilityAndOntarioStatementBranches() {
            // 1. pensionPaid with personalInformation + recovering: applicant OAS starts mid-year, dies Oct 2026;
            // spouse is Allowance-aged (62) and becomes survivor in Nov 2026 -> exercises pensionPaid(facts),
            // month(!alive), spouseBenefit(after death -> survivorAllowance), and pension recovery!
            var dyingPensioner = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1961-02-10"))
                    .oasPensionFrom(YearMonth.parse("2026-03"))
                    .dateOfDeath(LocalDate.parse("2026-10-15"))
                    .build();
            var allowanceSpouse = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1964-01-10"))
                    .build();
            var coupleWithDeath = GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .income(Money.ZERO)
                    .spouseIncome(Money.ZERO)
                    .personalInformation(dyingPensioner)
                    .spouseInformation(allowanceSpouse)
                    .recovering(GisRequest.Recovering.builder()
                            .federal(Money.of(10000))
                            .build())
                    .build();
            var deathResp = OasTestUtils.calculateGis(coupleWithDeath);
            assertThat(deathResp.month(YearMonth.parse("2026-11")).gis().total())
                    .isEqualTo(Money.ZERO);
            assertThat(deathResp.month(JUL_2026).withheld().pension().isPositive())
                    .isTrue();

            // 2. Survivor with federal recovering -> pensionPaid(applicant != PENSIONER) returns ZERO
            var survivorRecovering = GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .applicant(GisRequest.Applicant.SURVIVOR)
                    .income(Money.ZERO)
                    .recovering(GisRequest.Recovering.builder()
                            .federal(Money.of(5000))
                            .build())
                    .build();
            assertThat(OasTestUtils.calculateGis(survivorRecovering)
                            .month(JUL_2026)
                            .withheld()
                            .pension())
                    .isEqualTo(Money.ZERO);

            // 3. Spouse without OAS who starts OAS in Sept 2026 (both standalone spousePensionFrom & facts-based)
            var spouseStartsMidYear = GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .spouse(GisRequest.Spouse.WITHOUT_OAS)
                    .spousePensionFrom(YearMonth.parse("2026-09"))
                    .income(Money.ZERO)
                    .build();
            assertThat(OasTestUtils.calculateGis(spouseStartsMidYear)
                            .month(YearMonth.parse("2026-09"))
                            .gis()
                            .total()
                            .isPositive())
                    .isTrue();

            var spouseAbroad = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1960-01-10"))
                    .oasPensionFrom(YearMonth.parse("2025-02"))
                    .periodsAbroad(List.of(PeriodAbroad.builder()
                            .from(LocalDate.parse("2025-06-01"))
                            .type(PeriodAbroad.Type.ABSENT)
                            .country("US")
                            .build()))
                    .build();
            var applicantNoOas = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1963-01-10"))
                    .build();
            // Spouse's supplementPayable is false (abroad > 6 months) -> applicant gets no Allowance
            assertThat(OasTestUtils.calculateGis(GisRequest.builder()
                                    .month(JUL_2026)
                                    .province(Province.ON)
                                    .income(Money.ZERO)
                                    .personalInformation(applicantNoOas)
                                    .spouseInformation(spouseAbroad)
                                    .build())
                            .month(JUL_2026)
                            .findAllowance())
                    .isEmpty();

            // 4. OntarioStatementOfEstimatedIncome.filed branches: base year cessation, Jan-Mar empty, missing year,
            // non-falling private pension
            var fiscal = BenefitYear.of(JUL_2026);
            var zeros12 = List.of(
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO);
            var estYear = ProvincialGisSupplement.EstimatedYear.builder()
                    .asThough(ProvincialGisSupplement.YearReturn.builder()
                            .year(Year.of(2026))
                            .filed(GisRequest.BaseYearReturn.builder()
                                    .netIncome(Money.of(1000))
                                    .build())
                            .build())
                    .oasBenefits(zeros12)
                    .provincialSupplements(zeros12)
                    .cppBenefits(zeros12)
                    .cppSurvivorAndDisabilityPensions(zeros12)
                    .usSocialSecurityBenefits(zeros12)
                    .build();
            assertThat(OasTestUtils.ONTARIO_GAINS.statement(
                            fiscal,
                            GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT,
                            YearMonth.parse("2025-06"),
                            _ -> Optional.of(estYear)))
                    .isPresent();
            assertThat(OasTestUtils.ONTARIO_GAINS.statement(
                            fiscal,
                            GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT,
                            YearMonth.parse("2026-02"),
                            _ -> Optional.of(estYear)))
                    .isEmpty();
            assertThat(OasTestUtils.ONTARIO_GAINS.statement(
                            fiscal,
                            GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT,
                            YearMonth.parse("2026-08"),
                            _ -> Optional.empty()))
                    .isEmpty();
            assertThat(OasTestUtils.ONTARIO_GAINS.statement(
                            fiscal,
                            GisRequest.EstimatedIncome.Event.PENSION_REDUCED,
                            YearMonth.parse("2026-08"),
                            _ -> Optional.of(estYear)))
                    .isEmpty();

            // 5. OntarioGains indexing: deflation then recovery (stoppedBySubsectionFive -> b = lastAdjusted)
            var mixedPrices = InflationIndex.of(
                    Year.of(2026),
                    Rate.ZERO,
                    Map.of(
                            Year.of(2027), Rate.of("-0.05"),
                            Year.of(2028), Rate.of("0.0001"),
                            Year.of(2029), Rate.of("0.10")));
            assertThat(OasTestUtils.ONTARIO_GAINS
                            .maximumMonthly(YearMonth.parse("2031-07"), mixedPrices)
                            .isPositive())
                    .isTrue();

            // 6. OntarioGains: ABOVE_SHOWN with no shortfall (0 recovery), plus 0% inflation (ratio == 1)
            var noRecovery = OasTestUtils.ONTARIO_GAINS.adjustments(
                    Map.of(JUL_2026, Money.ZERO),
                    Map.of(JUL_2026, Money.ZERO),
                    ProvincialGisSupplement.ActualIncome.ABOVE_SHOWN);
            assertThat(noRecovery.getFirst().recovery()).isEqualTo(Money.ZERO);
            assertThat(OasTestUtils.ONTARIO_GAINS
                            .maximumMonthly(YearMonth.parse("2028-07"), InflationIndex.of(Year.of(2026), Rate.ZERO))
                            .isPositive())
                    .isTrue();
        }

        @Test
        void exercisesFinalEligibilityAndSpouseBenefitBranches() {
            // 1. Dying pensioner in Aug 2026; spouse turns 60 in Sept 2026 (Allowance age starts Oct 2026 -> survivor
            // after applicant's death!). In Jul 2026, spouseBenefit scans to Oct 2026 after applicant's death.
            var diesAug = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1960-01-10"))
                    .oasPensionFrom(YearMonth.parse("2025-02"))
                    .dateOfDeath(LocalDate.parse("2026-08-15"))
                    .build();
            var turns60Sep = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1966-09-10"))
                    .build();
            var survivorAfterDeath = OasTestUtils.calculateGis(GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .income(Money.ZERO)
                    .spouseIncome(Money.ZERO)
                    .personalInformation(diesAug)
                    .spouseInformation(turns60Sep)
                    .build());
            assertThat(survivorAfterDeath.month(JUL_2026).gis().total().isPositive())
                    .isTrue();

            // 2. Spouse starts OAS in Nov 2026 (later in the same payment period) -> exercises spousePensionFrom &
            // spouseBenefit(pensionPaid == true)
            var spouseStartsNov = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1961-10-10"))
                    .oasPensionFrom(YearMonth.parse("2026-11"))
                    .build();
            var pensioner = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1958-01-10"))
                    .oasPensionFrom(YearMonth.parse("2023-02"))
                    .build();
            assertThat(OasTestUtils.calculateGis(GisRequest.builder()
                                    .month(JUL_2026)
                                    .province(Province.ON)
                                    .income(Money.ZERO)
                                    .spouseIncome(Money.ZERO)
                                    .personalInformation(pensioner)
                                    .spouseInformation(spouseStartsNov)
                                    .build())
                            .month(JUL_2026)
                            .gis()
                            .total()
                            .isPositive())
                    .isTrue();

            // 3. CEASED_TO_RESIDE that ends mid-month (resumes residence in time for supplementPayable) + multiple
            // periods abroad before & after 65 for resides() and entitled() loop
            var returning = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1963-03-10"))
                    .residencyYears(15)
                    .allowanceApplicationReceived(LocalDate.parse("2025-05-01"))
                    .periodsAbroad(List.of(
                            PeriodAbroad.builder()
                                    .from(LocalDate.parse("2020-01-01"))
                                    .to(LocalDate.parse("2021-01-01"))
                                    .type(PeriodAbroad.Type.ABSENT)
                                    .country("US")
                                    .build(),
                            PeriodAbroad.builder()
                                    .from(LocalDate.parse("2022-01-01"))
                                    .to(LocalDate.parse("2022-09-01"))
                                    .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                                    .country("US")
                                    .build(),
                            PeriodAbroad.builder()
                                    .from(LocalDate.parse("2023-02-01"))
                                    .to(LocalDate.parse("2023-06-01"))
                                    .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                                    .country("US")
                                    .build(),
                            PeriodAbroad.builder()
                                    .from(LocalDate.parse("2029-01-01"))
                                    .to(LocalDate.parse("2030-01-01"))
                                    .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                                    .country("US")
                                    .build()))
                    .build();
            var returningResp = OasTestUtils.calculateGis(GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .income(Money.ZERO)
                    .personalInformation(returning)
                    .deceasedSpouse(GisRequest.DeceasedSpouse.builder()
                            .dateOfDeath(LocalDate.parse("2025-11-10"))
                            .oasPensionFrom(YearMonth.parse("2024-01"))
                            .build())
                    .build());
            assertThat(returningResp.month(JUL_2026).findSurvivorAllowance()).isPresent();

            // 4. Pensioner resuming residence mid-month after >6 months non-residence -> supplementPayable true
            var pensionerResumes = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1958-01-10"))
                    .oasPensionFrom(YearMonth.parse("2023-02"))
                    .periodsAbroad(List.of(PeriodAbroad.builder()
                            .from(LocalDate.parse("2025-10-01"))
                            .to(LocalDate.parse("2026-07-15"))
                            .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                            .country("US")
                            .build()))
                    .build();
            assertThat(OasTestUtils.calculateGis(GisRequest.builder()
                                    .month(JUL_2026)
                                    .province(Province.ON)
                                    .income(Money.ZERO)
                                    .personalInformation(pensionerResumes)
                                    .build())
                            .month(JUL_2026)
                            .gis()
                            .total()
                            .isPositive())
                    .isTrue();

            // 5. Survivor > 65 (allowanceAge false) + allowanceApproved <= death where joint does NOT cover death
            var olderSurvivor = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1955-01-10"))
                    .allowanceApproved(YearMonth.parse("2016-01"))
                    .build();
            assertThat(OasTestUtils.calculateGis(GisRequest.builder()
                                    .month(JUL_2026)
                                    .province(Province.ON)
                                    .income(Money.ZERO)
                                    .personalInformation(olderSurvivor)
                                    .deceasedSpouse(GisRequest.DeceasedSpouse.builder()
                                            .dateOfDeath(LocalDate.parse("2025-11-10"))
                                            .build())
                                    .build())
                            .month(JUL_2026)
                            .findSurvivorAllowance())
                    .isEmpty();

            // 6. ProvincialRecovery.withheldIn with continuesOnceBegun = false; GisRequest.isPaidInThePeriod with year
            var rec = GisRequest.ProvincialRecovery.builder()
                    .amount(Money.of(10))
                    .deductionBy(JAN_2026)
                    .begun(true)
                    .build();
            assertThat(rec.withheldIn(JUL_2026, false)).isFalse();
            assertThat(GisRequest.builder()
                            .year(Year.of(2026))
                            .income(Money.ZERO)
                            .paid(GisRequest.Paid.builder()
                                    .months(List.of(GisRequest.PaidMonth.builder()
                                            .month(JAN_2026)
                                            .build()))
                                    .income(Money.ZERO)
                                    .build())
                            .build()
                            .isPaidInThePeriod())
                    .isTrue();

            // 7. OntarioStatementOfEstimatedIncome: PENSION_REDUCED with missing year for current or prior month
            var fiscal = BenefitYear.of(JUL_2026);
            assertThat(OasTestUtils.ONTARIO_GAINS.statement(
                            fiscal,
                            GisRequest.EstimatedIncome.Event.PENSION_REDUCED,
                            YearMonth.parse("2026-01"),
                            _ -> Optional.empty()))
                    .isEmpty();
            var zeros12 = List.of(
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO,
                    Money.ZERO);
            var estYear = ProvincialGisSupplement.EstimatedYear.builder()
                    .asThough(ProvincialGisSupplement.YearReturn.builder()
                            .year(Year.of(2026))
                            .filed(GisRequest.BaseYearReturn.builder()
                                    .netIncome(Money.of(1000))
                                    .build())
                            .build())
                    .oasBenefits(zeros12)
                    .provincialSupplements(zeros12)
                    .cppBenefits(zeros12)
                    .cppSurvivorAndDisabilityPensions(zeros12)
                    .usSocialSecurityBenefits(zeros12)
                    .build();
            assertThat(OasTestUtils.ONTARIO_GAINS.statement(
                            fiscal,
                            GisRequest.EstimatedIncome.Event.PENSION_REDUCED,
                            YearMonth.parse("2026-01"),
                            y -> y.equals(Year.of(2026)) ? Optional.of(estYear) : Optional.empty()))
                    .isEmpty();
            assertThat(ProvincialGisSupplement.EstimatedYear.fell(Money.of(100), Money.of(100)))
                    .isFalse();

            // 8. High-income couple with Allowance-aged spouse (spouseAllowanceIn == 0), plus remarried survivor
            // after applicant's death (survivorIn == false in spouseBenefit)
            var highIncomeCouple = OasTestUtils.calculateGis(GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .income(Money.of(50000))
                    .spouseIncome(Money.of(50000))
                    .personalInformation(pensioner)
                    .spouseInformation(GisRequest.PersonalInformation.builder()
                            .birthDate(LocalDate.parse("1964-01-10"))
                            .build())
                    .build());
            assertThat(highIncomeCouple.month(JUL_2026).gis().total()).isEqualTo(Money.ZERO);

            var remarriedSpouse = turns60Sep.withMarriedSinceDeath(LocalDate.parse("2026-09-01"));
            assertThat(OasTestUtils.calculateGis(GisRequest.builder()
                                    .month(JUL_2026)
                                    .province(Province.ON)
                                    .income(Money.ZERO)
                                    .spouseIncome(Money.ZERO)
                                    .personalInformation(diesAug)
                                    .spouseInformation(remarriedSpouse)
                                    .build())
                            .month(JUL_2026)
                            .gis()
                            .total()
                            .isPositive())
                    .isTrue();

            // 9. Returning to Canada after 60th birthday with <20y residence -> exercises entitled() while-loop
            var awayAt60 = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1964-03-10"))
                    .residencyYears(15)
                    .periodsAbroad(List.of(
                            PeriodAbroad.builder()
                                    .from(LocalDate.parse("2020-01-01"))
                                    .to(LocalDate.parse("2021-01-01"))
                                    .type(PeriodAbroad.Type.ABSENT)
                                    .country("US")
                                    .build(),
                            PeriodAbroad.builder()
                                    .from(LocalDate.parse("2022-01-01"))
                                    .to(LocalDate.parse("2022-06-01"))
                                    .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                                    .country("US")
                                    .build(),
                            PeriodAbroad.builder()
                                    .from(LocalDate.parse("2023-06-01"))
                                    .to(LocalDate.parse("2024-08-01"))
                                    .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                                    .country("US")
                                    .build()))
                    .build();
            assertThat(OasTestUtils.calculateGis(GisRequest.builder()
                                    .month(JUL_2026)
                                    .province(Province.ON)
                                    .income(Money.ZERO)
                                    .personalInformation(awayAt60)
                                    .deceasedSpouse(GisRequest.DeceasedSpouse.builder()
                                            .dateOfDeath(LocalDate.parse("2023-01-10"))
                                            .build())
                                    .build())
                            .month(JUL_2026)
                            .findSurvivorAllowance())
                    .isPresent();

            // 10. SpouseEstimateWithSpouse with spouseInformation; EstimatedIncome.isForPeriod after period
            var ctx = mock(ConstraintValidatorContext.class, RETURNS_DEEP_STUBS);
            var est = GisRequest.EstimatedIncome.builder()
                    .event(GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT)
                    .month(YearMonth.parse("2027-08"))
                    .pensionIncome(Money.ZERO)
                    .otherEmploymentIncome(Money.ZERO)
                    .otherBaseYearIncome(Money.ZERO)
                    .build();
            assertThat(est.isForPeriod(fiscal)).isFalse();
            assertThat(StatementOfEstimatedIncome.in(fiscal, est)).isEmpty();
            assertThat(new SpouseEstimateWithSpouse.Validator()
                            .isValid(
                                    GisRequest.builder()
                                            .spouseInformation(turns60Sep)
                                            .spouseEstimatedIncome(est)
                                            .build(),
                                    ctx))
                    .isTrue();
            assertThat(new EstimatedIncomeForPeriod.Validator()
                            .isValid(GisRequest.builder().estimatedIncome(est).build(), ctx))
                    .isTrue();
            assertThat(new KnownCountriesAbroad.Validator(OasTestUtils.RULES)
                            .isValid(
                                    GisRequest.builder()
                                            .personalInformation(turns60Sep.withPeriodsAbroad(null))
                                            .build(),
                                    ctx))
                    .isTrue();
        }

        @Test
        void receivesAllowanceTopUpRespectsSpouseDeathAbsenceAndAgeInLaterMonths() {
            // At couple income $8,496 and spouseResidencyYears = 2 (factor 0.2): Q3 2026 Allowance is $0, while Q4
            // 2026 CPI indexing would raise a hypothetical Allowance to $2.00; Alex's s. 12.1(1) C(b) top-up is
            // $127.97.
            var alex = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1955-02-01"))
                    .oasPensionFrom(YearMonth.parse("2020-03"))
                    .build();
            var base = GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .income(Money.of(8496))
                    .spouseResidencyYears(2)
                    .personalInformation(alex)
                    .build();

            // Spouse dies in Aug 2026 before Q4 indexing -> no benefit in period -> top-up paid in Jul 2026
            var spouseDies =
                    OasTestUtils.calculateGis(base.withSpouseInformation(GisRequest.PersonalInformation.builder()
                            .birthDate(LocalDate.parse("1964-06-01"))
                            .dateOfDeath(LocalDate.parse("2026-08-15"))
                            .build()));
            assertThat(spouseDies.month(JUL_2026).gis().topUp()).isEqualTo(Money.of("127.97"));

            // Spouse absent > 6 months starting Sep 2026 (left Feb 2026) -> barred before Q4 -> top-up paid in Jul 2026
            var spouseAbroad =
                    OasTestUtils.calculateGis(base.withSpouseInformation(GisRequest.PersonalInformation.builder()
                            .birthDate(LocalDate.parse("1964-06-01"))
                            .periodsAbroad(List.of(PeriodAbroad.builder()
                                    .type(PeriodAbroad.Type.ABSENT)
                                    .from(LocalDate.parse("2026-02-15"))
                                    .country("US")
                                    .build()))
                            .build()));
            assertThat(spouseAbroad.month(JUL_2026).gis().topUp()).isEqualTo(Money.of("127.97"));

            // Spouse turns 65 in Aug 2026 without OAS -> no longer Allowance-aged in Q4 -> top-up paid in Jul 2026
            var spouseTurns65 =
                    OasTestUtils.calculateGis(base.withSpouseInformation(GisRequest.PersonalInformation.builder()
                            .birthDate(LocalDate.parse("1961-08-15"))
                            .build()));
            assertThat(spouseTurns65.month(JUL_2026).gis().topUp()).isEqualTo(Money.of("127.97"));

            // Control: spouse stays alive, in Canada, and Allowance-aged in Q4 -> gets $2.00 in Oct -> no top-up in Jul
            var spouseReceivesInQ4 =
                    OasTestUtils.calculateGis(base.withSpouseInformation(GisRequest.PersonalInformation.builder()
                            .birthDate(LocalDate.parse("1964-06-01"))
                            .build()));
            assertThat(spouseReceivesInQ4
                            .month(OCT_2026)
                            .findSpouseAllowance()
                            .orElseThrow()
                            .total())
                    .isEqualTo(Money.of(2));
            assertThat(spouseReceivesInQ4.month(JUL_2026).gis().topUp()).isEqualTo(Money.ZERO);
        }

        @Test
        void spouseBenefitSurvivorAllowanceUsesSpouseSpecialQualifyingFactor() {
            // Alex dies Aug 2026; Sam (born 1964) has spouseResidencyYears = 2 (factor 0.2).
            // With spouseIncome = $10,000, survivor Allowance is $0 under factor 0.2 (would be > $0 under Factor.ONE),
            // so no benefit may be paid to Sam in the period and Alex gets the $111.97 top-up in Jul 2026.
            var dyingAlex = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1955-02-01"))
                    .oasPensionFrom(YearMonth.parse("2020-03"))
                    .dateOfDeath(LocalDate.parse("2026-08-15"))
                    .build();
            var sam = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1964-06-01"))
                    .build();
            var nilSurvivor = OasTestUtils.calculateGis(GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .income(Money.ZERO)
                    .spouseIncome(Money.of(10000))
                    .spouseResidencyYears(2)
                    .personalInformation(dyingAlex)
                    .spouseInformation(sam)
                    .build());
            assertThat(nilSurvivor
                            .month(JUL_2026)
                            .findEligibility()
                            .orElseThrow()
                            .spouseBenefitInPeriod())
                    .isFalse();
            assertThat(nilSurvivor.month(JUL_2026).gis().topUp()).isEqualTo(Money.of("111.97"));

            // Control: when the income is Alex's ($8,496) and Sam's own income is $0, Sam gets a positive survivor
            // Allowance in Sep 2026 even at factor 0.2 -> spouseBenefitInPeriod is true -> no top-up in Jul 2026.
            var positiveSurvivor = OasTestUtils.calculateGis(GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .income(Money.of(8496))
                    .spouseIncome(Money.ZERO)
                    .spouseResidencyYears(2)
                    .personalInformation(dyingAlex)
                    .spouseInformation(sam)
                    .build());
            assertThat(positiveSurvivor
                            .month(JUL_2026)
                            .findEligibility()
                            .orElseThrow()
                            .spouseBenefitInPeriod())
                    .isTrue();
            assertThat(positiveSurvivor.month(JUL_2026).gis().topUp()).isEqualTo(Money.ZERO);
        }

        @Test
        void personalInformationFallbacksForResidencyYearsAndAge75FullPension() {
            // 1. personalInformation.residencyYears fallback (20y partial pensioner, no top-level residencyYears)
            var partialUnder75 = OasTestUtils.calculateGis(GisRequest.builder()
                    .month(OCT_2026)
                    .province(Province.ON)
                    .income(Money.ZERO)
                    .personalInformation(GisRequest.PersonalInformation.builder()
                            .birthDate(LocalDate.parse("1955-02-01"))
                            .oasPensionFrom(YearMonth.parse("2020-03"))
                            .residencyYears(20)
                            .build())
                    .build());
            // Oct 2026: full OAS $762.50, 20/40 own $381.25 -> GIS base $962.49 + $381.25 = $1,343.74
            assertThat(partialUnder75.month(OCT_2026).gis().base()).isEqualTo(Money.of("1343.74"));
            assertThat(partialUnder75.month(OCT_2026).gis().topUp()).isEqualTo(Money.of("176.41"));

            // Explicit top-level residencyYears takes precedence over personalInformation.residencyYears
            var explicitResidency = OasTestUtils.calculateGis(GisRequest.builder()
                    .month(OCT_2026)
                    .province(Province.ON)
                    .income(Money.ZERO)
                    .residencyYears(40)
                    .personalInformation(GisRequest.PersonalInformation.builder()
                            .birthDate(LocalDate.parse("1955-02-01"))
                            .oasPensionFrom(YearMonth.parse("2020-03"))
                            .residencyYears(20)
                            .build())
                    .build());
            assertThat(explicitResidency.month(OCT_2026).gis().base()).isEqualTo(Money.of("962.49"));

            // 2. spouseInformation.residencyYears fallback and explicit spouseResidencyYears precedence
            var qualifiedSpouse = GisRequest.builder()
                    .month(OCT_2026)
                    .province(Province.ON)
                    .income(Money.ZERO)
                    .personalInformation(GisRequest.PersonalInformation.builder()
                            .birthDate(LocalDate.parse("1955-02-01"))
                            .oasPensionFrom(YearMonth.parse("2020-03"))
                            .build())
                    .spouseInformation(GisRequest.PersonalInformation.builder()
                            .birthDate(LocalDate.parse("1964-06-01"))
                            .residencyYears(40)
                            .build())
                    .build();
            // Full 10/10 factor from spouseInformation.residencyYears(40): $762.50 + $635.57 + $49.99 = $1,448.06
            assertThat(OasTestUtils.calculateGis(qualifiedSpouse)
                            .month(OCT_2026)
                            .findSpouseAllowance()
                            .orElseThrow()
                            .total())
                    .isEqualTo(Money.of("1448.06"));
            // Explicit spouseResidencyYears(8) overrides spouseInformation -> 8/10 factor: $1,118.46 + $39.99 =
            // $1,158.45
            assertThat(OasTestUtils.calculateGis(qualifiedSpouse.withSpouseResidencyYears(8))
                            .month(OCT_2026)
                            .findSpouseAllowance()
                            .orElseThrow()
                            .total())
                    .isEqualTo(Money.of("1158.45"));

            // 3. 75+ 10% fullOasPension fallback on a partial-residence pensioner turning 75 in Sep 2026
            var turns75Sep = GisRequest.PersonalInformation.builder()
                    .birthDate(LocalDate.parse("1951-09-15"))
                    .oasPensionFrom(YearMonth.parse("2016-10"))
                    .residencyYears(20)
                    .build();
            var partialAt75 = OasTestUtils.calculateGis(GisRequest.builder()
                    .month(OCT_2026)
                    .province(Province.ON)
                    .income(Money.ZERO)
                    .personalInformation(turns75Sep)
                    .build());
            // Sep 2026 (75th birthday month, no 10% yet): full $751.97, own $375.99 -> base $949.20 + $375.98 =
            // $1,325.18
            assertThat(partialAt75.month(YearMonth.parse("2026-09")).gis().base())
                    .isEqualTo(Money.of("1325.18"));
            // Oct 2026 (month after 75th birthday, +10%): full $838.75, own $419.38 -> base $962.49 + $419.37 =
            // $1,381.86
            assertThat(partialAt75.month(OCT_2026).gis().base()).isEqualTo(Money.of("1381.86"));

            // 4. 75+ 10% fallback in Ontario GAINS (12 x $838.75 = $10,065 exemption) and in pensionPaid recovery
            var gains75Plus = OasTestUtils.calculateGis(GisRequest.builder()
                    .month(OCT_2026)
                    .province(Province.ON)
                    .income(Money.of(10065))
                    .personalInformation(turns75Sep.withResidencyYears(40))
                    .spouseInformation(GisRequest.PersonalInformation.builder()
                            .birthDate(LocalDate.parse("1971-01-10"))
                            .build())
                    .build());
            assertThat(gains75Plus.month(OCT_2026).provincialSupplement()).isEqualTo(Money.of(92));

            var recovery75Plus = OasTestUtils.calculateGis(GisRequest.builder()
                    .month(OCT_2026)
                    .province(Province.ON)
                    .income(Money.of(30000))
                    .personalInformation(turns75Sep.withResidencyYears(40))
                    .recovering(GisRequest.Recovering.builder()
                            .federal(Money.of(1000))
                            .build())
                    .build());
            assertThat(recovery75Plus.month(OCT_2026).withheld().pension()).isEqualTo(Money.of("838.75"));
        }

        @Test
        void receivesAllowanceSameQuarterSpousePensionPaysTopUpEvenWhenNextQuarterAllowanceWouldBePositive() {
            // At couple income $8,496 and spouseResidencyYears = 2 (factor 0.2): Q3 2026 Allowance is $0, while Q4
            // 2026 CPI indexing would give a $2.00 Allowance. With spousePensionFrom = 2026-09 (same payment quarter),
            // s. 12.1(2) gives the $127.97 top-up in Jul and Aug 2026 without scanning Q4.
            var base = GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .spouse(GisRequest.Spouse.RECEIVES_ALLOWANCE)
                    .income(Money.of(8496))
                    .spouseResidencyYears(2)
                    .build();

            var withoutPension = OasTestUtils.calculateGis(base);
            assertThat(withoutPension.month(JUL_2026).gis().topUp()).isEqualTo(Money.ZERO);

            var sameQuarter = OasTestUtils.calculateGis(base.withSpousePensionFrom(YearMonth.parse("2026-09")));
            assertThat(sameQuarter.month(JUL_2026).gis().topUp()).isEqualTo(Money.of("127.97"));
            assertThat(sameQuarter.month(YearMonth.parse("2026-08")).gis().topUp())
                    .isEqualTo(Money.of("127.97"));

            // Control: spousePensionFrom in Q4 (later quarter of same period) -> no s. 12.1(2) top-up in Jul 2026.
            var laterQuarter = OasTestUtils.calculateGis(base.withSpousePensionFrom(OCT_2026));
            assertThat(laterQuarter.month(JUL_2026).gis().topUp()).isEqualTo(Money.ZERO);

            // Control: spousePensionFrom in next payment period -> scan checks months before spousePensionFrom.
            var nextPeriod = OasTestUtils.calculateGis(
                    base.withIncome(Money.of(50000)).withSpousePensionFrom(YearMonth.parse("2027-08")));
            assertThat(nextPeriod.month(JUL_2026).gis().topUp()).isEqualTo(Money.ZERO);
        }

        @Test
        void receivesAllowanceSameQuarterSpousePensionIncludesTopUpInPartTwoFloor() {
            // OAS Act ss. 12.1(2) and 22(6): with positive Allowance (spouseResidencyYears = 5, couple income $14,000),
            // Part II's floor binds; a same-quarter spousePensionFrom adds s. 12.1(2)'s top-up to Part II's floor.
            var base = GisRequest.builder()
                    .month(JUL_2026)
                    .province(Province.ON)
                    .spouse(GisRequest.Spouse.RECEIVES_ALLOWANCE)
                    .income(Money.of(14000))
                    .spouseResidencyYears(5)
                    .build();

            var withoutPension = OasTestUtils.calculateGis(base).month(JUL_2026);
            var sameQuarter = OasTestUtils.calculateGis(base.withSpousePensionFrom(YearMonth.parse("2026-09")))
                    .month(JUL_2026);

            assertThat(withoutPension.findSpouseAllowance().orElseThrow().total())
                    .isGreaterThan(Money.ZERO);
            assertThat(withoutPension.gis().topUp()).isEqualTo(Money.ZERO);
            assertThat(sameQuarter.gis().topUp()).isGreaterThan(Money.ZERO);
            assertThat(sameQuarter.gis().total())
                    .isGreaterThan(withoutPension.gis().total());
        }
    }
}
