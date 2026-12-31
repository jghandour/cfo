package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The separate return of rights or things (s. 70(2)) where no reference model reaches: worked by hand from the Act. */
class RightsOrThingsReturnTest implements WithAssertions {

    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId ALEX = PersonId.of("alex");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    /**
     * One entitled to both the spouse amount (s. 118(1)(a)) and the amount for an eligible dependant ((b), unmarried
     * before the union at some time in the year) chooses on the separate return of rights or things ((b)'s opening
     * words; s. 118(4)(a)): Sam (40, $300,000 of interest, supporting Alex) marries Alex, with $13,500 of interest, on
     * March 15, 2026, and dies June 30, owed $30,000 of salary; Sam's child of 5 has $13,000 of income. Each amount the
     * separate return claims is Sam's own entitlement (s. 70(2)(c)), worked on the final return's income: its basic
     * personal amount ground to $14,829 (s. 118(1.1)), (a) $1,329, (b) $1,829, and no Canada employment amount (the
     * final return has no employment income). The final return claims (b), leaving the separate return either; there,
     * federally $4,200 less 14% of $14,829 + $1,829, $1,867.88, against (a)'s $1,937.88; Ontario's $1,515 less 5.05% of
     * $12,989 (s. 9(3) and (4) nil at incomes over $12,132), $859.06, taken to nil by LIFT's $875 (the family's $43,500
     * under $65,000). No model of a union in the year, so the engine against the hand-worked figure (2026-12-11, the
     * reading of s. 70(2)(c) in docs/model/personal-tax.md, Readings).
     */
    @Test
    void separateReturnChoosesTheEligibleDependantOverTheSpouseAmount() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(true)
                .unionDate(LocalDate.parse("2026-03-15"))
                .monthsMarried(10)
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .people(List.of(
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(SAM)
                                .province(Province.ON)
                                .age(40)
                                .interestAndInvestmentIncome(Money.of("300000"))
                                .supportsSpouse(true)
                                .dateOfDeath(LocalDate.parse("2026-06-30"))
                                .employmentIncomeOwedAtDeath(Money.of("30000"))
                                .build(),
                        PersonalTaxRequest.Taxpayer.builder()
                                .id(ALEX)
                                .province(Province.ON)
                                .age(40)
                                .interestAndInvestmentIncome(Money.of("13500"))
                                .build()))
                .dependants(List.of(PersonalTaxRequest.Dependant.builder()
                        .age(5)
                        .netIncome(Money.of("13000"))
                        .claimantIds(List.of(SAM))
                        .build()))
                .build();

        var sam = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();

        assertThat(sam.findRightsOrThingsTax()).hasValue(Money.of("1867.88"));
    }
}
