package com.jagsits.financial.estate;

import static com.jagsits.financial.common.form.Form.T1;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_3;
import static com.jagsits.financial.common.form.Form.T2125;
import static com.jagsits.financial.common.form.Form.T4FHSA;
import static com.jagsits.financial.common.form.Form.T4RIF;
import static com.jagsits.financial.common.form.Form.T4RSP;
import static com.jagsits.financial.common.form.Form.T776;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.IncomeFrom;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Each property at its holder's death, and what it puts on the final return and, where it passes to them, the
 * surviving spouse's or financially dependent child or grandchild's return.
 *
 * @param properties            each property's disposition; a residence used partly to earn income three under its
 *                              propertyId, the residence's share, its building's income share (DEPRECIABLE_PROPERTY,
 *                              s. 13(7)(c)) and its land's (CAPITAL_PROPERTY, s. 45(1)(b))
 * @param finalReturn           the deceased's income from the properties, for the year of death
 * @param spouse                the surviving spouse's, from what the deceased's RRSPs, RRIFs and FHSAs paid them, for
 *                              the year paid
 * @param childrenOrGrandchildren each child or grandchild's income and transfer deductions, keyed by id in request order
 * @param depreciableClasses    each class of the deceased's depreciable property, keyed by id in request order, its row
 *                              in Area A of the final return's T776 (a rental's) or T2125 (a business's)
 */
@Builder(toBuilder = true)
public record PropertyAtDeath(
        Engine engine,
        Year year,
        List<Disposition> properties,
        Map<String, CcaClass> depreciableClasses,
        Income finalReturn,
        Income spouse,
        Map<String, Income> childrenOrGrandchildren,
        List<Warning> warnings)
        implements Warned<PropertyAtDeath> {

    @Override
    public PropertyAtDeath withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static PropertyAtDeathBuilder builder() {
        return new PropertyAtDeathBuilder()
                .depreciableClasses(Map.of())
                .childrenOrGrandchildren(Map.of())
                .warnings(List.of());
    }

    public PropertyAtDeath {
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        requireNonNull(year);
        properties = List.copyOf(properties);
        depreciableClasses = Collections.unmodifiableMap(new LinkedHashMap<>(depreciableClasses));
        requireNonNull(finalReturn);
        requireNonNull(spouse);
        childrenOrGrandchildren = Collections.unmodifiableMap(new LinkedHashMap<>(childrenOrGrandchildren));
    }

    /**
     * A class of depreciable property at the death: all of it disposed of, so its undepreciated capital cost after is
     * recaptured where negative (s. 13(1)) or a terminal loss where positive (s. 20(16)), and no allowance is claimed.
     *
     * Its lines are T776's for a rental's class, T2125's for a business's (incomeFrom).
     *
     * @param proceedsOfDispositions each property's proceeds up to its capital cost (s. 13(21) "undepreciated capital
     *                               cost" F)
     */
    @Builder(toBuilder = true)
    public record CcaClass(
            String classNumber,
            IncomeFrom incomeFrom,

            @FormLine(form = T2125, line = "Part 1", name = "Business name") @Nullable
            String businessName,

            @FormLine(
                    form = T776,
                    line = "Area A column 2",
                    name = "Undepreciated capital cost at the start of the year",
                    precision = Precision.CENTS)
            @FormLine(
                    form = T2125,
                    line = "Area A column 2",
                    name = "Undepreciated capital cost at the start of the year",
                    precision = Precision.CENTS)
            Money undepreciatedCapitalCost,

            @FormLine(
                    form = T776,
                    line = "Area A column 3",
                    name = "Cost of additions in the year",
                    precision = Precision.CENTS)
            @FormLine(
                    form = T2125,
                    line = "Area A column 3",
                    name = "Cost of additions in the year",
                    precision = Precision.CENTS)
            Money additions,

            @FormLine(
                    form = T776,
                    line = "Area A column 5",
                    name = "Proceeds of dispositions in the year",
                    precision = Precision.CENTS)
            @FormLine(
                    form = T2125,
                    line = "Area A column 5",
                    name = "Proceeds of dispositions in the year",
                    precision = Precision.CENTS)
            Money proceedsOfDispositions,

            @FormLine(
                    form = T776,
                    line = "Area A column 7",
                    name = "UCC after additions and dispositions",
                    precision = Precision.CENTS)
            @FormLine(
                    form = T2125,
                    line = "Area A column 7",
                    name = "UCC after additions and dispositions",
                    precision = Precision.CENTS)
            Money undepreciatedCapitalCostAfter,

            @FormLine(
                    form = T776,
                    line = "9947",
                    name = "Recaptured capital cost allowance",
                    precision = Precision.CENTS)
            @FormLine(form = T2125, line = "8230", name = "Other income", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "13(1)", name = "Recaptured depreciation")
            Money recapturedCapitalCostAllowance,

            @FormLine(form = T776, line = "9948", name = "Terminal loss", precision = Precision.CENTS)
            @FormLine(form = T2125, line = "9270", name = "Other expenses", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "20(16)", name = "Terminal loss")
            Money terminalLoss) {

        public CcaClass {
            requireNonNull(classNumber);
            requireNonNull(incomeFrom);
            requireNonNull(undepreciatedCapitalCost);
            requireNonNull(additions);
            requireNonNull(proceedsOfDispositions);
            requireNonNull(undepreciatedCapitalCostAfter);
            requireNonNull(recapturedCapitalCostAllowance);
            requireNonNull(terminalLoss);
        }
    }

    /**
     * One property, the deceased's interest in it.
     *
     * @param adjustedCostBase depreciable property's its capital cost (s. 54 "adjusted cost base" (a))
     * @param recipientCost what the spouse, the trust or the estate is deemed to have acquired capital property at (s.
     *                      70(5)(b), 70(6)(d); land under a building s. 70(5)(d)(ii)); 0 for an RRSP, RRIF or TFSA
     * @param recipientCapitalCost depreciable property's capital cost to them for ss. 13 and 20: the deceased's where
     *                      that is more than their cost, or than the proceeds s. 13(21.1) redetermined, else their cost
     *                      (s. 70(5)(c)(i), (d)(i)(A), (6)(e)); 0 for other property
     * @param depreciationDeemedAllowed depreciable property's: what of the recipient's capital cost is deemed allowed
     *                      them as capital cost allowance, so their undepreciated capital cost is the deceased's
     *                      proceeds (s. 70(5)(c)(ii), (d)(i)(B))
     * @param rolledOver    whether it passed to the spouse or the trust at its cost (s. 70(6)), an RRSP or a RRIF
     *                      paid to the spouse (its value their income, not the deceased's), or a RRIF or TFSA to its
     *                      successor
     * @param eligibleAmount what of a designated benefit the spouse or infirm child or grandchild may transfer; T4RIF
     *                      box 24 ("Excess amount", confirmed from stored T4RIF and T4079 forms)
     * @param toEstate      its value passing to the estate, or to another beneficiary than the spouse or a named child
     *                      or grandchild
     * @param toSpouse      its value passing to the spouse or the trust
     * @param toChildOrGrandchild its value passing to a named child or grandchild (when {@code passesTo} is
     *                      {@code CHILD_OR_GRANDCHILD})
     */
    @Builder(toBuilder = true)
    public record Disposition(
            String propertyId,
            PropertyAtDeathCalculator.Type type,
            PassesTo passesTo,

            @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
            Money fairMarketValue,

            @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "70(6)",
                    name = "Where transfer or distribution to spouse or spouse trust")
            Money deemedProceeds,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            Money adjustedCostBase,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(2)(b)", name = "Principal residence")
            Money principalResidenceExemption,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            @Statute(act = Act.INCOME_TAX_ACT, section = "46(1)", name = "Personal-use property")
            Money capitalGain,

            @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "70(6)",
                    name = "Where transfer or distribution to spouse or spouse trust")
            Money recipientCost,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "70(5)(c)",
                    name = "Capital cost of depreciable property acquired on death")
            @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)(d)", name = "Capital cost where proceeds redetermined")
            Money recipientCapitalCost,

            @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
            Money depreciationDeemedAllowed,

            boolean rolledOver,

            @FormLine(form = T4RSP, line = "34", name = "Amounts deemed received on death", precision = Precision.CENTS)
            Money rrspDeemedReceived,

            @FormLine(form = T4RSP, line = "18", name = "Refund of premiums", precision = Precision.CENTS)
            @FormLine(form = T4RSP, line = "28", name = "Other income or deductions", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"refund of premiums\"", name = "Refund of premiums")
            Money refundOfPremiums,

            @FormLine(form = T4RIF, line = "18", name = "Amounts deemed received on death", precision = Precision.CENTS)
            Money rrifDeemedReceived,

            @FormLine(form = T4RIF, line = "16", name = "Taxable amounts", precision = Precision.CENTS)
            @FormLine(form = T4RIF, line = "22", name = "Other income or deductions", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(1) \"designated benefit\"", name = "Designated benefit")
            Money designatedBenefit,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(6.11)", name = "Transfer of designated benefit")
            @FormLine(form = T4RIF, line = "24", name = "Excess amount", precision = Precision.CENTS)
            Money eligibleAmount,

            @FormLine(
                    form = T4FHSA,
                    line = "24",
                    name = "FHSA beneficiary distributions received",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.6(14)", name = "Distribution on death")
            @Nullable
            Money fhsaBeneficiaryDistribution,

            @Planner Money toEstate,
            @Planner Money toSpouse,
            @Planner @Nullable Money toChildOrGrandchild) {

        public Disposition {
            requireNonNull(propertyId);
            requireNonNull(type);
            requireNonNull(passesTo);
            requireNonNull(fairMarketValue);
            requireNonNull(deemedProceeds);
            requireNonNull(adjustedCostBase);
            requireNonNull(principalResidenceExemption);
            requireNonNull(capitalGain);
            requireNonNull(recipientCost);
            requireNonNull(recipientCapitalCost);
            requireNonNull(depreciationDeemedAllowed);
            requireNonNull(rrspDeemedReceived);
            requireNonNull(refundOfPremiums);
            requireNonNull(rrifDeemedReceived);
            requireNonNull(designatedBenefit);
            requireNonNull(eligibleAmount);
            requireNonNull(toEstate);
            requireNonNull(toSpouse);
        }
    }

    /**
     * A return's amounts from the properties.
     *
     * @param pensionIncome the spouse's: a designated benefit received because the annuitant, their spouse, died
     * @param rentalIncome  the final return's: the rental's classes' recaptures less their terminal losses (T776 lines
     *                      9947, 9948), what the depreciable property adds to the year's net rental income
     * @param businessIncome the final return's: a business's classes' recaptures less their terminal losses (T2125
     *                      lines 8230, 9270), what they add to its net income (line 9946); professionalIncome and
     *                      commissionIncome the same for a profession's and a business earning commissions
     */
    @Builder(toBuilder = true)
    public record Income(
            @FormLine(
                    form = T1_SCHEDULE_3,
                    line = "19700",
                    name = "Total capital gains (or losses)",
                    precision = Precision.CENTS)
            Money totalCapitalGains,

            @FormLine(form = T1, line = "12700", name = "Taxable capital gains", precision = Precision.CENTS)
            Money taxableCapitalGains,

            @FormLine(
                    form = T1,
                    line = "11500",
                    name = "Other pensions and superannuation",
                    precision = Precision.CENTS)
            Money pensionIncome,

            @FormLine(form = T1, line = "12600", name = "Net rental income", precision = Precision.CENTS)
            Money rentalIncome,

            @FormLine(form = T1, line = "13500", name = "Business income", precision = Precision.CENTS)
            Money businessIncome,

            @FormLine(form = T1, line = "13700", name = "Professional income", precision = Precision.CENTS)
            Money professionalIncome,

            @FormLine(form = T1, line = "13900", name = "Commission income", precision = Precision.CENTS)
            Money commissionIncome,

            @FormLine(form = T1, line = "12900", name = "RRSP income", precision = Precision.CENTS)
            Money rrspIncome,

            @FormLine(form = T1, line = "12906", name = "Taxable FHSA income – other", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.6(14)", name = "Distribution on death")
            @Nullable
            Money fhsaOtherIncome,

            @FormLine(form = T1, line = "13000", name = "Other income", precision = Precision.CENTS)
            Money otherIncome,

            @Statute(act = Act.INCOME_TAX_ACT, section = "60(l)", name = "Transfer of refund of premiums under RRSP")
            @FormLine(form = T1, line = "20800", name = "RRSP deduction", precision = Precision.CENTS)
            Money rrspDeduction,

            @Statute(act = Act.INCOME_TAX_ACT, section = "60(l)", name = "Transfer of refund of premiums under RRSP")
            @FormLine(form = T1, line = "23200", name = "Other deductions", precision = Precision.CENTS)
            Money otherDeductions) {

        public static final Income NONE = Income.builder()
                .totalCapitalGains(Money.ZERO)
                .taxableCapitalGains(Money.ZERO)
                .pensionIncome(Money.ZERO)
                .rentalIncome(Money.ZERO)
                .businessIncome(Money.ZERO)
                .professionalIncome(Money.ZERO)
                .commissionIncome(Money.ZERO)
                .rrspIncome(Money.ZERO)
                .otherIncome(Money.ZERO)
                .rrspDeduction(Money.ZERO)
                .otherDeductions(Money.ZERO)
                .build();

        public Income {
            requireNonNull(totalCapitalGains);
            requireNonNull(taxableCapitalGains);
            requireNonNull(pensionIncome);
            requireNonNull(rentalIncome);
            requireNonNull(businessIncome);
            requireNonNull(professionalIncome);
            requireNonNull(commissionIncome);
            requireNonNull(rrspIncome);
            requireNonNull(otherIncome);
            requireNonNull(rrspDeduction);
            requireNonNull(otherDeductions);
        }
    }
}
