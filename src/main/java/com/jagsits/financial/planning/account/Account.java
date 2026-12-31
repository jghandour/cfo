package com.jagsits.financial.planning.account;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Named;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.investment.DistributionHandling;
import com.jagsits.financial.planning.investment.Holdings;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.RealizeGains;
import com.jagsits.financial.planning.investment.SlipsBeforeStart;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.UnaryOperator;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import org.jspecify.annotations.Nullable;

/**
 * Each kind carries only its own fields. RRIF and SPOUSAL_RRIF are not entered: they're reported once an RRSP converts.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = ChequingAccount.class, name = "CHEQUING"),
    @JsonSubTypes.Type(value = SavingsAccount.class, name = "SAVINGS"),
    @JsonSubTypes.Type(value = NonRegisteredAccount.class, name = "NON_REGISTERED"),
    @JsonSubTypes.Type(value = TfsaAccount.class, name = "TFSA"),
    @JsonSubTypes.Type(value = FhsaAccount.class, name = "FHSA"),
    @JsonSubTypes.Type(value = RespAccount.class, name = "RESP"),
    @JsonSubTypes.Type(value = RrspAccount.class, name = "RRSP"),
    @JsonSubTypes.Type(value = GroupRrspAccount.class, name = "GROUP_RRSP"),
    @JsonSubTypes.Type(value = SpousalRrspAccount.class, name = "SPOUSAL_RRSP"),
    @JsonSubTypes.Type(value = LiraAccount.class, name = "LIRA"),
    @JsonSubTypes.Type(value = LifAccount.class, name = "LIF"),
    @JsonSubTypes.Type(value = ShareholderLoanAccount.class, name = "SHAREHOLDER_LOAN"),
    @JsonSubTypes.Type(value = DueFromShareholderAccount.class, name = "DUE_FROM_SHAREHOLDER")
})
public abstract sealed class Account implements Named<AccountId>
        permits CashAccount, InvestmentAccount, ShareholderLoanAccount, DueFromShareholderAccount {

    @NotNull
    @NotBlank
    AccountId id;

    @Nullable
    String name;

    @JsonIgnore
    public abstract AccountType getType();

    /**
     * The annuitant for RRSPs. Required on a household account (`@OwnedByPerson`); a corporation's accounts have none.
     */
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonId ownerId;

    /**
     * A joint one's at the last owner's death (to the survivor before). Empty: the kind's default (defaultPassesBy). A
     * corporation's account has none.
     */
    @Getter(AccessLevel.NONE)
    @Nullable
    PassesBy passesBy;

    DistributionHandling distributionHandling() {
        return DistributionHandling.REINVEST;
    }

    /** An acquisition, for the superficial loss rule. */
    public boolean reinvestsDistributions() {
        return distributionHandling() == DistributionHandling.REINVEST;
    }

    public Optional<RealizeGains> findGainsToRealize() {
        return Optional.empty();
    }

    /** What it earned in the start year before the plan's start, as the year's slips have it; none: a registered one. */
    public Optional<SlipsBeforeStart> findSlipsBeforeStart() {
        return Optional.empty();
    }

    public Account withGainsToRealizeChanged(UnaryOperator<RealizeGains> change) {
        return this;
    }

    public boolean realizesGains() {
        return false;
    }

    /** A spousal RRSP's, for attribution. */
    public Map<Year, Money> priorContributions() {
        return Map.of();
    }

    public Optional<ContributionRoom> findRoom() {
        return Optional.empty();
    }

    /**
     * Whether money moved straight from it, at its stage, into the other, at its, passes between one person's plans of
     * a kind, neither a withdrawal nor a contribution: their TFSAs (ITA s. 207.01(1) "qualifying transfer" (a)); an
     * RRSP before it matures to an RRSP or a RRIF "under which the transferor is the annuitant", whoever's room each
     * takes (s. 146(16)(a), (c)-(e)); a RRIF to another of the annuitant's (s. 146.3(2)(e), (14.2)). One moved out of a
     * spousal plan makes the plan it moves into the contributor's spousal plan too (s. 146(1) "spousal or common-law
     * partner plan" (a)(ii), (b)), which its ledger keeps.
     */
    public final boolean transfersDirectlyTo(Account to, AccountStage stage, AccountStage toStage) {
        var owner = findOwnerId();
        boolean oneAnnuitant = owner.isPresent() && owner.equals(to.findOwnerId());
        boolean fhsaToRrsp = findRoom().filter(ContributionRoom::isFhsa).isPresent()
                && (to.becomesRrif() || to.isRetirementIncomeFund(toStage));
        if (oneAnnuitant && fhsaToRrsp) {
            return true;
        }
        boolean oneKind = findRoom()
                .map(ContributionRoom::depositCharacter)
                .filter(kind -> to.findRoom()
                        .map(ContributionRoom::depositCharacter)
                        .filter(kind::equals)
                        .isPresent())
                .isPresent();
        return oneAnnuitant && oneKind && (!stage.isConverted() || toStage.isConverted());
    }

    public final TaxCharacter depositCharacter() {
        return findRoom().map(ContributionRoom::depositCharacter).orElse(TaxCharacter.NON_TAXABLE);
    }

    public TaxCharacter withdrawalCharacter(AccountStage stage) {
        return TaxCharacter.NON_TAXABLE;
    }

    public final AccountType reportedType(AccountStage stage) {
        return stage.isConverted() ? convertedType() : getType();
    }

    public boolean locksWithdrawals(AccountStage stage) {
        return false;
    }

    public Optional<LockedInJurisdiction> findLockedInJurisdiction() {
        return Optional.empty();
    }

    /** Once normalized: a locked-in account's jurisdiction, never empty. */
    @JsonIgnore
    public LockedInJurisdiction getLockedInJurisdiction() {
        return findLockedInJurisdiction()
                .orElseThrow(() -> new IllegalStateException("Account " + getId() + " has no locked-in jurisdiction"));
    }

    public Optional<String> findLockedInFund() {
        return Optional.empty();
    }

    public Optional<PersonId> findCoOwnerId() {
        return Optional.empty();
    }

    public Map<PersonId, Rate> holderShares() {
        return Map.of(getOwnerId(), Rate.ONE);
    }

    /** An heir's from now on: a joint account's co-owner gone. */
    public Account withSoleOwner(PersonId owner) {
        return toBuilder().ownerId(owner).build();
    }

    public boolean heldByPeople() {
        return false;
    }

    public boolean heldByCorporations() {
        return false;
    }

    /** It carries a cost base. */
    public boolean taxesGains() {
        return false;
    }

    public boolean taxesIncome() {
        return false;
    }

    public final boolean taxedOnWithdrawal() {
        return withdrawalCharacter(AccountStage.ENTERED) != TaxCharacter.NON_TAXABLE;
    }

    public final Optional<PersonId> findTaxableOwner() {
        return taxedOnWithdrawal() ? findOwnerId() : Optional.empty();
    }

    public boolean refusesDeposits() {
        return false;
    }

    public boolean paysInterest() {
        return false;
    }

    /** Investments the investment return (none when the plan gives none); a shareholder loan none. */
    public abstract Optional<Rate> findAssumedReturn(Assumptions assumptions);

    public Money minimumBalance() {
        return Money.ZERO;
    }

    public boolean isCashFlowAccount() {
        return false;
    }

    /** Held on s. 75(2) revocable trust conditions (dependant cash and non-registered accounts only). */
    public boolean isRevocable() {
        return false;
    }

    public boolean isAsset() {
        return true;
    }

    /**
     * Whether the account can be pledged as collateral for a debt: non-registered investment accounts and TFSAs (ITA
     * s. 146.2(4); pledging RRSPs, RRIFs, LIRAs, LIFs, FHSAs, or RESPs is prohibited or triggers income inclusion
     * under ss. 146(10), 146.1(2.1)(d), 146.3(7), 146.6(11), and 207.01(1)).
     */
    public boolean pledgeable() {
        return false;
    }

    /** Its balance, its investments' values, or (owed) less its balance. */
    public Money openingValue() {
        return getBalance();
    }

    public Optional<Holdings> findHoldings() {
        return Optional.empty();
    }

    public boolean lockedUntilRetirement() {
        return false;
    }

    /** ITA s. 204.2(1.31): a group RRSP's they couldn't have stopped. */
    public boolean takesQualifyingGroupPlanAmounts() {
        return false;
    }

    public boolean becomesRrif() {
        return false;
    }

    public boolean becomesLif() {
        return false;
    }

    /** A RRIF, or a LIF (a RRIF under its jurisdiction's pension law, with a maximum too): s. 146.3(1). */
    // Its callers read it as a guard (skip what isn't a fund); the name says what the account is.
    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    public boolean isRetirementIncomeFund(AccountStage stage) {
        return false;
    }

    public boolean lockedIn() {
        return false;
    }

    public AccountType convertedType() {
        return getType();
    }

    /** Own RRSP first, then a spousal, then a group RRSP; empty for a kind that takes none. */
    public OptionalInt rolloverRank() {
        return OptionalInt.empty();
    }

    /** An RRSP of the owner's own (not spousal, not group). */
    public boolean takesUnlockedFunds() {
        return false;
    }

    public AtDeath atDeath() {
        return AtDeath.PASSES;
    }

    /** A spousal RRSP's contributor (s. 146(8.3)); none for other kinds. */
    public Optional<PersonId> findAttributedTo() {
        return Optional.empty();
    }

    /** Named beneficiary on a registered plan (RRSP, RRIF, LIRA, LIF, or FHSA); empty: default spouse or estate. */
    public Optional<PersonId> findBeneficiaryId() {
        return Optional.empty();
    }

    /**
     * Empty for a corporation's account (and, before validation, a household account missing one).
     */
    public Optional<PersonId> findOwnerId() {
        return Optional.ofNullable(ownerId);
    }

    @JsonIgnore
    public PersonId getOwnerId() {
        return findOwnerId()
                .orElseThrow(() -> new IllegalStateException("Account " + id + " has no owner (a corporation's)"));
    }

    /** Listed investments have their own (none here). */
    public abstract Money getBalance();

    public List<Investment> getInvestments() {
        return List.of();
    }

    /** Empty for one taking the assumption, and for a kind that doesn't grow. */
    Optional<Rate> findAnnualReturnRate() {
        return Optional.empty();
    }

    public PassesBy defaultPassesBy() {
        return PassesBy.PRIMARY_WILL;
    }

    public Optional<PassesBy> findPassesBy() {
        return Optional.ofNullable(passesBy);
    }

    /** Once normalized (AccountNormalizer). */
    @JsonIgnore
    public PassesBy getPassesBy() {
        return findPassesBy().orElseThrow(() -> new IllegalStateException("Account " + id + " has no passesBy"));
    }

    /**
     * Once normalized (AccountNormalizer); a kind that doesn't grow has none.
     */
    @JsonIgnore
    public Rate getAnnualReturnRate() {
        return findAnnualReturnRate().orElseThrow(() -> new IllegalStateException("Account " + id + " has no return"));
    }

    public abstract AccountBuilder<?, ?> toBuilder();
}
