package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A level on a line of one return at which its tax's rate may change as its income rises: where a rate falls (the top
 * of a ramp, the end of a phase-out), the couple's tax stops being convex in the pension split, so the split's search
 * cuts its range there (docs/model/personal-tax.md, Pension split stability); where it rises, a province reading the
 * federal tax may see its own fall. Each is a line and a level, never an offset of the income: a split maps to it
 * through the return's own chain of lines.
 *
 * @param provision the rule the level is of, as a message names it
 * @param line      the return's figure, which never falls as its income rises
 * @param level     the line's value at the change: the return is past it where the line is at least the level
 * @param when      where the change is a fall only while the return is past another level too (one that never turns
 *     back as the income rises): it is cut only where that holds at the range's end of higher income; null always
 * @param guide     where the line holds still on either side of its level (a premium's flat tiers), a line moving with
 *     the income throughout and the value it takes about the change, to find it by: null where the line itself does
 */
@Builder(toBuilder = true)
record RateChange(
        String provision,
        Function<PersonalTax, Money> line,
        Money level,
        @Nullable Predicate<PersonalTax> when,
        @Nullable Guide guide) {

    RateChange {
        requireNonNull(provision);
        requireNonNull(line);
        requireNonNull(level);
    }

    /**
     * A line moving with the income throughout, and its value about where the change's line reaches its level: what the
     * split's cut is looked for by, the change's own line deciding it.
     */
    @Builder(toBuilder = true)
    record Guide(Function<PersonalTax, Money> line, Money level) {

        Guide {
            requireNonNull(line);
            requireNonNull(level);
        }

        /**
         * Where {@code rate} of the line over {@code from}, written to the nearer cent, reaches {@code amount}: the
         * first cent of the line there, half a cent short of the amount at the rate.
         */
        static Guide reaching(Function<PersonalTax, Money> line, Money from, Money amount, Rate rate) {
            return Guide.builder()
                    .line(line)
                    .level(from.plus(amount.toWorking()
                            .minus(HALF_CENT)
                            .dividedBy(rate)
                            .toMoney(Precision.CENTS, RoundingMode.CEILING)))
                    .build();
        }

        private static final WorkingMoney HALF_CENT = WorkingMoney.of(new BigDecimal("0.005"));
    }

    /** Whether the return is at or past the level. */
    boolean reached(PersonalTax tax) {
        return !line.apply(tax).isLessThan(level);
    }
}
