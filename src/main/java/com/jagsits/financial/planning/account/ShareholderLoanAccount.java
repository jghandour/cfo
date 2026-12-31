package com.jagsits.financial.planning.account;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.common.Assumptions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/**
 * What it owes a shareholder ("due to shareholder", a liability), such as expenses they paid personally and billed to
 * it. Scheduled: each year end's credit is repaid in full, tax-free, from its cash to the shareholder's chequing
 * account afterMonths later. On demand: repaid only when the household's funding order draws it (a tax-free source).
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class ShareholderLoanAccount extends Account {

    @NotNull
    PersonId shareholderId;

    /** On the start date (the last balance sheet's); never below zero. */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_ACT, section = "15(2)", name = "Shareholder debt")
    Money balance = Money.ZERO;

    @NotNull
    @Valid
    @Builder.Default
    Repayment repayment = Repayment.Scheduled.builder().build();

    /**
     * Whether one of the main purposes of the loan may reasonably be considered to be to reduce the shareholder's
     * income and to benefit a designated person in respect of them (ITA s. 74.4(2)), a question of fact the plan takes
     * as given: then the corporate attribution rule deems them interest at the prescribed rate on what it owes.
     */
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.4(2)", name = "Transfers and loans to corporations")
    boolean mainPurposeToBenefitDesignatedPerson = false;

    @Getter
    @FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
    @EqualsAndHashCode
    @ToString
    @SuperBuilder(toBuilder = true)
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = Repayment.Scheduled.class, name = "SCHEDULED"),
        @JsonSubTypes.Type(value = Repayment.OnDemand.class, name = "ON_DEMAND")
    })
    public abstract static class Repayment {

        public abstract RepaymentBuilder<?, ?> toBuilder();

        public abstract boolean onDemand();

        /**
         * When it repays what it owes at a year end of its corporation's ({@code yearEnd}, the last day of one of its
         * taxation years, on which the loan's ledger is credited); the opening balance's year end is the one before
         * the start, and a day before the start is moved to the start. Empty: on demand.
         */
        public abstract Optional<LocalDate> findDate(LocalDate yearEnd, LocalDate start);

        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static class Scheduled extends Repayment {

            /**
             * Months after the corporation's year end it repays, at that month's end; 0: on it.
             */
            @Min(0)
            @Max(60)
            @Builder.Default
            int afterMonths = 6;

            @Override
            public boolean onDemand() {
                return false;
            }

            @Override
            public Optional<LocalDate> findDate(LocalDate yearEnd, LocalDate start) {
                LocalDate date = afterMonths == 0
                        ? yearEnd
                        : YearMonth.from(yearEnd).plusMonths(afterMonths).atEndOfMonth();
                return Optional.of(date.isBefore(start) ? start : date);
            }
        }

        @EqualsAndHashCode(callSuper = true)
        @ToString(callSuper = true)
        @SuperBuilder(toBuilder = true)
        @Jacksonized
        public static class OnDemand extends Repayment {

            @Override
            public boolean onDemand() {
                return true;
            }

            @Override
            public Optional<LocalDate> findDate(LocalDate yearEnd, LocalDate start) {
                return Optional.empty();
            }
        }
    }

    @Override
    public AccountType getType() {
        return AccountType.SHAREHOLDER_LOAN;
    }

    @Override
    public Optional<Rate> findAssumedReturn(Assumptions assumptions) {
        return Optional.empty();
    }

    @Override
    public boolean heldByCorporations() {
        return true;
    }

    @Override
    public boolean isAsset() {
        return false;
    }

    @Override
    public Money openingValue() {
        return getBalance().negate();
    }
}
