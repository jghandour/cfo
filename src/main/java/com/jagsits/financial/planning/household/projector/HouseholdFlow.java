package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.child.ChildBenefits;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCredits;
import com.jagsits.financial.personal.benefit.oas.GisAmounts;
import com.jagsits.financial.planning.common.AmountRule;
import com.jagsits.financial.planning.flow.*;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.trust.TrustSlipPart;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Money the household pays or receives on a date. Written to JSON in an explained projection's trace, its
 * {@code _type} the record's name.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.SIMPLE_NAME, property = "_type")
public sealed interface HouseholdFlow extends MoneyFlow {

    @Override
    default DayStage stage() {
        return switch (this) {
            case Income _,
                    Deposit _,
                    Benefit _,
                    CorporateDividend _,
                    CorporateCapitalReturned _,
                    DeathBenefit _,
                    DebtDraw _,
                    RealEstateSaleProceeds _,
                    RealEstateRentalCash _,
                    WorkersBenefitAdvance _,
                    TrustPays _ -> DayStage.IN;
            case LoanRepayment r -> r.findDepositedInto().isPresent() ? DayStage.IN : DayStage.OUT;
            case Transfer _, ToTrust _, SpousalLoanAdvance _, SpousalLoanRepayment _ -> DayStage.MOVE;
            case Expense _,
                    BusinessExpense _,
                    CarryingCharge _,
                    DebtPayment _,
                    DynamicDebtEvent _,
                    PaidForCorporation _,
                    Premium _,
                    RepaidToCorporation _,
                    SubscribedForShares _,
                    TaxBalance _,
                    TaxInstalment _,
                    TaxableBenefit _,
                    DeemedIncome _,
                    Withdrawal _,
                    Withholding _,
                    TaxFreeTransfer _,
                    TaxedAtDeath _,
                    ToEstate _,
                    TfsaExcessTax _,
                    FhsaExcessTax _,
                    RrspExcessTax _,
                    RespExcessTax _,
                    Probate _,
                    GiftByWill _,
                    BenefitSetOff _,
                    InvestmentIncome _,
                    RealizedGain _,
                    GiftedSecuritiesGain _,
                    RealEstateGainAtDeath _,
                    RealEstateSaleGain _,
                    RealEstateRentalIncome _,
                    TrustDesignation _,
                    SpousalLoanInterest _ -> DayStage.OUT;
        };
    }

    /** Who funded an account's units: either directly as a person or via a named direct spousal loan. */
    @Builder(toBuilder = true)
    record Funder(PersonId personId, @Nullable SpousalLoanId loanId) {

        public Funder {
            requireNonNull(personId);
        }

        public static Funder of(PersonId personId) {
            return Funder.builder().personId(personId).build();
        }

        public static Funder loan(PersonId personId, SpousalLoanId loanId) {
            return Funder.builder().personId(personId).loanId(loanId).build();
        }

        public boolean isOwn(PersonId owner) {
            return loanId == null && personId.equals(owner);
        }

        public Optional<SpousalLoanId> findLoanId() {
            return Optional.ofNullable(loanId);
        }
    }

    /**
     * A tax-free transfer between registered plans credits its target as its own. None for what credits no account (a
     * loan drawn for a payment is paid into none).
     */
    default Optional<AccountId> findDepositedInto() {
        return Optional.empty();
    }

    default Optional<AccountId> findTransferredFrom() {
        return Optional.empty();
    }

    default Optional<PersonId> findIncomeOf() {
        return Optional.empty();
    }

    /** The plan's income it pays, where one does. */
    default Optional<IncomeId> findIncomeId() {
        return Optional.empty();
    }

    /** Who paid the dividend it is, where it's one: its T5's payer, or its T3's trust. */
    default Optional<PayerId> findPayer() {
        return Optional.empty();
    }

    /** Where it's a trust's dividends, the slip they're on and whether they're split income. */
    default Optional<TrustSlipPart> findTrustSlipPart() {
        return Optional.empty();
    }

    default Money gross() {
        return amount();
    }

    default TaxableAmounts deductions() {
        return TaxableAmounts.NONE;
    }

    /** Whose return claims its {@link #deductions()}: the one it's the income of, unless another earned it. */
    default Optional<PersonId> findDeductedFrom() {
        return findIncomeOf();
    }

    /** The year's steps book some kinds of them too (a deposit, a dividend drawn, the final tax balance). */
    sealed interface Scheduled extends HouseholdFlow {

        /** Its amount is the plan's from the start, not worked out on its day. */
        @JsonIgnore
        default boolean isAmountKnown() {
            return true;
        }

        /** A taxable benefit is only booked: income with no money. */
        default boolean movesMoney() {
            return true;
        }

        default Optional<AccountId> findBillFrom() {
            return Optional.empty();
        }

        @JsonIgnore
        default AccountId getBillFrom() {
            return findBillFrom().orElseThrow(() -> new IllegalStateException("Not a bill: " + this));
        }

        default Money fromCashFlowAccount(AccountId cash) {
            var billFrom = findBillFrom();
            if (billFrom.isPresent() && billFrom.get().equals(cash)) {
                return amount();
            }
            var depositedInto = findDepositedInto();
            return depositedInto.isPresent() && depositedInto.get().equals(cash) ? amount().negate() : Money.ZERO;
        }
    }

    sealed interface Booked extends HouseholdFlow {}

    /**
     * Why money moved. Not {@code CorporateFlow.Reason}: a household's carries what only people have (a RRIF's minimum,
     * unlocking, a rollover at death, a fill), where a corporation's has the sale of its investments, which a household's
     * withdrawal from a non-registered account is.
     */
    enum Reason {
        PAYMENT,
        /**
         * On its way through the cash-flow account: deposited into it, then withdrawn for the payment, as a household's
         * money comes and goes.
         */
        PASSED_THROUGH,
        FILL,
        RRIF_MINIMUM,
        UNLOCKING,
        SMALL_BALANCE,
        SHORTENED_LIFE_EXPECTANCY,
        NON_RESIDENCY,
        ROLLOVER,
        /** An RESP accumulated income payment rolled into the subscriber's or spousal RRSP (ITA ss. 204.94(2), 146(5)/(5.1)). */
        AIP_ROLLOVER,
        DIRECT_TRANSFER,
        HOME_BUYERS_PLAN,
        MARGIN_CALL,
        LIFELONG_LEARNING_PLAN,
        FHSA_QUALIFYING_WITHDRAWAL,
        PAID_OUT,
        TAXED_AT_DEATH,
        TAX_REFUND,
        TOP_UP,
        LOAN_REPAYMENT,
        /** Paid-up capital returned on a corporation's winding-up (ITA s. 84(2)): tax-free return of capital. */
        WIND_UP_CAPITAL,
        /** Lent by a corporation to its shareholder (ITA s. 15(2)), a debt: not income. */
        BORROWED_FROM_CORPORATION,
        /** Securities transferred directly to a charity (ITA s. 38(a.1)). */
        GIFT_IN_KIND
    }

    @Builder(toBuilder = true)
    record Expense(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            ExpenseId expenseId,
            TaxCharacter character,
            AmountRule.@Nullable DayAmount dayAmount,
            @JsonIgnore boolean inKind,
            @JsonIgnore @Nullable PersonId donor,
            @JsonIgnore @Nullable PersonId forPersonId,
            @JsonIgnore @Nullable MedicalExpenseKind medicalKind,
            @JsonIgnore boolean careOrSupervision,
            @JsonIgnore boolean schoolCost)
            implements Scheduled {

        @Override
        public void tally(Spending spending) {
            spending.expense(expenseId, amount);
        }

        public Optional<AmountRule.DayAmount> findDayAmount() {
            return Optional.ofNullable(dayAmount);
        }

        @JsonIgnore
        @Override
        public boolean isAmountKnown() {
            return dayAmount == null;
        }

        @Override
        public Optional<AccountId> findBillFrom() {
            return inKind || dayAmount != null ? Optional.empty() : Optional.of(fromAccountId);
        }

        /** None when it spends what's worked out on its day. */
        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return dayAmount != null ? Money.ZERO : Scheduled.super.fromCashFlowAccount(cash);
        }

        public Expense {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(expenseId);
            requireNonNull(character);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }
    }

    /** A sole proprietorship's running cost (accrued at month end or paid on its frequency's date) from the owner's funding chain (T2125). */
    @Builder(toBuilder = true)
    record BusinessExpense(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            BusinessId businessId,
            PersonId ownerId,
            TaxCharacter character)
            implements Scheduled {

        public BusinessExpense {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(businessId);
            requireNonNull(ownerId);
            requireNonNull(character);
        }

        @Override
        public Optional<AccountId> findBillFrom() {
            return Optional.of(fromAccountId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }
    }

    /** Deducted by the account's holders, by their shares (ITA s. 20(1)(c), (bb)). */
    @Builder(toBuilder = true)
    record CarryingCharge(
            LocalDate date, @Planner Money amount, AccountId fromAccountId, ExpenseId expenseId, AccountId forAccountId)
            implements Scheduled {

        @Override
        public void tally(Spending spending) {
            spending.expense(expenseId, amount);
        }

        public CarryingCharge {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(expenseId);
            requireNonNull(forAccountId);
        }

        @Override
        public Optional<AccountId> findBillFrom() {
            return Optional.of(fromAccountId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.INVESTMENT_EXPENSE;
        }
    }

    /**
     * A scheduled payment on a household debt (line of credit, HELOC, or loan). When interestDeductible is true, the
     * interest part is claimed as carrying charges on T1 line 22100 (ITA s. 20(1)(c)(i)).
     */
    @Builder(toBuilder = true)
    record DebtPayment(
            LocalDate date,
            @Planner Money amount,
            @Planner Money interestPaid,
            @Planner Money principalPaid,
            AccountId fromAccountId,
            DebtId debtId,
            PersonId ownerId,
            @Nullable PersonId coOwnerId,
            boolean interestDeductible)
            implements Scheduled {

        public DebtPayment {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(interestPaid);
            requireNonNull(principalPaid);
            requireNonNull(fromAccountId);
            requireNonNull(debtId);
            requireNonNull(ownerId);
        }

        @Override
        public Optional<AccountId> findBillFrom() {
            return Optional.of(fromAccountId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return interestDeductible ? TaxCharacter.INVESTMENT_EXPENSE : TaxCharacter.NON_TAXABLE;
        }
    }

    /** Dynamic draw on a revolving household credit facility (LOC, PLOC, or HELOC). */
    @Builder(toBuilder = true)
    record DebtDraw(LocalDate date, @Planner Money amount, DebtId debtId, FlowOrigin origin) implements HouseholdFlow {

        public DebtDraw {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(debtId);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /** Scheduled interest/payment, margin-call check, or property-sale payoff on a dynamic household debt. */
    @Builder(toBuilder = true)
    record DynamicDebtEvent(LocalDate date, DebtId debtId, boolean salePayoff) implements Scheduled {

        public DynamicDebtEvent {
            requireNonNull(date);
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
    }

    /**
     * The corporation reimburses it through the payer's shareholder loan and counts it as its own spending, so it isn't
     * the household's.
     */
    @Builder(toBuilder = true)
    record PaidForCorporation(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            CorporationId corporationId,
            ExpenseId expenseId,
            @JsonIgnore AccountId loanAccountId)
            implements Scheduled {

        @Override
        public Optional<AccountId> findBillFrom() {
            return Optional.of(fromAccountId);
        }

        public PaidForCorporation {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(corporationId);
            requireNonNull(expenseId);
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

    /** What a taxpayer pays a corporation for shares it issues them (an estate freeze's new shares): not deducted. */
    @Builder(toBuilder = true)
    record SubscribedForShares(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            PersonId personId,
            CorporationId corporationId)
            implements Scheduled {

        @Override
        public Optional<AccountId> findBillFrom() {
            return Optional.of(fromAccountId);
        }

        public SubscribedForShares {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(personId);
            requireNonNull(corporationId);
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
     * A shareholder's repayment to a corporation.
     *
     * @param deductible whether it repays an advance that was income in an earlier year (s. 15(2)): deducted (s.
     *     20(1)(j))
     */
    @Builder(toBuilder = true)
    record RepaidToCorporation(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            PersonId personId,
            CorporationId corporationId,
            AccountId debtAccountId,
            boolean deductible)
            implements Scheduled {

        @Override
        public Optional<AccountId> findBillFrom() {
            return Optional.of(fromAccountId);
        }

        public RepaidToCorporation {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(personId);
            requireNonNull(corporationId);
            requireNonNull(debtAccountId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return deductible ? TaxCharacter.SHAREHOLDER_LOAN_REPAID : TaxCharacter.NON_TAXABLE;
        }

        @Override
        public Optional<PersonId> findIncomeOf() {
            return deductible ? Optional.of(personId) : Optional.empty();
        }
    }

    @Builder(toBuilder = true)
    record Premium(LocalDate date, @Planner Money amount, AccountId fromAccountId, PolicyId policyId)
            implements Scheduled {

        @Override
        public void tally(Spending spending) {
            spending.premium(policyId, date, amount);
        }

        @Override
        public Optional<AccountId> findBillFrom() {
            return Optional.of(fromAccountId);
        }

        public Premium {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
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

    /**
     * A personal policy's benefit, paid into the cash-flow account.
     *
     * @param beneficiaryId the policy's, whose benefit it is: the insured's own is their estate's
     */
    @Builder(toBuilder = true)
    record DeathBenefit(
            LocalDate date, @Planner Money amount, AccountId toAccountId, PolicyId policyId, PersonId beneficiaryId)
            implements Scheduled {

        @Override
        public void tally(Spending spending) {
            spending.deathBenefit(policyId, date, amount);
        }

        public DeathBenefit {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(toAccountId);
            requireNonNull(policyId);
            requireNonNull(beneficiaryId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.LIFE_INSURANCE_BENEFIT;
        }

        @Override
        public Optional<AccountId> findDepositedInto() {
            return Optional.of(toAccountId);
        }
    }

    /** Net proceeds of a dated real property sale (proceeds less selling outlays), credited to the target account. */
    @Builder(toBuilder = true)
    record RealEstateSaleProceeds(
            LocalDate date, @Planner Money amount, AccountId toAccountId, PropertyId propertyId, PersonId personId)
            implements Scheduled {

        public RealEstateSaleProceeds {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(toAccountId);
            requireNonNull(propertyId);
            requireNonNull(personId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }

        @Override
        public Optional<AccountId> findDepositedInto() {
            return Optional.of(toAccountId);
        }
    }

    /** Capital gain (or allowable loss on non-personal-use property) from a dated real property sale (ITA s. 40(1)). */
    @Builder(toBuilder = true)
    record RealEstateSaleGain(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            Money amount,

            PropertyId propertyId,
            PersonId personId)
            implements Scheduled {

        public RealEstateSaleGain {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(propertyId);
            requireNonNull(personId);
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

    /** Net positive rental cash flow (rents less cash expenses) credited to an owner's account. */
    @Builder(toBuilder = true)
    record RealEstateRentalCash(
            LocalDate date, @Planner Money amount, AccountId toAccountId, PropertyId propertyId, PersonId personId)
            implements Scheduled {

        public RealEstateRentalCash {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(toAccountId);
            requireNonNull(propertyId);
            requireNonNull(personId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }

        @Override
        public Optional<AccountId> findDepositedInto() {
            return Optional.of(toAccountId);
        }
    }

    /** Net rental income (or loss) after T776 expenses, recapture, terminal loss, and CCA (T1 line 12600). */
    @Builder(toBuilder = true)
    record RealEstateRentalIncome(
            LocalDate date,

            @FormLine(form = Form.T1, line = "12600", name = "Net rental income", precision = Precision.CENTS)
            Money amount,

            PropertyId propertyId,
            PersonId personId)
            implements Scheduled {

        public RealEstateRentalIncome {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(propertyId);
            requireNonNull(personId);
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
     * Its character is the deposit's (a contribution or none). Planned for what the plan asks; booked for what reached
     * the target (funded, within TFSA room, not blocked), the withdrawals that funded it booked apart.
     *
     * @param dayAmount what it moves, worked out on the day (a balance), its amount zero until booked; null: its amount
     */
    @Builder(toBuilder = true)
    record Transfer(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            AccountId toAccountId,
            TransferId transferId,
            TaxCharacter character,
            AmountRule.@Nullable DayAmount dayAmount,
            com.jagsits.financial.planning.budget.Transfer.@Nullable RrspWithdrawal rrspWithdrawal,
            boolean fhsaQualifyingWithdrawal,
            @JsonIgnore boolean childBenefits)
            implements Scheduled {
        public Transfer {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(toAccountId);
            requireNonNull(transferId);
            requireNonNull(character);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        public Optional<AmountRule.DayAmount> findDayAmount() {
            return Optional.ofNullable(dayAmount);
        }

        public Optional<com.jagsits.financial.planning.budget.Transfer.RrspWithdrawal> findRrspWithdrawal() {
            return Optional.ofNullable(rrspWithdrawal);
        }

        @JsonIgnore
        @Override
        public boolean isAmountKnown() {
            return dayAmount == null;
        }

        @Override
        public Optional<AccountId> findDepositedInto() {
            return Optional.of(toAccountId);
        }

        @Override
        public Optional<AccountId> findTransferredFrom() {
            return Optional.of(fromAccountId);
        }

        /** None when it moves what's worked out on its day. */
        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            if (dayAmount != null) {
                return Money.ZERO;
            }
            return fromAccountId.equals(cash) ? amount : toAccountId.equals(cash) ? amount.negate() : Money.ZERO;
        }
    }

    /**
     * Money into an account that isn't a person's income: from outside the plan (a death benefit, a loan repaid;
     * planned), or what the engine puts in as the year runs (a withdrawal's net, a transfer's funded part, a fill, a
     * refund; booked), its character the account's (a contribution to a TFSA or an RRSP, else none).
     *
     * @param loanAccountId a SCHEDULED shareholder loan's repayment (LOAN_REPAYMENT): the loan it repays, whose
     *     outstanding amount it reduces from its day (s. 74.4(3)(b)); else null
     * @param payerId a SCHEDULED shareholder loan's repayment's or an advance's (BORROWED_FROM_CORPORATION): the plan
     *     corporation repaying or lending it
     */
    @Builder(toBuilder = true)
    record Deposit(
            LocalDate date,
            @Planner Money amount,
            AccountId toAccountId,
            Reason reason,
            FlowOrigin origin,
            TaxCharacter character,
            @Nullable AccountId loanAccountId,
            @Nullable CorporationId payerId)
            implements Scheduled {
        public Deposit {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(toAccountId);
            requireNonNull(reason);
            requireNonNull(origin);
            requireNonNull(character);
        }

        public static Deposit of(
                LocalDate date,
                Money amount,
                AccountId toAccountId,
                Reason reason,
                FlowOrigin origin,
                TaxCharacter character) {
            return Deposit.builder()
                    .date(date)
                    .amount(amount)
                    .toAccountId(toAccountId)
                    .reason(reason)
                    .origin(origin)
                    .character(character)
                    .build();
        }

        @Override
        public Optional<AccountId> findDepositedInto() {
            return Optional.of(toAccountId);
        }
    }

    @Builder(toBuilder = true)
    record Benefit(
            LocalDate date,
            @Planner Money amount,
            AccountId toAccountId,
            PersonId personId,
            Program program,
            @JsonIgnore @Planner Map<PersonId, Money> byChild,
            @JsonIgnore TablesUsed tables)
            implements Scheduled {
        public Benefit {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(toAccountId);
            requireNonNull(personId);
            requireNonNull(program);
            byChild = byChild == null ? Map.of() : Map.copyOf(byChild);
            requireNonNull(tables);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return program.character();
        }

        @Override
        public Optional<AccountId> findDepositedInto() {
            return Optional.of(toAccountId);
        }

        @Override
        public Optional<PersonId> findIncomeOf() {
            return Optional.of(personId);
        }

        /** Where a benefit is added up, by the kind of total its program belongs to. */
        interface Books {

            void addGis(PersonId id, GisAmounts amounts);

            void addAllowance(PersonId id, Money amount);

            void addProvincialGisSupplement(PersonId id, Money amount);

            void addChildBenefits(PersonId id, ChildBenefits amounts);

            void addSalesTaxCredits(PersonId id, SalesTaxCredits amounts);
        }

        /** Each program adds itself to the total it belongs to. */
        @RequiredArgsConstructor
        public enum Program {
            GIS((books, id, amount) -> books.addGis(
                    id, GisAmounts.builder().base(amount).topUp(Money.ZERO).build())),
            GIS_TOP_UP((books, id, amount) -> books.addGis(
                    id, GisAmounts.builder().base(Money.ZERO).topUp(amount).build())),
            ALLOWANCE(Books::addAllowance),
            PROVINCIAL_GIS_SUPPLEMENT(Books::addProvincialGisSupplement),
            CANADA_CHILD_BENEFIT((books, id, amount) -> books.addChildBenefits(
                    id, ChildBenefits.builder().canadaChildBenefit(amount).build())),
            CHILD_DISABILITY_BENEFIT((books, id, amount) -> books.addChildBenefits(
                    id, ChildBenefits.builder().childDisabilityBenefit(amount).build())),
            PROVINCIAL_CHILD_BENEFIT((books, id, amount) -> books.addChildBenefits(
                    id, ChildBenefits.builder().provincialChildBenefit(amount).build())),
            GROCERIES_AND_ESSENTIALS_BENEFIT((books, id, amount) -> books.addSalesTaxCredits(
                    id, SalesTaxCredits.builder().groceriesAndEssentials(amount).build())),
            PROVINCIAL_BENEFIT((books, id, amount) -> books.addSalesTaxCredits(
                    id, SalesTaxCredits.builder().provincialBenefit(amount).build()));

            @FunctionalInterface
            private interface Adding {
                void add(Books books, PersonId id, Money amount);
            }

            @SuppressWarnings("ImmutableEnumChecker") // a stateless lambda, so immutable
            private final Adding adding;

            void addTo(Books books, PersonId id, Money amount) {
                adding.add(books, id, amount);
            }

            /**
             * The GIS and the Allowance are net income (T1 line 14600, deducted at 25000); the others aren't income.
             */
            TaxCharacter character() {
                return switch (this) {
                    case GIS, GIS_TOP_UP, ALLOWANCE -> TaxCharacter.NET_FEDERAL_SUPPLEMENTS;
                    case PROVINCIAL_GIS_SUPPLEMENT,
                            CANADA_CHILD_BENEFIT,
                            CHILD_DISABILITY_BENEFIT,
                            PROVINCIAL_CHILD_BENEFIT,
                            GROCERIES_AND_ESSENTIALS_BENEFIT,
                            PROVINCIAL_BENEFIT -> TaxCharacter.NON_TAXABLE;
                };
            }
        }
    }

    /**
     * The net is deposited, the gross is their income of its character, the income tax withheld from it (pay) is part
     * of their tax paid, and its CPP and EI deductions (pay) are by their own characters. CPP and OAS name no income.
     *
     * @param earnerId the employee who earned it, where it's received by another (a salary owed at the death, passed on
     *     to an heir): the tax withheld from it is credited on their return (ITA s. 70(2), 153(1)), and its CPP and EI
     *     deductions are theirs (CPP s. 8(1), EI Act s. 82(1): the employee's, deducted from their remuneration)
     * @param payerId the plan corporation that paid it, where it's a dividend: an income's naming its payer (a class's
     *     dividend to a holder among them), or one naming no income
     * @param trustId the plan trust that paid it, where it's a trust's payout
     * @param trustSlipPart where it's a trust's dividends, the slip they're on and whether they're split income: the
     *     year's designation of them reads it (YearIncome)
     * @param deceasedId whose estate paid it, where it's the estate's payout (a CPP death benefit passed on to the heir)
     */
    @Builder(toBuilder = true)
    record Income(
            LocalDate date,
            @Planner Money amount,
            AccountId toAccountId,
            PersonId personId,
            @Nullable PersonId earnerId,
            @Nullable IncomeId incomeId,
            @Nullable CorporationId payerId,
            @Nullable TrustId trustId,
            @Nullable TrustSlipPart trustSlipPart,
            @Nullable PersonId deceasedId,
            @Planner Money gross,

            @Statute(act = Act.INCOME_TAX_ACT, section = "153(1)", name = "Withholding")
            Money withheld,

            TaxableAmounts deductions,
            FlowOrigin origin,
            TaxCharacter character,
            @JsonIgnore TablesUsed tables)
            implements Scheduled {
        public Income {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(toAccountId);
            requireNonNull(personId);
            requireNonNull(gross);
            requireNonNull(withheld);
            requireNonNull(deductions);
            requireNonNull(origin);
            requireNonNull(character);
            requireNonNull(tables);
        }

        public static IncomeBuilder builder() {
            return new IncomeBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public Optional<IncomeId> findIncomeId() {
            return Optional.ofNullable(incomeId);
        }

        public Optional<CorporationId> findPayerId() {
            return Optional.ofNullable(payerId);
        }

        /** The trust whose payout it is (its T3), else the corporation, else the plan's income that paid it (a T5). */
        @Override
        public Optional<PayerId> findPayer() {
            if (trustId != null) {
                return Optional.of(PayerId.of(trustId.value()));
            }
            if (payerId != null) {
                return Optional.of(PayerId.of(payerId.value()));
            }
            return Optional.ofNullable(incomeId).map(id -> PayerId.of(id.value()));
        }

        @Override
        public Optional<TrustSlipPart> findTrustSlipPart() {
            return Optional.ofNullable(trustSlipPart);
        }

        /** Whose return credits the tax withheld from it. */
        public PersonId earner() {
            return earnerId == null ? personId : earnerId;
        }

        @Override
        public Optional<PersonId> findDeductedFrom() {
            return Optional.of(earner());
        }

        @Override
        public Optional<AccountId> findDepositedInto() {
            return Optional.of(toAccountId);
        }

        @Override
        public Optional<PersonId> findIncomeOf() {
            return Optional.of(personId);
        }
    }

    /**
     * Income, but no money reaches the household.
     *
     * @param employee an employee's (the corporation deducts it): employment income (s. 6(1)(a), T4 box 14); else a
     *     shareholder's, other income (s. 15(1)), as are the interest benefit on what they owe it (s. 80.4(2), 15(9))
     *     and what of an advance isn't repaid in time (s. 15(2))
     * @param payerId the plan corporation giving it
     * @param incomeId the salary whose pay it's given with, where an employer's pay gives it (a lapse of CPP and EI not
     *     recovered): its T4's, an employer outside the plan having no payer
     */
    @Builder(toBuilder = true)
    record TaxableBenefit(
            LocalDate date,
            @Planner Money amount,
            PersonId personId,
            boolean employee,
            @Nullable CorporationId payerId,
            @Nullable IncomeId incomeId,
            @JsonIgnore TablesUsed tables)
            implements Scheduled {

        public static TaxableBenefitBuilder builder() {
            return new TaxableBenefitBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public boolean movesMoney() {
            return false;
        }

        public TaxableBenefit {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
            requireNonNull(tables);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public TaxCharacter character() {
            return employee ? TaxCharacter.EMPLOYMENT : TaxCharacter.TAXABLE_BENEFIT;
        }

        @Override
        public Optional<PersonId> findIncomeOf() {
            return Optional.of(personId);
        }
    }

    /**
     * The day a trust holding a class the funding draws on pays out what it received (TrustPaying): what it pays
     * each beneficiary, and what it keeps that's a contributor's, is booked then as the trust's T3 decides it
     * (DividendLedger.rebook), with what it pays into the cash-flow account. No amount of its own: the day only.
     */
    @Builder(toBuilder = true)
    record TrustPays(LocalDate date, TrustId trustId) implements Scheduled {

        public TrustPays {
            requireNonNull(date);
            requireNonNull(trustId);
        }

        @Override
        public Money amount() {
            return Money.ZERO;
        }

        @Override
        public boolean isAmountKnown() {
            return false;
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
     * Income the law deems a person's though no money reaches them: what a trust keeps of its income from property
     * contributed on s. 75(2)'s conditions, the contributor's.
     *
     * @param trustId the plan trust whose payout or income it is, where it's a trust's
     * @param trustSlipPart where it's a trust's dividends, as Income's
     */
    @Builder(toBuilder = true)
    record DeemedIncome(
            LocalDate date,
            @Planner Money amount,
            PersonId personId,
            TaxCharacter character,
            @Nullable TrustId trustId,
            @Nullable TrustSlipPart trustSlipPart)
            implements Scheduled {

        public DeemedIncome {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
            requireNonNull(character);
        }

        @Override
        public boolean movesMoney() {
            return false;
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }

        @Override
        public Optional<PersonId> findIncomeOf() {
            return Optional.of(personId);
        }

        @Override
        public Optional<PayerId> findPayer() {
            return Optional.ofNullable(trustId).map(id -> PayerId.of(id.value()));
        }

        @Override
        public Optional<TrustSlipPart> findTrustSlipPart() {
            return Optional.ofNullable(trustSlipPart);
        }
    }

    /**
     * What the year's T1 read of a trust's T3 slip to a taxpayer, booked as the year closes: the dividends its return
     * designates (s. 104(19)(a)(i), DividendsDesignated) and what's paid of them undesignated, in box 26 (s.
     * 104(13)(a)), of it what's split income (s. 120.4(1) "split income" (c)). A record only: it is nobody's income,
     * the year's income working the same figures from the trust's flows (YearIncome).
     */
    @Builder(toBuilder = true)
    record TrustDesignation(
            LocalDate date,
            PersonId personId,
            TrustId trustId,
            boolean deemedIncomeOfThePerson,
            boolean individualWhoseDeathIsThatDeath,

            @FormLine(
                    form = Form.T3_SLIP,
                    line = "49",
                    name = "Actual amount of eligible dividends",
                    precision = Precision.CENTS)
            Money eligibleDividends,

            @FormLine(
                    form = Form.T3_SLIP,
                    line = "23",
                    name = "Actual amount of dividends other than eligible dividends",
                    precision = Precision.CENTS)
            Money nonEligibleDividends,

            @Statute(act = Act.INCOME_TAX_ACT, section = "104(13)(a)", name = "Income of beneficiary")
            Money dividendsNotDesignated)
            implements Booked {

        public TrustDesignation {
            requireNonNull(date);
            requireNonNull(personId);
            requireNonNull(trustId);
            requireNonNull(eligibleDividends);
            requireNonNull(nonEligibleDividends);
            requireNonNull(dividendsNotDesignated);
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
    }

    /**
     * Typed with the payer's other dividends that year: to cover a shortfall (PAYMENT) or fill a bracket (FILL;
     * booked), into no account: it pays the payment, or the fill deposits it.
     */
    @Builder(toBuilder = true)
    record CorporateDividend(
            LocalDate date,
            @Planner Money amount,
            CorporationId payerId,
            PersonId recipientId,
            Reason reason,
            FlowOrigin origin)
            implements Booked {
        public CorporateDividend {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(payerId);
            requireNonNull(recipientId);
            requireNonNull(reason);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.DIVIDEND;
        }
    }

    /**
     * Tax-free paid-up capital returned on redeeming frozen preferred shares (ITA s. 84(3)): moves into no account of
     * its own (passed through or deposited with the funding payment or fill).
     */
    @Builder(toBuilder = true)
    record CorporateCapitalReturned(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money amount,

            @StatuteByJurisdiction(by = CorporationsStatute.class) @JsonIgnore
            Money statedCapitalRemoved,

            CorporationId payerId,
            PersonId recipientId,
            Reason reason,
            FlowOrigin origin)
            implements Booked {

        public static CorporateCapitalReturnedBuilder builder() {
            return new CorporateCapitalReturnedBuilder().statedCapitalRemoved(Money.ZERO);
        }

        public CorporateCapitalReturned {
            requireNonNull(date);
            requireNonNull(amount);
            statedCapitalRemoved = statedCapitalRemoved == null ? Money.ZERO : statedCapitalRemoved;
            requireNonNull(payerId);
            requireNonNull(recipientId);
            requireNonNull(reason);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /**
     * A corporation repaying what it owes a shareholder, tax-free: at their death, into their account (to), or, an
     * ON_DEMAND loan the funding order drew, into no account: it pays the payment it was drawn for.
     */
    @Builder(toBuilder = true)
    record LoanRepayment(
            LocalDate date,
            @Planner Money amount,
            CorporationId payerId,
            AccountId loanAccountId,
            PersonId shareholderId,
            @Nullable AccountId toAccountId,
            FlowOrigin origin)
            implements Scheduled {
        public LoanRepayment {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(payerId);
            requireNonNull(loanAccountId);
            requireNonNull(shareholderId);
            requireNonNull(origin);
        }

        @Override
        public Optional<AccountId> findDepositedInto() {
            return Optional.ofNullable(toAccountId);
        }

        /**
         * None: what the corporation can repay is known only on its day.
         */
        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return Money.ZERO;
        }

        @JsonIgnore
        public AccountId getToAccountId() {
            return findDepositedInto()
                    .orElseThrow(() -> new IllegalStateException("A loan drawn for a payment is paid into no account"));
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /** Last year's on the balance-due day (planned), or the plan's last year's own on December 31 (booked). */
    @Builder(toBuilder = true)
    record TaxBalance(
            LocalDate date,
            @Planner Money amount,
            PersonId personId,
            @JsonIgnore TablesUsed tables) implements Scheduled {
        public TaxBalance {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
            requireNonNull(tables);
        }

        public static TaxBalanceBuilder builder() {
            return new TaxBalanceBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return amount;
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
     * A Canada workers benefit advance payment (ITA s. 122.72): deemed paid on account of the year's tax and paid out
     * to the person on CRA's date, so tax refunded.
     */
    @Builder(toBuilder = true)
    record WorkersBenefitAdvance(
            LocalDate date,
            @Planner Money amount,
            PersonId personId,
            @JsonIgnore TablesUsed tables) implements Scheduled {
        public WorkersBenefitAdvance {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
            requireNonNull(tables);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return amount.negate();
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
    record TaxInstalment(
            LocalDate date,
            @Planner Money amount,
            PersonId personId,
            @JsonIgnore TablesUsed tables) implements Scheduled {
        public TaxInstalment {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
            requireNonNull(tables);
        }

        public static TaxInstalmentBuilder builder() {
            return new TaxInstalmentBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return amount;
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
     * A non-registered account's gain on it is the ledger's realized gain, taxed with its distributions. Booked as the
     * year runs, never planned.
     */
    @Builder(toBuilder = true)
    record Withdrawal(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            Reason reason,
            FlowOrigin origin,
            TaxCharacter character,
            @JsonIgnore TablesUsed tables)
            implements Booked {
        public Withdrawal {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(reason);
            requireNonNull(origin);
            requireNonNull(character);
            requireNonNull(tables);
        }

        public static WithdrawalBuilder builder() {
            return new WithdrawalBuilder().tables(TablesUsed.NONE);
        }
    }

    @Builder
    record RrspPlanWithdrawal(
            PersonId personId, boolean spousal, com.jagsits.financial.planning.budget.Transfer.RrspWithdrawal program) {
        public RrspPlanWithdrawal {
            requireNonNull(personId);
            requireNonNull(program);
        }
    }

    /**
     * Money the engine moves between registered plans without tax: unlocking, a rollover at death, a budget transfer
     * between the same person's plans of one kind ({@code Account.transfersDirectlyTo}), or an HBP/LLP withdrawal.
     * Booked, never planned.
     *
     * @param transferId the budget transfer it carries out; null for the engine's own moves
     */
    @Builder(toBuilder = true)
    record TaxFreeTransfer(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            AccountId toAccountId,
            Reason reason,
            FlowOrigin origin,
            @JsonIgnore TablesUsed tables,
            @Nullable TransferId transferId,
            @JsonIgnore @Nullable RrspPlanWithdrawal rrspPlanWithdrawal)
            implements Booked {
        public TaxFreeTransfer {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(toAccountId);
            requireNonNull(reason);
            requireNonNull(origin);
            requireNonNull(tables);
        }

        public static TaxFreeTransferBuilder builder() {
            return new TaxFreeTransferBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.TAX_FREE_TRANSFER;
        }

        public Optional<TransferId> findTransferId() {
            return Optional.ofNullable(transferId);
        }

        /** An FHSA's qualifying withdrawal (s. 146.6(1)), into its holder's RRSP or other account. */
        public boolean fhsaQualifying() {
            return reason == Reason.FHSA_QUALIFYING_WITHDRAWAL;
        }

        /** An RESP AIP rolled into the subscriber's or spousal RRSP (ITA ss. 204.94(2), 146(5)/(5.1)). */
        public boolean aipRollover() {
            return reason == Reason.AIP_ROLLOVER;
        }

        /**
         * An HBP or LLP withdrawal, an FHSA's qualifying one, or an RESP AIP rollover: a transfer whose target credits
         * it as a contribution (consuming room and generating a deduction), where one between plans of one kind is no
         * contribution.
         */
        public boolean countsAsContribution() {
            return rrspPlanWithdrawal != null || fhsaQualifying() || aipRollover();
        }
    }

    /**
     * A registered retirement account's balance at its owner's death not rolled over: paid to the default source and
     * the owner's income on the final return (s. 146(8.8), 146.3(6)), never attributed to a spousal contributor; or,
     * paid to a surviving spouse, a refund of premiums or designated benefit they don't transfer: the spouse's income
     * instead (s. 146(8.9), 146.3(6.2)). Booked, never planned.
     *
     * @param spouseId           the surviving spouse it's paid to as theirs; null: the owner's
     * @param designatedBenefit  paid to the spouse: a RRIF's designated benefit (their pension income, line 11500),
     *                           else an RRSP's refund of premiums (line 12900), as the property at death calculator
     *                           has it
     */
    @Builder(toBuilder = true)
    record TaxedAtDeath(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            TaxCharacter character,
            @Nullable PersonId spouseId,
            @Nullable Boolean designatedBenefit)
            implements Booked {
        public TaxedAtDeath {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(character);
        }

        public Optional<PersonId> findSpouse() {
            return Optional.ofNullable(spouseId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }
    }

    /**
     * What the deceased held that no one in the household takes, leaving it at the death to their estate, for its heir
     * outside the plan (LifeEvents.estateLeavesHousehold): the estate, not the household, then pays the final return's
     * tax (ITA s. 159) and the province's probate. Booked, never planned.
     */
    @Builder(toBuilder = true)
    record ToEstate(LocalDate date, @Planner Money amount, AccountId fromAccountId, PersonId personId)
            implements Booked {
        public ToEstate {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(personId);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }
    }

    /**
     * What an account holds, out of the household to a trust, each owner's share their own transfer: an alter ego or
     * joint trust's settlor's, to which s. 73(1.01)(c)(ii) or (iii) applies, the property deemed disposed of at its
     * adjusted cost base and acquired by the trust at it (s. 73(1)), so no gain; anyone else's a gift, disposed of and
     * acquired at its fair market value (s. 69(1)(b)(ii), (c)), the gain theirs. Planned with a nil amount, booked with
     * what the account gave that day, after the day's payments.
     *
     * @param requested what of the account's value it transfers; null, everything it holds
     * @param atCostFor the settlor, whose share goes at its cost (s. 73(1.01)(c): "transferred by an individual" to "a
     *     trust created by the individual"); null, every owner's a gift at fair market value
     * @param holdings what the account gave that day, each owner's share at its value and at the trust's cost base: the
     *     trust's from then on; null until booked
     * @param fundedBy who funded each owner's share, by share (Funders): what a spouse funded is property they
     *     transferred to the trust indirectly (s. 74.3(1)); null until booked
     */
    @Builder(toBuilder = true)
    record ToTrust(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            TrustId trustId,
            @JsonIgnore @Nullable @Planner Money requested,
            @JsonIgnore @Nullable PersonId atCostFor,

            @Statute(act = Act.INCOME_TAX_ACT, section = "69(1)(b)(ii)", name = "Disposition by way of gift")
            @Statute(act = Act.INCOME_TAX_ACT, section = "69(1)(c)", name = "Acquisition by way of gift")
            @JsonIgnore
            @Nullable
            Map<PersonId, Portfolio> holdings,

            @JsonIgnore @Nullable @Planner Map<PersonId, Map<Funder, Ratio>> fundedBy)
            implements Scheduled {
        public ToTrust {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(trustId);
            holdings = holdings == null ? null : Maps.copyOf(holdings);
            fundedBy = fundedBy == null ? null : Maps.copyOf(fundedBy);
        }

        public Optional<Money> findRequested() {
            return Optional.ofNullable(requested);
        }

        public Optional<PersonId> findAtCostFor() {
            return Optional.ofNullable(atCostFor);
        }

        public Optional<Map<PersonId, Portfolio>> findHoldings() {
            return Optional.ofNullable(holdings);
        }

        public Optional<Map<PersonId, Map<Funder, Ratio>>> findFundedBy() {
            return Optional.ofNullable(fundedBy);
        }

        /** None: what it moves is known only on its day. */
        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return Money.ZERO;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.SCHEDULED;
        }
    }

    @Builder(toBuilder = true)
    record Withholding(
            LocalDate date,
            @Planner Money amount,
            AccountId fromAccountId,
            PersonId personId,
            @JsonIgnore TablesUsed tables)
            implements Booked {
        public Withholding {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(personId);
            requireNonNull(tables);
        }

        public static WithholdingBuilder builder() {
            return new WithholdingBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.TAX;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.TAX_WITHHELD;
        }
    }

    /**
     * The net arrives (foreign income less the tax withheld abroad); the gross is its owners' income of its character.
     * Inside a registered account it's all NON_TAXABLE. Booked, never planned.
     */
    @Builder(toBuilder = true)
    record InvestmentIncome(
            LocalDate date,
            @Planner Money amount,
            AccountId accountId,
            @Planner Money gross,
            @Planner Money withheld,
            TaxCharacter character)
            implements Booked {
        public InvestmentIncome {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(accountId);
            requireNonNull(gross);
            requireNonNull(withheld);
            requireNonNull(character);
        }

        public static InvestmentIncome of(LocalDate date, Money amount, AccountId accountId, TaxCharacter character) {
            return InvestmentIncome.builder()
                    .date(date)
                    .amount(amount)
                    .accountId(accountId)
                    .gross(amount)
                    .withheld(Money.ZERO)
                    .character(character)
                    .build();
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }
    }

    /**
     * A loss is negative. By a sale (the sale is its withdrawal, whose origin it takes), on purpose (sold and bought
     * back), or by return of capital past the cost base. Booked, never planned.
     */
    @Builder(toBuilder = true)
    record RealizedGain(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            Money amount,

            AccountId accountId,
            GainSource source,
            FlowOrigin origin,
            @Nullable PersonId taxedTo,

            // Of the amount, the gain on bonds; null: none.
            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "15300",
                    name = "Total gain or loss on bonds",
                    precision = Precision.CENTS)
            @JsonIgnore
            @Nullable
            Money onBonds)
            implements Booked {
        public RealizedGain {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(accountId);
            requireNonNull(source);
            requireNonNull(origin);
        }

        /**
         * The one owner a joint account's gain is taxed to, when it's their share alone (a deceased co-owner's share
         * taxed as sold, a co-owner's share given to the settlor's trust); otherwise the owners share it as they share
         * the account.
         */
        public Optional<PersonId> findTaxedTo() {
            return Optional.ofNullable(taxedTo);
        }

        public Money bondsGain() {
            return onBonds == null ? Money.ZERO : onBonds;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.CAPITAL_GAIN;
        }
    }

    /**
     * Capital gain on qualifying publicly traded securities donated in-kind to a qualified donee (ITA s. 38(a.1)): nil
     * regular taxable inclusion, 30% inclusion for AMT (s. 127.52(1)(d.1)). Booked, never planned.
     */
    @Builder(toBuilder = true)
    record GiftedSecuritiesGain(
            LocalDate date,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "38(a.1)",
                    name = "Taxable capital gain on gift of qualifying securities")
            Money amount,

            AccountId accountId,
            FlowOrigin origin)
            implements Booked {

        public GiftedSecuritiesGain {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(accountId);
            requireNonNull(origin);
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.CAPITAL_GAIN;
        }
    }

    /** s. 70(5). */
    @Builder(toBuilder = true)
    record RealEstateGainAtDeath(
            LocalDate date,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            Money amount,

            PersonId personId)
            implements Booked {
        public RealEstateGainAtDeath {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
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

    /** RC243, s. 207.02; due before July of the following calendar year (s. 207.07(1)). */
    @Builder(toBuilder = true)
    record TfsaExcessTax(LocalDate date, @Planner Money amount, PersonId personId) implements Scheduled {
        public TfsaExcessTax {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return amount;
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

    /** RC728, s. 207.021; due before July of the following calendar year (s. 207.07(1)). */
    @Builder(toBuilder = true)
    record FhsaExcessTax(LocalDate date, @Planner Money amount, PersonId personId) implements Scheduled {
        public FhsaExcessTax {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return amount;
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

    /** T1-OVP, s. 204.1(2.1); due within 90 days after year end (s. 204.3(1)). */
    @Builder(toBuilder = true)
    record RrspExcessTax(LocalDate date, @Planner Money amount, PersonId personId) implements Scheduled {
        public RrspExcessTax {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return amount;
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

    /** T1E-OVP, s. 204.91(1); due within 90 days after year end (s. 204.92). */
    @Builder(toBuilder = true)
    record RespExcessTax(LocalDate date, @Planner Money amount, PersonId personId) implements Scheduled {
        public RespExcessTax {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return amount;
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
     * A will's gifts to charities (ITA s. 118.1(4.1)(a)), which the estate pays at a death with a survivor out of what
     * passes to them, on the day probate is applied for (a planner's convention, docs/model/estates.md).
     */
    @Builder(toBuilder = true)
    record GiftByWill(LocalDate date, @Planner Money amount, PersonId personId) implements Scheduled {
        public GiftByWill {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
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

    /**
     * Paid on the day probate is applied for (the probate's {@code deposited}), and what the final return's refund
     * adds to it on that refund's balance-due day (or with the deposit where that is later).
     */
    @Builder(toBuilder = true)
    record Probate(LocalDate date, @Planner Money amount, PersonId personId, TablesUsed tables) implements Scheduled {
        public Probate {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
            requireNonNull(tables);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return amount;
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
     * What a month's payment under the OAS Act withholds to recover an earlier excess (s. 18(a), 37(2.1)): the benefit
     * is deposited gross, its income as paid (still received in satisfaction of it, ITA s. 56(1)(a)), and this takes
     * the withheld part back out of the cash-flow account on the payment's day.
     */
    @Builder(toBuilder = true)
    record BenefitSetOff(LocalDate date, @Planner Money amount, AccountId fromAccountId, PersonId personId)
            implements Scheduled {
        public BenefitSetOff {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(personId);
        }

        @Override
        public Optional<AccountId> findBillFrom() {
            return Optional.of(fromAccountId);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        /**
         * Deducts nothing: the supplement and the Allowance were deducted in computing taxable income (s. 110(1)(f)), so
         * s. 60(n) doesn't reach their repayment; the pension isn't repaid, only set off.
         */
        @Override
        public TaxCharacter character() {
            return TaxCharacter.NON_TAXABLE;
        }
    }

    /** Principal lent to a spouse or common-law partner on or after {@code startDate} (ITA s. 74.5(2)). */
    @Builder(toBuilder = true)
    record SpousalLoanAdvance(
            LocalDate date,
            @Planner Money amount,
            SpousalLoanId loanId,
            PersonId lenderId,
            PersonId borrowerId,
            AccountId fromAccountId,
            AccountId toAccountId)
            implements Scheduled {

        public SpousalLoanAdvance {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(loanId);
            requireNonNull(lenderId);
            requireNonNull(borrowerId);
            requireNonNull(fromAccountId);
            requireNonNull(toAccountId);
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
        public Optional<AccountId> findDepositedInto() {
            return Optional.of(toAccountId);
        }

        @Override
        public Optional<AccountId> findTransferredFrom() {
            return Optional.of(fromAccountId);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            return fromAccountId.equals(cash) ? amount : Money.ZERO;
        }
    }

    /** Scheduled repayment of principal on a direct spousal loan. */
    @Builder(toBuilder = true)
    record SpousalLoanRepayment(
            LocalDate date,
            @Planner Money amount,
            SpousalLoanId loanId,
            PersonId lenderId,
            PersonId borrowerId,
            AccountId fromAccountId,
            AccountId toAccountId)
            implements Scheduled {

        public SpousalLoanRepayment {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(loanId);
            requireNonNull(lenderId);
            requireNonNull(borrowerId);
            requireNonNull(fromAccountId);
            requireNonNull(toAccountId);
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
        public Optional<AccountId> findDepositedInto() {
            return Optional.of(toAccountId);
        }

        @Override
        public Optional<AccountId> findTransferredFrom() {
            return Optional.of(fromAccountId);
        }

        @Override
        public Money fromCashFlowAccount(AccountId cash) {
            if (fromAccountId.equals(cash) && !toAccountId.equals(cash)) {
                return amount;
            }
            if (!fromAccountId.equals(cash) && toAccountId.equals(cash)) {
                return amount.negate();
            }
            return Money.ZERO;
        }
    }

    /**
     * Annual interest paid on December 31 for a direct spousal loan (ITA s. 74.5(2)(b)): included in the lender's
     * income under s. 12(1)(c) (T1 line 12100) and deducted by the borrower under s. 20(1)(c)(i) (T1 line 22100).
     */
    @Builder(toBuilder = true)
    record SpousalLoanInterest(
            LocalDate date,
            @Planner Money amount,
            SpousalLoanId loanId,
            PersonId lenderId,
            PersonId borrowerId,
            AccountId toAccountId,
            AccountId forAccountId,
            @JsonIgnore TablesUsed tables)
            implements Booked {

        public SpousalLoanInterest {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(loanId);
            requireNonNull(lenderId);
            requireNonNull(borrowerId);
            requireNonNull(toAccountId);
            requireNonNull(forAccountId);
            requireNonNull(tables);
        }

        public static SpousalLoanInterestBuilder builder() {
            return new SpousalLoanInterestBuilder().tables(TablesUsed.NONE);
        }

        @Override
        public FlowOrigin origin() {
            return FlowOrigin.MANDATORY;
        }

        @Override
        public TaxCharacter character() {
            return TaxCharacter.INTEREST;
        }

        @Override
        public Optional<PersonId> findIncomeOf() {
            return Optional.of(lenderId);
        }

        @Override
        public Optional<AccountId> findDepositedInto() {
            return Optional.of(toAccountId);
        }
    }
}
