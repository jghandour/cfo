package com.jagsits.financial.hst;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * One fiscal year of a business's taxable sales and purchases in its province, to compare HST methods. Amounts exclude
 * HST. Every sale is taken as made in the province at its rate (another province's supplies wait with its rules) and
 * every purchase as wholly for commercial activities: what a household's corporations never meet (exempt supplies,
 * imports, self-assessed tax, rebates, bad debts, ...) has no field (docs/model/hst.md, Scope).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@MonthsAddUpToYear
@SalesPartsWithinSales
@AssociatedPartsWithinSupplies
@BasicThresholdSuppliesWithinRevenue
@CostGivenWithBasicThresholdSupplies
@ZeroEmissionVehicleYears
@QuickElectionDays
public class HstRequest {

    private static final int DAYS = 365;
    /** 53 weeks (ITA s. 249.1(1)(a)). */
    private static final int MOST_FISCAL_YEAR_DAYS = 371;

    private static final int MONTHS_A_QUARTER = 3;

    /**
     * The year's taxable sales made in the province at its rate (ETA s. 165), before HST: the supplies whose tax is
     * GST34 line 103's. Not line 101, which the response works out with the zero-rated sales below.
     */
    @NotNull
    @PositiveOrZero
    @Statute(act = Act.EXCISE_TAX_ACT, section = "165(1) and (2)", name = "Harmonized sales tax rate")
    Money sales;

    /**
     * This year's exports (Part V of Schedule VI), zero-rated, not in sales: taxable supplies wherever made, in the
     * simplified method's threshold amounts (Streamlined Accounting (GST/HST) Regulations s. 21.1(1), (2)) and the
     * quick method's (s. 2(3)(a)) when they stand in for last year's, but not in the reporting period's (ETA s. 249)
     * nor in the quick method's remittance.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(
            act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
            section = "21.1(1)",
            name = "Simplified method threshold amount")
    Money exports = Money.ZERO;

    /**
     * This year's sales of basic groceries (Part III of Schedule VI), zero-rated, not in sales: taxable supplies made
     * in Canada, so in every threshold amount where this year's stand in for last year's and in the in-year tests, but
     * not specified supplies (Streamlined Accounting (GST/HST) Regulations s. 15(1)(b)), so out of the quick method's
     * remittance and credit, nor in the goods rate's basic threshold amount (s. 15(5)(a)).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
    Money basicGrocerySales = Money.ZERO;

    /**
     * The part of sales that is sales of the business's real property (land, buildings, held for sale or as capital
     * property): not specified supplies, so the quick method remits their tax in full (Streamlined Accounting (GST/HST)
     * Regulations s. 15(1), 17(1)'s B), and left out of its total threshold amount when this year's sales stand in for
     * priorRevenue (s. 2(3)(a)).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(
            act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
            section = "17(1)",
            name = "Tax on supplies other than specified supplies")
    Money realPropertySales = Money.ZERO;

    /**
     * The part of realPropertySales sold to a registrant (an individual buying neither a residential complex nor a
     * burial plot): the buyer self-assesses its tax (ETA s. 228(4)) and the vendor collects none (s. 221(2)(b)), so no
     * method's collected tax takes it.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.EXCISE_TAX_ACT, section = "221(2)(b)", name = "Real property sold to a registrant")
    Money realPropertySalesToRegistrants = Money.ZERO;

    /**
     * The part of realPropertySales that is capital property (ITA s. 54), which the simplified method's and the
     * reporting period's threshold amounts leave out, this year's standing in for last year's and in the year's
     * quarters (Streamlined Accounting (GST/HST) Regulations s. 21.1(1)(a), (2)(a), ETA s. 249(1)(a), (2)(a)).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
    Money capitalRealPropertySales = Money.ZERO;

    /**
     * The part of sales that is sales of its other capital assets (equipment, vehicles), remitted and left out as
     * realPropertySales is (the regulations' s. 15(1), 17(1), 2(3)(a)).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
    Money capitalAssetSales = Money.ZERO;

    @NotNull
    @Builder.Default
    BusinessType businessType = BusinessType.SERVICES;

    @NotNull
    @Builder.Default
    Province province = Province.DEFAULT;

    /** Operating expenses that HST was paid on, before HST (rent, software, phone, supplies...). */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money taxableExpenses = Money.ZERO;

    /**
     * Food, beverages and entertainment, before HST, not in taxableExpenses: their credits are claimed and half added
     * back (ETA s. 236(1)).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.EXCISE_TAX_ACT, section = "236(1)", name = "Food, beverages and entertainment")
    Money mealsAndEntertainment = Money.ZERO;

    /**
     * Long-haul truck drivers' food and beverages during eligible travel, before HST, not in taxableExpenses: a fifth
     * of their credits added back.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.EXCISE_TAX_ACT, section = "236(1)", name = "Food, beverages and entertainment")
    Money longHaulTruckDriverMeals = Money.ZERO;

    /**
     * Capital personal property (computers, vehicles, equipment) before HST: input tax credits under every method, and
     * in the simplified method's purchases (Streamlined Accounting (GST/HST) Regulations s. 21.3(2)).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(
            act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
            section = "21.3(2)",
            name = "Streamlined input tax credit method")
    Money capitalPurchases = Money.ZERO;

    /**
     * Each passenger vehicle bought as capital property (ITA s. 248(1)) whose credit is claimed this year, not in
     * capitalPurchases: its credit is only on the capital cost limit for a vehicle acquired in its year, the prescribed
     * amount (ITA s. 13(7)(g), Income Tax Regulations s. 7307(1)(b)), under every method (ETA s. 201; the simplified
     * method's, Streamlined Accounting (GST/HST) Regulations s. 21.3(4)).
     */
    @Builder.Default
    List<@NotNull @Valid PassengerVehicle> passengerVehicles = List.of();

    /**
     * Each zero-emission passenger vehicle bought as capital property, not in capitalPurchases nor passengerVehicles:
     * as they are, on its own limit (ITA s. 13(7)(i), Income Tax Regulations s. 7307(1.1)). Acquired after March 18,
     * 2019 and before 2034 (ITA s. 248(1) "zero-emission vehicle" (b)): one acquired otherwise is a passenger vehicle.
     */
    @Builder.Default
    List<@NotNull @Valid PassengerVehicle> zeroEmissionPassengerVehicles = List.of();

    /**
     * Real property (land, a building) before HST: input tax credits under every method, but outside the simplified
     * method's purchases, which are personal property and services (Streamlined Accounting (GST/HST) Regulations s.
     * 21.3(2)).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(
            act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
            section = "21.3(2)",
            name = "Streamlined input tax credit method")
    Money realPropertyPurchases = Money.ZERO;

    /**
     * GOODS_FOR_RESALE only: the cost, in the quick method's threshold period, of the tangible personal property it
     * bought to sell (Streamlined Accounting (GST/HST) Regulations s. 15(1) "cost", (5)(a)): the consideration that
     * became due, or was paid without becoming due, in the period, the value of what it imported (ETA s. 215) and the
     * tax payable on them; with what goes into goods it manufactures or produces in Canada for sale (s. 15(2)); without
     * basic groceries and property bought without tax. The threshold period (s. 15(3)): last fiscal year for an election
     * in effect at the year's start, else the four fiscal quarters the registrant relies on, ending in either of the two
     * quarters before the one the election takes effect in. Given with basicThresholdSupplies of the same period; empty:
     * the business type is taken as declared.
     */
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "15(5)", name = "Quick-method rate")
    Money costOfPropertyForSale;

    Optional<Money> findCostOfPropertyForSale() {
        return Optional.ofNullable(costOfPropertyForSale);
    }

    /**
     * Associated businesses' taxable supplies in their last fiscal year, before HST, without financial services and
     * sales of their real property that is capital property: the simplified method's threshold amount (Streamlined
     * Accounting (GST/HST) Regulations s. 21.1(1)(b)), and without associatedCapitalAssetSales and
     * associatedRealPropertySales, with associatedTax, the quick method's (the regulations' s. 2(3)(b)). Each
     * associate's amount as its formula gives it: of its own last fiscal year, × 365 over that year's days where it
     * wasn't 365 (C × 365/D, (D + E) × 365/F); so are its parts below and associatedTax.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(
            act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
            section = "21.1(1)",
            name = "Simplified method threshold amount")
    Money associatedSupplies = Money.ZERO;

    /**
     * The part of associatedSupplies that is sales of their other capital assets, which the quick method's threshold
     * amount leaves out (Streamlined Accounting (GST/HST) Regulations s. 2(3)(b)) and the simplified method's counts.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
    Money associatedCapitalAssetSales = Money.ZERO;

    /**
     * The part of associatedSupplies that is sales of their real property that isn't capital property (land or
     * buildings held for sale): the quick method's threshold amount leaves out every sale of real property (Streamlined
     * Accounting (GST/HST) Regulations s. 2(3)(b)), the simplified method's and the reporting period's only capital
     * property's (s. 21.1(1)(b), ETA s. 249(1)(b)).
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
    Money associatedRealPropertySales = Money.ZERO;

    /**
     * The part of associatedSupplies made in Canada, without exports (Part V of Schedule VI): the reporting period's
     * threshold amount (ETA s. 249(1)(b)): the total of its amounts, each associate's C × (365/D), annualized by its
     * own fiscal year's days where they weren't 365. Added as given. Empty: associatedSupplies.
     */
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.EXCISE_TAX_ACT, section = "249(1)", name = "Threshold amount")
    Money associatedSuppliesInCanada;

    /**
     * The HST that became collectible on associatedSupplies other than associatedCapitalAssetSales and
     * associatedRealPropertySales, for the quick method's limit. Empty: the province's rate on them.
     */
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
    Money associatedTax;

    /**
     * Last fiscal year's taxable supplies, before HST, wherever made, without financial services and sales of real
     * property that is capital property (other capital assets count): the simplified method's threshold amount
     * (Streamlined Accounting (GST/HST) Regulations s. 21.1(1)(a), with associatedSupplies). Empty: this year's sales
     * and exports.
     */
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(
            act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
            section = "21.1(1)",
            name = "Simplified method threshold amount")
    Money priorSupplies;

    /**
     * The part of priorSupplies made in Canada, without exports (Part V of Schedule VI): the reporting period's
     * threshold amount (ETA s. 249(1)(a), with associatedSuppliesInCanada). Empty: priorSupplies.
     */
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.EXCISE_TAX_ACT, section = "249(1)", name = "Threshold amount")
    Money priorSuppliesInCanada;

    /**
     * Revenue including HST in the last four fiscal quarters before the year, the quick method's threshold period (the
     * regulations' s. 15(3)): its taxable supplies wherever made, exports and supplies made outside Canada in, without
     * financial services and sales of its real property or capital assets, and the tax that became collectible on them
     * (s. 2(3)(a); with associatedSupplies and associatedTax, s. 2(3)(b)). Empty: this year's sales without
     * realPropertySales and capitalAssetSales, with their HST, and its exports.
     */
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
    Money priorRevenue;

    /**
     * For a quick method election taking effect at the year's start, the revenue with HST, as priorRevenue counts it,
     * in the four fiscal quarters ending a quarter before the year's last (the first four of the last five): the
     * threshold period may be either (Streamlined Accounting (GST/HST) Regulations s. 15(3)(a)), so the method is
     * allowed when either is within the limit. An election already in effect tests only last fiscal year (s. 15(3)(b)):
     * empty.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "15(3)", name = "Threshold period")
    Money priorRevenueEarlier;

    /**
     * The basic threshold amount's A + B for costOfPropertyForSale's threshold period (Streamlined Accounting (GST/HST)
     * Regulations s. 2(2)): the consideration and the tax for its taxable supplies made in Canada (exports in: Part V of
     * Schedule VI's are made in Canada), without financial services, sales of its real property or capital assets,
     * supplies deemed made by s. 177(1.2), goodwill (ETA s. 167.1) and basic groceries (Part III of Schedule VI, s.
     * 15(5)(a)). Required with costOfPropertyForSale: no other figure is of the same period and supplies.
     */
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(2)", name = "Basic threshold amount")
    Money basicThresholdSupplies;
    /**
     * Last fiscal year's taxable purchases, including HST: the simplified method's purchase threshold
     * (Streamlined Accounting (GST/HST) Regulations s. 21.1(3): their cost and the tax payable on them). Empty: this
     * year's, with the province's rate on them.
     */
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(
            act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
            section = "21.1(3)",
            name = "Purchase threshold for a fiscal year")
    Money priorPurchases;
    /**
     * Last fiscal year's net tax (GST34 line 109): an annual filer's instalments are due only when it and this year's
     * are both at the threshold or more, each a quarter of the lesser (ETA s. 237(2), (3)). Empty: this year's.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.EXCISE_TAX_ACT, section = "237(1)", name = "Instalments")
    @FormLine(form = Form.GST34, line = "109", name = "Net tax", precision = Precision.CENTS)
    Money priorNetTax;
    /**
     * The days in last fiscal year, when they weren't 365 (a first year, a short one after a change of year end, one of
     * 366, or up to 53 weeks: a fiscal year is the taxation year, ETA s. 123(1), a corporation's ending at most 53 weeks
     * after it began, ITA s. 249.1(1)(a)): last year's supplies, revenue and net tax are annualized, × 365 over them
     * (ETA s. 249(1)(a), 237(2)(b), Streamlined Accounting (GST/HST) Regulations s. 2(3)); its purchases aren't (s.
     * 21.1(3)), nor the goods rate's two figures, compared over their own period (s. 15(1), 2(2)). Empty: 365.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Positive
    @Max(MOST_FISCAL_YEAR_DAYS)
    @Nullable
    Integer priorYearDays;

    /**
     * The year's amounts by fiscal month (ETA s. 243(2)), twelve or none, each adding up to the year's: each reporting
     * period's return is its months' (s. 238(1)), and the in-year tests read their fiscal quarters, three months each
     * (the simplified method's quarters and purchases to date, the reporting period's quarters: Streamlined Accounting
     * (GST/HST) Regulations s. 21.1(2), (4), ETA s. 249(2)). Empty: the year's lines alone, the in-year tests taking
     * the year as spread evenly through it.
     */
    @Builder.Default
    List<@NotNull @Valid Month> months = List.of();

    /**
     * Last fiscal year's addition for its food, beverages and entertainment credits (ETA s. 236(1)), which a monthly or
     * quarterly filer adds in the reporting period that begins immediately after that year, this year's first
     * (s. 236(1.1)(c)): its GST34 line 104 there, a period under the regular method (s. 227(6)). Empty: this year's
     * addition, or none after an annual period (priorPeriod ANNUAL: last year's return added it, (b)).
     */
    @Statute(act = Act.EXCISE_TAX_ACT, section = "236(1.1)", name = "Appropriate reporting period")
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money priorMealsAddition;

    Optional<Money> findPriorMealsAddition() {
        return Optional.ofNullable(priorMealsAddition);
    }

    /**
     * Last fiscal year's reporting period, which carries over without an election (ETA s. 245(2)): an annual one while
     * the year's threshold amount would let it be elected (s. 245(2)(a)(ii), 248(1)), a monthly one always
     * (s. 245(2)(b)(ii)). Empty: none carried, the period the threshold amount sets.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Statute(act = Act.EXCISE_TAX_ACT, section = "245(2)", name = "Reporting period of registrant")
    HstComparison.@Nullable Period priorPeriod;

    /**
     * A reporting period elected to take effect by the year's first day (ETA s. 246 monthly, 247 quarterly, 248 annual):
     * the year's periods while the threshold amount allows it (s. 247(2)(c), 248(2)(c); s. 245(2)(a)(i), (b)(iii)), else
     * as without it. Empty: none, last year's carried or the one the threshold amount sets.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Statute(act = Act.EXCISE_TAX_ACT, section = "246(1)", name = "Election for fiscal months")
    @Statute(act = Act.EXCISE_TAX_ACT, section = "247(2)", name = "Duration of election for fiscal quarters")
    @Statute(act = Act.EXCISE_TAX_ACT, section = "248(1)", name = "Election for fiscal year")
    HstComparison.@Nullable Period electedPeriod;

    /**
     * The fiscal year's first day (ETA s. 123(1) "fiscal year"): its reporting periods, returns and instalments are then
     * dated, its fiscal months taken as calendar months' spans from it (s. 243). Empty: undated.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.EXCISE_TAX_ACT, section = "123(1) \"fiscal year\"", name = "Fiscal year")
    LocalDate fiscalYearStart;
    /** A business excluded from the quick method (legal, accounting, bookkeeping, financial or tax consulting...). */
    boolean excludedBusiness;

    /**
     * Whether the registrant elects the quick method for the year (Form GST74, ETA s. 227), where no dated election
     * (quickElectionDay with a fiscal year) says it: elected, the year's net tax is the quick method's where eligible;
     * not, the regular method's. Empty: the calculator chooses it (today's rule, `LEAST_TAX`: elected where eligible and
     * its net tax is less).
     */
    @Statute(act = Act.EXCISE_TAX_ACT, section = "227(2)", name = "Form and contents of election")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Boolean quickMethodElected;

    public Optional<Boolean> findQuickMethodElected() {
        return Optional.ofNullable(quickMethodElected);
    }

    /** A dated election (quickElectionDay with a fiscal year) says which method each reporting period takes. */
    @JsonIgnore
    public boolean isQuickElectionDated() {
        return fiscalYearStart != null && quickElectionDay != null;
    }
    /**
     * Using the simplified method at the year's start (an election under the Streamlined Accounting (GST/HST)
     * Regulations' Part V.1 in effect): it then ends only as s. 21.2(2) says, at the end of the first quarter when the
     * year's threshold amount is over the limit, where without it the method can't be elected (s. 21.2(1)).
     */
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "21.2(2)", name = "End of the simplified method")
    boolean simplifiedMethodElected;

    /** How each election the request leaves out is chosen. Empty: each election's default policy. */
    @Valid
    @NotNull
    @Builder.Default
    HstPolicy policy = HstPolicy.DEFAULT;

    /**
     * The day the quick method's election (Form GST74) took or takes effect, the first day of a reporting period
     * (Streamlined Accounting (GST/HST) Regulations s. 16(1); ETA s. 227(2)). Before fiscalYearStart (any day, without
     * one) it is in effect at the year's start: its threshold period is last fiscal year (s. 15(3)(b), priorRevenue;
     * priorRevenueEarlier not read), and over the limit a monthly or quarterly filer keeps it through the first fiscal
     * quarter (s. 16(2)(c)). In the year, it takes effect that day where the four fiscal quarters ending in either of the
     * two before its own are within the limit (s. 15(3)(a), priorQuarterRevenue, else priorRevenue), and the quick
     * method covers the periods from that day, the regular method those before, without the 1% credit (s. 17(1)
     * D(a)(ii)). Empty: none; the quick method is then worked as an election taking effect on the year's first day
     * would be.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.EXCISE_TAX_ACT, section = "227(2)", name = "Form and contents of election")
    LocalDate quickElectionDay;

    /**
     * The day a revocation of the election takes effect (ETA s. 227(3)(b)): the first day of a reporting period at
     * least a year after the election took effect (s. 227(4.1)(a)): the quick method covers the periods before it, the
     * regular method those from it, and it doesn't carry into next year. Empty: none.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.EXCISE_TAX_ACT, section = "227(4.1)", name = "Effective date and notice of revocation")
    LocalDate quickRevocationDay;

    /**
     * The revenue with HST of each of the five fiscal quarters before the year, oldest first, as priorRevenue counts it
     * (Streamlined Accounting (GST/HST) Regulations s. 2(3)(a)): an election taking effect in the year takes the four
     * ending in either of the last two quarters before its own (s. 15(3)(a)), this year's quarters among them by the
     * request's. A quarter not given had none.
     */
    @Builder.Default
    @Size(max = 5)
    @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "15(3)", name = "Threshold period")
    List<@NotNull @PositiveOrZero Money> priorQuarterRevenue = List.of();

    /**
     * For an election in effect before the year (quickElectionDay before fiscalYearStart, or any without one), each
     * earlier threshold period but last fiscal year whose total threshold amount it was tested on, oldest first: for one
     * taking effect on a fiscal year's first day, the period it was filed on, any four consecutive fiscal quarters ending
     * in either of the last two quarters of the year before (Streamlined Accounting (GST/HST) Regulations s. 15(3)(a),
     * 16(1)(b): the registrant's choice), then each fiscal year since (s. 15(3)(b)). With the associates' as given, any
     * over $400,000 kept the election from taking effect or ended it before this year (s. 16(2)(b), (c)), so none is in
     * effect at the year's start. Empty: none known, the election taken as in effect.
     */
    @Builder.Default
    @Size(max = 40)
    List<@NotNull @Valid ThresholdPeriod> electionThresholdPeriods = List.of();

    /**
     * The quick-method rate of the reporting period just before the year (Streamlined Accounting (GST/HST)
     * Regulations s. 15(6)): an election that ceases in the first fiscal quarter (s. 16(2)(c)), or whose revocation
     * takes effect in it, remits at it there.
     * Empty: this year's.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(
            act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
            section = "15(6)",
            name = "Quick-method rate on ceasing in a first quarter")
    Rate priorQuickMethodRate;

    /**
     * The calendar quarters to test whether it's a small supplier (ETA s. 148): consecutive from the first given, the
     * quarters before it having had none (a business that started then). Empty: not tested.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    SmallSupplierQuarters smallSupplier;

    Optional<SmallSupplierQuarters> findSmallSupplier() {
        return Optional.ofNullable(smallSupplier);
    }

    public Optional<Money> findAssociatedTax() {
        return Optional.ofNullable(associatedTax);
    }

    Optional<Money> findPriorSupplies() {
        return Optional.ofNullable(priorSupplies);
    }

    Optional<Money> findPriorSuppliesInCanada() {
        return Optional.ofNullable(priorSuppliesInCanada);
    }

    Optional<Money> findAssociatedSuppliesInCanada() {
        return Optional.ofNullable(associatedSuppliesInCanada);
    }

    Optional<Money> findPriorRevenue() {
        return Optional.ofNullable(priorRevenue);
    }

    Optional<Money> findPriorRevenueEarlier() {
        return Optional.ofNullable(priorRevenueEarlier);
    }

    /** Last fiscal year's amount for a year of 365 days: × 365 over its days. */
    WorkingMoney perYear(Money lastYear) {
        return priorYearDays == null || priorYearDays == DAYS
                ? lastYear.toWorking()
                : lastYear.toWorking().times(DAYS).dividedBy(priorYearDays);
    }

    Optional<Money> findBasicThresholdSupplies() {
        return Optional.ofNullable(basicThresholdSupplies);
    }

    /**
     * The goods rate's least cost: 40% of the threshold period's own basic supplies, given with the cost (validation).
     * The cost and the basic threshold amount are each × 365 over the same threshold period's days (Streamlined
     * Accounting (GST/HST) Regulations s. 15(1)'s D, s. 2(2)'s C), so the two factors cancel.
     */
    private WorkingMoney goodsMinimum(HstTables.QuickMethod rules) {
        return findBasicThresholdSupplies().orElseThrow().toWorking().times(rules.getGoodsForResaleMinimumShare());
    }

    Optional<Money> findPriorPurchases() {
        return Optional.ofNullable(priorPurchases);
    }

    Optional<Money> findPriorNetTax() {
        return Optional.ofNullable(priorNetTax);
    }

    Optional<HstComparison.Period> findPriorPeriod() {
        return Optional.ofNullable(priorPeriod);
    }

    /** An election in effect at the year's start: one taking effect before it, or any, without a fiscal year. */
    @JsonIgnore
    boolean isQuickMethodElected() {
        return quickElectionDay != null && (fiscalYearStart == null || quickElectionDay.isBefore(fiscalYearStart));
    }

    public Optional<LocalDate> findQuickElectionDay() {
        return Optional.ofNullable(quickElectionDay);
    }

    Optional<LocalDate> findQuickRevocationDay() {
        return Optional.ofNullable(quickRevocationDay);
    }

    Optional<Rate> findPriorQuickMethodRate() {
        return Optional.ofNullable(priorQuickMethodRate);
    }

    Optional<HstComparison.Period> findElectedPeriod() {
        return Optional.ofNullable(electedPeriod);
    }

    /** Whether the election takes effect in the fiscal year: on or after its first day. */
    boolean isQuickElectionInTheFiscalYear() {
        return fiscalYearStart != null && quickElectionDay != null && !quickElectionDay.isBefore(fiscalYearStart);
    }

    /** Whether its months, where given, are a fiscal year's twelve (ETA s. 243(1), (2)). */
    boolean givesWholeFiscalYearOfMonths() {
        return months.isEmpty() || months.size() == QuickElectionWindow.MONTHS;
    }

    /** The year's fiscal quarters, three of its months each; none without months. */
    @JsonIgnore
    List<Quarter> getQuarters() {
        if (months.size() != QuickElectionWindow.MONTHS) {
            return List.of();
        }
        boolean associates = true;
        for (int i = 0; i < months.size(); i++) {
            if (months.get(i).findAssociatedSupplies().isEmpty()) {
                associates = false;
                break;
            }
        }
        var quarters = new java.util.ArrayList<Quarter>(FiscalCalendar.QUARTERS);
        for (int q = 0; q < FiscalCalendar.QUARTERS; q++) {
            quarters.add(
                    Quarter.of(months.subList(MONTHS_A_QUARTER * q, MONTHS_A_QUARTER * (q + 1)), q, this, associates));
        }
        return quarters;
    }

    /** The passenger vehicles whose credits are claimed in fiscal months {@code from} to {@code to} (from 0). */
    Stream<PassengerVehicle> vehiclesIn(List<PassengerVehicle> vehicles, int from, int to) {
        return vehicles.stream()
                .filter(v -> v.findFiscalMonth()
                        .map(m -> m - 1 >= from && m - 1 < to)
                        .orElse(false));
    }

    Optional<FiscalCalendar> findFiscalCalendar() {
        return Optional.ofNullable(fiscalYearStart)
                .map(start -> FiscalCalendar.builder().start(start).build());
    }

    Optional<List<Money>> findQuarterlyPurchases() {
        var quarters = getQuarters();
        return quarters.isEmpty()
                ? Optional.empty()
                : Optional.of(quarters.stream().map(Quarter::purchases).toList());
    }

    /**
     * An amount of the year's first {@code count} quarters: their months' (no months: the year's spread evenly).
     */
    WorkingMoney partIn(int count, Function<Quarter, Money> quarterPart, Money yearPart) {
        var quarters = getQuarters();
        return quarters.isEmpty()
                ? yearPart.toWorking().times(count).dividedBy(FiscalCalendar.QUARTERS)
                : quarters.subList(0, count).stream()
                        .map(quarterPart)
                        .collect(Money.summing())
                        .toWorking();
    }

    /** The sales of real property that is capital property made in the year's first {@code count} quarters. */
    WorkingMoney capitalRealPropertySalesIn(int count) {
        return partIn(count, Quarter::capitalRealPropertySales, capitalRealPropertySales);
    }

    boolean hasQuarterlyAssociatedSupplies() {
        var quarters = getQuarters();
        return !quarters.isEmpty()
                && quarters.getFirst().findAssociatedSupplies().isPresent();
    }

    Money yearPurchases() {
        return taxableExpenses
                .plus(capitalPurchases)
                .plus(mealsAndEntertainment)
                .plus(longHaulTruckDriverMeals)
                .plus(realPropertyPurchases)
                .plus(vehicles());
    }

    Money vehicles() {
        return Stream.concat(passengerVehicles.stream(), zeroEmissionPassengerVehicles.stream())
                .map(PassengerVehicle::getCost)
                .collect(Money.summing());
    }

    Money vehiclesWithinLimits(PassengerVehicleLimits limits) {
        return Stream.concat(
                        passengerVehicles.stream().map(v -> v.getCost().min(limits.limit(v.getYear()))),
                        zeroEmissionPassengerVehicles.stream()
                                .map(v -> v.getCost().min(limits.zeroEmissionLimit(v.getYear()))))
                .collect(Money.summing());
    }

    /**
     * A threshold period's revenue with HST, as priorRevenue counts it (Streamlined Accounting (GST/HST) Regulations
     * s. 2(3)(a)'s A + B), and its days (C): the total threshold amount takes it × 365 / C.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class ThresholdPeriod {
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
        Money revenue;

        /** Empty: 365. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Positive
        @Max(MOST_FISCAL_YEAR_DAYS)
        @Nullable
        @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
        Integer days;

        /** s. 2(3): (A + B) × 365 / C. */
        WorkingMoney perYear() {
            return days == null || days == DAYS
                    ? revenue.toWorking()
                    : revenue.toWorking().times(DAYS).dividedBy(days);
        }
    }

    /** A passenger vehicle: its cost before HST and the year it was acquired, whose capital cost limit it takes. */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PassengerVehicle {
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "13(7)(g)", name = "Capital cost of a passenger vehicle")
        Money cost;

        @NotNull
        @Min(1991)
        Year year;

        /** The fiscal month (1 to 12) whose return claims its credit: given with the request's months, else none. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Min(1)
        @Max(12)
        @Nullable
        Integer fiscalMonth;

        Optional<Integer> findFiscalMonth() {
            return Optional.ofNullable(fiscalMonth);
        }
    }

    /**
     * One fiscal month's amounts, before HST, each a part of the year's field of the same name: its sales and their
     * parts, zero-rated exports and basic groceries, purchases of each kind, and the associated businesses' supplies.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Month {
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.EXCISE_TAX_ACT, section = "165(1) and (2)", name = "Harmonized sales tax rate")
        Money sales;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(
                act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
                section = "21.1(1)",
                name = "Simplified method threshold amount")
        Money exports = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
        Money basicGrocerySales = Money.ZERO;

        /** The part of the month's sales that is realPropertySales. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(
                act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
                section = "17(1)",
                name = "Tax on supplies other than specified supplies")
        Money realPropertySales = Money.ZERO;

        /** The part of the month's realPropertySales that is realPropertySalesToRegistrants. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.EXCISE_TAX_ACT, section = "221(2)(b)", name = "Real property sold to a registrant")
        Money realPropertySalesToRegistrants = Money.ZERO;

        /** The part of the month's realPropertySales that is capitalRealPropertySales. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
        Money capitalRealPropertySales = Money.ZERO;

        /** The part of the month's sales that is capitalAssetSales. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.STREAMLINED_ACCOUNTING_REGULATIONS, section = "2(3)", name = "Total threshold amount")
        Money capitalAssetSales = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Given
        Money taxableExpenses = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.EXCISE_TAX_ACT, section = "236(1)", name = "Food, beverages and entertainment")
        Money mealsAndEntertainment = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.EXCISE_TAX_ACT, section = "236(1)", name = "Food, beverages and entertainment")
        Money longHaulTruckDriverMeals = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(
                act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
                section = "21.3(2)",
                name = "Streamlined input tax credit method")
        Money capitalPurchases = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(
                act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
                section = "21.3(2)",
                name = "Streamlined input tax credit method")
        Money realPropertyPurchases = Money.ZERO;

        /**
         * The associated businesses' taxable supplies before HST in their fiscal months ending in this one, as
         * associatedSupplies counts them (wherever made, without financial services or sales of their real property
         * that is capital property): the later quarters' threshold amounts (ETA s. 249(2)(b), Streamlined Accounting
         * (GST/HST) Regulations s. 21.1(2)(b)). Given for every month or none; none: last year's associatedSupplies
         * spread evenly.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(
                act = Act.STREAMLINED_ACCOUNTING_REGULATIONS,
                section = "21.1(1)",
                name = "Simplified method threshold amount")
        Money associatedSupplies;

        /**
         * The part of associatedSupplies made in Canada, without exports (Part V of Schedule VI): the reporting
         * period's (ETA s. 249(2)(b)). Empty: associatedSupplies.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.EXCISE_TAX_ACT, section = "249(1)", name = "Threshold amount")
        Money associatedSuppliesInCanada;

        Optional<Money> findAssociatedSupplies() {
            return Optional.ofNullable(associatedSupplies);
        }

        Optional<Money> findAssociatedSuppliesInCanada() {
            return Optional.ofNullable(associatedSuppliesInCanada);
        }

        /** Its purchases of every kind but the passenger vehicles. */
        Money purchases() {
            return taxableExpenses
                    .plus(mealsAndEntertainment)
                    .plus(longHaulTruckDriverMeals)
                    .plus(capitalPurchases)
                    .plus(realPropertyPurchases);
        }
    }

    /**
     * A fiscal quarter's amounts, its three months': purchases of every kind, its passenger vehicles in; the
     * associates' when every month gives them.
     */
    @Builder(toBuilder = true)
    record Quarter(
            Money sales,
            Money exports,
            Money basicGrocerySales,
            Money realPropertySales,
            Money capitalRealPropertySales,
            Money capitalAssetSales,
            Money purchases,
            @Nullable Money associatedSupplies,
            @Nullable Money associatedSuppliesInCanada) {

        static Quarter of(List<Month> months, int index, HstRequest request, boolean associates) {
            int from = MONTHS_A_QUARTER * index;
            int to = from + MONTHS_A_QUARTER;
            Money vehicles = Money.ZERO;
            var pv = request.getPassengerVehicles();
            for (int i = 0; i < pv.size(); i++) {
                var v = pv.get(i);
                var fm = v.findFiscalMonth();
                if (fm.isPresent() && fm.get() - 1 >= from && fm.get() - 1 < to) {
                    vehicles = vehicles.plus(v.getCost());
                }
            }
            var zev = request.getZeroEmissionPassengerVehicles();
            for (int i = 0; i < zev.size(); i++) {
                var v = zev.get(i);
                var fm = v.findFiscalMonth();
                if (fm.isPresent() && fm.get() - 1 >= from && fm.get() - 1 < to) {
                    vehicles = vehicles.plus(v.getCost());
                }
            }
            Money sales = Money.ZERO;
            Money exports = Money.ZERO;
            Money basicGrocerySales = Money.ZERO;
            Money realPropertySales = Money.ZERO;
            Money capitalRealPropertySales = Money.ZERO;
            Money capitalAssetSales = Money.ZERO;
            Money purchases = vehicles;
            Money assocSupplies = associates ? Money.ZERO : null;
            Money assocInCanada = associates ? Money.ZERO : null;
            for (int i = 0; i < months.size(); i++) {
                var m = months.get(i);
                sales = sales.plus(m.getSales());
                exports = exports.plus(m.getExports());
                basicGrocerySales = basicGrocerySales.plus(m.getBasicGrocerySales());
                realPropertySales = realPropertySales.plus(m.getRealPropertySales());
                capitalRealPropertySales = capitalRealPropertySales.plus(m.getCapitalRealPropertySales());
                capitalAssetSales = capitalAssetSales.plus(m.getCapitalAssetSales());
                purchases = purchases.plus(m.purchases());
                if (associates) {
                    Money as = m.findAssociatedSupplies().orElseThrow();
                    assocSupplies =
                            java.util.Objects.requireNonNull(assocSupplies).plus(as);
                    assocInCanada = java.util.Objects.requireNonNull(assocInCanada)
                            .plus(m.findAssociatedSuppliesInCanada().orElse(as));
                }
            }
            return Quarter.builder()
                    .sales(sales)
                    .exports(exports)
                    .basicGrocerySales(basicGrocerySales)
                    .realPropertySales(realPropertySales)
                    .capitalRealPropertySales(capitalRealPropertySales)
                    .capitalAssetSales(capitalAssetSales)
                    .purchases(purchases)
                    .associatedSupplies(assocSupplies)
                    .associatedSuppliesInCanada(assocInCanada)
                    .build();
        }

        Optional<Money> findAssociatedSupplies() {
            return Optional.ofNullable(associatedSupplies);
        }

        Optional<Money> findAssociatedSuppliesInCanada() {
            return Optional.ofNullable(associatedSuppliesInCanada);
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @OverThresholdWithinQuarter
    @OverThresholdOnlyOverLimit
    public static class SmallSupplierQuarters {
        @NotNull
        @Statute(act = Act.EXCISE_TAX_ACT, section = "148(1)", name = "Small suppliers")
        Year fromYear;

        @Min(1)
        @Max(4)
        @Statute(act = Act.EXCISE_TAX_ACT, section = "148(1)", name = "Small suppliers")
        int fromQuarter;

        @Builder.Default
        @NotEmpty
        List<@NotNull @Valid CalendarQuarter> quarters = List.of();

        /**
         * The first day of the calendar quarter {@code index} quarters after the first given (one before it when
         * negative).
         */
        LocalDate start(int index) {
            return fromYear.atMonth(MONTHS_A_QUARTER * (fromQuarter - 1) + 1)
                    .atDay(1)
                    .plusMonths((long) MONTHS_A_QUARTER * index);
        }
    }

    /**
     * One calendar quarter's taxable supplies (ETA s. 148): the consideration that became due in it, or was paid in it
     * without having become due, for supplies made inside or outside Canada (zero-rated ones in), without financial
     * services, sales of capital property and the goodwill of a business sold, before the tax.
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class CalendarQuarter {
        @NotNull
        @PositiveOrZero
        @Statute(act = Act.EXCISE_TAX_ACT, section = "148(1)", name = "Small suppliers")
        Money taxableSupplies;

        /**
         * The same of the persons associated with it (ETA s. 148(4)), taken as associated throughout the quarters given
         * (s. 148 counts those associated at the beginning of the quarter it tests).
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.EXCISE_TAX_ACT, section = "148(1)", name = "Small suppliers")
        Money associatedSupplies = Money.ZERO;

        /**
         * In a quarter whose taxable supplies, with the associates', passed the small supplier limit: the day of the
         * supply that took them over it, from which it isn't a small supplier (s. 148(2)). Empty: the day they pass it
         * spread evenly through the quarter's days.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.EXCISE_TAX_ACT, section = "148(2)", name = "Small supplier exception")
        LocalDate overThresholdOn;

        Optional<LocalDate> findOverThresholdOn() {
            return Optional.ofNullable(overThresholdOn);
        }

        Money total() {
            return taxableSupplies.plus(associatedSupplies);
        }
    }

    public enum BusinessType {
        /** Provides services (most consultants and contractors). */
        SERVICES {
            @Override
            Rate effectiveRate(HstTables.QuickMethod rules, HstRequest request) {
                return rules.rate(this);
            }
        },
        /** Mostly buys goods to resell. */
        GOODS_FOR_RESALE {
            // The goods rate where the threshold period's cost of property for sale is at least 40% of its basic
            // threshold amount (Streamlined Accounting (GST/HST) Regulations s. 15(5)(a)); below it the services rate,
            // still on the quick method. No cost given: taken as declared.
            @Override
            Rate effectiveRate(HstTables.QuickMethod rules, HstRequest request) {
                return request.findCostOfPropertyForSale()
                                .filter(cost -> cost.toWorking().isLessThan(request.goodsMinimum(rules)))
                                .isPresent()
                        ? SERVICES.effectiveRate(rules, request)
                        : rules.rate(this);
            }
        };

        /** The quick method's remittance rate the business pays. */
        abstract Rate effectiveRate(HstTables.QuickMethod rules, HstRequest request);
    }
}
