package com.jagsits.financial.planning.account;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AccountType;
import java.util.Optional;
import lombok.*;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import org.jspecify.annotations.Nullable;

@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
public abstract sealed class LockedInAccount extends InvestmentAccount permits LiraAccount, LifAccount {

    @Builder.Default
    LockedInJurisdiction lockedInJurisdiction = LockedInJurisdiction.DEFAULT;

    /**
     * The kind of life income fund it is, or a LIRA becomes at its conversion, as its jurisdiction's legislation names
     * it (GET /api/v1/personal/registered/withdrawal-limits/jurisdictions offers each jurisdiction's): only one kind may
     * have the one-time unlock. Left out, the jurisdiction's one kind; where it has more, it must be given.
     */
    @StatuteByJurisdiction(by = LockedInJurisdiction.class)
    @Nullable
    String lockedInFund;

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
    public abstract LockedInAccountBuilder<?, ?> toBuilder();

    /** A registered plan usually names a beneficiary, so it passes outside the estate. */
    @Override
    public PassesBy defaultPassesBy() {
        return PassesBy.OUTSIDE_ESTATE;
    }

    @Override
    public boolean heldByPeople() {
        return true;
    }

    // Validation reads it before a missing jurisdiction is reported.
    @SuppressWarnings("OptionalOfNullableMisuse")
    @Override
    public Optional<LockedInJurisdiction> findLockedInJurisdiction() {
        return Optional.ofNullable(lockedInJurisdiction);
    }

    @Override
    public Optional<String> findLockedInFund() {
        return Optional.ofNullable(lockedInFund);
    }

    @Override
    public AtDeath atDeath() {
        return AtDeath.ROLLED_OVER;
    }

    @Override
    public boolean refusesDeposits() {
        return true;
    }

    @Override
    public boolean lockedIn() {
        return true;
    }

    @Override
    public boolean isRetirementIncomeFund(AccountStage stage) {
        return stage.isConverted();
    }

    @Override
    public AccountType convertedType() {
        return AccountType.LIF;
    }
}
