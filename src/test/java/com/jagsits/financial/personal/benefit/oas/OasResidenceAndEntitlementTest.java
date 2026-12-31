package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.AgreementPeriod;
import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.StatusOnJuly1977;
import com.jagsits.financial.personal.benefit.oas.OasCalculator.OneStart;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The residence counts (OAS Act s. 3(1), (2); Interpretation Act s. 28(c)) and the entitlement paths s. 7.1(3) and
 * the agreements choose among (zero Spring).
 */
class OasResidenceAndEntitlementTest implements WithAssertions {

    private static final OasTables TABLES = OasTestUtils.TABLES.published().forYear(Year.of(2026));
    private static final LocalDate AT_65 = LocalDate.parse("2026-06-15");

    /** s. 28(c): a month after January 31 ends on the last day of February. */
    @Test
    void wholeMonthsAtMonthEnds() {
        assertThat(Residence.wholeMonths(LocalDate.parse("2026-01-31"), LocalDate.parse("2026-02-28")))
                .isEqualTo(1);
        assertThat(Residence.wholeMonths(LocalDate.parse("2026-01-31"), LocalDate.parse("2026-02-27")))
                .isZero();
        assertThat(Residence.wholeMonths(LocalDate.parse("2026-01-15"), LocalDate.parse("2027-01-15")))
                .isEqualTo(12);
    }

    /** The residence at 65 counted back over the stretches resided in, periods of non-residence left out. */
    @Test
    void residenceBeganCountsBackOverNonResidence() {
        var abroad = List.of(nonResidence("2020-01-01", "2022-01-01"));
        assertThat(Residence.began(120, AT_65, List.of())).isEqualTo(LocalDate.parse("2016-06-15"));
        // 12 months fit in the stretch from 2022-01-01 to 65
        assertThat(Residence.began(12, AT_65, abroad)).isEqualTo(LocalDate.parse("2025-06-15"));
        // 53 whole months from 2022-01-01 to 65; the other 67 before 2020-01-01
        assertThat(Residence.began(120, AT_65, abroad)).isEqualTo(LocalDate.parse("2014-06-01"));
        // A period after the day is left out
        assertThat(Residence.began(12, AT_65, List.of(nonResidence("2027-01-01", null))))
                .isEqualTo(LocalDate.parse("2025-06-15"));
        // A period running past the day holds none of it
        assertThat(Residence.began(12, AT_65, List.of(nonResidence("2025-01-01", null))))
                .isEqualTo(LocalDate.parse("2024-01-01"));
    }

    @Test
    void reachingAndPresenceBefore() {
        var stays =
                List.of(DatePeriod.builder().from(AT_65).to(AT_65.plusMonths(5)).build());
        var residence = residence(100, stays, LocalDate.parse("1970-01-01"), 0);
        assertThat(Residence.reaching(TABLES, residence, 90)).contains(AT_65);
        assertThat(Residence.reaching(TABLES, residence, 103)).contains(AT_65.plusMonths(3));
        // Leaves after 5 months and doesn't return: 120 never reached
        assertThat(Residence.reaching(TABLES, residence, 120)).isEmpty();
        // residentSince before 18: presence counts from 18 only
        assertThat(Residence.presentBefore(TABLES, residence, LocalDate.parse("1979-06-15")))
                .isZero();
        assertThat(Residence.presentBefore(TABLES, residence, LocalDate.parse("1980-06-15")))
                .isEqualTo(366);
        // Months present before residentSince count too
        var earlier = residence(100, stays, LocalDate.parse("2000-01-01"), 12);
        assertThat(Residence.presentBefore(TABLES, earlier, LocalDate.parse("2000-01-01")))
                .isEqualTo(365);
    }

    /** s. 3(1)(a): a pensioner on July 1, 1977 has the full pension whatever the residence. */
    @Test
    void pensionerOnJuly1977HasTheFullPension() {
        var response = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1910-01-10"))
                .residencyYears(5)
                .statusOnJuly1977(StatusOnJuly1977.PENSIONER)
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("1975-02"))
                        .build())
                .build());
        assertThat(response.pension().payable()).isTrue();
        assertThat(response.pension().residencyYears()).isEqualTo(40);
    }

    /** s. 3(2)(b): under twenty years, not resident the day before approval, no pension. */
    @Test
    void underTwentyYearsAndAbroadAtApprovalIsNotPayable() {
        var response = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(15)
                .periodsAbroad(List.of(nonResidence("2025-01-01", null)))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .build())
                .build());
        assertThat(response.pension().payable()).isFalse();
    }

    /**
     * Abroad at 65 with 12 years, back on March 1, 2027: first qualified the day after resuming residence (s. 3(2)(b)),
     * the partial pension increased from April 2027 to approval in June 2028, 15 months: 12 × 1.09 = 13.08 years'
     * worth beats the 13 years at approval unincreased (s. 7.1(3)).
     */
    @Test
    void firstQualifiedTheDayAfterResumingResidence() {
        var response = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(12)
                .periodsAbroad(List.of(nonResidence("2025-01-01", "2027-03-01")))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2028-07"))
                        .build())
                .build());
        assertThat(response.pension().payable()).isTrue();
        assertThat(response.pension().residencyYears()).isEqualTo(12);
        assertThat(response.pension().deferredMonths()).isEqualTo(15);
    }

    /**
     * 1977 resident with 12 years in Canada and 10 US years: full pension at home (s. 3(1)(b)), and while abroad, where
     * residence in Canada alone would suspend it (s. 9(3)), the agreement pays the partial pension on residence in
     * Canada only (SI/97-111 Art. IX(1), (2)).
     */
    @Test
    void abroadThroughTheAgreementAPartialPension() {
        var response = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1950-01-10"))
                .residencyYears(12)
                .statusOnJuly1977(StatusOnJuly1977.RESIDENT)
                .residentInCanadaSince(LocalDate.parse("2000-01-01"))
                .agreementPeriods(List.of(AgreementPeriod.builder()
                        .country("US")
                        .from(LocalDate.parse("1990-01-01"))
                        .to(LocalDate.parse("1999-12-31"))
                        .build()))
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                        .from(LocalDate.parse("2016-01-01"))
                        .country("US")
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2015-02"))
                        .scheduleUntil(YearMonth.parse("2025-08"))
                        .build())
                .build());
        assertThat(response.pension().payable()).isTrue();
        assertThat(response.pension().residencyYears()).isEqualTo(40);
        var abroad = response.schedule().getLast();
        assertThat(abroad.paid().isPositive()).isTrue();
        assertThat(abroad.paid().isGreaterThan(abroad.fullPension())).isFalse();
        assertThat(abroad.paid()).isNotEqualTo(abroad.fullPension());
    }

    @Test
    void entitlementBoundariesDeferralCapAt70AndSuspendedDeferralMonths() {
        // Before 65: none of qualifiedForFull, qualifiedOnJuly1977, qualifiedForPartial holds
        var fullAt65 = residence(480, List.of(), LocalDate.parse("1980-01-01"), 0);
        LocalDate before65 = AT_65.minusDays(1);
        assertThat(Entitlement.qualifiedForFull(TABLES, fullAt65, before65)).isFalse();
        assertThat(Entitlement.qualifiedForFull(
                        TABLES, residence(120, List.of(), LocalDate.parse("2016-06-15"), 0), AT_65))
                .isFalse();
        assertThat(Entitlement.qualifiedForPartial(TABLES, fullAt65, before65)).isFalse();
        assertThat(Entitlement.qualifiedOnJuly1977(
                        TABLES,
                        fullAt65.toBuilder()
                                .onJuly1977(StatusOnJuly1977.RESIDENT)
                                .build(),
                        before65))
                .isFalse();
        // Born 1961: under 25 on July 1, 1977 -> qualifiedOnJuly1977 false even at 65
        assertThat(Entitlement.qualifiedOnJuly1977(
                        TABLES,
                        fullAt65.toBuilder()
                                .onJuly1977(StatusOnJuly1977.RESIDENT)
                                .build(),
                        AT_65))
                .isFalse();
        // 3-to-1 failing the 1-year residence immediately before approval
        var awayLastYear = OasResidence.builder()
                .birthDate(LocalDate.parse("1950-06-15"))
                .monthsAt65(144)
                .residentSince(LocalDate.parse("2000-01-01"))
                .presenceBeforeResidenceMonths(120)
                .monthsBefore1952(0)
                .onJuly1977(StatusOnJuly1977.RESIDENT)
                .nonResidence(List.of(nonResidence("2015-01-01", "2015-06-01")))
                .absences(List.of())
                .stays(List.of())
                .credits(List.of())
                .build();
        assertThat(Entitlement.qualifiedOnJuly1977(TABLES, awayLastYear, LocalDate.parse("2015-06-15")))
                .isFalse();

        // entitlementEachMonth: 1977 resident with US credits who never leaves Canada (suspendedAlone is empty)
        var staysHome = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1950-01-10"))
                .residencyYears(12)
                .statusOnJuly1977(StatusOnJuly1977.RESIDENT)
                .residentInCanadaSince(LocalDate.parse("2000-01-01"))
                .agreementPeriods(List.of(AgreementPeriod.builder()
                        .country("US")
                        .from(LocalDate.parse("1990-01-01"))
                        .to(LocalDate.parse("1999-12-31"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2015-02"))
                        .scheduleUntil(YearMonth.parse("2025-08"))
                        .build())
                .build());
        assertThat(staysHome.pension().residencyYears()).isEqualTo(40);

        // entitlementEachMonth: leaves and returns so schedule covers both suspendedAlone and home months
        var leavesAndReturns = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1950-01-10"))
                .residencyYears(12)
                .statusOnJuly1977(StatusOnJuly1977.RESIDENT)
                .residentInCanadaSince(LocalDate.parse("2000-01-01"))
                .agreementPeriods(List.of(AgreementPeriod.builder()
                        .country("US")
                        .from(LocalDate.parse("1990-01-01"))
                        .to(LocalDate.parse("1999-12-31"))
                        .build()))
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                        .from(LocalDate.parse("2016-01-01"))
                        .to(LocalDate.parse("2026-01-01"))
                        .country("US")
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2015-02"))
                        .scheduleUntil(YearMonth.parse("2026-02"))
                        .build())
                .build());
        assertThat(leavesAndReturns.payment(YearMonth.parse("2025-08")).paid())
                .isNotEqualTo(
                        leavesAndReturns.payment(YearMonth.parse("2026-02")).paid());

        // byAgreementAlone false when already qualified for full (40 Canadian years + US credits)
        var fullPlusUs = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(40)
                .agreementPeriods(List.of(AgreementPeriod.builder()
                        .country("US")
                        .from(LocalDate.parse("2000-01-01"))
                        .to(LocalDate.parse("2005-12-31"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2026-07"))
                        .build())
                .build());
        assertThat(fullPlusUs.pension().residencyYears()).isEqualTo(40);

        // Deferral past 70 caps increasedMonths at age 70 (60 months)
        var after70 = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2032-07"))
                        .build())
                .build());
        assertThat(after70.pension().deferredMonths()).isEqualTo(60);

        // Deferral with < 20 years and an absence during deferral: s. 7.1(4)(c) excludes the suspended months
        var deferredWhileAway = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(15)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2026-07-01"))
                        .to(LocalDate.parse("2028-01-01"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2028-07"))
                        .build())
                .build());
        assertThat(deferredWhileAway.pension().deferredMonths()).isLessThan(24);

        // firstQualifiedForPartial with credits: never qualifies by approval -> Optional.empty()
        var us = OasTestUtils.AGREEMENTS
                .file()
                .findAgreement("US", LocalDate.parse("2026-06-15"), LocalDate.parse("2026-06-15"))
                .orElseThrow();
        var tooFewWithCredits = residence(60, List.of(), LocalDate.parse("2021-06-15"), 0).toBuilder()
                .credits(List.of(OasResidence.Credit.builder()
                        .agreement(us)
                        .period(AgreementPeriod.builder()
                                .country("US")
                                .from(LocalDate.parse("2020-01-01"))
                                .to(LocalDate.parse("2021-12-31"))
                                .build())
                        .build()))
                .build();
        assertThat(Entitlement.firstQualifiedForPartial(TABLES, tooFewWithCredits, LocalDate.parse("2026-06-15")))
                .isEmpty();

        // firstQualifiedForPartial without credits: abroad at 65, stay before 65 ignored, stay after approval excluded
        var abroadWithLateReturn = residence(
                        144,
                        List.of(
                                DatePeriod.builder()
                                        .from(LocalDate.parse("2024-01-01"))
                                        .to(LocalDate.parse("2025-01-01"))
                                        .build(),
                                DatePeriod.builder()
                                        .from(LocalDate.parse("2028-01-01"))
                                        .to(LocalDate.parse("2029-01-01"))
                                        .build()),
                        LocalDate.parse("2010-01-01"),
                        0)
                .toBuilder()
                .nonResidence(List.of(nonResidence("2025-01-01", "2028-01-01")))
                .build();
        assertThat(Entitlement.firstQualifiedForPartial(TABLES, abroadWithLateReturn, LocalDate.parse("2026-06-15")))
                .isEmpty();

        // Exact statutory boundaries: 10y (120m), 20y (240m), 40y (480m), and 12m US agreement minimum
        assertThat(Entitlement.qualifiedForFull(
                        TABLES, residence(479, List.of(), LocalDate.parse("1980-01-01"), 0), AT_65))
                .isFalse();
        assertThat(Entitlement.qualifiedForFull(
                        TABLES, residence(480, List.of(), LocalDate.parse("1980-01-01"), 0), AT_65))
                .isTrue();
        assertThat(Entitlement.qualifiedForPartial(
                        TABLES, residence(119, List.of(), LocalDate.parse("2016-07-15"), 0), AT_65))
                .isFalse();
        assertThat(Entitlement.qualifiedForPartial(
                        TABLES, residence(120, List.of(), LocalDate.parse("2016-06-15"), 0), AT_65))
                .isTrue();
        var abroadAt65 = residence(239, List.of(), LocalDate.parse("1990-01-01"), 0).toBuilder()
                .nonResidence(List.of(nonResidence("2025-01-01", null)))
                .build();
        assertThat(Entitlement.qualifiedForPartial(TABLES, abroadAt65, AT_65)).isFalse();
        assertThat(Entitlement.qualifiedForPartial(
                        TABLES, abroadAt65.toBuilder().monthsAt65(240).build(), AT_65))
                .isTrue();
        // Suspensions exact 20-year (240m) boundary: 239 suspends, 240 does not
        assertThat(Suspensions.suspensions(TABLES, abroadAt65, AT_65)).hasSize(1);
        assertThat(Suspensions.suspensions(
                        TABLES, abroadAt65.toBuilder().monthsAt65(240).build(), AT_65))
                .isEmpty();
        // Totalization exact 12-month Canadian minimum: 11 months does not totalize, 12 months does
        var withUs = residence(11, List.of(), LocalDate.parse("2025-07-15"), 0).toBuilder()
                .credits(List.of(OasResidence.Credit.builder()
                        .agreement(us)
                        .period(AgreementPeriod.builder()
                                .country("US")
                                .from(LocalDate.parse("2000-01-01"))
                                .to(LocalDate.parse("2015-12-31"))
                                .build())
                        .build()))
                .build();
        assertThat(Totalization.totalizedOn(TABLES, withUs, AT_65)).isEqualTo(11);
        assertThat(Totalization.totalizedOn(
                        TABLES, withUs.toBuilder().monthsAt65(12).build(), AT_65))
                .isGreaterThan(120);
        // Residence.residenceOn after 65 adds post-65 stay months
        var withPost65Stay = residence(
                120,
                List.of(DatePeriod.builder().from(AT_65).to(AT_65.plusMonths(6)).build()),
                LocalDate.parse("2016-06-15"),
                0);
        assertThat(Residence.residenceOn(withPost65Stay, AT_65.plusMonths(6))).isEqualTo(126);
    }

    /**
     * OAS Act s. 7.1(4)(c) & s. 9(1): a pre-65 ABSENT period does not start the 6-month post-pensioner suspension
     * clock before qualification, and US agreement credits in Totalization.abroadOn during deferral are read at
     * max(qualified, period.getFrom()).
     */
    @Test
    void pre65AbsenceDoesNotConsumeDeferralClockAndUsCreditsReadAtQualification() {
        // ABSENT 2026-01-01..2027-01-01, qualified 2026-06-15, deferred to 2027-07:
        // s. 9(1) 6-month clock starts at 2026-06 -> 7th month 2027-01, back 2027-01-01 -> 0 months suspended, all 12
        // kept
        var returnedBeforeSeventhMonth = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(15)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2026-01-01"))
                        .to(LocalDate.parse("2027-01-01"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2027-07"))
                        .build())
                .build());
        assertThat(returnedBeforeSeventhMonth.pension().payable()).isTrue();
        assertThat(returnedBeforeSeventhMonth.pension().residencyYears()).isEqualTo(15);
        assertThat(returnedBeforeSeventhMonth.pension().deferredMonths()).isEqualTo(12);

        // ABSENT 2026-01-01..2027-04-01, qualified 2026-06-15, deferred to 2028-07 (24 months):
        // s. 9(1) suspends only 2027-01..2027-03 (3 months), preserving 2026-07..2026-12 -> 21 deferred months
        var partialSuspensionAfterSixMonths = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(19)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.ABSENT)
                        .from(LocalDate.parse("2026-01-01"))
                        .to(LocalDate.parse("2027-04-01"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2028-07"))
                        .build())
                .build());
        assertThat(partialSuspensionAfterSixMonths.pension().payable()).isTrue();
        assertThat(partialSuspensionAfterSixMonths.pension().residencyYears()).isEqualTo(19);
        assertThat(partialSuspensionAfterSixMonths.pension().deferredMonths()).isEqualTo(21);

        // US agreement credits earned after leaving Canada (2025-01-01) but before qualification (2026-06-15):
        // 15y Canadian (180m) + 20 US quarters through 2026-01-01 (60m, only 48m before 2025-01-01) = 240m at qualified
        var usCreditsAtQualification = calculate(OasEstimateRequest.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .residencyYears(15)
                .periodsAbroad(List.of(PeriodAbroad.builder()
                        .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                        .from(LocalDate.parse("2025-01-01"))
                        .to(LocalDate.parse("2028-01-01"))
                        .country("US")
                        .build()))
                .agreementPeriods(List.of(AgreementPeriod.builder()
                        .country("US")
                        .from(LocalDate.parse("2021-01-01"))
                        .to(LocalDate.parse("2026-01-01"))
                        .build()))
                .starts(OneStart.builder()
                        .firstPayment(YearMonth.parse("2028-07"))
                        .build())
                .build());
        assertThat(usCreditsAtQualification.pension().payable()).isTrue();
        assertThat(usCreditsAtQualification.pension().residencyYears()).isEqualTo(15);
        assertThat(usCreditsAtQualification.pension().deferredMonths()).isEqualTo(24);
    }

    private static OasResidence residence(
            int monthsAt65, List<DatePeriod> stays, LocalDate residentSince, int presenceBefore) {
        return OasResidence.builder()
                .birthDate(LocalDate.parse("1961-06-15"))
                .monthsAt65(monthsAt65)
                .residentSince(residentSince)
                .presenceBeforeResidenceMonths(presenceBefore)
                .monthsBefore1952(0)
                .nonResidence(List.of())
                .absences(List.of())
                .stays(stays)
                .credits(List.of())
                .build();
    }

    private static PeriodAbroad nonResidence(String from, String to) {
        return PeriodAbroad.builder()
                .type(PeriodAbroad.Type.CEASED_TO_RESIDE)
                .from(LocalDate.parse(from))
                .to(to == null ? null : LocalDate.parse(to))
                .build();
    }

    private static OasOneStartResponse calculate(OasEstimateRequest request) {
        return (OasOneStartResponse) OasTestUtils.calculate(request);
    }
}
