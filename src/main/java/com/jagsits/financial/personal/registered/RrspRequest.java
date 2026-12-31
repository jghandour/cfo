package com.jagsits.financial.personal.registered;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.Value;
import lombok.With;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * One person's RRSP year: what the notice of assessment carries in (the unused room and contributions), last year's
 * earned income and pension adjustment, the year's contributions, deduction and withdrawals. Contributions are those
 * paid in the year, those of its first 60 days given on last year's return apart, and those paid in the first 60 days
 * after it, deductible for it (s. 146(5)(a)). An empty year is the current one.
 */
@ValidRrspDates
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@FromFirstStoredYear(RrspCalculator.class)
public class RrspRequest implements YearsRead {

    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Year year;

    /** Reg. 100(4)(b). */
    @NotNull
    @Builder.Default
    Province province = Province.DEFAULT;

    /** Needed for the buffer in s. 204.2(1.1) C. */
    @NotNull
    LocalDate birthDate;

    /**
     * From the notice of assessment, end of last year; below zero after a net past service pension adjustment larger
     * than the room.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "146(1) \"unused RRSP deduction room\"",
            name = "Unused RRSP deduction room")
    @NotNull
    @Builder.Default
    Money unusedRoom = Money.ZERO;

    @NotNull
    @Valid
    @Builder.Default
    EarnedIncome lastYearEarnedIncome = EarnedIncome.builder().build();

    /**
     * Last year's, from every employer (T4 box 52, T4A box 34).
     */
    @FormLine(form = Form.T4, line = "52", name = "Pension adjustment", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money lastYearPensionAdjustment = Money.ZERO;

    /** For next year's deduction limit. */
    @NotNull
    @Valid
    @Builder.Default
    EarnedIncome earnedIncome = EarnedIncome.builder().build();

    /** From every employer (T4 box 52, T4A box 34). */
    @FormLine(form = Form.T4, line = "52", name = "Pension adjustment", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money pensionAdjustment = Money.ZERO;

    /**
     * s. 146(1) "net past service pension adjustment": the PSPAs (T215) less PSPA withdrawals; it can be below zero.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "146(1) \"net past service pension adjustment\"",
            name = "Net past service pension adjustment")
    @NotNull
    @Builder.Default
    Money netPastServicePensionAdjustment = Money.ZERO;

    /**
     * The year's, from every T10 (box 2).
     */
    @FormLine(form = Form.T10, line = "2", name = "PAR or PAC amount", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money pensionAdjustmentReversal = Money.ZERO;

    @FormLine(
            form = Form.T1_SCHEDULE_7,
            line = "1",
            name = "Unused RRSP contributions previously reported and available to deduct",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money unusedContributions = Money.ZERO;

    /**
     * As s. 204.2(1.2) H has them for the 1% tax: last year's T1-OVP line 6 for December less last year's deduction,
     * never below nil; unlike the unused contributions, what was received out of the plans as income takes them down.
     * Empty: the unused contributions.
     */
    @FormLine(
            form = Form.T1_OVP,
            line = "3",
            name = "Total of your unused RRSP contributions at the end of December of the previous year",
            precision = Precision.CENTS)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @PositiveOrZero
    @Nullable
    Money undeductedPremiums;

    /**
     * To one's own RRSPs and a spouse's, other than those given on last year's return; a member's own contributions to
     * a PRPP among them (s. 147.5(11)).
     */
    @FormLine(form = Form.T1_SCHEDULE_7, line = "2", name = "Contributions made in the rest of the year")
    @Statute(act = Act.INCOME_TAX_ACT, section = "147.5(11)", name = "Member contributions")
    @Builder.Default
    List<@NotNull @Valid Contribution> contributions = List.of();

    /** Deductible for the year (s. 146(5)(a)) but not in its undeducted premiums, being paid after it. */
    @FormLine(form = Form.T1_SCHEDULE_7, line = "3", name = "Contributions made in the first 60 days of the next year")
    @Builder.Default
    List<@NotNull @Valid Contribution> contributionsAfterYear = List.of();

    /**
     * Paid in the year's first 60 days and given on last year's return (its Schedule 7): not deductible again (what
     * wasn't deducted is in the unused contributions), and in the year's undeducted premiums but for what was deducted
     * for last year (s. 204.2(1.2) I(a)(i)).
     */
    @Builder.Default
    List<@NotNull @Valid ReportedContribution> contributionsReportedLastYear = List.of();

    /** s. 146(5)(b); s. 146(1) "unused RRSP deduction room" D(iii); s. 204.2(1.2) I(c). */
    @FormLine(form = Form.T1, line = "20810", name = "PRPP employer contributions")
    @Builder.Default
    List<@NotNull @Valid Contribution> prppEmployerContributions = List.of();

    /**
     * L of s. 204.2(1.5) at the year's start: the undeducted premiums as it counts them (none paid after February 26,
     * 1995, nor what was received out of the plans for them), less what was deducted for an earlier year in respect of
     * premiums paid after that year.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.5)", name = "Transitional amount")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money transitionalPremiums = Money.ZERO;

    /**
     * s. 204.2(1.5) L(i)(C): of what was received out of the plans in the year and included in income, all but the part
     * that can reasonably be considered to be in respect of premiums paid after February 26, 1995; it takes L down in
     * its month. A part of what J of s. 204.2(1.2) counts: each is given among the withdrawals, the funds' payments or
     * the other income received too, and more than those by its month is refused.
     */
    @Builder.Default
    List<@NotNull @Valid Payment> transitionalPremiumsReceived = List.of();

    /** At the end of last year (s. 204.2(1.3) K). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.3)", name = "Group plan amount")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money groupPlanAmountLastYear = Money.ZERO;

    /** s. 146(5). Empty, or more than can be deducted: all that can. */
    @FormLine(
            form = Form.T1_SCHEDULE_7,
            line = "18",
            name = "Contributions you are deducting",
            precision = Precision.CENTS)
    @Statute(act = Act.INCOME_TAX_ACT, section = "146(5)", name = "Amount of RRSP premiums deductible")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @PositiveOrZero
    @Nullable
    Money deduction;

    @Builder.Default
    List<@NotNull @Valid Withdrawal> withdrawals = List.of();

    /**
     * A LIF among them. Past each fund's own minimum amount a payment is withheld on (Reg. 103(6)(d.1)) and, from a
     * spousal fund, attributed (s. 146.3(5.1)(c)).
     */
    @Builder.Default
    List<@NotNull @Valid Rrif> rrifs = List.of();

    /**
     * Received out of the plans and included in income otherwise (the deemed receipt at death): takes the undeducted
     * premiums down (s. 204.2(1.2) J); no lump-sum withholding is worked out on it.
     */
    @Builder.Default
    List<@NotNull @Valid Payment> otherIncomeReceived = List.of();

    /** What s. 146(8.3) asks of the spouse's premiums; empty: no spousal plan. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    SpousalPlans spousalPlans;

    /**
     * The wages the RRSP dollar limit follows past its published years (s. 147.1(1) "money purchase limit"); empty:
     * the latest published limit stands.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    InflationIndexRequest wages;

    /**
     * The day the person ceases to be resident in Canada in the year (the T1's date of departure): the HBP and LLP
     * balances left are income for the part of the year before it (s. 146.01(5), 146.02(5)), there's no instalment in
     * the year (s. 146.01(4) A(a)(i), 146.02(4) A(a)(i)), and a withdrawal before it is an eligible amount only if the
     * person stays resident as the definitions ask (s. 146.01(1) "regular eligible amount" (g), 146.02(1) "eligible
     * amount" (g)). Empty: resident all year.
     */
    @FormLine(form = Form.T1, line = "date of departure", name = "Date of departure")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate departureFromCanada;

    /**
     * The person's, in the year: the HBP and LLP balances immediately before it are income on the final return, less
     * the year's designated repayment, unless the spouse elects (s. 146.01(6), (7); 146.02(6), (7)).
     */
    @FormLine(form = Form.T1, line = "date of death", name = "Date of death")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate dateOfDeath;

    /** The Home Buyers' Plan at the year's start (s. 146.01); empty: no eligible amount received before the year. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    HomeBuyersPlan homeBuyersPlan;

    /**
     * The Lifelong Learning Plan at the year's start (s. 146.02); empty: no eligible amount received before the year.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    LifelongLearningPlan lifelongLearningPlan;

    @Override
    public List<YearRead> yearsRead() {
        return findYear().map(year -> List.of(YearRead.of(year, "year"))).orElse(List.of());
    }

    Optional<Year> findYear() {
        return Optional.ofNullable(year);
    }

    @JsonIgnore
    public Year getYear() {
        return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
    }

    public Optional<Money> findUndeductedPremiums() {
        return Optional.ofNullable(undeductedPremiums);
    }

    public Optional<Money> findDeduction() {
        return Optional.ofNullable(deduction);
    }

    public Optional<SpousalPlans> findSpousalPlans() {
        return Optional.ofNullable(spousalPlans);
    }

    public Optional<InflationIndexRequest> findWages() {
        return Optional.ofNullable(wages);
    }

    public Optional<LocalDate> findDepartureFromCanada() {
        return Optional.ofNullable(departureFromCanada);
    }

    public Optional<LocalDate> findDateOfDeath() {
        return Optional.ofNullable(dateOfDeath);
    }

    public Optional<HomeBuyersPlan> findHomeBuyersPlan() {
        return Optional.ofNullable(homeBuyersPlan);
    }

    public Optional<LifelongLearningPlan> findLifelongLearningPlan() {
        return Optional.ofNullable(lifelongLearningPlan);
    }

    /**
     * The HBP's participation period at the year's start, as CRA's HBP statement of account gives it: s. 146.01(4)'s
     * A, B and C before the year (the HBP balance, s. 146.01(1), is A − B − C) and the completion date. The year's
     * designation is the contributions' parts designated (Contribution.homeBuyersPlanRepayment).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class HomeBuyersPlan {

        /** s. 146.01(4) A(b): the eligible amounts received in the participation period's earlier years. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(4)", name = "Home Buyers' Plan repayment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleAmountsReceived = Money.ZERO;

        /** s. 146.01(4) B(b): the repayments designated under s. 146.01(3) for the period's earlier years. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(3)", name = "Home Buyers' Plan repayment designation")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money repaymentsDesignated = Money.ZERO;

        /** s. 146.01(4) C: what s. 146.01(4) or (5) included in income for the period's earlier years. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(4)", name = "Home Buyers' Plan repayment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money amountsIncluded = Money.ZERO;

        /**
         * s. 146.01(1) "completion date": October 1 of the year after the eligible amounts were received (one deemed
         * by s. 146.01(7)(c), (d) for an amount deemed received at a spouse's death); it places the year in the
         * repayment period (s. 146.01(4) D, (4.1), (4.2)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(1) \"completion date\"", name = "Completion date")
        @NotNull
        LocalDate completionDate;

        /**
         * s. 146.01(1) "participation period" (a): its first year, the year of its first eligible amount (one deemed
         * received at a spouse's death too, s. 146.01(7)(b)); a January amount is deemed received at the end of the
         * year before only where the period began then (s. 146.01(2)(d), "regular eligible amount" (i)). Left out: the
         * year before the completion date's, the year an ordinary completion date names ("completion date" (c)).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.01(1) \"participation period\"",
                name = "Participation period")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Year participationPeriodStart;

        /**
         * At the person's death in the year, the spouse (resident in Canada immediately before it) and the legal
         * representatives elect jointly in the final return: the balance isn't income (s. 146.01(7)(a)) but the
         * spouse's eligible amount (b).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(7)", name = "Home Buyers' Plan spouse's election at death")
        boolean spouseElects;

        /**
         * The person's spouse died in the year and they elected: the eligible amount the person is deemed to receive
         * at the death, the spouse's balance immediately before it (s. 146.01(7)(b)). Its completion date is that of
         * the person's own eligible amount received before the death in a period not ended before the year's start
         * ((7)(c)(i)): the open period's completion date, or, for one received earlier this year, the engine's own; the
         * spouse's last otherwise ((7)(c)(ii)), given as the completion date where the person has no open period. The
         * person's own eligible amounts received after the death in the period take it too ((7)(d)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(7)", name = "Home Buyers' Plan spouse's election at death")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Payment eligibleAmountAtSpousesDeath;

        public Optional<Payment> findEligibleAmountAtSpousesDeath() {
            return Optional.ofNullable(eligibleAmountAtSpousesDeath);
        }

        public Year getParticipationPeriodStart() {
            return participationPeriodStart != null
                    ? participationPeriodStart
                    : Year.from(completionDate).minusYears(1);
        }
    }

    /**
     * The LLP's participation period at the year's start, as CRA's LLP statement of account gives it: s. 146.02(4)'s
     * A, B and C before the year (the LLP balance, s. 146.02(1), is A − B − C), the period's first year, the student,
     * and the years that place the repayment period; the year's designation is the contributions' parts designated
     * (Contribution.lifelongLearningPlanRepayment).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class LifelongLearningPlan {

        /**
         * s. 146.02(4) A(b): the eligible amounts received in the participation period's earlier years; with the
         * year's, at most $20,000 (s. 146.02(1) "eligible amount" (d)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(4)", name = "Lifelong Learning Plan repayment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleAmountsReceived = Money.ZERO;

        /** s. 146.02(4) B(b): the repayments designated under s. 146.02(3) for the period's earlier years. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(3)", name = "Lifelong Learning Plan repayment designation")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money repaymentsDesignated = Money.ZERO;

        /** s. 146.02(4) C: what s. 146.02(4) or (5) included in income for the period's earlier years. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(4)", name = "Lifelong Learning Plan repayment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money amountsIncluded = Money.ZERO;

        /**
         * s. 146.02(1) "participation period" (a): its first year, the year of the period's first eligible amount;
         * the repayment period begins in its third to sixth year, the withdrawals end after January of its fifth (s.
         * 146.02(1) "repayment period", "eligible amount" (i)).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.02(1) \"participation period\"",
                name = "Participation period")
        @NotNull
        Year participationPeriodStart;

        /** s. 146.02(1) "eligible amount" (b), (e): the student the period's eligible amounts were designated for. */
        @FormLine(
                form = Form.T1_SCHEDULE_7,
                line = "26400",
                name = "Designate your spouse or common-law partner as the student")
        @NotNull
        @Builder.Default
        DesignatedPerson designatedPerson = DesignatedPerson.INDIVIDUAL;

        /**
         * The years of the participation period, the year's own among them, in which the designated person is a
         * qualifying student (s. 118.6(1), read without (a)(ii)) for at least three months: the repayment period
         * begins in the third, fourth or fifth year of the period if neither it nor the year before is one, otherwise
         * in the sixth (s. 146.02(1) "repayment period" (a)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(1) \"repayment period\"", name = "Repayment period")
        @Builder.Default
        Set<@NotNull Year> qualifyingStudentYears = Set.of();

        /** As the HBP's: s. 146.02(7). */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.02(7)",
                name = "Lifelong Learning Plan spouse's election at death")
        boolean spouseElects;

        /**
         * As the HBP's (s. 146.02(7)(b)): the person is then the designated person for it, unless they received an
         * eligible amount for another in the period that includes the death ((7)(c), (d)), given as the designated
         * person.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.02(7)",
                name = "Lifelong Learning Plan spouse's election at death")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        Payment eligibleAmountAtSpousesDeath;

        public Optional<Payment> findEligibleAmountAtSpousesDeath() {
            return Optional.ofNullable(eligibleAmountAtSpousesDeath);
        }
    }

    /** s. 146.02(1) "eligible amount" (b): the individual or their spouse or common-law partner. */
    public enum DesignatedPerson {
        INDIVIDUAL,
        SPOUSE
    }

    /** s. 146(1) "earned income", by paragraph, each at or above nil. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class EarnedIncome {

        /** Before the RPP contributions and union dues deducted for it (para. (a)(i)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"earned income\"", name = "Earned income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money employment = Money.ZERO;

        /** Para. (a)(ii). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"earned income\"", name = "Earned income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money business = Money.ZERO;

        /** Para. (a)(iii). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"earned income\"", name = "Earned income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money rentalAndRoyalties = Money.ZERO;

        /** Para. (b): s. 56(1)(b), (c.2), (g), (o). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"earned income\"", name = "Earned income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money supportAndOther = Money.ZERO;

        /** Para. (b.1). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"earned income\"", name = "Earned income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money cppDisability = Money.ZERO;

        /** Para. (e)(i). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"earned income\"", name = "Earned income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money businessLoss = Money.ZERO;

        /** Para. (e)(ii). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"earned income\"", name = "Earned income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money rentalLoss = Money.ZERO;

        /** Para. (f): s. 60(b), (c.2). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"earned income\"", name = "Earned income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money supportPaid = Money.ZERO;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Contribution {

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(5)", name = "Amount of RRSP premiums deductible")
        Money amount;

        /**
         * s. 204.2(1.31): paid for the person's services by the one who pays for them (or their agent) to a group RRSP
         * or PRPP, not one the person could have stopped by an election in the 12 months before.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.31)", name = "Qualifying group plan amount")
        @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.32)", name = "Qualifying arrangement")
        boolean qualifyingGroupPlan;

        /**
         * The part of it withdrawn as an HBP or LLP eligible amount less than 90 days after it was paid, by the person
         * or, to a spouse's plan, by the spouse, a plan's earnings taken as withdrawn before its premiums and its
         * premiums in the order paid: not deductible (s. 146(5)(a)(iv.1), (5.1)(a)(iv)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(5)", name = "Amount of RRSP premiums deductible")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money withdrawnWithin90Days = Money.ZERO;

        /**
         * Paid to a plan under which the spouse is the annuitant (a spousal plan): deductible as the person's (s.
         * 146(5.1)), but no repayment can be designated of it (s. 146.01(3)(a), 146.02(3)(a): "under a retirement
         * savings plan ... under which the individual is the annuitant"; Schedule 7 Part B, "to your own RRSP").
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(5.1)", name = "Amount of spousal RRSP premiums deductible")
        boolean spousal;

        /**
         * The part of it designated as the year's HBP repayment (s. 146.01(3)): Schedule 7 line 24600 is the year's
         * parts together, at most the balance (past it, the latest payments' parts are cut first). A designated amount
         * is no premium (s. 146(1) "premium"): neither deductible nor in the undeducted premiums from its day. None
         * designated: the whole minimum repayment is income (the owner, 2026-11-13).
         */
        @FormLine(
                form = Form.T1_SCHEDULE_7,
                line = "24600",
                name = "Contribution designated as a repayment under the HBP",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money homeBuyersPlanRepayment = Money.ZERO;

        /** As the HBP's, the LLP's (s. 146.02(3), Schedule 7 line 24620), at most the LLP balance at the year's end. */
        @FormLine(
                form = Form.T1_SCHEDULE_7,
                line = "24620",
                name = "Contribution designated as a repayment under the LLP",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money lifelongLearningPlanRepayment = Money.ZERO;

        /**
         * The part of it designated as the repayment of an HBP or LLP withdrawal that is an excluded withdrawal (s.
         * 146.01(1) "excluded withdrawal" (b)(iv)(B), (d); s. 146.02(1) "excluded withdrawal" (b)): no premium (s.
         * 146(1) "premium"), so neither deductible nor in the undeducted premiums, and no HBP or LLP repayment (s.
         * 146.01(3)(a), 146.02(3)(a)); with the designated parts, at most the payment, and nil on a spouse's plan.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(1) \"excluded withdrawal\"", name = "Excluded withdrawal")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money excludedWithdrawalRepayment = Money.ZERO;
    }

    /**
     * A contribution in the year's first 60 days given on last year's return, and what of it was deducted there.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class ReportedContribution {

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @FormLine(
                form = Form.T1_SCHEDULE_7,
                line = "1",
                name = "Unused RRSP contributions previously reported and available to deduct",
                precision = Precision.CENTS)
        Money amount;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T1, line = "20800", name = "RRSP deduction", precision = Precision.CENTS)
        Money deductedLastYear = Money.ZERO;

        /**
         * What of it was designated as last year's HBP or LLP repayment (s. 146.01(3), 146.02(3), on last year's
         * Schedule 7): no premium (s. 146(1) "premium"), so out of the year's undeducted premiums (s. 204.2(1.2) I(a)).
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1_SCHEDULE_7,
                line = "9",
                name = "Total repayments under the HBP and the LLP",
                precision = Precision.CENTS)
        Money designatedLastYear = Money.ZERO;

        /**
         * What of the rest (neither deducted nor designated for last year, s. 146.01(3)(a)) is designated as this
         * year's HBP repayment, as a Contribution's.
         */
        @FormLine(
                form = Form.T1_SCHEDULE_7,
                line = "24600",
                name = "Contribution designated as a repayment under the HBP",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money homeBuyersPlanRepayment = Money.ZERO;

        /** As the HBP's, this year's LLP repayment (s. 146.02(3)(a)). */
        @FormLine(
                form = Form.T1_SCHEDULE_7,
                line = "24620",
                name = "Contribution designated as a repayment under the LLP",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money lifelongLearningPlanRepayment = Money.ZERO;

        /** As Contribution's: the part repaying an excluded withdrawal, no premium. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(1) \"excluded withdrawal\"", name = "Excluded withdrawal")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money excludedWithdrawalRepayment = Money.ZERO;

        /** As Contribution's (s. 204.2(1.31)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.31)", name = "Qualifying group plan amount")
        boolean qualifyingGroupPlan;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Payment {

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @Given
        Money amount;
    }

    /**
     * A benefit out of an RRSP (s. 146(8)): an ordinary one is all income, withheld on as a lump sum; one asked for
     * under the HBP or the LLP (Form T1036, RC96) is no income as far as it is an eligible amount or an excluded
     * withdrawal (s. 146(8): "other than excluded withdrawals"), income otherwise.
     */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = OrdinaryWithdrawal.class, name = "ORDINARY"),
        @JsonSubTypes.Type(value = HomeBuyersPlanWithdrawal.class, name = "HOME_BUYERS_PLAN"),
        @JsonSubTypes.Type(value = LifelongLearningPlanWithdrawal.class, name = "LIFELONG_LEARNING_PLAN")
    })
    public sealed interface Withdrawal
            permits OrdinaryWithdrawal, HomeBuyersPlanWithdrawal, LifelongLearningPlanWithdrawal {

        @JsonIgnore
        Type getType();

        LocalDate getDate();

        Money getAmount();

        /** s. 146(1) "spousal or common-law partner plan". */
        boolean isSpousal();

        enum Type {
            ORDINARY,
            HOME_BUYERS_PLAN,
            LIFELONG_LEARNING_PLAN
        }
    }

    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    public static final class OrdinaryWithdrawal implements Withdrawal {

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @FormLine(
                form = Form.T4RSP,
                line = "22",
                name = "Withdrawal and commutation payments",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"benefit\"", name = "Benefit")
        Money amount;

        @FormLine(form = Form.T4RSP, line = "24", name = "Spousal or common-law partner plan")
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146(1) \"spousal or common-law partner plan\"",
                name = "Spousal or common-law partner plan")
        boolean spousal;

        @JsonIgnore
        @Override
        public Type getType() {
            return Type.ORDINARY;
        }
    }

    /**
     * Asked for as a designated withdrawal (Form T1036, s. 146.01(1) "designated withdrawal"): an eligible amount where
     * the definitions' conditions hold, the balance at the year's start and the $60,000 worked out by the calculator.
     * One received in January that would be an eligible amount but for the balance at the year's start is deemed
     * received at the end of the year before (s. 146.01(2)(d)): it belongs to that year's request.
     */
    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    public static final class HomeBuyersPlanWithdrawal implements Withdrawal {

        @FormLine(form = Form.T1036, line = "Area 2 date paid", name = "Date withdrawal paid")
        @NotNull
        LocalDate date;

        /** An amount received (s. 146.01(1), 146.02(1) "eligible amount"): a withdrawal of nil receives none. */
        @FormLine(
                form = Form.T1036,
                line = "Area 2 amount",
                name = "Amount of the withdrawal",
                precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.01(1) \"designated withdrawal\"",
                name = "Designated withdrawal")
        @NotNull
        @Positive
        Money amount;

        boolean spousal;

        /**
         * Asked for a specified disabled person (s. 146.01(1) "supplemental eligible amount"): the person, or one
         * related to them, entitled to the disability amount, whom the home is for; the first-time buyer's condition
         * doesn't apply.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.01(1) \"supplemental eligible amount\"",
                name = "Supplemental eligible amount")
        @FormLine(form = Form.T1036, line = "Part A question 6a", name = "Specified disabled person")
        boolean specifiedDisabledPerson;

        /**
         * An agreement in writing for the home's acquisition or construction was entered into before the withdrawal
         * (s. 146.01(1) "regular eligible amount" (b), "supplemental eligible amount" (c)).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.01(1) \"regular eligible amount\"",
                name = "Regular eligible amount")
        @FormLine(
                form = Form.T1036,
                line = "Part A question 2",
                name = "Written agreement to buy or build a qualifying home")
        @Builder.Default
        boolean writtenAgreement = true;

        /**
         * The written request sets out a qualifying home the person has begun, or intends not later than one year after
         * its acquisition to begin, using as a principal place of residence; for a specified disabled person, one that
         * person has begun to use as one, or the person intends them to use so not later than one year after its first
         * acquisition after the withdrawal (s. 146.01(1) "regular eligible amount" (a), "supplemental eligible amount"
         * (a)). What Form T1036 certifies, the intent, for no tax to be withheld (Reg. 104(3)(b)). False: a rental, a
         * home for someone else; not an eligible amount, so income.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.01(1) \"regular eligible amount\"",
                name = "Regular eligible amount")
        @FormLine(
                form = Form.T1036,
                line = "Part A question 4",
                name = "Intent to occupy the qualifying home as the principal place of residence")
        @Builder.Default
        boolean principalPlaceOfResidence = true;

        /**
         * The day the qualifying home (or a replacement property) is acquired, jointly too (s. 146.01(2)(a), (b)),
         * before or after the withdrawal: before it, not more than 30 days before, by the person or the spouse
         * ("regular eligible amount" (d)), and resident at it ((g)(i)); after it, before the completion date ((c)(i)),
         * resident from the withdrawal to it or to the death ((g)(ii)). One s. 146.01(2)(c) deems acquired before the
         * completion date is given as its eve. Empty: acquired after the withdrawal, before the completion date and
         * before any departure from Canada.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.01(1) \"regular eligible amount\"",
                name = "Regular eligible amount")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate qualifyingHomeAcquired;

        /**
         * Neither the home nor a replacement property is acquired before the completion date, nor deemed so by s.
         * 146.01(2)(c), and the person doesn't die before the end of the completion date's year (s. 146.01(1) "regular
         * eligible amount" (c), "supplemental eligible amount" (d)): not an eligible amount.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.01(1) \"regular eligible amount\"",
                name = "Regular eligible amount")
        boolean qualifyingHomeNotAcquired;

        /**
         * The first-time buyer's condition fails: the person, or their spouse in a home the person lived in during the
         * marriage, had an owner-occupied home (s. 146.01(2)(a.1)) from the start of the fourth calendar year before
         * the withdrawal to its 31st day before, after s. 146.01(2.1) for a breakdown (s. 146.01(1) "regular eligible
         * amount" (e), (f)).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.01(1) \"regular eligible amount\"",
                name = "Regular eligible amount")
        @FormLine(form = Form.T1036, line = "Part A question 7", name = "Owned a home occupied in the preceding years")
        boolean ownerOccupiedHome;

        /**
         * Not an eligible amount, but an excluded withdrawal: an equal payment to the person's RRSP is designated as
         * its repayment in time (s. 146.01(1) "excluded withdrawal" (b), (d)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(1) \"excluded withdrawal\"", name = "Excluded withdrawal")
        boolean repaidAsExcludedWithdrawal;

        public Optional<LocalDate> findQualifyingHomeAcquired() {
            return Optional.ofNullable(qualifyingHomeAcquired);
        }

        @JsonIgnore
        @Override
        public Type getType() {
            return Type.HOME_BUYERS_PLAN;
        }
    }

    /**
     * Asked for under the LLP (Form RC96): an eligible amount where s. 146.02(1) "eligible amount"'s conditions hold,
     * the $10,000 a year, the $20,000 a period and the repayment period worked out by the calculator.
     */
    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @Jacksonized
    public static final class LifelongLearningPlanWithdrawal implements Withdrawal {

        @FormLine(form = Form.RC96, line = "Part 2 date", name = "Date of withdrawal")
        @NotNull
        LocalDate date;

        /** An amount received (s. 146.01(1), 146.02(1) "eligible amount"): a withdrawal of nil receives none. */
        @FormLine(form = Form.RC96, line = "Part 2 amount", name = "Amount withdrawn", precision = Precision.CENTS)
        @NotNull
        @Positive
        Money amount;

        boolean spousal;

        /** s. 146.02(1) "eligible amount" (b), (e): the open period's own, where one is open. */
        @FormLine(
                form = Form.T1_SCHEDULE_7,
                line = "26400",
                name = "Designate your spouse or common-law partner as the student")
        @NotNull
        @Builder.Default
        DesignatedPerson designatedPerson = DesignatedPerson.INDIVIDUAL;

        /**
         * The designated person is enrolled as a full-time student in a qualifying educational program at the
         * withdrawal, or notified before it of their entitlement to enrol before March of the next year (s. 146.02(1)
         * "eligible amount" (f)).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.02(1) \"eligible amount\"",
                name = "Lifelong Learning Plan withdrawal limits")
        @FormLine(
                form = Form.RC96,
                line = "Part 1 question 2",
                name = "Enrolled in a qualifying educational program, or a written offer to enrol")
        @Builder.Default
        boolean enrolledOrEntitledToEnrol = true;

        /**
         * The designated person is enrolled full-time after it and before March of the next year, and completes the
         * program or doesn't withdraw from it before April, or less than 75% of the tuition is refundable (s. 146.02(1)
         * "eligible amount" (h)); not asked where the person dies before April of the next year.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.02(1) \"eligible amount\"",
                name = "Lifelong Learning Plan withdrawal limits")
        @Builder.Default
        boolean staysEnrolled = true;

        /** As the HBP's (s. 146.02(1) "excluded withdrawal" (b)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(1) \"excluded withdrawal\"", name = "Excluded withdrawal")
        boolean repaidAsExcludedWithdrawal;

        @JsonIgnore
        @Override
        public Type getType() {
            return Type.LIFELONG_LEARNING_PLAN;
        }
    }

    /** s. 146(8.3). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class SpousalPlans {

        /**
         * By year, the spouse's premiums to any RRSP of the person's in the year and the two before (s. 146(8.3)(a),
         * RrspRules.spousalPremiumYears), less what was included in the spouse's income for an earlier
         * withdrawal (s. 146(8.6)(a)); another year is refused.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146(8.3)", name = "Spousal or common-law partner plan payments")
        @Builder.Default
        Map<Year, @NotNull @PositiveOrZero Money> premiums = Map.of();

        /**
         * The spouse dies in the year: nothing is attributed (s. 146(8.7)(a)).
         */
        boolean contributorDiesInYear;

        /**
         * The times in the year the spouse isn't the person's spouse or common-law partner, or they're living separate
         * and apart by reason of the breakdown of their marriage or common-law partnership (each from its first day to
         * the day it ends, any day after the year if it doesn't): nothing paid in one is attributed (s. 146(8.3),
         * 146.3(5.1): "the taxpayer's spouse", "not living separate and apart ... at that time"). Empty: spouses all
         * year.
         */
        @Builder.Default
        List<@NotNull @Valid DatePeriod> separateAndApartPeriods = List.of();

        /**
         * The times the person or the spouse is a non-resident in the year, each from the day they cease to reside in
         * Canada to the day they're resident again (any day after the year if they aren't): nothing paid in one is
         * attributed (s. 146(8.7)(b), 146.3(5.5)(b): "at the particular time").
         */
        @Builder.Default
        List<@NotNull @Valid DatePeriod> nonResidentPeriods = List.of();
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Rrif {

        /** s. 146.3(1) "minimum amount"; nil in the year the fund was entered into. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(1)", name = "RRIF minimum amount")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money minimumAmount = Money.ZERO;

        /**
         * What the fund paid in the year, before the person became its annuitant, to an earlier annuitant who died (a
         * successor annuitant's fund): it counts toward the minimum amount, none withheld on a payment in respect of it
         * (Reg. 103(6)(d.1)), but not toward the part attributed (s. 146.3(5.1)(c)(i): what's in the person's income).
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(1)", name = "RRIF minimum amount")
        Money paidToEarlierAnnuitant = Money.ZERO;

        @Builder.Default
        List<@NotNull @Valid RrifPayment> payments = List.of();
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class RrifPayment {

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @FormLine(form = Form.T4RIF, line = "16", name = "Taxable amounts", precision = Precision.CENTS)
        Money amount;

        /**
         * When it's paid, the fund is a spousal or common-law partner plan in relation to the spouse (s. 146(1), as s.
         * 146.3(5.1) reads it: an amount "at any time" in respect of a fund that "is" one).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(5.1)", name = "Spousal or common-law partner fund payments")
        boolean spousal;
    }
}
