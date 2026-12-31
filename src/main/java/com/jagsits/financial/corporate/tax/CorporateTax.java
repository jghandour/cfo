package com.jagsits.financial.corporate.tax;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLossBalances;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's year by its T2's lines, each worked out by its schedule's class ({@link T2Return}).
 *
 * @param fullRateTaxableIncome             taxable income taxed at the general rate (federal, s. 123.4): neither small
 *                                          business income nor aggregate investment income; the general tax
 *                                          reduction's base
 * @param aggregateInvestmentIncome         interest, foreign and rental income and taxable capital gains
 * @param adjustedAggregateInvestmentIncome investment income before net capital losses carried over, plus portfolio
 *                                          dividends: next year's grind
 * @param nextYearBusinessLimit             the associated group's federal business limit next year after the passive-
 *                                          income grind on this year's group adjusted aggregate investment income
 *                                          (taxable capital assumed unchanged)
 * @param nextYearBeforeLast                next year's year before last, as the group's totals give it (the calculator
 *                                          adds it with the payments); none where last year's figures aren't shown
 * @param earlierYearsAdjustedAggregateInvestmentIncome the adjusted aggregate investment income of its taxation years
 *                                          before this one that ended in the calendar year this one ends in (the
 *                                          calculator adds it with the payments); none where its last year ended in an
 *                                          earlier calendar year
 * @param associated                        associated with another corporation in the year (s. 125(2)): next year's
 *                                          last year's (the calculator adds it with the payments)
 * @param taxYearStart                      its taxation year's first day: next year's last year's (T2 line 060)
 * @param nextLastYearOfMoreThan182Days     next year's (Reg. 5301(3)(b)), where this year has fewer than 183 days
 * @param woundUpSubsidiaries               the subsidiaries of the request wound up into it under s. 88(1) whose
 *                                          assets it received in the year, as its next year opens with them (the
 *                                          calculator adds them once their wind-ups settle)
 * @param receivedOnWindingUp               what those passed to it in the year as its return took them, each with its
 *                                          next opening's row: the year as filed gives them
 * @param nonCapitalCarryBackRoom          what is left of the year's non-capital loss to carry back before lines 901 to
 *                                          913 ask it (Schedule 4's), for {@link #carryBackWithinTheLosses}; none
 *                                          where the year was built without it
 * @param capitalCarryBackRoom             the same of its capital loss in full, before lines 951 to 953
 * @param nonCapitalLoss                    this year's non-capital loss: carried forward
 * @param netCapitalLoss                    this year's net capital loss, the allowable part at the law's inclusion rate
 *                                          (as losses are carried): carried forward or back
 * @param nonCapitalLossDeduction           non-capital losses of earlier years deducted (s. 111(1)(a): filed whole up
 *     to available losses; any excess past income reduces taxable income to nil and is consumed without creating a new
 *     loss)
 * @param nonCapitalLosses                  non-capital losses carried forward at year end
 * @param nonCapitalLossesByYear            those by the taxation year each arose in, named by its last day
 * @param foreignTaxDeduction               the foreign tax on its investment income the credits couldn't use, deducted
 *                                          from that income instead
 * @param netCapitalLossDeduction           net capital losses of earlier years deducted (the taxable part), up to the
 *                                          year's taxable capital gains
 * @param netCapitalLossesClaimed           s. 111(1.1)(a)'s A: what line 332's deduction took of each loss year's
 *                                          balance, at the loss year's inclusion rate (the deduction's part from it × C/B,
 *                                          at the cent), by the taxation year each arose in, named by its last day
 * @param netCapitalLosses                  net capital losses carried forward at year end, the taxable part: those
 *                                          carried in less the deduction, plus the year's net capital loss at the
 *                                          inclusion rate, by the taxation year each arose in, named by its last day
 * @param netCapitalLossesDeductible        the most a claim of them can take (s. 111(1.1)), in whole dollars as line
 *                                          332 writes it: the least of those carried in (each at the year's rate,
 *                                          unrounded) and the year's taxable capital gains
 * @param netCapitalLossInclusionRates      of {@code netCapitalLosses}' loss years, each whose inclusion rate isn't the
 *                                          one in force for its year (a year a stress case's change fell inside, at
 *                                          its blended rate), which next year's opening carries
 * @param capitalGainsInclusionRate         the year's (s. 38(a)'s fraction for it), at which line 225's claim in full
 *                                          is taken: where a stress case's change falls inside the year, its blended
 *                                          rate ({@link T2Schedule6}), the year's own effective rate
 * @param lawInclusionRate                  the law's, at which losses of other years are carried
 * @param donationsDeducted                 gifts deducted from taxable income: this year's and earlier years', up to
 *                                          the limit on net income
 * @param donationsCarriedForward           gifts not yet deducted at year end, by the taxation year made in, named by
 *                                          its last day
 * @param taxableIncome                     business income plus aggregate investment income, less the non-capital
 *                                          losses deducted (Canadian dividends are deducted)
 * @param partIV                            Part IV tax on Canadian dividends received (federal, refundable), by the
 *                                          dividends it's on
 * @param dividendRefundRate                the year's refund per dollar of taxable dividends paid, while the RDTOH
 *                                          lasts
 * @param dividendsToRecoverRdtoh           taxable dividends that would recover the closing RDTOH balances
 * @param eligibleDividendsWithinGrip       the year's eligible dividends less their excessive designations, at the
 *                                          cent: what next year's GRIP takes off (s. 89(1) "general rate income
 *                                          pool", G), nil where (c) makes each excessive whole, else the dividends up
 *                                          to the pool
 * @param separateDividend                  of the eligible dividends paid, what s. 185.1(2) elects a separate taxable
 *                                          dividend, at the cent (line 180 writes it in dollars)
 * @param grip                              at the year end as s. 89(1) has it: last year's eligible dividends come off,
 *                                          this year's next year
 * @param cdaLifeInsurance                  the CDA's life insurance part at year end (s. 89(1) "capital dividend
 *     account" (d)), negative while the policies' cost bases pass their proceeds; at its start too, before the year's
 *     policies
 * @param cdaNetGains                       the CDA's gains part at year end: the non-taxable part of every capital
 *                                          gain less the non-allowable part of every capital loss, negative while the
 *                                          losses are larger; only what's above zero is in the CDA
 * @param cdaCapitalDividendsReceived       the CDA's capital dividends received ((b)) at year end, since it began
 * @param cdaCapitalDividendsPaid           the capital dividends that became payable at year end, since it began, as
 *                                          the account takes them off
 * @param safeIncomeOnHand                  where the request gives its opening: its safe income on hand's year
 *                                          ({@link SafeIncome#account}), the closing next year's opening
 * @param safeIncomeByHolder                of that opening, each row's part a holder of the request receives on its
 *                                          shares ({@link SafeIncome#attributed})
 * @param additions                         where each notional account's additions came from
 * @param refundableDividendTaxOnHand       T2 page 7's lines beside the two RDTOH accounts: last year's balances
 *                                          and refunds, what was transferred in, and the year end's before the refund
 * @param schedule33                        Schedule 33's lines, with a balance sheet in the request
 * @param payments                          when the tax is paid, for a calendar tax year
 * @param windUp                            a corporation winding up: what it paid out; null when it carries on
 * @param reassessed                        where the request gives the year as last assessed: what this return changes
 *     of it; null for a return as filed
 * @param tables                            the federal and provincial tables read
 */
@With
@Builder(toBuilder = true)
public record CorporateTax(
        @JsonIgnore CorporationId id,
        @Nullable String name,

        @Statute(act = Act.INCOME_TAX_ACT, section = "123.4(1)", name = "Full rate taxable income")
        Money fullRateTaxableIncome,

        @FormLine(form = Form.T2, line = "440", name = "Aggregate investment income", precision = Precision.DOLLARS)
        Money aggregateInvestmentIncome,

        @Statute(act = Act.INCOME_TAX_ACT, section = "125(7)", name = "Adjusted aggregate investment income")
        Money adjustedAggregateInvestmentIncome,

        @Statute(act = Act.INCOME_TAX_ACT, section = "125(5.1)", name = "Business limit reduction")
        Money nextYearBusinessLimit,

        @Statute(act = Act.INCOME_TAX_ACT, section = "20(12)", name = "Foreign non-business income tax deduction")
        Money foreignTaxDeduction,

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(8) \"non-capital loss\"", name = "Non-capital loss")
        Money nonCapitalLoss,

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(8) \"net capital loss\"", name = "Net capital loss")
        Money netCapitalLoss,

        @FormLine(
                form = Form.T2,
                line = "331",
                name = "Non-capital losses of previous tax years",
                precision = Precision.DOLLARS)
        Money nonCapitalLossDeduction,

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        Money nonCapitalLosses,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        Map<LocalDate, Money> nonCapitalLossesByYear,

        @JsonIgnore
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"excessive eligible dividend designation\"",
                name = "Excessive eligible dividend designation")
        Money excessEligibleDividends,

        @JsonIgnore
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "185.1(1)(a)",
                name = "Tax on excessive eligible dividend designations")
        Rate partIII1TaxRate,

        // (a)'s 20% and (b)'s 10%: the rate on a designation (c) describes, in one product.
        @JsonIgnore
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "185.1(1)",
                name = "Tax on excessive eligible dividend designations")
        Rate artificialDesignationTaxRate,

        @JsonIgnore
        @Statute(act = Act.INCOME_TAX_ACT, section = "186(1)(a)", name = "Part IV tax on portfolio dividends")
        Fraction partIVTaxRate,

        @JsonIgnore
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"excessive eligible dividend designation\"",
                name = "Excessive eligible dividend designation")
        boolean artificialEligibleDesignation,

        @JsonIgnore
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "184(2)",
                name = "Capital dividends in excess of the capital dividend account")
        Money excessCapitalDividends,

        @JsonIgnore
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "184(2)",
                name = "Capital dividends in excess of the capital dividend account")
        Rate partIIITaxRate,

        @JsonIgnore
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"general rate income pool\"",
                name = "General rate income pool")
        Money eligibleDividendsWithinGrip,

        @JsonIgnore
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "185.1(2)(b)",
                name = "Election to treat excessive eligible dividend designation as an ordinary dividend")
        Money separateDividend,

        @FormLine(
                form = Form.T2,
                line = "332",
                name = "Net capital losses of previous tax years",
                precision = Precision.DOLLARS)
        Money netCapitalLossDeduction,

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1.1)", name = "Net capital losses")
        Map<LocalDate, Money> netCapitalLossesClaimed,

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        Map<LocalDate, Money> netCapitalLosses,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "111(1.1)", name = "Net capital losses")
        Map<LocalDate, Rate> netCapitalLossInclusionRates,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "111(1.1)", name = "Net capital losses")
        Money netCapitalLossesDeductible,

        @JsonIgnore
        @Statute(act = Act.INCOME_TAX_ACT, section = "38", name = "Taxable capital gain and allowable capital loss")
        Rate capitalGainsInclusionRate,

        @JsonIgnore
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(8)", name = "Net capital loss and non-capital loss")
        Rate lawInclusionRate,

        @FormLine(form = Form.T2, line = "311", name = "Charitable donations", precision = Precision.DOLLARS)
        Money donationsDeducted,

        @Statute(act = Act.INCOME_TAX_ACT, section = "110.1(1)(a)", name = "Charitable gifts")
        Map<LocalDate, Money> donationsCarriedForward,

        @FormLine(form = Form.T2, line = "360", name = "Taxable income", precision = Precision.DOLLARS)
        Money taxableIncome,

        @FormLine(
                form = Form.T2,
                line = "300",
                name = "Net income or (loss) for income tax purposes",
                precision = Precision.DOLLARS)
        Money netIncome,

        @FormLine(
                form = Form.T2,
                line = "320",
                name = "Taxable dividends deductible under section 112 or 113, or subsection 138(6)",
                precision = Precision.DOLLARS)
        Money taxableDividendsDeductible,

        @Statute(act = Act.INCOME_TAX_ACT, section = "55(2)", name = "Deemed proceeds or gain") @Nullable
        Money safeIncomeCapitalGain,

        T2Schedule1.Lines schedule1,
        T2Schedule2.Lines schedule2,
        T2Schedule4.Lines schedule4,
        T2Schedule6.Lines schedule6,
        T2Schedule7.Lines schedule7,
        T2PartI.SmallBusinessDeduction smallBusinessDeduction,

        @Nullable T2Schedule33 schedule33,

        @OnForm(Form.T2) FederalPartI federal,
        ProvincialPartI provincial,
        PartIVTax partIV,

        @FormLine(form = Form.T2, line = "710", name = "Part III.1 tax payable", precision = Precision.DOLLARS)
        Money partIII1Tax,

        // In dollars, as line 710 that it joins.
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"excessive eligible dividend designation\" (c)",
                name = "Excessive eligible dividend designation")
        Money artificialDesignation,

        // In dollars, as line 710 that it joins.
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "185.1(1)",
                name = "Tax on excessive eligible dividend designations")
        Money artificialDesignationTax,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "184(2)",
                name = "Capital dividends in excess of the capital dividend account")
        Money partIIITax,

        List<ExcessCapitalDividend> excessCapitalDividendsByDay,
        List<CdaBeforeDividends> cdaBeforeDividends,
        List<T2054> capitalDividendElections,

        T2Schedule3Lines schedule3,
        DividendRefundLines dividendRefund,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "129(1)", name = "Dividend refund")
        Fraction dividendRefundRate,

        RdtohRecovery dividendsToRecoverRdtoh,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"general rate income pool\"",
                name = "General rate income pool")
        NotionalAccountYear grip,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "129(4) \"eligible refundable dividend tax on hand\"",
                name = "Eligible refundable dividend tax on hand")
        NotionalAccountYear eligibleRdtoh,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "129(4) \"non-eligible refundable dividend tax on hand\"",
                name = "Non-eligible refundable dividend tax on hand")
        NotionalAccountYear nonEligibleRdtoh,

        RefundableDividendTaxOnHandLines refundableDividendTaxOnHand,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"capital dividend account\"",
                name = "Capital dividend account")
        NotionalAccountYear cda,

        @Statute(act = Act.INCOME_TAX_ACT, section = "55(2.1)(c)", name = "Safe income") @Nullable
        NotionalAccountYear safeIncomeOnHand,

        @Statute(act = Act.INCOME_TAX_ACT, section = "55(2.1)(c)", name = "Safe income")
        List<SafeIncomeOfAHolder> safeIncomeByHolder,

        T2Schedule53Lines schedule53,
        T2Schedule55Lines schedule55,
        T2Schedule89Lines schedule89,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "89(1)", name = "Capital dividend account")
        Money cdaNetGains,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "89(1)", name = "Capital dividend account")
        Money cdaLifeInsurance,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "89(1)", name = "Capital dividend account")
        Money cdaCapitalDividendsReceived,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "89(1)", name = "Capital dividend account")
        Money cdaCapitalDividendsPaid,

        NotionalAccountAdditions additions,
        InstalmentSchedule payments,
        @JsonIgnore Opening.@Nullable YearBeforeLast nextYearBeforeLast,

        @JsonIgnore
        @Statute(act = Act.INCOME_TAX_ACT, section = "125(5.1)", name = "Business limit reduction")
        @Nullable
        Money earlierYearsAdjustedAggregateInvestmentIncome,

        @JsonIgnore boolean associated,
        @JsonIgnore LocalDate taxYearStart,
        @JsonIgnore Opening.@Nullable LastYearOfMoreThan182Days nextLastYearOfMoreThan182Days,
        @JsonIgnore List<Opening.WoundUpSubsidiary> woundUpSubsidiaries,
        @JsonIgnore List<ReceivedOnWindingUp> receivedOnWindingUp,
        @JsonIgnore T2Schedule4.@Nullable Room nonCapitalCarryBackRoom,
        @JsonIgnore T2Schedule4.@Nullable Room capitalCarryBackRoom,
        @Nullable WindUpPaidOut windUp,
        @Nullable ReassessmentChange reassessed,
        List<ElectionMade> elections,
        List<Warning> warnings,
        @JsonIgnore TablesUsed tables)
        implements Deflatable<CorporateTax> {

    public CorporateTax {
        // nextYearBusinessLimit and payments come from the group's totals, so the calculator adds
        // them once every corporation in it has its tax; every CorporateTax it returns has them.
        requireNonNull(id);
        requireNonNull(tables);
        requireNonNull(taxYearStart);
        requireNonNull(fullRateTaxableIncome);
        requireNonNull(aggregateInvestmentIncome);
        requireNonNull(adjustedAggregateInvestmentIncome);
        requireNonNull(nonCapitalLoss);
        requireNonNull(netCapitalLoss);
        requireNonNull(nonCapitalLossDeduction);
        requireNonNull(nonCapitalLosses);
        nonCapitalLossesByYear = unmodifiableMap(new LinkedHashMap<>(nonCapitalLossesByYear));
        requireNonNull(foreignTaxDeduction);
        requireNonNull(excessEligibleDividends);
        requireNonNull(partIII1TaxRate);
        requireNonNull(artificialDesignationTaxRate);
        requireNonNull(partIVTaxRate);
        requireNonNull(excessCapitalDividends);
        requireNonNull(partIIITaxRate);
        requireNonNull(eligibleDividendsWithinGrip);
        requireNonNull(separateDividend);
        requireNonNull(netCapitalLossDeduction);
        netCapitalLossesClaimed = unmodifiableMap(new LinkedHashMap<>(netCapitalLossesClaimed));
        netCapitalLosses = unmodifiableMap(new LinkedHashMap<>(netCapitalLosses));
        netCapitalLossInclusionRates = unmodifiableMap(new LinkedHashMap<>(netCapitalLossInclusionRates));
        requireNonNull(netCapitalLossesDeductible);
        requireNonNull(capitalGainsInclusionRate);
        requireNonNull(lawInclusionRate);
        requireNonNull(donationsDeducted);
        donationsCarriedForward = unmodifiableMap(new LinkedHashMap<>(donationsCarriedForward));
        requireNonNull(taxableIncome);
        requireNonNull(netIncome);
        requireNonNull(taxableDividendsDeductible);
        requireNonNull(schedule1);
        requireNonNull(schedule2);
        requireNonNull(schedule4);
        requireNonNull(schedule6);
        requireNonNull(schedule7);
        requireNonNull(smallBusinessDeduction);
        requireNonNull(federal);
        requireNonNull(provincial);
        requireNonNull(partIV);
        requireNonNull(partIII1Tax);
        requireNonNull(artificialDesignation);
        requireNonNull(artificialDesignationTax);
        requireNonNull(partIIITax);
        excessCapitalDividendsByDay = List.copyOf(excessCapitalDividendsByDay);
        cdaBeforeDividends = List.copyOf(cdaBeforeDividends);
        capitalDividendElections = List.copyOf(capitalDividendElections);
        requireNonNull(schedule3);
        requireNonNull(dividendRefund);
        requireNonNull(dividendRefundRate);
        requireNonNull(dividendsToRecoverRdtoh);
        requireNonNull(grip);
        requireNonNull(eligibleRdtoh);
        requireNonNull(nonEligibleRdtoh);
        requireNonNull(refundableDividendTaxOnHand);
        requireNonNull(cda);
        safeIncomeByHolder = safeIncomeByHolder == null ? List.of() : List.copyOf(safeIncomeByHolder);
        requireNonNull(schedule53);
        requireNonNull(schedule55);
        requireNonNull(schedule89);
        requireNonNull(cdaNetGains);
        requireNonNull(cdaLifeInsurance);
        requireNonNull(cdaCapitalDividendsReceived);
        requireNonNull(cdaCapitalDividendsPaid);
        requireNonNull(additions);
        elections = elections == null ? List.of() : List.copyOf(elections);
        woundUpSubsidiaries = woundUpSubsidiaries == null ? List.of() : List.copyOf(woundUpSubsidiaries);
        receivedOnWindingUp = receivedOnWindingUp == null ? List.of() : List.copyOf(receivedOnWindingUp);
        warnings = List.copyOf(warnings);
    }

    @JsonProperty
    @FormLine(form = Form.T2, line = "712", name = "Part IV tax payable", precision = Precision.DOLLARS)
    public Money partIVTax() {
        return partIV.total();
    }

    /**
     * Of a non-capital loss carried back to the year since it was filed as {@code before}, what its income takes: the
     * deduction it adds, no more than the income the year's other claims leave (net income less the s. 112 dividends,
     * the net capital losses and the gifts, as the year now files) beyond what {@code before} deducted, that written in
     * whole dollars, half up, as the claim the year would make of it. The loss is deducted whole, past the income (s.
     * 111(1)(a): "such portion as the taxpayer may claim"), so a carry-back's choice reads this.
     */
    public Money nonCapitalLossTakenSince(CorporateTax before) {
        Money income = netIncome()
                .minus(taxableDividendsDeductible())
                .minus(netCapitalLossDeduction())
                .atLeastZero()
                .minus(donationsDeducted())
                .atLeastZero();
        return nonCapitalLossDeduction()
                .minus(before.nonCapitalLossDeduction())
                .min(income.minus(before.nonCapitalLossDeduction()).roundedToDollar())
                .atLeastZero();
    }

    /**
     * {@code asked}, the year's carry-back request, cut as Schedule 4 grants it (s. 111(1)(a), (b), s. 186(1)(d): "such
     * portion as the corporation claims" of the loss, never more than is left): lines 901 to 903, then lines 911 to
     * 913 from what remains of the year's non-capital loss, and lines 951 to 953 in full from its capital loss, each
     * in first-previous-year order, from the room this year's return kept (its own loss left, and a subsidiary's deemed
     * of the year where the preceding year began after its winding-up commenced, s. 88(1.1), (1.2)), so a request
     * worked on a run without the carry-back is cut as the run with it grants; the rest as asked. A year built without
     * its room (none kept) is cut to its own loss: line 110 less earlier deductions, line 210.
     */
    public CarryBack carryBackWithinTheLosses(CarryBack asked) {
        var cut = asked;
        var nonCapital = schedule4.nonCapital();
        var nonCapitalRoom = nonCapitalCarryBackRoom != null
                ? nonCapitalCarryBackRoom
                : T2Schedule4.Room.ownOnly(nonCapital.currentYear().min(nonCapital.beforeCarryBack()));
        var askedNonCapital =
                asked.nonCapitalLosses().stream().map(Money::roundedToDollar).toList();
        var askedPartIV = asked.nonCapitalLossesForPartIV().stream()
                .map(Money::roundedToDollar)
                .toList();
        var granted = nonCapitalRoom.grantNonCapital(askedNonCapital, askedPartIV);
        if (Money.sum(askedNonCapital).isGreaterThan(Money.sum(granted.get(0)))) {
            cut = cut.toBuilder()
                    .nonCapitalLossToFirstYear(granted.get(0).get(0))
                    .nonCapitalLossToSecondYear(granted.get(0).get(1))
                    .nonCapitalLossToThirdYear(granted.get(0).get(2))
                    .build();
        }
        if (Money.sum(askedPartIV).isGreaterThan(Money.sum(granted.get(1)))) {
            cut = cut.toBuilder()
                    .nonCapitalLossForPartIVToFirstYear(granted.get(1).get(0))
                    .nonCapitalLossForPartIVToSecondYear(granted.get(1).get(1))
                    .nonCapitalLossForPartIVToThirdYear(granted.get(1).get(2))
                    .build();
        }
        var capitalRoom = capitalCarryBackRoom != null
                ? capitalCarryBackRoom
                : T2Schedule4.Room.ownOnly(schedule4.capital().currentYear());
        var askedCapital = asked.capitalLosses(capitalGainsInclusionRate);
        var grantedCapital = capitalRoom.grant(List.of(askedCapital)).getFirst();
        if (Money.sum(askedCapital).isGreaterThan(Money.sum(grantedCapital))) {
            cut = cut.toBuilder()
                    .capitalLossToFirstYear(grantedCapital.get(0))
                    .capitalLossToSecondYear(grantedCapital.get(1))
                    .capitalLossToThirdYear(grantedCapital.get(2))
                    .netCapitalLossToFirstYear(null)
                    .netCapitalLossToSecondYear(null)
                    .netCapitalLossToThirdYear(null)
                    .build();
        }
        return cut;
    }

    /**
     * Its net capital losses carried forward as its next year opens with them: its own and those of the subsidiaries
     * wound up into it in the year, each by the last day of its year it is deemed of (s. 88(1.2)).
     */
    @JsonIgnore
    public Map<LocalDate, Money> netCapitalLossesCarriedForward() {
        var balances = NetCapitalLossBalances.of(netCapitalLosses);
        for (var s : woundUpSubsidiaries) {
            balances = balances.plus(s.getNetCapitalLosses());
        }
        return balances.balances();
    }

    @SuppressWarnings("unused")
    @JsonIgnore
    @FormLine(
            form = Form.T2,
            line = "760",
            name = "Net provincial or territorial tax payable",
            precision = Precision.DOLLARS)
    public Money provincialTax() {
        return provincial.total();
    }

    /** Federal Part I, III.1 and IV and provincial, before the dividend refund. */
    @JsonProperty
    @FormLine(form = Form.T2, line = "770", name = "Total tax payable", precision = Precision.DOLLARS)
    public Money totalTax() {
        return federal.total().plus(provincial.total()).plus(partIII1Tax).plus(partIVTax());
    }

    private static final String EXCESSIVE_ELIGIBLE_DIVIDEND = "EXCESSIVE_ELIGIBLE_DIVIDEND";

    /** @param artificial the designation was made to raise the pool artificially (s. 89(1) (c)): no election */
    static Warning excessiveDesignation(Year year, CorporationId id, String name, Money excess, boolean artificial) {
        return Warning.builder()
                .year(year)
                .code(EXCESSIVE_ELIGIBLE_DIVIDEND)
                .about(List.of(id))
                .amount(excess)
                .message(String.format(
                        artificial
                                ? "%s designated eligible dividends to raise its GRIP artificially: Part III.1 tax on"
                                        + " all of them, with the further rate (ITA s. 185.1(1)(a), (b)), which no"
                                        + " election under s. 185.1(2) takes."
                                : "%s designated eligible dividends past its GRIP at the year end: Part III.1 tax on"
                                        + " the excess (ITA s. 185.1(1)), unless it elects to treat it as a separate"
                                        + " non-eligible dividend (s. 185.1(2)).",
                        name))
                .build();
    }

    /**
     * What it pays for the year: the T2's total less the dividend refund, and the Part III tax, which is paid apart
     * from the T2 (s. 184(2): "at the time of the election"), on none of the balance's lines: the next opening carries
     * it apart, paid with the balance.
     */
    @Planner
    @JsonProperty
    public Money netTax() {
        return unroundedNetTax();
    }

    /** {@link #netTax} before it's rounded to the cent: a wind-up's rounds pay out what's left after it. */
    Money unroundedNetTax() {
        return totalTax().minus(dividendRefund.total()).plus(partIIITax);
    }

    /**
     * The dividends {@code paid} as designated, as its refund and a connected holder's Part IV take them: the
     * eligible less what s. 185.1(2) elects a separate dividend, at the cent ((a), (b); line 180 writes it in dollars),
     * which, with the capital
     * dividends past the CDA s. 184(3) makes separate taxable dividends ((c), none designated eligible), is among the
     * others (s. 185.1(2)(b): "other than an eligible dividend").
     */
    public Dividends asTaxable(Dividends paid) {
        return paid.toBuilder()
                .eligible(paid.eligible().minus(separateDividend))
                .nonEligible(paid.nonEligible().plus(separateDividend).plus(separateCapitalDividends()))
                .build();
    }

    /** What of its capital dividends past the CDA s. 184(3) makes separate taxable dividends ((c)). */
    Money separateCapitalDividends() {
        return excessCapitalDividendsByDay.stream()
                .filter(ExcessCapitalDividend::separateDividend)
                .map(ExcessCapitalDividend::amount)
                .collect(Money.summing());
    }

    /** Of those, the winding-up's: its holders receive it in the payout's non-eligible dividend ((d)(ii)). */
    Money separateCapitalDividendOnWindingUp() {
        return excessCapitalDividendsByDay.stream()
                .filter(excess -> excess.separateDividend() && excess.onWindingUp())
                .map(ExcessCapitalDividend::amount)
                .collect(Money.summing());
    }

    /**
     * Part III tax payable on each T2054 election day that was not elected a separate taxable dividend under s. 184(3)
     * (ITA s. 184(2): payable at the time of the election).
     */
    public Map<LocalDate, Money> partIIITaxByDay() {
        if (!partIIITax.isPositive()) {
            return Map.of();
        }
        var byDay = new TreeMap<LocalDate, Money>();
        for (var day : excessCapitalDividendsByDay) {
            if (!day.separateDividend()) {
                Money tax = day.amount().times(partIIITaxRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                if (tax.isPositive()) {
                    byDay.merge(day.date(), tax, Money::plus);
                }
            }
        }
        return unmodifiableMap(byDay);
    }

    /**
     * What next year's return opens with from this one, as the next T2 asks it, each figure as this year's return
     * writes it, in whole dollars, but for the CDA and its parts, the account itself (s. 83(2) and s. 184(2) measure a
     * dividend against the account, not Schedule 89's line 430): the GRIP at the year end before this year's eligible
     * dividends (Schedule 53 line 590, which next year's takes off) and each RDTOH before this year's refund from it
     * (T2 lines 530 and 545), the CDA and its parts, the losses and gifts carried forward (s. 111(1), 110.1), this
     * year's AAII (s. 125(7)) and that of its earlier years that ended in the same calendar year (s. 125(5.1)(b) E),
     * its Part I and provincial tax with its first day and, under 183 days, its last longer year (next year's
     * instalments, s. 157(1), Reg. 5301(1), (3)), and its taxable income, its own business limit (line 428) and small
     * business deduction (next year's balance-due day, s. 248(1) "balance-due day" (d)(i)), and the figures last year's
     * gives (next year's last year's balance-due day), the T2's balance owing and its day (s. 248(1) "balance-due
     * day"), the year's Part III tax apart (s. 184(2)) and whether it was associated in the year (s. 125(5.1)(a)(ii)).
     * What isn't the return's (taxable capital, what other years' reassessments change) is left to whoever opens the
     * year.
     */
    @JsonProperty
    public Opening nextOpening() {
        return Opening.builder()
                .notional(NotionalAccounts.builder()
                        .grip(grip.closing())
                        .eligibleRdtoh(eligibleRdtoh.closing().plus(eligibleRdtoh.reductions()))
                        .nonEligibleRdtoh(nonEligibleRdtoh.closing().plus(nonEligibleRdtoh.reductions()))
                        .cda(cda.closing())
                        .cdaNetGains(cdaNetGains)
                        .cdaLifeInsurance(cdaLifeInsurance)
                        .cdaCapitalDividendsReceived(cdaCapitalDividendsReceived)
                        .cdaCapitalDividendsPaid(cdaCapitalDividendsPaid)
                        .build())
                .eligibleDividendsPaid(eligibleDividendsWithinGrip.roundedToDollar())
                .dividendRefundFromEligibleRdtoh(eligibleRdtoh.reductions())
                .dividendRefundFromNonEligibleRdtoh(nonEligibleRdtoh.reductions())
                .adjustedAggregateInvestmentIncome(adjustedAggregateInvestmentIncome)
                .earlierYearsAdjustedAggregateInvestmentIncome(
                        earlierYearsAdjustedAggregateInvestmentIncome == null
                                ? Money.ZERO
                                : earlierYearsAdjustedAggregateInvestmentIncome)
                .netCapitalLosses(netCapitalLosses)
                .netCapitalLossInclusionRates(netCapitalLossInclusionRates)
                .nonCapitalLosses(nonCapitalLosses)
                .nonCapitalLossesByYear(nonCapitalLossesByYear)
                .donations(donationsCarriedForward)
                .federalTax(federal.total())
                .provincialTax(provincial.total())
                .taxableIncome(taxableIncome)
                .businessLimit(smallBusinessDeduction.businessLimit().businessLimitAfterAssignment())
                .smallBusinessDeductionClaimed(federal.smallBusinessDeduction().isPositive())
                .yearBeforeLast(nextYearBeforeLast)
                .taxYearStart(taxYearStart)
                .lastYearOfMoreThan182Days(nextLastYearOfMoreThan182Days)
                .woundUpSubsidiaries(woundUpSubsidiaries)
                .secondInstalmentBase(payments.federalBase())
                .provincialSecondInstalmentBase(payments.provincialBase())
                .taxOwing(payments.balance())
                .partIIITaxOwing(partIIITax)
                .taxOwingDue(payments.balanceDue().dueDate())
                .associated(associated)
                .build();
    }

    /**
     * What the year adds to the GRIP its own eligible dividends are measured against (s. 89(1) "excessive eligible
     * dividend designation" (a), B): Schedule 53's additions (s. 89(1) "general rate income pool" D, E, F, before the
     * specified future tax consequences for the year) less B, the general rate factor times what the year's own loss
     * carried back took off the three preceding years' full rate taxable incomes (line 560): the year-end GRIP less the
     * opening it starts from (Schedule 55 line 160 before its floor at nil).
     */
    @JsonIgnore
    public Money gripAddedBeforeDividends() {
        return grip.additions().minus(schedule53.futureTaxConsequences());
    }

    /** Eligible RDTOH at the year end as the T2 has it: before this year's dividend refund. */
    @JsonIgnore
    @FormLine(
            form = Form.T2,
            line = "530",
            name = "Eligible refundable dividend tax on hand at the end of the year",
            precision = Precision.DOLLARS)
    public Money eligibleRdtohBeforeRefund() {
        return eligibleRdtoh.opening().plus(eligibleRdtoh.additions());
    }

    /** Non-eligible RDTOH at the year end as the T2 has it: before this year's dividend refund. */
    @JsonIgnore
    @FormLine(
            form = Form.T2,
            line = "545",
            name = "Non-eligible refundable dividend tax on hand at the end of the year",
            precision = Precision.DOLLARS)
    public Money nonEligibleRdtohBeforeRefund() {
        return nonEligibleRdtoh.opening().plus(nonEligibleRdtoh.additions());
    }

    @Override
    public CorporateTax deflate(Factor inflationFactor) {
        return toBuilder()
                .fullRateTaxableIncome(fullRateTaxableIncome.deflate(inflationFactor))
                .aggregateInvestmentIncome(aggregateInvestmentIncome.deflate(inflationFactor))
                .adjustedAggregateInvestmentIncome(adjustedAggregateInvestmentIncome.deflate(inflationFactor))
                .nextYearBusinessLimit(nextYearBusinessLimit.deflate(inflationFactor))
                .foreignTaxDeduction(foreignTaxDeduction.deflate(inflationFactor))
                .nonCapitalLoss(nonCapitalLoss.deflate(inflationFactor))
                .netCapitalLoss(netCapitalLoss.deflate(inflationFactor))
                .nonCapitalLossDeduction(nonCapitalLossDeduction.deflate(inflationFactor))
                .nonCapitalLosses(nonCapitalLosses.deflate(inflationFactor))
                .nonCapitalLossesByYear(Deflatable.deflateEach(nonCapitalLossesByYear, inflationFactor))
                .excessEligibleDividends(excessEligibleDividends.deflate(inflationFactor))
                .excessCapitalDividends(excessCapitalDividends.deflate(inflationFactor))
                .eligibleDividendsWithinGrip(eligibleDividendsWithinGrip.deflate(inflationFactor))
                .separateDividend(separateDividend.deflate(inflationFactor))
                .netCapitalLossDeduction(netCapitalLossDeduction.deflate(inflationFactor))
                .netCapitalLossesClaimed(Deflatable.deflateEach(netCapitalLossesClaimed, inflationFactor))
                .netCapitalLosses(Deflatable.deflateEach(netCapitalLosses, inflationFactor))
                .netCapitalLossesDeductible(netCapitalLossesDeductible.deflate(inflationFactor))
                .donationsDeducted(donationsDeducted.deflate(inflationFactor))
                .donationsCarriedForward(Deflatable.deflateEach(donationsCarriedForward, inflationFactor))
                .taxableIncome(taxableIncome.deflate(inflationFactor))
                .netIncome(netIncome.deflate(inflationFactor))
                .taxableDividendsDeductible(taxableDividendsDeductible.deflate(inflationFactor))
                .safeIncomeCapitalGain(Deflatable.deflateNullable(safeIncomeCapitalGain, inflationFactor))
                .schedule1(schedule1.deflate(inflationFactor))
                .schedule2(schedule2.deflate(inflationFactor))
                .schedule4(schedule4.deflate(inflationFactor))
                .schedule6(schedule6.deflate(inflationFactor))
                .schedule7(schedule7.deflate(inflationFactor))
                .smallBusinessDeduction(smallBusinessDeduction.deflate(inflationFactor))
                .schedule33(Deflatable.deflateNullable(schedule33, inflationFactor))
                .federal(federal.deflate(inflationFactor))
                .provincial(provincial.deflate(inflationFactor))
                .partIV(partIV.deflate(inflationFactor))
                .partIII1Tax(partIII1Tax.deflate(inflationFactor))
                .artificialDesignation(artificialDesignation.deflate(inflationFactor))
                .artificialDesignationTax(artificialDesignationTax.deflate(inflationFactor))
                .partIIITax(partIIITax.deflate(inflationFactor))
                .excessCapitalDividendsByDay(excessCapitalDividendsByDay.stream()
                        .map(e -> e.toBuilder()
                                .amount(e.amount().deflate(inflationFactor))
                                .build())
                        .toList())
                .cdaBeforeDividends(cdaBeforeDividends.stream()
                        .map(d -> d.toBuilder()
                                .balance(d.balance().deflate(inflationFactor))
                                .build())
                        .toList())
                .capitalDividendElections(capitalDividendElections.stream()
                        .map(e -> e.toBuilder()
                                .dividend(e.dividend().deflate(inflationFactor))
                                .cdaImmediatelyBefore(e.cdaImmediatelyBefore().deflate(inflationFactor))
                                .excess(e.excess().deflate(inflationFactor))
                                .build())
                        .toList())
                .schedule3(schedule3.deflate(inflationFactor))
                .dividendRefund(dividendRefund.deflate(inflationFactor))
                .dividendsToRecoverRdtoh(dividendsToRecoverRdtoh.deflate(inflationFactor))
                .grip(grip.deflate(inflationFactor))
                .eligibleRdtoh(eligibleRdtoh.deflate(inflationFactor))
                .nonEligibleRdtoh(nonEligibleRdtoh.deflate(inflationFactor))
                .refundableDividendTaxOnHand(refundableDividendTaxOnHand.deflate(inflationFactor))
                .cda(cda.deflate(inflationFactor))
                .safeIncomeOnHand(Deflatable.deflateNullable(safeIncomeOnHand, inflationFactor))
                .safeIncomeByHolder(safeIncomeByHolder.stream()
                        .map(h -> h.deflate(inflationFactor))
                        .toList())
                .schedule53(schedule53.deflate(inflationFactor))
                .schedule55(schedule55.deflate(inflationFactor))
                .schedule89(schedule89.deflate(inflationFactor))
                .cdaNetGains(cdaNetGains.deflate(inflationFactor))
                .cdaLifeInsurance(cdaLifeInsurance.deflate(inflationFactor))
                .cdaCapitalDividendsReceived(cdaCapitalDividendsReceived.deflate(inflationFactor))
                .cdaCapitalDividendsPaid(cdaCapitalDividendsPaid.deflate(inflationFactor))
                .additions(additions.deflate(inflationFactor))
                .payments(payments.deflate(inflationFactor))
                .nextYearBeforeLast(Deflatable.deflateNullable(nextYearBeforeLast, inflationFactor))
                .earlierYearsAdjustedAggregateInvestmentIncome(
                        Deflatable.deflateNullable(earlierYearsAdjustedAggregateInvestmentIncome, inflationFactor))
                .woundUpSubsidiaries(woundUpSubsidiaries.stream()
                        .map(w -> w.deflate(inflationFactor))
                        .toList())
                .nextLastYearOfMoreThan182Days(
                        Deflatable.deflateNullable(nextLastYearOfMoreThan182Days, inflationFactor))
                .windUp(Deflatable.deflateNullable(windUp, inflationFactor))
                .reassessed(Deflatable.deflateNullable(reassessed, inflationFactor))
                .elections(
                        elections.stream().map(e -> e.deflate(inflationFactor)).toList())
                .build();
    }

    /**
     * As filed with what it paid up among its dividends paid and capital returned: no wind-up, nor the elections made
     * for it (its payout, its split, a subsidiary's bump), which that filing gives.
     */
    public CorporateTax withoutWindUp() {
        var ofTheWindUp = Set.of(
                ElectingCorporateTaxCalculator.PAYOUT,
                ElectingCorporateTaxCalculator.CAPITAL_DIVIDEND,
                ElectingCorporateTaxCalculator.ELIGIBLE_DESIGNATION,
                ElectingCorporateTaxCalculator.BUMP,
                ElectingCorporateTaxCalculator.SEPARATE_DIVIDEND);
        return toBuilder()
                .windUp(null)
                // The year as filed: the pay-up among its dividends paid, its T2054 row no winding-up's.
                .capitalDividendElections(capitalDividendElections.stream()
                        .map(e -> e.toBuilder().onWindingUp(false).build())
                        .toList())
                .elections(elections.stream()
                        .filter(e -> !ofTheWindUp.contains(e.election()))
                        .toList())
                .build();
    }

    public Optional<WindUpPaidOut> findWindUp() {
        return Optional.ofNullable(windUp);
    }

    @JsonIgnore
    public WindUpPaidOut getWindUp() {
        return findWindUp().orElseThrow(() -> new IllegalStateException("Corporation " + id + " didn't wind up"));
    }
}
