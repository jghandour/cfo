package com.jagsits.financial.personal.benefit.cpp;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.Assignment;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.ContributingSpouse;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.Death;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.EachAge;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.FullDisabilityPensionRequest;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.Marriage;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.NonContributingSpouse;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.OneStart;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.OwnDisabilityPension;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.PostRetirementEarnings;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.RetirementPension;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.ReworkedRetirementPension;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.Survivor;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord.Disability;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord.EarningsDivision;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord.FamilyAllowanceMonths;
import java.math.BigDecimal;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** What the CPP estimate request's constraints refuse, each on its field with its message. */
class CppValidationTest implements WithAssertions {

    private static Set<ValidationError> errors(CppEstimateRequest request) {
        try {
            CppTestUtils.calculate(request);
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    private static ValidationError error(String field, String message) {
        return ValidationError.of(field, message);
    }

    private static YearMonth month(String yearMonth) {
        return YearMonth.parse(yearMonth);
    }

    private static CppServiceCanadaEstimate estimate(String annualAt65) {
        return CppServiceCanadaEstimate.builder().annualAt65(money(annualAt65)).build();
    }

    private static CppEstimateRequest.CppEstimateRequestBuilder baseRequest() {
        return CppEstimateRequest.builder()
                .birthDate(day("1961-05-15"))
                .source(estimate("12000"))
                .inflationRate(Rate.ZERO)
                .asOfYear(Year.of(2026));
    }

    @Test
    void refusesNonContributorAssignmentBeforeEligibleOrContributorFromNotAfterApproved() {
        var request = baseRequest()
                .birthDate(day("1961-05-10"))
                .starts(OneStart.builder()
                        .firstPayment(month("2026-06"))
                        .scheduleUntil(month("2027-12"))
                        .assignment(Assignment.builder()
                                .approved(month("2026-07"))
                                .spouse(NonContributingSpouse.builder()
                                        .birthDate(day("1970-03-01"))
                                        .contributorFrom(month("2026-05"))
                                        .build())
                                .build())
                        .build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error(
                                "starts.assignment.spouse.contributorFrom",
                                "must be after approved (CPP Act s. 65.1(7)(a))"),
                        error(
                                "starts.assignment.approved",
                                "must not be before the contributor's retirement pension is payable and the spouse"
                                        + " has reached 60 (CPP Act s. 65.1(7))"));
    }

    @Test
    void refusesContributingSpouseAssignmentBeforeBothPensionsPayable() {
        var request = baseRequest()
                .birthDate(day("1961-05-10"))
                .starts(OneStart.builder()
                        .firstPayment(month("2026-06"))
                        .scheduleUntil(month("2027-12"))
                        .assignment(Assignment.builder()
                                .approved(month("2021-06"))
                                .spouse(ContributingSpouse.builder()
                                        .birthDate(day("1962-01-20"))
                                        .source(estimate("6000"))
                                        .firstPayment(month("2021-12"))
                                        .build())
                                .cohabitedFrom(month("1990-07"))
                                .livingApartFrom(month("2027-06"))
                                .build())
                        .build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("starts.assignment.spouse.firstPayment", "must not be before 2022-02"),
                        error(
                                "starts.assignment.approved",
                                "must not be before both retirement pensions are payable (CPP Act s. 65.1(6))"));
    }

    @Test
    void refusesBenefitsBefore1974() {
        var request = CppEstimateRequest.builder()
                .birthDate(day("1908-03-15"))
                .source(CppEarningsRecord.builder()
                        .earnings(Map.of(Year.of(1966), money("5000"), Year.of(1967), money("5000")))
                        .disabilities(List.of(
                                Disability.builder().from(month("1975-01")).build(),
                                Disability.builder().from(month("1973-06")).build()))
                        .build())
                .inflationRate(Rate.ZERO)
                .asOfYear(Year.of(2026))
                .starts(OneStart.builder()
                        .firstPayment(month("1973-04"))
                        .scheduleUntil(month("1976-12"))
                        .death(Death.builder()
                                .date(day("1976-06-15"))
                                .survivor(Survivor.builder()
                                        .birthDate(day("1908-01-10"))
                                        .retirementPension(RetirementPension.builder()
                                                .firstPayment(month("1973-02"))
                                                .indexedFrom(Year.of(1973))
                                                .base(money("50"))
                                                .firstAdditional(Money.ZERO)
                                                .secondAdditional(Money.ZERO)
                                                .build())
                                        .build())
                                .build())
                        .build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error(
                                "starts.firstPayment",
                                "must not be before 1974-01: the CPP's earlier rules aren't modelled"),
                        error(
                                "source.disabilities[1].from",
                                "must not be before 1974-01: the CPP's earlier rules aren't modelled"),
                        error(
                                "starts.death.survivor.retirementPension.firstPayment",
                                "must not be before 1974-01: the CPP's earlier rules aren't modelled"),
                        error(
                                "starts.death.survivor.retirementPension.indexedFrom",
                                "must not be before 1974: the CPP's earlier rules aren't modelled"));
    }

    @Test
    void refusesDeathBefore1974() {
        var request = CppEstimateRequest.builder()
                .birthDate(day("1925-03-15"))
                .source(estimate("1000"))
                .inflationRate(Rate.ZERO)
                .asOfYear(Year.of(2026))
                .starts(OneStart.builder()
                        .firstPayment(month("1990-04"))
                        .scheduleUntil(month("1990-04"))
                        .death(Death.builder().date(day("1973-12-15")).build())
                        .build())
                .build();

        assertThat(errors(request))
                .containsExactly(error(
                        "starts.death.date", "must not be before 1974-01: the CPP's earlier rules aren't modelled"));
    }

    @Test
    void refusesInvalidDivisions() {
        var request = CppEstimateRequest.builder()
                .birthDate(day("1966-12-10"))
                .source(CppEarningsRecord.builder()
                        .earnings(Map.of(Year.of(1985), money("23400")))
                        .divisions(List.of(
                                EarningsDivision.builder()
                                        .from(Year.of(1990))
                                        .to(Year.of(1985))
                                        .spouseEarnings(Map.of(Year.of(1985), money("-1")))
                                        .build(),
                                EarningsDivision.builder()
                                        .from(Year.of(2000))
                                        .to(Year.of(2027))
                                        .spouseBirthDate(day("1968-04-02"))
                                        .build(),
                                EarningsDivision.builder()
                                        .from(Year.of(2000))
                                        .to(Year.of(2010))
                                        .tookPlace(month("2009-05"))
                                        .spouseBirthDate(day("1968-04-02"))
                                        .build()))
                        .build())
                .inflationRate(Rate.ZERO)
                .asOfYear(Year.of(2026))
                .starts(EachAge.builder().build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("source.divisions[2].tookPlace", "must not be before the year of to"),
                        error("source.divisions[0].spouseEarnings[1985]", "must be greater than or equal to 0"),
                        error("source.divisions[1].tookPlace", "must not be null"),
                        error("source.divisions[0].spouseBirthDate", "must not be null"),
                        error("source.divisions[0].to", "must not be before from"));
    }

    @Test
    void refusesEachAgeWithEstimateIncomeReceivedAndEarlyStopElection() {
        var request = baseRequest()
                .source(CppServiceCanadaEstimate.builder()
                        .annualAt65(money("12000"))
                        .incomeReceived(Map.of(month("2027-01"), money("5000")))
                        .build())
                .starts(EachAge.builder().electedToStop(month("2025-07")).build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error(
                                "source.incomeReceived",
                                "is read only for ONE_START's post-retirement earnings: EACH_AGE gives none"),
                        error("starts.electedToStop", "must be from 2026-05 to 2031-05"));
    }

    @Test
    void refusesEachAgeBirthBeforeDecember1913() {
        var request = CppEstimateRequest.builder()
                .birthDate(day("1913-11-30"))
                .source(estimate("1000"))
                .inflationRate(Rate.ZERO)
                .asOfYear(Year.of(2026))
                .starts(EachAge.builder().build())
                .build();

        assertThat(errors(request))
                .containsExactly(
                        error("birthDate", "must not be before 1913-12-01: the CPP's earlier rules aren't modelled"));
    }

    @Test
    void refusesStopElectionAfter70() {
        var request = baseRequest()
                .starts(OneStart.builder()
                        .firstPayment(month("2026-06"))
                        .scheduleUntil(month("2032-12"))
                        .postRetirementEarnings(List.of(PostRetirementEarnings.builder()
                                .year(Year.of(2031))
                                .earnings(money("10000"))
                                .build()))
                        .electedToStop(month("2031-07"))
                        .build())
                .build();

        assertThat(errors(request)).containsExactly(error("starts.electedToStop", "must be from 2026-05 to 2031-05"));
    }

    @Test
    void refusesInvalidFieldConstraints() {
        var request = CppEstimateRequest.builder()
                .source(CppEarningsRecord.builder()
                        .earnings(Map.of(Year.of(2020), money("-5")))
                        .futureEarnings(FutureEarnings.builder()
                                .annualAmount(money("1000"))
                                .build())
                        .familyAllowanceMonths(List.of(
                                FamilyAllowanceMonths.builder()
                                        .from(month("2015-04"))
                                        .to(month("2015-03"))
                                        .build(),
                                FamilyAllowanceMonths.builder()
                                        .from(month("2016-01"))
                                        .build()))
                        .disabilities(List.of(
                                Disability.builder().to(month("2020-01")).build(),
                                Disability.builder()
                                        .from(month("2021-06"))
                                        .to(month("2021-05"))
                                        .build()))
                        .build())
                .inflationRate(Rate.of("0.5"))
                .starts(EachAge.builder().detailStartAge(71).build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("starts.detailStartAge", "must be from 60 to 70"),
                        error("inflationRate", "must be less than or equal to 0.2"),
                        error("source.earnings[2020]", "must be greater than or equal to 0"),
                        error("birthDate", "must not be null"),
                        error("source.futureEarnings.untilDate", "must not be null"),
                        error("source.familyAllowanceMonths[0].to", "must not be before from"),
                        error("source.familyAllowanceMonths[1].to", "must not be null"),
                        error("source.disabilities[0].from", "must not be null"),
                        error("source.disabilities[1].to", "must not be before from"));
    }

    @Test
    void refusesOverlappingEarningsIncomeReceivedAndPostRetirementEarnings() {
        var request = baseRequest()
                .source(CppEarningsRecord.builder()
                        .earnings(Map.of(Year.of(2025), money("60000")))
                        .incomeReceived(Map.of(
                                month("2025-12"), money("5000"),
                                month("2026-01"), money("5000"),
                                month("2026-02"), money("5000")))
                        .build())
                .starts(OneStart.builder()
                        .firstPayment(month("2026-06"))
                        .scheduleUntil(month("2028-12"))
                        .postRetirementEarnings(List.of(PostRetirementEarnings.builder()
                                .year(Year.of(2026))
                                .earnings(money("10000"))
                                .build()))
                        .build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("source.incomeReceived", "must not have a month of a year earnings gives"),
                        error(
                                "starts.postRetirementEarnings[0].year",
                                "must not be a year source.incomeReceived gives"));
    }

    @Test
    void refusesOutOfRangePricesIndex() {
        var request = baseRequest()
                .prices(InflationIndexRequest.builder()
                        .rate(Rate.of("0.5"))
                        .rates(Map.of(Year.of(2027), Rate.of("-1")))
                        .build())
                .starts(OneStart.builder()
                        .firstPayment(month("2026-06"))
                        .scheduleUntil(month("2029-12"))
                        .build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("prices.rates[2027]", "must be greater than -1"),
                        error("prices.base", "must not be null"),
                        error("prices.rate", "must be less than or equal to 0.2"));
    }

    @Test
    void refusesInvalidOneStartDatesAndPostRetirementEarnings() {
        var request = baseRequest()
                .starts(OneStart.builder()
                        .firstPayment(month("2021-05"))
                        .scheduleUntil(month("2021-04"))
                        .death(Death.builder()
                                .date(day("1961-04-15"))
                                .survivor(Survivor.builder()
                                        .birthDate(day("1960-01-10"))
                                        .marriage(Marriage.builder()
                                                .date(day("1961-04-20"))
                                                .cohabitedFrom(day("1961-04-16"))
                                                .build())
                                        .retirementPension(RetirementPension.builder()
                                                .firstPayment(month("2020-01"))
                                                .indexedFrom(Year.of(2030))
                                                .base(money("800"))
                                                .firstAdditional(Money.ZERO)
                                                .secondAdditional(Money.ZERO)
                                                .build())
                                        .build())
                                .build())
                        .postRetirementEarnings(List.of(
                                PostRetirementEarnings.builder()
                                        .year(Year.of(2020))
                                        .earnings(money("1000"))
                                        .build(),
                                PostRetirementEarnings.builder()
                                        .year(Year.of(2022))
                                        .earnings(money("1000"))
                                        .build()))
                        .electedToStop(month("2021-04"))
                        .build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("starts.death.survivor.retirementPension.firstPayment", "must not be before 2020-02"),
                        error("starts.firstPayment", "must not be before 2021-06"),
                        error("starts.death.date", "must not be before the birth date"),
                        error("starts.death.survivor.marriage.date", "must not be after the date of death"),
                        error("starts.death.survivor.marriage.cohabitedFrom", "must not be after the date of death"),
                        error("starts.postRetirementEarnings[1].year", "must not be after electedToStop's year"),
                        error("starts.electedToStop", "must not be before firstPayment"),
                        error(
                                "starts.death.date",
                                "must not be before 1974-01: the CPP's earlier rules aren't modelled"),
                        error("starts.postRetirementEarnings[0].year", "must not be before firstPayment's year"),
                        error("starts.electedToStop", "must be from 2026-05 to 2031-05"));
    }

    @Test
    void refusesScheduleUntilBeforeFirstPayment() {
        var request = baseRequest()
                .starts(OneStart.builder()
                        .firstPayment(month("2027-06"))
                        .scheduleUntil(month("2027-05"))
                        .death(Death.builder().date(day("2027-06-15")).build())
                        .build())
                .build();

        assertThat(errors(request)).containsExactly(error("starts.scheduleUntil", "must not be before firstPayment"));
    }

    @Test
    void refusesInvalidSurvivorDisabilityPensions() {
        var request = baseRequest()
                .birthDate(day("1962-05-15"))
                .starts(OneStart.builder()
                        .firstPayment(month("2027-06"))
                        .scheduleUntil(month("2027-12"))
                        .death(Death.builder()
                                .date(day("2026-06-15"))
                                .survivor(Survivor.builder()
                                        .birthDate(day("1962-01-10"))
                                        .retirementPension(RetirementPension.builder()
                                                .firstPayment(month("2026-01"))
                                                .indexedFrom(Year.of(2026))
                                                .base(money("500"))
                                                .firstAdditional(Money.ZERO)
                                                .secondAdditional(Money.ZERO)
                                                .build())
                                        .disabilityPensions(List.of(
                                                OwnDisabilityPension.builder()
                                                        .deemed(month("2020-03"))
                                                        .firstPayment(month("2020-03"))
                                                        .lastPayment(month("2027-02"))
                                                        .flatRate(money("500"))
                                                        .base(money("800"))
                                                        .firstAdditional(Money.ZERO)
                                                        .secondAdditional(Money.ZERO)
                                                        .build(),
                                                OwnDisabilityPension.builder()
                                                        .deemed(month("2024-01"))
                                                        .firstPayment(month("2024-05"))
                                                        .lastPayment(month("2024-04"))
                                                        .flatRate(money("500"))
                                                        .base(money("800"))
                                                        .firstAdditional(Money.ZERO)
                                                        .secondAdditional(Money.ZERO)
                                                        .build()))
                                        .fullDisabilityPensionRequest(FullDisabilityPensionRequest.builder()
                                                .prejudicedByDisabilityPension(true)
                                                .build())
                                        .build())
                                .build())
                        .build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("starts.death.survivor.disabilityPensions[0].firstPayment", "must be after 2020-03"),
                        error("starts.death.survivor.disabilityPensions[0].lastPayment", "must not be after 2027-01"),
                        error("starts.death.survivor.disabilityPensions[0].lastPayment", "must not be after 2025-12"),
                        error("starts.death.survivor.disabilityPensions[1].firstPayment", "must be after 2027-02"),
                        error("starts.death.survivor.disabilityPensions[1].lastPayment", "must be after 2024-04"));
    }

    @Test
    void refusesSurvivorReworkedNotAfterFirstPayment() {
        var request = CppEstimateRequest.builder()
                .birthDate(day("1961-03-20"))
                .source(estimate("14400"))
                .inflationRate(Rate.ZERO)
                .asOfYear(Year.of(2026))
                .starts(OneStart.builder()
                        .firstPayment(month("2026-04"))
                        .scheduleUntil(month("2031-04"))
                        .death(Death.builder()
                                .date(day("2026-05-05"))
                                .survivor(Survivor.builder()
                                        .birthDate(day("1966-03-10"))
                                        .retirementPension(RetirementPension.builder()
                                                .firstPayment(month("2026-04"))
                                                .indexedFrom(Year.of(2026))
                                                .base(money("300"))
                                                .firstAdditional(Money.ZERO)
                                                .secondAdditional(Money.ZERO)
                                                .reworked(List.of(
                                                        ReworkedRetirementPension.builder()
                                                                .from(month("2026-04"))
                                                                .base(money("700"))
                                                                .firstAdditional(Money.ZERO)
                                                                .secondAdditional(Money.ZERO)
                                                                .adjustmentFactor(Factor.of(new BigDecimal("0.712")))
                                                                .build(),
                                                        ReworkedRetirementPension.builder()
                                                                .from(month("2026-03"))
                                                                .base(money("700"))
                                                                .firstAdditional(Money.ZERO)
                                                                .secondAdditional(Money.ZERO)
                                                                .adjustmentFactor(Factor.of(new BigDecimal("0.712")))
                                                                .build()))
                                                .build())
                                        .build())
                                .build())
                        .build())
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("starts.death.survivor.retirementPension.reworked[0].from", "must be after 2026-04"),
                        error("starts.death.survivor.retirementPension.reworked[1].from", "must be after 2026-04"));
    }
}
