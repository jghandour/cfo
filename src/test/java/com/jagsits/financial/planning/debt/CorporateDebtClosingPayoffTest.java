package com.jagsits.financial.planning.debt;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Verifies static corporate non-mortgage debts are paid off on corporate closing before wind-up distributions. */
class CorporateDebtClosingPayoffTest implements WithAssertions {

    @Test
    void staticCorporateLoanIsPaidOffOnClosingDate() {
        var corpId = CorporationId.of("opco");
        var debtId = DebtId.of("term-loan");
        var loan = CorporateDebt.builder()
                .id(debtId)
                .name("Term loan")
                .type(Debt.Type.LOAN)
                .balance(Money.of(100_000))
                .interestRate(Rate.ZERO)
                .payment(Money.of(1_000))
                .frequency(Frequency.MONTHLY)
                .build();
        var alex = Taxpayer.builder()
                .id(PersonId.of("alex"))
                .name("Alex")
                .birthDate(LocalDate.parse("1960-01-01"))
                .retirementDate(LocalDate.parse("2026-01-01"))
                .lifeExpectancy(68)
                .build();
        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), List.of(alex));
        var closes = LocalDate.parse("2027-06-30");

        var result = new DefaultDebtProjector()
                .projectCorporate(
                        Map.of(corpId, List.of(loan)), id -> id.equals(corpId) ? closes : null, timeline, null, null);

        assertThat(result.years().get(corpId).get(Year.of(2027)).get(debtId).closingBalance())
                .isEqualTo(Money.ZERO);
        assertThat(result.payments()).anySatisfy(p -> {
            assertThat(p.date()).isEqualTo(closes);
            assertThat(p.principalPaid()).isGreaterThan(Money.ZERO);
            assertThat(p.amount()).isEqualTo(p.principalPaid());
        });
    }
}
