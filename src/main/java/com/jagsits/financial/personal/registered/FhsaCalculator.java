package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.form.Form.RC728;
import static com.jagsits.financial.common.form.Form.RC728_SCHEDULE_A;
import static com.jagsits.financial.common.form.Form.T1;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_15;
import static com.jagsits.financial.common.form.Form.T4FHSA;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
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
import com.jagsits.financial.common.validation.ValidationError;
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
 * One person's FHSA year (ITA ss. 146.6, 207.01(1), 207.021): the annual FHSA limit, maximum deduction and unused
 * contributions carried forward (T1 Schedule 15), the T4FHSA slip totals and lump-sum withholding on taxable
 * withdrawals, and the participation room, monthly excess FHSA amounts and 1% tax (RC728 and Schedule A).
 */
public interface FhsaCalculator extends Calculator {

    FhsaResponse calculate(FhsaRequest request);

    /**
     * What calculating the request refuses (a designation past either of s. 207.01(1)'s caps): none where it
     * calculates. Asked of a request its law constraints refuse, so the normalizer gathers both into one response.
     */
    List<ValidationError> refusals(FhsaRequest request);

    /** One person's FHSA year: opening balances from the participation room statement and dated transactions. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @FromFirstStoredYear(FhsaCalculator.class)
    @CarryforwardWithinCap
    @PriorDesignationsWithinCaps
    @TransactionsNotAfterDeath
    class FhsaRequest implements YearsRead {

        /** The calendar year; empty: the current one. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Year year;

        /** Province of residence for lump-sum withholding on taxable withdrawals (ITR s. 103(4)). */
        @NotNull
        @Builder.Default
        Province province = Province.DEFAULT;

        /** For the minimum age (18) and maximum participation period end (year turning 71, s. 146.6(1)). */
        @NotNull
        LocalDate birthDate;

        /**
         * The calendar year the individual first opened an FHSA (or became a successor holder); empty when none has
         * been opened yet (no participation room accrues before opening, s. 146.6(1)).
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.6(1) \"maximum participation period\"",
                name = "Maximum participation period")
        @Nullable
        Year firstOpenedYear;

        /**
         * The calendar year of the individual's first qualifying withdrawal, if made in a prior year or this year
         * (maximum participation period ends at the end of the following year, s. 146.6(1)).
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.6(1) \"maximum participation period\"",
                name = "Maximum participation period")
        @Nullable
        Year firstQualifyingWithdrawalYear;

        /** The holder's date of death, in the year: no 1% excess tax for a month after it (s. 207.021). */
        @Nullable
        LocalDate dateOfDeath;

        /** Schedule 15 line 15: FHSA carryforward for the year (0 to $8,000, s. 146.6(1)). */
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "15",
                name = "Your FHSA carryforward for the year",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money fhsaCarryforward = Money.ZERO;

        /**
         * RC728 Schedule A Step 3 line 41: FHSA participation room carryforward for the year (0 to $8,000); empty:
         * taken as fhsaCarryforward (identical unless a prior taxable withdrawal reduced an excess).
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @FormLine(
                form = RC728_SCHEDULE_A,
                line = "Section 1 line 41",
                name = "FHSA participation room carryforward",
                precision = Precision.CENTS)
        @PositiveOrZero
        @Nullable
        Money participationRoomCarryforward;

        /** RC728 Schedule A Step 2c line 13: unused FHSA re-participation room at the end of the preceding year. */
        @FormLine(
                form = RC728_SCHEDULE_A,
                line = "Section 1 line 13",
                name = "Unused FHSA re-participation room at the end of the preceding year",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money unusedReParticipationRoom = Money.ZERO;

        /** RC728 Schedule A Section 1 line 50 / Section 2 Column A: excess FHSA amount at the end of the preceding year. */
        @FormLine(
                form = RC728_SCHEDULE_A,
                line = "Section 1 line 50",
                name = "Excess FHSA amount at the end of the preceding year",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "207.01(1) \"excess FHSA amount\"", name = "Excess FHSA amount")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorYearEndExcess = Money.ZERO;

        /** Schedule 15 line 4: Variable "B" amount of the annual FHSA limit for the preceding year. */
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "4",
                name = "Variable B amount of your annual FHSA limit for the preceding year",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorAnnualLimitCarryoverB = Money.ZERO;

        /** Schedule 15 line 42: total annual FHSA limits for all prior years. */
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "42",
                name = "Total annual FHSA limits for prior years",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorTotalAnnualLimits = Money.ZERO;

        /** Schedule 15 line 44: total FHSA deductions claimed in all prior years. */
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "44",
                name = "Total FHSA deductions for prior years",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorTotalDeductions = Money.ZERO;

        /** Schedule 15 line 52: unused FHSA contributions available to deduct from prior years. */
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "52",
                name = "Unused FHSA contributions available to deduct in future years",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money unusedContributions = Money.ZERO;

        /** Schedule 15 line 9: contributions made in the preceding year after the first qualifying withdrawal. */
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "9",
                name = "Contributions made in the preceding year after first qualifying withdrawal",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorPostQualifyingContributions = Money.ZERO;

        /** Schedule 15 line 17: total transfers from RRSPs to FHSAs in all prior years. */
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "17",
                name = "Total transfers from your RRSPs to your FHSAs in prior years",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorRrspTransfersIn = Money.ZERO;

        /** Schedule 15 line 20 (68950): total designated transfers from FHSAs to RRSPs or RRIFs in all prior years. */
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "20",
                name = "Total designated transfers from your FHSAs to your RRSPs or RRIFs in prior years",
                precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "68950",
                name = "Total designated transfers from your FHSAs to your RRSPs or RRIFs in prior years",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorDesignatedTransfersOut = Money.ZERO;

        /**
         * Schedule 15 line 34 (and line 28): Variable "F" (and "H") amount of the annual FHSA limit for the preceding
         * year.
         */
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "34",
                name = "Variable F amount of your annual FHSA limit for the preceding year",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorRrspTransferOffsetF = Money.ZERO;

        /** Schedule 15 line 31: FHSA carryforward for the preceding year (used when prior RRSP transfers exist). */
        @FormLine(
                form = T1_SCHEDULE_15,
                line = "31",
                name = "Your FHSA carryforward for the preceding year",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorYearCarryforward = Money.ZERO;

        /**
         * The total of all amounts contributed to the holder's FHSAs in earlier years (the sum of their T4FHSA box 18),
         * which with the year's contributions to a day bounds a designated withdrawal under s. 207.01(1) "designated
         * amount" (b): "the total of all amounts contributed ... on or before the date of the designation less the
         * total of all amounts previously designated under this paragraph". RRSP transfers in are not contributions
         * (paragraph (a) bounds the transfers designated). Empty: not bounded, unless the year is the first opened, when
         * there were none.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.INCOME_TAX_ACT, section = "207.01(1) \"designated amount\"", name = "Designated amount")
        @PositiveOrZero
        @Nullable
        Money priorContributions;

        /**
         * The designated withdrawals of earlier years (the sum of their T4FHSA box 38), the amounts "previously
         * designated under this paragraph" of s. 207.01(1) "designated amount" (b).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "207.01(1) \"designated amount\"", name = "Designated amount")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorDesignatedWithdrawals = Money.ZERO;

        /**
         * Variable "G" in s. 207.01(1) "excess FHSA amount" D(ii): total amounts deducted, deductible, or that would
         * have been deductible in prior years treating net RRSP-to-FHSA transfers as contributions. Empty: taken as
         * priorTotalAnnualLimits plus net prior RRSP-to-FHSA transfers less any prior year-end excess not already
         * excluded in priorAnnualLimitCarryoverB.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.INCOME_TAX_ACT, section = "207.01(1) \"excess FHSA amount\"", name = "Excess FHSA amount")
        @PositiveOrZero
        @Nullable
        Money priorLifetimeUsed;

        /**
         * Schedule 15 line 57 (T1 line 20805): FHSA contributions the taxpayer elects to deduct for the year. Empty:
         * the full available deduction (lesser of maximum deduction and available contributions).
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @FormLine(form = T1_SCHEDULE_15, line = "57", name = "FHSA deduction for the year", precision = Precision.CENTS)
        @PositiveOrZero
        @Nullable
        Money deductionClaimed;

        @Builder.Default
        List<@NotNull @Valid Contribution> contributions = List.of();

        @Builder.Default
        List<@NotNull @Valid TransferFromRrsp> transfersFromRrsp = List.of();

        @Builder.Default
        List<@NotNull @Valid Withdrawal> withdrawals = List.of();

        @Override
        public List<YearRead> yearsRead() {
            return findYear().map(y -> List.of(YearRead.of(y, "year"))).orElse(List.of());
        }

        public Optional<Year> findYear() {
            return Optional.ofNullable(year);
        }

        @JsonIgnore
        public Year getYear() {
            return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
        }

        public Optional<Year> findFirstOpenedYear() {
            return Optional.ofNullable(firstOpenedYear);
        }

        public Optional<Year> findFirstQualifyingWithdrawalYear() {
            return Optional.ofNullable(firstQualifyingWithdrawalYear);
        }

        public Optional<LocalDate> findDateOfDeath() {
            return Optional.ofNullable(dateOfDeath);
        }

        public Optional<Money> findParticipationRoomCarryforward() {
            return Optional.ofNullable(participationRoomCarryforward);
        }

        public Optional<Money> findPriorContributions() {
            return Optional.ofNullable(priorContributions);
        }

        public Optional<Money> findPriorLifetimeUsed() {
            return Optional.ofNullable(priorLifetimeUsed);
        }

        public Optional<Money> findDeductionClaimed() {
            return Optional.ofNullable(deductionClaimed);
        }

        /** FHSAs began in April 2023 (s. 146.6(1) "qualifying arrangement"): no tax year before 2023. */
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(message = "year must be 2023 or later: FHSAs began in 2023")
        public boolean isFrom2023() {
            return year == null || year.getValue() >= 2023;
        }

        /** FHSAs began in April 2023 (s. 146.6(1) "qualifying arrangement"): no opening or prior balances before 2023. */
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(message = "firstOpenedYear must be 2023 or later and not after year")
        public boolean isValidFirstOpenedYear() {
            if (firstOpenedYear == null) {
                return true;
            }
            if (firstOpenedYear.getValue() < 2023) {
                return false;
            }
            return year == null || !firstOpenedYear.isAfter(year);
        }

        /** A qualifying withdrawal cannot precede opening an FHSA or follow the tax year. */
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(message = "firstQualifyingWithdrawalYear requires firstOpenedYear and must be between it and year")
        public boolean isValidFirstQualifyingWithdrawalYear() {
            if (firstQualifyingWithdrawalYear == null) {
                return true;
            }
            if (firstOpenedYear == null || firstQualifyingWithdrawalYear.isBefore(firstOpenedYear)) {
                return false;
            }
            return year == null || !firstQualifyingWithdrawalYear.isAfter(year);
        }

        /** Transactions and prior balances require an opened FHSA. */
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(message = "transactions and prior balances require firstOpenedYear")
        public boolean isOpenedWhenActive() {
            if (firstOpenedYear != null) {
                return true;
            }
            return contributions.isEmpty()
                    && transfersFromRrsp.isEmpty()
                    && withdrawals.isEmpty()
                    && fhsaCarryforward.isZero()
                    && (participationRoomCarryforward == null || participationRoomCarryforward.isZero())
                    && unusedReParticipationRoom.isZero()
                    && priorYearEndExcess.isZero()
                    && priorAnnualLimitCarryoverB.isZero()
                    && priorTotalAnnualLimits.isZero()
                    && priorTotalDeductions.isZero()
                    && unusedContributions.isZero()
                    && priorPostQualifyingContributions.isZero()
                    && priorRrspTransfersIn.isZero()
                    && priorDesignatedTransfersOut.isZero()
                    && priorRrspTransferOffsetF.isZero()
                    && priorYearCarryforward.isZero()
                    && (priorContributions == null || priorContributions.isZero())
                    && priorDesignatedWithdrawals.isZero()
                    && (priorLifetimeUsed == null || priorLifetimeUsed.isZero());
        }

        /** In the first year an FHSA is opened, prior-year balances must be nil. */
        @SuppressWarnings("unused")
        @JsonIgnore
        @AssertTrue(message = "no prior-year balances may be entered in the first year an FHSA is opened")
        public boolean isNoPriorBalancesInFirstYear() {
            if (year == null || firstOpenedYear == null || !firstOpenedYear.equals(year)) {
                return true;
            }
            return fhsaCarryforward.isZero()
                    && (participationRoomCarryforward == null || participationRoomCarryforward.isZero())
                    && unusedReParticipationRoom.isZero()
                    && priorYearEndExcess.isZero()
                    && priorAnnualLimitCarryoverB.isZero()
                    && priorTotalAnnualLimits.isZero()
                    && priorTotalDeductions.isZero()
                    && unusedContributions.isZero()
                    && priorPostQualifyingContributions.isZero()
                    && priorRrspTransfersIn.isZero()
                    && priorDesignatedTransfersOut.isZero()
                    && priorRrspTransferOffsetF.isZero()
                    && priorYearCarryforward.isZero()
                    && (priorContributions == null || priorContributions.isZero())
                    && priorDesignatedWithdrawals.isZero()
                    && (priorLifetimeUsed == null || priorLifetimeUsed.isZero());
        }

        /** Every transaction and date of death must fall in the request's calendar year. */
        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(message = "contributions, transfers, withdrawals and dateOfDeath must be in the year")
        public boolean isDatedInTheYear() {
            if (year == null) {
                return true;
            }
            return Stream.of(
                            contributions.stream().map(Contribution::getDate),
                            transfersFromRrsp.stream().map(TransferFromRrsp::getDate),
                            withdrawals.stream().map(Withdrawal::getDate),
                            Stream.ofNullable(dateOfDeath))
                    .flatMap(s -> s)
                    .filter(Objects::nonNull)
                    .allMatch(date -> Year.from(date).equals(year));
        }

        /** A direct contribution to an FHSA (T4FHSA box 18). */
        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Contribution {

            @NotNull
            LocalDate date;

            @NotNull
            @PositiveOrZero
            @FormLine(form = T4FHSA, line = "18", name = "Contributions", precision = Precision.CENTS)
            Money amount;
        }

        /** A direct transfer from an RRSP or spousal RRSP to an FHSA (s. 146(16)(a.2); T4FHSA boxes 32 and 34). */
        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        public static class TransferFromRrsp {

            @NotNull
            LocalDate date;

            @NotNull
            @PositiveOrZero
            @FormLine(form = T4FHSA, line = "32", name = "RRSP transfers in", precision = Precision.CENTS)
            @FormLine(form = T4FHSA, line = "34", name = "Spousal RRSP transfers in", precision = Precision.CENTS)
            Money amount;

            /** True for a transfer from a spousal RRSP (T4FHSA box 34); false for own RRSP (box 32). */
            @Builder.Default
            boolean spousal = false;
        }

        /** A withdrawal, cessation amount, or transfer out of an FHSA. */
        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Withdrawal {

            public enum Type {
                /** Tax-free withdrawal to buy or build a qualifying home (s. 146.6(1), T4FHSA box 20). */
                QUALIFYING,
                /** Non-qualifying withdrawal included in income (s. 146.6(6), T4FHSA box 22, T1 line 12905). */
                TAXABLE,
                /** Amount deemed received when arrangement ceases to be an FHSA (s. 146.6(17)(b), T4FHSA box 26). */
                CESSATION,
                /** Designated withdrawal to eliminate an excess FHSA amount (s. 207.01(1), T4FHSA box 38). */
                DESIGNATED_WITHDRAWAL,
                /** Designated transfer to an RRSP/RRIF to eliminate an excess FHSA amount (s. 207.01(1), T4FHSA box 36). */
                DESIGNATED_TRANSFER,
                /** Tax-free direct transfer to another FHSA or to an RRSP/RRIF (s. 146.6(7), (8)). */
                TRANSFER_TO_RRSP_OR_RRIF
            }

            @NotNull
            LocalDate date;

            @NotNull
            @PositiveOrZero
            @FormLine(form = T4FHSA, line = "20", name = "Qualifying withdrawals", precision = Precision.CENTS)
            @FormLine(form = T4FHSA, line = "22", name = "Taxable withdrawals", precision = Precision.CENTS)
            @FormLine(
                    form = T4FHSA,
                    line = "26",
                    name = "Amount deemed received on FHSA cessation",
                    precision = Precision.CENTS)
            @FormLine(
                    form = T4FHSA,
                    line = "36",
                    name = "Designated – RRSP/RRIF transfers out",
                    precision = Precision.CENTS)
            @FormLine(form = T4FHSA, line = "38", name = "Designated – withdrawals", precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.6(1) \"qualifying withdrawal\"",
                    name = "Qualifying withdrawal")
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.6(6)", name = "Withdrawals included in income")
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.6(7)", name = "Transfer to RRSP or RRIF")
            @Statute(act = Act.INCOME_TAX_ACT, section = "207.01(1) \"designated amount\"", name = "Designated amount")
            Money amount;

            @NotNull
            @Builder.Default
            Withdrawal.Type type = Withdrawal.Type.QUALIFYING;
        }
    }

    /** The year's Schedule 15, T4FHSA summary, participation room, monthly excess and 1% tax (RC728). */
    @Builder(toBuilder = true)
    record FhsaResponse(
            Engine engine,
            Year year,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.6(1) \"maximum participation period\"",
                    name = "Maximum participation period")
            @Nullable
            Year maximumParticipationPeriodEnd,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.6(1) \"maximum participation period\"",
                    name = "Maximum participation period")
            boolean withinMaximumParticipationPeriod,

            Schedule15 schedule15,
            T4Fhsa t4Fhsa,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.6(7)", name = "Transfer to RRSP or RRIF")
            Money taxFreeTransfersToRrspOrRrif,

            ExcessTax excessTax,
            List<Warning> warnings)
            implements Warned<FhsaResponse> {

        @Override
        public FhsaResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static FhsaResponseBuilder builder() {
            return new FhsaResponseBuilder().warnings(List.of());
        }

        public FhsaResponse {
            requireNonNull(engine);
            requireNonNull(year);
            requireNonNull(schedule15);
            requireNonNull(t4Fhsa);
            requireNonNull(taxFreeTransfersToRrspOrRrif);
            requireNonNull(excessTax);
            warnings = List.copyOf(warnings);
        }
    }

    /** T1 Schedule 15 (5000-S15): annual FHSA limit, maximum deduction, deduction claimed and carryforwards. */
    @Builder(toBuilder = true)
    record Schedule15(
            @FormLine(form = T1_SCHEDULE_15, line = "68930", name = "Opened your first FHSA in the year")
            boolean openedFirstFhsa,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "68935",
                    name = "Total contributions made to your FHSAs",
                    precision = Precision.CENTS)
            Money contributions,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "68940",
                    name = "Contributions made after your first qualifying withdrawal",
                    precision = Precision.CENTS)
            Money postQualifyingContributions,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "13",
                    name = "Annual FHSA limit part A",
                    precision = Precision.CENTS)
            Money partA,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "23",
                    name = "Net RRSP-to-FHSA transfer amount",
                    precision = Precision.CENTS)
            Money netRrspToFhsaTransferAmount,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "35",
                    name = "Cumulative RRSP transfer offset F",
                    precision = Precision.CENTS)
            Money rrspTransferOffsetF,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "39",
                    name = "Annual FHSA limit part B",
                    precision = Precision.CENTS)
            Money partB,

            @FormLine(form = T1_SCHEDULE_15, line = "40", name = "Annual FHSA limit", precision = Precision.CENTS)
            Money annualFhsaLimit,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "51",
                    name = "Maximum FHSA deduction available",
                    precision = Precision.CENTS)
            Money maxDeduction,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "56",
                    name = "Available FHSA contributions to deduct",
                    precision = Precision.CENTS)
            Money availableContributions,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "57",
                    name = "FHSA deduction for the year",
                    precision = Precision.CENTS)
            @FormLine(form = T1, line = "20805", name = "FHSA deduction", precision = Precision.CENTS)
            Money deductionClaimed,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "58",
                    name = "Unused FHSA contributions available to deduct in future years",
                    precision = Precision.CENTS)
            Money unusedContributionsCarriedForward,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "68960",
                    name = "Total amount of qualifying withdrawals",
                    precision = Precision.CENTS)
            Money qualifyingWithdrawals,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "68945",
                    name = "Total designated withdrawals from your FHSAs",
                    precision = Precision.CENTS)
            Money designatedWithdrawals,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "68950",
                    name = "Total designated transfers from your FHSAs to your RRSPs or RRIFs in prior years",
                    precision = Precision.CENTS)
            Money priorDesignatedTransfersOut,

            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "68955",
                    name = "Total designated transfers from your FHSAs to your RRSPs or RRIFs in the year",
                    precision = Precision.CENTS)
            Money designatedTransfersOut,

            // The next year's line 4: this year's part A less the annual FHSA limit.
            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "4",
                    name = "Variable B amount of your annual FHSA limit for the preceding year",
                    precision = Precision.CENTS)
            Money nextAnnualLimitCarryoverB,

            // The next year's line 15: the FHSA carryforward the year leaves.
            @FormLine(
                    form = T1_SCHEDULE_15,
                    line = "15",
                    name = "Your FHSA carryforward for the year",
                    precision = Precision.CENTS)
            Money nextFhsaCarryforward) {

        public Schedule15 {
            requireNonNull(contributions);
            requireNonNull(postQualifyingContributions);
            requireNonNull(partA);
            requireNonNull(netRrspToFhsaTransferAmount);
            requireNonNull(rrspTransferOffsetF);
            requireNonNull(partB);
            requireNonNull(annualFhsaLimit);
            requireNonNull(maxDeduction);
            requireNonNull(availableContributions);
            requireNonNull(deductionClaimed);
            requireNonNull(unusedContributionsCarriedForward);
            requireNonNull(qualifyingWithdrawals);
            requireNonNull(designatedWithdrawals);
            requireNonNull(priorDesignatedTransfersOut);
            requireNonNull(designatedTransfersOut);
            requireNonNull(nextAnnualLimitCarryoverB);
            requireNonNull(nextFhsaCarryforward);
        }
    }

    /** T4FHSA slip totals for the year. */
    @Builder(toBuilder = true)
    record T4Fhsa(
            @FormLine(form = T4FHSA, line = "18", name = "Contributions", precision = Precision.CENTS)
            Money contributions,

            @FormLine(form = T4FHSA, line = "20", name = "Qualifying withdrawals", precision = Precision.CENTS)
            Money qualifyingWithdrawals,

            @FormLine(form = T4FHSA, line = "22", name = "Taxable withdrawals", precision = Precision.CENTS)
            Money taxableWithdrawals,

            @FormLine(
                    form = T4FHSA,
                    line = "26",
                    name = "Amount deemed received on FHSA cessation",
                    precision = Precision.CENTS)
            Money cessationAmounts,

            @FormLine(form = T4FHSA, line = "30", name = "Income tax deducted", precision = Precision.CENTS)
            Money incomeTaxDeducted,

            @FormLine(form = T4FHSA, line = "32", name = "RRSP transfers in", precision = Precision.CENTS)
            Money rrspTransfersIn,

            @FormLine(form = T4FHSA, line = "34", name = "Spousal RRSP transfers in", precision = Precision.CENTS)
            Money spousalRrspTransfersIn,

            @FormLine(
                    form = T4FHSA,
                    line = "36",
                    name = "Designated – RRSP/RRIF transfers out",
                    precision = Precision.CENTS)
            Money designatedTransfersOut,

            @FormLine(form = T4FHSA, line = "38", name = "Designated – withdrawals", precision = Precision.CENTS)
            Money designatedWithdrawals) {

        public T4Fhsa {
            requireNonNull(contributions);
            requireNonNull(qualifyingWithdrawals);
            requireNonNull(taxableWithdrawals);
            requireNonNull(cessationAmounts);
            requireNonNull(incomeTaxDeducted);
            requireNonNull(rrspTransfersIn);
            requireNonNull(spousalRrspTransfersIn);
            requireNonNull(designatedTransfersOut);
            requireNonNull(designatedWithdrawals);
        }
    }

    /** RC728 and Schedule A: participation room, monthly highest excess and 1% tax. */
    @Builder(toBuilder = true)
    record ExcessTax(
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"excess FHSA amount\"",
                    name = "Excess FHSA amount")
            Money participationRoom,

            List<MonthExcess> months,

            @FormLine(
                    form = RC728,
                    line = "Part A line 1",
                    name = "Tax on Excess FHSA amounts",
                    precision = Precision.CENTS)
            @FormLine(
                    form = RC728_SCHEDULE_A,
                    line = "Section 3 line 13",
                    name = "Tax on your excess FHSA amount",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "207.021", name = "Tax payable on excess FHSA amount")
            Money tax,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"excess FHSA amount\"",
                    name = "Excess FHSA amount")
            Money yearEndExcess,

            @FormLine(
                    form = RC728_SCHEDULE_A,
                    line = "Section 2 column G",
                    name = "Unused FHSA participation room after the transaction",
                    precision = Precision.CENTS)
            Money unusedParticipationRoom,

            // The next year's Section 1 line 41: the participation room carryforward the year leaves.
            @FormLine(
                    form = RC728_SCHEDULE_A,
                    line = "Section 1 line 41",
                    name = "FHSA participation room carryforward",
                    precision = Precision.CENTS)
            Money nextParticipationRoomCarryforward,

            // The next year's Section 1 line 13: the unused re-participation room the year leaves.
            @FormLine(
                    form = RC728_SCHEDULE_A,
                    line = "Section 1 line 13",
                    name = "Unused FHSA re-participation room at the end of the preceding year",
                    precision = Precision.CENTS)
            Money nextUnusedReParticipationRoom,

            // Variable G of s. 207.01(1) "excess FHSA amount" D(ii) the next year starts from.
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"excess FHSA amount\"",
                    name = "Excess FHSA amount")
            Money nextLifetimeUsed) {

        public ExcessTax {
            requireNonNull(participationRoom);
            months = List.copyOf(months);
            requireNonNull(tax);
            requireNonNull(yearEndExcess);
            requireNonNull(unusedParticipationRoom);
            requireNonNull(nextParticipationRoomCarryforward);
            requireNonNull(nextUnusedReParticipationRoom);
            requireNonNull(nextLifetimeUsed);
        }
    }

    /** One month on RC728 Schedule A Section 2: the highest excess in the month and the 1% tax on it. */
    @Builder(toBuilder = true)
    record MonthExcess(
            Month month,

            @FormLine(
                    form = RC728_SCHEDULE_A,
                    line = "Section 2 column H",
                    name = "Highest excess FHSA amount for the month",
                    precision = Precision.CENTS)
            Money highestExcess,

            @FormLine(
                    form = RC728_SCHEDULE_A,
                    line = "Section 3 lines 1 to 12",
                    name = "Tax on the highest excess FHSA amount for the month",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "207.021", name = "Tax payable on excess FHSA amount")
            Money tax) {

        public MonthExcess {
            requireNonNull(month);
            requireNonNull(highestExcess);
            requireNonNull(tax);
        }
    }
}
