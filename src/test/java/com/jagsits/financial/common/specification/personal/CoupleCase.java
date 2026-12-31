package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.Month;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * A married or common-law couple living together all the year, the first splitting {@code splitShare} of their pension
 * to the second, or the second to the first ({@code secondSplits}) (T1032's joint election, s. 60.03(2), at most half), and one
 * supporting the other ({@code firstSupports}, s. 118(1)(a)); the first may care for an infirm parent with
 * {@code parentIncome} (s. 118(1)(d)); and they may have a child under 18 living
 * with them both, and a second beside it, its facts on the first's case; who may claim each is {@code childToFirst} and
 * {@code secondChildToFirst} (the request's {@code claimantIds}: the first alone, the second alone, or, none, either),
 * and what each claims is the dependant's claims the case gives; the second may be infirm, dependent on the first; and one may die in
 * the year ({@code death}, the first or the second), their return then a final return, the survivor married at a
 * time in the year; the survivor may die later in the year too, or the same day ({@code survivorDeath}), their return
 * then a final return as well. The request names the supporter only where {@code supporterGiven}, both where
 * {@code bothSupport} too. Each return's spouse amount claim is its case's {@code claimsSpouseAmount}
 * (s. 118(1)(a) "may be deducted"; both may claim, s. 118(4)(a) limiting an individual to one person, not a couple to
 * one claim). The split is the pensioner's T1032, or, {@code shareOfTheMaximum}, the request's SHARE_OF_THE_MAXIMUM
 * policy naming the pensioner and a share of T1032 line 21's maximum, which fixes the amount ({@link #split}). Every
 * election is the case's: the model chooses none (docs/testing.md, A calculator, complete, (11)).
 */
public record CoupleCase(
        PersonalTaxCase first,
        PersonalTaxCase second,
        BigDecimal splitShare,
        boolean firstSupports,
        @Nullable BigDecimal parentIncome,
        @Nullable Integer childAge,
        boolean childInfirm,
        boolean secondInfirm,
        boolean parentDisabled,
        boolean secondSplits,
        @Nullable LocalDate death,
        boolean firstDies,
        boolean supporterGiven,
        @Nullable BigDecimal secondParentIncome,
        boolean secondParentDisabled,
        @Nullable Boolean childToFirst,
        @Nullable LocalDate survivorDeath,
        @Nullable Boolean secondChildToFirst,
        boolean bothSupport,
        boolean shareOfTheMaximum) {

    /** A couple whose split the pensioner's T1032 gives (not {@code shareOfTheMaximum}). */
    public CoupleCase(
            PersonalTaxCase first,
            PersonalTaxCase second,
            BigDecimal splitShare,
            boolean firstSupports,
            @Nullable BigDecimal parentIncome,
            @Nullable Integer childAge,
            boolean childInfirm,
            boolean secondInfirm,
            boolean parentDisabled,
            boolean secondSplits,
            @Nullable LocalDate death,
            boolean firstDies,
            boolean supporterGiven,
            @Nullable BigDecimal secondParentIncome,
            boolean secondParentDisabled,
            @Nullable Boolean childToFirst,
            @Nullable LocalDate survivorDeath,
            @Nullable Boolean secondChildToFirst,
            boolean bothSupport) {
        this(
                first,
                second,
                splitShare,
                firstSupports,
                parentIncome,
                childAge,
                childInfirm,
                secondInfirm,
                parentDisabled,
                secondSplits,
                death,
                firstDies,
                supporterGiven,
                secondParentIncome,
                secondParentDisabled,
                childToFirst,
                survivorDeath,
                secondChildToFirst,
                bothSupport,
                false);
    }

    /** A couple whose request names one supporter at most, as {@code supporterGiven} has it. */
    public CoupleCase(
            PersonalTaxCase first,
            PersonalTaxCase second,
            BigDecimal splitShare,
            boolean firstSupports,
            @Nullable BigDecimal parentIncome,
            @Nullable Integer childAge,
            boolean childInfirm,
            boolean secondInfirm,
            boolean parentDisabled,
            boolean secondSplits,
            @Nullable LocalDate death,
            boolean firstDies,
            boolean supporterGiven,
            @Nullable BigDecimal secondParentIncome,
            boolean secondParentDisabled,
            @Nullable Boolean childToFirst,
            @Nullable LocalDate survivorDeath) {
        this(
                first,
                second,
                splitShare,
                firstSupports,
                parentIncome,
                childAge,
                childInfirm,
                secondInfirm,
                parentDisabled,
                secondSplits,
                death,
                firstDies,
                supporterGiven,
                secondParentIncome,
                secondParentDisabled,
                childToFirst,
                survivorDeath,
                null,
                false);
    }

    /** A couple whose second child the request names a claimant for ({@code secondChildToFirst}). */
    public CoupleCase(
            PersonalTaxCase first,
            PersonalTaxCase second,
            BigDecimal splitShare,
            boolean firstSupports,
            @Nullable BigDecimal parentIncome,
            @Nullable Integer childAge,
            boolean childInfirm,
            boolean secondInfirm,
            boolean parentDisabled,
            boolean secondSplits,
            @Nullable LocalDate death,
            boolean firstDies,
            boolean supporterGiven,
            @Nullable BigDecimal secondParentIncome,
            boolean secondParentDisabled,
            @Nullable Boolean childToFirst,
            @Nullable LocalDate survivorDeath,
            @Nullable Boolean secondChildToFirst) {
        this(
                first,
                second,
                splitShare,
                firstSupports,
                parentIncome,
                childAge,
                childInfirm,
                secondInfirm,
                parentDisabled,
                secondSplits,
                death,
                firstDies,
                supporterGiven,
                secondParentIncome,
                secondParentDisabled,
                childToFirst,
                survivorDeath,
                secondChildToFirst,
                false);
    }

    private static final Map<CoupleCase, BigDecimal[]> CHILD_CARE = new ConcurrentHashMap<>();

    /**
     * The last couple asked on this thread and its child care deductions: the model asks the same couple again and
     * again, and the map's equality hashes the whole case each time.
     */
    private static final ThreadLocal<@Nullable LastChildCare> LAST_CHILD_CARE = new ThreadLocal<>();

    /** Held for its couple's identity alone, never compared. */
    @lombok.RequiredArgsConstructor
    private static final class LastChildCare {
        final CoupleCase c;
        final BigDecimal[] deductions;
    }

    private static <T> T remembered(Map<CoupleCase, T> worked, CoupleCase c, Function<CoupleCase, T> work) {
        T known = worked.get(c);
        if (known != null) {
            return known;
        }
        // Not computeIfAbsent: the work asks the maps itself.
        T value = work.apply(c);
        if (worked.size() > 10_000) {
            worked.clear();
        }
        worked.put(c, value);
        return value;
    }

    /** A couple with no second death. */
    public CoupleCase(
            PersonalTaxCase first,
            PersonalTaxCase second,
            BigDecimal splitShare,
            boolean firstSupports,
            @Nullable BigDecimal parentIncome,
            @Nullable Integer childAge,
            boolean childInfirm,
            boolean secondInfirm,
            boolean parentDisabled,
            boolean secondSplits,
            @Nullable LocalDate death,
            boolean firstDies,
            boolean supporterGiven,
            @Nullable BigDecimal secondParentIncome,
            boolean secondParentDisabled,
            @Nullable Boolean childToFirst) {
        this(
                first,
                second,
                splitShare,
                firstSupports,
                parentIncome,
                childAge,
                childInfirm,
                secondInfirm,
                parentDisabled,
                secondSplits,
                death,
                firstDies,
                supporterGiven,
                secondParentIncome,
                secondParentDisabled,
                childToFirst,
                null);
    }

    /** One parent is the first: a second only beside them. */
    public CoupleCase {
        if (survivorDeath != null && (death == null || survivorDeath.isBefore(death))) {
            throw new IllegalArgumentException("the survivor's death is on or after the first death");
        }
        if (parentIncome == null && secondParentIncome != null) {
            parentIncome = secondParentIncome;
            parentDisabled = secondParentDisabled;
            secondParentIncome = null;
            secondParentDisabled = false;
        }
    }

    /**
     * s. 63(3) "supporting person": a parent of the child or the spouse, who "resided with the taxpayer at any time
     * during the year and at any time within 60 days after the end of the year". The two live together until a death,
     * after which the one who died resides with no one: each the other's only where neither dies in the year.
     */
    public boolean supportingPersons() {
        return death == null;
    }

    /**
     * Which supporting person has the higher income under s. 63(2) / (2.1): true for first, false for second, null if
     * incomes are equal with no s. 63(2.1) election (so neither may deduct).
     */
    private @Nullable Boolean higherIncomeForChildCare(PersonalTaxCase p1Facts, PersonalTaxCase p2Facts) {
        int order = PersonalTaxModel.incomeWithoutChildCare(p1Facts)
                .compareTo(PersonalTaxModel.incomeWithoutChildCare(p2Facts));
        if (order != 0) {
            return order > 0;
        }
        return first.childCareElectedHigherIncomeFirst() != null
                ? first.childCareElectedHigherIncomeFirst()
                : second.childCareElectedHigherIncomeFirst();
    }

    /**
     * Each spouse's s. 63 child care deduction (first's, then second's). When supporting persons live together at year
     * end, the higher-income (or s. 63(2.1)-elected) spouse may deduct under s. 63(2) up to {@code weeks * periodic}
     * (capped at annual and 2/3 earned income), and the lower deducts the rest under s. 63(1) up to {@code min(2/3
     * earned, annual) - higherDeducted} (s. 63(1)(e)-(f)).
     */
    // ReferenceEquality: the last couple's very object; an equal copy is found in the map instead.
    @SuppressWarnings("ReferenceEquality")
    private BigDecimal[] childCareDeductions() {
        var last = LAST_CHILD_CARE.get();
        if (last != null && last.c == this) {
            return last.deductions;
        }
        var deductions = remembered(CHILD_CARE, this, CoupleCase::workChildCareDeductions);
        LAST_CHILD_CARE.set(new LastChildCare(this, deductions));
        return deductions;
    }

    private BigDecimal[] workChildCareDeductions() {
        PersonalTaxCase p1Facts = pensionerFacts();
        PersonalTaxCase p2Facts = transfereeFacts();
        // A scalar amount is a payment for the household's dependant PersonalTaxCase.childCareTarget names, as the
        // request writes it, eligible or not.
        BigDecimal paid1 = PersonalTaxModel.eligibleChildCarePaid(
                p1Facts.toBuilder().childCareExpenses(first.childCareExpenses()).build());
        BigDecimal paid2 = PersonalTaxModel.eligibleChildCarePaid(p2Facts.toBuilder()
                .childCareExpenses(second.childCareExpenses())
                .build());
        if (!supportingPersons()) {
            BigDecimal annual = PersonalTaxModel.annualChildCareAmount(p1Facts);
            BigDecimal ded1 = PersonalTaxModel.line(paid1.min(
                    PersonalTaxModel.childCareEarnedIncomeLimit(p1Facts).min(annual)));
            BigDecimal ded2 = PersonalTaxModel.line(paid2.min(
                    PersonalTaxModel.childCareEarnedIncomeLimit(p2Facts).min(annual)));
            return new BigDecimal[] {ded1, ded2};
        }
        BigDecimal expenses = paid1.add(paid2);
        if (expenses.signum() == 0) {
            return new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO};
        }
        Boolean higherIsFirst = higherIncomeForChildCare(p1Facts, p2Facts);
        if (higherIsFirst == null) {
            return new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO};
        }
        PersonalTaxCase higherFacts = higherIsFirst ? p1Facts : p2Facts;
        PersonalTaxCase lowerFacts = higherIsFirst ? p2Facts : p1Facts;
        BigDecimal annual = PersonalTaxModel.annualChildCareAmount(higherFacts);
        BigDecimal periodic = PersonalTaxModel.periodicChildCareAmount(higherFacts);
        BigDecimal periodicCap = periodic.multiply(BigDecimal.valueOf(higherFacts.weeksSupportingPersonUnavailable()))
                .min(annual);
        BigDecimal higherDeducted = PersonalTaxModel.line(expenses.min(
                PersonalTaxModel.childCareEarnedIncomeLimit(higherFacts).min(periodicCap)));
        BigDecimal lowerRoom = PersonalTaxModel.childCareEarnedIncomeLimit(lowerFacts)
                .min(annual)
                .subtract(higherDeducted)
                .max(BigDecimal.ZERO);
        BigDecimal lowerDeducted = PersonalTaxModel.line(
                expenses.subtract(higherDeducted).max(BigDecimal.ZERO).min(lowerRoom));
        return higherIsFirst
                ? new BigDecimal[] {higherDeducted, lowerDeducted}
                : new BigDecimal[] {lowerDeducted, higherDeducted};
    }

    /** With no supporting person, each deducts what they paid (s. 63(1)(b)); else s. 63(2) and (1)(e)-(f). */
    private PersonalTaxCase pensioner() {
        BigDecimal[] deductions = childCareDeductions();
        return pensionerFacts().toBuilder()
                .childCareExpenses(first.childCareExpenses())
                .settledChildCareDeduction(deductions[0])
                .spouseChildCarePayments(second.childCarePayments())
                .spouseChildCareExpenses(second.childCareExpenses())
                .spouseChildCareDeduction(deductions[1])
                .build();
    }

    private PersonalTaxCase transferee() {
        BigDecimal[] deductions = childCareDeductions();
        return transfereeFacts().toBuilder()
                .childCareExpenses(second.childCareExpenses())
                .settledChildCareDeduction(deductions[1])
                .spouseChildCarePayments(first.childCarePayments())
                .spouseChildCareExpenses(first.childCareExpenses())
                .spouseChildCareDeduction(deductions[0])
                .build();
    }

    /** The couple with these two people, all else the same. */
    public CoupleCase withPeople(PersonalTaxCase first, PersonalTaxCase second) {
        return new CoupleCase(
                first,
                second,
                splitShare,
                firstSupports,
                parentIncome,
                childAge,
                childInfirm,
                secondInfirm,
                parentDisabled,
                secondSplits,
                death,
                firstDies,
                supporterGiven,
                secondParentIncome,
                secondParentDisabled,
                childToFirst,
                survivorDeath,
                secondChildToFirst,
                bothSupport,
                shareOfTheMaximum);
    }

    /** The couple with the split given as the policy's share of the maximum, or as the pensioner's T1032. */
    public CoupleCase withShareOfTheMaximum(boolean byPolicy) {
        return new CoupleCase(
                first,
                second,
                splitShare,
                firstSupports,
                parentIncome,
                childAge,
                childInfirm,
                secondInfirm,
                parentDisabled,
                secondSplits,
                death,
                firstDies,
                supporterGiven,
                secondParentIncome,
                secondParentDisabled,
                childToFirst,
                survivorDeath,
                secondChildToFirst,
                bothSupport,
                byPolicy);
    }

    /** Whether the first supports the spouse (`supporterGiven` required; unnamed means neither supports). */
    public boolean firstSupportsSpouse() {
        return supporterGiven && (firstSupports || bothSupport);
    }

    /** Whether the second supports the spouse (`supporterGiven` required; unnamed means neither supports). */
    public boolean secondSupportsSpouse() {
        return supporterGiven && (!firstSupports || bothSupport);
    }

    /** Whether the first supports and may claim the spouse amount (explicit support fact; no search on unnamed). */
    public boolean firstClaims() {
        return firstSupportsSpouse();
    }

    /** Whether both support the other (explicit `supporterGiven && bothSupport`). */
    public boolean bothSupports() {
        return supporterGiven && bothSupport;
    }

    /**
     * The spouse amount claims refused (`people[<i>].claimsSpouseAmount`, `claimsProvincialSpouseAmount`): any claim
     * given as true when the request does not name that spouse as supporting (s. 118(1)(a) "supports", TA 2007 s.
     * 9(3)).
     */
    public List<String> spouseAmountRefusals() {
        var refused = new java.util.ArrayList<String>();
        if (!firstSupportsSpouse() && Boolean.TRUE.equals(first.claimsSpouseAmount())) {
            refused.add("people[0]." + PersonalTaxModel.SPOUSE_AMOUNT_CLAIM);
        }
        if (!secondSupportsSpouse() && Boolean.TRUE.equals(second.claimsSpouseAmount())) {
            refused.add("people[1]." + PersonalTaxModel.SPOUSE_AMOUNT_CLAIM);
        }
        if (!firstSupportsSpouse() && Boolean.TRUE.equals(first.claimsProvincialSpouseAmount())) {
            refused.add("people[0]." + PersonalTaxModel.PROVINCIAL_SPOUSE_AMOUNT_CLAIM);
        }
        if (!secondSupportsSpouse() && Boolean.TRUE.equals(second.claimsProvincialSpouseAmount())) {
            refused.add("people[1]." + PersonalTaxModel.PROVINCIAL_SPOUSE_AMOUNT_CLAIM);
        }
        return refused;
    }

    /**
     * The Canada workers benefit on each return, the first's then the second's (WorkersBenefitModel.couple), on each
     * one's income with their s. 20(12) deduction: s. 122.7(1)'s adjusted net income sets aside only s. 20(1)(ww),
     * 60(y) and (z) of the deductions.
     */
    public BigDecimal[] workersBenefits() {
        return WorkersBenefitModel.couple(
                pensioner(),
                transferee(),
                death,
                firstDies,
                hasEligibleDependantForCwb(true),
                hasEligibleDependantForCwb(false));
    }

    /** Each spouse's s. 117(2.1)(b) advances, the first's then the second's (WorkersBenefitModel's). */
    public BigDecimal[] advancedWorkersBenefitLimits() {
        return WorkersBenefitModel.advancedWorkersBenefitLimits(
                pensioner(),
                transferee(),
                death,
                firstDies,
                hasEligibleDependantForCwb(true),
                hasEligibleDependantForCwb(false));
    }

    private boolean hasEligibleDependantForCwb(boolean firstSpouse) {
        boolean spouses = death == null || !WorkersBenefitModel.diesBeforeJuly(death);
        var me = firstSpouse ? PersonalTaxCase.Claimant.FIRST : PersonalTaxCase.Claimant.SECOND;
        return childEligibleForCwb(childAge, first.ownChild(), childToFirst, first.firstChildClaims(), me, spouses)
                || childEligibleForCwb(
                        first.secondChildAge(),
                        first.secondChildOwn(),
                        secondChildToFirst,
                        first.secondChildClaims(),
                        me,
                        spouses);
    }

    private static boolean childEligibleForCwb(
            @Nullable Integer age,
            boolean ownChild,
            @Nullable Boolean toFirst,
            PersonalTaxCase.@Nullable DependantClaims claims,
            PersonalTaxCase.Claimant me,
            boolean spouses) {
        if (age == null || !ownChild || age >= 19) {
            return false;
        }
        boolean defaultClaimant = toFirst == null || (me == PersonalTaxCase.Claimant.FIRST ? toFirst : !toFirst);
        if (claims == null) {
            return defaultClaimant;
        }
        boolean inClaimants = claims.claimantIds().isEmpty()
                ? defaultClaimant
                : claims.claimantIds().contains(me);
        boolean livesWith = spouses
                || claims.eligibleDependantClaimantIds() == null
                || claims.eligibleDependantClaimantIds().contains(me);
        return inClaimants && livesWith;
    }

    /**
     * s. 60.03(2): the split amount, the share of the pensioner's eligible pension income; {@code shareOfTheMaximum},
     * the request's policy (SHARE_OF_THE_MAXIMUM) fixing it as {@code splitShare / 50%} of T1032 line 21's maximum
     * (s. 60.03(1) "split-pension amount": half the eligible pension income, times the months married over the
     * year's), to the cent half up: that product's rounding is the policy's, the law naming none (a convention).
     */
    public BigDecimal split() {
        PersonalTaxCase p = secondSplits ? second : first;
        BigDecimal[] ratio = splitMonthsRatio();
        BigDecimal eligible = PersonalTaxModel.eligiblePensionIncome(p);
        if (shareOfTheMaximum) {
            return PersonalTaxModel.line(maximumSplit().multiply(policyShare()));
        }
        return PersonalTaxModel.line(
                eligible.multiply(splitShare).multiply(ratio[0]).divide(ratio[1], MathContext.DECIMAL128));
    }

    /** The policy's share of the maximum: {@code splitShare} of the eligible pension income over the maximum's half. */
    public BigDecimal policyShare() {
        return splitShare.multiply(BigDecimal.TWO);
    }

    /** T1032 line 21, s. 60.03(1) "split-pension amount": half the eligible pension income, prorated by the months. */
    private BigDecimal maximumSplit() {
        PersonalTaxCase p = secondSplits ? second : first;
        BigDecimal[] ratio = splitMonthsRatio();
        return PersonalTaxModel.line(PersonalTaxModel.eligiblePensionIncome(p)
                .multiply(new BigDecimal("0.5"))
                .multiply(ratio[0])
                .divide(ratio[1], MathContext.DECIMAL128));
    }

    /** {@code [B, C]} in s. 60.03(1) "split-pension amount": months married in pensioner's year over year months. */
    private BigDecimal[] splitMonthsRatio() {
        PersonalTaxCase p = secondSplits ? second : first;
        if (death == null) {
            return new BigDecimal[] {BigDecimal.valueOf(p.effectiveMonthsMarried()), new BigDecimal("12")};
        }
        LocalDate pDeath = dayOfDeath(!secondSplits);
        LocalDate tDeath = dayOfDeath(secondSplits);
        int pEnd = pDeath != null ? pDeath.getMonthValue() : 12;
        int tEnd = tDeath != null ? tDeath.getMonthValue() : 12;
        int end = Math.min(pEnd, tEnd);
        int married;
        LocalDate union = effectiveUnionDate();
        if (union != null && union.getYear() == p.year()) {
            married = Math.max(0, end - union.getMonthValue() + 1);
        } else if (p.monthsMarried() < 12) {
            married = Math.min(p.monthsMarried(), end);
        } else {
            married = end;
        }
        return new BigDecimal[] {BigDecimal.valueOf(married), BigDecimal.valueOf(pEnd)};
    }

    /**
     * Form T1032 Note 1 (s. 60.03(2)(b)): for a transferee under 65 where a pensioner 65+ receives RRIF payments (which
     * do not qualify as s. 118(7)(b) qualified pension income), how much of {@code split} does not qualify on line 33.
     */
    private BigDecimal splitNonEligiblePension(BigDecimal split) {
        PersonalTaxCase p = secondSplits ? second : first;
        PersonalTaxCase t = secondSplits ? first : second;
        if (t.age() >= 65
                || p.age() < 65
                || p.rrifPayments().signum() == 0
                || PersonalTaxModel.qualifiedPensionIncome(t).compareTo(new BigDecimal("2000")) >= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal qualified = PersonalTaxModel.qualifiedPensionIncome(p);
        if (qualified.compareTo(new BigDecimal("4000")) >= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal[] ratio = splitMonthsRatio();
        BigDecimal cap = PersonalTaxModel.line(
                qualified.multiply(new BigDecimal("0.5")).multiply(ratio[0]).divide(ratio[1], MathContext.DECIMAL128));
        return split.subtract(split.min(cap)).max(BigDecimal.ZERO);
    }

    /** The first's day of death ({@code first}) or the second's: the first death's or the survivor's, or none. */
    private @Nullable LocalDate dayOfDeath(boolean first) {
        if (death == null) {
            return null;
        }
        return first == firstDies ? death : survivorDeath;
    }

    private static boolean lastDay(@Nullable LocalDate day) {
        return day != null && day.getMonth() == Month.DECEMBER && day.getDayOfMonth() == 31;
    }

    /**
     * Whether the survivor was a widow or widower for part of their year: s. 118(1)(b) and (b.1)(ii) and s. 118(4)(a)'s
     * choice reach them only once they're no longer married; dying the same day, they never were.
     */
    private boolean survivorWidowed() {
        return death != null && (survivorDeath == null || survivorDeath.isAfter(death));
    }

    /** The facts the request gives of each: their own, with the day of death where they die. */
    public PersonalTaxCase firstReturnFacts() {
        return first.toBuilder().dateOfDeath(dayOfDeath(true)).build();
    }

    public PersonalTaxCase secondReturnFacts() {
        return second.toBuilder().dateOfDeath(dayOfDeath(false)).build();
    }

    /**
     * The first's ({@code first}) or the second's own facts with the year's deaths as their return is filed: a final
     * return, its day, and the spouse's death before it, the same day or none by December 31.
     */
    private PersonalTaxCase.PersonalTaxCaseBuilder asFiled(boolean first) {
        LocalDate own = dayOfDeath(first);
        return (first ? this.first : second)
                .toBuilder()
                        .finalReturn(own != null)
                        .spouseDiedEarlier(first != firstDies && own != null && survivorWidowed())
                        .spouseDiedSameDay(survivorDeath != null && !survivorWidowed())
                        .noSpouseAtYearEnd(death != null)
                        .deathOnLastDay(lastDay(death))
                        .dateOfDeath(own);
    }

    /** The effective union date of the couple (shared if given on either spouse). */
    private @Nullable LocalDate effectiveUnionDate() {
        return first.unionDate() != null ? first.unionDate() : second.unionDate();
    }

    /** Whether the couple entered marriage or common-law partnership in the year after January 1. */
    private boolean joined() {
        LocalDate union = effectiveUnionDate();
        return union != null && union.isAfter(LocalDate.of(first.year(), 1, 1));
    }

    /**
     * Each return as the model reads it: the split moved, and each one's spouse the other's net income and unused
     * amounts.
     */
    public PersonalTaxCase firstReturn() {
        return firstFiled().toBuilder()
                .settledWorkersBenefitAddBack(workersBenefitAddBacks()[0])
                .build();
    }

    public PersonalTaxCase secondReturn() {
        return secondFiled().toBuilder()
                .settledWorkersBenefitAddBack(workersBenefitAddBacks()[1])
                .build();
    }

    /**
     * s. 120.4(3)'s B on each return, the first's then the second's: the lesser of s. 117(2.1)(a)'s benefit and (b)'s
     * advances, the couple's.
     */
    private BigDecimal[] workersBenefitAddBacks() {
        BigDecimal[] benefits = workersBenefits();
        BigDecimal[] limits = advancedWorkersBenefitLimits();
        return new BigDecimal[] {
            PersonalTaxModel.line(benefits[0]).min(limits[0]),
            PersonalTaxModel.line(benefits[1]).min(limits[1])
        };
    }

    private PersonalTaxCase firstFiled() {
        if (unionYear()) {
            return unionReturns()[0];
        }
        PersonalTaxCase rawFirst = pensioner();
        if (secondSurvives()) {
            // The survivor's return with its spouse facts, beside which the deceased's reads what the survivor
            // transfers.
            var effSecond = secondWith(transferee(), rawFirst);
            return withSeparateGiftPoolForOther(firstWith(rawFirst, effSecond), true, effSecond);
        }
        var rawSecond = transferee();
        return withSeparateGiftPoolForOther(firstWith(rawFirst, rawSecond), true, rawSecond);
    }

    private PersonalTaxCase secondFiled() {
        if (unionYear()) {
            return unionReturns()[1];
        }
        PersonalTaxCase rawSecond = transferee();
        if (firstSurvives()) {
            var effFirst = firstReturn();
            return withSeparateGiftPoolForOther(secondWith(rawSecond, effFirst), false, effFirst);
        }
        var rawFirst = pensioner();
        var year = secondWith(rawSecond, rawFirst);
        var effFirst =
                needsSeparateGiftPool(rawFirst, true) ? withSeparateGiftPoolForOther(rawFirst, true, year) : rawFirst;
        return withSeparateGiftPoolForOther(year, false, effFirst);
    }

    /** Whether the first survives a death in the year with a dependant, the second's return read beside theirs. */
    private boolean firstSurvives() {
        return survivorWidowed() && !firstDies && (childAge != null || parentIncome != null);
    }

    private boolean secondSurvives() {
        return survivorWidowed() && firstDies && (childAge != null || first.secondChildAge() != null);
    }

    /** A union in the year after January 1, neither dying: each return read beside the other with its spouse facts. */
    private boolean unionYear() {
        return death == null && joined();
    }

    /**
     * In a union year ({@code unionDate} after January 1), both spouses were unmarried before the union and maintained
     * separate domestic establishments, so both may claim s. 118(1)(b) for different dependants (s. 118(4)(b) still
     * prevents two claims for the same dependant): each return with the other's spouse facts, as each claims.
     */
    private PersonalTaxCase[] unionReturns() {
        PersonalTaxCase p1 = pensioner();
        PersonalTaxCase p2 = transferee();
        PersonalTaxCase base1 =
                withSpouseFacts(p1, p2, firstSupportsSpouse(), first.claimsSpouseAmount(), secondInfirm);
        PersonalTaxCase base2 = withSpouseFacts(p2, p1, secondSupportsSpouse(), second.claimsSpouseAmount(), false);
        PersonalTaxCase r1 = withSeparateGiftPoolForOther(firstWith(base1, base2), true, secondWith(base2, base1));
        PersonalTaxCase r2 = withSeparateGiftPoolForOther(secondWith(base2, base1), false, r1);
        return new PersonalTaxCase[] {r1, r2};
    }

    private PersonalTaxCase withSpouseFacts(
            PersonalTaxCase person,
            PersonalTaxCase spouse,
            boolean supports,
            @Nullable Boolean claim,
            boolean spouseInfirm) {
        return person.toBuilder()
                .spouseInfirm(spouseInfirm)
                .supportsSpouse(supports)
                .claimsSpouseAmount(claim)
                .spouseNetIncome(PersonalTaxModel.netIncome(spouse))
                .spouseCareAdjustedIncome(supportingPersons() ? PersonalTaxModel.careAdjustedIncome(spouse) : null)
                .spouseSplitIncome(PersonalTaxModel.incomeWithoutSplitDeduction(spouse)
                        .subtract(PersonalTaxModel.netIncome(spouse)))
                .build();
    }

    private PersonalTaxCase firstWith(PersonalTaxCase firstOption, PersonalTaxCase secondOption) {
        boolean firstSupports = firstSupportsSpouse();
        boolean secondSupports = secondSupportsSpouse();
        @Nullable Boolean secondSpouseClaim = secondOption.claimsSpouseAmount();
        int extraAdults = death == null || lastDay(death)
                ? extraAdultDependantCredits(
                        withSpouseFacts(secondOption, firstOption, secondSupports, secondSpouseClaim, false),
                        withSpouseFacts(
                                firstOption,
                                secondOption,
                                firstSupports,
                                firstOption.claimsSpouseAmount(),
                                secondInfirm))
                : 0;
        return withSpouse(
                        true,
                        firstOption,
                        secondOption,
                        firstSupports,
                        secondSupports,
                        secondSpouseClaim,
                        secondInfirm,
                        false,
                        supportingPersons())
                .toBuilder()
                .householdAdultDependants(extraAdults)
                .build();
    }

    private PersonalTaxCase secondWith(PersonalTaxCase secondOption, PersonalTaxCase firstOption) {
        // s. 20(7)(a): the cohabiting spouse resided with on December 31, so none in a year one of them dies before it
        // (a death that day leaves them together on it: docs/model/personal-tax.md, Readings, s. 20(2)).
        boolean secondSupports = secondSupportsSpouse();
        boolean firstSupports = firstSupportsSpouse();
        @Nullable Boolean firstSpouseClaim = firstOption.claimsSpouseAmount();
        PersonalTaxCase firstWithSpouse =
                withSpouseFacts(firstOption, secondOption, firstSupports, firstSpouseClaim, secondInfirm);
        int extraAdults = 0;
        if (death == null || lastDay(death)) {
            extraAdults = extraAdultDependantCredits(
                    firstWithSpouse,
                    withSpouseFacts(
                            secondOption, firstOption, secondSupports, secondOption.claimsSpouseAmount(), false));
        }
        return withSpouse(
                        false,
                        secondOption,
                        firstOption,
                        secondSupports,
                        firstSupports,
                        firstSpouseClaim,
                        false,
                        secondInfirm,
                        supportingPersons())
                .toBuilder()
                .householdAdultDependants(extraAdults)
                .build();
    }

    /** Adult dependants (max 1 per adult) credited to {@code other} not already counted on {@code own}. */
    private static int extraAdultDependantCredits(PersonalTaxCase other, PersonalTaxCase own) {
        int extra = 0;
        if (OntarioTaxModel.hasAdultDependantCredit(other, other, PersonalTaxCase.ChildTarget.FIRST_ADULT)
                && !OntarioTaxModel.hasAdultDependantCredit(own, own, PersonalTaxCase.ChildTarget.FIRST_ADULT)) {
            extra++;
        }
        if (OntarioTaxModel.hasAdultDependantCredit(
                        PersonalTaxModel.secondDependant(other), other, PersonalTaxCase.ChildTarget.SECOND_ADULT)
                && !OntarioTaxModel.hasAdultDependantCredit(
                        PersonalTaxModel.secondDependant(own), own, PersonalTaxCase.ChildTarget.SECOND_ADULT)) {
            extra++;
        }
        return extra;
    }

    /**
     * A child's claims as the case gives them, with who may claim the child ({@code childToFirst}, {@code
     * secondChildToFirst}) as their {@code claimantIds} where the claims name none: the request's one fact.
     */
    private PersonalTaxCase.@Nullable DependantClaims effectiveChildClaims(boolean firstChild) {
        var claims = firstChild
                ? (first.firstChildClaims() != null ? first.firstChildClaims() : second.firstChildClaims())
                : (first.secondChildClaims() != null ? first.secondChildClaims() : second.secondChildClaims());
        Boolean toFirst = firstChild ? childToFirst : secondChildToFirst;
        if (claims == null || toFirst == null || !claims.claimantIds().isEmpty()) {
            return claims;
        }
        return claims.toBuilder()
                .claimantIds(List.of(toFirst ? PersonalTaxCase.Claimant.FIRST : PersonalTaxCase.Claimant.SECOND))
                .build();
    }

    private PersonalTaxCase.@Nullable DependantClaims effectiveAdultClaims(boolean firstAdult) {
        if (firstAdult) {
            return first.firstAdultClaims() != null ? first.firstAdultClaims() : second.firstAdultClaims();
        }
        return first.secondAdultClaims() != null ? first.secondAdultClaims() : second.secondAdultClaims();
    }

    private boolean hasExplicitAdultClaims() {
        return first.firstAdultClaims() != null
                || second.firstAdultClaims() != null
                || first.secondAdultClaims() != null
                || second.secondAdultClaims() != null;
    }

    private List<PersonalTaxCase.MedicalExpense> effectiveChildMedical(boolean firstChild) {
        return firstChild
                ? concat(first.firstChildMedicalExpenses(), second.firstChildMedicalExpenses())
                : concat(first.secondChildMedicalExpenses(), second.secondChildMedicalExpenses());
    }

    private List<PersonalTaxCase.MedicalExpense> effectiveAdultMedical(boolean firstAdult) {
        return firstAdult
                ? concat(first.firstAdultMedicalExpenses(), second.firstAdultMedicalExpenses())
                : concat(first.secondAdultMedicalExpenses(), second.secondAdultMedicalExpenses());
    }

    private static <T> List<T> concat(List<T> a, List<T> b) {
        if (a.isEmpty()) {
            return b;
        }
        if (b.isEmpty()) {
            return a;
        }
        var all = new java.util.ArrayList<T>(a.size() + b.size());
        all.addAll(a);
        all.addAll(b);
        return List.copyOf(all);
    }

    private static boolean hasAdultTarget(List<PersonalTaxCase.ChildCarePayment> payments) {
        for (var p : payments) {
            if (p.target() == PersonalTaxCase.ChildTarget.FIRST_ADULT
                    || p.target() == PersonalTaxCase.ChildTarget.SECOND_ADULT) {
                return true;
            }
        }
        return false;
    }

    private PersonalTaxCase pensionerFacts() {
        BigDecimal splitAmount = split();
        BigDecimal nonEligible = splitNonEligiblePension(splitAmount);
        LocalDate union = effectiveUnionDate();
        return elected(first, true).toBuilder()
                .taxpayer(PersonalTaxCase.Claimant.FIRST)
                .childCareExpenses(BigDecimal.ZERO)
                .spouseDisabled(second.disability())
                .spouseFinalReturn(dayOfDeath(false) != null)
                .spouseMedicalExpenses(second.ownMedicalExpenses())
                .spouseChildCarePayments(second.childCarePayments())
                .finalReturn(dayOfDeath(true) != null)
                .spouseDiedEarlier(!firstDies && dayOfDeath(true) != null && survivorWidowed())
                .spouseDiedSameDay(survivorDeath != null && !survivorWidowed())
                .noSpouseAtYearEnd(death != null)
                .deathOnLastDay(lastDay(death))
                .dateOfDeath(dayOfDeath(true))
                .unionDate(union)
                .splitPensionDeducted(secondSplits ? BigDecimal.ZERO : splitAmount)
                .splitPensionReceived(secondSplits ? splitAmount : BigDecimal.ZERO)
                .splitNonEligiblePensionReceived(secondSplits ? nonEligible : BigDecimal.ZERO)
                .adultDependantIncome(parentIncome)
                .adultDependantDisabled(parentDisabled)
                .secondAdultDependantIncome(secondParentIncome)
                .secondAdultDependantDisabled(secondParentDisabled)
                .childAge(childAge)
                .childInfirm(childInfirm)
                .firstChildClaims(effectiveChildClaims(true))
                .secondChildClaims(effectiveChildClaims(false))
                .firstAdultClaims(effectiveAdultClaims(true))
                .secondAdultClaims(effectiveAdultClaims(false))
                .firstChildMedicalExpenses(effectiveChildMedical(true))
                .secondChildMedicalExpenses(effectiveChildMedical(false))
                .firstAdultMedicalExpenses(effectiveAdultMedical(true))
                .secondAdultMedicalExpenses(effectiveAdultMedical(false))
                .build();
    }

    private PersonalTaxCase transfereeFacts() {
        BigDecimal splitAmount = split();
        BigDecimal nonEligible = splitNonEligiblePension(splitAmount);
        LocalDate union = effectiveUnionDate();
        var builder = elected(second, false).toBuilder()
                .taxpayer(PersonalTaxCase.Claimant.SECOND)
                .childCareExpenses(BigDecimal.ZERO)
                .spouseDisabled(first.disability())
                .spouseFinalReturn(dayOfDeath(true) != null)
                .spouseMedicalExpenses(first.ownMedicalExpenses())
                .spouseChildCarePayments(first.childCarePayments())
                .finalReturn(dayOfDeath(false) != null)
                .spouseDiedEarlier(firstDies && dayOfDeath(false) != null && survivorWidowed())
                .spouseDiedSameDay(survivorDeath != null && !survivorWidowed())
                .noSpouseAtYearEnd(death != null)
                .deathOnLastDay(lastDay(death))
                .dateOfDeath(dayOfDeath(false))
                .unionDate(union)
                .splitPensionReceived(secondSplits ? BigDecimal.ZERO : splitAmount)
                .splitNonEligiblePensionReceived(secondSplits ? BigDecimal.ZERO : nonEligible)
                .splitPensionDeducted(secondSplits ? splitAmount : BigDecimal.ZERO)
                .childAge(childAge)
                .childNetIncome(first.childNetIncome())
                .childInfirm(childInfirm)
                .childDisabled(first.childDisabled())
                .childRelationship(first.childRelationship())
                .secondChildAge(first.secondChildAge())
                .secondChildNetIncome(first.secondChildNetIncome())
                .secondChildInfirm(first.secondChildInfirm())
                .secondChildDisabled(first.secondChildDisabled())
                .secondChildRelationship(first.secondChildRelationship())
                .firstChildClaims(effectiveChildClaims(true))
                .secondChildClaims(effectiveChildClaims(false))
                .firstChildMedicalExpenses(effectiveChildMedical(true))
                .secondChildMedicalExpenses(effectiveChildMedical(false));
        boolean needsAdultContext = hasExplicitAdultClaims()
                || !effectiveAdultMedical(true).isEmpty()
                || !effectiveAdultMedical(false).isEmpty()
                || hasAdultTarget(first.childCarePayments())
                || hasAdultTarget(second.childCarePayments());
        if (needsAdultContext) {
            builder.adultDependantIncome(parentIncome)
                    .adultDependantDisabled(parentDisabled)
                    .adultDependantAgeAtYearEnd(first.adultDependantAgeAtYearEnd())
                    .adultDependantRelationship(first.adultDependantRelationship())
                    .adultDependantInfirm(first.adultDependantInfirm())
                    .secondAdultDependantIncome(secondParentIncome)
                    .secondAdultDependantDisabled(secondParentDisabled)
                    .secondAdultDependantAgeAtYearEnd(first.secondAdultDependantAgeAtYearEnd())
                    .secondAdultDependantRelationship(first.secondAdultDependantRelationship())
                    .secondAdultDependantInfirm(first.secondAdultDependantInfirm())
                    .firstAdultMedicalExpenses(effectiveAdultMedical(true))
                    .secondAdultMedicalExpenses(effectiveAdultMedical(false));
            builder.firstAdultClaims(effectiveAdultClaims(true))
                    .secondAdultClaims(effectiveAdultClaims(false))
                    .adultCaregiverElsewhere(first.adultCaregiverElsewhere())
                    .ontarioAdultCaregiverElsewhere(first.ontarioAdultCaregiverElsewhere())
                    .adultDisabilityElsewhere(first.adultDisabilityElsewhere())
                    .ontarioAdultDisabilityElsewhere(first.ontarioAdultDisabilityElsewhere());
        }
        return builder.build();
    }

    /**
     * The person's year with their s. 70(2) election as the case gives it: the salary owed at death on the final
     * return, or on the separate return.
     */
    private PersonalTaxCase elected(PersonalTaxCase person, boolean isFirst) {
        if (person.employmentOwedAtDeath().signum() == 0) {
            return person;
        }
        Boolean elects = person.electsRightsOrThings();
        if (elects == null) {
            throw PersonalTaxModel.open("people[" + (isFirst ? 0 : 1) + "].rightsOrThingsReturn.elected");
        }
        return elects ? person : PersonalTaxModel.onFinalReturn(person);
    }

    /**
     * The person's return with what the spouse's gives it: their net income and their unused amounts, and their
     * adjusted income for the CARE credit where they are the person's supporting person (Taxation Act, 2007 s.
     * 103.0.2(1), ITA s. 63(3)).
     */
    private PersonalTaxCase withSpouse(
            boolean personIsFirst,
            PersonalTaxCase person,
            PersonalTaxCase spouse,
            boolean supports,
            boolean spouseSupports,
            @Nullable Boolean spouseClaim,
            boolean spouseInfirm,
            boolean personInfirm,
            boolean supportingPerson) {
        // s. 118.8 and s. 9(17) read the spouse's final return: with rights or things on a separate return (s. 70(2)),
        // without them and with the s. 118.3 amounts it deducts, s. 118.93 holding them to what that return leaves. The
        // least of them it claims is on that return as filed: with what the person gives it, their unused amounts (s.
        // 118.8, s. 9(17)) and the spouse amount for them (s. 118(1)(a)), as the spouse's own return has them.
        PersonalTaxCase personWithFacts = person.toBuilder()
                .spouseInfirm(spouseInfirm)
                .supportsSpouse(supports)
                .spouseNetIncome(PersonalTaxModel.netIncome(spouse))
                .spouseCareAdjustedIncome(supportingPerson ? PersonalTaxModel.careAdjustedIncome(spouse) : null)
                // What s. 20(1)(ww) takes off the spouse's income for the year (s. 118(4)(a.2), s. 122.6).
                .spouseSplitIncome(PersonalTaxModel.incomeWithoutSplitDeduction(spouse)
                        .subtract(PersonalTaxModel.netIncome(spouse)))
                .build();
        PersonalTaxCase spouseWithFacts = spouse.toBuilder()
                .spouseInfirm(personInfirm)
                .supportsSpouse(spouseSupports)
                .claimsSpouseAmount(spouseClaim)
                .spouseNetIncome(PersonalTaxModel.netIncome(person))
                .spouseCareAdjustedIncome(supportingPerson ? PersonalTaxModel.careAdjustedIncome(person) : null)
                .spouseSplitIncome(PersonalTaxModel.incomeWithoutSplitDeduction(person)
                        .subtract(PersonalTaxModel.netIncome(person)))
                .build();
        PersonalTaxCase.@Nullable ChildTarget personBTarget = claimedBChildTarget(personWithFacts);
        PersonalTaxCase.@Nullable ChildTarget spouseInitialBTarget = claimedBChildTarget(spouseWithFacts);
        PersonalTaxCase spousePrepared = spouseWithFacts.toBuilder()
                .spouseClaimedChildAsEligibleDependant(personBTarget == PersonalTaxCase.ChildTarget.FIRST_CHILD)
                .spouseClaimedSecondChildAsEligibleDependant(personBTarget == PersonalTaxCase.ChildTarget.SECOND_CHILD)
                .spouseMayClaimChildAsEligibleDependant(
                        spouseEntitledUnderB(spouseWithFacts, personWithFacts, personWithFacts.childAge(), true))
                .spouseMayClaimSecondChildAsEligibleDependant(
                        spouseEntitledUnderB(spouseWithFacts, personWithFacts, personWithFacts.secondChildAge(), false))
                .spouseMayClaimFirstAdultAsEligibleDependant(
                        spouseEntitledUnderBForAdult(spouseWithFacts, personWithFacts, true))
                .spouseMayClaimSecondAdultAsEligibleDependant(
                        spouseEntitledUnderBForAdult(spouseWithFacts, personWithFacts, false))
                .build();
        PersonalTaxCase personForSpouseTransfer = personWithFacts.toBuilder()
                .spouseClaimedChildAsEligibleDependant(spouseInitialBTarget == PersonalTaxCase.ChildTarget.FIRST_CHILD)
                .spouseClaimedSecondChildAsEligibleDependant(
                        spouseInitialBTarget == PersonalTaxCase.ChildTarget.SECOND_CHILD)
                .build();
        boolean spouseSeparate = Boolean.TRUE.equals(spousePrepared.electsRightsOrThings())
                && spousePrepared.employmentOwedAtDeath().signum() != 0;
        // The spouse's final return as it is filed: its lines left out filled (the request's convention) on the gifts
        // the person's claim leaves it, as its own return is worked (firstFiled, secondFiled).
        PersonalTaxCase finalReturn = spouseSeparate
                ? RightsOrThingsModel.finalReturn(withSeparateGiftPoolForOther(
                        spousePrepared.toBuilder()
                                .transferFromSpouse(FederalTaxModel.unusedAmounts(personForSpouseTransfer))
                                .ontarioTransferFromSpouse(OntarioTaxModel.unusedAmounts(personForSpouseTransfer))
                                .build(),
                        !personIsFirst,
                        person))
                : spousePrepared;
        PersonalTaxCase.@Nullable ChildTarget spouseFinalBTarget = spouseInitialBTarget;
        if (spouseFinalBTarget == null && spouseSeparate) {
            var rotTarget = RightsOrThingsModel.claimedEligibleDependantTarget(spousePrepared);
            if (rotTarget == PersonalTaxCase.ChildTarget.FIRST_CHILD
                    || rotTarget == PersonalTaxCase.ChildTarget.SECOND_CHILD) {
                spouseFinalBTarget = rotTarget;
            }
        }
        return personWithFacts.toBuilder()
                .spouseClaimedChildAsEligibleDependant(spouseFinalBTarget == PersonalTaxCase.ChildTarget.FIRST_CHILD)
                .spouseClaimedSecondChildAsEligibleDependant(
                        spouseFinalBTarget == PersonalTaxCase.ChildTarget.SECOND_CHILD)
                .transferFromSpouse(FederalTaxModel.unusedAmounts(finalReturn))
                .ontarioTransferFromSpouse(OntarioTaxModel.unusedAmounts(finalReturn))
                .spouseDisabilityTransferred(OntarioTaxModel.transfersDisability(finalReturn))
                // s. 118(4)(c): a survivor or newly joined spouse entitled to (b) for the dependant bars (d) for them,
                // unless s. 118(4)(a) ended entitlement to (b) because the spouse claimed (b) for a different
                // dependant.
                .spouseMayClaimChildAsEligibleDependant(
                        spouseEntitledUnderB(personWithFacts, spouseWithFacts, spouseWithFacts.childAge(), true))
                .spouseMayClaimSecondChildAsEligibleDependant(
                        spouseEntitledUnderB(personWithFacts, spouseWithFacts, spouseWithFacts.secondChildAge(), false))
                .spouseMayClaimFirstAdultAsEligibleDependant(
                        spouseEntitledUnderBForAdult(personWithFacts, spouseWithFacts, true))
                .spouseMayClaimSecondAdultAsEligibleDependant(
                        spouseEntitledUnderBForAdult(personWithFacts, spouseWithFacts, false))
                .build();
    }

    /** The person with whether their spouse is entitled to (b) for each dependant, as {@link #withSpouse} gives it. */
    private static PersonalTaxCase withSpouseEntitlements(PersonalTaxCase person, PersonalTaxCase spouse) {
        return person.toBuilder()
                .spouseMayClaimChildAsEligibleDependant(spouseEntitledUnderB(person, spouse, spouse.childAge(), true))
                .spouseMayClaimSecondChildAsEligibleDependant(
                        spouseEntitledUnderB(person, spouse, spouse.secondChildAge(), false))
                .spouseMayClaimFirstAdultAsEligibleDependant(spouseEntitledUnderBForAdult(person, spouse, true))
                .spouseMayClaimSecondAdultAsEligibleDependant(spouseEntitledUnderBForAdult(person, spouse, false))
                .build();
    }

    private static PersonalTaxCase.@Nullable ChildTarget claimedBChildTarget(PersonalTaxCase c) {
        var target = FederalTaxModel.claimedEligibleDependantTarget(c);
        if (target != PersonalTaxCase.ChildTarget.FIRST_CHILD && target != PersonalTaxCase.ChildTarget.SECOND_CHILD) {
            return null;
        }
        BigDecimal basic = FederalTaxModel.basicPersonalAmount(c, PersonalTaxModel.incomeWithoutSplitDeduction(c));
        return FederalTaxModel.eligibleDependantAmount(c, basic).signum() > 0 ? target : null;
    }

    /**
     * Whether {@code spouseWithFacts}, surviving {@code person} or joining them in the year and not claiming (a) or
     * (b) for another dependant (s. 118(4)(a)), is entitled to s. 118(1)(b) for the child.
     */
    private static boolean spouseEntitledUnderB(
            PersonalTaxCase person, PersonalTaxCase spouseWithFacts, @Nullable Integer age, boolean firstChild) {
        if (age == null || (firstChild ? spouseWithFacts.childUnrelated() : spouseWithFacts.secondChildUnrelated())) {
            return false;
        }
        if (person.finalReturn() && (person.spouseDiedEarlier() || person.spouseDiedSameDay())) {
            return false;
        }
        if (!PersonalTaxModel.canClaimBForPerson(spouseWithFacts, true)
                || PersonalTaxModel.claimsSpouseAmount(spouseWithFacts)) {
            return false;
        }
        var target = firstChild ? PersonalTaxCase.ChildTarget.FIRST_CHILD : PersonalTaxCase.ChildTarget.SECOND_CHILD;
        if (FederalTaxModel.claimedBOnOtherDependant(spouseWithFacts, target)) {
            return false;
        }
        var claims = firstChild ? spouseWithFacts.firstChildClaims() : spouseWithFacts.secondChildClaims();
        if (claims != null) {
            var spouseId = spouseWithFacts.claimantSelf();
            if (!claims.claimantIds().isEmpty() && !claims.claimantIds().contains(spouseId)) {
                return false;
            }
            if (claims.eligibleDependantClaimantIds() != null
                    && !claims.eligibleDependantClaimantIds().contains(spouseId)) {
                return false;
            }
            var fedB = claims.eligibleDependantClaimant();
            var rotB = claims.rightsOrThingsEligibleDependantClaimant();
            return (fedB == null || fedB == PersonalTaxCase.Claimant.NOBODY || fedB == spouseId)
                    && (rotB == null || rotB == PersonalTaxCase.Claimant.NOBODY || rotB == spouseId);
        }
        throw PersonalTaxModel.open(
                "dependants[" + (firstChild || spouseWithFacts.childAge() == null ? 0 : 1) + "].claims");
    }

    /** Whether {@code spouseWithFacts} is entitled to {@code s. 118(1)(b)} for the adult dependant. */
    private static boolean spouseEntitledUnderBForAdult(
            PersonalTaxCase person, PersonalTaxCase spouseWithFacts, boolean firstAdult) {
        PersonalTaxCase parentCase = firstAdult ? spouseWithFacts : PersonalTaxModel.secondDependant(spouseWithFacts);
        var target = firstAdult ? PersonalTaxCase.ChildTarget.FIRST_ADULT : PersonalTaxCase.ChildTarget.SECOND_ADULT;
        if (!FederalTaxModel.adultEligibleForB(parentCase)) {
            return false;
        }
        if (person.finalReturn() && (person.spouseDiedEarlier() || person.spouseDiedSameDay())) {
            return false;
        }
        return FederalTaxModel.entitledUnderBForParents(parentCase, spouseWithFacts, target);
    }

    private @Nullable BigDecimal rotGiftsClaim(PersonalTaxCase person, boolean isFirst) {
        LocalDate d = dayOfDeath(isFirst);
        boolean active = d != null
                && person.employmentOwedAtDeath().signum() > 0
                && !Boolean.FALSE.equals(person.electsRightsOrThings());
        if (!active || person.rightsOrThingsClaims() == null) {
            return null;
        }
        return person.rightsOrThingsClaims().giftsClaimed();
    }

    /**
     * Household gift claim refusals across a couple: each person (including any active separate {@code s. 70(2)} return)
     * past {@code own + pool} is refused, and when both spouses draw past their own gifts into the shared pool beyond
     * {@code pool}, both are refused.
     */
    public List<String> giftsRefusals() {
        BigDecimal firstOwn = PersonalTaxModel.ownAvailableGifts(firstReturnFacts());
        BigDecimal secondOwn = PersonalTaxModel.ownAvailableGifts(secondReturnFacts());
        BigDecimal pool = PersonalTaxModel.poolAvailableGifts(first).add(PersonalTaxModel.poolAvailableGifts(second));
        var refused = new java.util.ArrayList<String>();
        if (first.estateGifts().signum() > 0
                && PersonalTaxModel.estateGifts(firstReturnFacts()).signum() == 0) {
            refused.add("people[0]." + PersonalTaxModel.ESTATE_GIFTS);
        }
        if (second.estateGifts().signum() > 0
                && PersonalTaxModel.estateGifts(secondReturnFacts()).signum() == 0) {
            refused.add("people[1]." + PersonalTaxModel.ESTATE_GIFTS);
        }
        BigDecimal c1Final = FederalTaxModel.explicitGiftsClaim(first);
        BigDecimal c2Final = FederalTaxModel.explicitGiftsClaim(second);
        // A claim past its own cap (own + pool) is refused on its own, and so counts in no total that decides
        // another claim: each person's total the two returns' where they pass together, else the final return's alone
        // where it passes, else nothing.
        BigDecimal c1Rot = rotGiftsClaim(first, true);
        BigDecimal c2Rot = rotGiftsClaim(second, false);
        // Beside a separate return's claim the final return's counts as it files it, to line 9's limit (s. 118.1(3)
        // "there may be deducted"): what it doesn't deduct is left for the separate return.
        BigDecimal f1Filed = c1Rot != null && c1Final != null ? finalGiftsClaimed(first, true) : nonNull(c1Final);
        BigDecimal f2Filed = c2Rot != null && c2Final != null ? finalGiftsClaimed(second, false) : nonNull(c2Final);
        boolean rot1Past = c1Rot != null
                && (c1Rot.compareTo(firstOwn.add(pool)) > 0
                        || f1Filed.add(c1Rot).compareTo(firstOwn.add(pool)) > 0);
        boolean rot2Past = c2Rot != null
                && (c2Rot.compareTo(secondOwn.add(pool)) > 0
                        || f2Filed.add(c2Rot).compareTo(secondOwn.add(pool)) > 0);
        boolean final1Past = c1Final != null && c1Final.compareTo(firstOwn.add(pool)) > 0;
        boolean final2Past = c2Final != null && c2Final.compareTo(secondOwn.add(pool)) > 0;
        BigDecimal total1 =
                final1Past ? BigDecimal.ZERO : rot1Past || c1Rot == null ? nonNull(c1Final) : f1Filed.add(c1Rot);
        BigDecimal total2 =
                final2Past ? BigDecimal.ZERO : rot2Past || c2Rot == null ? nonNull(c2Final) : f2Filed.add(c2Rot);
        BigDecimal p1 = total1.subtract(firstOwn).max(BigDecimal.ZERO);
        BigDecimal p2 = total2.subtract(secondOwn).max(BigDecimal.ZERO);
        boolean poolOverdrawn = p1.add(p2).compareTo(pool) > 0;
        BigDecimal final1 = nonNull(c1Final);
        BigDecimal final2 = nonNull(c2Final);
        if (poolOverdrawn) {
            // s. 118.1(1) "total charitable gifts": a gift counts "to the extent it is not otherwise included in
            // determining an amount that is deducted ... in computing any individual's tax", and a return deducts on
            // its
            // "total gifts", to line 9's limit ("total gifts" (a)). Reading: a claim given past the limit has deducted
            // none of the gifts past it, the spouse's to claim ((c)(i)(A)) as they are the separate return's; so the
            // household's gifts are overdrawn only by the claims as their returns file them (the 20,000-case run's try
            // 13458: a claim $352.49 past its limit beside the other's separate return's claim of the $352.49).
            final1 = c1Final == null || final1Past ? final1 : finalGiftsClaimed(first, true);
            final2 = c2Final == null || final2Past ? final2 : finalGiftsClaimed(second, false);
            p1 = filedPastOwn(final1Past, final1, rot1Past ? null : c1Rot, firstOwn);
            p2 = filedPastOwn(final2Past, final2, rot2Past ? null : c2Rot, secondOwn);
            poolOverdrawn = p1.add(p2).compareTo(pool) > 0;
        }
        if (c1Final != null && (final1Past || (final1.compareTo(firstOwn) > 0 && poolOverdrawn))) {
            refused.add("people[0]." + PersonalTaxModel.GIFTS_CLAIM);
        }
        if (c1Rot != null && (rot1Past || (p1.signum() > 0 && poolOverdrawn))) {
            refused.add("people[0].rightsOrThingsReturn.claims.giftsClaimed");
        }
        if (c2Final != null && (final2Past || (final2.compareTo(secondOwn) > 0 && poolOverdrawn))) {
            refused.add("people[1]." + PersonalTaxModel.GIFTS_CLAIM);
        }
        if (c2Rot != null && (rot2Past || (p2.signum() > 0 && poolOverdrawn))) {
            refused.add("people[1].rightsOrThingsReturn.claims.giftsClaimed");
        }
        return refused;
    }

    /**
     * What a person's claims take of the household's gifts, past their own: the final return's as it files it and the
     * separate return's, if it counts; none where the final return's claim is refused on its own.
     */
    private static BigDecimal filedPastOwn(
            boolean finalPast, BigDecimal finalFiled, @Nullable BigDecimal separate, BigDecimal own) {
        return finalPast
                ? BigDecimal.ZERO
                : finalFiled.add(nonNull(separate)).subtract(own).max(BigDecimal.ZERO);
    }

    private static BigDecimal nonNull(@Nullable BigDecimal amount) {
        return amount == null ? BigDecimal.ZERO : amount;
    }

    /** Household dependant slots (child 1, child 2, adult 1, adult 2). */
    private List<PersonalTaxModel.DependantSlot> householdDependantSlots() {
        var slots = new java.util.ArrayList<PersonalTaxModel.DependantSlot>();
        int idx = 0;
        if (childAge != null) {
            slots.add(new PersonalTaxModel.DependantSlot(
                    idx++,
                    true,
                    childAge,
                    first.childNetIncome(),
                    first.effectiveChildRelationship(),
                    childInfirm,
                    first.childDisabled(),
                    effectiveChildMedical(true),
                    effectiveChildClaims(true),
                    false,
                    false,
                    false,
                    false));
        }
        Integer sAge = first.secondChildAge();
        if (sAge != null) {
            slots.add(new PersonalTaxModel.DependantSlot(
                    idx++,
                    true,
                    sAge,
                    first.secondChildNetIncome(),
                    first.effectiveSecondChildRelationship(),
                    first.secondChildInfirm(),
                    first.secondChildDisabled(),
                    effectiveChildMedical(false),
                    effectiveChildClaims(false),
                    false,
                    false,
                    false,
                    false));
        }
        if (parentIncome != null) {
            int adultAge = first.adultDependantAge();
            slots.add(new PersonalTaxModel.DependantSlot(
                    idx++,
                    false,
                    adultAge,
                    parentIncome,
                    first.effectiveAdultRelationship(),
                    first.effectiveAdultInfirm(),
                    parentDisabled,
                    effectiveAdultMedical(true),
                    effectiveAdultClaims(true),
                    first.adultCaregiverElsewhere(),
                    first.ontarioAdultCaregiverElsewhere(),
                    first.adultDisabilityElsewhere(),
                    first.ontarioAdultDisabilityElsewhere()));
        }
        if (secondParentIncome != null) {
            int sAdultAge =
                    first.secondAdultDependantAgeAtYearEnd() == null ? 80 : first.secondAdultDependantAgeAtYearEnd();
            slots.add(new PersonalTaxModel.DependantSlot(
                    idx++,
                    false,
                    sAdultAge,
                    secondParentIncome,
                    first.effectiveSecondAdultRelationship(),
                    first.effectiveSecondAdultInfirm(),
                    secondParentDisabled,
                    effectiveAdultMedical(false),
                    effectiveAdultClaims(false),
                    first.adultCaregiverElsewhere(),
                    first.ontarioAdultCaregiverElsewhere(),
                    first.adultDisabilityElsewhere(),
                    first.ontarioAdultDisabilityElsewhere()));
        }
        return slots;
    }

    /** The household's open elections (PersonalTaxModel.openElections), each person's under their index. */
    public List<String> openElections() {
        var slots = householdDependantSlots();
        var open = new java.util.ArrayList<String>();
        for (var slot : slots) {
            if (slot.claims() == null) {
                open.add("dependants[" + slot.index() + "].claims");
            }
        }
        // Each may claim their own gifts and the household's (s. 118.1(1) "total charitable gifts" (c)(i)(A)).
        BigDecimal pool = PersonalTaxModel.poolAvailableGifts(first).add(PersonalTaxModel.poolAvailableGifts(second));
        for (String field : PersonalTaxModel.openElections(
                first,
                slots,
                firstSupportsSpouse(),
                PersonalTaxCase.Claimant.FIRST,
                PersonalTaxModel.ownAvailableGifts(firstReturnFacts()).add(pool))) {
            open.add("people[0]." + field);
        }
        for (String field : PersonalTaxModel.openElections(
                second,
                slots,
                secondSupportsSpouse(),
                PersonalTaxCase.Claimant.SECOND,
                PersonalTaxModel.ownAvailableGifts(secondReturnFacts()).add(pool))) {
            open.add("people[1]." + field);
        }
        return open;
    }

    /** The couple's refusals as they gather ({@link NotGiven}): R0, then R1 with R0's fields not given. */
    public List<String> refusals() {
        BigDecimal given = split();
        return NotGiven.refusals(
                this, c -> c.refusalsAsGiven(c.splitShare().signum() == 0 ? BigDecimal.ZERO : given), NotGiven::couple);
    }

    /**
     * The couple whose T1032 gives {@code amount} (not {@code shareOfTheMaximum}): the share of the eligible pension
     * income, prorated by the months, that makes it, all else the same. The amount is the election's (s. 60.03(1)
     * "split-pension amount", the amount the joint election specifies), so a field of the year read as not given that
     * moves the eligible pension income leaves it as given. Where none is left to share it, no share makes it: the couple
     * keeps its own (above nil, so {@link #refusals} and the household's read the amount as given, the original
     * couple's split), and {@link #splitRefusals} refuses it past line 21's nil, as the engine does
     * (CoupleExamplesTest.aSplitLeftPastANilMaximumIsRefused).
     */
    CoupleCase withSplit(BigDecimal amount) {
        if (shareOfTheMaximum || amount.signum() == 0) {
            return this;
        }
        PersonalTaxCase p = secondSplits ? second : first;
        BigDecimal[] ratio = splitMonthsRatio();
        BigDecimal base = PersonalTaxModel.eligiblePensionIncome(p).multiply(ratio[0]);
        if (base.signum() <= 0) {
            return this;
        }
        return withSplitShare(amount.multiply(ratio[1]).divide(base, MathContext.DECIMAL128));
    }

    /** The couple with {@code share} of the pension split, all else the same. */
    CoupleCase withSplitShare(BigDecimal share) {
        return new CoupleCase(
                first,
                second,
                share,
                firstSupports,
                parentIncome,
                childAge,
                childInfirm,
                secondInfirm,
                parentDisabled,
                secondSplits,
                death,
                firstDies,
                supporterGiven,
                secondParentIncome,
                secondParentDisabled,
                childToFirst,
                survivorDeath,
                secondChildToFirst,
                bothSupport,
                shareOfTheMaximum);
    }

    /**
     * The split-pension amount given past T1032 line 21 (s. 60.03(1) "split-pension amount": at most half the eligible
     * pension income, times the months married over the year's): refused on the pensioner's election.
     */
    private List<String> splitRefusals(BigDecimal given) {
        if (shareOfTheMaximum) {
            // No T1032 is given: the policy's share of the maximum is never past it.
            return List.of();
        }
        BigDecimal limit = maximumSplit();
        return given.compareTo(limit) > 0
                ? List.of("people[" + (secondSplits ? 1 : 0) + "].t1032.splitPensionAmount")
                : List.of();
    }

    /**
     * The couple's refusals of the request as given, {@code split} the split-pension amount it gives (spouse support,
     * household gifts, household dependant claimants, medical expenses, child care payments, per-person lines, and
     * separate-return claims/credit caps).
     */
    List<String> refusalsAsGiven(BigDecimal split) {
        var refused = new java.util.LinkedHashSet<String>();
        refused.addAll(splitRefusals(split));
        refused.addAll(spouseAmountRefusals());
        refused.addAll(giftsRefusals());
        if (Boolean.TRUE.equals(first.claimsDisabilityAmount()) && !first.disability()) {
            refused.add("people[0]." + PersonalTaxModel.DISABILITY_AMOUNT_CLAIM);
        }
        if (Boolean.TRUE.equals(second.claimsDisabilityAmount()) && !second.disability()) {
            refused.add("people[1]." + PersonalTaxModel.DISABILITY_AMOUNT_CLAIM);
        }
        PersonalTaxCase p1Base = withSpouseFacts(
                pensionerFacts(), transfereeFacts(), firstSupportsSpouse(), first.claimsSpouseAmount(), secondInfirm);
        PersonalTaxCase p2Base = withSpouseFacts(
                transfereeFacts(), pensionerFacts(), secondSupportsSpouse(), second.claimsSpouseAmount(), false);
        var slots = householdDependantSlots();
        var known = List.of(PersonalTaxCase.Claimant.FIRST, PersonalTaxCase.Claimant.SECOND);
        // s. 118(4)(b): what the other is entitled to (b) for, which an agreement must settle, read as the returns read
        // it (withSpouse).
        refused.addAll(PersonalTaxModel.dependantRefusals(
                List.of(withSpouseEntitlements(p1Base, p2Base), withSpouseEntitlements(p2Base, p1Base)), slots, known));
        refused.addAll(PersonalTaxModel.medicalRefusals(List.of(p1Base, p2Base), slots, known, true));
        refused.addAll(PersonalTaxModel.childCareRefusals(p1Base, slots, 0));
        refused.addAll(PersonalTaxModel.childCareRefusals(p2Base, slots, 1));
        // Each one's own refusals read their return as filed: a year of death decides which rules apply (s. 111(2)).
        List<PersonalTaxCase> people =
                List.of(asFiled(true).build(), asFiled(false).build());
        for (int i = 0; i < 2; i++) {
            for (String f : PersonalTaxModel.refusalsAsGiven(people.get(i))) {
                if (!f.equals(PersonalTaxModel.GIFTS_CLAIM)
                        && !f.equals(PersonalTaxModel.SPOUSE_AMOUNT_CLAIM)
                        && !f.equals(PersonalTaxModel.PROVINCIAL_SPOUSE_AMOUNT_CLAIM)
                        && !f.equals(PersonalTaxModel.DISABILITY_AMOUNT_CLAIM)
                        && !f.startsWith("dependants[")
                        && !f.startsWith("rightsOrThingsReturn")
                        && !f.startsWith("finalReturnClaims")
                        && !f.startsWith("medicalExpenses[")
                        && !f.startsWith("spouseMedicalExpenses[")
                        && !f.startsWith("childCarePayments[")) {
                    refused.add("people[" + i + "]." + f);
                }
            }
        }
        BigDecimal firstPoolDraw = poolDrawOf(first, true, second);
        BigDecimal secondPoolDraw = poolDrawOf(second, false, first);
        // s. 118.93's caps work both returns and the one-return counterfactual with the household's child care (s. 63,
        // the couple's settled deductions), as the returns are worked (pensioner, transferee).
        PersonalTaxCase p1Returns = withSpouseFacts(
                pensioner(), transferee(), firstSupportsSpouse(), first.claimsSpouseAmount(), secondInfirm);
        PersonalTaxCase p2Returns =
                withSpouseFacts(transferee(), pensioner(), secondSupportsSpouse(), second.claimsSpouseAmount(), false);
        refused.addAll(RightsOrThingsModel.householdSeparateReturnRefusals(
                withMergedPool(p1Returns),
                withRemainingPool(p1Returns, secondPoolDraw),
                withMergedPool(p2Returns),
                secondPoolDraw,
                0,
                finalGiftsClaimed(first, true)));
        refused.addAll(RightsOrThingsModel.householdSeparateReturnRefusals(
                withMergedPool(p2Returns),
                withRemainingPool(p2Returns, firstPoolDraw),
                withMergedPool(p1Returns),
                firstPoolDraw,
                1,
                finalGiftsClaimed(second, false)));
        return List.copyOf(refused);
    }

    private boolean hasActiveSeparateReturn(PersonalTaxCase p, boolean isFirst) {
        return dayOfDeath(isFirst) != null
                && p.employmentOwedAtDeath().signum() > 0
                && !Boolean.FALSE.equals(p.electsRightsOrThings());
    }

    /**
     * A separate return beside a final return's gifts claim given works on the pool the spouse's claim leaves: the
     * separate return's gifts left out claim from it, and the gifts' credit room the two returns leave (the request's
     * convention for the separate return's lines left out) is measured on it.
     */
    private boolean needsSeparateGiftPool(PersonalTaxCase p, boolean isFirst) {
        return FederalTaxModel.explicitGiftsClaim(p) != null && hasActiveSeparateReturn(p, isFirst);
    }

    private PersonalTaxCase withSeparateGiftPoolForOther(
            PersonalTaxCase returnCase, boolean isFirst, PersonalTaxCase otherCase) {
        if (!needsSeparateGiftPool(returnCase, isFirst)) {
            return returnCase;
        }
        PersonalTaxCase otherOwn = isFirst ? secondReturnFacts() : firstReturnFacts();
        PersonalTaxCase otherFinal =
                hasActiveSeparateReturn(otherCase, !isFirst) ? RightsOrThingsModel.finalReturn(otherCase) : otherCase;
        BigDecimal otherClaimed = FederalTaxModel.giftsClaimed(otherFinal);
        if (!isFirst && hasActiveSeparateReturn(otherCase, true)) {
            // The first's separate return's claim, given or left out, as it deducts it (to line 9's limit, the income
            // as the final return has it, not the separate return's own): a gift is deducted once (s. 118.1(1) "total
            // charitable gifts": "not otherwise included in determining an amount that is deducted").
            otherClaimed = otherClaimed.add(RightsOrThingsModel.separateGiftsClaimed(otherCase, otherFinal));
        }
        BigDecimal otherPoolDrawn = otherClaimed
                .subtract(PersonalTaxModel.ownAvailableGifts(otherOwn))
                .max(BigDecimal.ZERO);
        return withRemainingPool(returnCase, otherPoolDrawn);
    }

    private PersonalTaxCase withRemainingPool(PersonalTaxCase target, BigDecimal consumed) {
        BigDecimal remaining = consumed.max(BigDecimal.ZERO);
        int year = first.year();
        BigDecimal nextCurrent = BigDecimal.ZERO;
        var nextCarried = new LinkedHashMap<Integer, BigDecimal>();
        for (int y = year - 5; y <= year; y++) {
            BigDecimal pool = y == year
                    ? first.donations().add(second.donations())
                    : first.donationsCarriedForward()
                            .getOrDefault(y, BigDecimal.ZERO)
                            .add(second.donationsCarriedForward().getOrDefault(y, BigDecimal.ZERO));
            BigDecimal used = remaining.min(pool);
            remaining = remaining.subtract(used);
            BigDecimal left = pool.subtract(used);
            if (left.signum() > 0) {
                if (y == year) {
                    nextCurrent = left;
                } else {
                    nextCarried.put(y, left);
                }
            }
        }
        return target.toBuilder()
                .donations(nextCurrent)
                .donationsCarriedForward(Map.copyOf(nextCarried))
                .build();
    }

    private PersonalTaxCase withMergedPool(PersonalTaxCase target) {
        return withRemainingPool(target, BigDecimal.ZERO);
    }

    /**
     * The gifts {@code person}'s return (their final return where a separate return is filed) claims as the returns are
     * worked, on their share of the pool: the claim given, up to the return's limit, else the most it can.
     */
    private BigDecimal finalGiftsClaimed(PersonalTaxCase person, boolean isFirst) {
        PersonalTaxCase ret = isFirst ? firstReturn() : secondReturn();
        PersonalTaxCase finalRet = hasActiveSeparateReturn(ret, isFirst) ? RightsOrThingsModel.finalReturn(ret) : ret;
        BigDecimal explicit = FederalTaxModel.explicitGiftsClaim(person);
        return explicit != null
                ? explicit.min(FederalTaxModel.giftsLimit(finalRet))
                : FederalTaxModel.giftsClaimed(finalRet);
    }

    private BigDecimal poolDrawOf(PersonalTaxCase person, boolean isFirst, PersonalTaxCase other) {
        PersonalTaxCase asFiled = isFirst ? firstReturnFacts() : secondReturnFacts();
        if (PersonalTaxModel.totalAvailableGifts(asFiled).signum() == 0
                && PersonalTaxModel.poolAvailableGifts(other).signum() == 0) {
            return BigDecimal.ZERO;
        }
        PersonalTaxCase ret = isFirst ? firstReturn() : secondReturn();
        PersonalTaxCase finalRet = hasActiveSeparateReturn(ret, isFirst) ? RightsOrThingsModel.finalReturn(ret) : ret;
        BigDecimal claimed = finalGiftsClaimed(person, isFirst);
        if (hasActiveSeparateReturn(ret, isFirst)) {
            // The separate return's claim as it deducts it, given (to line 9's limit) or left out.
            claimed = claimed.add(RightsOrThingsModel.separateGiftsClaimed(ret, finalRet));
        }
        return claimed.subtract(PersonalTaxModel.ownAvailableGifts(asFiled)).max(BigDecimal.ZERO);
    }

    /** Household closing donation carry-forward balances across both spouses (s. 118.1(2.1) FIFO). */
    public record HouseholdDonationsCarried(
            Map<Integer, BigDecimal> firstOwnDonations,
            Map<Integer, BigDecimal> secondOwnDonations,
            Map<Integer, BigDecimal> donations,
            BigDecimal expired,
            BigDecimal firstEstateGifts,
            BigDecimal secondEstateGifts) {}

    /**
     * FIFO carry-forward across both spouses' returns: each consumes their own gifts for a given year before drawing
     * from that year's household pool, oldest year first ({@code year - 5 .. year}). First's total pool draw across
     * all years is capped at what remains after reserving what second must draw from the pool ({@code max(0, claim2 -
     * totalOwn2)}, their estate's gifts with their own), so first's early-year shortfall cannot consume pool gifts
     * needed by second whose own gifts arrive in a later year. Each claim takes its estate's gifts last (s.
     * 118.1(2.1), PersonalTaxModel.donationsCarried): what it takes past its own and the pool's is theirs, the pool's
     * gifts no claim took taken in their place, oldest first.
     */
    public HouseholdDonationsCarried donationsCarried() {
        BigDecimal remaining1 = FederalTaxModel.giftsClaimed(firstReturn());
        BigDecimal remaining2 = FederalTaxModel.giftsClaimed(secondReturn());
        BigDecimal totalOwn2 = PersonalTaxModel.ownAvailableGifts(secondReturnFacts());
        BigDecimal totalPool =
                PersonalTaxModel.poolAvailableGifts(first).add(PersonalTaxModel.poolAvailableGifts(second));
        BigDecimal firstPoolLeft = totalPool
                .subtract(remaining2.subtract(totalOwn2).max(BigDecimal.ZERO))
                .max(BigDecimal.ZERO);
        var nextOwn1 = new LinkedHashMap<Integer, BigDecimal>();
        var nextOwn2 = new LinkedHashMap<Integer, BigDecimal>();
        var poolLeftByYear = new java.util.TreeMap<Integer, BigDecimal>();
        BigDecimal expired = BigDecimal.ZERO;
        int year = first.year();
        for (int y = year - 5; y <= year; y++) {
            BigDecimal own1 = y == year
                    ? first.ownGifts()
                    : first.ownGiftsCarriedForward().getOrDefault(y, BigDecimal.ZERO);
            BigDecimal own2 = y == year
                    ? second.ownGifts()
                    : second.ownGiftsCarriedForward().getOrDefault(y, BigDecimal.ZERO);
            BigDecimal pool1 = y == year
                    ? first.donations()
                    : first.donationsCarriedForward().getOrDefault(y, BigDecimal.ZERO);
            BigDecimal pool2 = y == year
                    ? second.donations()
                    : second.donationsCarriedForward().getOrDefault(y, BigDecimal.ZERO);
            BigDecimal pool = pool1.add(pool2);
            BigDecimal used1 = remaining1.min(own1);
            remaining1 = remaining1.subtract(used1);
            BigDecimal used2 = remaining2.min(own2);
            remaining2 = remaining2.subtract(used2);
            BigDecimal poolUsed1 = remaining1.min(pool).min(firstPoolLeft);
            remaining1 = remaining1.subtract(poolUsed1);
            firstPoolLeft = firstPoolLeft.subtract(poolUsed1);
            BigDecimal poolUsed2 = remaining2.min(pool.subtract(poolUsed1));
            remaining2 = remaining2.subtract(poolUsed2);
            BigDecimal ownLeft1 = own1.subtract(used1);
            BigDecimal ownLeft2 = own2.subtract(used2);
            poolLeftByYear.put(y, pool.subtract(poolUsed1).subtract(poolUsed2));
            if (y == year - 5) {
                expired = expired.add(ownLeft1).add(ownLeft2);
            } else {
                if (ownLeft1.signum() > 0) {
                    nextOwn1.put(y, ownLeft1);
                }
                if (ownLeft2.signum() > 0) {
                    nextOwn2.put(y, ownLeft2);
                }
            }
        }
        // What each claim took past its own and the pool's is its estate's: the pool's gifts left take its place.
        BigDecimal firstEstate = PersonalTaxModel.estateGifts(firstReturnFacts());
        BigDecimal secondEstate = PersonalTaxModel.estateGifts(secondReturnFacts());
        BigDecimal[] drawn = {remaining1.min(firstEstate), remaining2.min(secondEstate)};
        for (int i = 0; i < 2; i++) {
            for (var entry : poolLeftByYear.entrySet()) {
                BigDecimal swapped = drawn[i].min(entry.getValue());
                entry.setValue(entry.getValue().subtract(swapped));
                drawn[i] = drawn[i].subtract(swapped);
            }
        }
        var nextPool = new LinkedHashMap<Integer, BigDecimal>();
        poolLeftByYear.forEach((y, left) -> {
            if (y != year - 5 && left.signum() > 0) {
                nextPool.put(y, left);
            }
        });
        expired = expired.add(poolLeftByYear.getOrDefault(year - 5, BigDecimal.ZERO));
        return new HouseholdDonationsCarried(
                Map.copyOf(nextOwn1),
                Map.copyOf(nextOwn2),
                Map.copyOf(nextPool),
                expired,
                firstEstate.subtract(drawn[0]),
                secondEstate.subtract(drawn[1]));
    }
}
