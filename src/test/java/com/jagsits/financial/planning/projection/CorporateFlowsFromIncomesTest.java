package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomePayment;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Corporate payroll flows from scheduled income payments, in particular {@link IncomePayment.Type#SALARY_OWED_AT_DEATH}
 * retaining employer CPP and deductions borne when paid in the year of death.
 */
class CorporateFlowsFromIncomesTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final IncomeId SALARY_ID = IncomeId.of("salary");
    private static final AccountId CHEQUING = AccountId.of("chequing");

    @Test
    void salaryOwedAtDeathIncludesEmployerContributionsAndDeductionsBorne() {
        var payment = salaryPayment(
                LocalDate.parse("2026-09-30"),
                IncomePayment.Type.SALARY_OWED_AT_DEATH,
                Money.of("2000.00"),
                Money.of("1681.00"),
                Money.of("119.00"),
                Money.of("25.00"));

        var flow = payrollFlow(payment);

        assertThat(flow.owedAtDeath()).isTrue();
        assertThat(flow.gross()).isEqualTo(Money.of("2000.00"));
        assertThat(flow.amount()).isEqualTo(Money.of("2144.00"));
        assertThat(flow.remitted()).isEqualTo(Money.of("463.00"));
        assertThat(flow.cashMoved()).isEqualTo(Money.of("-1681.00"));
    }

    @Test
    void salaryOwedAtDeathInALaterYearWithNoContributionsMatchesGross() {
        var payment = salaryPayment(
                LocalDate.parse("2027-01-31"),
                IncomePayment.Type.SALARY_OWED_AT_DEATH,
                Money.of("2000.00"),
                Money.of("1700.00"),
                Money.ZERO,
                Money.ZERO);

        var flow = payrollFlow(payment);

        assertThat(flow.owedAtDeath()).isTrue();
        assertThat(flow.gross()).isEqualTo(Money.of("2000.00"));
        assertThat(flow.amount()).isEqualTo(Money.of("2000.00"));
        assertThat(flow.remitted()).isEqualTo(Money.of("300.00"));
        assertThat(flow.cashMoved()).isEqualTo(Money.of("-1700.00"));
    }

    @Test
    void regularSalaryIncludesEmployerContributionsAndDeductionsBorne() {
        var payment = salaryPayment(
                LocalDate.parse("2026-06-30"),
                IncomePayment.Type.SALARY,
                Money.of("2000.00"),
                Money.of("1600.00"),
                Money.of("119.00"),
                Money.ZERO);

        var flow = payrollFlow(payment);

        assertThat(flow.owedAtDeath()).isFalse();
        assertThat(flow.amount()).isEqualTo(Money.of("2119.00"));
        assertThat(flow.remitted()).isEqualTo(Money.of("519.00"));
    }

    private static CorporateFlow.Payroll payrollFlow(IncomePayment payment) {
        var income = Json.mapper().readValue("""
                        {"_type": "SALARY", "id": "salary", "personId": "alex", "payerId": "opco"}
                        """, Income.class);
        var year = IncomeYear.builder()
                .year(Year.from(payment.date()))
                .payments(List.of(payment))
                .income(Map.of())
                .totalIncome(Money.ZERO)
                .byPerson(Map.of())
                .checked(TablesUsed.NONE)
                .t4s(List.of())
                .payrolls(Map.of())
                .deathBenefits(Map.of())
                .cppRequests(Map.of())
                .build();
        return CorporateFlowsFromIncomes.of(List.of(income), List.of(year)).stream()
                .filter(CorporateFlow.Payroll.class::isInstance)
                .map(CorporateFlow.Payroll.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static IncomePayment salaryPayment(
            LocalDate date,
            IncomePayment.Type type,
            Money gross,
            Money net,
            Money employerContributions,
            Money deductionsBorne) {
        return new IncomePayment(
                date,
                SALARY_ID,
                ALEX,
                List.of(),
                null,
                type,
                gross,
                net,
                gross.minus(net),
                TaxableAmounts.NONE,
                employerContributions,
                deductionsBorne,
                CHEQUING,
                TablesUsed.NONE,
                null,
                null);
    }
}
