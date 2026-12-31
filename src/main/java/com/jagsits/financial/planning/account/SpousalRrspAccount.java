package com.jagsits.financial.planning.account;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.flow.TaxCharacter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Year;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import lombok.*;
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
public final class SpousalRrspAccount extends InvestmentAccount {

    @NotNull
    @NotBlank
    PersonId contributorId;

    /** Named beneficiary (surviving spouse or child dependant); empty: surviving spouse if any, else estate. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonId beneficiaryId;

    @Override
    public Optional<PersonId> findBeneficiaryId() {
        return Optional.ofNullable(beneficiaryId);
    }

    /**
     * By calendar year (e.g. {"2025": 16000}): withdrawals are attributed to the contributor if contributions were made
     * in the year of the withdrawal or the two years before.
     */
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_ACT, section = "146(8.3)", name = "Spousal or common-law partner plan payments")
    Map<Year, @PositiveOrZero Money> priorContributions = Map.of();

    @Override
    public Map<Year, Money> priorContributions() {
        return priorContributions;
    }

    @Override
    public AccountType getType() {
        return AccountType.SPOUSAL_RRSP;
    }

    @Override
    public AccountType convertedType() {
        return AccountType.SPOUSAL_RRIF;
    }

    @Override
    // Validation asks it of unvalidated input too (KnownBudgetAccounts), where the contributor may be missing.
    @SuppressWarnings("OptionalOfNullableMisuse")
    public Optional<ContributionRoom> findRoom() {
        return Optional.ofNullable(contributorId).map(ContributionRoom.Rrsp::of);
    }

    @Override
    public OptionalInt rolloverRank() {
        return OptionalInt.of(1);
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
    // Validation reads it before a missing contributor is reported.
    @SuppressWarnings("OptionalOfNullableMisuse")
    public Optional<PersonId> findAttributedTo() {
        return Optional.ofNullable(contributorId);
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
