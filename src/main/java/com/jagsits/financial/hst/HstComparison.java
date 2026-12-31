package com.jagsits.financial.hst;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.Engine;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * A fiscal year of a business's HST by each method, its reporting and its election.
 *
 * @param simplified the simplified method for input tax credits (with the regular method)
 * @param reporting  how often returns are filed and paid, and annual filers' instalments
 * @param smallSupplier by the request's calendar quarters; empty when it gives none
 * @param fiscalYear    the year the request's fiscal year start makes; empty when it gives none
 * @param quickMethodElection the request's election by its days; empty without one or without a fiscal year
 * @param elections each election the request left out, as its policy chose it
 */
@With
@Builder(toBuilder = true)
public record HstComparison(
        Engine engine,
        Province province,

        @Statute(act = Act.EXCISE_TAX_ACT, section = "165(1) and (2)", name = "Harmonized sales tax rate")
        Rate rate,

        Regular regular,
        Quick quick,
        Simplified simplified,
        Reporting reporting,
        @Nullable SmallSupplier smallSupplier,
        @Nullable FiscalYear fiscalYear,
        @Nullable QuickMethodElection quickMethodElection,
        List<ElectionMade> elections,
        List<Warning> warnings)
        implements Warned<HstComparison> {

    @Override
    public HstComparison withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static HstComparisonBuilder builder() {
        return new HstComparisonBuilder().elections(List.of()).warnings(List.of());
    }

    public HstComparison {
        elections = List.copyOf(elections);
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        requireNonNull(province);
        requireNonNull(rate);
        requireNonNull(regular);
        requireNonNull(quick);
        requireNonNull(simplified);
        requireNonNull(reporting);
    }

    @JsonProperty
    public @Nullable QuickMethodSaving quickMethodSaving() {
        return quick.eligible() ? QuickMethodSaving.of(regular.netTax(), quick.netTax()) : null;
    }

    @Builder(toBuilder = true)
    public record QuickMethodSaving(boolean saves, @Planner Money amount) {
        public QuickMethodSaving {
            requireNonNull(amount);
        }

        static QuickMethodSaving of(Money regularNet, Money quickNet) {
            Money saving = regularNet.minus(quickNet);
            return QuickMethodSaving.builder()
                    .saves(saving.isPositive())
                    .amount(saving.abs())
                    .build();
        }
    }

    /**
     * The quick method's election (Streamlined Accounting (GST/HST) Regulations s. 16; ETA s. 227).
     *
     * @param totalThresholdAmount its threshold period's (s. 2(3)): last fiscal year's for one in effect at the year's
     *                             start (s. 15(3)(b)), else the lesser of the two four-quarter periods before the
     *                             quarter it takes effect in (s. 15(3)(a))
     * @param inEffectFrom         the day it applies from in the year; empty: not this year (over the limit, a business
     *                             that can't elect, or ended before)
     * @param lastDay              its last day in effect (s. 16(2), or the day before a revocation); empty: it carries
     *                             on past the year
     */
    @Builder(toBuilder = true)
    public record QuickMethodElection(
            @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
            Money totalThresholdAmount,

            @Nullable LocalDate inEffectFrom,
            @Nullable LocalDate lastDay) {
        public QuickMethodElection {
            requireNonNull(totalThresholdAmount);
        }
    }

    /** A fiscal year by its first and last days (ETA s. 123(1) "fiscal year", 243(1)(b)). */
    @Builder(toBuilder = true)
    public record FiscalYear(LocalDate start, LocalDate end) {
        public FiscalYear {
            requireNonNull(start);
            requireNonNull(end);
        }
    }

    /**
     * A reporting period of the year by its fiscal months, its days, and the day its return and its net tax are due
     * (ETA s. 238(1): three months after a fiscal year that is the period, (a)(iii); one month after any other, (b);
     * Interpretation Act s. 28), with the day it may be filed and paid past a holiday (s. 26).
     *
     * @param fromMonth its first fiscal month, from 1
     * @param toMonth   its last fiscal month
     * @param start     by the request's fiscal year; empty without one, and so are end and returnDue
     * @param gst34     its return, by the request's months, or the year's lines where the period is the fiscal year;
     *                  empty without months
     */
    @Builder(toBuilder = true)
    public record ReportingPeriod(
            Period period,
            int fromMonth,
            int toMonth,
            @Nullable LocalDate start,
            @Nullable LocalDate end,
            @Nullable DueDay returnDue,
            @Nullable Gst34 gst34) {
        public ReportingPeriod {
            requireNonNull(period);
        }
    }

    /** The method a return's net tax is determined by. */
    public enum Method {
        /** ETA s. 225(1). */
        REGULAR,
        /** The Streamlined Accounting (GST/HST) Regulations s. 17(1). */
        QUICK
    }

    /**
     * A reporting period's return (GST34; RC4022, and RC4058 by the quick method): its lines on its own months'
     * amounts, each rounded as the return writes it.
     *
     * @param method                the method in effect during it (the regulations' s. 17(1): the quick method's
     *                              formula for a period during which the election is in effect)
     * @param remittedOnRevenue     by the quick method, line 101 at the remittance rate; empty by the regular
     * @param ineligibleSuppliesTax by the quick method, the HST on its sales of real property and capital assets,
     *                              remitted in full (s. 17(1)'s B); empty by the regular
     * @param adjustmentsAdded      by the regular method, the year's first period's: the s. 236(1) addition for last
     *                              fiscal year's meals credits (ETA s. 236(1.1)(c)), or this year's where the period is
     *                              the fiscal year ((b))
     * @param adjustmentsDeducted   by the quick method, the 1% credit on the period's net specified supplies, to the
     *                              fiscal year's first $30,000 (s. 17(1), D(b), (c)), for an election in effect on the
     *                              year's first day (D(a))
     */
    @Builder(toBuilder = true)
    public record Gst34(
            Method method,

            @FormLine(form = Form.GST34, line = "101", name = "Sales and other revenue", precision = Precision.DOLLARS)
            Money salesAndOtherRevenue,

            @FormLine(
                    form = Form.GST34_QUICK_METHOD,
                    line = "103 Step 1",
                    name = "Line 101 at the remittance rate",
                    precision = Precision.CENTS)
            @Nullable
            Money remittedOnRevenue,

            @FormLine(
                    form = Form.GST34_QUICK_METHOD,
                    line = "103 Step 2",
                    name = "GST/HST on supplies not eligible",
                    precision = Precision.CENTS)
            @Nullable
            Money ineligibleSuppliesTax,

            @FormLine(
                    form = Form.GST34,
                    line = "103",
                    name = "GST/HST collected or collectible",
                    precision = Precision.CENTS)
            Money collected,

            @FormLine(form = Form.GST34, line = "104", name = "Adjustments to be added", precision = Precision.CENTS)
            Money adjustmentsAdded,

            @FormLine(
                    form = Form.GST34,
                    line = "106",
                    name = "GST/HST paid or payable (ITCs)",
                    precision = Precision.CENTS)
            Money inputTaxCredits,

            @FormLine(form = Form.GST34, line = "107", name = "Adjustments to be deducted", precision = Precision.CENTS)
            Money adjustmentsDeducted) {

        public Gst34 {
            requireNonNull(method);
            requireNonNull(salesAndOtherRevenue);
            requireNonNull(collected);
            requireNonNull(adjustmentsAdded);
            requireNonNull(inputTaxCredits);
            requireNonNull(adjustmentsDeducted);
        }

        @JsonProperty
        @FormLine(
                form = Form.GST34,
                line = "105",
                name = "Total GST/HST and adjustments for the period",
                precision = Precision.CENTS)
        public Money totalTaxAndAdjustments() {
            return collected.plus(adjustmentsAdded);
        }

        @JsonProperty
        @FormLine(form = Form.GST34, line = "108", name = "Total ITCs and adjustments", precision = Precision.CENTS)
        public Money totalCreditsAndAdjustments() {
            return inputTaxCredits.plus(adjustmentsDeducted);
        }

        @JsonProperty
        @FormLine(form = Form.GST34, line = "109", name = "Net tax", precision = Precision.CENTS)
        public Money netTax() {
            return totalTaxAndAdjustments().minus(totalCreditsAndAdjustments());
        }
    }

    /**
     * An annual filer's quarterly instalment (ETA s. 237(1)) and its two days, neither without the fiscal calendar.
     *
     * @param dueDate     one month after its fiscal quarter (s. 237(1); Interpretation Act s. 28)
     * @param paymentDate the day it may be paid: the due date, or the next day that isn't a holiday where it is one
     *                    (Interpretation Act s. 26)
     */
    @Builder(toBuilder = true)
    public record Instalment(
            @Nullable LocalDate dueDate,
            @Nullable LocalDate paymentDate,

            @Statute(act = Act.EXCISE_TAX_ACT, section = "237(1)", name = "Instalments")
            Money amount) {
        public Instalment {
            requireNonNull(amount);
        }
    }

    public enum Period {
        MONTHLY,
        QUARTERLY,
        ANNUAL
    }

    /**
     * Whether it's a small supplier (ETA s. 148), by the request's calendar quarters, the quarters before them having
     * had none.
     *
     * @param smallSupplier        throughout the quarters given
     * @param notSmallSupplierFrom the day it stops being one: the supply that takes a quarter over the limit
     *                             (s. 148(2)), else the second month of the first quarter whose last four quarters are
     *                             over it (s. 148(1)), that quarter the one after the last given at the latest. From
     *                             it, it must be registered (s. 240(1)) and charges the tax; empty: no quarter given
     *                             ends it
     */
    @Builder(toBuilder = true)
    public record SmallSupplier(
            boolean smallSupplier, @Nullable LocalDate notSmallSupplierFrom, List<CalendarQuarter> quarters) {
        public SmallSupplier {
            quarters = List.copyOf(quarters);
        }
    }

    /**
     * A calendar quarter's taxable supplies, with the associates'.
     *
     * @param lastFourQuarters this one's and the three before it's: the four that s. 148(1) tests for the quarter after
     */
    @Builder(toBuilder = true)
    public record CalendarQuarter(
            Year year,
            int quarter,

            @Statute(act = Act.EXCISE_TAX_ACT, section = "148(2)", name = "Small supplier exception")
            Money taxableSupplies,

            @Statute(act = Act.EXCISE_TAX_ACT, section = "148(1)", name = "Small suppliers")
            Money lastFourQuarters) {

        public CalendarQuarter {
            requireNonNull(year);
            requireNonNull(taxableSupplies);
            requireNonNull(lastFourQuarters);
        }
    }

    /**
     * The reporting period by the threshold amount (last fiscal year's taxable supplies made in Canada before HST,
     * without exports, with associated businesses': ETA s. 249(1)) and the periods that can be elected instead.
     *
     * @param electablePeriods           the periods it may elect instead (ETA ss. 246 to 248)
     * @param period                     without an election: last year's annual or monthly period carried over where
     *                                   the threshold amount allows it (ETA s. 245(2)(a)(ii), (b)(ii)), else monthly
     *                                   over the top threshold (s. 245(2)(b)(i)) and quarterly under it (s. 245(2)(c))
     * @param returnDueMonthsAfterPeriod the period's returns, and their payments, are due this many months after it
     *                                   ends
     * @param netTax                     this year's net tax, by the method used (the quick method's when it's allowed
     *                                   and lower)
     * @param annual                     when it may file annually; empty when it can't
     * @param monthlyFromQuarter         when a later fiscal quarter's threshold amount (the year's supplies made in
     *                                   Canada in the quarters before it, ETA s. 249(2), by the request's quarters,
     *                                   else the year's spread evenly) is over the top threshold, the period is monthly
     *                                   from that quarter (s. 245(2)(b)(i), a quarterly election ending, s. 247(2)(b));
     *                                   empty: it isn't, or the period is monthly already
     * @param periods                    the year's reporting periods, with the request's fiscal year or months; empty
     *                                   without either
     */
    @With
    @Builder(toBuilder = true)
    public record Reporting(
            @Statute(act = Act.EXCISE_TAX_ACT, section = "249(1)", name = "Threshold amount")
            Money thresholdAmount,

            Period period,
            List<Period> electablePeriods,
            int returnDueMonthsAfterPeriod,

            @Planner Money netTax,

            @Nullable Annual annual,
            @Nullable Integer monthlyFromQuarter,
            List<ReportingPeriod> periods) {

        public Reporting {
            requireNonNull(thresholdAmount);
            requireNonNull(period);
            electablePeriods = List.copyOf(electablePeriods);
            requireNonNull(netTax);
            periods = List.copyOf(periods);
        }
    }

    /**
     * Filing annually, which a business at or under the annual threshold may elect (ETA s. 248(1)) or keeps from an
     * annual period last year (s. 245(2)(a)(ii), the reporting period then): CRA gives it to most small businesses when
     * they register. An annual filer pays quarterly instalments when its instalment base, the lesser of the period's
     * net tax and last year's, reaches the threshold (s. 237(2), (3)); its return is GST34's lines 109 to 115.
     *
     * @param returnDueMonthsAfterPeriod the return, and its payment, are due this many months after the fiscal year
     * @param lastQuarter                           when the second or third fiscal quarter's threshold amount (the
     *                                              year's supplies made in Canada in the quarters before it, ETA s.
     *                                              249(2)) is over the annual threshold, the annual period ends before
     *                                              that quarter (s. 248(2)(b)): the quarters up to this one are a
     *                                              reporting period of their own (s. 248(3)), and the rest of the year
     *                                              has quarterly returns (s. 245(2)(c)), monthly from
     *                                              monthlyFromQuarter. By the request's quarters, else the year's
     *                                              spread evenly; empty: annual all year
     * @param shortPeriodReturnDueMonthsAfterPeriod with lastQuarter, the quarters' own period's return is due this many
     *                                 months after it, not being a fiscal year (s. 238(1)(b))
     * @param netTax                   the annual period's net tax, by the year's method: the year's, or with
     *                                 lastQuarter the quarters' own period's, its sales by the request's quarters (else
     *                                 the year's spread evenly), its input tax credits by the quarters' purchases (else
     *                                 spread evenly); the meals' addition is the period's after the fiscal year (ETA
     *                                 s. 236(1.1)(c))
     * @param instalmentsRequired      the instalment base at or above the threshold (s. 237(3))
     * @param instalment                            each quarterly instalment for each quarter it files annually, a
     *                                              quarter of the instalment base (s. 237(1)(a)): the lesser of the
     *                                              period's net tax (with lastQuarter annualized, × 365 / its days,
     *                                              s. 237(2)(a)(i): by the fiscal year's dates, else its quarters of a
     *                                              365-day year) and last year's (s. 237(2)(b); not given: this
     *                                              year's); nil under the threshold
     * @param end                      the annual period's last day, by the request's fiscal year; empty without one
     * @param returnDue                its return's day (s. 238(1)(a)(iii), or (b) when it ends before the year does),
     *                                 and the day it may be filed and paid past a holiday (Interpretation Act s. 26)
     * @param instalments              each fiscal quarter's ending in the period, due one month after it (s. 237(1));
     *                                 without a fiscal year, undated
     */
    @With
    @Builder(toBuilder = true)
    public record Annual(
            int returnDueMonthsAfterPeriod,
            @Nullable Integer lastQuarter,
            @Nullable Integer shortPeriodReturnDueMonthsAfterPeriod,

            @FormLine(form = Form.GST34, line = "109", name = "Net tax", precision = Precision.CENTS)
            Money netTax,

            boolean instalmentsRequired,

            @Statute(act = Act.EXCISE_TAX_ACT, section = "237(1)", name = "Instalments")
            Money instalment,

            int instalmentDueMonthsAfterQuarter,
            @Nullable LocalDate end,
            @Nullable DueDay returnDue,
            List<Instalment> instalments) {

        public Annual {
            requireNonNull(netTax);
            requireNonNull(instalment);
            instalments = List.copyOf(instalments);
        }

        /** Paid as due (RC4022: "the total amount of the quarterly instalments you paid in the year"). */
        @JsonProperty
        @FormLine(
                form = Form.GST34,
                line = "110",
                name = "Instalment and other annual filer payments",
                precision = Precision.CENTS)
        public Money instalmentsPaid() {
            return instalments.stream().map(Instalment::amount).collect(Money.summing());
        }

        /** Line 110 with no rebate (line 111) claimed. */
        @JsonProperty
        @FormLine(form = Form.GST34, line = "112", name = "Total other credits", precision = Precision.CENTS)
        public Money totalOtherCredits() {
            return instalmentsPaid();
        }

        @JsonProperty
        @FormLine(form = Form.GST34, line = "113 A", name = "Balance", precision = Precision.CENTS)
        public Money balance() {
            return netTax.minus(totalOtherCredits());
        }

        /** Line 113 A with no tax self-assessed (lines 205 and 405, so 113 B, nil). */
        @JsonProperty
        @FormLine(form = Form.GST34, line = "113 C", name = "Balance after other debits", precision = Precision.CENTS)
        public Money balanceAfterOtherDebits() {
            return balance();
        }

        @JsonProperty
        @FormLine(form = Form.GST34, line = "114", name = "Refund claimed", precision = Precision.CENTS)
        public Money refundClaimed() {
            return balanceAfterOtherDebits().negate().atLeastZero();
        }

        @JsonProperty
        @FormLine(form = Form.GST34, line = "115", name = "Amount owing", precision = Precision.CENTS)
        public Money amountOwing() {
            return balanceAfterOtherDebits().atLeastZero();
        }
    }

    /**
     * The year's GST34 lines by the regular method: with the request's months, its reporting periods' returns summed
     * (each period's in reporting.periods), else the year's amounts' lines.
     */
    @With
    @Builder(toBuilder = true)
    public record Regular(
            // RC4022, line 101: "Round off the amount to the nearest dollar."
            @FormLine(form = Form.GST34, line = "101", name = "Sales and other revenue", precision = Precision.DOLLARS)
            Money salesAndOtherRevenue,

            @FormLine(
                    form = Form.GST34,
                    line = "103",
                    name = "GST/HST collected or collectible",
                    precision = Precision.CENTS)
            Money collected,

            @FormLine(form = Form.GST34, line = "104", name = "Adjustments to be added", precision = Precision.CENTS)
            Money adjustmentsAdded,

            @FormLine(
                    form = Form.GST34,
                    line = "106",
                    name = "GST/HST paid or payable (ITCs)",
                    precision = Precision.CENTS)
            Money inputTaxCredits,

            @FormLine(form = Form.GST34, line = "107", name = "Adjustments to be deducted", precision = Precision.CENTS)
            Money adjustmentsDeducted) {

        public Regular {
            requireNonNull(salesAndOtherRevenue);
            requireNonNull(collected);
            requireNonNull(adjustmentsAdded);
            requireNonNull(inputTaxCredits);
            requireNonNull(adjustmentsDeducted);
        }

        @JsonProperty
        @FormLine(
                form = Form.GST34,
                line = "105",
                name = "Total GST/HST and adjustments for the period",
                precision = Precision.CENTS)
        public Money totalTaxAndAdjustments() {
            return collected.plus(adjustmentsAdded);
        }

        @JsonProperty
        @FormLine(form = Form.GST34, line = "108", name = "Total ITCs and adjustments", precision = Precision.CENTS)
        public Money totalCreditsAndAdjustments() {
            return inputTaxCredits.plus(adjustmentsDeducted);
        }

        @JsonProperty
        @FormLine(form = Form.GST34, line = "109", name = "Net tax", precision = Precision.CENTS)
        public Money netTax() {
            return totalTaxAndAdjustments().minus(totalCreditsAndAdjustments());
        }
    }

    /**
     * The year's GST34 lines by the quick method, as RC4058 fills them out: with the request's months, its reporting
     * periods' returns summed (each period's in reporting.periods, where the quick method is used), else the year's
     * amounts' lines.
     *
     * @param reasons                why not, when ineligible
     * @param salesAndOtherRevenue   the net specified supplies including HST: sales but those of the business's real
     *                               property and capital assets (s. 15(5.1))
     * @param ineligibleSuppliesTax  the HST on the sales of its real property and capital assets, remitted in full
     *                               (s. 17(1)'s B)
     * @param adjustmentsDeducted    the 1% credit on the first of the revenue (s. 17(1), D(c)(i))
     * @param inputTaxCredits        HST on capital purchases, still claimed (s. 17(1)'s C)
     * @param kept                   HST collected but not remitted: income to the business
     * @param fiscalYearRevenue      s. 2(3)(a)'s A + B for the fiscal year (its taxable supplies but financial services
     *                               and sales of real property or capital assets, with their tax; exports and basic
     *                               groceries in): the business's own part of next year's total threshold amount
     *                               (s. 15(3)(b))
     * @param lastQuarter            an election in effect that ends during the year, at the end of the first fiscal
     *                               quarter that includes a reporting period (Streamlined Accounting (GST/HST)
     *                               Regulations s. 16(2)(c)); empty: it doesn't end so
     * @param regularPeriodsNetTax   where the election covers only some of the year's reporting periods (one taking
     *                               effect in the year, s. 16(1); one revoked, ETA s. 227(3)(b); one ending by
     *                               s. 16(2)(c)), the regular method's net tax for the others: the lines are the
     *                               covered periods'; empty: it covers the year
     * @param inEffectNextYear       used this year, the election is still in effect at next year's start: allowed and
     *                               not ending this year (s. 16(2)): (c) ends one with a year over the limit even where
     *                               its last quarter is the year's, and (b) one filed annually all year whose own
     *                               revenue, with the associates' as given, is over the limit when next year is an
     *                               annual period too
     * @param forgoneInputTaxCredits the credits on running costs, which the quick method doesn't claim, while it
     *                               applies
     */
    @With
    @Builder(toBuilder = true)
    public record Quick(
            boolean eligible,
            List<String> reasons,

            @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "15(5)", name = "Quick-method rate")
            Rate remittanceRate,

            // RC4058, line 101: "enter the total on line 101, rounded off to the nearest dollar."
            @FormLine(
                    form = Form.GST34_QUICK_METHOD,
                    line = "101",
                    name = "Sales and other revenue",
                    precision = Precision.DOLLARS)
            Money salesAndOtherRevenue,

            @FormLine(
                    form = Form.GST34_QUICK_METHOD,
                    line = "103 Step 1",
                    name = "Line 101 at the remittance rate",
                    precision = Precision.CENTS)
            Money remittedOnRevenue,

            @FormLine(
                    form = Form.GST34_QUICK_METHOD,
                    line = "103 Step 2",
                    name = "GST/HST on supplies not eligible",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
                    section = "17(1)",
                    name = "Tax on supplies other than specified supplies")
            Money ineligibleSuppliesTax,

            @FormLine(
                    form = Form.GST34_QUICK_METHOD,
                    line = "104",
                    name = "Adjustments to be added",
                    precision = Precision.CENTS)
            Money adjustmentsAdded,

            @FormLine(
                    form = Form.GST34_QUICK_METHOD,
                    line = "107",
                    name = "Adjustments to be deducted",
                    precision = Precision.CENTS)
            Money adjustmentsDeducted,

            @FormLine(
                    form = Form.GST34_QUICK_METHOD,
                    line = "106",
                    name = "GST/HST paid or payable (ITCs)",
                    precision = Precision.CENTS)
            Money inputTaxCredits,

            @Planner Money kept,

            @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
            Money fiscalYearRevenue,

            @Nullable Integer lastQuarter,
            boolean inEffectNextYear,

            @FormLine(form = Form.GST34, line = "109", name = "Net tax", precision = Precision.CENTS) @Nullable
            Money regularPeriodsNetTax,

            @JsonIgnore @Planner Money forgoneInputTaxCredits) {

        public Quick {
            reasons = List.copyOf(reasons);
            requireNonNull(remittanceRate);
            requireNonNull(salesAndOtherRevenue);
            requireNonNull(remittedOnRevenue);
            requireNonNull(ineligibleSuppliesTax);
            requireNonNull(adjustmentsAdded);
            requireNonNull(adjustmentsDeducted);
            requireNonNull(inputTaxCredits);
            requireNonNull(kept);
            requireNonNull(fiscalYearRevenue);
            requireNonNull(forgoneInputTaxCredits);
        }

        @JsonProperty
        @FormLine(
                form = Form.GST34_QUICK_METHOD,
                line = "103",
                name = "GST/HST collected or collectible",
                precision = Precision.CENTS)
        public Money collected() {
            return remittedOnRevenue.plus(ineligibleSuppliesTax);
        }

        /** Line 103 (RC4058): the revenue at the remittance rate, and the tax on the supplies it leaves out. */
        static Money collected(Money revenue, Rate remittanceRate, Money ineligibleSuppliesTax) {
            return revenue.times(remittanceRate)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .plus(ineligibleSuppliesTax);
        }

        @JsonProperty
        @FormLine(
                form = Form.GST34_QUICK_METHOD,
                line = "105",
                name = "Total GST/HST and adjustments for the period",
                precision = Precision.CENTS)
        public Money totalTaxAndAdjustments() {
            return collected().plus(adjustmentsAdded);
        }

        @JsonProperty
        @FormLine(
                form = Form.GST34_QUICK_METHOD,
                line = "108",
                name = "Total ITCs and adjustments",
                precision = Precision.CENTS)
        public Money totalCreditsAndAdjustments() {
            return inputTaxCredits.plus(adjustmentsDeducted);
        }

        /** What the business keeps by the quick method: the HST kept less the credits on running costs it gives up. */
        @JsonIgnore
        @Planner
        public Money keptAfterForgoneCredits() {
            return kept.minus(forgoneInputTaxCredits);
        }

        /** The quick returns' line 109, and the regular returns' after the election ends. */
        @JsonProperty
        @FormLine(form = Form.GST34, line = "109", name = "Net tax", precision = Precision.CENTS)
        public Money netTax() {
            Money net = totalTaxAndAdjustments().minus(totalCreditsAndAdjustments());
            return regularPeriodsNetTax == null ? net : net.plus(regularPeriodsNetTax);
        }
    }

    /**
     * Input tax credits as purchases including HST × the tax's share of it, instead of adding up the HST on each
     * receipt: for a business paying the full rate on everything the same credits, so it saves bookkeeping, not tax. The
     * year's GST34 lines with it.
     *
     * @param reasons               why not, when ineligible
     * @param ending                when it ends during the year, eligible at its start; empty: it lasts the year
     * @param purchasesIncludingTax every personal property and service bought while it applies (operating and capital
     *                              purchases, meals and entertainment), including HST; real property isn't in it
     * @param inputTaxCredits       purchasesIncludingTax × the tax's share of it, less a passenger vehicle's above its
     *                              capital cost limit's, plus the real property's HST and, after it ends, the HST on
     *                              the rest of the purchases
     */
    @With
    @Builder(toBuilder = true)
    public record Simplified(
            boolean eligible,
            List<String> reasons,
            @Nullable Ending ending,

            @Statute(
                    act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
                    section = "21.3(2)",
                    name = "Streamlined input tax credit method")
            Money purchasesIncludingTax,

            // RC4022, line 101: "Round off the amount to the nearest dollar."
            @FormLine(form = Form.GST34, line = "101", name = "Sales and other revenue", precision = Precision.DOLLARS)
            Money salesAndOtherRevenue,

            @FormLine(
                    form = Form.GST34,
                    line = "103",
                    name = "GST/HST collected or collectible",
                    precision = Precision.CENTS)
            Money collected,

            @FormLine(form = Form.GST34, line = "104", name = "Adjustments to be added", precision = Precision.CENTS)
            Money adjustmentsAdded,

            @FormLine(
                    form = Form.GST34,
                    line = "106",
                    name = "GST/HST paid or payable (ITCs)",
                    precision = Precision.CENTS)
            Money inputTaxCredits,

            @FormLine(form = Form.GST34, line = "107", name = "Adjustments to be deducted", precision = Precision.CENTS)
            Money adjustmentsDeducted) {

        public Simplified {
            reasons = List.copyOf(reasons);
            requireNonNull(purchasesIncludingTax);
            requireNonNull(salesAndOtherRevenue);
            requireNonNull(collected);
            requireNonNull(adjustmentsAdded);
            requireNonNull(inputTaxCredits);
            requireNonNull(adjustmentsDeducted);
        }

        @JsonProperty
        @FormLine(
                form = Form.GST34,
                line = "105",
                name = "Total GST/HST and adjustments for the period",
                precision = Precision.CENTS)
        public Money totalTaxAndAdjustments() {
            return collected.plus(adjustmentsAdded);
        }

        @JsonProperty
        @FormLine(form = Form.GST34, line = "108", name = "Total ITCs and adjustments", precision = Precision.CENTS)
        public Money totalCreditsAndAdjustments() {
            return inputTaxCredits.plus(adjustmentsDeducted);
        }

        @JsonProperty
        @FormLine(form = Form.GST34, line = "109", name = "Net tax", precision = Precision.CENTS)
        public Money netTax() {
            return totalTaxAndAdjustments().minus(totalCreditsAndAdjustments());
        }
    }

    /**
     * Why and when the simplified method ends during the year (Streamlined Accounting (GST/HST) Regulations s.
     * 21.2(2)), by "_type", a 365-day year's amounts taken by the request's quarters, else spread evenly through it.
     */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    public sealed interface Ending {

        /**
         * The part of a year's amount made while the method applies, the year's spread evenly.
         */
        WorkingMoney partOf(Money yearAmount);

        /**
         * The part of the year's four quarters' amounts made while the method applies, each spread evenly through its
         * quarter.
         */
        WorkingMoney partOf(List<Money> quarterAmounts);
    }

    /**
     * The fiscal year's purchases to date, with their tax, pass the purchase threshold: the method ends at the end of
     * the day before (s. 21.2(2)(c), 21.1(4)).
     *
     * @param lastDay the last day of the fiscal year it applies
     */
    @JsonTypeName("PURCHASE_THRESHOLD")
    @Builder(toBuilder = true)
    public record PurchaseThreshold(int lastDay) implements Ending {

        static final int DAYS_IN_YEAR = 365;

        @Override
        public WorkingMoney partOf(Money yearAmount) {
            return yearAmount.toWorking().times(lastDay).dividedBy(DAYS_IN_YEAR);
        }

        /**
         * Each quarter's share of its days to the end of lastDay: 4 × lastDay − 365 × (q − 1), between none and 365.
         */
        @Override
        public WorkingMoney partOf(List<Money> quarterAmounts) {
            int quarters = QuarterThreshold.QUARTERS;
            return IntStream.rangeClosed(1, quarters)
                    .mapToObj(q -> quarterAmounts
                            .get(q - 1)
                            .toWorking()
                            .times(Math.clamp(
                                    (long) quarters * lastDay - (long) DAYS_IN_YEAR * (q - 1), 0, DAYS_IN_YEAR))
                            .dividedBy(DAYS_IN_YEAR))
                    .reduce(WorkingMoney.ZERO, WorkingMoney::plus);
        }
    }

    /**
     * An election in effect at the year's start whose year's threshold amount (last fiscal year's supplies, with the
     * associates') is over the supplies threshold: the method ends at the end of the first fiscal quarter (s.
     * 21.2(2)(b)).
     */
    @JsonTypeName("YEAR_THRESHOLD")
    @Builder(toBuilder = true)
    public record YearThreshold() implements Ending {

        @Override
        public WorkingMoney partOf(Money yearAmount) {
            return yearAmount.toWorking().dividedBy(QuarterThreshold.QUARTERS);
        }

        @Override
        public WorkingMoney partOf(List<Money> quarterAmounts) {
            return quarterAmounts.getFirst().toWorking();
        }
    }

    /**
     * The second or third fiscal quarter's threshold amount, the year's supplies in the quarters before it, passes the
     * supplies threshold: the method ends at the end of that quarter (s. 21.2(2)(a), 21.1(2)).
     *
     * @param lastQuarter the last fiscal quarter it applies
     */
    @JsonTypeName("QUARTER_THRESHOLD")
    @Builder(toBuilder = true)
    public record QuarterThreshold(int lastQuarter) implements Ending {

        static final int QUARTERS = 4;

        @Override
        public WorkingMoney partOf(Money yearAmount) {
            return yearAmount.toWorking().times(lastQuarter).dividedBy(QUARTERS);
        }

        @Override
        public WorkingMoney partOf(List<Money> quarterAmounts) {
            return quarterAmounts.subList(0, lastQuarter).stream()
                    .collect(Money.summing())
                    .toWorking();
        }
    }
}
