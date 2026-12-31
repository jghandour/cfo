package com.jagsits.financial.planning.budget;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.DatedFrequency;
import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.TransferId;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.event.ValidPaymentDates;
import com.jagsits.financial.planning.person.Taxpayer.LifelongLearningPlanAtStart.Student;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.Year;
import java.util.Optional;
import java.util.Set;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** Uses the same scheduling as expenses but is never reduced by survivor factors or age schedules. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidPaymentDates
public class Transfer implements BudgetItem {

    @NotNull
    @NotBlank
    TransferId id;

    @Nullable
    String name;

    @Nullable
    String group;

    @Nullable
    String notes;

    /**
     * Per payment: a fixed amount grown by its growth (inflation by default), the year's TFSA dollar limit spread over
     * the year's payments (the most a TFSA takes in new room each year), the TFSA or RRSP room open on the day (into a
     * TFSA or an RRSP, spread over the year's payments left), all the source can give on the day (its balance: a cash
     * account's above its minimum, an investment account sold whole, a registered plan's after withholding), or what's
     * left of a RRIF's minimum, or a LIF's minimum or maximum, for the year.
     */
    @NotNull
    @Valid
    @AllowedAmountTypes({
        PlanAmount.Fixed.class,
        PlanAmount.TfsaDollarLimit.class,
        PlanAmount.TfsaRoom.class,
        PlanAmount.FhsaRoom.class,
        PlanAmount.CesgMaximum.class,
        PlanAmount.ChildBenefits.class,
        PlanAmount.RrspRoom.class,
        PlanAmount.RrspNewRoom.class,
        PlanAmount.Balance.class,
        PlanAmount.RrifMinimum.class,
        PlanAmount.LifMinimum.class,
        PlanAmount.LifMaximum.class
    })
    @Getter(AccessLevel.NONE)
    @JsonProperty
    PlanAmount amount;

    @NotNull
    @Builder.Default
    @DatedFrequency
    Frequency frequency = Frequency.YEARLY;

    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate starts;

    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate ends;

    @Getter(AccessLevel.NONE)
    @PlanReference(value = PlanReference.Kind.TRANSFER_ACCOUNT, message = "must be an account id")
    @Nullable
    AccountId fromAccountId;

    @NotNull
    @NotBlank
    @PlanReference(value = PlanReference.Kind.TRANSFER_ACCOUNT, message = "must be an account id")
    AccountId toAccountId;

    /**
     * When set, withdraws from the source RRSP tax-free under the Home Buyers' Plan (s. 146.01) or Lifelong Learning
     * Plan (s. 146.02), opening or adding to the holder's participation period and carrying its repayments.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    RrspWithdrawal rrspWithdrawal;

    /**
     * When true, withdraws from the source FHSA tax-free as a qualifying withdrawal to buy or build a first home (ITA
     * s. 146.6(1), T4FHSA box 20). Starts the post-withdrawal maximum participation period countdown (ends Dec 31 of
     * the following year).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.6(1) \"qualifying withdrawal\"", name = "Qualifying withdrawal")
    boolean fhsaQualifyingWithdrawal;

    @JsonIgnore
    public PlanAmount.Payable getAmount() {
        return amount.as(PlanAmount.Payable.class);
    }

    public Optional<RrspWithdrawal> findRrspWithdrawal() {
        return Optional.ofNullable(rrspWithdrawal);
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = RrspWithdrawal.HomeBuyersPlan.class, name = "HOME_BUYERS_PLAN"),
        @JsonSubTypes.Type(value = RrspWithdrawal.LifelongLearningPlan.class, name = "LIFELONG_LEARNING_PLAN")
    })
    public sealed interface RrspWithdrawal permits RrspWithdrawal.HomeBuyersPlan, RrspWithdrawal.LifelongLearningPlan {

        /** Tax-free RRSP withdrawal under the Home Buyers' Plan (ITA s. 146.01, Form T1036). */
        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        final class HomeBuyersPlan implements RrspWithdrawal {

            /** Asked for a specified disabled person (s. 146.01(1) "supplemental eligible amount"). */
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.01(1) \"supplemental eligible amount\"",
                    name = "Supplemental eligible amount")
            @FormLine(form = Form.T1036, line = "Part A question 6a", name = "Specified disabled person")
            boolean specifiedDisabledPerson;

            /**
             * The day the qualifying home is acquired (s. 146.01(1) "regular eligible amount" (c)(i), (d)). Empty:
             * acquired after the withdrawal and before the completion date.
             */
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.01(1) \"regular eligible amount\"",
                    name = "Regular eligible amount")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            LocalDate qualifyingHomeAcquired;

            public Optional<LocalDate> findQualifyingHomeAcquired() {
                return Optional.ofNullable(qualifyingHomeAcquired);
            }
        }

        /** Tax-free RRSP withdrawal under the Lifelong Learning Plan (ITA s. 146.02, Form RC96). */
        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        final class LifelongLearningPlan implements RrspWithdrawal {

            /** The student the withdrawals are for: you, or your spouse (Schedule 7 line 26400). */
            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "26400",
                    name = "Designate your spouse or common-law partner as the student")
            @NotNull
            @Builder.Default
            Student student = Student.INDIVIDUAL;

            /**
             * Additional years of the participation period (beyond the withdrawal years) in which the student is a
             * qualifying student for at least three months (s. 146.02(1) "repayment period").
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(1) \"repayment period\"", name = "Repayment period")
            @Builder.Default
            Set<@NotNull Year> qualifyingStudentYears = Set.of();
        }
    }

    // Validation reads the amount as the request gives it: any type, or none yet (@NotNull reports it).
    @SuppressWarnings("OptionalOfNullableMisuse")
    public Optional<PlanAmount> findGivenAmount() {
        return Optional.ofNullable(amount);
    }

    @Override
    public Optional<AccountId> findFromAccountId() {
        return Optional.ofNullable(fromAccountId);
    }

    @Override
    public Optional<PlanDate> findStarts() {
        return Optional.ofNullable(starts);
    }

    @Override
    public Optional<PlanDate> findEnds() {
        return Optional.ofNullable(ends);
    }

    // The budget summary reads transfers as the page has them, unvalidated: the amount may be missing.
    @SuppressWarnings("OptionalOfNullableMisuse")
    @Override
    public Optional<Money> findFixedAmount() {
        return Optional.ofNullable(amount).flatMap(PlanAmount::findValue);
    }
}
