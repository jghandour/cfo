package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.EarlierYearRemuneration;
import com.jagsits.financial.corporate.tax.UnpaidRemuneration;
import com.jagsits.financial.planning.common.AmountRule;
import com.jagsits.financial.planning.common.Totals;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoanId;
import com.jagsits.financial.planning.flow.*;
import com.jagsits.financial.planning.funding.FundingChain;
import com.jagsits.financial.planning.trust.TrustPayout;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** Written to JSON in an explained projection's trace, its {@code _type} the record's name. */
@JsonTypeInfo(use = JsonTypeInfo.Id.SIMPLE_NAME, property = "_type")
public sealed interface CorporateFlow extends MoneyFlow {

    CorporationId corporationId();

    default Optional<IncomeId> findIncomeId() {
        return Optional.empty();
    }

    default Optional<Money> findRemitted() {
        return Optional.empty();
    }

    default Optional<Money> findRemittance() {
        return Optional.empty();
    }

    /**
     * None for what's only booked (the payroll tax's accrual, unpaid salaries, an investment's income and gains) and
     * for a transfer between its accounts.
     */
    default Money cashMoved() {
        return Money.ZERO;
    }

    /** What the year's run does with the flow on its day: it pays or receives cash, unless the kind says otherwise. */
    default void applyTo(Application run, FundingChain.Day funds, List<CorporateYearRun.Paid> paid) {
        run.cash(this, funds, paid);
    }

    /** What it takes from the cash-flow account, which a draw ahead of the day funds; a transfer knows its own. */
    default Money fromCashFlowAccount(AccountId cashFlowId, CorporationId id) {
        return CorporateYearRun.moved(this, id).negate();
    }

    /** What it adds to the totals of money moved out of and into the corporation's accounts: nothing, unless a kind says. */
    default void moveAccounts(Totals<AccountId> withdrawn, Totals<AccountId> deposited) {}

    /** What a year's payroll remittances do with it: kept as it is, unless a kind remits. */
    default void remitTo(Remitting remitting) {
        remitting.keep(this);
    }

    /** The year's payroll remittances, as a flow hands itself to them. */
    interface Remitting {

        void keep(CorporateFlow flow);

        void remit(Payroll payroll);
    }

    /** The year's run, as a flow applies itself to it. */
    interface Application {

        CorporationId id();

        void transfer(Transfer transfer);

        void declare(Dividend dividend, FundingChain.Day funds, List<CorporateYearRun.Paid> paid);

        void cash(CorporateFlow flow, FundingChain.Day funds, List<CorporateYearRun.Paid> paid);

        void giftInKind(Expense expense, FundingChain.Day funds, List<CorporateYearRun.Paid> paid);

        void loanPayment(CorporateFlow flow, FundingChain.Day funds, List<CorporateYearRun.Paid> paid);

        void redeemFromEstate(EstateRedemption redemption, FundingChain.Day funds, List<CorporateYearRun.Paid> paid);

        void dynamicDebt(DynamicDebtEvent event);
    }

    /**
     * Walked in date order. The year books some kinds of them too (a closing corporation's dividends and last tax).
     */
    sealed interface Scheduled extends CorporateFlow {}

    sealed interface Booked extends CorporateFlow {}

    @Override
    default DayStage stage() {
        return stageFor(corporationId());
    }

    /**
     * In when it brings money into the corporation's cash ({@link CorporateYearRun#moved}), else out; a dividend is out
     * for the payer, in for a plan corporation it's paid to.
     */
    default DayStage stageFor(CorporationId id) {
        return CorporateYearRun.moved(this, id).isGreaterThan(Money.ZERO) ? DayStage.IN : DayStage.OUT;
    }

    default Optional<CorporationId> findRecipient() {
        return Optional.empty();
    }

    /**
     * The plan corporation whose cash-flow account receives cash from this flow; defaults to {@link #findRecipient()}.
     * Inter-corporate loan flows return the counterparty receiver here and leave {@link #findRecipient()} empty so
     * corporate-holder dividend accounting ignores them.
     */
    default Optional<CorporationId> findCashReceiver() {
        return findRecipient();
    }

    /** The trust it's paid to. */
    default Optional<TrustId> findTrust() {
        return Optional.empty();
    }

    /** The paid-up capital it returns the trust (s. 84(2), (3)): none, unless a kind returns it some. */
    default Money capitalReturnedTo(TrustId trust) {
        return Money.ZERO;
    }

    static void addIfAny(List<CorporateFlow> flows, CorporateFlow flow) {
        if (!flow.amount().isZero()) {
            flows.add(flow);
        }
    }

    /** Written out, as that one is, for speed. */
    @SuppressWarnings("ComparatorCombinators")
    static Comparator<CorporateFlow> onTheDay(CorporationId id) {
        return (a, b) -> {
            int byDate = a.date().compareTo(b.date());
            return byDate != 0 ? byDate : a.stageFor(id).compareTo(b.stageFor(id));
        };
    }

    /**
     * Of it, remitted (the person's CPP, EI and income tax withheld, and the employer's CPP and EI) goes to CRA later;
     * the rest is the net pay. Gross is the salary itself (remuneration for the province's payroll tax).
     *
     * @param personId    the employee
     * @param owedAtDeath a salary owed at the employee's death, paid to the estate's heir: not a pay
     */
    @Builder(toBuilder = true)
    record Payroll(
            LocalDate date,
            @Planner Money amount,
            @Planner Money gross,

            @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108", name = "Remittance of deductions")
            Money remitted,

            CorporationId corporationId,
            @JsonIgnore @Nullable IncomeId incomeId,
            @JsonIgnore @Nullable PersonId personId,
            @JsonIgnore boolean owedAtDeath,
            @JsonIgnore TablesUsed tables,
            @JsonIgnore @Planner @Nullable Money annualWage,
            @JsonIgnore @Planner @Nullable Money claimGross)
            implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount.minus(remitted).negate();
        }

        @Override
        public Optional<IncomeId> findIncomeId() {
            return Optional.ofNullable(incomeId);
        }

        @Override
        public Optional<Money> findRemitted() {
            return Optional.of(remitted);
        }

        @Override
        public void remitTo(Remitting remitting) {
            remitting.remit(this);
        }

        public Payroll {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(gross);
            requireNonNull(remitted);
            requireNonNull(corporationId);
            requireNonNull(tables);
        }

        public static PayrollBuilder builder() {
            return new PayrollBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.EMPLOYMENT;
        }
    }

    /**
     * A dividend the corporation pays.
     *
     * @param recipientId the plan corporation or trust it's paid to; none: a person's (its incomeId) or out of the plan
     * @param holderId who it's paid to where it names no recipient: a taxpayer (after their death, their estate, out of
     *     the plan: an earlier estate's shares redeemed, EstateRedemption.parts), or a holder outside the plan (a
     *     dependant); none: a funding draw's to the taxpayers, split among them by their CorporateDividend flows, or a
     *     wind-up's of a corporation with no holders entered, out of the plan (CorporateHolders.parts)
     * @param shareClassId the class it's declared on, where the plan's dividends name one; none: a wind-up's, on all
     * @param elected     designated eligible and paid as non-eligible, the payer electing its excess so (ITA s.
     *                    185.1(2)): the designation all the same
     * @param separate    a capital dividend's excess over the CDA, paid as a separate taxable dividend, the payer
     *                    electing so (s. 184(3)(c)); its capital part is no more than the CDA (s. 83(2))
     */
    @Builder(toBuilder = true)
    record Dividend(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            DividendType type,
            @Nullable PartyId recipientId,
            @Nullable PartyId holderId,
            @JsonIgnore @Nullable IncomeId incomeId,
            @JsonIgnore @Nullable ShareClassId shareClassId,
            @JsonIgnore boolean elected,
            @JsonIgnore boolean separate,
            FlowOrigin origin)
            implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        /**
         * A dividend the household draws (its funding's, STRATEGY) isn't known ahead of its day, the household's year
         * booking it in step: its own day draws for it, as a transfer worked out on its day does (the owner's decision
         * 3, 2026-11-30).
         */
        @Override
        public Money fromCashFlowAccount(AccountId cashFlowId, CorporationId id) {
            return origin == FlowOrigin.STRATEGY ? Money.ZERO : Scheduled.super.fromCashFlowAccount(cashFlowId, id);
        }

        /**
         * Declared when it's the corporation's own and to a plan corporation, a trust or a person; else cash like the
         * rest.
         */
        @Override
        public void applyTo(Application run, FundingChain.Day funds, List<CorporateYearRun.Paid> paid) {
            if (run.id().equals(corporationId) && (recipientId != null || incomeId != null)) {
                run.declare(this, funds, paid);
            } else {
                run.cash(this, funds, paid);
            }
        }

        @Override
        public Optional<CorporationId> findRecipient() {
            return Optional.ofNullable(recipientId).flatMap(PartyId::findCorporation);
        }

        @Override
        public Optional<TrustId> findTrust() {
            return Optional.ofNullable(recipientId).flatMap(PartyId::findTrust);
        }

        @Override
        public Optional<IncomeId> findIncomeId() {
            return Optional.ofNullable(incomeId);
        }

        Optional<ShareClassId> findShareClassId() {
            return Optional.ofNullable(shareClassId);
        }

        public Dividend {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(type);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.of(type);
        }
    }

    /**
     * What a closing corporation pays out up to its shares' paid-up capital (s. 84(2)), or what a redeeming freeze
     * returns up to its redeemed shares' paid-up capital (s. 84(3)): not a dividend.
     *
     * @param recipientId          the plan corporation it's paid to; none: a person, a trust, or out of the plan
     * @param holderId             who it's paid to where it names no corporate recipient: a person or a trust; none: out
     *                             of the plan
     * @param statedCapitalRemoved the stated capital the redemption deducted when {@code origin == STRATEGY}, the
     *                             redeemed shares' part of their class's account (where it exceeds the price, more than
     *                             the cash {@code amount}); the closing's, what it returns
     */
    @Builder(toBuilder = true)
    record CapitalReturned(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money amount,

            CorporationId corporationId,
            @Nullable CorporationId recipientId,
            @Nullable PartyId holderId,
            FlowOrigin origin,

            @StatuteByJurisdiction(by = CorporationsStatute.class) @JsonIgnore
            Money statedCapitalRemoved)
            implements Scheduled {

        public static CapitalReturnedBuilder builder() {
            return new CapitalReturnedBuilder().origin(FlowOrigin.MANDATORY).statedCapitalRemoved(Money.ZERO);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cashFlowId, CorporationId id) {
            return origin == FlowOrigin.STRATEGY ? Money.ZERO : Scheduled.super.fromCashFlowAccount(cashFlowId, id);
        }

        Money statedCapitalDeducted() {
            return origin == FlowOrigin.STRATEGY ? statedCapitalRemoved : amount;
        }

        @Override
        public Money capitalReturnedTo(TrustId trust) {
            return holderId != null
                            && holderId.findTrust().filter(trust::equals).isPresent()
                    ? amount
                    : Money.ZERO;
        }

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        @Override
        public Optional<CorporationId> findRecipient() {
            return Optional.ofNullable(recipientId);
        }

        public CapitalReturned {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            origin = origin == null ? FlowOrigin.MANDATORY : origin;
            statedCapitalRemoved = statedCapitalRemoved == null ? Money.ZERO : statedCapitalRemoved;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /**
     * The corporation's redemption of an earlier death's estate's shares (s. 84(3)), as the shares at death calculator
     * worked it (its Redeemed row): one payment of the price to the estate, out of the plan, the corporation's first of
     * its year, paid from its cash-flow account, its other cash, then its investments by value; what nothing funds is a
     * shortfall. Its parts are booked as the run books them on their own: the paid-up capital returned and cancelled
     * (Schedule 33 line 103), the capital dividend elected under s. 83(2) off the CDA, the excess past it a separate
     * non-eligible dividend (s. 184(3)), and where not elected the eligible part designated (s. 89(14)), of it what the
     * corporation elects to pay as non-eligible where the year's end finds the designation excessive (s. 185.1(2)), and
     * the rest non-eligible: taxable dividends paid in the year (s. 129(1)(a)).
     *
     * @param deceasedId           whose estate held the shares
     * @param paidUpCapital        the shares' paid-up capital immediately before (cancelled whole, s. 84(3)(a))
     * @param statedCapital        the stated capital the redemption deducts, the shares' part of their classes' accounts
     *     (as its corporations statute deducts it): their paid-up capital and the part past it
     * @param capitalDividend      the deemed dividend's part elected capital (s. 83(2)(a), 184(3)(a))
     * @param eligibleDividend     its part designated eligible (s. 89(14)) and paid as eligible
     * @param eligibleElected      of its part designated eligible, what the corporation elects to pay as a separate
     *     non-eligible dividend (s. 185.1(2))
     * @param nonEligibleDividend  its other non-eligible part (s. 184(3)(c) where elected)
     * @param subsection83_2Elected whether the corporation elected s. 83(2) on it
     */
    @Builder(toBuilder = true)
    record EstateRedemption(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money amount,

            CorporationId corporationId,
            PersonId deceasedId,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money paidUpCapital,

            @StatuteByJurisdiction(by = CorporationsStatute.class)
            Money statedCapital,

            @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
            Money capitalDividend,

            @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
            Money eligibleDividend,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "185.1(2)",
                    name = "Election to treat excessive eligible dividend designation as an ordinary dividend")
            Money eligibleElected,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money nonEligibleDividend,

            boolean subsection83_2Elected)
            implements Scheduled {

        public EstateRedemption {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(deceasedId);
            requireNonNull(paidUpCapital);
            requireNonNull(statedCapital);
            requireNonNull(capitalDividend);
            requireNonNull(eligibleDividend);
            requireNonNull(eligibleElected);
            requireNonNull(nonEligibleDividend);
        }

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        @Override
        public void applyTo(Application run, FundingChain.Day funds, List<CorporateYearRun.Paid> paid) {
            run.redeemFromEstate(this, funds, paid);
        }

        /**
         * What the run books of it: the paid-up capital returned (the price up to it) with the whole of it cancelled,
         * and each part of the deemed dividend, paid to the estate, out of the plan.
         */
        List<CorporateFlow> parts() {
            var parts = new ArrayList<CorporateFlow>();
            Money returned = amount.minus(capitalDividend)
                    .minus(eligibleDividend)
                    .minus(eligibleElected)
                    .minus(nonEligibleDividend)
                    .atLeastZero();
            if (returned.isPositive() || paidUpCapital.isPositive() || statedCapital.isPositive()) {
                parts.add(CapitalReturned.builder()
                        .date(date)
                        .amount(returned)
                        .corporationId(corporationId)
                        .holderId(deceasedId)
                        .origin(FlowOrigin.STRATEGY)
                        .statedCapitalRemoved(statedCapital)
                        .build());
            }
            addIfAny(parts, dividend(DividendType.CAPITAL, capitalDividend, false, false));
            addIfAny(parts, dividend(DividendType.ELIGIBLE, eligibleDividend, false, false));
            addIfAny(parts, dividend(DividendType.NON_ELIGIBLE, eligibleElected, false, true));
            addIfAny(parts, dividend(DividendType.NON_ELIGIBLE, nonEligibleDividend, subsection83_2Elected, false));
            return parts;
        }

        private Dividend dividend(DividendType type, Money part, boolean separate, boolean elected) {
            return Dividend.builder()
                    .date(date)
                    .amount(part)
                    .corporationId(corporationId)
                    .type(type)
                    .holderId(deceasedId)
                    .separate(separate)
                    .elected(elected)
                    .origin(FlowOrigin.MANDATORY)
                    .build();
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /**
     * Cash distributed on a subsidiary's winding-up into its parent under s. 88(1) ({@code distributedOnWindingUp}): no
     * paid-up capital returned and no dividend (s. 88(1)(d.1)).
     *
     * @param recipientId the parent corporation receiving the distribution
     */
    @Builder(toBuilder = true)
    record WindingUpDistribution(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
            Money amount,

            CorporationId corporationId,
            @Nullable CorporationId recipientId)
            implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        @Override
        public Optional<CorporationId> findRecipient() {
            return Optional.ofNullable(recipientId);
        }

        public WindingUpDistribution {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /**
     * A holder corporation's capital gain (negative: its loss) on the shares a closing corporation pays up, booked by
     * the holder; no cash moves.
     *
     * @param recipientId the plan corporation that held the shares
     * @param lessDividendsReceived what s. 112(3)(b) took off its loss on them for the dividends received on them,
     *     which {@code amount} is after (its statements book the loss in full)
     */
    @Builder(toBuilder = true)
    record SharesDisposed(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            Money amount,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
            Money lessDividendsReceived,

            CorporationId corporationId,
            CorporationId recipientId)
            implements Scheduled {

        @Override
        public Optional<CorporationId> findRecipient() {
            return Optional.of(recipientId);
        }

        public SharesDisposed {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(lessDividendsReceived);
            requireNonNull(corporationId);
            requireNonNull(recipientId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.CAPITAL_GAIN;
        }
    }

    /**
     * Reimbursed (loanAccountId): the shareholder paid it, and it's credited to their shareholder loan account at the
     * year end instead of leaving its cash; it's the corporation's spending either way. An employee benefit (a
     * deductible taxable benefit) is remuneration for the province's payroll tax.
     *
     * @param employee whose employee benefit it is
     */
    @Builder(toBuilder = true)
    record Expense(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            ExpenseId expenseId,
            TaxCharacter character,
            boolean employeeBenefit,
            @Nullable AccountId loanAccountId,
            @JsonIgnore @Nullable AccountId fromAccountId,
            @JsonIgnore boolean inKind,
            @JsonIgnore @Nullable PersonId employee,
            @JsonIgnore boolean convention)
            implements Scheduled {

        @Override
        public void tally(Spending spending) {
            spending.expense(expenseId, amount);
        }

        /** None when a shareholder paid it (credited to their loan) or securities leave in-kind (no cash leaves first). */
        @Override
        public Money cashMoved() {
            return inKind || loanAccountId != null ? Money.ZERO : amount.negate();
        }

        @Override
        public void applyTo(Application run, FundingChain.Day funds, List<CorporateYearRun.Paid> paid) {
            if (inKind) {
                run.giftInKind(this, funds, paid);
            } else {
                run.cash(this, funds, paid);
            }
        }

        public Expense {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(expenseId);
            requireNonNull(character);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }
    }

    /** Not taxable to either. */
    @Builder(toBuilder = true)
    record LoanRepayment(LocalDate date, @Planner Money amount, CorporationId corporationId, AccountId loanAccountId)
            implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        public LoanRepayment {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(loanAccountId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /** An advance to a shareholder (ITA s. 15(2)), from its cash: not taxable to it. */
    @Builder(toBuilder = true)
    record LentToShareholder(
            LocalDate date, @Planner Money amount, CorporationId corporationId, AccountId debtAccountId)
            implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        public LentToShareholder {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(debtAccountId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    @Builder(toBuilder = true)
    record ShareholderRepaid(
            LocalDate date, @Planner Money amount, CorporationId corporationId, AccountId debtAccountId)
            implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount;
        }

        public ShareholderRepaid {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(debtAccountId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /**
     * What a subscriber pays it for shares it issues (an estate freeze's new shares), into its cash: their paid-up
     * capital, not income.
     */
    @Builder(toBuilder = true)
    record SharesIssued(LocalDate date, @Planner Money amount, CorporationId corporationId, PartyId subscriberId)
            implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount;
        }

        public SharesIssued {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(subscriberId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /**
     * Interest a shareholder pays on what they owe it: {@code amount} into its cash, {@code income} its income from
     * property for the year (s. 12(1)(c)), so investment income (s. 129(4)) and aggregate investment income (s. 125(7))
     * as interest on its cash is. A corporation includes interest "that accrues to it to the end of the year, or becomes
     * receivable or is received by it before the end of the year" (s. 12(3)), so interest for a year paid after it is
     * that year's income at its end, no cash moving (what the shareholder owes it the more), and its cash on the day
     * paid, no income.
     */
    @Builder(toBuilder = true)
    record InterestFromShareholder(
            LocalDate date,
            @Planner Money amount,
            @Planner Money income,
            CorporationId corporationId,
            AccountId debtAccountId)
            implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount;
        }

        public InterestFromShareholder {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(income);
            requireNonNull(corporationId);
            requireNonNull(debtAccountId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.INTEREST;
        }
    }

    @Builder(toBuilder = true)
    record Premium(LocalDate date, @Planner Money amount, CorporationId corporationId, PolicyId policyId)
            implements Scheduled {

        @Override
        public void tally(Spending spending) {
            spending.premium(policyId, date, amount);
        }

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        public Premium {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(policyId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /** The benefit less the policy's adjusted cost basis goes to its CDA (s. 89(1) "capital dividend account" (d)). */
    @Builder(toBuilder = true)
    record DeathBenefit(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            PolicyId policyId,

            @Statute(act = Act.INCOME_TAX_ACT, section = "89(1)", name = "Capital dividend account")
            Money adjustedCostBasis)
            implements Scheduled {

        @Override
        public void tally(Spending spending) {
            spending.deathBenefit(policyId, date, amount);
        }

        @Override
        public Money cashMoved() {
            return amount;
        }

        public DeathBenefit {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(policyId);
            requireNonNull(adjustedCostBasis);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.LIFE_INSURANCE_BENEFIT;
        }
    }

    /**
     * What a trust pays the corporation, its beneficiary, out of a payer's dividends of a type on a day, into its
     * cash-flow account that day: of its {@code income} character (TaxCharacter.fromTrust, a taxable dividend on the
     * payer's share designated under s. 104(19), on its return's Schedule 3 by trust and payer), or NON_TAXABLE, the
     * part that is no income of the trust's or s. 75(2) makes the contributor's (TrustPayout.income).
     *
     * @param corporationId the beneficiary
     * @param payerId       the corporation whose dividend the trust pays it out of
     * @param type          the dividend's type as the trust received it and designates it
     * @param taxableIncome the taxable dividend designated under s. 104(19) where it differs from {@code amount} (a
     *     payout received as cash in an earlier taxation year ending before the trust's December 31, included in
     *     income on the trust's December 31 with {@code amount == ZERO}: s. 104(13)(a), (19)); none: {@code amount}
     * @param paidOn        the day the trust paid the dividend out of the payer's dividend where {@code date} is the
     *     trust's December 31; none: {@code date}
     */
    @Builder(toBuilder = true)
    record FromTrust(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            TrustId trustId,
            CorporationId payerId,
            DividendType type,
            TaxCharacter character,
            @Planner @Nullable Money taxableIncome,
            @Nullable LocalDate paidOn)
            implements Scheduled {

        public FromTrust {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(trustId);
            requireNonNull(payerId);
            requireNonNull(type);
            requireNonNull(character);
        }

        /** The taxable dividend income included on Schedule 3 under s. 104(19); zero when non-taxable. */
        public Money income() {
            if (character == TaxCharacter.NON_TAXABLE) {
                return Money.ZERO;
            }
            return taxableIncome != null ? taxableIncome : amount;
        }

        /** The day the payer paid the dividend through the trust (s. 186(4), s. 186(1)(b)). */
        public LocalDate paidDate() {
            return paidOn != null ? paidOn : date;
        }

        /**
         * A payout to a corporation as it books it when its taxation year holds the trust's December 31: its own income
         * (s. 104(13)(a), (19)) of the dividend's type, and the rest cash alone: what s. 75(2) makes a contributor's,
         * and what's paid it in a year it ends before the trust's (designated to no one).
         */
        public static List<FromTrust> of(TrustPayout payout) {
            var flow = builder()
                    .date(payout.date())
                    .corporationId(payout.personId().findCorporation().orElseThrow())
                    .trustId(payout.trustId())
                    .payerId(payout.payerId())
                    .type(payout.type());
            Money income = payout.beneficiarys() && !payout.notDesignated() ? payout.income() : Money.ZERO;
            var flows = new ArrayList<FromTrust>();
            if (income.isPositive()) {
                flows.add(flow.amount(income)
                        .character(TaxCharacter.fromTrust(payout.type()))
                        .build());
            }
            Money capital = payout.amount().minus(income);
            if (capital.isPositive()) {
                flows.add(
                        flow.amount(capital).character(TaxCharacter.NON_TAXABLE).build());
            }
            return flows;
        }

        /**
         * Cash alone on the payout day, for a corporate beneficiary whose taxation year holding {@code payout.date()}
         * ends before the trust's December 31: the income is included in its next taxation year (s. 104(13)(a), (19)).
         */
        public static List<FromTrust> cashOnly(TrustPayout payout) {
            if (!payout.amount().isPositive()) {
                return List.of();
            }
            return List.of(builder()
                    .date(payout.date())
                    .amount(payout.amount())
                    .corporationId(payout.personId().findCorporation().orElseThrow())
                    .trustId(payout.trustId())
                    .payerId(payout.payerId())
                    .type(payout.type())
                    .character(TaxCharacter.NON_TAXABLE)
                    .build());
        }

        /**
         * Income alone on the trust's December 31 ({@code trustYearEnd}), for a payout whose cash arrived in the
         * corporate beneficiary's earlier taxation year ending before {@code trustYearEnd} (s. 104(13)(a), (19)).
         */
        public static FromTrust incomeOnTrustYearEnd(TrustPayout payout, LocalDate trustYearEnd) {
            return builder()
                    .date(trustYearEnd)
                    .amount(Money.ZERO)
                    .corporationId(payout.personId().findCorporation().orElseThrow())
                    .trustId(payout.trustId())
                    .payerId(payout.payerId())
                    .type(payout.type())
                    .character(TaxCharacter.fromTrust(payout.type()))
                    .taxableIncome(payout.income())
                    .paidOn(payout.date())
                    .build();
        }

        @Override
        public Money cashMoved() {
            return amount;
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }
    }

    /**
     * What a trust pays the corporation, its beneficiary, out of its investments' income of the year on December 31,
     * into its cash-flow account: of its {@code character} as the trust's T3 slip to it reports it (box 26 other
     * income TRUST_INCOME, income from property, s. 108(5)(a); boxes 49 and 23 ELIGIBLE_DIVIDEND and
     * NON_ELIGIBLE_DIVIDEND, taxable dividends on the listed payers' shares designated under s. 104(19), on its
     * Schedule 3 as a portfolio's; box 21 TRUST_CAPITAL_GAIN, s. 104(21)), or NON_TAXABLE, the part that is no income of
     * the trust's or s. 75(2) makes the contributor's.
     *
     * @param accountId the trust's investments, its Schedule 3 row's payer as an account's is
     */
    @Builder(toBuilder = true)
    record FromTrustInvestments(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            TrustId trustId,
            AccountId accountId,
            TaxCharacter character)
            implements Scheduled {

        public FromTrustInvestments {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(trustId);
            requireNonNull(accountId);
            requireNonNull(character);
        }

        @Override
        public Money cashMoved() {
            return amount;
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }
    }

    /**
     * The net arrives (foreign income less the tax withheld abroad); the gross is its income of its character. Its
     * investments grow at once, so theirs are dated December 31. Return of capital is NON_TAXABLE.
     */
    @Builder(toBuilder = true)
    record InvestmentIncome(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            AccountId accountId,
            @Planner Money gross,
            @Planner Money withheld,
            TaxCharacter character)
            implements Booked {
        public InvestmentIncome {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(accountId);
            requireNonNull(gross);
            requireNonNull(withheld);
            requireNonNull(character);
        }

        /** As a household's: its investments earn it as the rules have them. */
        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }
    }

    @Builder(toBuilder = true)
    record BusinessIncome(LocalDate date, @Planner Money amount, CorporationId corporationId) implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount;
        }

        public BusinessIncome {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.BUSINESS_INCOME;
        }
    }

    @Builder(toBuilder = true)
    record RealizedGain(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            Money amount,

            CorporationId corporationId,
            AccountId accountId,
            GainSource source,
            FlowOrigin origin)
            implements Booked {
        public RealizedGain {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(accountId);
            requireNonNull(source);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.CAPITAL_GAIN;
        }
    }

    /**
     * Capital gain on qualifying publicly traded securities donated in-kind to a qualified donee (ITA s. 38(a.1)): nil
     * taxable inclusion and nil AAII/NERDTOH, 100% addition to the capital dividend account (s. 89(1)). Booked, never
     * planned.
     */
    @Builder(toBuilder = true)
    record GiftedSecuritiesGain(
            LocalDate date,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "38(a.1)",
                    name = "Taxable capital gain on gift of qualifying securities")
            Money amount,

            CorporationId corporationId,
            AccountId accountId,
            FlowOrigin origin)
            implements Booked {

        public GiftedSecuritiesGain {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(accountId);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.CAPITAL_GAIN;
        }
    }

    @Builder(toBuilder = true)
    record HstKept(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            @JsonIgnore TablesUsed tables) implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount;
        }

        public HstKept {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(tables);
        }

        public static HstKeptBuilder builder() {
            return new HstKeptBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.TAX;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.BUSINESS_INCOME;
        }
    }

    /**
     * A year's salaries owed: amount is what its statements accrue beside the pay made (the owing's change: more owed,
     * more expense), {@code unpaid} the year's salaries unpaid at its end with the day each part is paid, and
     * {@code earlierYearsPaid} the earlier years' unpaid parts paid this year with the day each, the facts the calculator's s.
     * 78(4) reads. No money moves.
     */
    @Builder(toBuilder = true)
    record UnpaidSalaries(
            LocalDate date,
            @Planner Money amount,
            @Planner Money owing,
            List<UnpaidRemuneration> unpaid,
            List<EarlierYearRemuneration> earlierYearsPaid,
            CorporationId corporationId)
            implements Scheduled {
        public UnpaidSalaries {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(owing);
            unpaid = List.copyOf(unpaid);
            earlierYearsPaid = List.copyOf(earlierYearsPaid);
            requireNonNull(corporationId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.EMPLOYMENT;
        }
    }

    @Builder(toBuilder = true)
    record RunningCost(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            TaxCharacter character,
            @JsonIgnore boolean convention)
            implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        public RunningCost {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(character);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }
    }

    @Builder(toBuilder = true)
    record PayrollRemittance(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            @JsonIgnore TablesUsed tables) implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        @Override
        public Optional<Money> findRemittance() {
            return Optional.of(amount);
        }

        public PayrollRemittance {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(tables);
        }

        public static PayrollRemittanceBuilder builder() {
            return new PayrollRemittanceBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.TAX;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    @Builder(toBuilder = true)
    record PayrollTax(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            @JsonIgnore TablesUsed tables) implements Scheduled {
        public PayrollTax {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(tables);
        }

        public static PayrollTaxBuilder builder() {
            return new PayrollTaxBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.TAX;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.DEDUCTIBLE_EXPENSE;
        }
    }

    /**
     * An instalment of tax (s. 157(1)), paid on its day.
     *
     * @param lastYear last year's, its payment day past that year's run (CorporateTaxPayments.paidAfter)
     */
    @Builder(toBuilder = true)
    record TaxInstalment(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            @JsonIgnore TablesUsed tables,
            @JsonIgnore boolean lastYear)
            implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        public TaxInstalment {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(tables);
        }

        public static TaxInstalmentBuilder builder() {
            return new TaxInstalmentBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.TAX;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    @Builder(toBuilder = true)
    record TaxBalance(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            @JsonIgnore TablesUsed tables) implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        public TaxBalance {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(tables);
        }

        public static TaxBalanceBuilder builder() {
            return new TaxBalanceBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.TAX;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /**
     * Part III tax on an excess capital dividend election, payable at the time of the election (ITA s. 184(2)).
     */
    @Builder(toBuilder = true)
    record PartIIITax(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            @JsonIgnore TablesUsed tables) implements Scheduled {

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        public PartIIITax {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(tables);
        }

        public static PartIIITaxBuilder builder() {
            return new PartIIITaxBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.TAX;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /**
     * Why money moved. Not {@code HouseholdFlow.Reason}: a corporation's has what only it has (a sale of its
     * investments), a household's what only people have (a RRIF's minimum, a rollover at death). Both name the account
     * and pass a draw on another account through the cash-flow account, so deposits and withdrawals mean the same by
     * owner.
     */
    enum Reason {
        RECEIVED,
        PAYMENT,
        /**
         * On the date a payment needs them, or everything on December 31 when it closes; none when the investment
         * account itself pays (a transfer out of it).
         */
        SALE,
        PAID_OUT,
        GIFT_IN_KIND
    }

    @Builder(toBuilder = true)
    record Deposit(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            AccountId accountId,
            Reason reason,
            FlowOrigin origin)
            implements Booked {
        public Deposit {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(accountId);
            requireNonNull(reason);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }

        @Override
        public void moveAccounts(Totals<AccountId> withdrawn, Totals<AccountId> deposited) {
            deposited.add(accountId, amount);
        }
    }

    @Builder(toBuilder = true)
    record Transfer(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            AccountId fromAccountId,
            AccountId toAccountId,
            FlowOrigin origin,
            AmountRule.@Nullable DayAmount dayAmount)
            implements Scheduled {

        @Override
        public DayStage stageFor(CorporationId id) {
            return DayStage.MOVE;
        }

        @Override
        public void applyTo(Application run, FundingChain.Day funds, List<CorporateYearRun.Paid> paid) {
            run.transfer(this);
        }

        @Override
        public void moveAccounts(Totals<AccountId> withdrawn, Totals<AccountId> deposited) {
            withdrawn.add(fromAccountId, amount);
            deposited.add(toAccountId, amount);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cashFlowId, CorporationId id) {
            if (dayAmount != null) {
                return Money.ZERO;
            }
            return fromAccountId.equals(cashFlowId)
                    ? amount
                    : toAccountId.equals(cashFlowId) ? amount.negate() : Money.ZERO;
        }

        public Transfer {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(fromAccountId);
            requireNonNull(toAccountId);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }

        /** Its amount is zero until booked. */
        public Optional<AmountRule.DayAmount> findDayAmount() {
            return Optional.ofNullable(dayAmount);
        }
    }

    @Builder(toBuilder = true)
    record Withdrawal(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            AccountId accountId,
            Reason reason,
            FlowOrigin origin)
            implements Booked {
        public Withdrawal {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(accountId);
            requireNonNull(reason);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }

        @Override
        public void moveAccounts(Totals<AccountId> withdrawn, Totals<AccountId> deposited) {
            withdrawn.add(accountId, amount);
        }
    }

    /**
     * A scheduled payment on a corporate debt (line of credit, PLOC, HELOC, or loan). The full payment leaves cash;
     * when interestDeductible, only interestPaid is booked as a deductible business or investment expense
     * (ITA s. 20(1)(c)(i)).
     */
    @Builder(toBuilder = true)
    record DebtPayment(
            LocalDate date,
            @Planner Money amount,
            @Planner Money interestPaid,
            @Planner Money principalPaid,
            CorporationId corporationId,
            DebtId debtId,
            TaxCharacter character)
            implements Scheduled {

        public DebtPayment {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(interestPaid);
            requireNonNull(principalPaid);
            requireNonNull(corporationId);
            requireNonNull(debtId);
            requireNonNull(character);
        }

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }
    }

    /** Dynamic draw on a revolving corporate credit facility (LOC, PLOC, or HELOC). */
    @Builder(toBuilder = true)
    record DebtDraw(
            LocalDate date, @Planner Money amount, CorporationId corporationId, DebtId debtId, FlowOrigin origin)
            implements Booked {

        public DebtDraw {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(debtId);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /** Scheduled interest/payment, margin-call check, or property-sale payoff on a dynamic corporate debt. */
    @Builder(toBuilder = true)
    record DynamicDebtEvent(LocalDate date, CorporationId corporationId, DebtId debtId, boolean salePayoff)
            implements Scheduled {

        public DynamicDebtEvent {
            requireNonNull(date);
            requireNonNull(corporationId);
            requireNonNull(debtId);
        }

        @Override
        public Money amount() {
            return Money.ZERO;
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }

        @Override
        public void applyTo(Application run, FundingChain.Day funds, List<CorporateYearRun.Paid> paid) {
            run.dynamicDebt(this);
        }
    }

    /**
     * A payment on an inter-corporate loan: an advance to the borrower, or its repayment or its interest to the lender.
     * Each says which it is and what it adds to the loan's payments, so the loan book asks the flow, never its class.
     */
    sealed interface InterCorporateLoanFlow extends Scheduled
            permits InterCorporateLoanAdvance, InterCorporateLoanRepayment, InterCorporateLoanInterest {

        /** Which of a loan's payments a flow is. */
        enum Type {
            ADVANCE,
            REPAYMENT,
            INTEREST
        }

        InterCorporateLoanId loanId();

        Type type();

        /** Whether its receiver is the borrower (an advance), not the lender. */
        default boolean goesToTheBorrower() {
            return type() == Type.ADVANCE;
        }

        /** {@code payments} with this one among them. */
        Payments addedTo(Payments payments);

        /** A loan's payments added up by what they are. */
        @Builder(toBuilder = true)
        record Payments(Money advanced, Money repaid, Money interest) {

            static final Payments NONE = Payments.builder()
                    .advanced(Money.ZERO)
                    .repaid(Money.ZERO)
                    .interest(Money.ZERO)
                    .build();

            public Payments {
                requireNonNull(advanced);
                requireNonNull(repaid);
                requireNonNull(interest);
            }

            Payments plus(InterCorporateLoanFlow flow) {
                return flow.addedTo(this);
            }
        }
    }

    /** Principal lent on an inter-corporate loan, from the lender's cash into the borrower's. */
    @Builder(toBuilder = true)
    record InterCorporateLoanAdvance(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            CorporationId borrowerId,
            InterCorporateLoanId loanId)
            implements InterCorporateLoanFlow {

        @Override
        public Type type() {
            return Type.ADVANCE;
        }

        @Override
        public Payments addedTo(Payments payments) {
            return payments.toBuilder()
                    .advanced(payments.advanced().plus(amount))
                    .build();
        }

        public InterCorporateLoanAdvance {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(borrowerId);
            requireNonNull(loanId);
        }

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        @Override
        public Optional<CorporationId> findCashReceiver() {
            return Optional.of(borrowerId);
        }

        @Override
        public void applyTo(Application run, FundingChain.Day funds, List<CorporateYearRun.Paid> paid) {
            run.loanPayment(this, funds, paid);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /** Principal repaid on an inter-corporate loan, from the borrower's cash into the lender's. */
    @Builder(toBuilder = true)
    record InterCorporateLoanRepayment(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            CorporationId lenderId,
            InterCorporateLoanId loanId,
            FlowOrigin origin)
            implements InterCorporateLoanFlow {

        @Override
        public Type type() {
            return Type.REPAYMENT;
        }

        @Override
        public Payments addedTo(Payments payments) {
            return payments.toBuilder().repaid(payments.repaid().plus(amount)).build();
        }

        public InterCorporateLoanRepayment {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(lenderId);
            requireNonNull(loanId);
            requireNonNull(origin);
        }

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        @Override
        public Optional<CorporationId> findCashReceiver() {
            return Optional.of(lenderId);
        }

        @Override
        public void applyTo(Application run, FundingChain.Day funds, List<CorporateYearRun.Paid> paid) {
            run.loanPayment(this, funds, paid);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /** Interest paid on an inter-corporate loan, from the borrower's cash into the lender's. */
    @Builder(toBuilder = true)
    record InterCorporateLoanInterest(
            LocalDate date,
            @Planner Money amount,
            CorporationId corporationId,
            CorporationId lenderId,
            InterCorporateLoanId loanId,
            FlowOrigin origin)
            implements InterCorporateLoanFlow {

        @Override
        public Type type() {
            return Type.INTEREST;
        }

        @Override
        public Payments addedTo(Payments payments) {
            return payments.toBuilder()
                    .interest(payments.interest().plus(amount))
                    .build();
        }

        public InterCorporateLoanInterest {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(lenderId);
            requireNonNull(loanId);
            requireNonNull(origin);
        }

        @Override
        public Money cashMoved() {
            return amount.negate();
        }

        @Override
        public Optional<CorporationId> findCashReceiver() {
            return Optional.of(lenderId);
        }

        @Override
        public void applyTo(Application run, FundingChain.Day funds, List<CorporateYearRun.Paid> paid) {
            run.loanPayment(this, funds, paid);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.INTEREST;
        }
    }

    /** Net cash proceeds from selling a corporate real property, credited to the corporation's cash-flow account. */
    @Builder(toBuilder = true)
    record RealEstateSaleProceeds(
            LocalDate date, @Planner Money amount, CorporationId corporationId, PropertyId propertyId)
            implements Scheduled {

        public RealEstateSaleProceeds {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }

        @Override
        public Money cashMoved() {
            return amount;
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /** Capital gain or loss realized on selling a corporate real property (feeds AII and CDA, ITA s. 89(1)(a)). */
    @Builder(toBuilder = true)
    record RealEstateSaleGain(LocalDate date, @Planner Money amount, CorporationId corporationId, PropertyId propertyId)
            implements Scheduled {

        public RealEstateSaleGain {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.CAPITAL_GAIN;
        }
    }

    /** Net rental cash flow received by a corporation from a real property (booked to cash; tax income is apart). */
    @Builder(toBuilder = true)
    record RealEstateRentalCash(
            LocalDate date, @Planner Money amount, CorporationId corporationId, PropertyId propertyId)
            implements Scheduled {

        public RealEstateRentalCash {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }

        @Override
        public Money cashMoved() {
            return amount;
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /** Net corporate rental income (rents less expenses, CCA, recapture, or terminal loss; ITA s. 125(7), 129(4)). */
    @Builder(toBuilder = true)
    record RealEstateRentalIncome(
            LocalDate date, @Planner Money amount, CorporationId corporationId, PropertyId propertyId)
            implements Scheduled {

        public RealEstateRentalIncome {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /**
     * Deemed active business income from a flipped housing unit (ITA s. 12(12), s. 125(7) adventure or concern in the
     * nature of trade). Non-cash; sale proceeds are emitted separately by {@link RealEstateSaleProceeds}.
     */
    @Builder(toBuilder = true)
    record RealEstateFlippedBusinessIncome(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "12(12)", name = "Flipped property — deemed business")
            Money amount,

            CorporationId corporationId,
            PropertyId propertyId)
            implements Scheduled {

        public RealEstateFlippedBusinessIncome {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.BUSINESS_INCOME;
        }
    }
}
