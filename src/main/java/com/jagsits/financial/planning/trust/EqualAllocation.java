package com.jagsits.financial.planning.trust;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/**
 * All of it, shared equally among the beneficiaries alive with an income interest but the dependants (the plan's
 * convention, settled 2026-11-11); kept only when there's none.
 */
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class EqualAllocation extends TrustAllocation {

    @Override
    public Type getType() {
        return Type.EQUAL;
    }

    @Override
    public Map<PartyId, Rate> parts(List<Trust.Beneficiary> alive, List<PersonId> dependants) {
        var eligible = eligible(alive, dependants);
        var parts = new LinkedHashMap<PartyId, Rate>();
        eligible.forEach(id -> parts.put(
                id, Rate.of(BigDecimal.ONE.divide(BigDecimal.valueOf(eligible.size()), MathContext.DECIMAL128))));
        return parts;
    }

    @Override
    public Map<PartyId, Money> paid(
            TrustId trustId, Money amount, List<Trust.Beneficiary> alive, List<PersonId> dependants) {
        var eligible = eligible(alive, dependants);
        if (eligible.isEmpty()) {
            return Map.of();
        }
        var weights = new LinkedHashMap<PartyId, BigDecimal>();
        eligible.forEach(id -> weights.put(id, BigDecimal.ONE));
        return amount.sharedAmong(weights);
    }

    /** The beneficiaries alive with an income interest, but the dependants. */
    private static List<PartyId> eligible(List<Trust.Beneficiary> alive, List<PersonId> dependants) {
        return alive.stream()
                .filter(Trust.Beneficiary::isIncome)
                .map(Trust.Beneficiary::getBeneficiaryId)
                .filter(id -> !dependants.contains(id))
                .toList();
    }
}
