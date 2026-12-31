package com.jagsits.financial.personal.benefit.cpp;

import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;

/**
 * The CPP Act's constants (reference/cpp/retirement-pension.json), as validation and the projection read them; the
 * pension itself is {@link CppCalculator}'s.
 */
public interface CppRules {

    /** s. 67(3.1). */
    int earliestAge();

    /** s. 46(3.1); a person's default. */
    int standardAge();

    /**
     * Regulations s. 78.4 increases the pension for at most the 60 months after 65; a later start is the law's too (s.
     * 67(3.1)), with no further increase.
     */
    int latestAge();

    /** s. 65.1(7)(c). */
    int sharingAge();

    /**
     * The first month a post-retirement disability benefit can be payable for (s. 59.2, 70.01(a)): the month after the
     * first month of its first year, a disability in which it's payable for the next month at the earliest.
     */
    YearMonth postRetirementDisabilityBenefitFrom();

    /**
     * The first month a retirement pension can be paid in at {@code age} (s. 67(3.1)(a)): the age is reached at the
     * beginning of the month after the birthday's (s. 2(2)).
     */
    YearMonth firstPaymentAt(LocalDate birthDate, int age);

    /**
     * The earliest year a benefit can first be paid in, or a contributor die in, for the calculator: the CPP as it
     * stood before 1975 isn't modelled. It's the latest year whose Pension Index ratio isn't published
     * (reference/cpp/retirement-pension.json: 1974's needs the Act's s. 43 as it then read, as 1967's and 1968's do),
     * so a benefit first paid earlier would be in pay over a ratio the calculator doesn't have; a death before it is
     * one s. 58(4) reaches (its year's index limited to 1.02).
     */
    Year modelledFrom();

    /**
     * The first month the circumstances of s. 65.1(6) or (7) exist for a contributor whose retirement pension is first
     * paid in {@code firstPayment}, from which an assignment with {@code spouse} can be approved: both retirement
     * pensions payable ((6)(a)), or the contributor's with the spouse a non-contributor who has reached 60 ((7)(b),
     * (c); at the beginning of the month after the birthday's, s. 2(2)).
     */
    YearMonth sharingCircumstancesFrom(YearMonth firstPayment, CppCalculator.AssignmentSpouse spouse);
}
