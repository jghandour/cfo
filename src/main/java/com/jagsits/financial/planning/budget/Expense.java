package com.jagsits.financial.planning.budget;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.event.ValidPaymentDates;
import com.jagsits.financial.planning.flow.TaxCharacter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Money that leaves the plan. A fixed amount's year = amount × payments in that year × inflation index × schedule
 * factor (× survivor factor once one of a couple has died, except SINGLE). A balance expense spends all its source
 * account can give on each payment date (never scaled by survivor factor or age schedule).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidPaymentDates
@ValidCarryingCharge
@ValidExpenseCredit
public class Expense implements BudgetItem {

    @NotNull
    @NotBlank
    ExpenseId id;

    @Nullable
    String name;

    @Nullable
    String group;

    @Nullable
    String notes;

    /**
     * Per payment, a fixed amount grown by its growth (inflation by default; NONE for a fixed nominal amount, e.g. a
     * mortgage payment; its own RATE, e.g. healthcare at 4%), or all the source account can give on the payment date
     * (its balance: a cash account's above its minimum, investments sold whole, a registered plan's after withholding).
     */
    @NotNull
    @Valid
    @AllowedAmountTypes({PlanAmount.Fixed.class, PlanAmount.Balance.class})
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
    @Nullable
    AccountId fromAccountId;

    /**
     * The credit paying it is claimed for, at most one: a medical expense (the medical expense tax credit), a gift to a
     * registered charity (the donation credit), or the rent or property tax of the household's principal residence (the
     * province's credits on its cost, the year after). Empty: none.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Credit credit;

    /**
     * Whether a donation is made in-kind from publicly traded securities held in a non-registered account (ITA s.
     * 38(a.1)): positive capital gains are taxed at 0% regular inclusion (30% for AMT on Form T691, and 100% into a
     * corporation's capital dividend account), while full fair market value is claimed as a donation.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "38(a.1)",
            name = "Taxable capital gain on gift of qualifying securities")
    boolean inKind;

    /**
     * The non-registered account it's a carrying charge for (interest on money borrowed to invest in it, its investment
     * counsel fees): deducted by the account's holders, by their shares (T1 line 22100). Empty: not one.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @PlanReference(value = PlanReference.Kind.ACCOUNT, message = "must be an account id")
    @Nullable
    AccountId carryingChargeFor;

    /**
     * A donation's donor, a person in the plan: what they give after separating from their spouse, or in a year they
     * have no spouse while another of the plan's people files a return, only their return claims (ITA s. 118.1(1)
     * "total charitable gifts" (c)(i)(A)), and what they give in the year of their death those
     * their final return may carry back to the year before ((c)(i)(B)). Empty: the household's, the couple's pool (a
     * survivor's to claim), or a single person's own; required where the plan's two taxpayers may not be spouses on a
     * day it's given.
     */
    @PlanReference(value = PlanReference.Kind.TAXPAYER, message = "must be a person id")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonId donor;

    /**
     * Who a medical expense (ITA s. 118.2), child care expense (s. 63), or post-secondary school cost is for: required
     * on MEDICAL_EXPENSE (a taxpayer or dependant), CHILD_CARE (a child dependant), and schoolCost (a child dependant),
     * absent otherwise.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonId forPersonId;

    /**
     * Whether this is a post-secondary school cost for forPersonId: funded first from the student's RESP (EAPs before
     * contributions) while they are enrolled in school, with any remainder paid from the household.
     */
    boolean schoolCost;

    /**
     * The kind of medical expense for attendant care, nursing home, and s. 118.3(1)(c) disability interaction.
     */
    @NotNull
    @Builder.Default
    MedicalExpenseKind medicalKind = MedicalExpenseKind.OTHER;

    /**
     * Whether an OTHER medical expense is for care or supervision of a child under 18 (ITA s. 118.3(1)
     * C(a)(ii)(A)).
     */
    boolean careOrSupervision;

    /**
     * A corporation in the plan that pays this expense, or its share of it, to its closing (or an earlier estate's
     * wind-up of it); the household pays the rest. Empty: the household pays it all.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PaidBy paidBy;

    /**
     * A sole proprietorship in the plan whose business part of this household expense is deducted on Form T2125
     * (ITA ss. 18(1)(a), 18(12), 67.1), until the business closes; the household still pays the expense in full.
     * Empty: none.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    BusinessPart businessPart;

    /**
     * Overrides budget.survivorFactor for this expense, e.g. travel 0.5, housing 1. Ignored for SINGLE. Empty: the
     * budget's (BudgetNormalizer).
     */
    @DecimalMin("0")
    @DecimalMax("1")
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Factor survivorFactor;

    public Optional<Credit> findCredit() {
        return Optional.ofNullable(credit);
    }

    public Optional<PersonId> findDonor() {
        return Optional.ofNullable(donor);
    }

    public Optional<PersonId> findForPersonId() {
        return Optional.ofNullable(forPersonId);
    }

    TaxCharacter taxCharacter() {
        return Optional.ofNullable(credit).map(Credit::character).orElse(TaxCharacter.NON_TAXABLE);
    }

    @RequiredArgsConstructor
    public enum Credit {
        MEDICAL_EXPENSE(TaxCharacter.MEDICAL_EXPENSE),
        DONATION(TaxCharacter.DONATION),
        CHILD_CARE(TaxCharacter.CHILD_CARE_EXPENSE),
        RENT(TaxCharacter.PRINCIPAL_RESIDENCE_RENT),
        PROPERTY_TAX(TaxCharacter.PRINCIPAL_RESIDENCE_PROPERTY_TAX);

        private final TaxCharacter character;

        TaxCharacter character() {
            return character;
        }
    }

    public Optional<AccountId> findCarryingChargeFor() {
        return Optional.ofNullable(carryingChargeFor);
    }

    public Optional<PaidBy> findPaidBy() {
        return Optional.ofNullable(paidBy);
    }

    public Optional<BusinessPart> findBusinessPart() {
        return Optional.ofNullable(businessPart);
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

    // Validation reads the amount as the request gives it: any type, or none yet (@NotNull reports it).
    @SuppressWarnings("OptionalOfNullableMisuse")
    public Optional<PlanAmount> findGivenAmount() {
        return Optional.ofNullable(amount);
    }

    // The budget summary reads expenses as the page has them, unvalidated: the amount may be missing.
    @Override
    @SuppressWarnings("OptionalOfNullableMisuse")
    public Optional<Money> findFixedAmount() {
        return Optional.ofNullable(amount).flatMap(PlanAmount::findValue);
    }

    @JsonIgnore
    public PlanAmount.Payable getAmount() {
        return amount.as(PlanAmount.Payable.class);
    }

    Optional<Factor> findSurvivorFactor() {
        return Optional.ofNullable(survivorFactor);
    }

    @JsonIgnore
    public Factor getSurvivorFactor() {
        return findSurvivorFactor().orElseThrow(() -> new IllegalStateException("Expense " + id + " isn't normalized"));
    }

    /**
     * Scales payments by the age-basis person's age. Empty means factor 1; ages not covered get factor 0.
     */
    @NonOverlappingSegments
    @Builder.Default
    List<@Valid ScheduleSegment> schedule = List.of();

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PaidBy {

        @NotNull
        @NotBlank
        @PlanReference(value = PlanReference.Kind.CORPORATION, message = "must be a corporation id")
        CorporationId corporationId;

        /**
         * Of the expense, e.g. a phone used partly for the business.
         */
        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        @Builder.Default
        @Given
        Rate share = Rate.ONE;

        /**
         * Paid by the corporation on each date (default), or by the household and reimbursed through a shareholder
         * loan.
         */
        @NotNull
        @Builder.Default
        PaidByMethod method = PaidByMethod.DIRECT;

        @NotNull
        @Builder.Default
        ExpenseCategory category = ExpenseCategory.GENERAL;

        /**
         * Empty: on each payment's date, its business income while its business runs, else its investment income.
         */
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        DeductibleFrom deductibleFrom;

        /**
         * The person it benefits personally (e.g. a phone or subscriptions with no business use): the corporation's
         * share is a taxable benefit, ordinary income to them, and its category doesn't apply.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PersonId taxableBenefitToId;

        /**
         * A taxable benefit's kind. An employee's is deducted like pay (s. 67.1(2)(d) for meals too), with CPP on it in
         * a year they're paid a salary (it comes off that pay; EI doesn't, the benefit being non-cash); a shareholder's
         * isn't deductible (s. 15(1)). Empty: an employee's when the corporation pays them a salary, else a
         * shareholder's (BudgetNormalizer).
         */
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        BenefitType taxableBenefitAs;

        public Optional<DeductibleFrom> findDeductibleFrom() {
            return Optional.ofNullable(deductibleFrom);
        }

        public Optional<PersonId> findTaxableBenefitTo() {
            return Optional.ofNullable(taxableBenefitToId);
        }

        public Optional<BenefitType> findTaxableBenefitAs() {
            return Optional.ofNullable(taxableBenefitAs);
        }

        @JsonIgnore
        public boolean isEmployeeBenefit() {
            return findTaxableBenefitTo().isPresent()
                    && findTaxableBenefitAs()
                                    .orElseThrow(
                                            () -> new IllegalStateException("A taxable benefit's kind isn't filled in"))
                            == BenefitType.EMPLOYEE;
        }

        /**
         * What its share is to the corporation for tax (a gift to a charity aside), once normalized, deducted from its
         * own income or, when it names none, {@code otherwise}.
         */
        public TaxCharacter corporateCharacter(DeductibleFrom otherwise) {
            var from = findDeductibleFrom().orElse(otherwise);
            if (findTaxableBenefitTo().isEmpty()) {
                return TaxCharacter.businessExpense(category, from);
            }
            return isEmployeeBenefit()
                    ? TaxCharacter.businessExpense(ExpenseCategory.GENERAL, from)
                    : TaxCharacter.NON_TAXABLE;
        }

        public enum BenefitType {
            EMPLOYEE,
            SHAREHOLDER
        }
    }

    /**
     * The part of a household expense incurred for a sole proprietorship in the plan (Form T2125, ITA ss. 18(1)(a),
     * 18(12), 67.1): applies only to payments between the business's start day and closing day inclusive.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class BusinessPart {

        @NotNull
        @NotBlank
        @PlanReference(value = PlanReference.Kind.BUSINESS, message = "must be a business id")
        BusinessId businessId;

        /** Share of the expense attributable to the business (must be greater than 0 and at most 1). */
        @NotNull
        @DecimalMin(value = "0", inclusive = false)
        @DecimalMax("1")
        @Builder.Default
        @Given
        Rate share = Rate.ONE;

        /** Expense category for T2125 deductibility (meals at s. 67.1 share; others on line 9270). */
        @NotNull
        @Builder.Default
        ExpenseCategory category = ExpenseCategory.GENERAL;

        /**
         * Whether this is a business-use-of-home expense meeting ITA s. 18(12)(a)(i) or (ii), routed to T2125 Part 7
         * (line 9945) and capped at business income before it with excess carried forward (s. 18(12)(b), (c)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "18(12)", name = "Work space in home")
        boolean workSpaceInHome;
    }
}
