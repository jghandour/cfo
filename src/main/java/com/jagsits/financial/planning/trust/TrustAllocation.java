package com.jagsits.financial.planning.trust;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import java.util.List;
import java.util.Map;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

/**
 * What the trustees pay out of the trust's income, a planner's choice: s. 104(6) deducts what's paid or payable in the
 * year, s. 104(13) makes it the beneficiary's, and the rest is taxed in the trust.
 */
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = EqualAllocation.class, name = "EQUAL"),
    @JsonSubTypes.Type(value = SharesAllocation.class, name = "SHARES"),
    @JsonSubTypes.Type(value = KeepAllocation.class, name = "KEEP")
})
public abstract sealed class TrustAllocation permits EqualAllocation, SharesAllocation, KeepAllocation {

    public enum Type {
        EQUAL,
        SHARES,
        KEEP
    }

    @JsonIgnore
    public abstract Type getType();

    /**
     * Each beneficiary's part of an amount of income the trust receives, paid to them the day it's received.
     *
     * @param trustId    the trust, which keeps what isn't paid out
     * @param alive      the trust's beneficiaries alive that day
     * @param dependants who among them has no return in the plan
     */
    public abstract Map<PartyId, Money> paid(
            TrustId trustId, Money amount, List<Trust.Beneficiary> alive, List<PersonId> dependants);

    /**
     * Each beneficiary's share of what it pays out (what {@link #paid} pays each before the cent), the rest kept.
     *
     * @param alive      the trust's beneficiaries alive that day
     * @param dependants who among them has no return in the plan
     */
    public abstract Map<PartyId, Rate> parts(List<Trust.Beneficiary> alive, List<PersonId> dependants);

    /** The beneficiaries it names their share, as the request has them. */
    @JsonIgnore
    public List<SharesAllocation.Share> shares() {
        return List.of();
    }

    public abstract TrustAllocationBuilder<?, ?> toBuilder();
}
