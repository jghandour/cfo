package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The Schedule 6 a corporation's T2 request files: the capital property calculator's of its trades (parts A, C and D)
 * and the rows the plan books beside it, each written in dollars, half up.
 *
 * @param capitalProperty the capital property calculator's; none where its trades gave no row
 * @param rows            its closing subsidiaries' shares (Part 1, A), real estate dispositions (Part 2, B), each
 *                        fund's capital gains distribution (T3 box 21, Part 4, D) and anything else among the gains the
 *                        book has (a row of Part 4)
 */
@Builder(toBuilder = true)
public record FiledSchedule6(CapitalPropertyResponse.@Nullable Schedule6 capitalProperty, List<Row> rows) {

    public FiledSchedule6 {
        rows = List.copyOf(rows);
    }

    public static FiledSchedule6Builder builder() {
        return new FiledSchedule6Builder().rows(List.of());
    }

    /** A row of the part it's on, at the cent as booked: it's written in dollars. */
    @Builder(toBuilder = true)
    public record Row(
            Part part,

            @Statute(act = Act.INCOME_TAX_ACT, section = "39(1)(a)", name = "Capital gain")
            Money amount) {

        public Row {
            requireNonNull(part);
            requireNonNull(amount);
        }

        public Money written() {
            return amount.roundedToDollar();
        }
    }

    /** Schedule 6's parts a plan's rows go on: A (shares), B (real estate) and D (other properties). */
    public enum Part {
        SHARES,
        REAL_ESTATE,
        OTHER_PROPERTIES
    }

    /** As a rework takes the capital property calculator's again, the rows booked beside it the same. */
    FiledSchedule6 withCapitalProperty(CapitalPropertyResponse.@Nullable Schedule6 now) {
        return toBuilder().capitalProperty(now).build();
    }

    public Optional<CapitalPropertyResponse.Schedule6> findCapitalProperty() {
        return Optional.ofNullable(capitalProperty);
    }

    /** The parts as the T2 request gives them: the calculator's lines with the rows written. */
    T2Schedule6Parts parts() {
        var parts = CapitalPropertyParts.of(capitalProperty);
        for (var row : rows) {
            parts = switch (row.part()) {
                case SHARES -> parts.withShares(parts.getShares().plus(row.written()));
                case REAL_ESTATE -> parts.withRealEstate(parts.getRealEstate().plus(row.written()));
                case OTHER_PROPERTIES ->
                    parts.withOtherProperties(parts.getOtherProperties().plus(row.written()));
            };
        }
        return parts;
    }
}
