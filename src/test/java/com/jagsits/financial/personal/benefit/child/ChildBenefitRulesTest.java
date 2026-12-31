package com.jagsits.financial.personal.benefit.child;

import static com.jagsits.financial.personal.benefit.child.ChildBenefitsTestUtils.months;

import java.time.LocalDate;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The months the CPP's family allowance link reads (CPP Regulations s. 77(1)(c)), a death's six deemed among them. */
class ChildBenefitRulesTest implements WithAssertions {

    private final ChildBenefitRules rules = ChildBenefitsTestUtils.RULES;

    @Test
    void aLivingChildIsAQualifiedDependantFromTheMonthAfterItsBirthToTheLastBefore18() {
        assertThat(rules.qualifiedDependantMonths(LocalDate.parse("2020-03-10")))
                .isEqualTo(months("2020-04", "2038-03"));
    }

    @Test
    void aChildThatDiesIsDeemedOneForTheSixMonthsAfterItsDeathsMonth() {
        assertThat(rules.qualifiedDependantMonths(LocalDate.parse("2020-03-10"), LocalDate.parse("2026-12-31")))
                .contains(months("2020-04", "2027-06"));
    }

    @Test
    void aChildBornAndDeadInOneMonthIsDeemedOneForTheSixAfterIt() {
        assertThat(rules.qualifiedDependantMonths(LocalDate.parse("2028-08-02"), LocalDate.parse("2028-08-02")))
                .contains(months("2028-09", "2029-02"));
    }

    @Test
    void theDeemedMonthsStopAt18() {
        assertThat(rules.qualifiedDependantMonths(LocalDate.parse("2010-02-15"), LocalDate.parse("2027-12-01")))
                .contains(months("2010-03", "2028-02"));
    }

    @Test
    void aDeathBefore2025IsDeemedNoMonth() {
        assertThat(rules.qualifiedDependantMonths(LocalDate.parse("2020-03-10"), LocalDate.parse("2024-12-31")))
                .contains(months("2020-04", "2024-12"));
    }

    @Test
    void aChildBornAndDeadInOneMonthBefore2025IsInNone() {
        assertThat(rules.qualifiedDependantMonths(LocalDate.parse("2024-08-02"), LocalDate.parse("2024-08-20")))
                .isEmpty();
    }
}
