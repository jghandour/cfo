package com.jagsits.financial.planning.account;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.flow.TaxCharacter;
import java.time.Year;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** First Home Savings Account (ITA s. 146.6). */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class FhsaAccount extends InvestmentAccount {

    /**
     * The calendar year this FHSA was opened; empty: taken as the projection's start year (or the taxpayer's opening
     * fhsaFirstOpenedYear when set).
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "146.6(1) \"maximum participation period\"",
            name = "Maximum participation period")
    @Nullable
    Year openedYear;

    /** Named beneficiary or successor holder; empty: surviving spouse as successor holder if any, else estate. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonId beneficiaryId;

    public Optional<Year> findOpenedYear() {
        return Optional.ofNullable(openedYear);
    }

    @Override
    public Optional<PersonId> findBeneficiaryId() {
        return Optional.ofNullable(beneficiaryId);
    }

    @Override
    public AccountType getType() {
        return AccountType.FHSA;
    }

    @Override
    public Optional<ContributionRoom> findRoom() {
        return findOwnerId().map(ContributionRoom.Fhsa::of);
    }

    /** Non-qualifying withdrawals are taxable on T1 line 12905 (s. 146.6(6)); qualifying withdrawals are tax-free. */
    @Override
    public TaxCharacter withdrawalCharacter(AccountStage stage) {
        return TaxCharacter.FHSA_WITHDRAWAL;
    }

    /** A registered plan usually names a beneficiary or successor holder, so it passes outside the estate. */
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
        return AtDeath.SUCCESSOR_HOLDER;
    }
}
