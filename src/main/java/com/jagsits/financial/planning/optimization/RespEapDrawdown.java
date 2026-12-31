package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.account.RespAccount.EapDrawdown;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * How an RESP draws educational assistance payments during its beneficiaries' school years versus leaving
 * contributions for tax-free refunds (MANUAL, LOW_INCOME, FULL_ROOM).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class RespEapDrawdown implements DecisionVariable {

    @NotNull
    @NotBlank
    AccountId accountId;

    @NotEmpty
    @Builder.Default
    List<@NotNull EapDrawdown> policies = List.of();

    @Override
    public int size() {
        return policies.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var policy = policies.get(choice - 1);
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withAccounts(plan.getAccounts().stream()
                        .map(a -> a instanceof RespAccount resp && resp.getId().equals(accountId)
                                ? resp.toBuilder().eapDrawdown(policy).build()
                                : a)
                        .toList()))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withPolicies(choice == 0 ? List.of() : List.of(policies.get(choice - 1)));
    }
}
