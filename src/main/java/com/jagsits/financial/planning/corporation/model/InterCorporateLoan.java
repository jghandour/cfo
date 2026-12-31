package com.jagsits.financial.planning.corporation.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DeductibleFrom;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Named;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A loan from one of the plan's corporations to another (ITA ss. 12(1)(c), 12(3), 20(1)(c)(i), 129(6)): the lender
 * accrues annual simple interest into income (deemed active business income where the associated borrower deducts it
 * from an active business), the borrower deducts it when interestDeductible is set, and the group's Schedule 33 lines
 * 402 and 108 move by the principal.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class InterCorporateLoan implements Named<InterCorporateLoanId> {

    @NotNull
    @NotBlank
    InterCorporateLoanId id;

    @Nullable
    String name;

    @NotNull
    @NotBlank
    CorporationId lenderId;

    @NotNull
    @NotBlank
    CorporationId borrowerId;

    /** What it lends: owed at the start (no date) or lent on the date, from its cash into the borrower's. */
    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid Advance> advances = List.of();

    /** Scheduled principal repayments, from the borrower's cash into the lender's; unpaid principal stays owed until closing. */
    @Builder.Default
    List<@NotNull @Valid Repayment> repayments = List.of();

    /** Simple annual interest on each day's principal, settled each December 31 (0 allowed). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(c)(i)", name = "Interest")
    @NotNull
    @DecimalMin("0")
    @DecimalMax("1")
    Rate interestRate;

    /** Whether the borrower uses the borrowed money to earn income from a business or property (ITA s. 20(1)(c)(i)). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(c)(i)", name = "Interest")
    boolean interestDeductible;

    /** Income the deductible interest comes off; left out, business income while its business runs, else investment. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    DeductibleFrom deductibleFrom;

    public Optional<DeductibleFrom> findDeductibleFrom() {
        return Optional.ofNullable(deductibleFrom);
    }

    /**
     * Interest accrued before the start and unpaid on it, owing then: the lender's income and the borrower's deduction
     * of the taxation year it accrued in (ITA s. 12(3), 20(1)(c)), never again when paid.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "12(3)", name = "Interest income")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money interestOwingAtStart = Money.ZERO;

    @SuppressWarnings("ConstantValue")
    public Money openingPrincipal() {
        if (advances == null) {
            return Money.ZERO;
        }
        return advances.stream()
                .filter(a -> a != null && a.getAmount() != null && a.findDate().isEmpty())
                .map(Advance::getAmount)
                .collect(Money.summing());
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Advance {

        /** Empty: owed at the plan's start; otherwise lent on the date after it. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @Given
        Money amount;

        public Optional<LocalDate> findDate() {
            return Optional.ofNullable(date);
        }

        public boolean lentBy(LocalDate day) {
            return date == null || !date.isAfter(day);
        }
    }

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
    }
}
