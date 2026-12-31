package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.payroll.ProvincialPayrollTax;
import com.jagsits.financial.planning.account.AccountYear;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.investment.SuspendedLoss;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * One corporation's year in the plan; nothing rounded.
 *
 * @param taxYearStart its taxation year's first day, the day after its year before ended (s. 249(1)(a)); the row is
 *     the calendar year's its taxation year ends in (s. 249(1.1))
 * @param taxYearEnd its taxation year's last day: its year end, or the day a wind-up ends it
 * @param insuranceProceeds tax-free; the benefit less the policy's ACB goes to the CDA
 * @param activeBusinessIncome business income less payroll (negative: a loss, carried forward in the tax's non-capital
 *     losses)
 * @param suspendedLosses its year's losses on its sales suspended (s. 40(3.4)(a): nil, kept for later), less those
 *     earlier suspended it realized (s. 40(3.4)(b)), as its return was filed or last reworked; none when nil
 * @param lessDividendsReceived what s. 112(3)(b) took off its year's losses on its sales for the dividends it received
 *     on the shares sold: in its accounts' realized losses, not in its Schedule 6; none when nil
 * @param suspendedAtYearEnd its capital losses still suspended at year end (s. 40(3.4)(b), whole), realized when a
 *     winding-up begins (a s. 88(1) subsidiary's passed to its parent, ShareValues); as the rework in the 30 days
 *     after its year end leaves them (DefaultCorporateProjector.years)
 * @param passedOnLosses a s. 88(1) subsidiary's, in the year it winds up into its parent: those still suspended as its
 *     winding-up began, its parent's from then
 * @param closed true in the years after its closeDate (nothing left but last year's tax, paid this year)
 * @param realizedGain gain realized by selling investments (the part above their cost) and by return of capital past
 *     the cost base
 * @param capitalGainDistributions realized without a sale, taxed and credited like a sale's
 * @param harvestedGain realized on purpose (realizeGains: sold and bought back), taxed and credited like a sale's
 * @param rebalancedGain realized by a yearly rebalance to target weights (a loss negative), taxed and credited like a
 *     sale's
 * @param sharesGainOrLoss its gain (negative: its loss) on the shares the closing corporations it held paid up: their
 *     paid-up capital returned, the s. 84(2) dividend left out (s. 54 "proceeds of disposition" (j)), over its adjusted
 *     cost base, a loss less the dividends on the shares (s. 112(3)); none when nil
 * @param tax as the corporate tax calculator reports it; the GRIP and CDA close at no less than zero, as they carry to
 *     next year
 * @param taxInstalments those due before its start were paid before it; last year's balance, paid this year, is the
 *     tax's payments.lastYearBalance; one whose payment day runs past the year is taxInstalmentsOwing
 * @param lastYearTaxInstalments last year's instalments whose payment day ran past it (a December 31 on a Sunday,
 *     January 1 a holiday: Interpretation Act s. 26), paid this year on that day
 * @param taxSettled closing: the rest of this year's tax, settled on December 31 (negative: a refund)
 * @param taxOwing paid next year (negative: a refund due)
 * @param taxInstalmentsOwing the year's instalments whose payment day runs past it, paid next year on that day (in
 *     cash until then)
 * @param payrollRemittancesOwing each on its own day (in cash until then)
 * @param payrollTaxOwing the part of it due next year, after the year (in cash until then; negative, refunded then)
 * @param payrollTaxInstalmentsBeforeStart the part of it paid by instalments due before the plan's start, before it
 * @param salariesOwing salaries it couldn't pay when due and still owes at year end (asked again with the next pay; off
 *     its net assets)
 * @param shareholderLoans off its net assets
 * @param lentToShareholders advanced to people from its cash in the year (ITA s. 15(2)), what they owe it
 * @param interestFromShareholders its interest income on what they owe it for the year, accrued to its end whether
 *     paid in it or after (s. 12(3)); none where no one owes it
 * @param interestFromCorporations its interest income on inter-corporate loans lent to other plan corporations for the
 *     year, accrued to its end (s. 12(3)); none where it isn't a lender on any inter-corporate loan
 * @param dueFromShareholders in its net assets
 * @param dueFromEachShareholder what each borrower owes it at the year end (DUE_FROM_SHAREHOLDER), its principal and
 *     interest accrued unpaid
 * @param paymentRooms payments to people through their incomes (a salary, a dividend) it could pay other than exactly
 *     what was asked, short or with room to spare: the projection pays them as far as it could and runs the plan again
 * @param netAssets cash + portfolio + real property FMV + shareholder loans receivable − bank debts, tax, remittances
 *     and shareholder loans owing (before any tax to take it out)
 * @param freeze from the year it takes effect; the projection's freezes fill it in, after the run
 * @param lossCarryBack the tax they give back is in taxOwing; none when it carried none back
 * @param reassessedTax what reworking last year's return (a superficial loss found since) added to it, assessed this
 *     year and paid with last year's balance (that year's row shows the return reworked; its tax as filed is the year's
 *     corporate tax)
 * @param payersCarryBackTax what other corporations' losses carried back this year added to its returns (its Part IV on
 *     their dividends, s. 186(1)(b), and so its refunds), in taxOwing; its rows stay as filed and the year's corporate
 *     tax leaves it out, as it does their refunds. Also what its last year's return, filed at its own year end, owes as
 *     reassessed on its associated group's agreement as the calendar year's last member filed it (s. 125(3);
 *     CorporateReworks.reassessGroupAcross), that year's row showing the return as reassessed; and what a payer's
 *     taxation year closed since its last year end, on another day than its own, reassessed of its returns filed before
 *     that year's dividend refund was known (CorporateReworks.reassessHolderAcross)
 * @param paidUpCapitalReturned closing: what it paid out up to its shares' paid-up capital, which reduces it, not a
 *     dividend (s. 84(2)); its dividends paid hold the rest
 * @param reassessedByPayers the notices of reassessment other corporations' losses carried back bring it (its Part IV
 *     on their dividends, s. 186(1)(b), and so its refunds), one a year each reassesses, the one its group's agreement
 *     across year ends brings its last year, and those a payer's taxation year closed on another day brings it: their
 *     balances are payersCarryBackTax
 * @param lossCarryBackRefundRepaid of the refund its losses carried back first claimed, what a rework since took back
 *     (in the 30 days after its year end, its loss found smaller), the years they went to reassessed again: owed with
 *     next year's opening balance, lossCarryBack being as it stands now
 * @param lossCarryBackReductions what they took off its pools and what a payer's took through its Part IV (negative:
 *     added), beside its return: the GRIP's among the return's reductions (its B), each RDTOH's off the closing next
 *     year opens with, not the return's (its dividend refund its own); none when they took nothing
 * @param schedule6Filed the Schedule 6 its filed T2 request took: the capital property calculator's and the rows booked
 *     beside it; nominal, none in real terms
 * @param nextOpening next year's opening as the year closed it (its return's, with the plan's changes, NextOpening, and
 *     its balance sheet), nominal: a wind-up the next day opens with it (ShareValues)
 * @param earlierYear where two taxation years of the corporation end in one calendar year (a closing after its regular
 *     year end, ITA s. 125(5)(a), 249(1.1)), the first taxation year ending in the calendar year; null otherwise
 */
@With
@Builder(toBuilder = true)
public record CorporateYear(
        String name,

        @FormLine(form = Form.T2, line = "060", name = "Tax year start")
        LocalDate taxYearStart,

        @FormLine(form = Form.T2, line = "061", name = "Tax year-end")
        LocalDate taxYearEnd,

        @Planner Money openingCash,
        @Planner Money openingPortfolio,
        @Planner Money businessIncome,
        @Planner Money payroll,
        HouseholdExpenses householdExpenses,
        @Planner @Nullable Money shareholderLoanRepayments,
        @Planner @Nullable Money repaidByShareholders,
        @Planner @Nullable Money lentToShareholders,
        @Planner @Nullable Money interestFromShareholders,

        @Statute(act = Act.INCOME_TAX_ACT, section = "12(3)", name = "Interest income") @Nullable
        Money interestFromCorporations,

        @Planner Money insuranceProceeds,
        @Planner Money activeBusinessIncome,
        @Planner Money investmentIncome,

        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(a)", name = "Loss on certain properties") @Nullable
        Money suspendedLosses,

        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @Nullable
        Money lessDividendsReceived,

        @JsonIgnore List<SuspendedLoss> suspendedAtYearEnd,
        @JsonIgnore List<SuspendedLoss> passedOnLosses,
        boolean closed,
        @Planner Money hstKept,
        @Planner Money runningCosts,
        @Planner Money cashInterest,

        @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
        Money realizedGain,

        @Planner Money capitalGainDistributions,
        @Planner Money harvestedGain,
        @Planner Money harvestedLoss,
        @Planner Money rebalancedGain,

        @FormLine(form = Form.T2_SCHEDULE_6, line = "150", name = "Gain (or loss)", precision = Precision.DOLLARS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
        @Nullable
        Money sharesGainOrLoss,

        DividendsPaid dividendsPaid,

        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
        Money paidUpCapitalReturned,

        Dividends dividendsReceived,

        @JsonIgnoreProperties({"id", "name", "warnings", "nextOpening"})
        CorporateTax tax,

        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
        Money taxInstalments,

        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
        Money taxInstalmentsBeforeStart,

        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
        Money lastYearTaxInstalments,

        @Planner Money taxSettled,
        @Planner Money reassessedTax,
        @Planner Money payersCarryBackTax,
        List<Reassessment> reassessedByPayers,

        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)(b)", name = "Balance of tax payable")
        Money taxOwing,

        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
        Money taxInstalmentsOwing,

        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108", name = "Remittance of deductions")
        Money payrollRemittancesOwing,

        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "tax")
        Money payrollTax,

        @Planner Money payrollTaxOwing,
        @Nullable LocalDate payrollTaxOwingDue,

        @StatuteByJurisdiction(by = ProvincialPayrollTax.class, method = "tax")
        Money payrollTaxInstalmentsBeforeStart,

        @Planner Money salariesOwing,
        @Planner Money portfolioGrowth,
        @Planner Money sales,
        @Planner Money cash,
        @Planner Money portfolio,
        @Planner Money adjustedCostBase,
        @Planner @Nullable Money shareholderLoans,
        @Planner @Nullable Money dueFromShareholders,
        @JsonIgnore @Planner Map<PersonId, Money> dueFromEachShareholder,
        @Planner Money shortfall,
        @JsonIgnore List<PaymentRoom> paymentRooms,
        @Planner Money netAssets,
        @Planner @Nullable Map<DebtId, DebtYear> debts,
        Map<AccountId, AccountYear> accounts,
        @Nullable Freeze freeze,
        @Nullable LossCarryBack lossCarryBack,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "152(6)(c)",
                name = "Reassessment where certain deductions claimed")
        Money lossCarryBackRefundRepaid,

        @Nullable LossCarryBackReductions lossCarryBackReductions,
        @JsonIgnore List<TablesUsed> tables,
        @JsonIgnore Opening nextOpening,
        @JsonIgnore @Nullable FiledSchedule6 schedule6Filed,

        @Statute(act = Act.INCOME_TAX_ACT, section = "39(1)(a)", name = "Capital gain") @JsonIgnore
        Money realEstateCapitalGains,

        @JsonIgnore @Planner Money realProperty,

        @JsonIgnore
        @Statute(act = Act.INCOME_TAX_ACT, section = "54 \"adjusted cost base\"", name = "Adjusted cost base")
        Money realPropertyCostBase,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "13(1)", name = "Recaptured depreciation")
        Money realPropertyRecapture,

        @JsonIgnore @Planner Money bankDebts,

        @JsonIgnore List<ClosingPayout> closingPayouts,
        @JsonIgnore List<ClosingLoan> closingLoans,
        @Nullable CorporateYear earlierYear)
        implements Deflatable<CorporateYear> {

    public CorporateYear {
        tables = List.copyOf(tables);
        requireNonNull(name);
        requireNonNull(taxYearStart);
        requireNonNull(taxYearEnd);
        requireNonNull(openingCash);
        requireNonNull(openingPortfolio);
        requireNonNull(businessIncome);
        requireNonNull(payroll);
        requireNonNull(householdExpenses);
        requireNonNull(insuranceProceeds);
        requireNonNull(activeBusinessIncome);
        requireNonNull(investmentIncome);
        suspendedAtYearEnd = List.copyOf(suspendedAtYearEnd);
        passedOnLosses = List.copyOf(passedOnLosses);
        requireNonNull(hstKept);
        requireNonNull(runningCosts);
        requireNonNull(cashInterest);
        requireNonNull(realizedGain);
        requireNonNull(capitalGainDistributions);
        requireNonNull(harvestedGain);
        requireNonNull(harvestedLoss);
        requireNonNull(rebalancedGain);
        requireNonNull(dividendsPaid);
        requireNonNull(paidUpCapitalReturned);
        requireNonNull(dividendsReceived);
        requireNonNull(tax);
        requireNonNull(taxInstalments);
        requireNonNull(taxInstalmentsBeforeStart);
        requireNonNull(lastYearTaxInstalments);
        requireNonNull(taxSettled);
        requireNonNull(reassessedTax);
        requireNonNull(payersCarryBackTax);
        reassessedByPayers = List.copyOf(reassessedByPayers);
        requireNonNull(lossCarryBackRefundRepaid);
        requireNonNull(taxOwing);
        requireNonNull(taxInstalmentsOwing);
        requireNonNull(payrollRemittancesOwing);
        requireNonNull(payrollTax);
        requireNonNull(payrollTaxOwing);
        requireNonNull(payrollTaxInstalmentsBeforeStart);
        requireNonNull(salariesOwing);
        requireNonNull(portfolioGrowth);
        requireNonNull(sales);
        requireNonNull(cash);
        requireNonNull(portfolio);
        requireNonNull(adjustedCostBase);
        requireNonNull(shortfall);
        paymentRooms = List.copyOf(paymentRooms);
        requireNonNull(netAssets);
        requireNonNull(nextOpening);
        realEstateCapitalGains = realEstateCapitalGains == null ? Money.ZERO : realEstateCapitalGains;
        realProperty = realProperty == null ? Money.ZERO : realProperty;
        realPropertyCostBase = realPropertyCostBase == null ? Money.ZERO : realPropertyCostBase;
        realPropertyRecapture = realPropertyRecapture == null ? Money.ZERO : realPropertyRecapture;
        bankDebts = bankDebts == null ? Money.ZERO : bankDebts;
        accounts = unmodifiableMap(new LinkedHashMap<>(accounts));
        debts = debts == null ? null : Maps.copyOf(debts);
        dueFromEachShareholder = unmodifiableMap(new LinkedHashMap<>(dueFromEachShareholder));
        closingPayouts = closingPayouts == null ? List.of() : List.copyOf(closingPayouts);
        closingLoans = closingLoans == null ? List.of() : List.copyOf(closingLoans);
    }

    public Money getTaxPaid() {
        return taxInstalments
                .plus(lastYearTaxInstalments)
                .plus(tax.payments().lastYearBalance())
                .plus(taxSettled);
    }

    public Optional<Money> findShareholderLoans() {
        return Optional.ofNullable(shareholderLoans);
    }

    public Optional<Money> findDueFromShareholders() {
        return Optional.ofNullable(dueFromShareholders);
    }

    public Optional<FiledSchedule6> findSchedule6Filed() {
        return Optional.ofNullable(schedule6Filed);
    }

    public Optional<Money> findSharesGainOrLoss() {
        return Optional.ofNullable(sharesGainOrLoss);
    }

    public Optional<CorporateYear> findEarlierYear() {
        return Optional.ofNullable(earlierYear);
    }

    /**
     * Federal and provincial, their lines (the province's can pass its tax, which is then nil).
     */
    // Written to the response as foreignTaxCredit.
    @SuppressWarnings("unused")
    public Money getForeignTaxCredit() {
        return tax.federal().nonBusinessForeignTaxCredit().plus(tax.provincial().nonBusinessForeignTaxCredit());
    }

    /**
     * Its payments were all covered, by cash or investments sold: no shortfall beyond a negligible one.
     */
    public boolean isFunded() {
        return shortfall.isZero();
    }

    @Override
    public CorporateYear deflate(Factor inflationFactor) {
        return toBuilder()
                .openingCash(openingCash.deflate(inflationFactor))
                .openingPortfolio(openingPortfolio.deflate(inflationFactor))
                .businessIncome(businessIncome.deflate(inflationFactor))
                .payroll(payroll.deflate(inflationFactor))
                .householdExpenses(householdExpenses.deflate(inflationFactor))
                .shareholderLoanRepayments(Deflatable.deflateNullable(shareholderLoanRepayments, inflationFactor))
                .repaidByShareholders(Deflatable.deflateNullable(repaidByShareholders, inflationFactor))
                .lentToShareholders(Deflatable.deflateNullable(lentToShareholders, inflationFactor))
                .interestFromShareholders(Deflatable.deflateNullable(interestFromShareholders, inflationFactor))
                .interestFromCorporations(Deflatable.deflateNullable(interestFromCorporations, inflationFactor))
                .insuranceProceeds(insuranceProceeds.deflate(inflationFactor))
                .activeBusinessIncome(activeBusinessIncome.deflate(inflationFactor))
                .investmentIncome(investmentIncome.deflate(inflationFactor))
                .suspendedLosses(Deflatable.deflateNullable(suspendedLosses, inflationFactor))
                .lessDividendsReceived(Deflatable.deflateNullable(lessDividendsReceived, inflationFactor))
                .suspendedAtYearEnd(suspendedAtYearEnd.stream()
                        .map(l -> l.deflate(inflationFactor))
                        .toList())
                .passedOnLosses(passedOnLosses.stream()
                        .map(l -> l.deflate(inflationFactor))
                        .toList())
                .hstKept(hstKept.deflate(inflationFactor))
                .runningCosts(runningCosts.deflate(inflationFactor))
                .cashInterest(cashInterest.deflate(inflationFactor))
                .realizedGain(realizedGain.deflate(inflationFactor))
                .realEstateCapitalGains(realEstateCapitalGains.deflate(inflationFactor))
                .realProperty(realProperty.deflate(inflationFactor))
                .realPropertyCostBase(realPropertyCostBase.deflate(inflationFactor))
                .realPropertyRecapture(realPropertyRecapture.deflate(inflationFactor))
                .bankDebts(bankDebts.deflate(inflationFactor))
                .capitalGainDistributions(capitalGainDistributions.deflate(inflationFactor))
                .harvestedGain(harvestedGain.deflate(inflationFactor))
                .harvestedLoss(harvestedLoss.deflate(inflationFactor))
                .rebalancedGain(rebalancedGain.deflate(inflationFactor))
                .sharesGainOrLoss(Deflatable.deflateNullable(sharesGainOrLoss, inflationFactor))
                .dividendsPaid(dividendsPaid.deflate(inflationFactor))
                .paidUpCapitalReturned(paidUpCapitalReturned.deflate(inflationFactor))
                .dividendsReceived(dividendsReceived.deflate(inflationFactor))
                .tax(tax.deflate(inflationFactor))
                .taxInstalments(taxInstalments.deflate(inflationFactor))
                .taxInstalmentsBeforeStart(taxInstalmentsBeforeStart.deflate(inflationFactor))
                .lastYearTaxInstalments(lastYearTaxInstalments.deflate(inflationFactor))
                .taxSettled(taxSettled.deflate(inflationFactor))
                .reassessedTax(reassessedTax.deflate(inflationFactor))
                .payersCarryBackTax(payersCarryBackTax.deflate(inflationFactor))
                .reassessedByPayers(reassessedByPayers.stream()
                        .map(r -> r.deflate(inflationFactor))
                        .toList())
                .taxOwing(taxOwing.deflate(inflationFactor))
                .taxInstalmentsOwing(taxInstalmentsOwing.deflate(inflationFactor))
                .payrollRemittancesOwing(payrollRemittancesOwing.deflate(inflationFactor))
                .payrollTax(payrollTax.deflate(inflationFactor))
                .payrollTaxOwing(payrollTaxOwing.deflate(inflationFactor))
                .payrollTaxInstalmentsBeforeStart(payrollTaxInstalmentsBeforeStart.deflate(inflationFactor))
                .salariesOwing(salariesOwing.deflate(inflationFactor))
                .portfolioGrowth(portfolioGrowth.deflate(inflationFactor))
                .sales(sales.deflate(inflationFactor))
                .cash(cash.deflate(inflationFactor))
                .portfolio(portfolio.deflate(inflationFactor))
                .adjustedCostBase(adjustedCostBase.deflate(inflationFactor))
                .shareholderLoans(Deflatable.deflateNullable(shareholderLoans, inflationFactor))
                .dueFromShareholders(Deflatable.deflateNullable(dueFromShareholders, inflationFactor))
                .dueFromEachShareholder(Deflatable.deflateEach(dueFromEachShareholder, inflationFactor))
                .shortfall(shortfall.deflate(inflationFactor))
                .netAssets(netAssets.deflate(inflationFactor))
                .debts(debts == null ? null : Deflatable.deflateEach(debts, inflationFactor))
                .accounts(requireNonNull(Deflatable.deflateEach(accounts, inflationFactor)))
                .freeze(Deflatable.deflateNullable(freeze, inflationFactor))
                .lossCarryBack(Deflatable.deflateNullable(lossCarryBack, inflationFactor))
                .lossCarryBackRefundRepaid(lossCarryBackRefundRepaid.deflate(inflationFactor))
                .lossCarryBackReductions(Deflatable.deflateNullable(lossCarryBackReductions, inflationFactor))
                .earlierYear(Deflatable.deflateNullable(earlierYear, inflationFactor))
                .build();
    }

    /**
     * The GRIP gets the general rate factor on the full rate taxable income they took from the years they went to (s.
     * 89(1) "general rate income pool", B); each RDTOH what reassessing those years took off theirs, carried to this
     * year's end (none below zero). They don't move the CDA.
     */
    @Builder(toBuilder = true)
    public record LossCarryBackReductions(
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "89(1) \"general rate income pool\"",
                    name = "General rate income pool")
            Money grip,

            @Statute(act = Act.INCOME_TAX_ACT, section = "129(4)", name = "Refundable dividend tax on hand")
            Money eligibleRdtoh,

            @Statute(act = Act.INCOME_TAX_ACT, section = "129(4)", name = "Refundable dividend tax on hand")
            Money nonEligibleRdtoh)
            implements Deflatable<LossCarryBackReductions> {

        public LossCarryBackReductions {
            requireNonNull(grip);
            requireNonNull(eligibleRdtoh);
            requireNonNull(nonEligibleRdtoh);
        }

        @JsonIgnore
        boolean isNone() {
            return grip.isZero() && eligibleRdtoh.isZero() && nonEligibleRdtoh.isZero();
        }

        @Override
        public LossCarryBackReductions deflate(Factor inflationFactor) {
            return LossCarryBackReductions.builder()
                    .grip(grip.deflate(inflationFactor))
                    .eligibleRdtoh(eligibleRdtoh.deflate(inflationFactor))
                    .nonEligibleRdtoh(nonEligibleRdtoh.deflate(inflationFactor))
                    .build();
        }
    }

    /** Its taxation year (T2 lines 060 and 061). */
    @JsonIgnore
    public TaxYear taxYear() {
        return TaxYear.builder().start(taxYearStart).end(taxYearEnd).build();
    }

    /**
     * A notice of reassessment of one of its years: what each line of that year's T2 moved by, and the balance it owes
     * more (negative: refunded).
     *
     * @param year     the last day of the taxation year reassessed
     * @param lossYear the last day of the taxation year of the losses whose carry-back reassesses it (or of the
     *                 reassessing year for a cross-year-end or group reassessment)
     * @param balance  its net tax as reassessed less as filed, but for Part III.1 tax (a loss carried back doesn't move
     *                 an earlier year's GRIP, s. 89(1) "general rate income pool" A, so neither does its designation)
     */
    @Builder(toBuilder = true)
    public record Reassessment(
            LocalDate year,
            LocalDate lossYear,

            @FormLine(form = Form.T2, line = "700", name = "Part I tax payable", precision = Precision.DOLLARS)
            Money partITax,

            @FormLine(form = Form.T2, line = "712", name = "Part IV tax payable", precision = Precision.DOLLARS)
            Money partIVTax,

            @FormLine(
                    form = Form.T2,
                    line = "760",
                    name = "Net provincial or territorial tax payable",
                    precision = Precision.DOLLARS)
            Money provincialTax,

            @FormLine(form = Form.T2, line = "784", name = "Dividend refund", precision = Precision.DOLLARS)
            Money dividendRefund,

            @Planner Money balance)
            implements Deflatable<Reassessment> {

        public Reassessment {
            requireNonNull(year);
            requireNonNull(lossYear);
            requireNonNull(partITax);
            requireNonNull(partIVTax);
            requireNonNull(provincialTax);
            requireNonNull(dividendRefund);
            requireNonNull(balance);
        }

        static Reassessment between(LocalDate year, LocalDate lossYear, CorporateTax before, CorporateTax after) {
            return Reassessment.builder()
                    .year(year)
                    .lossYear(lossYear)
                    .partITax(after.federal().total().minus(before.federal().total()))
                    .partIVTax(after.partIVTax().minus(before.partIVTax()))
                    .provincialTax(
                            after.provincial().total().minus(before.provincial().total()))
                    .dividendRefund(after.dividendRefund()
                            .total()
                            .minus(before.dividendRefund().total()))
                    .balance(after.netTax()
                            .minus(after.partIII1Tax())
                            .minus(before.netTax().minus(before.partIII1Tax())))
                    .build();
        }

        /** One notice a year reassessed and loss year: each carry-back tried and chosen adds its change. */
        static List<Reassessment> merged(List<Reassessment> notices) {
            var byYear = new LinkedHashMap<List<LocalDate>, Reassessment>();
            notices.forEach(n -> byYear.merge(List.of(n.year(), n.lossYear()), n, Reassessment::plus));
            return byYear.values().stream()
                    .filter(Reassessment::isAny)
                    .sorted(Comparator.comparing(Reassessment::lossYear).thenComparing(Reassessment::year))
                    .toList();
        }

        private Reassessment plus(Reassessment other) {
            return toBuilder()
                    .partITax(partITax.plus(other.partITax))
                    .partIVTax(partIVTax.plus(other.partIVTax))
                    .provincialTax(provincialTax.plus(other.provincialTax))
                    .dividendRefund(dividendRefund.plus(other.dividendRefund))
                    .balance(balance.plus(other.balance))
                    .build();
        }

        /** Whether it changes anything: a notice that changes nothing isn't one. */
        @JsonIgnore
        boolean isAny() {
            return !partITax.isZero()
                    || !partIVTax.isZero()
                    || !provincialTax.isZero()
                    || !dividendRefund.isZero()
                    || !balance.isZero();
        }

        @Override
        public Reassessment deflate(Factor inflationFactor) {
            return toBuilder()
                    .partITax(partITax.deflate(inflationFactor))
                    .partIVTax(partIVTax.deflate(inflationFactor))
                    .provincialTax(provincialTax.deflate(inflationFactor))
                    .dividendRefund(dividendRefund.deflate(inflationFactor))
                    .balance(balance.deflate(inflationFactor))
                    .build();
        }
    }

    @Builder(toBuilder = true)
    public record PaymentRoom(
            IncomeId incomeId, LocalDate date, @Planner Rate affordableShare) {
        public PaymentRoom {
            requireNonNull(incomeId);
            requireNonNull(date);
            requireNonNull(affordableShare);
        }
    }

    @Builder(toBuilder = true)
    public record Freeze(
            @Planner Money value,
            @Planner Money redeemed,
            @Planner Money remaining) implements Deflatable<Freeze> {
        public Freeze {
            requireNonNull(value);
            requireNonNull(redeemed);
            requireNonNull(remaining);
        }

        @Override
        public Freeze deflate(Factor inflationFactor) {
            return toBuilder()
                    .value(value.deflate(inflationFactor))
                    .redeemed(redeemed.deflate(inflationFactor))
                    .remaining(remaining.deflate(inflationFactor))
                    .build();
        }
    }

    @Builder(toBuilder = true)
    public record HouseholdExpenses(
            @Planner Money deductible,
            @Planner Money mealsAndEntertainment,
            @Planner Money nonDeductible,
            @Planner Money donations)
            implements Deflatable<HouseholdExpenses> {
        public HouseholdExpenses {
            requireNonNull(deductible);
            requireNonNull(mealsAndEntertainment);
            requireNonNull(nonDeductible);
            requireNonNull(donations);
        }

        @Planner
        @JsonProperty
        public Money total() {
            return deductible.plus(mealsAndEntertainment).plus(nonDeductible).plus(donations);
        }

        @Override
        public HouseholdExpenses deflate(Factor inflationFactor) {
            return HouseholdExpenses.builder()
                    .deductible(deductible.deflate(inflationFactor))
                    .mealsAndEntertainment(mealsAndEntertainment.deflate(inflationFactor))
                    .nonDeductible(nonDeductible.deflate(inflationFactor))
                    .donations(donations.deflate(inflationFactor))
                    .build();
        }
    }

    @Builder(toBuilder = true)
    public record DividendsPaid(Dividends toPeople, Dividends toCorporations) implements Deflatable<DividendsPaid> {
        public DividendsPaid {
            requireNonNull(toPeople);
            requireNonNull(toCorporations);
        }

        @Override
        public DividendsPaid deflate(Factor inflationFactor) {
            return DividendsPaid.builder()
                    .toPeople(toPeople.deflate(inflationFactor))
                    .toCorporations(toCorporations.deflate(inflationFactor))
                    .build();
        }
    }

    /** What a closing corporation paid an individual shareholder on its winding-up (s. 84(2), s. 54). */
    @Builder(toBuilder = true)
    public record ClosingPayout(
            LocalDate date,
            CorporationId corporationId,
            PersonId personId,
            @Planner Money paidUpCapitalReturned,
            Dividends dividends,
            @Planner Money shareGainOrLoss) {
        public ClosingPayout {
            requireNonNull(date);
            requireNonNull(corporationId);
            requireNonNull(personId);
            requireNonNull(paidUpCapitalReturned);
            requireNonNull(dividends);
            requireNonNull(shareGainOrLoss);
        }
    }

    /** A shareholder loan repaid by a closing corporation before its wind-up distribution. */
    @Builder(toBuilder = true)
    public record ClosingLoan(
            LocalDate date,
            CorporationId corporationId,
            AccountId loanAccountId,
            PersonId shareholderId,
            @Planner Money amount) {
        public ClosingLoan {
            requireNonNull(date);
            requireNonNull(corporationId);
            requireNonNull(loanAccountId);
            requireNonNull(shareholderId);
            requireNonNull(amount);
        }
    }
}
