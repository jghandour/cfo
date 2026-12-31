package com.jagsits.financial.planning.household.drawdown;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.event.PlanDate;
import org.jspecify.annotations.Nullable;

/** One rule per account; an account without one converts as late as allowed. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = RrifConversionRule.class, name = "RRIF"),
    @JsonSubTypes.Type(value = LifConversionRule.class, name = "LIF")
})
public sealed interface ConversionRule permits RrifConversionRule, LifConversionRule {

    AccountId getAccountId();

    /**
     * The account converts on December 31 of the year this falls in, a RRIF or LIF from the next; empty: as late as
     * allowed (the year the owner turns 71).
     */
    @Nullable
    PlanDate getConverts();

    ConversionRule withConverts(@Nullable PlanDate converts);

    String fundName();
}
