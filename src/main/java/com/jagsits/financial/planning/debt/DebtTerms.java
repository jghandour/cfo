package com.jagsits.financial.planning.debt;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DatedFrequency;
import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Named;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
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
 * What a household's debt ({@link Debt}) and a corporation's ({@link CorporateDebt}) share: a line of credit, a
 * portfolio line of credit, a HELOC or a loan, its balance, rate and payment schedule (one {@code projectSchedule}
 * works both out), whether its interest is deductible, and the account pledged for it.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
public abstract sealed class DebtTerms implements Named<DebtId> permits Debt, CorporateDebt {

    @NotNull
    @NotBlank
    DebtId id;

    String name;

    @NotNull
    @Builder.Default
    Debt.Type type = Debt.Type.LOAN;

    @NotNull
    @PositiveOrZero
    @Given
    Money balance;

    /** Fixed annual interest rate; mutually exclusive with primeSpreadRate. */
    @PositiveOrZero
    @Given
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Rate interestRate;

    /**
     * Spread added to assumptions.primeRate (may be negative, e.g. -0.005 for prime minus 0.50%); effective rate is
     * floored at zero. Mutually exclusive with interestRate.
     */
    @DecimalMin("-0.5")
    @DecimalMax("0.5")
    @Given
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Rate primeSpreadRate;

    /** Hard dollar cap on a revolving facility's balance (optional when an LTV cap governs a PLOC or HELOC). */
    @PositiveOrZero
    @Given
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money creditLimit;

    /** Maximum borrowing loan-to-value ratio against the pledged account (PLOC) or property (HELOC). */
    @DecimalMin(value = "0", inclusive = false)
    @DecimalMax("1.0")
    @Given
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Rate maxLtvRate;

    /**
     * Margin-call loan-to-value ratio on a PLOC (defaults to maxLtvRate when omitted): exceeding this triggers a cure
     * from cash first, then forced liquidation of the pledged account back to this LTV.
     */
    @DecimalMin(value = "0", inclusive = false)
    @DecimalMax("1.0")
    @Given
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Rate maintenanceLtvRate;

    /**
     * Combined loan-to-value cap on a HELOC including other debts secured on the same property (OSFI B-20 default
     * 80%).
     */
    @DecimalMin(value = "0", inclusive = false)
    @DecimalMax("1.0")
    @Given
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Rate combinedMaxLtvRate;

    /**
     * When true on a revolving facility, monthly interest is capitalized onto the balance (up to borrowing room)
     * instead of paid from cash.
     */
    boolean capitalizeInterest;

    /**
     * Scheduled payment per period. Empty: interest-only (each payment covers the period's accrued interest and the
     * principal stays unchanged).
     */
    @PositiveOrZero
    @Given
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money payment;

    @NotNull
    @Builder.Default
    @DatedFrequency
    Frequency frequency = Frequency.MONTHLY;

    /**
     * Whether interest on the borrowed money is deductible under ITA s. 20(1)(c)(i) (borrowed to earn income from a
     * business or property).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(c)(i)", name = "Interest")
    boolean interestDeductible;

    /**
     * Investment account pledged as collateral (e.g. a portfolio line of credit): a non-registered account or, for a
     * household debt, a TFSA (ITA s. 146.2(4)). Does not reduce probate value (only real property encumbrances reduce
     * probate). Empty: unsecured by an account.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    AccountId securedByAccountId;

    /**
     * Interest compounding convention for a mortgage (Interest Act s. 6). Left out on a MORTGAGE, defaults to
     * SEMI_ANNUAL (Canadian fixed-rate practice).
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Compounding compounding;

    /**
     * Amortization period in years for a mortgage; when payment is left out, the blended payment is computed from
     * balance, interestRate, compounding, and amortizationYears.
     */
    @Positive
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Integer amortizationYears;

    /** When the principal is advanced; left out, owing before the plan's start. */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PlanDate advanced;

    /** Scheduled rate renewals; at each date the rate updates and the amortized payment recalculates over what remains. */
    @NotNull
    @Builder.Default
    List<@Valid Renewal> renewals = List.of();

    /** Annual lump-sum principal prepayment applied on each anniversary of the schedule start. */
    @NotNull
    @PositiveOrZero
    @Given
    @Builder.Default
    Money annualPrepayment = Money.ZERO;

    /**
     * Real property this debt is registered against (e.g. a mortgage or HELOC): reduces the property's probate value at
     * death as an encumbrance. Required for MORTGAGE; empty for unsecured debt.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @PlanReference(value = PlanReference.Kind.PROPERTY, message = "must be a property id")
    @Nullable
    PropertyId securedByPropertyId;

    /**
     * Real property acquired with the borrowed money (ITA s. 20(1)(c)(i) use test); cannot be set beside
     * interestDeductible.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @PlanReference(value = PlanReference.Kind.PROPERTY, message = "must be a property id")
    @Nullable
    PropertyId borrowedToAcquirePropertyId;

    public Optional<Rate> findInterestRate() {
        return Optional.ofNullable(interestRate);
    }

    public Optional<Rate> findPrimeSpreadRate() {
        return Optional.ofNullable(primeSpreadRate);
    }

    public Rate effectiveRate(@Nullable Rate primeRate) {
        if (interestRate != null) {
            return interestRate;
        }
        if (primeSpreadRate != null && primeRate != null) {
            Rate combined = primeRate.plus(primeSpreadRate);
            return combined.isNegative() ? Rate.ZERO : combined;
        }
        throw new IllegalStateException("Debt " + id + " has neither interestRate nor primeSpreadRate with primeRate");
    }

    public Optional<Money> findCreditLimit() {
        return Optional.ofNullable(creditLimit);
    }

    public Optional<Rate> findMaxLtvRate() {
        return Optional.ofNullable(maxLtvRate);
    }

    public Optional<Rate> findMaintenanceLtvRate() {
        return Optional.ofNullable(maintenanceLtvRate);
    }

    public Optional<Rate> findCombinedMaxLtvRate() {
        return Optional.ofNullable(combinedMaxLtvRate);
    }

    public Optional<PropertyId> findSecuredByPropertyId() {
        return Optional.ofNullable(securedByPropertyId);
    }

    public Optional<PropertyId> findBorrowedToAcquirePropertyId() {
        return Optional.ofNullable(borrowedToAcquirePropertyId);
    }

    public Optional<Money> findPayment() {
        return Optional.ofNullable(payment);
    }

    public Optional<AccountId> findSecuredByAccountId() {
        return Optional.ofNullable(securedByAccountId);
    }

    public Optional<Compounding> findCompounding() {
        return Optional.ofNullable(compounding);
    }

    public Optional<Integer> findAmortizationYears() {
        return Optional.ofNullable(amortizationYears);
    }

    public Optional<PlanDate> findAdvanced() {
        return Optional.ofNullable(advanced);
    }

    public enum Compounding {
        SEMI_ANNUAL,
        MONTHLY
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Renewal {

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @Given
        Rate interestRate;
    }
}
