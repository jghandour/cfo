package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.EarlierYearRemuneration;
import com.jagsits.financial.corporate.tax.UnpaidRemuneration;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomePayment;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A salary of $1,000 a month in 2027, its February to June pays missed and made up on September 30, each a part of its own (ITA s. 78(4):
 * "unpaid on the day that is 180 days after the end of the taxation year in which the expense was incurred"): the
 * payer accrues what it owes on its own taxation year's last day, and the pay made up is an earlier year's only where
 * that year ended between.
 */
class SalaryArrearsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final IncomeId SALARY = IncomeId.of("salary");
    private static final Year YEAR = Year.of(2027);
    private static final LocalDate MADE_UP = LocalDate.parse("2027-09-30");
    private static final Money MONTH = Money.of("1000");
    private static final Money MISSED = Money.of("5000");

    @Test
    void aJune30PayerOwesItAtItsYearEndAndPaysItInTheNext() {
        var arrears = arrears(Corporation.builder()
                .id(OPCO)
                .taxYearEnd(MonthDay.parse("--06-30"))
                .build());

        assertThat(arrears.missed()).isEqualTo(Map.of(YEAR, Map.of(OPCO, MISSED)));
        assertThat(arrears.accruals()).hasSize(2);
        var owed = arrears.accruals().get(0);
        assertThat(owed.date()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(owed.amount()).isEqualTo(MISSED);
        assertThat(owed.owing()).isEqualTo(MISSED);
        assertThat(owed.unpaid())
                .hasSize(5)
                .containsOnly(UnpaidRemuneration.builder()
                        .amount(MONTH)
                        .paymentDate(MADE_UP)
                        .build());
        assertThat(owed.earlierYearsPaid()).isEmpty();
        var paid = arrears.accruals().get(1);
        assertThat(paid.date()).isEqualTo(LocalDate.parse("2028-06-30"));
        assertThat(paid.amount()).isEqualTo(MISSED.negate());
        assertThat(paid.owing()).isEqualTo(Money.ZERO);
        assertThat(paid.unpaid()).isEmpty();
        assertThat(paid.earlierYearsPaid())
                .hasSize(5)
                .containsOnly(EarlierYearRemuneration.builder()
                        .year(YEAR)
                        .yearEnd(LocalDate.parse("2027-06-30"))
                        .amount(MONTH)
                        .paymentDate(MADE_UP)
                        .build());
    }

    /** Missed and made up within its one taxation year, nothing is owed at its end. */
    @Test
    void aDecember31PayerOwesNothingAtItsYearEnd() {
        var arrears = arrears(Corporation.builder().id(OPCO).build());

        assertThat(arrears.missed()).isEqualTo(Map.of(YEAR, Map.of(OPCO, MISSED)));
        assertThat(arrears.accruals()).isEmpty();
    }

    private static SalaryArrears arrears(Corporation payer) {
        var declared = new ArrayList<IncomePayment>();
        var paid = new ArrayList<IncomePayment>();
        for (int month = 1; month <= 12; month++) {
            LocalDate day = YEAR.atMonth(month).atEndOfMonth();
            declared.add(pay(day, MONTH));
            boolean missed = month >= 2 && month <= 6;
            if (!missed) {
                paid.add(pay(day, day.equals(MADE_UP) ? MONTH.plus(MISSED) : MONTH));
            }
        }
        return SalaryArrears.of(
                List.of(salary()), List.of(year(declared)), List.of(year(paid)), _ -> LocalDate.MAX, _ -> payer);
    }

    private static Income salary() {
        return Json.mapper().readValue("""
                        {"_type": "SALARY", "id": "salary", "personId": "alex", "payerId": "opco"}
                        """, Income.class);
    }

    private static IncomePayment pay(LocalDate date, Money gross) {
        return new IncomePayment(
                date,
                SALARY,
                ALEX,
                List.of(),
                null,
                IncomePayment.Type.SALARY,
                gross,
                gross,
                Money.ZERO,
                TaxableAmounts.NONE,
                Money.ZERO,
                Money.ZERO,
                AccountId.of("chequing"),
                TablesUsed.NONE,
                null,
                null);
    }

    private static IncomeYear year(List<IncomePayment> payments) {
        return IncomeYear.builder()
                .year(YEAR)
                .payments(payments)
                .income(Map.of())
                .totalIncome(Money.ZERO)
                .byPerson(Map.of())
                .checked(TablesUsed.NONE)
                .t4s(List.of())
                .payrolls(Map.of())
                .deathBenefits(Map.of())
                .cppRequests(Map.of())
                .build();
    }
}
