package com.jagsits.financial.planning.account;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.investment.DistributionHandling;
import com.jagsits.financial.planning.investment.RealizeGains;
import com.jagsits.financial.planning.investment.SlipsBeforeStart;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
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
@ValidCoOwner
public final class NonRegisteredAccount extends InvestmentAccount implements JointOwnership {

    @Nullable
    PersonId coOwnerId;

    @DecimalMin("0")
    @DecimalMax("1")
    @Builder.Default
    @Given
    Rate ownerShare = Rate.of("0.5");

    /** Sell and buy back each December 31 (e.g. in low-income years). */
    @Valid
    @Nullable
    RealizeGains realizeGains;

    @Builder.Default
    DistributionHandling distributions = DistributionHandling.REINVEST;

    /**
     * Held on s. 75(2) conditions (revocable in-trust account for a dependant): all income and capital gains attribute
     * to the funder during their lifetime while resident in Canada, even after the dependant turns 18.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "75(2)", name = "Trusts")
    boolean revocable;

    /**
     * What it earned in the start year before the plan's start, the year's T5s and T3s so far. Empty: what its opening
     * holdings' yields pay for those days (AccountLedger.slipsBeforeStart).
     */
    @Valid
    @Nullable
    SlipsBeforeStart slipsBeforeStart;

    @Override
    public Optional<SlipsBeforeStart> findSlipsBeforeStart() {
        return Optional.ofNullable(slipsBeforeStart);
    }

    @Override
    public AccountType getType() {
        return AccountType.NON_REGISTERED;
    }

    @Override
    public DistributionHandling distributionHandling() {
        return distributions;
    }

    @Override
    public Optional<RealizeGains> findGainsToRealize() {
        return Optional.ofNullable(realizeGains);
    }

    @Override
    public Account withGainsToRealizeChanged(UnaryOperator<RealizeGains> change) {
        return realizeGains == null ? this : withGainsToRealize(change.apply(realizeGains));
    }

    public NonRegisteredAccount withGainsToRealize(RealizeGains gains) {
        return toBuilder().realizeGains(gains).build();
    }

    public NonRegisteredAccount withoutGainsToRealize() {
        return toBuilder().realizeGains(null).build();
    }

    @Override
    public boolean realizesGains() {
        return true;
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
    public boolean taxesGains() {
        return true;
    }

    @Override
    public boolean taxesIncome() {
        return true;
    }

    @Override
    public boolean pledgeable() {
        return true;
    }

    @Override
    public AtDeath atDeath() {
        return AtDeath.DEEMED_SOLD;
    }
}
