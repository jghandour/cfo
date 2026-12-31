package com.jagsits.financial.accounting.gifi;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.Engine;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Whole-dollar GIFI Schedules 100 (Balance Sheet, balanced so line 2599 equals line 3640) and 125 (Income Statement),
 * with optional reconciliation of line 9999 against T2 Schedule 1 line A.
 */
@Builder(toBuilder = true)
public record GifiResponse(
        Engine engine,
        List<Warning> warnings,
        BalanceSheet schedule100,
        IncomeStatement schedule125,
        @Nullable Schedule1Reconciliation schedule1Reconciliation)
        implements Warned<GifiResponse> {

    @Override
    public GifiResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public GifiResponse {
        requireNonNull(engine);
        warnings = List.copyOf(warnings);
        requireNonNull(schedule100);
        requireNonNull(schedule125);
    }

    /**
     * One aggregated GIFI line showing its cent-exact book sum and whole-dollar GIFI amount (including any rounding
     * adjustment on the chosen rounding line).
     */
    @Builder(toBuilder = true)
    public record RoundedLine(
            String code, @Planner Money bookAmount, @Planner Money gifiAmount) {

        public RoundedLine {
            requireNonNull(code);
            requireNonNull(bookAmount);
            requireNonNull(gifiAmount);
        }
    }

    /**
     * T2 Schedule 100 (Balance Sheet Information) in whole dollars, balanced so {@code totalAssets} (line 2599) equals
     * {@code totalLiabilitiesAndEquity} (line 3640). {@code roundingLineApplied} is {@code null} when the rounded lines
     * already balance without adjustment.
     */
    @Builder(toBuilder = true)
    public record BalanceSheet(
            Form form,
            List<RoundedLine> assets,

            @FormLine(form = Form.T2_SCHEDULE_100, line = "2599", name = "Total assets", precision = Precision.DOLLARS)
            Money totalAssets,

            List<RoundedLine> liabilities,

            @FormLine(
                    form = Form.T2_SCHEDULE_100,
                    line = "3499",
                    name = "Total liabilities",
                    precision = Precision.DOLLARS)
            Money totalLiabilities,

            List<RoundedLine> equity,

            @FormLine(
                    form = Form.T2_SCHEDULE_100,
                    line = "3620",
                    name = "Total shareholder equity",
                    precision = Precision.DOLLARS)
            Money totalEquity,

            @FormLine(
                    form = Form.T2_SCHEDULE_100,
                    line = "3640",
                    name = "Total liabilities and shareholder equity",
                    precision = Precision.DOLLARS)
            Money totalLiabilitiesAndEquity,

            @Nullable String roundingLineApplied,
            @Planner Money roundingAdjustment) {

        public BalanceSheet {
            requireNonNull(form);
            assets = List.copyOf(assets);
            requireNonNull(totalAssets);
            liabilities = List.copyOf(liabilities);
            requireNonNull(totalLiabilities);
            equity = List.copyOf(equity);
            requireNonNull(totalEquity);
            requireNonNull(totalLiabilitiesAndEquity);
            requireNonNull(roundingAdjustment);
        }
    }

    /**
     * T2 Schedule 125 (Income Statement Information) in whole dollars for non-farming corporations without
     * extraordinary items: total revenue (line 8299), total expenses (line 9368), net income before taxes (line 9970),
     * income tax provisions (lines 9990/9995), and net income / loss (line 9999).
     */
    @Builder(toBuilder = true)
    public record IncomeStatement(
            Form form,
            List<RoundedLine> revenue,

            @FormLine(form = Form.T2_SCHEDULE_125, line = "8299", name = "Total revenue", precision = Precision.DOLLARS)
            Money totalRevenue,

            List<RoundedLine> expenses,

            @FormLine(
                    form = Form.T2_SCHEDULE_125,
                    line = "9368",
                    name = "Total expenses",
                    precision = Precision.DOLLARS)
            Money totalExpenses,

            @FormLine(
                    form = Form.T2_SCHEDULE_125,
                    line = "9970",
                    name = "Net income/loss before taxes and extraordinary items",
                    precision = Precision.DOLLARS)
            Money netIncomeBeforeTaxes,

            List<RoundedLine> incomeTaxes,
            @Planner Money totalIncomeTaxes,

            @FormLine(
                    form = Form.T2_SCHEDULE_125,
                    line = "9999",
                    name = "Net income/loss after taxes and extraordinary items",
                    precision = Precision.DOLLARS)
            Money netIncome) {

        public IncomeStatement {
            requireNonNull(form);
            revenue = List.copyOf(revenue);
            requireNonNull(totalRevenue);
            expenses = List.copyOf(expenses);
            requireNonNull(totalExpenses);
            requireNonNull(netIncomeBeforeTaxes);
            incomeTaxes = List.copyOf(incomeTaxes);
            requireNonNull(totalIncomeTaxes);
            requireNonNull(netIncome);
        }
    }

    /**
     * Reconciliation of GIFI Schedule 125 net income (line 9999) against T2 Schedule 1 line A. {@code difference} is
     * {@code schedule1LineA - gifiNetIncome}.
     */
    @Builder(toBuilder = true)
    public record Schedule1Reconciliation(
            @FormLine(
                    form = Form.T2_SCHEDULE_125,
                    line = "9999",
                    name = "Net income/loss after taxes and extraordinary items",
                    precision = Precision.DOLLARS)
            Money gifiNetIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_1,
                    line = "A",
                    name = "Net income (loss) after taxes and extraordinary items",
                    precision = Precision.DOLLARS)
            Money schedule1LineA,

            @Planner Money difference,
            boolean matched) {

        public Schedule1Reconciliation {
            requireNonNull(gifiNetIncome);
            requireNonNull(schedule1LineA);
            requireNonNull(difference);
        }
    }
}
