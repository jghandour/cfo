package com.jagsits.financial.accounting.gifi;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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
 * Cent-exact corporate book balances grouped by 4-digit GIFI code, to produce whole-dollar T2 Schedules 100 and 125.
 * Multiple entries sharing a GIFI code in the same section are summed at cent precision before rounding to whole
 * dollars. Independent of any financial plan.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidGifiBooks
public class GifiRequest {

    /** Default Schedule 100 line that absorbs whole-dollar rounding differences (Retained earnings / deficit). */
    public static final String DEFAULT_ROUNDING_LINE = "3600";

    @NotEmpty
    List<@NotNull @Valid GifiLine> assets;

    @NotNull
    @Builder.Default
    List<@NotNull @Valid GifiLine> liabilities = List.of();

    @NotNull
    @Builder.Default
    List<@NotNull @Valid GifiLine> equity = List.of();

    @NotNull
    @Builder.Default
    List<@NotNull @Valid GifiLine> revenue = List.of();

    @NotNull
    @Builder.Default
    List<@NotNull @Valid GifiLine> expenses = List.of();

    /** Current and future income tax provisions (GIFI lines 9990, 9995), deducted after line 9970 to reach line 9999. */
    @NotNull
    @Builder.Default
    List<@NotNull @Valid GifiLine> incomeTaxes = List.of();

    @NotNull
    @Pattern(regexp = "\\d{4}", message = "must be a 4-digit GIFI code")
    @Builder.Default
    String roundingLine = DEFAULT_ROUNDING_LINE;

    @FormLine(
            form = Form.T2_SCHEDULE_1,
            line = "A",
            name = "Net income (loss) after taxes and extraordinary items",
            precision = Precision.DOLLARS)
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Money schedule1LineA;

    public Optional<Money> findSchedule1LineA() {
        return Optional.ofNullable(schedule1LineA);
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class GifiLine {

        @NotNull
        @Pattern(regexp = "\\d{4}", message = "must be a 4-digit GIFI code")
        String code;

        @NotNull
        @Given
        Money amount;
    }
}
