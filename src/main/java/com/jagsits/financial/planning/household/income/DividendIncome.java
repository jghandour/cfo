package com.jagsits.financial.planning.household.income;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.constraints.NotNull;
import java.util.Optional;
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
public class DividendIncome extends Income {

    @NotNull
    @Builder.Default
    DividendType dividendType = DividendType.NON_ELIGIBLE;

    /**
     * The corporation in the plan that pays it. Empty: paid from outside the plan.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @PlanReference(value = PlanReference.Kind.CORPORATION, message = "must be a corporation id")
    @Nullable
    CorporationId payerId;

    @Override
    public Income.Type getType() {
        return Income.Type.DIVIDEND;
    }

    /** It pays while the person lives. */
    @Override
    PlanDate defaultEnds() {
        return PlanDate.Death.builder().personId(getPersonId()).build();
    }

    @Override
    public IncomePayment.Type paymentType() {
        return switch (dividendType) {
            case ELIGIBLE -> IncomePayment.Type.ELIGIBLE_DIVIDEND;
            case NON_ELIGIBLE -> IncomePayment.Type.NON_ELIGIBLE_DIVIDEND;
            case CAPITAL -> IncomePayment.Type.CAPITAL_DIVIDEND;
        };
    }

    @Override
    public Optional<CorporationId> findPayerId() {
        return Optional.ofNullable(payerId);
    }

    @Override
    public Optional<DividendType> findDividendType() {
        return Optional.of(dividendType);
    }
}
