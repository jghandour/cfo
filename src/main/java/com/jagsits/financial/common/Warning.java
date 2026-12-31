package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.Id;
import java.math.BigDecimal;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * {@code code} is stable (SPOUSAL_ATTRIBUTION, TFSA_OVER_CONTRIBUTION); {@code about} names what it concerns, of any
 * kind; the message holds no amount, the page shows {@code amount}. A warning on the request itself (an amount typed
 * finer than its form's line, AMOUNT_TAKEN_AT_FORM_PRECISION) has no {@code year}: it gives the {@code path} into the
 * request and the amount as {@code typed} and as {@code taken}, plain decimals (a Money would leave out a cent's
 * fraction).
 */
@Builder(toBuilder = true)
public record Warning(
        @Nullable Year year,
        String code,
        List<Id> about,
        @Nullable @Planner Money amount,
        String message,
        @Nullable String path,
        @Nullable BigDecimal typed,
        @Nullable BigDecimal taken)
        implements Deflatable<Warning> {

    public Warning {
        requireNonNull(code);
        about = List.copyOf(about);
        requireNonNull(message);
    }

    public static Warning of(Year year, String code, List<Id> about, String message) {
        return Warning.builder()
                .year(year)
                .code(code)
                .about(about)
                .message(message)
                .build();
    }

    @Override
    public Warning deflate(Factor inflationFactor) {
        return toBuilder()
                .amount(Deflatable.deflateNullable(amount, inflationFactor))
                .build();
    }
}
