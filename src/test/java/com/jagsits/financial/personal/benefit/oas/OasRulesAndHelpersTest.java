package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.personal.benefit.oas.OasTestUtils.calculate;

import com.jagsits.financial.common.AgreementPeriod;
import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.StatusOnJuly1977;
import com.jagsits.financial.personal.benefit.oas.OasCalculator.OneStart;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Pure JUnit unit tests for OAS domain helpers: {@link Suspensions}, {@link OasResidence}, {@link Totalization},
 * {@link Residence}, and {@link Entitlement} (zero Spring).
 */
class OasRulesAndHelpersTest implements WithAssertions {

    @Test
    void suspensionsOverlapJoinClampAndShortAbsence() {
        // Short absence (< 6 months) produces no suspension; open-ended produces unbounded suspension
        assertThat(Suspensions.suspension(YearMonth.parse("2026-08"), LocalDate.parse("2026-07-15")))
                .isEmpty();
        var open = Suspensions.suspension(YearMonth.parse("2026-08"), LocalDate.MAX)
                .orElseThrow();
        assertThat(open.from()).isEqualTo(YearMonth.parse("2026-08"));
        assertThat(open.until()).isNull();

        // underVersions: v1 suspends 1991-08..open; v2 (from 1997-10) suspends nothing -> stops at 1997-09
        var v1 = List.of(OasEstimate.Suspension.builder()
                .from(YearMonth.parse("1991-08"))
                .build());
        var v2Empty = List.<OasEstimate.Suspension>of();
        var merged = Suspensions.underVersions(
                List.of(LocalDate.parse("1990-06-15"), LocalDate.parse("1997-10-01")), List.of(v1, v2Empty));
        assertThat(merged)
                .containsExactly(OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("1991-08"))
                        .until(YearMonth.parse("1997-09"))
                        .build());

        // underVersions where both v1 and v2 suspend contiguous/overlapping intervals -> joined into one run
        var v2Overlap = List.of(OasEstimate.Suspension.builder()
                .from(YearMonth.parse("1995-01"))
                .until(YearMonth.parse("1999-12"))
                .build());
        var joined = Suspensions.underVersions(
                List.of(LocalDate.parse("1990-06-15"), LocalDate.parse("1997-10-01")), List.of(v1, v2Overlap));
        assertThat(joined)
                .containsExactly(OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("1991-08"))
                        .until(YearMonth.parse("1999-12"))
                        .build());

        // fromFirstPayment filters ended suspensions and clamps straddling ones
        var filtered = Suspensions.fromFirstPayment(
                List.of(
                        OasEstimate.Suspension.builder()
                                .from(YearMonth.parse("2025-01"))
                                .until(YearMonth.parse("2025-12"))
                                .build(),
                        OasEstimate.Suspension.builder()
                                .from(YearMonth.parse("2026-01"))
                                .until(YearMonth.parse("2026-09"))
                                .build()),
                YearMonth.parse("2026-07"));
        assertThat(filtered)
                .containsExactly(OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("2026-07"))
                        .until(YearMonth.parse("2026-09"))
                        .build());
    }

    @Test
    void oasResidenceStaysResidentOnAndAbsentDays() {
        LocalDate at65 = LocalDate.parse("2026-06-15");
        var nonRes = List.of(
                PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                        .from(LocalDate.parse("2020-01-01"))
                        .to(LocalDate.parse("2022-01-01"))
                        .build(),
                PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                        .from(LocalDate.parse("2027-01-01"))
                        .to(LocalDate.parse("2028-01-01"))
                        .build(),
                PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                        .from(LocalDate.parse("2030-01-01"))
                        .build());
        var stays = OasResidence.stays(at65, nonRes);
        assertThat(stays).hasSize(2);
        assertThat(stays.get(0).getFrom()).isEqualTo(at65);
        assertThat(stays.get(0).getTo()).isEqualTo(LocalDate.parse("2027-01-01"));
        assertThat(stays.get(1).getFrom()).isEqualTo(LocalDate.parse("2028-01-01"));
        assertThat(stays.get(1).getTo()).isEqualTo(LocalDate.parse("2030-01-01"));

        var res = OasResidence.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .monthsAt65(180)
                .residentSince(LocalDate.parse("2010-01-01"))
                .presenceBeforeResidenceMonths(0)
                .monthsBefore1952(0)
                .nonResidence(nonRes)
                .absences(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2024-01-01"))
                        .to(LocalDate.parse("2024-04-01"))
                        .build()))
                .stays(stays)
                .credits(List.of())
                .build();
        assertThat(res.residentOn(LocalDate.parse("2021-06-01"))).isFalse();
        assertThat(res.residentOn(LocalDate.parse("2026-06-15"))).isTrue();
        assertThat(res.residedThroughout(LocalDate.parse("2009-01-01"), LocalDate.parse("2015-01-01")))
                .isFalse();
        assertThat(res.residedThroughout(LocalDate.parse("2019-01-01"), LocalDate.parse("2023-01-01")))
                .isFalse();
        assertThat(res.residedThroughout(LocalDate.parse("2023-01-01"), LocalDate.parse("2026-01-01")))
                .isTrue();
        // OAS Regulations s. 21(4)(a): temporary ABSENT <= 1 year does not interrupt residence/presence
        assertThat(res.absentDays(LocalDate.parse("2023-01-01"), LocalDate.parse("2025-01-01")))
                .isZero();
        var exactOneYear = res.toBuilder()
                .absences(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2024-01-01"))
                        .to(LocalDate.parse("2025-01-01"))
                        .build()))
                .build();
        assertThat(exactOneYear.absentDays(LocalDate.parse("2023-01-01"), LocalDate.parse("2025-06-01")))
                .isZero();
        var overOneYear = res.toBuilder()
                .absences(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2023-01-01"))
                        .to(LocalDate.parse("2024-01-02"))
                        .build()))
                .build();
        assertThat(overOneYear.absentDays(LocalDate.parse("2023-01-01"), LocalDate.parse("2025-01-01")))
                .isEqualTo(366); // 2023 (365) + Jan 1, 2024 (1)
        var openEndedAbsence = res.toBuilder()
                .absences(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2024-01-01"))
                        .build()))
                .build();
        assertThat(openEndedAbsence.absentDays(LocalDate.parse("2023-01-01"), LocalDate.parse("2025-01-01")))
                .isEqualTo(366); // 2024 is leap year
    }

    /**
     * OAS Regulations s. 21(4)(a): in the July 1977 3-for-1 rule (s. 3(1)(b)(iii)), a temporary ABSENT period of one
     * year or less does not add absent days; one exceeding a year does.
     */
    @Test
    void temporaryAbsenceOfOneYearOrLessDoesNotCountAgainstThreeToOneRule() {
        // 200 absent days before residentInCanadaSince (2005-06-15 to 2006-01-01), covered by 24 months (731 days >=
        // 600)
        var oneYearAbsent = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1950-06-15"))
                .residencyYears(12)
                .statusOnJuly1977(StatusOnJuly1977.RESIDENT)
                .residentInCanadaSince(LocalDate.parse("2006-01-01"))
                .presenceBeforeResidenceMonths(24)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2010-01-01"))
                        .to(LocalDate.parse("2011-01-01"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2015-07"))
                        .build())
                .build());
        assertThat(oneYearAbsent.pension().payable()).isTrue();
        assertThat(oneYearAbsent.pension().residencyYears()).isEqualTo(40);

        // 1 year + 1 day adds 366 absent days -> 3 x (200 + 366) = 1,698 > 731 -> falls back to partial 12 years
        var overOneYearAbsent = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1950-06-15"))
                .residencyYears(12)
                .statusOnJuly1977(StatusOnJuly1977.RESIDENT)
                .residentInCanadaSince(LocalDate.parse("2006-01-01"))
                .presenceBeforeResidenceMonths(24)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2010-01-01"))
                        .to(LocalDate.parse("2011-01-02"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2015-07"))
                        .build())
                .build());
        assertThat(overOneYearAbsent.pension().payable()).isTrue();
        assertThat(overOneYearAbsent.pension().residencyYears()).isEqualTo(12);
    }

    @Test
    void totalizationWithoutSplitsAndAgreementMinimums() {
        var whole = List.of(DatePeriod.builder()
                .from(LocalDate.parse("2020-01-01"))
                .to(LocalDate.parse("2030-01-01"))
                .build());
        // Interior split
        var split = Totalization.without(whole, LocalDate.parse("2023-01-01"), LocalDate.parse("2025-01-01"));
        assertThat(split)
                .containsExactly(
                        DatePeriod.builder()
                                .from(LocalDate.parse("2020-01-01"))
                                .to(LocalDate.parse("2023-01-01"))
                                .build(),
                        DatePeriod.builder()
                                .from(LocalDate.parse("2025-01-01"))
                                .to(LocalDate.parse("2030-01-01"))
                                .build());
        // Disjoint leaves untouched
        assertThat(Totalization.without(whole, LocalDate.parse("2010-01-01"), LocalDate.parse("2015-01-01")))
                .isEqualTo(whole);

        // Under 1 year of Canadian residence: US agreement does NOT totalize
        var tooLittleCanadian = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(0)
                .residencyMonths(6)
                .agreementPeriods(List.of(AgreementPeriod.builder()
                        .country("US")
                        .from(LocalDate.parse("2000-01-01"))
                        .to(LocalDate.parse("2020-12-31"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .build())
                .build());
        assertThat(tooLittleCanadian.pension().payable()).isFalse();
    }

    @Test
    void entitlementThreeToOneRuleDeferralOptionsAndAbsenceSuspension() {
        // 1977 grandfathering with absence in the 10 years before approval, covered by 3-to-1 prior adult presence
        var threeToOnePass = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1950-06-15"))
                .residencyYears(12)
                .statusOnJuly1977(StatusOnJuly1977.RESIDENT)
                .residentInCanadaSince(LocalDate.parse("2006-01-01"))
                .presenceBeforeResidenceMonths(120)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2010-01-01"))
                        .to(LocalDate.parse("2011-01-01"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2015-07"))
                        .build())
                .build());
        assertThat(threeToOnePass.pension().payable()).isTrue();
        assertThat(threeToOnePass.pension().residencyYears()).isEqualTo(40);

        // 1977 grandfathering failing 3-to-1 (no prior presence) -> falls back to partial pension
        var threeToOneFail = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1950-06-15"))
                .residencyYears(12)
                .statusOnJuly1977(StatusOnJuly1977.RESIDENT)
                .residentInCanadaSince(LocalDate.parse("2006-01-01"))
                .presenceBeforeResidenceMonths(0)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2010-01-01"))
                        .to(LocalDate.parse("2011-01-01"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2015-07"))
                        .build())
                .build());
        assertThat(threeToOneFail.pension().payable()).isTrue();
        assertThat(threeToOneFail.pension().residencyYears()).isEqualTo(12);

        // Partial pension (38 years at 65) deferred to 69, s. 7.1(3)'s greatest: 38/40 increased for 48 months
        // (0.95 x 1.288 = 1.2236) beats 40/40 increased only from reaching 40 years at 67 (24 months: 1.144)
        var reaches40 = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(38)
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2030-07"))
                        .build())
                .build());
        assertThat(reaches40.pension().payable()).isTrue();
        assertThat(reaches40.pension().residencyYears()).isEqualTo(38);
        assertThat(reaches40.pension().deferredMonths()).isEqualTo(48);

        // ABSENT abroad with < 20 years triggers s. 9(1) suspension from 7th month after leaving
        var absentSuspended = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(15)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2026-08-01"))
                        .to(LocalDate.parse("2027-06-01"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .scheduleUntil(YearMonth.parse("2027-07"))
                        .build())
                .build());
        assertThat(absentSuspended.pension().suspensions())
                .containsExactly(OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("2027-03"))
                        .until(YearMonth.parse("2027-05"))
                        .build());

        // Absence starting before approval: suspension counted from approval month + 7
        var absentBeforeApproval = (OasOneStartResponse) calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(15)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2026-01-01"))
                        .to(LocalDate.parse("2027-06-01"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .build())
                .build());
        assertThat(absentBeforeApproval.pension().suspensions())
                .containsExactly(OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("2027-01"))
                        .until(YearMonth.parse("2027-05"))
                        .build());
    }

    @Test
    void suspensionsUnderVersionsDisjointContainedAndUnbounded() {
        var v1 = List.of(
                OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("1991-01"))
                        .until(YearMonth.parse("1992-12"))
                        .build(),
                OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("1996-01"))
                        .until(YearMonth.parse("2005-12"))
                        .build(),
                OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("2010-01"))
                        .build());
        var v2 = List.of(
                OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("1998-01"))
                        .until(YearMonth.parse("2000-12"))
                        .build(),
                OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("2002-01"))
                        .until(YearMonth.parse("2004-12"))
                        .build(),
                OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("2009-01"))
                        .build());
        var merged = Suspensions.underVersions(
                List.of(LocalDate.parse("1990-01-01"), LocalDate.parse("1997-10-01")), List.of(v1, v2));
        // 1991-01..1992-12 kept in v1; 1996-01..1997-09 in v1; v2 overlaps 1998-01..2000-12, 2002-01..2004-12,
        // 2010-01..open
        assertThat(merged)
                .containsExactly(
                        OasEstimate.Suspension.builder()
                                .from(YearMonth.parse("1991-01"))
                                .until(YearMonth.parse("1992-12"))
                                .build(),
                        OasEstimate.Suspension.builder()
                                .from(YearMonth.parse("1996-01"))
                                .until(YearMonth.parse("1997-09"))
                                .build(),
                        OasEstimate.Suspension.builder()
                                .from(YearMonth.parse("1998-01"))
                                .until(YearMonth.parse("2000-12"))
                                .build(),
                        OasEstimate.Suspension.builder()
                                .from(YearMonth.parse("2002-01"))
                                .until(YearMonth.parse("2004-12"))
                                .build(),
                        OasEstimate.Suspension.builder()
                                .from(YearMonth.parse("2010-01"))
                                .build());

        // Contained overlap + unbounded run followed by another in joined()
        var contained = Suspensions.underVersions(
                List.of(LocalDate.parse("1990-01-01"), LocalDate.parse("1995-01-01")),
                List.of(
                        List.of(
                                OasEstimate.Suspension.builder()
                                        .from(YearMonth.parse("1991-01"))
                                        .until(YearMonth.parse("1999-12"))
                                        .build(),
                                OasEstimate.Suspension.builder()
                                        .from(YearMonth.parse("1992-01"))
                                        .until(YearMonth.parse("1993-12"))
                                        .build()),
                        List.of(OasEstimate.Suspension.builder()
                                .from(YearMonth.parse("1990-01"))
                                .build())));
        assertThat(contained)
                .containsExactly(OasEstimate.Suspension.builder()
                        .from(YearMonth.parse("1991-01"))
                        .until(YearMonth.parse("1999-12"))
                        .build());
    }

    @Test
    void totalizationTrimsAndAgreementsQuartersAndKeptUnder() {
        var whole = List.of(DatePeriod.builder()
                .from(LocalDate.parse("2020-01-01"))
                .to(LocalDate.parse("2030-01-01"))
                .build());
        // Left-trim only and right-trim only
        assertThat(Totalization.without(whole, LocalDate.parse("2019-01-01"), LocalDate.parse("2022-01-01")))
                .containsExactly(DatePeriod.builder()
                        .from(LocalDate.parse("2022-01-01"))
                        .to(LocalDate.parse("2030-01-01"))
                        .build());
        assertThat(Totalization.without(whole, LocalDate.parse("2028-01-01"), LocalDate.parse("2031-01-01")))
                .containsExactly(DatePeriod.builder()
                        .from(LocalDate.parse("2020-01-01"))
                        .to(LocalDate.parse("2028-01-01"))
                        .build());

        // OasAgreements: unknown country, approval before inForce, mid-quarter start
        var agreements = OasTestUtils.AGREEMENTS.file();
        assertThat(agreements.findAgreement("FR", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-01")))
                .isEmpty();
        assertThat(agreements.findAgreement("US", LocalDate.parse("1980-01-01"), LocalDate.parse("1980-01-01")))
                .isEmpty();
        assertThat(agreements.laterVersions(List.of("FR"), LocalDate.parse("1980-01-01")))
                .isEmpty();
        // 2020-02-01..2020-12-31: skips partial Q1, counts Q2 and Q3 (Q4 ends 2020-12-31, quarterOf(2020-12)=2020-10)
        assertThat(OasAgreements.Credit.QUARTERS.months(LocalDate.parse("2020-02-01"), LocalDate.parse("2020-12-31")))
                .isEqualTo(6);

        // Totalization.credited: period starting before 18 and extending past day, plus empty period after clamping
        var us = agreements
                .findAgreement("US", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-01"))
                .orElseThrow();
        var res = OasResidence.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .monthsAt65(60)
                .residentSince(LocalDate.parse("2021-06-15"))
                .presenceBeforeResidenceMonths(0)
                .monthsBefore1952(0)
                .nonResidence(List.of())
                .absences(List.of())
                .stays(List.of())
                .credits(List.of(OasResidence.Credit.builder()
                        .agreement(us)
                        .period(AgreementPeriod.builder()
                                .country("US")
                                .from(LocalDate.parse("1970-01-01"))
                                .to(LocalDate.parse("2030-01-01"))
                                .build())
                        .build()))
                .build();
        assertThat(Totalization.credited(
                        OasTestUtils.TABLES.published().forYear(java.time.Year.of(2026)),
                        res,
                        res.credits().getFirst(),
                        LocalDate.parse("1985-01-01")))
                .isPositive();
        assertThat(Totalization.credited(
                        OasTestUtils.TABLES.published().forYear(java.time.Year.of(2026)),
                        res,
                        res.credits().getFirst(),
                        LocalDate.parse("1975-01-01")))
                .isZero();

        // Payments.keptUnder: before from takes earlier, on/after from takes max(earlier, later)
        var earlier = OasPensionSteps.Payments.builder()
                .nominal(_ -> com.jagsits.financial.common.Money.of(500))
                .real(_ -> com.jagsits.financial.common.Money.of(400))
                .build();
        var later = OasPensionSteps.Payments.builder()
                .nominal(_ -> com.jagsits.financial.common.Money.of(700))
                .real(_ -> com.jagsits.financial.common.Money.of(600))
                .build();
        var kept = earlier.keptUnder(LocalDate.parse("1997-10-01"), later);
        assertThat(kept.nominal().apply(YearMonth.parse("1997-09")))
                .isEqualTo(com.jagsits.financial.common.Money.of(500));
        assertThat(kept.nominal().apply(YearMonth.parse("1997-10")))
                .isEqualTo(com.jagsits.financial.common.Money.of(700));
        assertThat(kept.real().apply(YearMonth.parse("1997-09"))).isEqualTo(com.jagsits.financial.common.Money.of(400));
        assertThat(kept.real().apply(YearMonth.parse("1997-10"))).isEqualTo(com.jagsits.financial.common.Money.of(600));

        // Totalization.abroadOn with IN_COUNTRY (SI/82-105) when abroad outside US -> does not totalize
        var us1984 = agreements
                .findAgreement("US", LocalDate.parse("1990-01-01"), LocalDate.parse("1990-01-01"))
                .orElseThrow();
        var res1984 = res.toBuilder()
                .credits(List.of(OasResidence.Credit.builder()
                        .agreement(us1984)
                        .period(AgreementPeriod.builder()
                                .country("US")
                                .from(LocalDate.parse("1970-01-01"))
                                .to(LocalDate.parse("1985-12-31"))
                                .build())
                        .build()))
                .build();
        var awayNonUs = PeriodAbroad.builder()
                .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                .from(LocalDate.parse("1991-01-01"))
                .build();
        assertThat(Totalization.abroadOn(
                        OasTestUtils.TABLES.published().forYear(java.time.Year.of(2026)),
                        res1984,
                        awayNonUs,
                        LocalDate.parse("1990-01-01")))
                .isEqualTo(60);

        // OasPensionSteps: deferralIncrease with 0 residency years, fullPension before first stored year, and
        // OasTables.findEarlierMaximumMonthly before earliest quarter
        var steps = new OasPensionSteps(
                OasTestUtils.TABLES,
                new QuarterlyPension(OasTestUtils.TABLES.published()),
                OasTestUtils.TAX_RULES,
                OasTestUtils.AGREEMENTS);
        assertThat(steps.deferralIncrease(OasEntitlement.payable(0, 12)))
                .isEqualTo(com.jagsits.financial.common.Rate.ZERO);
        assertThat(steps.fullPension(
                                YearMonth.parse("2020-01"),
                                LocalDate.parse("1950-01-10"),
                                com.jagsits.financial.common.InflationIndex.of(
                                        java.time.Year.of(2026), com.jagsits.financial.common.Rate.of("0.02")))
                        .isPositive())
                .isTrue();
        assertThat(OasTestUtils.TABLES
                        .published()
                        .forYear(java.time.Year.of(2026))
                        .findEarlierMaximumMonthly(YearMonth.parse("2024-01")))
                .isEmpty();

        // Validator null-safety guards
        assertThat(new ValidResidenceBefore1952.Validator(OasTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new ValidJuly1977.Validator(OasTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new ValidPeriodsAbroad.Validator(OasTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new ValidFirstPayment.Validator(OasTestUtils.RULES).isValid(null, null))
                .isTrue();
        assertThat(new ScheduleFromFirstPayment.Validator().isValid(null, null)).isTrue();
        assertThat(new KnownAgreements.Validator(OasTestUtils.RULES).isValid(null, null))
                .isTrue();
    }
}
