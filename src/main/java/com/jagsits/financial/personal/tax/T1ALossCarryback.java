package com.jagsits.financial.personal.tax;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.PositiveOrZero;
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
 * Form T1A's request to carry the year's own losses back to the three years before (ITA s. 111(1)(a), (b)): its
 * non-capital loss (Part 2) and net capital loss (Part 5), each line no more than what the lines before it leave of
 * the loss ("The subtotal cannot be more than amount L", "... amount R"). The net capital lines are the year's own
 * net capital loss (Schedule 3, line 19900) at the year's inclusion rate; the year a line goes to deducts it at its
 * own (s. 111(1.1)(a)).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class T1ALossCarryback {
    public static final T1ALossCarryback NONE = T1ALossCarryback.builder().build();

    @FormLine(
            form = Form.T1A,
            line = "66270",
            name = "Non-capital loss to be applied to the first previous year",
            precision = Precision.CENTS)
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money nonCapitalLossToFirstYear;

    public Optional<Money> findNonCapitalLossToFirstYear() {
        return Optional.ofNullable(nonCapitalLossToFirstYear);
    }

    @FormLine(
            form = Form.T1A,
            line = "66260",
            name = "Non-capital loss to be applied to the second previous year",
            precision = Precision.CENTS)
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money nonCapitalLossToSecondYear;

    public Optional<Money> findNonCapitalLossToSecondYear() {
        return Optional.ofNullable(nonCapitalLossToSecondYear);
    }

    @FormLine(
            form = Form.T1A,
            line = "66250",
            name = "Non-capital loss to be applied to the third previous year",
            precision = Precision.CENTS)
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money nonCapitalLossToThirdYear;

    public Optional<Money> findNonCapitalLossToThirdYear() {
        return Optional.ofNullable(nonCapitalLossToThirdYear);
    }

    @FormLine(
            form = Form.T1A,
            line = "66380",
            name = "Net capital loss to be applied to the first previous year",
            precision = Precision.CENTS)
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money netCapitalLossToFirstYear;

    public Optional<Money> findNetCapitalLossToFirstYear() {
        return Optional.ofNullable(netCapitalLossToFirstYear);
    }

    @FormLine(
            form = Form.T1A,
            line = "66370",
            name = "Net capital loss to be applied to the second previous year",
            precision = Precision.CENTS)
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money netCapitalLossToSecondYear;

    public Optional<Money> findNetCapitalLossToSecondYear() {
        return Optional.ofNullable(netCapitalLossToSecondYear);
    }

    @FormLine(
            form = Form.T1A,
            line = "66360",
            name = "Net capital loss to be applied to the third previous year",
            precision = Precision.CENTS)
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money netCapitalLossToThirdYear;

    public Optional<Money> findNetCapitalLossToThirdYear() {
        return Optional.ofNullable(netCapitalLossToThirdYear);
    }

    /** The non-capital lines, the first previous year's first, a line left out nil. */
    @JsonIgnore
    public List<Money> nonCapitalLosses() {
        return List.of(
                nonCapitalLossToFirstYear == null ? Money.ZERO : nonCapitalLossToFirstYear,
                nonCapitalLossToSecondYear == null ? Money.ZERO : nonCapitalLossToSecondYear,
                nonCapitalLossToThirdYear == null ? Money.ZERO : nonCapitalLossToThirdYear);
    }

    /** The net capital lines, the first previous year's first, a line left out nil. */
    @JsonIgnore
    public List<Money> netCapitalLosses() {
        return List.of(
                netCapitalLossToFirstYear == null ? Money.ZERO : netCapitalLossToFirstYear,
                netCapitalLossToSecondYear == null ? Money.ZERO : netCapitalLossToSecondYear,
                netCapitalLossToThirdYear == null ? Money.ZERO : netCapitalLossToThirdYear);
    }

    /** Whether any non-capital line is given: otherwise that kind is chosen, or nothing carried back. */
    @JsonIgnore
    public boolean isNonCapitalGiven() {
        return nonCapitalLossToFirstYear != null
                || nonCapitalLossToSecondYear != null
                || nonCapitalLossToThirdYear != null;
    }

    /** Whether any net capital line is given. */
    @JsonIgnore
    public boolean isNetCapitalGiven() {
        return netCapitalLossToFirstYear != null
                || netCapitalLossToSecondYear != null
                || netCapitalLossToThirdYear != null;
    }

    /** From the first previous year's line to the third's, as given. */
    public static T1ALossCarryback of(List<Money> nonCapital, List<Money> netCapital) {
        return T1ALossCarryback.builder()
                .nonCapitalLossToFirstYear(nonCapital.get(0))
                .nonCapitalLossToSecondYear(nonCapital.get(1))
                .nonCapitalLossToThirdYear(nonCapital.get(2))
                .netCapitalLossToFirstYear(netCapital.get(0))
                .netCapitalLossToSecondYear(netCapital.get(1))
                .netCapitalLossToThirdYear(netCapital.get(2))
                .build();
    }

    /** The non-capital lines as given, the first previous year's first. */
    T1ALossCarryback givingNonCapital(List<Money> lines) {
        return toBuilder()
                .nonCapitalLossToFirstYear(lines.get(0))
                .nonCapitalLossToSecondYear(lines.get(1))
                .nonCapitalLossToThirdYear(lines.get(2))
                .build();
    }

    /** The net capital lines as given, the first previous year's first. */
    T1ALossCarryback givingNetCapital(List<Money> lines) {
        return toBuilder()
                .netCapitalLossToFirstYear(lines.get(0))
                .netCapitalLossToSecondYear(lines.get(1))
                .netCapitalLossToThirdYear(lines.get(2))
                .build();
    }

    /**
     * What the form grants of the lines: their total no more than the year's {@code nonCapitalLoss} and {@code
     * netCapitalLoss} ({@link CarryBackWindow#granted}, a cut falling on the last lines).
     */
    T1ALossCarryback within(Money nonCapitalLoss, Money netCapitalLoss) {
        return of(
                CarryBackWindow.granted(nonCapitalLosses(), nonCapitalLoss),
                CarryBackWindow.granted(netCapitalLosses(), netCapitalLoss));
    }

    /** The non-capital loss carried back, all three years. */
    @JsonIgnore
    @FormLine(form = Form.T1A, line = "M", name = "Total non-capital loss carried back", precision = Precision.CENTS)
    public Money nonCapitalLoss() {
        return Money.sum(nonCapitalLosses());
    }

    /** The net capital loss carried back, all three years. */
    @JsonIgnore
    @FormLine(form = Form.T1A, line = "S", name = "Total net capital loss carried back", precision = Precision.CENTS)
    public Money netCapitalLoss() {
        return Money.sum(netCapitalLosses());
    }

    @JsonIgnore
    public boolean isNone() {
        return !nonCapitalLoss().isPositive() && !netCapitalLoss().isPositive();
    }
}
