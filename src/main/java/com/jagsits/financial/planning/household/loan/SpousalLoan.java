package com.jagsits.financial.planning.household.loan;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Named;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A direct prescribed-rate loan from one spouse or common-law partner to the other for investment (ITA s. 74.5(2)):
 * when the interest rate is at least the lesser of the prescribed rate on {@code date} and a commercial arm's-length
 * rate, and interest for each year is paid on or before 30 days after year-end, investment income and capital gains on
 * the lent funds (and substituted property) remain taxed in the borrower's hands rather than attributing back to the
 * lender under ss. 74.1(1) and 74.2(1), the lender includes the interest under s. 12(1)(c), and the borrower deducts
 * it as carrying charges under s. 20(1)(c)(i).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class SpousalLoan implements Named<SpousalLoanId> {

    @NotNull
    @NotBlank
    SpousalLoanId id;

    @Nullable
    String name;

    /** The spouse or common-law partner lending the funds. */
    @NotNull
    @NotBlank
    PersonId lenderId;

    /** The spouse or common-law partner borrowing and investing the funds. */
    @NotNull
    @NotBlank
    PersonId borrowerId;

    /**
     * When the loan was made: fixes the prescribed rate in effect (Reg. 4301(c); s. 74.5(2)(a)(i)). Earlier than the
     * plan's start means an existing loan entering with amount already invested in toAccountId.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)(i)", name = "Prescribed rate")
    @NotNull
    LocalDate date;

    /** Principal lent on the loan date (or remaining outstanding at the plan's start if earlier than startDate). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)", name = "Loans for value")
    @NotNull
    @Positive
    Money amount;

    /**
     * Account from which principal is drawn when the loan date is on or after startDate. Left out, the household's
     * cash-flow account; ignored when earlier than startDate.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    AccountId fromAccountId;

    public Optional<AccountId> findFromAccountId() {
        return Optional.ofNullable(fromAccountId);
    }

    /** The borrower's solely-owned non-cash-flow taxable account holding the borrowed funds. */
    @NotNull
    @NotBlank
    AccountId toAccountId;

    /** Account from which annual interest is paid on December 31; left out, the cash-flow account. */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    AccountId interestFromAccountId;

    public Optional<AccountId> findInterestFromAccountId() {
        return Optional.ofNullable(interestFromAccountId);
    }

    /** Account into which annual interest and principal repayments are deposited; left out, the cash-flow account. */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    AccountId lenderToAccountId;

    public Optional<AccountId> findLenderToAccountId() {
        return Optional.ofNullable(lenderToAccountId);
    }

    /** Simple annual interest rate charged on the loan. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)", name = "Rate of interest")
    @NotNull
    @DecimalMin("0")
    @DecimalMax("1")
    Rate interestRate;

    /**
     * Whether interestRate was an arm's-length commercial rate when the loan was made (s. 74.5(2)(a)(ii)): qualifies even
     * below the prescribed rate, provided annual interest is paid on time.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(a)(ii)", name = "Arm's length rate")
    boolean interestAtArmsLength;

    /**
     * Whether each year's interest is paid on time (settled on December 31 within s. 74.5(2)(b)'s 30 days). False: none
     * is paid, no interest is included or deducted, and income and gains attribute to the lender.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(b)", name = "Interest paid within 30 days")
    @Builder.Default
    boolean interestPaid = true;

    /**
     * Specific taxation years in which interest is missed (including years before startDate): permanently disqualifies
     * s. 74.5(2) for each named year and every later year under s. 74.5(2)(c).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(2)(c)", name = "Preceding years' interest paid within 30 days")
    @Builder.Default
    Set<@NotNull Year> missedInterestYears = Set.of();

    /** Scheduled principal repayments during the plan. */
    @Builder.Default
    List<@NotNull @Valid Repayment> repayments = List.of();

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Repayment {

        @NotNull
        LocalDate date;

        @NotNull
        @Positive
        @Given
        Money amount;

        /** Account from which principal is repaid; left out, the cash-flow account. */
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        AccountId fromAccountId;

        public Optional<AccountId> findFromAccountId() {
            return Optional.ofNullable(fromAccountId);
        }
    }
}
