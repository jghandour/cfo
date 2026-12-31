package com.jagsits.financial.personal.registered;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One person's RRSP year (reference/registered/rrsp.json): the deduction limit and deduction (Schedule 7), the tax on
 * excess contributions (T1-OVP), and each withdrawal's withholding and the spouse's part of its income. Its constants
 * are {@link RrspRules}'.
 */
public interface RrspCalculator extends Calculator {

    RrspResponse calculate(RrspRequest request);

    /**
     * The person's RRSP year.
     *
     * @param nextYearDeductionLimit next year's, as the year's notice of assessment states it: the room left at the
     *                               year's end with next year's new room from the year's earned income and pension
     *                               adjustment, before any of next year's pension adjustment reversals or net past
     *                               service pension adjustment
     * @param spousalPremiumsLeft by year, the spouse's premiums to the person's plans that later withdrawals may still
     *                            attribute to them (s. 146(8.6)(a): what was attributed is no longer such a premium)
     * @param spousalAttributionPeriods the times in the year a payment out of a spousal plan or fund is attributed to
     *                                  the contributing spouse, to the extent of their premiums: none in the year they
     *                                  die (s. 146(8.7)(a)), none while they aren't spouses or are living separate and
     *                                  apart by reason of the breakdown (s. 146(8.3), 146.3(5.1)), none while either is
     *                                  a non-resident (s. 146(8.7)(b), 146.3(5.5)(b)); empty without spousal plans
     */
    @Builder(toBuilder = true)
    record RrspResponse(
            Engine engine,
            Year year,
            DeductionLimit deductionLimit,
            Deduction deduction,
            DeductionLimit nextYearDeductionLimit,
            ExcessContributions excess,
            List<WithdrawalResult> withdrawals,
            List<RrifResult> rrifs,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(8.3)",
                    name = "Spousal or common-law partner plan payments")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.3(5.1)",
                    name = "Spousal or common-law partner fund payments")
            Money attributedToSpouse,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(8.3)",
                    name = "Spousal or common-law partner plan payments")
            Map<Year, Money> spousalPremiumsLeft,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(8.3)",
                    name = "Spousal or common-law partner plan payments")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.3(5.1)",
                    name = "Spousal or common-law partner fund payments")
            List<DatePeriod> spousalAttributionPeriods,

            // The HBP's year; empty where no eligible amount was received before the year or in it.
            @Nullable HomeBuyersPlanResult homeBuyersPlan,

            // The LLP's year; empty where no eligible amount was received before the year or in it.
            @Nullable LifelongLearningPlanResult lifelongLearningPlan,
            List<Warning> warnings)
            implements Warned<RrspResponse> {

        @Override
        public RrspResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static RrspResponseBuilder builder() {
            return new RrspResponseBuilder().warnings(List.of());
        }

        public RrspResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(year);
            requireNonNull(deductionLimit);
            requireNonNull(deduction);
            requireNonNull(nextYearDeductionLimit);
            requireNonNull(excess);
            withdrawals = List.copyOf(withdrawals);
            rrifs = List.copyOf(rrifs);
            requireNonNull(attributedToSpouse);
            spousalPremiumsLeft = unmodifiableMap(new LinkedHashMap<>(spousalPremiumsLeft));
            spousalAttributionPeriods = List.copyOf(spousalAttributionPeriods);
        }
    }

    /**
     * A year's RRSP deduction limit, A + B + R − C (s. 146(1)), nil where that is below nil (s. 257); newRoom is B.
     *
     * @param availableContributionRoom the notice of assessment's "available contribution room": the limit less the
     *                                  unused contributions previously reported, the room the year's own contributions
     *                                  use
     * @param openingRoom A + R − C (T4040 Chart 3 line 44 less line 45: last year's unused RRSP deduction room, the
     *                    pension adjustment reversals, less the net past service pension adjustment), not floored (the
     *                    unused room "can be positive or negative", s. 146(1); s. 257 floors only the limit), less the
     *                    contributions carried in not yet deducted: the room the year opens with, before its new room,
     *                    so that with newRoom and the year's contributions it adds up to the next year's unused room
     *                    less the contributions carried forward. Where the limit isn't nil it is availableContributionRoom
     *                    less newRoom. No line of the T1-OVP or Schedule 7 states it.
     */
    @Builder(toBuilder = true)
    record DeductionLimit(
            @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"earned income\"", name = "Earned income")
            Money lastYearEarnedIncome,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"RRSP dollar limit\"", name = "RRSP dollar limit")
            Money dollarLimit,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(1) \"RRSP deduction limit\"",
                    name = "RRSP deduction limit")
            Money newRoom,

            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "11",
                    name = "RRSP deduction limit",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(1) \"RRSP deduction limit\"",
                    name = "RRSP deduction limit")
            Money limit,

            @Planner @JsonIgnore Money availableContributionRoom,
            @Planner @JsonIgnore Money openingRoom) {

        public DeductionLimit {
            requireNonNull(lastYearEarnedIncome);
            requireNonNull(dollarLimit);
            requireNonNull(newRoom);
            requireNonNull(limit);
            requireNonNull(availableContributionRoom);
            requireNonNull(openingRoom);
        }
    }

    /** Schedule 7's deduction (s. 146(5), (5.1)). */
    @Builder(toBuilder = true)
    record Deduction(
            // The contributions' parts withdrawn as HBP or LLP eligible amounts less than 90 days after they were
            // paid: not deductible, left out of line 10.
            @Statute(act = Act.INCOME_TAX_ACT, section = "146(5)", name = "Amount of RRSP premiums deductible")
            Money withdrawnWithin90Days,

            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "9",
                    name = "Total repayments under the HBP and the LLP",
                    precision = Precision.CENTS)
            Money repayments,

            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "10",
                    name = "Contributions available to deduct",
                    precision = Precision.CENTS)
            Money contributionsAvailable,

            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "17",
                    name = "The lesser of the limit and the contributions",
                    precision = Precision.CENTS)
            Money deductible,

            @FormLine(form = Form.T1, line = "20800", name = "RRSP deduction", precision = Precision.CENTS)
            @FormLine(form = Form.T1_SCHEDULE_7, line = "20", name = "RRSP deduction", precision = Precision.CENTS)
            Money deduction,

            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "23",
                    name = "Unused contributions available to carry forward to a future year",
                    precision = Precision.CENTS)
            Money carriedForward,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(1) \"unused RRSP deduction room\"",
                    name = "Unused RRSP deduction room")
            Money unusedRoom) {

        public Deduction {
            requireNonNull(withdrawnWithin90Days);
            requireNonNull(repayments);
            requireNonNull(contributionsAvailable);
            requireNonNull(deductible);
            requireNonNull(deduction);
            requireNonNull(carriedForward);
            requireNonNull(unusedRoom);
        }
    }

    /**
     * The T1-OVP: 1% of each month's cumulative excess (s. 204.1(2.1)).
     *
     * @param undeductedPremiumsCarriedForward December's less the year's deduction and an employer's PRPP
     *                                         contributions, never below nil: next year's H (s. 204.2(1.2))
     * @param groupPlanAmountCarriedForward    December's: next year's K (s. 204.2(1.3))
     */
    @Builder(toBuilder = true)
    record ExcessContributions(
            @FormLine(
                    form = Form.T1_OVP,
                    line = "10",
                    name = "$2,000 if 18 or older in the previous year",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.2(1.1)",
                    name = "Cumulative excess amount in respect of RRSPs")
            Money buffer,

            List<ExcessMonth> months,

            @FormLine(
                    form = Form.T1_OVP,
                    line = "4",
                    name = "RRSP excess contributions subject to tax",
                    precision = Precision.CENTS)
            Money subjectToTax,

            @FormLine(
                    form = Form.T1_OVP,
                    line = "6",
                    name = "Tax on RRSP excess contributions",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.1(2.1)",
                    name = "Tax payable by individuals — contributions after 1990")
            Money tax,

            @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.2)", name = "Undeducted RRSP premiums")
            Money undeductedPremiumsCarriedForward,

            @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.3)", name = "Group plan amount")
            Money groupPlanAmountCarriedForward) {

        public ExcessContributions {
            requireNonNull(buffer);
            months = List.copyOf(months);
            requireNonNull(subjectToTax);
            requireNonNull(tax);
            requireNonNull(undeductedPremiumsCarriedForward);
            requireNonNull(groupPlanAmountCarriedForward);
        }
    }

    /**
     * A month of the T1-OVP's chart, as at its end.
     *
     * @param undeductedPremiums the form's running line 6, H + I − J of s. 204.2(1.2), as the form has it: below nil
     *                where what was received by then is more ("if negative, enter the amount in brackets"), before s.
     *                257 makes the Act's amount nil; the excess is the same either way
     * @param allowed the deduction limit before the net PSPA, with the PARs and the buffer (s. 204.2(1.1)(b),
     *                A + B + R + C), before the month's group plan amount (D): T1-OVP's line 11, below nil where the
     *                unused room takes it there; the excess is past (b) as a whole, nil when below nil (s. 257)
     */
    @Builder(toBuilder = true)
    record ExcessMonth(
            YearMonth month,

            @FormLine(
                    form = Form.T1_OVP,
                    line = "Part A line 6",
                    name = "Line 4 minus line 5",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.2)", name = "Undeducted RRSP premiums")
            Money undeductedPremiums,

            @FormLine(
                    form = Form.T1_OVP,
                    line = "Part A line 11",
                    name = "Line 9 plus line 10",
                    precision = Precision.CENTS)
            Money allowed,

            @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.3)", name = "Group plan amount")
            Money groupPlanAmount,

            @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.5)", name = "Transitional amount")
            Money transitionalAmount,

            @FormLine(
                    form = Form.T1_OVP,
                    line = "Part C line 20",
                    name = "Total amount subject to tax for the month",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.2(1.1)",
                    name = "Cumulative excess amount in respect of RRSPs")
            Money excess,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.1(2.1)",
                    name = "Tax payable by individuals — contributions after 1990")
            Money tax) {

        public ExcessMonth {
            requireNonNull(month);
            requireNonNull(undeductedPremiums);
            requireNonNull(allowed);
            requireNonNull(groupPlanAmount);
            requireNonNull(transitionalAmount);
            requireNonNull(excess);
            requireNonNull(tax);
        }
    }

    /**
     * A withdrawal's withholding (Reg. 103(4) and the province's part) and whose income it is.
     *
     * @param income what s. 146(8) includes in the annuitant's income (their line 12900): all of it, unless an eligible
     *               amount or an excluded withdrawal, the part attributed to the spouse included (the owner,
     *               2026-11-13); the spouse includes the part attributed (s. 146(8.3)) and the annuitant deducts it
     *               (s. 146(8.6)(b))
     */
    @Builder(toBuilder = true)
    record WithdrawalResult(
            LocalDate date,

            @FormLine(
                    form = Form.T4RSP,
                    line = "22",
                    name = "Withdrawal and commutation payments",
                    precision = Precision.CENTS)
            Money amount,

            // The part that is an HBP eligible amount (s. 146.01(1)), not income.
            @FormLine(form = Form.T4RSP, line = "27", name = "HBP withdrawal", precision = Precision.CENTS)
            Money homeBuyersPlanAmount,

            // The part that is an LLP eligible amount (s. 146.02(1)), not income.
            @FormLine(form = Form.T4RSP, line = "25", name = "LLP withdrawal", precision = Precision.CENTS)
            Money lifelongLearningPlanAmount,

            @FormLine(form = Form.T4RSP, line = "30", name = "Income tax deducted", precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "104(3)",
                    name = "No withholding on a Home Buyers' Plan withdrawal")
            @Statute(
                    act = Act.INCOME_TAX_REGULATIONS,
                    section = "104.1(1)",
                    name = "No withholding on a Lifelong Learning Plan withdrawal")
            Money withheld,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(8.3)",
                    name = "Spousal or common-law partner plan payments")
            @Statute(act = Act.INCOME_TAX_ACT, section = "146(8.6)", name = "Spouse's income")
            Money attributedToSpouse,

            @FormLine(form = Form.T1, line = "12900", name = "RRSP income", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146(8)", name = "Benefits taxable")
            Money income) {

        public WithdrawalResult {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(homeBuyersPlanAmount);
            requireNonNull(lifelongLearningPlanAmount);
            requireNonNull(withheld);
            requireNonNull(attributedToSpouse);
            requireNonNull(income);
        }
    }

    /**
     * The HBP's year (s. 146.01): what was received, the year's minimum repayment and what was designated (Schedule 7
     * line 24600), what is income (line 12900) and the balance left.
     *
     * @param minimumRepayment s. 146.01(4)'s (A − B − C) / (15 − D), with (4.1) and (4.2): the year's instalment, the
     *                         income where nothing is designated (CRA's "minimum required repayment"); nil outside the
     *                         repayment period
     * @param repaymentYears   s. 146.01(4) D: the years of the repayment period before this one, at most 14
     */
    @Builder(toBuilder = true)
    record HomeBuyersPlanResult(
            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "24700",
                    name = "HBP: Amount from box 27 of all T4RSP slips",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.01(1) \"regular eligible amount\"",
                    name = "Regular eligible amount")
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(1) \"eligible amount\"", name = "Eligible amount")
            Money eligibleAmounts,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(1) \"completion date\"", name = "Completion date")
            @Nullable
            LocalDate completionDate,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(4)", name = "Home Buyers' Plan repayment")
            int repaymentYears,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(4)", name = "Home Buyers' Plan repayment")
            Money minimumRepayment,

            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "24600",
                    name = "Contribution designated as a repayment under the HBP",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(3)", name = "Home Buyers' Plan repayment designation")
            Money designatedRepayment,

            // What s. 146.01(4) includes: the minimum repayment less the designation, never below nil.
            @FormLine(form = Form.T1, line = "12900", name = "RRSP income", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(4)", name = "Home Buyers' Plan repayment")
            Money shortfall,

            // s. 146.01(5): the balance at departure, less what is designated of the 60 days after it.
            @FormLine(form = Form.T1, line = "12900", name = "RRSP income", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(5)", name = "Home Buyers' Plan ceasing to be resident")
            Money departureIncome,

            // s. 146.01(6): the balance immediately before the death, less the year's designation, unless (7).
            @FormLine(form = Form.T1, line = "12900", name = "RRSP income", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(6)", name = "Home Buyers' Plan death")
            Money deathIncome,

            // s. 146.01(7)(b): what the spouse is deemed to receive as an eligible amount at the death.
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.01(7)",
                    name = "Home Buyers' Plan spouse's election at death")
            Money deemedReceivedBySpouse,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(1) \"HBP balance\"", name = "HBP balance")
            Money balanceAtYearEnd) {

        public HomeBuyersPlanResult {
            requireNonNull(eligibleAmounts);
            requireNonNull(minimumRepayment);
            requireNonNull(designatedRepayment);
            requireNonNull(shortfall);
            requireNonNull(departureIncome);
            requireNonNull(deathIncome);
            requireNonNull(deemedReceivedBySpouse);
            requireNonNull(balanceAtYearEnd);
        }
    }

    /**
     * The LLP's year (s. 146.02), as the HBP's: what was received (Schedule 7 line 26300), the repayment period, the
     * year's minimum repayment and what was designated (line 24620), what is income (line 12900) and the balance left.
     *
     * @param minimumRepayment s. 146.02(4)'s (A − B − C) / (10 − D): the year's instalment, the income where nothing
     *                         is designated; nil outside the repayment period
     * @param repaymentYears   s. 146.02(4) D: the years of the repayment period before this one, at most 9
     */
    @Builder(toBuilder = true)
    record LifelongLearningPlanResult(
            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "26300",
                    name = "LLP: Amount from box 25 of all T4RSP slips",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.02(1) \"eligible amount\"",
                    name = "Lifelong Learning Plan withdrawal limits")
            Money eligibleAmounts,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.02(1) \"participation period\"",
                    name = "Participation period")
            @Nullable
            Year participationPeriodStart,

            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "26400",
                    name = "Designate your spouse or common-law partner as the student")
            RrspRequest.@Nullable DesignatedPerson designatedPerson,

            // The first year of the repayment period; empty while it hasn't begun.
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(1) \"repayment period\"", name = "Repayment period")
            @Nullable
            Year repaymentPeriodStart,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(4)", name = "Lifelong Learning Plan repayment")
            int repaymentYears,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(4)", name = "Lifelong Learning Plan repayment")
            Money minimumRepayment,

            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "24620",
                    name = "Contribution designated as a repayment under the LLP",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.02(3)",
                    name = "Lifelong Learning Plan repayment designation")
            Money designatedRepayment,

            @FormLine(form = Form.T1, line = "12900", name = "RRSP income", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(4)", name = "Lifelong Learning Plan repayment")
            Money shortfall,

            @FormLine(form = Form.T1, line = "12900", name = "RRSP income", precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.02(5)",
                    name = "Lifelong Learning Plan ceasing to be resident")
            Money departureIncome,

            @FormLine(form = Form.T1, line = "12900", name = "RRSP income", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(6)", name = "Lifelong Learning Plan death")
            Money deathIncome,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.02(7)",
                    name = "Lifelong Learning Plan spouse's election at death")
            Money deemedReceivedBySpouse,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(1) \"LLP balance\"", name = "LLP balance")
            Money balanceAtYearEnd) {

        public LifelongLearningPlanResult {
            requireNonNull(eligibleAmounts);
            requireNonNull(minimumRepayment);
            requireNonNull(designatedRepayment);
            requireNonNull(shortfall);
            requireNonNull(departureIncome);
            requireNonNull(deathIncome);
            requireNonNull(deemedReceivedBySpouse);
            requireNonNull(balanceAtYearEnd);
        }
    }

    @Builder(toBuilder = true)
    record RrifResult(
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(1)", name = "RRIF minimum amount")
            Money minimumAmount,

            List<RrifPaymentResult> payments) {

        public RrifResult {
            requireNonNull(minimumAmount);
            payments = List.copyOf(payments);
        }
    }

    /**
     * A RRIF payment's part past the fund's minimum amount, withheld on (Reg. 103(4), (6)(d.1)), and whose income it
     * is.
     *
     * @param income what s. 146.3(5) includes in the annuitant's income (line 11500 or 13000, by their age): all of it,
     *               the part attributed to the spouse included (as a withdrawal's, the coordinator, 2026-11-13); the
     *               spouse includes the part attributed (s. 146.3(5.1)) and the annuitant deducts it (s. 146.3(5.4)(b))
     */
    @Builder(toBuilder = true)
    record RrifPaymentResult(
            LocalDate date,

            @FormLine(form = Form.T4RIF, line = "16", name = "Taxable amounts", precision = Precision.CENTS)
            Money amount,

            @FormLine(form = Form.T4RIF, line = "24", name = "Excess amount", precision = Precision.CENTS)
            Money excessAmount,

            @FormLine(form = Form.T4RIF, line = "28", name = "Income tax deducted", precision = Precision.CENTS)
            Money withheld,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.3(5.1)",
                    name = "Spousal or common-law partner fund payments")
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(5.4)", name = "Spouse's income from a fund")
            Money attributedToSpouse,

            @FormLine(
                    form = Form.T1,
                    line = "11500",
                    name = "Other pensions and superannuation",
                    precision = Precision.CENTS)
            @FormLine(form = Form.T1, line = "13000", name = "Other income", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(5)", name = "Benefits taxable")
            Money income) {

        public RrifPaymentResult {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(excessAmount);
            requireNonNull(withheld);
            requireNonNull(attributedToSpouse);
            requireNonNull(income);
        }
    }
}
