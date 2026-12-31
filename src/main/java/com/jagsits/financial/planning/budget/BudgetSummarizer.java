package com.jagsits.financial.planning.budget;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.BudgetItemId;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

public interface BudgetSummarizer {

    BudgetSummary summarize(BudgetSummaryRequest request);

    /** In the dollars the amounts were entered in (no inflation applied). */
    @With
    @Builder(toBuilder = true)
    record BudgetSummary(Section expenses, Section transfers, List<Warning> warnings) implements Warned<BudgetSummary> {

        @Override
        public BudgetSummary withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static BudgetSummaryBuilder builder() {
            return new BudgetSummaryBuilder().warnings(List.of());
        }

        public BudgetSummary {
            warnings = List.copyOf(warnings);
            requireNonNull(expenses);
            requireNonNull(transfers);
        }

        /**
         * One section's lines and their sums.
         *
         * @param annualByGroup  the recurring items' sum by their group; none without any
         * @param oneTimeByGroup the SINGLE items' sum by their group; none without any
         */
        @With
        @Builder(toBuilder = true)
        public record Section(
                List<Line> lines,
                @Planner Money annualTotal,
                @Planner Money oneTimeTotal,
                @Nullable GroupTotals annualByGroup,
                @Nullable GroupTotals oneTimeByGroup) {

            public Section {
                lines = List.copyOf(lines);
                requireNonNull(annualTotal);
                requireNonNull(oneTimeTotal);
            }
        }

        /**
         * One budget item, as a year of it.
         *
         * @param annualAmount amount × typical payments per year; for SINGLE, the one payment. Null when amount or
         *                     frequency is missing.
         */
        @With
        @Builder(toBuilder = true)
        public record Line(
                BudgetItemId id,
                @Planner @Nullable Money annualAmount,
                @Nullable Integer paymentsPerYear,
                boolean oneTime) {

            public Line {
                requireNonNull(id);
            }
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class BudgetSummaryRequest {

        @Builder.Default
        List<Expense> expenses = List.of();

        @Builder.Default
        List<Transfer> transfers = List.of();
    }
}
