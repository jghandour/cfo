package com.jagsits.financial.planning.debt;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies that debts originated before {@code planStart} advance their anniversary prepayment counter so
 * {@code annualPrepayment} never emits backdated or duplicate prepayments in early plan years.
 */
class DebtAnniversaryPrepaymentTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final AccountId CASH = AccountId.of("cash");
    private static final LocalDate PLAN_START = LocalDate.parse("2026-01-01");

    @Test
    void amortizedDebtOriginatedYearsBeforePlanStartFiresPrepaymentsOnlyOnFutureAnniversaries() {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .name("Alex")
                .birthDate(LocalDate.parse("1960-01-01"))
                .retirementDate(PLAN_START)
                .lifeExpectancy(68)
                .build();
        var timeline = Timeline.of(PLAN_START, List.of(alex));
        var events = LifeEvents.of(List.of(LifeEvent.Death.builder()
                .personId(ALEX)
                .date(LocalDate.parse("2028-12-31"))
                .build()));

        // Originated 2021-06-15 (4.5 years before planStart 2026-01-01): anniversaries in plan are 2026-06-15,
        // 2027-06-15, 2028-06-15 — never backdated to 2022-06-15..2025-06-15.
        var midYearMortgage = Debt.builder()
                .id(DebtId.of("mid-year"))
                .name("Mid-year mortgage")
                .type(Debt.Type.MORTGAGE)
                .ownerId(ALEX)
                .balance(Money.of(200_000))
                .interestRate(Rate.ZERO)
                .payment(Money.of(1_000))
                .frequency(Frequency.MONTHLY)
                .advanced(PlanDate.of(LocalDate.parse("2021-06-15")))
                .annualPrepayment(Money.of(10_000))
                .build();

        var midYearResult = new DefaultDebtProjector()
                .project(List.of(midYearMortgage), CASH, timeline, events, List.of(), List.of(alex));
        var midYearPrepayments = midYearResult.payments().stream()
                .filter(p -> p.amount().equals(Money.of(10_000)))
                .toList();

        assertThat(midYearResult.payments())
                .allSatisfy(p -> assertThat(p.date()).isAfterOrEqualTo(PLAN_START));
        assertThat(midYearPrepayments)
                .extracting(DebtPayment::date)
                .containsExactly(
                        LocalDate.parse("2026-06-15"), LocalDate.parse("2027-06-15"), LocalDate.parse("2028-06-15"));

        // Originated 2021-01-01 (exactly 5 years before planStart 2026-01-01): 5th anniversary equals planStart, so it
        // fires once on 2026-01-01 and then 2027-01-01 and 2028-01-01 without backdating or duplicating.
        var exactAnniversaryDebt = midYearMortgage.toBuilder()
                .id(DebtId.of("exact-anniv"))
                .advanced(PlanDate.of(LocalDate.parse("2021-01-01")))
                .build();

        var exactResult = new DefaultDebtProjector()
                .project(List.of(exactAnniversaryDebt), CASH, timeline, events, List.of(), List.of(alex));
        var exactPrepayments = exactResult.payments().stream()
                .filter(p -> p.amount().equals(Money.of(10_000)))
                .toList();

        assertThat(exactResult.payments()).allSatisfy(p -> assertThat(p.date()).isAfterOrEqualTo(PLAN_START));
        assertThat(exactPrepayments)
                .extracting(DebtPayment::date)
                .containsExactly(
                        LocalDate.parse("2026-01-01"), LocalDate.parse("2027-01-01"), LocalDate.parse("2028-01-01"));
    }

    @Test
    void revolvingFacilityOriginatedBeforePlanStartAdvancesAnniversaryPastPlanStart() {
        var lastDay = LocalDate.parse("2028-12-31");
        var terms = Debt.builder()
                .id(DebtId.of("heloc"))
                .name("HELOC")
                .type(Debt.Type.HELOC)
                .ownerId(ALEX)
                .balance(Money.of(100_000))
                .interestRate(Rate.of("0.05"))
                .frequency(Frequency.MONTHLY)
                .annualPrepayment(Money.of(5_000))
                .build();

        // Mid-year origination 2021-06-15: no prepayment before 2026-06-15; fires once on 2026-06-15, not again in
        // 2026.
        var midYear = new RevolvingFacility(terms, null, LocalDate.parse("2021-06-15"), PLAN_START);
        assertThat(midYear.annualPrepaymentDue(LocalDate.parse("2026-01-15"), lastDay))
                .isEqualTo(Money.ZERO);
        assertThat(midYear.annualPrepaymentDue(LocalDate.parse("2026-05-15"), lastDay))
                .isEqualTo(Money.ZERO);
        assertThat(midYear.annualPrepaymentDue(LocalDate.parse("2026-06-15"), lastDay))
                .isEqualTo(Money.of(5_000));
        assertThat(midYear.annualPrepaymentDue(LocalDate.parse("2026-07-15"), lastDay))
                .isEqualTo(Money.ZERO);
        assertThat(midYear.annualPrepaymentDue(LocalDate.parse("2027-06-15"), lastDay))
                .isEqualTo(Money.of(5_000));

        // Exact boundary: 2021-01-01 + 5y == planStart (2026-01-01): fires once on planStart, not again on 2026-02-01.
        var exact = new RevolvingFacility(terms, null, LocalDate.parse("2021-01-01"), PLAN_START);
        assertThat(exact.annualPrepaymentDue(PLAN_START, lastDay)).isEqualTo(Money.of(5_000));
        assertThat(exact.annualPrepaymentDue(LocalDate.parse("2026-02-01"), lastDay))
                .isEqualTo(Money.ZERO);
        assertThat(exact.annualPrepaymentDue(LocalDate.parse("2027-01-01"), lastDay))
                .isEqualTo(Money.of(5_000));

        // Leap-day origination 2020-02-29 with planStart 2026-03-01: 2026-02-28 < planStart, so first is 2027-02-28.
        var leap = new RevolvingFacility(terms, null, LocalDate.parse("2020-02-29"), LocalDate.parse("2026-03-01"));
        assertThat(leap.annualPrepaymentDue(LocalDate.parse("2026-03-29"), lastDay))
                .isEqualTo(Money.ZERO);
        assertThat(leap.annualPrepaymentDue(LocalDate.parse("2027-02-28"), lastDay))
                .isEqualTo(Money.of(5_000));
    }
}
