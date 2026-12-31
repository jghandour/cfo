package com.jagsits.financial.personal.shareholder;

import static java.util.Comparator.comparing;
import static java.util.stream.Collectors.toCollection;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AdvanceId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * What a shareholder or a person connected with one (ITA s. 15(2)(b), (2.1), s. 80.4(2)(b), (8)) owes their
 * corporation on {@code startDate}, by the year each part was lent, what they borrow and repay from then, over the
 * days to {@code endDate}. What's owed of a subject advance when its window closes is income for the year it was lent
 * (s. 15(2)), whenever that is.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@DatedWithinRun
@RepaidNoMoreThanOwed
@AdvancesNamed
public class ShareholderDebtRequest {

    @NotNull
    LocalDate startDate;

    @NotNull
    LocalDate endDate;

    /**
     * When what's still owed is repaid at once (the debtor's death, the corporation's closing), on or before the
     * end; none when the debt runs past it.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate callDate;

    /**
     * The day each of the corporation's taxation years ends, none where it's December 31: an advance's window closes
     * one year after the end of the one it was lent in (s. 15(2.6)). Other than December 31, every advance is dated,
     * its taxation year turning on the day lent.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.6)", name = "Repayment within one year")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    MonthDay lenderTaxYearEnd;

    /**
     * Who owes the debt (ITA s. 15(2), (2.1); s. 80.4(2), (8)): an individual or trust (s. 104(2)) who is a shareholder
     * or connected with one. Left out: an individual who is a shareholder. What holds when an advance is received
     * (CRA Folio S3-F1-C2 para. 2.32) may differ on each advance's connection.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Debtor debtor;

    @Statute(act = Act.INCOME_TAX_ACT, section = "15(2)", name = "Shareholder debt")
    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid Advance> advances = List.of();

    /**
     * Each to the advance it names, else to the oldest first (CRA Folio S3-F1-C1 para. 1.81). Those after the end (and before the call, where
     * there's one) are made within the windows closing after it (ITA s. 15(2.6)): they settle what's income, nothing
     * else; with none, what's owed at the end of an advance whose window closes after it is income.
     */
    @Builder.Default
    List<@NotNull @Valid Repayment> repayments = List.of();

    /**
     * Interest the shareholder pays on what's owed that isn't included in income (s. 80.4(3)(b) leaves the rest outside
     * s. 80.4(2)): a year's counts against its benefit where paid by 30 days after the year's end.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "80.4(2)", name = "Loans to shareholders")
    @Builder.Default
    List<@NotNull @Valid InterestPaid> interestPaid = List.of();

    public Optional<LocalDate> findCallDate() {
        return Optional.ofNullable(callDate);
    }

    public Optional<MonthDay> findLenderTaxYearEnd() {
        return Optional.ofNullable(lenderTaxYearEnd);
    }

    public Optional<Debtor> findDebtor() {
        return Optional.ofNullable(debtor);
    }

    /** Whether ss. 15(2) and 80.4(2) reach {@code advance} by the relationship when received. */
    @JsonIgnore
    public boolean isSubject(Advance advance) {
        return advance.findConnection()
                .orElseGet(() -> debtor == null ? Connection.SHAREHOLDER : debtor.connection())
                .isSubject();
    }

    /** Whether the lender's taxation year ends on December 31 ({@code year}'s last day), as where none is given. */
    public boolean lenderYearIsCalendar(Year year) {
        return lenderTaxYearEnd == null || lenderTaxYearEnd.equals(MonthDay.from(Years.lastDay(year)));
    }

    /**
     * The debt s. 15(2) sees: a series' repayments and the borrowings that replaced them left out, as though the debt
     * ran on (s. 15(2.6), 20(1)(j); CRA Folio S3-F1-C1 Example 7, Years 5 and 6).
     */
    public ShareholderDebtRequest withoutSeries() {
        return toBuilder()
                .advances(advances.stream().filter(a -> !a.isPartOfASeries()).toList())
                .repayments(
                        repayments.stream().filter(r -> !r.isPartOfASeries()).toList())
                .build();
    }

    /**
     * Whether, by some repayment's day, more is repaid than was lent by then (an advance lent that day included),
     * either on the actual debt or with a series' repayments and borrowings left out ({@link #withoutSeries}): the
     * excess would repay no debt of the shareholder's.
     */
    public boolean repaysMoreThanLent() {
        var debt = withoutSeries();
        return repaysMoreThanLent(advances, repayments) || repaysMoreThanLent(debt.advances, debt.repayments);
    }

    /** {@link #repaysMoreThanLent()} of these advances and repayments, taken as given. */
    @SuppressWarnings("ConstantValue")
    private static boolean repaysMoreThanLent(List<Advance> advances, List<Repayment> repayments) {
        return repayments.stream()
                .map(Repayment::getDate)
                .filter(Objects::nonNull)
                .anyMatch(day -> repayments.stream()
                        .filter(r -> r.getDate() != null && !r.getDate().isAfter(day))
                        .map(Repayment::getAmount)
                        .collect(Money.summing())
                        .minus(advances.stream()
                                .filter(a -> a.lentBy(day))
                                .map(Advance::getAmount)
                                .collect(Money.summing()))
                        .isPositive());
    }

    /**
     * Which of a series' borrowings and repayments don't replace each other in full. s. 15(2.6) leaves out a repayment
     * "part of a series of loans or other transactions and repayments" with the borrowings that replace it (CRA Folio
     * S3-F1-C1 Example 7: of Paul's $39,000 repaid, the $27,000 re-borrowed is the series', the $12,000 a repayment):
     * a request says which part is which by splitting them. A borrowing replaces a repayment before it (para. 1.84:
     * "repaid ... and an amount is re-borrowed") or after it (para. 1.85: "the proceeds of a new loan are used to repay
     * an existing shareholder loan"), each with the other of the series' entries nearest it: in date order, a borrowing
     * replaces what's left of the earliest repayments not yet re-borrowed, and what's left of it is a new loan whose
     * proceeds a later repayment of the series uses. That new loan is a loan of its own until it does: owed at its own
     * window's close, s. 15(2) reaches it on its words and s. 15(2.6) excepts only a repayment within the window, so a
     * repayment after the close replaces nothing of it. What's left unreplaced at the call or the end (or, a borrowing,
     * at its window's close) is named. The series' entries dated from the start to the call or the end count; before
     * validation, one missing its date or amount is passed over.
     */
    @SuppressWarnings("ConstantValue")
    public Unreplaced unreplacedInSeries() {
        LocalDate last = findCallDate().orElse(endDate);
        var entries = new ArrayList<SeriesEntry>();
        for (int k = 0; advances != null && k < advances.size(); k++) {
            var a = advances.get(k);
            if (a != null && a.isPartOfASeries() && a.date != null && a.getAmount() != null && inRun(a.date, last)) {
                entries.add(SeriesEntry.builder()
                        .index(k)
                        .date(a.date)
                        .amount(a.getAmount())
                        .borrowing(true)
                        .closes(a.withYear(Year.from(a.date)).windowCloses(lenderTaxYearEnd))
                        .build());
            }
        }
        for (int k = 0; repayments != null && k < repayments.size(); k++) {
            var r = repayments.get(k);
            if (r != null
                    && r.isPartOfASeries()
                    && r.getDate() != null
                    && r.getAmount() != null
                    && inRun(r.getDate(), last)) {
                entries.add(SeriesEntry.builder()
                        .index(k)
                        .date(r.getDate())
                        .amount(r.getAmount())
                        .borrowing(false)
                        .closes(r.getDate())
                        .build());
            }
        }
        // By day, on a day what's lent before what's repaid, then by index.
        entries.sort(
                comparing(SeriesEntry::date).thenComparing(e -> !e.borrowing()).thenComparingInt(SeriesEntry::index));
        var unreplacedBorrowings = new TreeSet<Integer>();
        var notReborrowed = new ArrayDeque<SeriesEntry>();
        var notUsed = new ArrayDeque<SeriesEntry>();
        for (var entry : entries) {
            if (entry.borrowing()) {
                replace(entry, notReborrowed).ifPresent(notUsed::add);
            } else {
                while (!notUsed.isEmpty() && notUsed.getFirst().closes().isBefore(entry.date())) {
                    unreplacedBorrowings.add(notUsed.removeFirst().index());
                }
                replace(entry, notUsed).ifPresent(notReborrowed::add);
            }
        }
        notUsed.forEach(b -> unreplacedBorrowings.add(b.index()));
        return Unreplaced.builder()
                .borrowings(unreplacedBorrowings)
                .repayments(notReborrowed.stream().map(SeriesEntry::index).collect(toCollection(TreeSet::new)))
                .build();
    }

    @SuppressWarnings("ConstantValue")
    private boolean inRun(LocalDate day, @Nullable LocalDate last) {
        return (startDate == null || !day.isBefore(startDate)) && (last == null || !day.isAfter(last));
    }

    /**
     * What's left of {@code entry} once it replaces what it can of {@code open}, the earliest first, each taken off as
     * it's replaced; none when it's all used.
     */
    private static Optional<SeriesEntry> replace(SeriesEntry entry, ArrayDeque<SeriesEntry> open) {
        Money left = entry.amount();
        while (left.isPositive() && !open.isEmpty()) {
            var first = open.removeFirst();
            if (first.amount().compareTo(left) > 0) {
                open.addFirst(first.withAmount(first.amount().minus(left)));
                return Optional.empty();
            }
            left = left.minus(first.amount());
        }
        return left.isPositive() ? Optional.of(entry.withAmount(left)) : Optional.empty();
    }

    /**
     * What doesn't replace in full ({@link #unreplacedInSeries}).
     *
     * @param borrowings the indices of the series' advances not wholly replacing its repayments before them, nor used
     *                   by its repayments after them by their window's close
     * @param repayments the indices of the series' repayments not wholly replaced by its advances before them (by
     *                   their window's close) or after them
     */
    @Builder
    public record Unreplaced(Set<Integer> borrowings, Set<Integer> repayments) {

        public Unreplaced {
            borrowings = Set.copyOf(borrowings);
            repayments = Set.copyOf(repayments);
        }
    }

    /** What's left of a series' entry to replace or be replaced, and by when (a borrowing: its window's close). */
    @Builder
    @With
    private record SeriesEntry(int index, LocalDate date, Money amount, boolean borrowing, LocalDate closes) {}

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Advance {

        /** What a repayment that's for it names it by, as its advanceId; unique among the advances. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @NotBlank
        @Nullable
        AdvanceId id;

        /** The year it was lent: its date's, where it has one. */
        @NotNull
        Year year;

        /**
         * The day it was lent, on or before the end (and the call): from then it's owed and bears interest where after
         * the start. Optional where it's owed at the start and the lender's taxation year ends December 31.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate date;

        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2)", name = "Shareholder debt")
        @NotNull
        @PositiveOrZero
        Money amount;

        /**
         * Lent as part of a series of loans or other transactions and repayments with an earlier repayment it replaced
         * (to repay what funded it): for tax, CRA has it add nothing, the debt running on as though neither were made
         * (Folio S3-F1-C1 Example 7); for s. 80.4(2)(d), a debt incurred on its day.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.6)", name = "Repayment within one year")
        boolean partOfASeries;

        /**
         * What holds when this advance is received (CRA Folio S3-F1-C2 para. 2.32: conditions when received stay with
         * the debt while unpaid), overriding the request's debtor. Empty: uses the request's debtor.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Connection connection;

        public Optional<LocalDate> findDate() {
            return Optional.ofNullable(date);
        }

        public Optional<AdvanceId> findId() {
            return Optional.ofNullable(id);
        }

        public Optional<Connection> findConnection() {
            return Optional.ofNullable(connection);
        }

        /**
         * "One year after the end of the taxation year of the lender ... in which the loan was made" (s. 15(2.6)): the
         * lender's taxation year ending on {@code yearEnd} (none: December 31), the first on or after the day lent (an
         * advance not dated is lent in its year, which ends on December 31 then: {@link DatedWithinRun}).
         */
        public LocalDate windowCloses(@Nullable MonthDay yearEnd) {
            if (date == null || yearEnd == null) {
                return Years.lastDay(year.plusYears(1));
            }
            Year lentIn = Year.from(TaxYear.containing(date, yearEnd).end());
            return TaxYear.endingIn(lentIn.plusYears(1), yearEnd).end();
        }

        /** Whether it's owed on {@code day}'s end: lent by then, or owed at the start. */
        public boolean lentBy(LocalDate day) {
            return date == null || !date.isAfter(day);
        }
    }

    /**
     * Interest paid for {@code year} on {@code date}: it reduces that year's benefit where paid "not later than 30 days
     * after the end of the year" (s. 80.4(2)(e)(i)), else it reduces none.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class InterestPaid {

        /** The year the interest is for. */
        @NotNull
        Year year;

        @NotNull
        LocalDate date;

        @Statute(act = Act.INCOME_TAX_ACT, section = "80.4(2)", name = "Loans to shareholders")
        @NotNull
        @PositiveOrZero
        Money amount;

        /** Whether it's paid in time to reduce its year's benefit: by the 30th day after the year's end. */
        public boolean countsFor(Year benefitYear) {
            return year.equals(benefitYear)
                    && !date.isAfter(year.atMonth(12).atEndOfMonth().plusDays(30));
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Repayment {

        @NotNull
        LocalDate date;

        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.6)", name = "Repayment within one year")
        @NotNull
        @PositiveOrZero
        Money amount;

        /**
         * Made as part of a series of loans or other transactions and repayments (sourced from a later borrowing from
         * the corporation): it doesn't count within the window (s. 15(2.6)), nor is it deducted (s. 20(1)(j)); the
         * debt runs on as though it weren't made. Never one by a dividend, salary or bonus set off against the debt (CRA
         * Folio S3-F1-C1 para. 1.86).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.6)", name = "Repayment within one year")
        boolean partOfASeries;

        /**
         * The advance it's for, lent by its day, where the facts show it (CRA Folio S3-F1-C1 para. 1.81: "unless the
         * facts clearly indicate otherwise"): it repays that advance first, to what's actually owed of it, the rest
         * the others, the oldest first; none, the oldest first. A series' borrowing may be named: the repayment
         * extinguishes it first for s. 80.4(2)(d), and for tax, where it adds nothing, goes to the oldest. A series'
         * repayment's repays nothing for s. 15(2.6) and 20(1)(j), but it's the loan it extinguishes first for s.
         * 80.4(2)(d).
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
     * Who owes the debt (ITA s. 15(2), (2.1); s. 80.4(2), (8)): an individual or trust (deemed an individual under
     * s. 104(2)), excluding corporations resident in Canada (statutorily excluded by ss. 15(2), 80.4(2)) and foreign
     * affiliates (excluded by ss. 15(2.1)(a)-(b), 80.4(8)(a)-(b)).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Debtor {

        /** Whether the debtor is a natural individual or a trust deemed an individual under s. 104(2). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "104(2)", name = "Taxed as individual")
        @NotNull
        @Builder.Default
        Type type = Type.INDIVIDUAL;

        /** A shareholder of the corporation (or a related corporation; s. 15(2)(a), s. 80.4(2)(a)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2)", name = "Shareholder debt")
        @Statute(act = Act.INCOME_TAX_ACT, section = "80.4(2)", name = "Loans to shareholders")
        boolean shareholder;

        /**
         * Does not deal at arm's length with a shareholder of the corporation, other than a foreign affiliate
         * (s. 15(2.1), s. 80.4(8), s. 251(1)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.1)", name = "Meaning of connected")
        @Statute(act = Act.INCOME_TAX_ACT, section = "80.4(8)", name = "Meaning of connected")
        @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
        boolean notAtArmsLength;

        /**
         * Affiliated with a shareholder of the corporation, other than a foreign affiliate
         * (s. 15(2.1), s. 80.4(8), s. 251.1(1)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.1)", name = "Meaning of connected")
        @Statute(act = Act.INCOME_TAX_ACT, section = "80.4(8)", name = "Meaning of connected")
        @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(1)", name = "Affiliated persons")
        boolean affiliated;

        Connection connection() {
            return Connection.builder()
                    .shareholder(shareholder)
                    .notAtArmsLength(notAtArmsLength)
                    .affiliated(affiliated)
                    .build();
        }

        public enum Type {
            INDIVIDUAL,
            TRUST
        }
    }

    /** Whether the debtor is a shareholder or connected with one when a debt is received (ITA s. 15(2), (2.1), 80.4(2), (8)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Connection {

        public static final Connection SHAREHOLDER =
                Connection.builder().shareholder(true).build();

        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2)", name = "Shareholder debt")
        @Statute(act = Act.INCOME_TAX_ACT, section = "80.4(2)", name = "Loans to shareholders")
        boolean shareholder;

        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.1)", name = "Meaning of connected")
        @Statute(act = Act.INCOME_TAX_ACT, section = "80.4(8)", name = "Meaning of connected")
        @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
        boolean notAtArmsLength;

        @Statute(act = Act.INCOME_TAX_ACT, section = "15(2.1)", name = "Meaning of connected")
        @Statute(act = Act.INCOME_TAX_ACT, section = "80.4(8)", name = "Meaning of connected")
        @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(1)", name = "Affiliated persons")
        boolean affiliated;

        @JsonIgnore
        public boolean isSubject() {
            return shareholder || notAtArmsLength || affiliated;
        }
    }
}
