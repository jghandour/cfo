package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;

/**
 * Schedule 55's Part 1: the eligible dividends designated past the GRIP at the year end (s. 89(1) "excessive eligible
 * dividend designation") and their Part III.1 tax (s. 185.1(1)).
 *
 * @param grip    160: line 590 of Schedule 53, nil at least
 * @param elected 180: of the excessive designation, what s. 185.1(2) elects a separate taxable dividend
 * @param taxed   B: what's left to bear the tax
 * @param originalDividends each original dividend claimed on (the request's excessiveDesignationClaims, in its order)
 *                          with its excessive designation; none where none is claimed by dividend
 */
@Builder(toBuilder = true)
public record T2Schedule55Lines(
        @FormLine(
                form = Form.T2_SCHEDULE_55,
                line = "150",
                name = "Total eligible dividends paid in the tax year",
                precision = Precision.DOLLARS)
        Money eligibleDividendsPaid,

        @FormLine(
                form = Form.T2_SCHEDULE_55,
                line = "160",
                name = "GRIP at the end of the tax year",
                precision = Precision.DOLLARS)
        Money grip,

        @FormLine(
                form = Form.T2_SCHEDULE_55,
                line = "A",
                name = "Excessive eligible dividend designation",
                precision = Precision.DOLLARS)
        Money excessiveDesignation,

        @FormLine(
                form = Form.T2_SCHEDULE_55,
                line = "180",
                name = "Excessive eligible dividend designations elected under subsection 185.1(2)",
                precision = Precision.DOLLARS)
        Money elected,

        @FormLine(
                form = Form.T2_SCHEDULE_55,
                line = "B",
                name = "Excessive designation less the election",
                precision = Precision.DOLLARS)
        Money taxed,

        @FormLine(
                form = Form.T2_SCHEDULE_55,
                line = "190",
                name = "Part III.1 tax on excessive eligible dividend designations",
                precision = Precision.DOLLARS)
        Money partIII1Tax,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"excessive eligible dividend designation\"",
                name = "Excessive eligible dividend designation")
        List<OriginalDividend> originalDividends)
        implements Deflatable<T2Schedule55Lines> {

    public static T2Schedule55LinesBuilder builder() {
        return new T2Schedule55LinesBuilder().originalDividends(List.of());
    }

    public T2Schedule55Lines {
        requireNonNull(eligibleDividendsPaid);
        requireNonNull(grip);
        requireNonNull(excessiveDesignation);
        requireNonNull(elected);
        requireNonNull(taxed);
        requireNonNull(partIII1Tax);
        originalDividends = List.copyOf(originalDividends);
    }

    @Override
    public T2Schedule55Lines deflate(Factor inflationFactor) {
        return builder()
                .eligibleDividendsPaid(eligibleDividendsPaid.deflate(inflationFactor))
                .grip(grip.deflate(inflationFactor))
                .excessiveDesignation(excessiveDesignation.deflate(inflationFactor))
                .elected(elected.deflate(inflationFactor))
                .taxed(taxed.deflate(inflationFactor))
                .partIII1Tax(partIII1Tax.deflate(inflationFactor))
                .originalDividends(originalDividends.stream()
                        .map(d -> d.deflate(inflationFactor))
                        .toList())
                .build();
    }

    /**
     * An original dividend claimed on and its excessive designation: s. 89(1) "excessive eligible dividend designation"
     * (a)'s (A − B) × C / A, the year's excess (line A) × the dividend ÷ the year's eligible dividends, at the cent.
     *
     * @param date             the day it was paid
     * @param eligibleDividend C: its amount as designated
     */
    @Builder(toBuilder = true)
    public record OriginalDividend(
            LocalDate date,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "185.1(2)(a)",
                    name = "Election to treat excessive eligible dividend designation as an ordinary dividend")
            Money eligibleDividend,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "89(1) \"excessive eligible dividend designation\"",
                    name = "Excessive eligible dividend designation")
            Money excessiveDesignation)
            implements Deflatable<OriginalDividend> {

        public OriginalDividend {
            requireNonNull(date);
            requireNonNull(eligibleDividend);
            requireNonNull(excessiveDesignation);
        }

        @Override
        public OriginalDividend deflate(Factor inflationFactor) {
            return toBuilder()
                    .eligibleDividend(eligibleDividend.deflate(inflationFactor))
                    .excessiveDesignation(excessiveDesignation.deflate(inflationFactor))
                    .build();
        }
    }
}
