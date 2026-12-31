package com.jagsits.financial.planning.account;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.flow.TaxCharacter;
import java.util.Optional;
import java.util.OptionalInt;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public sealed class RrspAccount extends InvestmentAccount permits GroupRrspAccount {

    /** Named beneficiary (surviving spouse or child dependant); empty: surviving spouse if any, else estate. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonId beneficiaryId;

    @Override
    public Optional<PersonId> findBeneficiaryId() {
        return Optional.ofNullable(beneficiaryId);
    }

    @Override
    public AccountType getType() {
        return AccountType.RRSP;
    }

    @Override
    public AccountType convertedType() {
        return AccountType.RRIF;
    }

    @Override
    public Optional<ContributionRoom> findRoom() {
        return findOwnerId().map(ContributionRoom.Rrsp::of);
    }

    @Override
    public OptionalInt rolloverRank() {
        return OptionalInt.of(0);
    }

    @Override
    public boolean takesUnlockedFunds() {
        return true;
    }

    @Override
    public TaxCharacter withdrawalCharacter(AccountStage stage) {
        return stage.isConverted() ? TaxCharacter.RRIF_WITHDRAWAL : TaxCharacter.RRSP_WITHDRAWAL;
    }

    /** A registered plan usually names a beneficiary, so it passes outside the estate. */
    @Override
    public PassesBy defaultPassesBy() {
        return PassesBy.OUTSIDE_ESTATE;
    }

    @Override
    public boolean heldByPeople() {
        return true;
    }

    @Override
    public AtDeath atDeath() {
        return AtDeath.ROLLED_OVER;
    }

    @Override
    public boolean becomesRrif() {
        return true;
    }

    @Override
    public boolean isRetirementIncomeFund(AccountStage stage) {
        return stage.isConverted();
    }
}
