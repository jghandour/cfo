package com.jagsits.financial.planning.trust;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.Value;
import lombok.With;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/** Each beneficiary named their share while alive, a dependant's too; the rest kept. */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
@SharesAddUpToAtMostOne
public final class SharesAllocation extends TrustAllocation {

    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid Share> shares = List.of();

    @Override
    public Type getType() {
        return Type.SHARES;
    }

    @Override
    @SuppressWarnings("ConstantValue")
    public List<Share> shares() {
        return shares == null ? List.of() : shares;
    }

    @Override
    public Map<PartyId, Rate> parts(List<Trust.Beneficiary> alive, List<PersonId> dependants) {
        var parts = new LinkedHashMap<PartyId, Rate>();
        for (var share : shares) {
            if (alive.stream().anyMatch(b -> b.getBeneficiaryId().equals(share.getBeneficiaryId()))) {
                parts.merge(share.getBeneficiaryId(), share.getShare(), Rate::plus);
            }
        }
        return parts;
    }

    @Override
    public Map<PartyId, Money> paid(
            TrustId trustId, Money amount, List<Trust.Beneficiary> alive, List<PersonId> dependants) {
        // The shares add up to no more than one; the trust keeps the rest, a holder of its own.
        var parts = parts(alive, dependants);
        var weights = new LinkedHashMap<PartyId, BigDecimal>();
        parts.forEach((person, share) -> weights.put(person, share.value()));
        BigDecimal paidOut = weights.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        var shared =
                amount.sharedAmong(weights, BigDecimal.ONE.subtract(paidOut).max(BigDecimal.ZERO));
        var paid = new LinkedHashMap<PartyId, Money>();
        parts.keySet().forEach(person -> paid.put(person, getRequired(shared, person)));
        return paid;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Share {

        /** One of the trust's beneficiaries with an income interest. */
        @NotNull
        @NotBlank
        PartyId beneficiaryId;

        @NotNull
        @DecimalMin("0")
        @DecimalMax("1")
        @Given
        Rate share;
    }
}
