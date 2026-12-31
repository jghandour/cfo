package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.common.Totals;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A statement of estimated income's other employment income (OAS Act s. 14(2)(b)) is the pay of the salaries that go
 * on, with the employee's EI premiums and CPP contributions on it, base and enhanced, which the GIS calculator takes
 * off (s. 2 "income" (a)(ii), (iii)). Worked by hand.
 */
class EstimatedIncomesTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final IncomeId ENDED = IncomeId.of("ended");
    private static final IncomeId CONTINUES = IncomeId.of("continues");

    @Test
    void otherEmploymentIncomeIsThePayThatGoesOnWithItsEiAndCpp() {
        var flows = List.of(
                pay(ENDED, LocalDate.parse("2027-03-15"), "2000", "32.80", "119.00", "20.00"),
                pay(CONTINUES, LocalDate.parse("2027-03-31"), "1000", "16.40", "59.50", "10.00"),
                pay(CONTINUES, LocalDate.parse("2027-04-30"), "1000", "16.40", "59.50", "10.00"));

        var year = EstimatedIncomes.scheduled(List.of(ALEX), flows).get(ALEX);

        var bothPays = EstimatedIncomes.Pay.builder()
                .gross(Money.of("4000"))
                .eiPremiums(Money.of("65.60"))
                .cppContributions(Money.of("238.00"))
                .enhancedCppContributions(Money.of("40.00"))
                .build();
        var onePay = EstimatedIncomes.Pay.builder()
                .gross(Money.of("2000"))
                .eiPremiums(Money.of("32.80"))
                .cppContributions(Money.of("119.00"))
                .enhancedCppContributions(Money.of("20.00"))
                .build();
        assertThat(year).isNotNull();
        assertThat(year.payBut(null)).isEqualTo(bothPays);
        assertThat(year.payBut(ENDED)).isEqualTo(onePay);
        assertThat(year.payBut(CONTINUES)).isEqualTo(onePay);
    }

    /**
     * Ontario's statement's other income keeps the deduction net income takes for the enhanced CPP on the salaries
     * that go on (ITA s. 60(e.1)): $10 a pay on the continuing salary, $20 on the one that ended. Worked by hand.
     */
    @Test
    void enhancedCppIsByTheSalariesThatGoOn() {
        var flows = List.of(
                pay(ENDED, LocalDate.parse("2027-03-15"), "2000", "32.80", "119.00", "20.00"),
                pay(CONTINUES, LocalDate.parse("2027-03-31"), "1000", "16.40", "59.50", "10.00"),
                pay(CONTINUES, LocalDate.parse("2027-04-30"), "1000", "16.40", "59.50", "10.00"));

        var year = EstimatedIncomes.scheduled(List.of(ALEX), flows).get(ALEX);

        assertThat(year).isNotNull();
        assertThat(year.payBut(ENDED).enhancedCppContributions()).isEqualTo(Money.of("20.00"));
        assertThat(year.payBut(null).enhancedCppContributions()).isEqualTo(Money.of("40.00"));
    }

    /**
     * A pay received by another than the employee who earned it: its CPP and EI are the employee's (CPP s. 8(1), EI Act
     * s. 82(1)), so the receiver's s. 2 income is the whole $2,000 and the employee's has none of it.
     */
    @Test
    void aPayReceivedByAnotherKeepsItsDeductionsTheEmployees() {
        var flows = List.of(pay(ENDED, LocalDate.parse("2027-03-15"), "2000", "32.80", "119.00", "20.00").toBuilder()
                .personId(SAM)
                .earnerId(ALEX)
                .build());

        var years = EstimatedIncomes.scheduled(List.of(ALEX, SAM), flows);

        assertThat(years.get(SAM).payBut(null))
                .isEqualTo(EstimatedIncomes.Pay.NONE.toBuilder()
                        .gross(Money.of("2000"))
                        .build());
        assertThat(years.get(ALEX).payBut(null)).isEqualTo(EstimatedIncomes.Pay.NONE);
    }

    private static HouseholdFlow.Income pay(
            IncomeId salary, LocalDate date, String gross, String ei, String cpp, String enhanced) {
        var deductions = Totals.byEnum(TaxCharacter.class);
        deductions.add(TaxCharacter.EI_PREMIUM, Money.of(ei));
        deductions.add(TaxCharacter.CPP_CONTRIBUTION, Money.of(cpp));
        deductions.add(TaxCharacter.CPP_ENHANCED_CONTRIBUTION, Money.of(enhanced));
        return HouseholdFlow.Income.builder()
                .date(date)
                .amount(Money.of(gross))
                .toAccountId(AccountId.of("chequing"))
                .personId(ALEX)
                .incomeId(salary)
                .gross(Money.of(gross))
                .withheld(Money.ZERO)
                .deductions(TaxableAmounts.of(deductions))
                .origin(FlowOrigin.SCHEDULED)
                .character(TaxCharacter.EMPLOYMENT)
                .tables(TablesUsed.NONE)
                .build();
    }
}
