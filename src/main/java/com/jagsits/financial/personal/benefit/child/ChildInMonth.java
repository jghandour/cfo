package com.jagsits.financial.personal.benefit.child;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.Child;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Optional;
import lombok.Builder;

/**
 * ITA s. 122.61(1) E.
 *
 * @param shared the recipient is a shared-custody parent of it at the month's beginning (s. 122.61(1.1)): never of one
 *     who has died, whom no one resides with (s. 122.6 "shared-custody parent" (b))
 */
@Builder(toBuilder = true)
record ChildInMonth(boolean under6, boolean disabilityTaxCredit, boolean shared) {

    /** {@link #inMonth(Child, YearMonth, LocalDate, int, int, int)} from the federal tables. */
    static Optional<ChildInMonth> inMonth(Child child, YearMonth month, CanadaChildBenefitTables federal) {
        return inMonth(
                child,
                month,
                federal.getDeathsDeemedAfter(),
                federal.getYoungChildUnderAge(),
                federal.getEligibleChildUnderAge(),
                federal.getDeemedMonthsAfterDeath());
    }

    /**
     * A qualified dependant at the month's beginning ({@link #isQualifiedDependant}) in the recipient's care, or one
     * deemed so after its death ({@link #isDeemed}); under {@code youngChildUnderAge} if not that age at it, a deemed
     * one at the age it would have had (s. 122.62(11)). The disability tax credit is the taxation year's that includes
     * the month (s. 122.61(1) N (a)); in a deemed month, the year of death's, which s. 122.62(12) carries into the next
     * year for a death from July 1. A death on or before {@code deathsDeemedAfter} deems no month.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.62(11)", name = "Death of child")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.62(12)", name = "Death of child — disability tax credit")
    static Optional<ChildInMonth> inMonth(
            Child child,
            YearMonth month,
            LocalDate deathsDeemedAfter,
            int youngChildUnderAge,
            int eligibleChildUnderAge,
            int deemedMonthsAfterDeath) {
        LocalDate beginning = month.atDay(1);
        LocalDate birthDate = child.getBirthDate();
        Optional<LocalDate> died = child.findDied().filter(day -> day.isBefore(beginning));
        boolean counted = died.isEmpty()
                ? child.isEligibleIn(month) && isQualifiedDependant(birthDate, month, eligibleChildUnderAge)
                : isDeemed(child, month, deathsDeemedAfter, eligibleChildUnderAge, deemedMonthsAfterDeath);
        if (!counted) {
            return Optional.empty();
        }
        return Optional.of(ChildInMonth.builder()
                .under6(birthDate.plusYears(youngChildUnderAge).isAfter(beginning))
                .disabilityTaxCredit(
                        child.hasDisabilityTaxCreditFor(died.map(Year::from).orElse(Year.from(month))))
                .shared(died.isEmpty() && child.isSharedIn(month))
                .build());
    }

    /**
     * The child counted at the month's beginning as {@code request}'s recipient's qualified dependant: one they are the
     * eligible individual of (ITA s. 122.6), none while they aren't resident in Canada ((c)), but a child that died
     * before it for a month before s. 122.62(10)(c) asked the recipient's residence at a deemed month's beginning; one
     * that died while the recipient was a non-resident not theirs immediately before its death ({@link #theirsAtDeath}).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.6 \"eligible individual\"", name = "Eligible individual")
    static Optional<ChildInMonth> forRecipient(
            ChildBenefitRequest request, Child child, YearMonth month, CanadaChildBenefitTables federal) {
        Child theirs = theirsAtDeath(request, child);
        boolean counted = request.isResidentAtTheBeginningOf(month)
                || (month.isBefore(federal.getDeathResidenceTestFrom())
                        && isDeemed(
                                theirs,
                                month,
                                federal.getDeathsDeemedAfter(),
                                federal.getEligibleChildUnderAge(),
                                federal.getDeemedMonthsAfterDeath()));
        return counted ? inMonth(theirs, month, federal) : Optional.empty();
    }

    /**
     * The child, not the recipient's immediately before its death where they were a non-resident on the day (ITA s.
     * 122.62(10)(b)): eligibleImmediatelyBeforeDeath gives (a) and (b) of s. 122.6 "eligible individual", the request's
     * residence on the day of death (c), which a given true doesn't override.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.62(10)", name = "Death of child — eligible individual")
    static Child theirsAtDeath(ChildBenefitRequest request, Child child) {
        return child.findDied()
                .filter(died -> !request.isResidentAt(died))
                .map(_ -> child.withEligibleImmediatelyBeforeDeath(false))
                .orElse(child);
    }

    /**
     * ITA s. 122.62(9) and (10)(a), (b): died in one of {@code deemedMonthsAfterDeath} months before this one, its
     * date of birth not {@code eligibleChildUnderAge} years or more before the month's beginning, and the recipient
     * its eligible individual immediately before the death. (9)(c) is met by any child: under 18 at its death where
     * (b) is. Only a death after {@code deathsDeemedAfter} (the tables': S.C. 2024, c. 17, s. 31(2) for the federal
     * Act, the province's own adoption for its benefit).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.62(9)", name = "Death of child — qualified dependant")
    @Statute(act = Act.INCOME_TAX_ACT, section = "122.62(10)", name = "Death of child — eligible individual")
    static boolean isDeemed(
            Child child,
            YearMonth month,
            LocalDate deathsDeemedAfter,
            int eligibleChildUnderAge,
            int deemedMonthsAfterDeath) {
        return child.findDied()
                .filter(died -> died.isAfter(deathsDeemedAfter))
                .map(YearMonth::from)
                .filter(death -> death.isBefore(month)
                        && !death.isBefore(month.minusMonths(deemedMonthsAfterDeath))
                        && child.getBirthDate().plusYears(eligibleChildUnderAge).isAfter(month.atDay(1))
                        && child.wasEligibleImmediatelyBeforeDeath())
                .isPresent();
    }

    /**
     * ITA s. 122.6 "qualified dependant" (a), at the beginning of the month (s. 122.61(1)): born before it and not
     * {@code eligibleChildUnderAge} at it. An age is reached at the first instant of its birthday (Interpretation Act s.
     * 30), so a birthday on the 1st is reached at the month's beginning. (b) and (c) aren't modelled (taken as met).
     */
    static boolean isQualifiedDependant(LocalDate birthDate, YearMonth month, int eligibleChildUnderAge) {
        LocalDate beginning = month.atDay(1);
        return birthDate.isBefore(beginning)
                && birthDate.plusYears(eligibleChildUnderAge).isAfter(beginning);
    }
}
