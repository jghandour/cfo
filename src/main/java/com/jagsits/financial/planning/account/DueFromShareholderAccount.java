package com.jagsits.financial.planning.account;

import static java.time.temporal.ChronoUnit.DAYS;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AdvanceId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.common.Assumptions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * What a shareholder or a person connected with one (ITA s. 15(2)(b), (2.1), s. 80.4(2)(b), (8)) owes it (GIFI 1301,
 * "Due from individual shareholder(s)"), interest-free but for the interest they pay: lent before the start, or during
 * the plan on the dates given, paid from its cash into their chequing account (else the cash-flow account). Repaid in
 * cash from their chequing account (else the cash-flow account) on the dates given, each to the advance it names, else
 * the oldest first (CRA Folio S3-F1-C1 ¶1.81); what's still owed at their death, or when the corporation closes, is
 * repaid that day.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class DueFromShareholderAccount extends Account {

    @NotNull
    PersonId shareholderId;

    /**
     * What they owe on the start date, by the year each part was lent, and what they borrow after it, each on its date:
     * a part's window to be repaid without being income closes a year after the end of the corporation's taxation year
     * in which it was lent (ITA s. 15(2.6)).
     */
    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid Advance> advances = List.of();

    @Builder.Default
    List<@NotNull @Valid Repayment> repayments = List.of();

    /**
     * Interest they pay on what's owed that isn't income (ITA s. 80.4(2)(e)(i)), from their chequing account (else the
     * cash-flow account) into its cash: its interest income.
     */
    @Builder.Default
    List<@NotNull @Valid InterestPaid> interestPaid = List.of();

    /** The plan's start (CorporationNormalizer), not entered: what's owed on it is read against it. */
    @JsonIgnore
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate start;

    /**
     * The last day of the corporation's last taxation year ended before the start (CorporationNormalizer), not
     * entered: the interest that accrued to it by then was its income in that year's return (s. 12(3)).
     */
    @JsonIgnore
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate lastYearEnd;

    /** Interest for {@code year}, paid on {@code date}: it reduces that year's benefit where paid by 30 days after its end. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class InterestPaid {

        /** The year the interest is for. */
        @NotNull
        Year year;

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "80.4(2)", name = "Loans to shareholders")
        Money amount;

        /**
         * What of it the corporation has included in its income by {@code yearEnd}, the end of one of its taxation
         * years: s. 12(3) includes interest "that accrues to it to the end of the year, or becomes receivable or is
         * received by it before the end of the year", so all of it where paid by then, else what accrued to then, the
         * interest for a year accruing evenly over its days, rounded at the cent.
         */
        public Money includedBy(LocalDate yearEnd) {
            var over = TaxYear.calendar(year);
            if (!date.isAfter(yearEnd) || !yearEnd.isBefore(over.end())) {
                return amount;
            }
            if (yearEnd.isBefore(over.start())) {
                return Money.ZERO;
            }
            return amount.times(Ratio.of(DAYS.between(over.start(), yearEnd) + 1, over.days()));
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Advance {

        /** What a repayment that's for it names it by (as its advanceId); unique among the account's. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @NotBlank
        @Nullable
        AdvanceId id;

        /** The year it was lent: its date's, where it has one. */
        @NotNull
        Year year;

        /** The day it's lent, after the start, in its year; none where it's owed at the start. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2)", name = "Shareholder debt")
        Money amount;

        /**
         * Lent as part of a series of loans and repayments, replacing an earlier repayment (to repay what funded it):
         * paid to them, but adding nothing for ITA s. 15(2) in CRA's view (Folio S3-F1-C1 Example 7: the debt runs
         * on); a debt of its own for the interest benefit (s. 80.4(2)), which a repayment may name.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.6)", name = "Repayment within one year")
        boolean partOfASeries;

        public Optional<LocalDate> findDate() {
            return Optional.ofNullable(date);
        }

        public Optional<AdvanceId> findId() {
            return Optional.ofNullable(id);
        }

        /** Whether it's owed at the end of {@code day}: lent by then, or owed at the start. */
        public boolean lentBy(LocalDate day) {
            return date == null || !date.isAfter(day);
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Repayment {

        @NotNull
        LocalDate date;

        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(j)", name = "Shareholder's loan repaid")
        Money amount;

        /**
         * Made as part of a series of loans or other transactions and repayments (sourced from a later borrowing from
         * it): paid, but it doesn't count within the window (ITA s. 15(2.6)) nor is it deducted (s. 20(1)(j)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.6)", name = "Repayment within one year")
        boolean partOfASeries;

        /**
         * The dividend or salary of the borrower's, paid by this corporation on the repayment's day, that it's set off
         * against: the income paid in full and taxed so, the repayment taken from the account it's paid into that day
         * rather than from their chequing account. Never part of a series (CRA Folio S3-F1-C1 ¶1.86).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.6)", name = "Repayment within one year")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        IncomeId setOffAgainst;

        public Optional<IncomeId> findSetOffAgainst() {
            return Optional.ofNullable(setOffAgainst);
        }

        /**
         * The advance it's for, lent by its day, where the facts show it (CRA Folio S3-F1-C1 ¶1.81: "unless the facts
         * clearly indicate otherwise"): it repays that one first, what's beyond its balance the others, the oldest
         * first; none, the oldest first.
         */
        @FormLine(form = Form.CRA_FOLIO_S3_F1_C1, line = "1.81", name = "Repayments applied first-in, first-out")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @NotBlank
        @Nullable
        AdvanceId advanceId;

        public Optional<AdvanceId> findAdvanceId() {
            return Optional.ofNullable(advanceId);
        }
    }

    /**
     * Whether, by some repayment's day, more is repaid than was lent by then (an advance lent that day included), a
     * series' repayments and borrowings left out: the excess would repay no debt of the person's. Validation reads it
     * once every advance and repayment has its date and amount.
     */
    public boolean repaysMoreThanLent() {
        var repaid = repayments.stream().filter(r -> !r.isPartOfASeries()).toList();
        var lent = advances.stream().filter(a -> !a.isPartOfASeries()).toList();
        return repaid.stream()
                .map(Repayment::getDate)
                .anyMatch(day -> repaid.stream()
                        .filter(r -> !r.getDate().isAfter(day))
                        .map(Repayment::getAmount)
                        .collect(Money.summing())
                        .minus(lent.stream()
                                .filter(a -> a.lentBy(day))
                                .map(Advance::getAmount)
                                .collect(Money.summing()))
                        .isPositive());
    }

    /**
     * What's lent and owed on the start date: the advances lent during the plan are owed from their dates. With the
     * interest owed then, {@link #openingValue}.
     */
    @JsonIgnore
    @Override
    public Money getBalance() {
        return advances.stream()
                .filter(a -> a.findDate().isEmpty())
                .map(Advance::getAmount)
                .collect(Money.summing());
    }

    /**
     * What's owed on the start date, what of the interest paid on it or after accrued by the end of the corporation's
     * last taxation year before it included: s. 12(3) made that the corporation's income in the last return, so it's
     * owed to the corporation at the start until paid.
     */
    @Override
    public Money openingValue() {
        LocalDate first = getStart();
        LocalDate included = getLastYearEnd();
        return getBalance()
                .plus(interestPaid.stream()
                        .filter(p -> !p.getDate().isBefore(first))
                        .map(p -> p.includedBy(included))
                        .collect(Money.summing()));
    }

    public Optional<LocalDate> findStart() {
        return Optional.ofNullable(start);
    }

    @JsonIgnore
    public LocalDate getStart() {
        return findStart().orElseThrow(() -> new IllegalStateException("The start isn't resolved"));
    }

    public Optional<LocalDate> findLastYearEnd() {
        return Optional.ofNullable(lastYearEnd);
    }

    @JsonIgnore
    public LocalDate getLastYearEnd() {
        return findLastYearEnd()
                .orElseThrow(() -> new IllegalStateException("The last year end before the start isn't resolved"));
    }

    /**
     * Read against the plan's start, the corporation's last taxation year before it ending on {@code lastYearEnd}.
     */
    public DueFromShareholderAccount startingOn(LocalDate start, LocalDate lastYearEnd) {
        return toBuilder().start(start).lastYearEnd(lastYearEnd).build();
    }

    @Override
    public AccountType getType() {
        return AccountType.DUE_FROM_SHAREHOLDER;
    }

    @Override
    public Optional<Rate> findAssumedReturn(Assumptions assumptions) {
        return Optional.empty();
    }

    @Override
    public boolean heldByCorporations() {
        return true;
    }
}
