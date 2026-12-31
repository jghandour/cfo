package com.jagsits.financial.planning.projection.validation;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.planning.account.ChequingAccount;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.ConstraintViolation;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Validation of {@code opening.precedingCalendarYear} and {@code openingBusinessLimitShare} in
 * {@link OpeningTaxYearsBeforeStart} for corporations whose last taxation year ended in the plan's start calendar year.
 */
class OpeningTaxYearsBeforeStartTest implements WithAssertions {

    private final PlanNormalizer planNormalizer = PlanningTestUtils.planNormalizer();

    private static final PersonId ALEX = PersonId.of("alex");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");

    @Test
    void precedingCalendarYearIsRequiredWhenOpeningEndedInStartYear() {
        var corp =
                holdco(MonthDay.parse("--06-30")).withOpening(Opening.builder().build());

        var paths = paths(request(LocalDate.parse("2026-09-01"), corp));

        assertThat(paths).contains("corporations[0].opening.precedingCalendarYear");
    }

    @Test
    void openingBusinessLimitShareIsRequiredWhenAssociatedOpeningEndedInStartYear() {
        var corp = holdco(MonthDay.parse("--06-30"))
                .withOpening(Opening.builder()
                        .associated(true)
                        .precedingCalendarYear(
                                Opening.PrecedingCalendarYear.builder().build())
                        .build());

        var paths = paths(request(LocalDate.parse("2026-09-01"), corp));

        assertThat(paths).contains("corporations[0].opening.businessLimitShare");
        assertThat(paths).doesNotContain("corporations[0].opening.precedingCalendarYear");
    }

    @Test
    void bothFieldsPassWhenGivenForAssociatedOpeningEndingInStartYear() {
        var corp = holdco(MonthDay.parse("--06-30"))
                .withOpening(Opening.builder()
                        .associated(true)
                        .businessLimitShare(Rate.of("0.40"))
                        .precedingCalendarYear(Opening.PrecedingCalendarYear.builder()
                                .adjustedAggregateInvestmentIncome(Money.of(100_000))
                                .build())
                        .build());

        var paths = paths(request(LocalDate.parse("2026-09-01"), corp));

        assertThat(paths)
                .doesNotContain("corporations[0].opening.precedingCalendarYear")
                .doesNotContain("corporations[0].opening.businessLimitShare");
    }

    @Test
    void bothFieldsAreRefusedWhenOpeningEndedInEarlierCalendarYear() {
        var corp = holdco(MonthDay.parse("--12-31"))
                .withOpening(Opening.builder()
                        .businessLimitShare(Rate.of("0.40"))
                        .precedingCalendarYear(
                                Opening.PrecedingCalendarYear.builder().build())
                        .build());

        var paths = paths(request(LocalDate.parse("2026-09-01"), corp));

        assertThat(paths)
                .contains("corporations[0].opening.precedingCalendarYear")
                .contains("corporations[0].opening.businessLimitShare");
    }

    @Test
    void openingBusinessLimitShareIsRefusedWhenNotAssociated() {
        var unassociated = holdco(MonthDay.parse("--06-30"))
                .withOpening(Opening.builder()
                        .associated(false)
                        .businessLimitShare(Rate.of("0.40"))
                        .precedingCalendarYear(
                                Opening.PrecedingCalendarYear.builder().build())
                        .build());
        assertThat(paths(request(LocalDate.parse("2026-09-01"), unassociated)))
                .contains("corporations[0].opening.businessLimitShare")
                .doesNotContain("corporations[0].opening.precedingCalendarYear");
    }

    private static Corporation holdco(MonthDay yearEnd) {
        return Corporation.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .province(Province.ON)
                .taxYearEnd(yearEnd)
                .shareholders(
                        List.of(Corporation.Shareholder.builder().holderId(ALEX).build()))
                .accounts(List.of(ChequingAccount.builder()
                        .id(AccountId.of("holdco-cash"))
                        .balance(Money.of(10_000))
                        .cashFlowAccount(true)
                        .build()))
                .build();
    }

    private static ProjectionRequest request(LocalDate startDate, Corporation corporation) {
        return ProjectionRequest.builder()
                .startDate(startDate)
                .people(List.of(Taxpayer.builder()
                        .id(ALEX)
                        .name("Alex")
                        .birthDate(LocalDate.parse("1960-01-01"))
                        .retirementDate(LocalDate.parse("2030-01-01"))
                        .lifeExpectancy(70)
                        .residences(List.of(Residence.builder()
                                .from(LocalDate.MIN)
                                .province(Province.ON)
                                .build()))
                        .build()))
                .corporations(List.of(corporation))
                .build();
    }

    private List<String> paths(ProjectionRequest request) {
        Set<ConstraintViolation<ProjectionRequest>> violations =
                planNormalizer.validator(request).validate(request);
        return violations.stream().map(v -> v.getPropertyPath().toString()).toList();
    }
}
