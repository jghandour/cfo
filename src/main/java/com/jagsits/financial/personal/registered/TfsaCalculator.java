package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.form.Form.RC243;
import static com.jagsits.financial.common.form.Form.RC243_SCHEDULE_A;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * One person's TFSA year (ITA s. 207.01(1), 207.02): the room it gives, its excess month by month and the tax on it, as
 * the RC243 return and its Schedule A work them out.
 */
public interface TfsaCalculator extends Calculator {

    TfsaResponse calculate(TfsaRequest request);

    /** One person's year: what they had at its start, and each contribution and distribution in it. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @FromFirstStoredYear(TfsaCalculator.class)
    @TransactionsNotAfterDeath
    class TfsaRequest implements YearsRead {

        /** The calendar year; empty: the current one. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Year year;

        @NotNull
        LocalDate birthDate;

        /** Resident in Canada at any time in the year (s. 207.01(1) the room's C, the excess's D). */
        @Builder.Default
        boolean residentInCanada = true;

        /**
         * The unused TFSA contribution room at the end of last year, as the notice of assessment gives it; negative where
         * last year ended with an excess.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "207.01(1) \"unused TFSA contribution room\"",
                name = "Unused TFSA contribution room")
        @NotNull
        @Builder.Default
        Money unusedRoom = Money.ZERO;

        /**
         * Last year's distributions other than qualifying transfers and specified distributions: room again this year
         * (the room's B, the excess's C).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "207.01(1) \"unused TFSA contribution room\"",
                name = "Unused TFSA contribution room")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money distributionsLastYear = Money.ZERO;

        @Builder.Default
        List<@NotNull @Valid Contribution> contributions = List.of();

        @Builder.Default
        List<@NotNull @Valid Distribution> distributions = List.of();

        /** The holder's, in the year: no tax for a month after it. */
        @Nullable
        LocalDate dateOfDeath;

        /**
         * The prices the dollar limit follows past its published years (s. 207.01(1) "TFSA dollar limit"); empty: the
         * latest published limit stands.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        InflationIndexRequest prices;

        @Override
        public List<YearRead> yearsRead() {
            return findYear().map(year -> List.of(YearRead.of(year, "year"))).orElse(List.of());
        }

        public Optional<Year> findYear() {
            return Optional.ofNullable(year);
        }

        @JsonIgnore
        public Year getYear() {
            return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
        }

        public Optional<InflationIndexRequest> findPrices() {
            return Optional.ofNullable(prices);
        }

        public Optional<LocalDate> findDateOfDeath() {
            return Optional.ofNullable(dateOfDeath);
        }

        /**
         * Before 2009 there's no room (s. 207.01(1) "unused TFSA contribution room" (a): nil at the end of a year before
         * 2009), so 2009's request carries none in.
         */
        // Bean Validation reads it by reflection, through @AssertTrue.
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(message = "2009 has no unused room or distributions from 2008: TFSAs began in 2009")
        public boolean isNoRoomBefore2009() {
            return year == null
                    || year.getValue() > 2009
                    || (!unusedRoom.isPositive() && !unusedRoom.isNegative() && !distributionsLastYear.isPositive());
        }

        /** Every contribution, distribution and the death in the year, which is a calendar year's (s. 207.01(1)). */
        // Bean Validation reads it by reflection, through @AssertTrue.
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(message = "contributions, distributions and the date of death must be in the year")
        public boolean isDatedInTheYear() {
            if (year == null) {
                return true;
            }
            return Stream.concat(
                            Stream.concat(
                                    contributions.stream().map(Contribution::getDate),
                                    distributions.stream().map(Distribution::getDate)),
                            Stream.ofNullable(dateOfDeath))
                    .filter(Objects::nonNull)
                    .allMatch(date -> Year.from(date).equals(year));
        }

        /** A contribution: only a regular one uses room (s. 207.01(1) "unused TFSA contribution room" D). */
        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Contribution {

            public enum Type {
                REGULAR,
                /** A direct transfer from another TFSA of the holder's, or a spouse's on a breakdown (s. 207.01(1)). */
                QUALIFYING_TRANSFER,
                /** A survivor's, designated within the rollover period (s. 207.01(1) "exempt contribution"). */
                EXEMPT
            }

            @NotNull
            LocalDate date;

            @NotNull
            @PositiveOrZero
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"excess TFSA amount\"",
                    name = "Excess TFSA amount")
            Money amount;

            @NotNull
            @Builder.Default
            Contribution.Type type = Contribution.Type.REGULAR;
        }

        /** A distribution (a withdrawal): only a regular one reduces the excess and comes back as room next year. */
        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Distribution {

            public enum Type {
                REGULAR,
                /** A direct transfer to another TFSA of the holder's, or a spouse's on a breakdown (s. 207.01(1)). */
                QUALIFYING_TRANSFER,
                /** An advantage, non-qualified investment income and the like (s. 207.01(1) "specified distribution"). */
                SPECIFIED
            }

            @NotNull
            LocalDate date;

            @NotNull
            @PositiveOrZero
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"excess TFSA amount\"",
                    name = "Excess TFSA amount")
            Money amount;

            @NotNull
            @Builder.Default
            Distribution.Type type = Distribution.Type.REGULAR;
        }
    }

    /**
     * The year's room and excess.
     *
     * @param roomAtStartOfYear Schedule A's column D: last year's unused room, its distributions and the year's dollar
     *     limit where the holder was resident at any time in it
     * @param months each month's highest excess and the 1% on it
     * @param restoredNextYear this year's distributions that are room again next year (its B)
     */
    @Builder(toBuilder = true)
    record TfsaResponse(
            Engine engine,
            Year year,

            @Statute(act = Act.INCOME_TAX_ACT, section = "207.01(1) \"TFSA dollar limit\"", name = "TFSA dollar limit")
            Money dollarLimit,

            @FormLine(
                    form = RC243_SCHEDULE_A,
                    line = "Section 1 column D",
                    name = "TFSA contribution room at the beginning of the year",
                    precision = Precision.CENTS)
            Money roomAtStartOfYear,

            List<MonthExcess> months,

            @FormLine(
                    form = RC243_SCHEDULE_A,
                    line = "Section 2 line 13",
                    name = "Total excess TFSA amounts",
                    precision = Precision.CENTS)
            @FormLine(
                    form = RC243,
                    line = "Part A line 1",
                    name = "Total from line 13 of Section 2 from Schedule A",
                    precision = Precision.CENTS)
            Money totalExcess,

            @FormLine(
                    form = RC243,
                    line = "Part A line 3",
                    name = "Tax on excess TFSA amounts",
                    precision = Precision.CENTS)
            // Section 2's lines B to E are the taxes out of scope (docs/model/tfsa.md), so its total is line A.
            @FormLine(
                    form = RC243,
                    line = "Section 2 line A",
                    name = "Tax on excess TFSA amounts from Part A of Section 1",
                    precision = Precision.CENTS)
            @FormLine(
                    form = RC243,
                    line = "Section 2 total tax payable",
                    name = "Total tax payable",
                    precision = Precision.CENTS)
            Money excessTax,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"unused TFSA contribution room\"",
                    name = "Unused TFSA contribution room")
            Money unusedRoom,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"unused TFSA contribution room\"",
                    name = "Unused TFSA contribution room")
            Money restoredNextYear,

            List<Warning> warnings)
            implements Warned<TfsaResponse> {

        @Override
        public TfsaResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static TfsaResponseBuilder builder() {
            return new TfsaResponseBuilder().warnings(List.of());
        }

        public TfsaResponse {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(year);
            requireNonNull(dollarLimit);
            requireNonNull(roomAtStartOfYear);
            months = List.copyOf(months);
            requireNonNull(totalExcess);
            requireNonNull(excessTax);
            requireNonNull(unusedRoom);
            requireNonNull(restoredNextYear);
        }
    }

    /**
     * A month's excess TFSA amount and its tax.
     *
     * @param highestExcess the highest excess TFSA amount at any time in the month (Schedule A Section 2, lines 1 to 12)
     * @param tax 1% of it (s. 207.02), for a month the holder was alive in
     */
    @Builder(toBuilder = true)
    record MonthExcess(
            Month month,

            @FormLine(
                    form = RC243_SCHEDULE_A,
                    line = "Section 2 lines 1 to 12",
                    name = "Highest excess TFSA amount for the month",
                    precision = Precision.CENTS)
            Money highestExcess,

            @Statute(act = Act.INCOME_TAX_ACT, section = "207.02", name = "Tax payable on excess TFSA amount")
            Money tax) {

        public MonthExcess {
            requireNonNull(month);
            requireNonNull(highestExcess);
            requireNonNull(tax);
        }
    }
}
