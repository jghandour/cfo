package com.jagsits.financial.planning.account;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.investment.SlipsBeforeStart;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import org.jspecify.annotations.Nullable;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@ValidCoOwner
public abstract sealed class CashAccount extends Account implements JointOwnership
        permits ChequingAccount, SavingsAccount {

    @Nullable
    PersonId coOwnerId;

    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money balance = Money.ZERO;

    /** Nominal. Empty: the plan's chequing or savings return (AccountNormalizer). */
    @DecimalMin("-0.5")
    @DecimalMax("0.5")
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Rate annualReturnRate;

    @DecimalMin("0")
    @DecimalMax("1")
    @Builder.Default
    @Given
    Rate ownerShare = Rate.of("0.5");

    /**
     * In startDate dollars (grown with inflation): payments draw it only down to it, spent only when nothing else can
     * pay. Empty: none.
     */
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Money minimumBalance;

    /**
     * Where the owner's flows go when they name no account, and the cash drawn first. One per owner; normalization
     * flags one when none is.
     */
    boolean cashFlowAccount;

    /**
     * Held on s. 75(2) conditions (revocable in-trust account for a dependant): all income attributes to the funder
     * during their lifetime while resident in Canada, even after the dependant turns 18.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
    boolean revocable;

    /**
     * Its interest paid in the start year before the plan's start, the year's T5 so far: income of the start year's
     * return (ITA s. 12(1)(c)), moving no money (the balance at the start holds it). Empty: what its opening balance
     * earns for those days at its rate (AccountLedger.slipsBeforeStart).
     */
    @FormLine(form = Form.T5, line = "13", name = "Interest from Canadian sources", precision = Precision.CENTS)
    @PositiveOrZero
    @Nullable
    Money interestBeforeStart;

    @Override
    public Optional<Rate> findAnnualReturnRate() {
        return Optional.ofNullable(annualReturnRate);
    }

    /** Its interest before the start, as a T5's box 13. */
    @Override
    public Optional<SlipsBeforeStart> findSlipsBeforeStart() {
        return Optional.ofNullable(interestBeforeStart)
                .map(interest -> SlipsBeforeStart.builder()
                        .t5(SlipsBeforeStart.T5.builder().interest(interest).build())
                        .build());
    }

    Optional<Money> findMinimumBalance() {
        return Optional.ofNullable(minimumBalance);
    }

    @JsonIgnore
    public Money getMinimumBalance() {
        return findMinimumBalance()
                .orElseThrow(() -> new IllegalStateException("Account " + getId() + " isn't normalized"));
    }

    public abstract boolean isChequing();

    @Override
    public abstract CashAccountBuilder<?, ?> toBuilder();

    /** Empty, earning the assumed return; no owner for a corporation's. */
    public static ChequingAccount addedChequing(AccountId id, @Nullable PersonId ownerId) {
        return ChequingAccount.builder()
                .id(id)
                .name("Chequing")
                .ownerId(ownerId)
                .cashFlowAccount(true)
                .build();
    }

    /** Unchanged when one is flagged, else the first chequing account made it, else the first other cash account. */
    public static Optional<List<Account>> withCashFlowAccount(List<Account> accounts) {
        return withCashFlowAccount(accounts, _ -> true);
    }

    /**
     * Unchanged when one is flagged, else the first eligible chequing account made it, else the first eligible other
     * cash account.
     */
    public static Optional<List<Account>> withCashFlowAccount(List<Account> accounts, Predicate<CashAccount> eligible) {
        if (findCashFlowAccount(accounts).isPresent()) {
            return Optional.of(accounts);
        }
        return find(accounts, c -> eligible.test(c) && c.isChequing())
                .or(() -> find(accounts, eligible))
                .map(chosen -> accounts.stream()
                        .map(a -> Objects.equals(a.getId(), chosen.getId())
                                ? chosen.toBuilder().cashFlowAccount(true).build()
                                : a)
                        .toList());
    }

    public static Optional<CashAccount> findCashFlowAccount(List<? extends Account> accounts) {
        return find(accounts, CashAccount::isCashFlowAccount);
    }

    public static Optional<CashAccount> find(List<? extends Account> accounts, Predicate<CashAccount> which) {
        return accounts.stream()
                .filter(CashAccount.class::isInstance)
                .map(CashAccount.class::cast)
                .filter(which)
                .findFirst();
    }

    public static CashAccount getCashFlowAccount(List<? extends Account> accounts) {
        return findCashFlowAccount(accounts)
                .orElseThrow(() -> new IllegalStateException("Normalization flags a cash-flow account"));
    }

    /** A person's own cash account (chequing first, else savings), if they solely own one. */
    public static Optional<CashAccount> findSoleCashAccount(List<? extends Account> accounts, PersonId ownerId) {
        return find(
                        accounts,
                        c -> ownerId.equals(c.getOwnerId()) && c.findCoOwnerId().isEmpty() && c.isChequing())
                .or(() -> find(
                        accounts,
                        c -> ownerId.equals(c.getOwnerId()) && c.findCoOwnerId().isEmpty()));
    }

    @Override
    public Optional<PersonId> findCoOwnerId() {
        return Optional.ofNullable(coOwnerId);
    }

    @Override
    public Map<PersonId, Rate> holderShares() {
        return JointOwnership.holderShares(getOwnerId(), coOwnerId, ownerShare);
    }

    @Override
    public Account withSoleOwner(PersonId owner) {
        return toBuilder().ownerId(owner).coOwnerId(null).ownerShare(Rate.ONE).build();
    }

    @Override
    public boolean heldByPeople() {
        return true;
    }

    @Override
    public boolean heldByCorporations() {
        return true;
    }

    @Override
    public boolean taxesIncome() {
        return true;
    }

    @Override
    public boolean paysInterest() {
        return true;
    }

    @Override
    public Money minimumBalance() {
        return getMinimumBalance();
    }
}
