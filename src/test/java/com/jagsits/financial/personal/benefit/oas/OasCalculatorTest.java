package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.personal.benefit.oas.OasTestUtils.calculate;

import com.jagsits.financial.common.AgreementPeriod;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.StatusOnJuly1977;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.benefit.oas.OasCalculator.Death;
import com.jagsits.financial.personal.benefit.oas.OasCalculator.EachAgeResponse;
import com.jagsits.financial.personal.benefit.oas.OasCalculator.OneStart;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Pure JUnit unit, boundary, agreement, suspension, grandfathering, and validation tests for
 * {@link DefaultOasCalculator} and its OAS validators (zero Spring).
 */
class OasCalculatorTest implements WithAssertions {

    @Test
    void eachAgeEstimatesDeferralIncreaseAt75RecoveryTaxAndTablesUsed() {
        var response = (EachAgeResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .starts(OasCalculator.EachAge.builder().build())
                .otherNetIncome(Money.of(120_000))
                .prices(InflationIndexRequest.builder()
                        .base(Year.of(2026))
                        .rate(Rate.of("0.02"))
                        .build())
                .build());
        assertThat(response.earliestAge()).isEqualTo(65);
        assertThat(response.latestAge()).isEqualTo(70);
        assertThat(response.increaseAge()).isEqualTo(75);
        assertThat(response.estimates()).hasSize(6);

        var at65 = response.estimates().getFirst().estimate();
        var at70 = response.estimates().getLast().estimate();
        assertThat(at65.startAge()).isEqualTo(65);
        assertThat(at70.startAge()).isEqualTo(70);
        assertThat(at65.payable()).isTrue();
        assertThat(at65.residencyYears()).isEqualTo(40);
        assertThat(at65.deferralIncreaseRate()).isEqualTo(Rate.ZERO);
        assertThat(at65.nominal().monthlyFrom75().isGreaterThan(at65.nominal().monthly()))
                .isTrue();
        assertThat(at65.real().annual().gross()).isEqualTo(at65.real().monthly().times(12));
        // High otherNetIncome triggers Part I.2 recovery tax
        assertThat(at65.nominal().annual().recovery().isPositive()).isTrue();
        assertThat(response.engine().tablesUsed().read())
                .noneMatch(t -> t.type().name().equals("OAS_AGREEMENTS"));

        // 60 months deferred = 36% increase
        assertThat(at70.deferredMonths()).isEqualTo(60);
        assertThat(at70.deferralIncreaseRate()).isEqualTo(Rate.of("0.36"));
        assertThat(response.estimates().getLast().breakEvenVs65()).isNotNull();
        assertThat(OasTestUtils.CALCULATOR.tablesUsed(Year.of(2026)).read()).isNotEmpty();
    }

    @Test
    void oneStartScheduleDeathCutoffAndPreStoredMonthClamping() {
        // Born 1961-06-15 -> first payment 2026-07, dies 2026-09: paid Jul-Sep, zero Oct-Dec
        var response = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .scheduleUntil(YearMonth.parse("2026-12"))
                        .death(Death.builder().month(YearMonth.parse("2026-09")).build())
                        .build())
                .build());
        assertThat(response.schedule()).hasSize(6);
        assertThat(response.schedule().get(2).paid().isPositive()).isTrue(); // 2026-09
        assertThat(response.schedule().get(3).paid()).isEqualTo(Money.ZERO); // 2026-10

        // Born 1950-01-10 -> first payment 2015-02 (before first stored OAS month 2025-07): schedule starts at 2025-07
        var preStored = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1950-01-10"))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2015-02"))
                        .scheduleUntil(YearMonth.parse("2025-09"))
                        .build())
                .build());
        assertThat(preStored.schedule()).hasSize(3);
        assertThat(preStored.schedule().getFirst().month()).isEqualTo(YearMonth.parse("2025-07"));
        assertThat(preStored.pension().firstFullYear()).isEqualTo(Year.of(2026));
    }

    @Test
    void partialPensionIneligibleBelowTenYearsAndSuspensionsAbroad() {
        // 8 years in Canada -> not payable at 65
        var ineligible = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(8)
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .scheduleUntil(YearMonth.parse("2026-12"))
                        .build())
                .build());
        assertThat(ineligible.pension().payable()).isFalse();
        assertThat(ineligible.pension().deferralIncreaseRate()).isEqualTo(Rate.ZERO);
        assertThat(ineligible.pension().suspensions()).isEmpty();
        assertThat(ineligible.schedule().getFirst().paid()).isEqualTo(Money.ZERO);

        // 15 years in Canada (< 20): ceases to reside in 2026-08, returns 2027-06 -> suspended starting 6 months after
        // leaving (2027-02) until return (2027-06)
        var suspended = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(15)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                        .from(LocalDate.parse("2026-08-01"))
                        .to(LocalDate.parse("2027-06-01"))
                        .country("US")
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .scheduleUntil(YearMonth.parse("2027-07"))
                        .build())
                .build());
        assertThat(suspended.pension().payable()).isTrue();
        assertThat(suspended.pension().suspensions()).isNotEmpty();

        // 25 years in Canada (>= 20): payable abroad without suspension
        var payableAbroad = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(25)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2026-08-01"))
                        .to(LocalDate.parse("2028-01-01"))
                        .country("US")
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .build())
                .build());
        assertThat(payableAbroad.pension().payable()).isTrue();
        assertThat(payableAbroad.pension().suspensions()).isEmpty();
    }

    @Test
    void canadaUsAgreementTotalizationAndLaterVersionReassessment() {
        // 5 years Canadian residence + 8 years US credits = 13 totalized (>= 10): payable via Canada-US agreement
        var totalized = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(5)
                .agreementPeriods(List.of(AgreementPeriod.builder()
                        .country("US")
                        .from(LocalDate.parse("2000-01-01"))
                        .to(LocalDate.parse("2007-12-31"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .build())
                .build());
        assertThat(totalized.pension().payable()).isTrue();
        assertThat(totalized.pension().residencyYears()).isEqualTo(5);
        assertThat(totalized.engine().tablesUsed().read())
                .anyMatch(t -> t.type().name().equals("OAS_AGREEMENTS"));

        // Qualified solely through US agreement with pre-1952 Canadian residence: SI/97-111 Art. IX(1) subtracts
        // pre-1952 months from both the 12-month minimum and the partial pension's residency years
        var pre1952Agreement = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1932-06-15"))
                .residencyYears(5)
                .residencyMonthsBefore1952(12)
                .agreementPeriods(List.of(AgreementPeriod.builder()
                        .country("US")
                        .from(LocalDate.parse("1970-01-01"))
                        .to(LocalDate.parse("1985-12-31"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("1997-11"))
                        .build())
                .build());
        assertThat(pre1952Agreement.pension().payable()).isTrue();
        assertThat(pre1952Agreement.pension().residencyYears()).isEqualTo(4);

        // Partial pension at 75: without deferral uses 10%-increased full pension * share; with deferral increases
        // the deferred partial pension by 10%
        var partialNoDeferral = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(20)
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .build())
                .build());
        assertThat(partialNoDeferral.pension().real().monthlyFrom75())
                .isEqualTo(OasTestUtils.RULES
                        .fullPensionFrom75(
                                OasTestUtils.TABLES
                                        .published()
                                        .forYear(OasTestUtils.RULES.referenceYear())
                                        .getQuarter(),
                                com.jagsits.financial.common.InflationIndex.of(
                                        OasTestUtils.RULES.referenceYear(), Rate.ZERO))
                        .times(20)
                        .dividedBy(40)
                        .toMoney(com.jagsits.financial.common.form.Precision.CENTS, java.math.RoundingMode.HALF_UP));
        var partialDeferred = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(20)
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2027-07"))
                        .build())
                .build());
        assertThat(partialDeferred.pension().real().monthlyFrom75())
                .isEqualTo(partialDeferred
                        .pension()
                        .real()
                        .monthly()
                        .times(Rate.of("1.10"))
                        .toMoney(com.jagsits.financial.common.form.Precision.CENTS, java.math.RoundingMode.HALF_UP));

        // withAmountsTaken appends warnings to OasOneStartResponse
        var warned = totalized.withAmountsTaken(java.util.List.of(
                com.jagsits.financial.common.Warning.of(Year.of(2026), "test-code", java.util.List.of(), "test")));
        assertThat(warned.warnings()).hasSize(1);

        // Start approved in 1990 (under SI/84-146) with agreement periods crosses into 1997 (SI/97-111 laterVersion!)
        var acrossVersions = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1925-06-15"))
                .residencyYears(12)
                .residencyMonthsBefore1952(12)
                .agreementPeriods(List.of(AgreementPeriod.builder()
                        .country("US")
                        .from(LocalDate.parse("1970-01-01"))
                        .to(LocalDate.parse("1980-12-31"))
                        .build()))
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                        .from(LocalDate.parse("1991-01-01"))
                        .country("US")
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("1990-07"))
                        .build())
                .build());
        assertThat(acrossVersions.pension().payable()).isTrue();
    }

    @Test
    void july1977GrandfatheringFullPensionWithTenYears() {
        // Born 1950-01-10 (age 27 on July 1, 1977): qualifies under s. 3(1)(b) for full 40/40 pension with 15 years
        var grandfathered = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1950-01-10"))
                .residencyYears(15)
                .statusOnJuly1977(StatusOnJuly1977.RESIDENT)
                .residentInCanadaSince(LocalDate.parse("2000-01-01"))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2015-02"))
                        .build())
                .build());
        assertThat(grandfathered.pension().payable()).isTrue();
        assertThat(grandfathered.pension().residencyYears()).isEqualTo(40);
    }

    private static Set<ValidationError> errors(OasEstimateRequest request) {
        try {
            OasTestUtils.NORMALIZER.normalize(request);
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
        var eachAge = OasCalculator.EachAge.builder().build();

        // Missing/negative fields
        assertThat(errors(OasEstimateRequest.builder()
                        .residencyYears(-1)
                        .otherNetIncome(Money.of(-5))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("birthDate", "must not be null"),
                        error("starts", "must not be null"),
                        error("residencyYears", "must be greater than or equal to 0"),
                        error("otherNetIncome", "must be greater than or equal to 0"));

        // Agreement periods and periodAbroad countries
        assertThat(errors(OasEstimateRequest.builder()
                        .birthDate(LocalDate.parse("1961-05-15"))
                        .residencyYears(6)
                        .agreementPeriods(List.of(
                                AgreementPeriod.builder()
                                        .country("ZZ")
                                        .from(LocalDate.parse("1990-01-01"))
                                        .to(LocalDate.parse("1995-01-01"))
                                        .build(),
                                AgreementPeriod.builder()
                                        .country("US")
                                        .from(LocalDate.parse("1996-01-01"))
                                        .to(LocalDate.parse("1995-01-01"))
                                        .build(),
                                AgreementPeriod.builder()
                                        .from(LocalDate.parse("1990-01-01"))
                                        .to(LocalDate.parse("1995-01-01"))
                                        .build()))
                        .periodsAbroad(List.of(
                                PeriodAbroad.builder()
                                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                                        .from(LocalDate.parse("2027-01-01"))
                                        .to(LocalDate.parse("2028-01-01"))
                                        .country("US")
                                        .build(),
                                PeriodAbroad.builder()
                                        .type(PeriodAbroad.Type.ABSENT)
                                        .from(LocalDate.parse("2029-01-01"))
                                        .to(LocalDate.parse("2029-06-01"))
                                        .country("FR")
                                        .build()))
                        .starts(eachAge)
                        .build()))
                .containsExactlyInAnyOrder(
                        error(
                                "agreementPeriods[0].country",
                                "must be US: only the Canada-United States agreement is modelled"),
                        error("agreementPeriods[1].to", "must be after from"),
                        error("agreementPeriods[2].country", "must not be blank"),
                        error(
                                "periodsAbroad[1].country",
                                "must be US: only the Canada-United States agreement is modelled"));

        // July 1, 1977 resident (too young) and residentInCanadaSince after 65th birthday
        assertThat(errors(OasEstimateRequest.builder()
                        .birthDate(LocalDate.parse("1952-07-02"))
                        .residencyYears(30)
                        .statusOnJuly1977(StatusOnJuly1977.RESIDENT)
                        .residentInCanadaSince(LocalDate.parse("2017-07-03"))
                        .starts(eachAge)
                        .build()))
                .containsExactlyInAnyOrder(
                        error("residentInCanadaSince", "must be by the 65th birthday"),
                        error("statusOnJuly1977", "needs one 25 by July 1, 1977"));

        // July 1, 1977 pensioner (under 65) and residentInCanadaSince on birth date
        assertThat(errors(OasEstimateRequest.builder()
                        .birthDate(LocalDate.parse("1913-01-15"))
                        .residencyYears(20)
                        .statusOnJuly1977(StatusOnJuly1977.PENSIONER)
                        .residentInCanadaSince(LocalDate.parse("1913-01-15"))
                        .starts(eachAge)
                        .build()))
                .containsExactlyInAnyOrder(
                        error("statusOnJuly1977", "needs one 65 by July 1, 1977"),
                        error("residentInCanadaSince", "must be after the birth date"));

        // OneStart firstPayment before month after 65th birthday and scheduleUntil before firstPayment
        assertThat(errors(OasEstimateRequest.builder()
                        .birthDate(LocalDate.parse("1961-05-15"))
                        .residencyYears(40)
                        .inflationRate(Rate.ZERO)
                        .starts(OneStart.builder()
                                .firstPayment(YearMonth.parse("2026-05"))
                                .scheduleUntil(YearMonth.parse("2026-04"))
                                .build())
                        .build()))
                .containsExactlyInAnyOrder(
                        error("starts.scheduleUntil", "must not be before firstPayment"),
                        error("starts.firstPayment", "must not be before 2026-06"));

        // Periods abroad ordering, open-ended period followed by another, missing type, residencyMonths > 11
        assertThat(errors(OasEstimateRequest.builder()
                        .birthDate(LocalDate.parse("1961-05-15"))
                        .residencyYears(15)
                        .residencyMonths(12)
                        .periodsAbroad(List.of(
                                PeriodAbroad.builder()
                                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                                        .from(LocalDate.parse("2025-01-10"))
                                        .to(LocalDate.parse("2026-03-01"))
                                        .build(),
                                PeriodAbroad.builder()
                                        .type(PeriodAbroad.Type.ABSENT)
                                        .from(LocalDate.parse("2028-03-01"))
                                        .to(LocalDate.parse("2028-02-01"))
                                        .build(),
                                PeriodAbroad.builder()
                                        .type(PeriodAbroad.Type.ABSENT)
                                        .from(LocalDate.parse("2028-01-01"))
                                        .to(LocalDate.parse("2028-06-01"))
                                        .build(),
                                PeriodAbroad.builder()
                                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                                        .from(LocalDate.parse("2030-01-01"))
                                        .build(),
                                PeriodAbroad.builder()
                                        .type(PeriodAbroad.Type.ABSENT)
                                        .from(LocalDate.parse("2031-01-01"))
                                        .to(LocalDate.parse("2031-02-01"))
                                        .build(),
                                PeriodAbroad.builder()
                                        .from(LocalDate.parse("2032-01-01"))
                                        .build()))
                        .starts(eachAge)
                        .build()))
                .containsExactlyInAnyOrder(
                        error("residencyMonths", "must be less than or equal to 11"),
                        error("periodsAbroad[1].to", "must be after from"),
                        error("periodsAbroad[2].from", "must not be before the previous period's end"),
                        error("periodsAbroad[4].from", "must not follow a period with no end"),
                        error("periodsAbroad[5].type", "must not be null"));

        // Residence before 1952: more than residence given, and more than months from 18th birthday to 1952
        assertThat(errors(OasEstimateRequest.builder()
                        .birthDate(LocalDate.parse("1932-11-20"))
                        .residencyYears(1)
                        .residencyMonthsBefore1952(14)
                        .starts(eachAge)
                        .build()))
                .containsExactly(error("residencyMonthsBefore1952", "must not be more than the residence given"));
        assertThat(errors(OasEstimateRequest.builder()
                        .birthDate(LocalDate.parse("1934-03-01"))
                        .residencyYears(9)
                        .residencyMonthsBefore1952(1)
                        .starts(eachAge)
                        .build()))
                .containsExactly(error(
                        "residencyMonthsBefore1952",
                        "must not be more than the months from the 18th birthday to 1952"));
    }

    @Test
    void validatesSchedulePeriodsAbroadJuly1977Pre1952AndKnownAgreements() {
        // ScheduleFromFirstPayment: scheduleUntil before firstPayment
        var badSchedule = OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .scheduleUntil(YearMonth.parse("2026-06"))
                        .build())
                .build();
        assertThatThrownBy(() -> OasTestUtils.NORMALIZER.normalize(badSchedule))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("starts.scheduleUntil"));

        // ValidJuly1977: person born in 1961 was under 25 on July 1, 1977; residentInCanadaSince before birth
        var badJuly1977 = OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .statusOnJuly1977(StatusOnJuly1977.RESIDENT)
                .residentInCanadaSince(LocalDate.parse("1960-01-01"))
                .build();
        assertThatThrownBy(() -> OasTestUtils.NORMALIZER.normalize(badJuly1977))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("statusOnJuly1977", "residentInCanadaSince"));

        // ValidPeriodsAbroad: inverted period[0] and overlapping period[1]
        var badPeriods = OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .starts(OasCalculator.EachAge.builder().build())
                .periodsAbroad(List.of(
                        PeriodAbroad.builder()
                                .type(PeriodAbroad.Type.ABSENT)
                                .from(LocalDate.parse("2020-06-01"))
                                .to(LocalDate.parse("2020-01-01"))
                                .country("US")
                                .build(),
                        PeriodAbroad.builder()
                                .type(PeriodAbroad.Type.ABSENT)
                                .from(LocalDate.parse("2019-12-01"))
                                .to(LocalDate.parse("2021-01-01"))
                                .country("US")
                                .build()))
                .build();
        assertThatThrownBy(() -> OasTestUtils.NORMALIZER.normalize(badPeriods))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("periodsAbroad[0].to", "periodsAbroad[1].from"));

        // ValidResidenceBefore1952: born in 1961 cannot have residencyMonthsBefore1952 > 0
        var badPre1952 = OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyMonthsBefore1952(12)
                .build();
        assertThatThrownBy(() -> OasTestUtils.NORMALIZER.normalize(badPre1952))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("residencyMonthsBefore1952"));

        // KnownAgreements: non-US agreement country AND non-US periodAbroad country both refused
        var badAgreement = OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .agreementPeriods(List.of(AgreementPeriod.builder()
                        .country("FR")
                        .from(LocalDate.parse("2000-01-01"))
                        .to(LocalDate.parse("2005-01-01"))
                        .build()))
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2020-01-01"))
                        .to(LocalDate.parse("2021-01-01"))
                        .country("DE")
                        .build()))
                .build();
        assertThatThrownBy(() -> OasTestUtils.NORMALIZER.normalize(badAgreement))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("agreementPeriods[0].country", "periodsAbroad[0].country"));

        // ValidFirstPayment: firstPayment before the month after the 65th birthday
        var tooEarly = OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-06"))
                        .build())
                .build();
        assertThatThrownBy(() -> OasTestUtils.NORMALIZER.normalize(tooEarly))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("starts.firstPayment"));
    }

    @Test
    void oneStartResponseScheduledPaymentAndJanuaryFirstFullYear() {
        // No scheduleUntil -> empty schedule
        var noSchedule = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1960-12-15"))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-01"))
                        .build())
                .build());
        assertThat(noSchedule.pension().firstFullYear()).isEqualTo(Year.of(2026));
        assertThat(noSchedule.scheduled(YearMonth.parse("2026-01"))).isFalse();
        assertThatThrownBy(() -> noSchedule.payment(YearMonth.parse("2026-01")))
                .isInstanceOf(IllegalArgumentException.class);

        // With schedule: scheduled() and payment() in-range, before, and after
        var withSchedule = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .scheduleUntil(YearMonth.parse("2026-09"))
                        .build())
                .build());
        assertThat(withSchedule.scheduled(YearMonth.parse("2026-09"))).isTrue();
        assertThat(withSchedule.scheduled(YearMonth.parse("2026-10"))).isFalse();
        assertThat(withSchedule.payment(YearMonth.parse("2026-08")).month()).isEqualTo(YearMonth.parse("2026-08"));
        assertThatThrownBy(() -> withSchedule.payment(YearMonth.parse("2026-06")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> withSchedule.payment(YearMonth.parse("2026-10")))
                .isInstanceOf(IllegalArgumentException.class);

        // EachAge for a person already past 65 before the first stored OAS month (2025-07): breakEven clamps to
        // shownFrom
        var preStoredEachAge = (EachAgeResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1950-01-10"))
                .starts(OasCalculator.EachAge.builder().build())
                .build());
        assertThat(preStoredEachAge.estimates()).hasSize(6);
    }
}
