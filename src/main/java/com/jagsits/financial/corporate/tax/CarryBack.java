package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.*;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Schedule 4's request to carry the year's own losses back to the three years before (s. 111(1)(a), (b)), each no
 * more than what the lines before it leave of the loss; capital losses in full, or net (s. 111(1)(b)) for the
 * calculator to write in full. Lines 901 to 903 and 951 to 953 left out are chosen where {@code precedingYears} is
 * given (and are nil where it isn't); lines 911 to 913 stay nil beside it (Part IV tax's carry-back isn't worked from
 * {@code precedingYears}). The corporate request's, not {@code common.CarryBack}.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CarryBack {
    static final CarryBack NONE = CarryBack.builder().build();

    /** Explicit zero on every carry-back field (lines 901 to 903, 911 to 913, and 951 to 953). */
    public static final CarryBack ZERO = NONE.withNoCapital().withNoNonCapital();

    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "901",
            name = "First previous tax year to reduce taxable income",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money nonCapitalLossToFirstYear;

    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "902",
            name = "Second previous tax year to reduce taxable income",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money nonCapitalLossToSecondYear;

    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "903",
            name = "Third previous tax year to reduce taxable income",
            precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money nonCapitalLossToThirdYear;

    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "911",
            name = "First previous tax year to reduce taxable dividends subject to Part IV tax",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonCapitalLossForPartIVToFirstYear = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "912",
            name = "Second previous tax year to reduce taxable dividends subject to Part IV tax",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonCapitalLossForPartIVToSecondYear = Money.ZERO;

    @FormLine(
            form = Form.T2_SCHEDULE_4,
            line = "913",
            name = "Third previous tax year to reduce taxable dividends subject to Part IV tax",
            precision = Precision.DOLLARS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money nonCapitalLossForPartIVToThirdYear = Money.ZERO;

    @FormLine(form = Form.T2_SCHEDULE_4, line = "951", name = "First previous tax year", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money capitalLossToFirstYear;

    @FormLine(form = Form.T2_SCHEDULE_4, line = "952", name = "Second previous tax year", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money capitalLossToSecondYear;

    @FormLine(form = Form.T2_SCHEDULE_4, line = "953", name = "Third previous tax year", precision = Precision.DOLLARS)
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money capitalLossToThirdYear;

    /**
     * The net capital loss carried back to the first year before (s. 111(1)(b): deducted there at its inclusion rate),
     * for line 951 to be written from it in full; given in place of the line.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money netCapitalLossToFirstYear;

    /** The net capital loss carried back to the second year before, for line 952. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money netCapitalLossToSecondYear;

    /** The net capital loss carried back to the third year before, for line 953. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money netCapitalLossToThirdYear;

    // Bean Validation reads it by reflection.
    @SuppressWarnings({"unused", "ConstantValue"})
    @JsonIgnore
    @AssertTrue(message = "a year's capital loss carried back is given in full (lines 951 to 953) or net, not both")
    public boolean isCapitalLossGivenOnce() {
        return !(given(capitalLossToFirstYear) && given(netCapitalLossToFirstYear))
                && !(given(capitalLossToSecondYear) && given(netCapitalLossToSecondYear))
                && !(given(capitalLossToThirdYear) && given(netCapitalLossToThirdYear));
    }

    private static boolean given(@Nullable Money amount) {
        return amount != null && amount.isPositive();
    }

    public Optional<Money> findCapitalLossToFirstYear() {
        return Optional.ofNullable(capitalLossToFirstYear);
    }

    public Optional<Money> findCapitalLossToSecondYear() {
        return Optional.ofNullable(capitalLossToSecondYear);
    }

    public Optional<Money> findCapitalLossToThirdYear() {
        return Optional.ofNullable(capitalLossToThirdYear);
    }

    public Optional<Money> findNetCapitalLossToFirstYear() {
        return Optional.ofNullable(netCapitalLossToFirstYear);
    }

    public Optional<Money> findNetCapitalLossToSecondYear() {
        return Optional.ofNullable(netCapitalLossToSecondYear);
    }

    public Optional<Money> findNetCapitalLossToThirdYear() {
        return Optional.ofNullable(netCapitalLossToThirdYear);
    }

    /** Whether any capital carry-back field (lines 951 to 953 or net equivalents) was explicitly given. */
    @JsonIgnore
    boolean isCapitalGiven() {
        return capitalLossToFirstYear != null
                || capitalLossToSecondYear != null
                || capitalLossToThirdYear != null
                || netCapitalLossToFirstYear != null
                || netCapitalLossToSecondYear != null
                || netCapitalLossToThirdYear != null;
    }

    /** Whether any capital carry-back field is positive. */
    @JsonIgnore
    public boolean hasPositiveCapital() {
        return given(capitalLossToFirstYear)
                || given(capitalLossToSecondYear)
                || given(capitalLossToThirdYear)
                || given(netCapitalLossToFirstYear)
                || given(netCapitalLossToSecondYear)
                || given(netCapitalLossToThirdYear);
    }

    /** This carry-back with nil capital carry-back explicitly given, preserving non-capital carry-back facts. */
    CarryBack withNoCapital() {
        return toBuilder()
                .capitalLossToFirstYear(Money.ZERO)
                .capitalLossToSecondYear(Money.ZERO)
                .capitalLossToThirdYear(Money.ZERO)
                .netCapitalLossToFirstYear(null)
                .netCapitalLossToSecondYear(null)
                .netCapitalLossToThirdYear(null)
                .build();
    }

    /**
     * The net capital loss carried back to {@code offset} (1, 2 or 3) years before, at the loss year's inclusion rate
     * {@code lossYearsRate} (its own as filed, s. 111(8) "net capital loss"): as given, or the line in full at it.
     */
    Money netCapitalLoss(int offset, Rate lossYearsRate) {
        Money line = switch (offset) {
            case 1 -> capitalLossToFirstYear;
            case 2 -> capitalLossToSecondYear;
            case 3 -> capitalLossToThirdYear;
            default -> throw new IllegalArgumentException("offset " + offset);
        };
        Money net = switch (offset) {
            case 1 -> netCapitalLossToFirstYear;
            case 2 -> netCapitalLossToSecondYear;
            case 3 -> netCapitalLossToThirdYear;
            default -> throw new IllegalArgumentException("offset " + offset);
        };
        if (net != null && net.isPositive()) {
            return net;
        }
        if (line != null && line.isPositive()) {
            return line.roundedToDollar().times(lossYearsRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        return Money.ZERO;
    }

    /** Field name used for {@code offset} (1, 2 or 3): net field if net was given, else full line field. */
    String capitalFieldName(int offset) {
        return switch (offset) {
            case 1 -> given(netCapitalLossToFirstYear) ? "netCapitalLossToFirstYear" : "capitalLossToFirstYear";
            case 2 -> given(netCapitalLossToSecondYear) ? "netCapitalLossToSecondYear" : "capitalLossToSecondYear";
            case 3 -> given(netCapitalLossToThirdYear) ? "netCapitalLossToThirdYear" : "capitalLossToThirdYear";
            default -> throw new IllegalArgumentException("offset " + offset);
        };
    }

    public Optional<Money> findNonCapitalLossToFirstYear() {
        return Optional.ofNullable(nonCapitalLossToFirstYear);
    }

    public Optional<Money> findNonCapitalLossToSecondYear() {
        return Optional.ofNullable(nonCapitalLossToSecondYear);
    }

    public Optional<Money> findNonCapitalLossToThirdYear() {
        return Optional.ofNullable(nonCapitalLossToThirdYear);
    }

    /** Whether any non-capital carry-back field (lines 901 to 903) was explicitly given. */
    @JsonIgnore
    boolean isNonCapitalGiven() {
        return nonCapitalLossToFirstYear != null
                || nonCapitalLossToSecondYear != null
                || nonCapitalLossToThirdYear != null;
    }

    /** Whether any non-capital carry-back field (lines 901 to 903) is positive. */
    @JsonIgnore
    public boolean hasPositiveNonCapital() {
        return given(nonCapitalLossToFirstYear)
                || given(nonCapitalLossToSecondYear)
                || given(nonCapitalLossToThirdYear);
    }

    /** Field name used for {@code offset} (1, 2 or 3) of lines 911 to 913. */
    String partIVFieldName(int offset) {
        return switch (offset) {
            case 1 -> "nonCapitalLossForPartIVToFirstYear";
            case 2 -> "nonCapitalLossForPartIVToSecondYear";
            case 3 -> "nonCapitalLossForPartIVToThirdYear";
            default -> throw new IllegalArgumentException("offset " + offset);
        };
    }

    /** This carry-back with nil non-capital carry-back (lines 901 to 903) explicitly given, the rest kept. */
    CarryBack withNoNonCapital() {
        return toBuilder()
                .nonCapitalLossToFirstYear(Money.ZERO)
                .nonCapitalLossToSecondYear(Money.ZERO)
                .nonCapitalLossToThirdYear(Money.ZERO)
                .build();
    }

    /** Field name used for {@code offset} (1, 2 or 3) of lines 901 to 903. */
    String nonCapitalFieldName(int offset) {
        return switch (offset) {
            case 1 -> "nonCapitalLossToFirstYear";
            case 2 -> "nonCapitalLossToSecondYear";
            case 3 -> "nonCapitalLossToThirdYear";
            default -> throw new IllegalArgumentException("offset " + offset);
        };
    }

    /** Lines 901 to 903 as given, nil where left out. */
    @JsonIgnore
    List<Money> nonCapitalLosses() {
        return List.of(
                nonCapitalLossToFirstYear == null ? Money.ZERO : nonCapitalLossToFirstYear,
                nonCapitalLossToSecondYear == null ? Money.ZERO : nonCapitalLossToSecondYear,
                nonCapitalLossToThirdYear == null ? Money.ZERO : nonCapitalLossToThirdYear);
    }

    /** Whether any of lines 911 to 913 carries a positive non-capital loss back to reduce Part IV tax. */
    @JsonIgnore
    public boolean hasPositiveNonCapitalForPartIV() {
        return nonCapitalLossesForPartIV().stream()
                .anyMatch(m -> m.roundedToDollar().isPositive());
    }

    /** Whether any carry-back line (901 to 903, 911 to 913, or 951 to 953) is positive. */
    @JsonIgnore
    public boolean hasPositive() {
        return hasPositiveNonCapital() || hasPositiveNonCapitalForPartIV() || hasPositiveCapital();
    }

    @JsonIgnore
    List<Money> nonCapitalLossesForPartIV() {
        return List.of(
                nonCapitalLossForPartIVToFirstYear,
                nonCapitalLossForPartIVToSecondYear,
                nonCapitalLossForPartIVToThirdYear);
    }

    /**
     * Lines 951 to 953 as written, in whole dollars, half up: each as given, or from its net capital loss in full at the
     * loss year's inclusion rate {@code lossYearsRate} (its own as filed, at which the net loss was worked).
     */
    List<Money> capitalLosses(Rate lossYearsRate) {
        return List.of(
                inFull(capitalLossToFirstYear, netCapitalLossToFirstYear, lossYearsRate),
                inFull(capitalLossToSecondYear, netCapitalLossToSecondYear, lossYearsRate),
                inFull(capitalLossToThirdYear, netCapitalLossToThirdYear, lossYearsRate));
    }

    private static Money inFull(@Nullable Money line, @Nullable Money net, Rate lossYearsRate) {
        if (net != null && net.isPositive()) {
            return net.dividedBy(lossYearsRate).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        }
        return line == null ? Money.ZERO : line.roundedToDollar();
    }
}
