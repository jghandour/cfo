package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.common.Totals;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.income.IncomePayment;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A salary owed at the death paid to the estate and passed on to two heirs: the CPP and EI deducted from it are the
 * deceased employee's (CPP s. 8(1), EI Act s. 82(1)), claimed once on their return, not on the heirs'. Every plan death
 * is a December 31, so a projection pays such a salary only in a later year, when the calculator deducts none; this
 * pins the flows a salary paid in the year of death (here a June 30 death) would book.
 */
class IncomeFlowsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId JORDAN = PersonId.of("jordan");

    private static final LocalDate DEATH = LocalDate.parse("2027-06-30");
    private static final LocalDate PAID = LocalDate.parse("2027-09-30");

    @Test
    void theDeductionsFromASalaryOwedAtTheDeathAreTheDeceasedsOnce() {
        var household = flows(List.of(SAM, JORDAN), PAID);

        assertThat(household).hasSize(2);
        assertThat(household).allSatisfy(f -> assertThat(f.findDeductedFrom()).contains(ALEX));
        assertThat(total(household, f -> f.deductions().get(TaxCharacter.CPP_CONTRIBUTION)))
                .isEqualTo(Money.of("119.00"));
        assertThat(total(household, f -> f.deductions().get(TaxCharacter.EI_PREMIUM)))
                .isEqualTo(Money.of("32.80"));
    }

    /** The estate keeps the net, but the final return claims the tax withheld (T4011, line 43700). */
    @Test
    void anEstateLeavingTheHouseholdPaidInTheYearOfDeathLeavesTheWithheldOnTheFinalReturn() {
        var household = flows(List.of(), PAID);

        assertThat(household).singleElement().isInstanceOfSatisfying(HouseholdFlow.Income.class, f -> {
            assertThat(f.amount()).isEqualTo(Money.ZERO);
            assertThat(f.gross()).isEqualTo(Money.ZERO);
            assertThat(f.earner()).isEqualTo(ALEX);
            assertThat(f.withheld()).isEqualTo(Money.of("200.00"));
            assertThat(f.deductions().get(TaxCharacter.CPP_CONTRIBUTION)).isEqualTo(Money.of("119.00"));
        });
    }

    /**
     * Paid in a later year, it's on the estate's reworked final return, whose balance isn't the household's: nothing is
     * booked.
     */
    @Test
    void anEstateLeavingTheHouseholdPaidInALaterYearBooksNothing() {
        assertThat(flows(List.of(), LocalDate.parse("2028-01-31"))).isEmpty();
    }

    private static List<HouseholdFlow.Scheduled> flows(List<PersonId> heirs, LocalDate paid) {
        var deducted = Totals.byEnum(TaxCharacter.class);
        deducted.add(TaxCharacter.CPP_CONTRIBUTION, Money.of("119.00"));
        deducted.add(TaxCharacter.EI_PREMIUM, Money.of("32.80"));
        var owed = new IncomePayment(
                paid,
                IncomeId.of("salary"),
                ALEX,
                heirs,
                null,
                IncomePayment.Type.SALARY_OWED_AT_DEATH,
                Money.of("2000"),
                Money.of("1648.20"),
                Money.of("200.00"),
                TaxableAmounts.of(deducted),
                Money.ZERO,
                Money.ZERO,
                AccountId.of("chequing"),
                TablesUsed.NONE,
                null,
                null);
        var year = IncomeYear.builder()
                .year(Year.from(paid))
                .payments(List.of(owed))
                .income(Map.of())
                .totalIncome(Money.ZERO)
                .byPerson(Map.of())
                .checked(TablesUsed.NONE)
                .t4s(List.of())
                .payrolls(Map.of())
                .deathBenefits(Map.of())
                .cppRequests(Map.of())
                .build();
        var flows = new PlanFlows();
        IncomeFlows.builder()
                .incomes(List.of())
                .years(List.of(year))
                .deaths(_ -> DEATH)
                .build()
                .addTo(flows);
        return flows.household();
    }

    private static Money total(List<HouseholdFlow.Scheduled> flows, Function<HouseholdFlow, Money> amount) {
        return flows.stream().map(amount).collect(Money.summing());
    }
}
