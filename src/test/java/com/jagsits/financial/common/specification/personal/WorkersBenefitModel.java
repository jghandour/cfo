package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import org.jspecify.annotations.Nullable;

/**
 * The Canada workers benefit (T1 line 45300) from the Income Tax Act, written without the engine: s. 122.7(2)'s A − B
 * and s. 122.7(3)'s C − D, with s. 122.7(1)'s definitions, (1.3)'s secondary earner exemption, (5)'s one claimant of a
 * couple and (12)'s death after June 30.
 *
 * <p>Sources: the Act as stored (src/test/resources/law/ita-2026-11-29.txt), s. 122.7 and s. 117.1(2)(p) to (r);
 * 2026's indexed amounts from CRA's indexation page (src/test/resources/forms/cra-indexation-2026-03.txt), a projected
 * year's by {@link Indexation}. Everyone is resident in Canada all the year, and no one exempt from tax or confined to
 * a prison (s. 122.7(1) "ineligible individual" (a), (c)); full-time students for more than 13 weeks without an
 * eligible dependant are ineligible ((b)).
 *
 * <p>Readings: working income is (a)'s employment income "if this Act were read without reference to section 8",
 * before employment expenses, and (c)'s incomes from the businesses, each one's, a loss not netted; the cases have no
 * scholarships ((b)). Adjusted net income is the
 * income for the year without s. 20(1)(ww)'s deduction (the cases have no s. 56(1)(q.1), 56(6), s. 79 or s. 40(3.21)
 * gain, nor s. 60(y) or (z) deduction). A death before July 1 leaves no return of income the individual files (s.
 * 122.7(12)(d) deems the legal representative's return theirs only after June 30), so no benefit, and the deceased is
 * no one's cohabiting spouse at the end of the year. Where both die, the first after June 30, (12)(c) deems the first
 * the survivor's cohabiting spouse at the end of the year (immediately before the first's death they were), and (12)(a)
 * keeps the survivor, dying after them, resident to it: a couple, as with one death. Of a couple, the one with the
 * greater working income claims the basic amount (the first of two equal): the amount is the same on either return.
 */
public final class WorkersBenefitModel {

    private WorkersBenefitModel() {}

    public static BigDecimal singleMax(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::cwbSingleMax);
    }

    public static BigDecimal familyMax(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::cwbFamilyMax);
    }

    public static BigDecimal singleThreshold(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::cwbSingleThreshold);
    }

    public static BigDecimal familyThreshold(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::cwbFamilyThreshold);
    }

    public static BigDecimal secondaryEarnerExemption(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::cwbSecondaryEarnerExemption);
    }

    public static BigDecimal disabilityMax(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::cwbDisabilityMax);
    }

    public static BigDecimal disabilitySingleThreshold(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::cwbDisabilitySingleThreshold);
    }

    public static BigDecimal disabilityFamilyThreshold(PersonalTaxCase c) {
        return PersonalReferenceData.federalAmount(c, PersonalReferenceData.FederalYear::cwbDisabilityFamilyThreshold);
    }

    /**
     * One person with no spouse: the benefit and supplement on their return. An eligible dependant (s. 122.7(1)) is a
     * child of theirs who at the end of the year resided with them, was under 19 and was not an eligible individual:
     * the case's child lives with the person, and a child under 19 is an eligible individual only as a spouse or a
     * parent, which the case's child is not. A fact of the case, no election. A parent living with their child is an
     * eligible individual at any age ("eligible individual" (c)), whoever's eligible dependant it is: (10) deems that
     * only for (2) and (3).
     */
    public static BigDecimal single(PersonalTaxCase c) {
        if (diesBeforeJuly(c.dateOfDeath())) {
            return BigDecimal.ZERO;
        }
        boolean dependant = hasEligibleDependant(c);
        if (c.fullTimeStudentOver13Weeks() && !dependant) {
            return BigDecimal.ZERO;
        }
        if (cwbAge(c) < PersonalReferenceData.federal(c.year()).cwbEligibleFromAge() && !dependant) {
            return BigDecimal.ZERO;
        }
        BigDecimal working = workingIncome(c);
        BigDecimal adjusted = PersonalTaxModel.incomeWithoutSplitDeduction(c);
        return basic(c, working, adjusted, dependant)
                .add(
                        FederalTaxModel.hasQualifiedDisabilityWithoutBar(c)
                                ? supplement(c, working, adjusted, dependant, false)
                                : BigDecimal.ZERO);
    }

    /**
     * A couple's two returns, the first's then the second's, each as the model reads it ({@code first}, {@code second}:
     * their working and other income, the split moved); {@code death} the day one of them dies, the first where
     * {@code firstDies}; {@code firstChild} and {@code secondChild} whether each has an eligible dependant under 19
     * (and when alone after a pre-July death, living with them).
     */
    public static BigDecimal[] couple(
            PersonalTaxCase first,
            PersonalTaxCase second,
            @Nullable LocalDate death,
            boolean firstDies,
            boolean firstChild,
            boolean secondChild) {
        boolean firstGone = death != null && firstDies && diesBeforeJuly(death);
        boolean secondGone = death != null && !firstDies && diesBeforeJuly(death);
        if (firstGone || secondGone) {
            var alone = firstGone ? second : first;
            boolean aloneChild = firstGone ? secondChild : firstChild;
            // The survivor dying before July 1 too files no return of their own either (s. 122.7(12)(d)). Dying after
            // June 30, they have no eligible spouse: the spouse, dead before July 1, isn't deemed theirs at the end of
            // the year ((12)(c) reaches only a death after June 30), so the survivor is alone.
            BigDecimal benefit = diesBeforeJuly(alone.dateOfDeath()) ? BigDecimal.ZERO : alone(alone, aloneChild);
            return firstGone
                    ? new BigDecimal[] {BigDecimal.ZERO, benefit}
                    : new BigDecimal[] {benefit, BigDecimal.ZERO};
        }
        boolean firstIneligible = first.fullTimeStudentOver13Weeks() && !firstChild;
        boolean secondIneligible = second.fullTimeStudentOver13Weeks() && !secondChild;
        if (firstIneligible && secondIneligible) {
            return new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO};
        }
        if (firstIneligible) {
            return new BigDecimal[] {BigDecimal.ZERO, aloneWithCohabitingSpouse(second, secondChild)};
        }
        if (secondIneligible) {
            return new BigDecimal[] {aloneWithCohabitingSpouse(first, firstChild), BigDecimal.ZERO};
        }
        BigDecimal w1 = workingIncome(first);
        BigDecimal w2 = workingIncome(second);
        BigDecimal a1 = PersonalTaxModel.incomeWithoutSplitDeduction(first);
        BigDecimal a2 = PersonalTaxModel.incomeWithoutSplitDeduction(second);
        // s. 122.7(1.3): the lower working income's adjusted net income less the lesser of it and the exemption.
        BigDecimal exemption = secondaryEarnerExemption(first);
        BigDecimal adjusted = w1.compareTo(w2) < 0
                ? a1.subtract(w1.min(exemption)).max(BigDecimal.ZERO).add(a2)
                : a2.subtract(w2.min(exemption)).max(BigDecimal.ZERO).add(a1);
        BigDecimal basic = basic(first, w1.add(w2), adjusted, true);
        boolean firstClaims = w1.compareTo(w2) >= 0;
        boolean firstQualifies = FederalTaxModel.hasQualifiedDisabilityWithoutBar(first);
        boolean secondQualifies = FederalTaxModel.hasQualifiedDisabilityWithoutBar(second);
        BigDecimal one = (firstClaims ? basic : BigDecimal.ZERO)
                .add(firstQualifies ? supplementInCouple(first, w1, adjusted, secondQualifies) : BigDecimal.ZERO);
        BigDecimal two = (firstClaims ? BigDecimal.ZERO : basic)
                .add(secondQualifies ? supplementInCouple(second, w2, adjusted, firstQualifies) : BigDecimal.ZERO);
        return new BigDecimal[] {one, two};
    }

    /**
     * s. 117(2.1)(b) for someone with no cohabiting spouse at the end of the year: (b)(i)(A), their own advances (RC210
     * boxes 10 and 11) when an eligible individual, else (b)(ii) box 11 alone; nil where they die before July 1, with
     * no return of their own (s. 122.7(12)(d)).
     */
    public static BigDecimal advancedWorkersBenefitLimit(PersonalTaxCase c) {
        if (diesBeforeJuly(c.dateOfDeath())) {
            return BigDecimal.ZERO;
        }
        boolean dependant = hasEligibleDependant(c);
        boolean eligible = !(c.fullTimeStudentOver13Weeks() && !dependant)
                && (cwbAge(c) >= PersonalReferenceData.federal(c.year()).cwbEligibleFromAge() || dependant);
        return eligible ? ownAdvances(c) : c.advancedWorkersBenefitDisabilitySupplement();
    }

    /**
     * s. 117(2.1)(b) for each spouse of a couple, the first's then the second's. Where one died before July 1, the
     * other has no cohabiting spouse at the end of the year ((12)(c) reaches only a death after June 30): their own
     * advances when eligible, else their own box 11; the deceased's nil. Otherwise the eligible basic claimant (the one
     * claiming basic CWB under s. 122.7(5) when both are eligible, or the sole eligible spouse when the other is an
     * ineligible individual) takes (b)(i): their own boxes 10 and 11, (A), and the spouse's box 10, (B); the other (or
     * both when neither is eligible), (b)(ii): their own box 11.
     */
    public static BigDecimal[] advancedWorkersBenefitLimits(
            PersonalTaxCase first,
            PersonalTaxCase second,
            @Nullable LocalDate death,
            boolean firstDies,
            boolean firstChild,
            boolean secondChild) {
        boolean firstGone = death != null && firstDies && diesBeforeJuly(death);
        boolean secondGone = death != null && !firstDies && diesBeforeJuly(death);
        if (firstGone || secondGone) {
            var alone = firstGone ? second : first;
            boolean aloneChild = firstGone ? secondChild : firstChild;
            boolean eligible = !(alone.fullTimeStudentOver13Weeks() && !aloneChild)
                    && (cwbAge(alone)
                                    >= PersonalReferenceData.federal(alone.year())
                                            .cwbEligibleFromAge()
                            || aloneChild);
            BigDecimal survivor = diesBeforeJuly(alone.dateOfDeath())
                    ? BigDecimal.ZERO
                    : eligible ? ownAdvances(alone) : alone.advancedWorkersBenefitDisabilitySupplement();
            return firstGone
                    ? new BigDecimal[] {BigDecimal.ZERO, survivor}
                    : new BigDecimal[] {survivor, BigDecimal.ZERO};
        }
        boolean firstEligible = !(first.fullTimeStudentOver13Weeks() && !firstChild);
        boolean secondEligible = !(second.fullTimeStudentOver13Weeks() && !secondChild);
        if (!firstEligible && !secondEligible) {
            return new BigDecimal[] {
                first.advancedWorkersBenefitDisabilitySupplement(), second.advancedWorkersBenefitDisabilitySupplement()
            };
        }
        boolean firstClaimsBasic;
        if (firstEligible && secondEligible) {
            firstClaimsBasic = workingIncome(first).compareTo(workingIncome(second)) >= 0;
        } else {
            firstClaimsBasic = firstEligible;
        }
        var claimant = firstClaimsBasic ? first : second;
        var other = firstClaimsBasic ? second : first;
        BigDecimal claimantLimit = ownAdvances(claimant).add(other.basicAdvancedWorkersBenefit());
        BigDecimal otherLimit = other.advancedWorkersBenefitDisabilitySupplement();
        return firstClaimsBasic
                ? new BigDecimal[] {claimantLimit, otherLimit}
                : new BigDecimal[] {otherLimit, claimantLimit};
    }

    private static BigDecimal ownAdvances(PersonalTaxCase c) {
        return c.basicAdvancedWorkersBenefit().add(c.advancedWorkersBenefitDisabilitySupplement());
    }

    /** The survivor of a death before July 1, with no eligible spouse: single, or with their child the family's. */
    private static BigDecimal alone(PersonalTaxCase c, boolean child) {
        if ((c.fullTimeStudentOver13Weeks() && !child)
                || (cwbAge(c) < PersonalReferenceData.federal(c.year()).cwbEligibleFromAge() && !child)) {
            return BigDecimal.ZERO;
        }
        return aloneWithCohabitingSpouse(c, child);
    }

    /** s. 122.7(12)(b): on death after June 30, deemed to be the calendar-year-end age if alive. */
    private static int cwbAge(PersonalTaxCase c) {
        return c.dateOfDeath() != null && c.birthDate() != null
                ? c.year() - c.birthDate().getYear()
                : c.age();
    }

    /** An eligible spouse whose cohabiting spouse is an ineligible individual: no eligible spouse, own income only. */
    private static BigDecimal aloneWithCohabitingSpouse(PersonalTaxCase c, boolean child) {
        BigDecimal working = workingIncome(c);
        BigDecimal adjusted = PersonalTaxModel.incomeWithoutSplitDeduction(c);
        return basic(c, working, adjusted, child)
                .add(
                        FederalTaxModel.hasQualifiedDisabilityWithoutBar(c)
                                ? supplement(c, working, adjusted, child, false)
                                : BigDecimal.ZERO);
    }

    private static boolean hasEligibleDependant(PersonalTaxCase c) {
        var me = c.claimantSelf();
        int adultAge = PersonalReferenceData.federal(c.year()).cwbEligibleFromAge();
        return childEligibleForCwb(c.childAge(), c.ownChild(), c.firstChildClaims(), me, adultAge)
                || childEligibleForCwb(c.secondChildAge(), c.secondChildOwn(), c.secondChildClaims(), me, adultAge);
    }

    private static boolean childEligibleForCwb(
            @Nullable Integer age,
            boolean ownChild,
            PersonalTaxCase.@Nullable DependantClaims claims,
            PersonalTaxCase.Claimant me,
            int adultAge) {
        if (age == null || !ownChild || age >= adultAge) {
            return false;
        }
        if (claims == null) {
            return true;
        }
        boolean inClaimants = claims.claimantIds().isEmpty()
                ? me == PersonalTaxCase.Claimant.FIRST
                : claims.claimantIds().contains(me);
        boolean livesWith = claims.eligibleDependantClaimantIds() == null
                || claims.eligibleDependantClaimantIds().contains(me);
        return inClaimants && livesWith;
    }

    /** s. 122.7(2): A − B, nil at least, each Schedule 6 line rounded to the cent half-up before subtracting. */
    private static BigDecimal basic(PersonalTaxCase c, BigDecimal working, BigDecimal adjusted, boolean family) {
        var ref = PersonalReferenceData.federal(c.year());
        // Schedule 6 (forms/t1-schedule-6-2025.txt): lines 20/22 (A) and line 27 (B) are each written to the cent
        // before subtracting at line 28.
        BigDecimal a = PersonalTaxModel.line(working.subtract(ref.cwbWorkingIncomeThreshold())
                .max(BigDecimal.ZERO)
                .multiply(ref.cwbPhaseInRate())
                .min(family ? familyMax(c) : singleMax(c)));
        BigDecimal b = PersonalTaxModel.line(adjusted.subtract(family ? familyThreshold(c) : singleThreshold(c))
                .max(BigDecimal.ZERO)
                .multiply(ref.cwbPhaseOutRate()));
        return a.subtract(b).max(BigDecimal.ZERO);
    }

    private static BigDecimal supplementInCouple(
            PersonalTaxCase c, BigDecimal ownWorking, BigDecimal adjusted, boolean spouseDisabled) {
        return supplement(c, ownWorking, adjusted, true, spouseDisabled);
    }

    /** s. 122.7(3): C on their own working income, less D, each Schedule 6 line rounded to the cent before subtracting. */
    private static BigDecimal supplement(
            PersonalTaxCase c, BigDecimal working, BigDecimal adjusted, boolean family, boolean bothDisabled) {
        var ref = PersonalReferenceData.federal(c.year());
        // Schedule 6 lines 33/34 (C) and line 39 (D) are each written to the cent before subtracting at line 40.
        BigDecimal cAmount = PersonalTaxModel.line(working.subtract(ref.cwbDisabilityWorkingIncomeThreshold())
                .max(BigDecimal.ZERO)
                .multiply(ref.cwbPhaseInRate())
                .min(disabilityMax(c)));
        BigDecimal d = PersonalTaxModel.line(
                adjusted.subtract(family ? disabilityFamilyThreshold(c) : disabilitySingleThreshold(c))
                        .max(BigDecimal.ZERO)
                        .multiply(bothDisabled ? ref.cwbDisabilityBothPhaseOutRate() : ref.cwbPhaseOutRate()));
        return cAmount.subtract(d).max(BigDecimal.ZERO);
    }

    /** s. 122.7(1) "working income": (a) the employment income before s. 8, (c) each business's income. */
    static BigDecimal workingIncome(PersonalTaxCase c) {
        return c.employmentIncome().add(T2125Model.incomes(c));
    }

    static boolean diesBeforeJuly(@Nullable LocalDate death) {
        return death != null && death.getMonth().compareTo(Month.JULY) < 0;
    }
}
