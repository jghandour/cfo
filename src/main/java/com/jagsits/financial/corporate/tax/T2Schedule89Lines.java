package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;

/**
 * Schedule 89: the capital dividends that became payable in the year (Part 2B, column 8) and the capital dividend
 * account at the year end (Part 7, s. 89(1) "capital dividend account"), after them.
 *
 * @param woundUpSubsidiaries     a row of Part 2A for each subsidiary wound up into it in the year (s. 87(2)(z.1),
 *                                read by s. 88(1)(e.2))
 * @param capitalDividendsPayable a row of Part 2B for each day capital dividends became payable, in date order
 * @param balance                 430: nil at least
 */
@Builder(toBuilder = true)
public record T2Schedule89Lines(
        List<WoundUpSubsidiary> woundUpSubsidiaries,

        List<CapitalDividendsPayable> capitalDividendsPayable,

        @FormLine(form = Form.T2_SCHEDULE_89, line = "430", name = "CDA balance", precision = Precision.DOLLARS)
        Money balance)
        implements Deflatable<T2Schedule89Lines> {

    public T2Schedule89Lines {
        woundUpSubsidiaries = List.copyOf(woundUpSubsidiaries);
        capitalDividendsPayable = List.copyOf(capitalDividendsPayable);
        requireNonNull(balance);
    }

    @Override
    public T2Schedule89Lines deflate(Factor inflationFactor) {
        return builder()
                .woundUpSubsidiaries(woundUpSubsidiaries.stream()
                        .map(row -> row.deflate(inflationFactor))
                        .toList())
                .capitalDividendsPayable(capitalDividendsPayable.stream()
                        .map(row -> row.deflate(inflationFactor))
                        .toList())
                .balance(balance.deflate(inflationFactor))
                .build();
    }

    /**
     * A row of Part 2B: the day (column 1, line 100's "relevant date") and all the capital dividends that became payable
     * on it (column 8, s. 83(2)).
     */
    @Builder(toBuilder = true)
    public record CapitalDividendsPayable(
            @FormLine(form = Form.T2_SCHEDULE_89, line = "100", name = "Tax year-end or relevant date")
            LocalDate date,

            @FormLine(
                    form = Form.T2_SCHEDULE_89,
                    line = "160",
                    name = "Capital dividends payable per subsection 83(2)",
                    precision = Precision.DOLLARS)
            Money capitalDividends)
            implements Deflatable<CapitalDividendsPayable> {

        public CapitalDividendsPayable {
            requireNonNull(date);
            requireNonNull(capitalDividends);
        }

        @Override
        public CapitalDividendsPayable deflate(Factor inflationFactor) {
            return toBuilder()
                    .capitalDividends(capitalDividends.deflate(inflationFactor))
                    .build();
        }
    }

    /**
     * A row of Part 2A: a subsidiary wound up into the corporation, its capital dividend account's components the
     * corporation's, deemed the same corporation (s. 87(2)(z.1), read by s. 88(1)(e.2)); its capital dividends paid to
     * the corporation are in neither 086 here nor its own capital dividends received.
     *
     * @param corporationId the subsidiary
     */
    @Builder(toBuilder = true)
    public record WoundUpSubsidiary(
            CorporationId corporationId,

            @FormLine(
                    form = Form.T2_SCHEDULE_89,
                    line = "084",
                    name = "Non-taxable portion of capital gains and non-deductible portion of capital losses per"
                            + " paragraph 89(1)(a)",
                    precision = Precision.CENTS)
            Money capitalGains,

            @FormLine(
                    form = Form.T2_SCHEDULE_89,
                    line = "086",
                    name = "Capital dividends received per paragraph 89(1)(b)",
                    precision = Precision.CENTS)
            Money capitalDividendsReceived,

            @FormLine(
                    form = Form.T2_SCHEDULE_89,
                    line = "088",
                    name = "Net proceeds of a life insurance policy per paragraph 89(1)(d)",
                    precision = Precision.CENTS)
            Money lifeInsurance,

            @FormLine(
                    form = Form.T2_SCHEDULE_89,
                    line = "094",
                    name = "Capital dividends payable per subsection 83(2)",
                    precision = Precision.CENTS)
            Money capitalDividendsPayable)
            implements Deflatable<WoundUpSubsidiary> {

        public WoundUpSubsidiary {
            requireNonNull(corporationId);
            requireNonNull(capitalGains);
            requireNonNull(capitalDividendsReceived);
            requireNonNull(lifeInsurance);
            requireNonNull(capitalDividendsPayable);
        }

        @Override
        public WoundUpSubsidiary deflate(Factor inflationFactor) {
            return toBuilder()
                    .capitalGains(capitalGains.deflate(inflationFactor))
                    .capitalDividendsReceived(capitalDividendsReceived.deflate(inflationFactor))
                    .lifeInsurance(lifeInsurance.deflate(inflationFactor))
                    .capitalDividendsPayable(capitalDividendsPayable.deflate(inflationFactor))
                    .build();
        }
    }
}
