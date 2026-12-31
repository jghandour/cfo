package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

public interface PassiveIncomePlanner extends Calculator {
    PassiveIncomePlan plan(PassiveIncomeRequest request);

    /**
     * How passive income this year shrinks next year's federal business limit, and the corporate tax that costs. The
     * law's figures are the corporate tax calculator's lines: this year's Schedule 7, whose line 745 is the adjusted
     * aggregate investment income, and next year's T2 lines 410 to 428 at it. The rest is the planner's: the levels it
     * tries and what each costs.
     *
     * @param threshold                    adjusted aggregate investment income above which the limit shrinks
     * @param schedule7                    this year's Schedule 7 on the investment income and the portfolio's
     * @param businessLimit                next year's business limit and its reductions at this year's adjusted
     *                                     aggregate investment income
     * @param eliminatedAt                 adjusted aggregate investment income at which next year's line 426 reaches
     *                                     nil (the threshold where it's nil there already)
     * @param extraTax                     extra corporate tax next year from the grind at this year's passive income
     * @param marginalCost                 extra tax on the next dollar of passive income (0 below the threshold or
     *                                     once the limit is gone)
     * @param extraTaxAfterPersonalTax     extraTax once the business income is paid out at the shareholder's rates
     *                                     (null without them)
     * @param marginalCostAfterPersonalTax marginalCost the same way
     * @param levels                       next year at a range of passive incomes: the threshold, steps to
     *                                     elimination, and this year's
     */
    @With
    @Builder(toBuilder = true)
    record PassiveIncomePlan(
            Engine engine,
            Province province,
            Year year,

            @Statute(act = Act.INCOME_TAX_ACT, section = "125(5.1)", name = "Business limit reduction")
            Money threshold,

            T2Schedule7.Lines schedule7,
            BusinessLimits.Lines businessLimit,

            @Planner Money eliminatedAt,
            @Planner Money extraTax,
            @Planner Money marginalCost,
            @Nullable @Planner Money extraTaxAfterPersonalTax,
            @Nullable @Planner Money marginalCostAfterPersonalTax,
            @Nullable PortfolioSize portfolio,
            List<Level> levels,
            List<Warning> warnings)
            implements Warned<PassiveIncomePlan> {

        @Override
        public PassiveIncomePlan withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static PassiveIncomePlanBuilder builder() {
            return new PassiveIncomePlanBuilder().warnings(List.of());
        }

        public PassiveIncomePlan {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(province);
            requireNonNull(year);
            requireNonNull(threshold);
            requireNonNull(schedule7);
            requireNonNull(businessLimit);
            requireNonNull(eliminatedAt);
            requireNonNull(extraTax);
            requireNonNull(marginalCost);
            levels = List.copyOf(levels);
        }

        @JsonProperty
        public Year businessLimitYear() {
            return year.plusYears(1);
        }

        /** More passive income that can be earned before the limit starts to shrink. */
        @Planner
        @JsonProperty
        public Money headroom() {
            return threshold
                    .minus(schedule7.adjustedAggregateInvestmentIncome())
                    .atLeastZero();
        }

        /**
         * The portfolio sizes at which the passive-income grind starts and ends, taking the portfolio's adjusted
         * aggregate investment income as in proportion to its balance.
         *
         * @param incomeRate           adjusted aggregate investment income per dollar invested (Schedule 7's on the
         *                             portfolio's yields alone)
         * @param balanceAtThreshold   portfolio balance at which the limit starts to shrink (null when the portfolio
         *                             earns none)
         * @param balanceAtElimination portfolio balance at which the limit is gone
         */
        @With
        @Builder(toBuilder = true)
        public record PortfolioSize(
                @Planner Rate incomeRate,
                @Nullable @Planner Money balanceAtThreshold,
                @Nullable @Planner Money balanceAtElimination) {

            public PortfolioSize {
                requireNonNull(incomeRate);
            }
        }

        /**
         * One level of passive income and what it costs next year: the corporate tax calculator's return for next year
         * with that adjusted aggregate investment income, and the extra tax.
         *
         * @param adjustedAggregateInvestmentIncome the level tried: this year's adjusted aggregate investment income
         * @param current                           true for this year's passive income
         * @param businessLimit                     next year's reduced business limit at it
         * @param passiveIncomeReduction            next year's passive income grind at it, apart from the taxable
         *                                          capital's (line 422 is the greater)
         * @param smallBusinessIncome               active business income taxed at the small business rate (federal)
         *                                          next year
         * @param fullRateTaxableIncome             active business income taxed at the general rate (federal) next year
         * @param businessTax                       federal + provincial tax on next year's active business income
         * @param extraTax                          businessTax less the tax with no grind
         * @param gripAdded                         GRIP the general-rate income adds (eligible dividends it allows),
         *                                          offsetting part of the cost at payout
         * @param extraTaxAfterPersonalTax          extraTax once the business income left after tax is paid out as
         *                                          dividends at the shareholder's rates: the corporate tax less the
         *                                          personal tax it saves on the smaller dividends, less what the added
         *                                          GRIP saves paying them as eligible ones (null without the rates)
         */
        @With
        @Builder(toBuilder = true)
        public record Level(
                @Statute(act = Act.INCOME_TAX_ACT, section = "125(7)", name = "Adjusted aggregate investment income")
                Money adjustedAggregateInvestmentIncome,

                boolean current,

                @FormLine(form = Form.T2, line = "426", name = "Reduced business limit", precision = Precision.DOLLARS)
                Money businessLimit,

                @FormLine(
                        form = Form.T2,
                        line = "G",
                        name = "Passive income business limit reduction",
                        precision = Precision.DOLLARS)
                Money passiveIncomeReduction,

                @Statute(
                        act = Act.INCOME_TAX_ACT,
                        section = "125(1)(a) to (c)",
                        name = "Income eligible for the small business deduction")
                Money smallBusinessIncome,

                @Statute(act = Act.INCOME_TAX_ACT, section = "123.4(1)", name = "Full rate taxable income")
                Money fullRateTaxableIncome,

                @Planner Money businessTax,
                @Planner Money extraTax,

                @FormLine(
                        form = Form.T2_SCHEDULE_53,
                        line = "190",
                        name = "After-tax income",
                        precision = Precision.DOLLARS)
                Money gripAdded,

                @Nullable @Planner Money extraTaxAfterPersonalTax) {

            public Level {
                requireNonNull(adjustedAggregateInvestmentIncome);
                requireNonNull(businessLimit);
                requireNonNull(passiveIncomeReduction);
                requireNonNull(smallBusinessIncome);
                requireNonNull(fullRateTaxableIncome);
                requireNonNull(businessTax);
                requireNonNull(extraTax);
                requireNonNull(gripAdded);
            }
        }
    }

    /**
     * An associated group's passive income this year and its active business income next year, to see how much passive
     * income it can earn before next year's small business limit shrinks, and what more costs.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @FromFirstStoredYear(PassiveIncomePlanner.class)
    class PassiveIncomeRequest implements YearsRead {

        /** The year the passive income is earned; the grind applies to the following year. */
        @Min(2000)
        @Max(2199)
        @Getter(AccessLevel.NONE)
        @Nullable
        Year year;

        @NotNull
        @PositiveOrZero
        @Given
        Money activeBusinessIncome;

        /** The group's taxable capital employed in Canada this year (it grinds the limit too). */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "181.2(1)", name = "Taxable capital employed in Canada")
        Money taxableCapital = Money.ZERO;

        /**
         * This year's investment income outside the portfolio (rents, interest, dividends, gains), as the T2 takes it:
         * Schedule 7 works out what of it, with the portfolio's, is adjusted aggregate investment income.
         */
        @NotNull
        @Valid
        @Builder.Default
        CorporateInvestmentIncome investmentIncome =
                CorporateInvestmentIncome.builder().build();

        /** This year's dividends outside the portfolio, as the corporate tax request has them: Schedule 3's rows. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "186(1)(a)", name = "Part IV tax on portfolio dividends")
        @Builder.Default
        List<@Valid @NotNull TaxableDividendReceived> dividendsReceived = List.of();

        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Portfolio portfolio;

        /**
         * The shareholder's marginal rates on dividends (the personal tax calculator's marginal-rates bands), for the
         * cost once the business income is paid out; none leaves it out.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        ShareholderRates shareholderRates;

        @NotNull
        @Builder.Default
        Province province = Province.DEFAULT;

        @Override
        public List<YearRead> yearsRead() {
            return findYear().map(year -> List.of(YearRead.of(year, "year"))).orElse(List.of());
        }

        public Optional<Year> findYear() {
            return Optional.ofNullable(year);
        }

        public Optional<Portfolio> findPortfolio() {
            return Optional.ofNullable(portfolio);
        }

        public Optional<ShareholderRates> findShareholderRates() {
            return Optional.ofNullable(shareholderRates);
        }

        @JsonIgnore
        public Year getYear() {
            return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
        }

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class ShareholderRates {
            /** Negative where the credit lowers the tax on the shareholder's other income. */
            @NotNull
            @DecimalMin("-1")
            @DecimalMax("1")
            @Given
            Rate eligibleDividendRate;

            @NotNull
            @DecimalMin("-1")
            @DecimalMax("1")
            @Given
            Rate nonEligibleDividendRate;
        }

        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Portfolio {
            @NotNull
            @PositiveOrZero
            @Given
            Money balance;
            /** Only the investment income counts: return of capital, foreign tax and unrealized growth don't. */
            @NotNull
            @Valid
            @Builder.Default
            Yields yields = Yields.NONE;
        }
    }
}
