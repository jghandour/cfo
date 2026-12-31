package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class GainsRealized implements DecisionVariable {

    @NotNull
    @NotBlank
    AccountId accountId;

    @NotEmpty
    List<@NotNull @Valid Realizing> realizings;

    @Override
    public int size() {
        return realizings.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var realizing = realizings.get(choice - 1);
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withAccounts(plan.getAccounts().stream()
                                .map(a -> realized(a, realizing))
                                .toList())
                        .withCorporations(plan.getCorporations().stream()
                                .map(c -> c.withAccounts(c.getAccounts().stream()
                                        .map(a -> realized(a, realizing))
                                        .toList()))
                                .toList()))
                .build();
    }

    /**
     * Validation makes sure the account it names realizes gains (KnownDecisionReferences): a non-registered one.
     */
    private Account realized(Account account, Realizing realizing) {
        return account instanceof NonRegisteredAccount taxable
                        && taxable.getId().equals(accountId)
                ? realizing.applyTo(taxable)
                : account;
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withRealizings(choice == 0 ? List.of() : List.of(realizings.get(choice - 1)));
    }

    static Offer open(AccountId id, List<Realizing> offered, Realizing own) {
        return Offer.builder()
                .values(GainsRealized.builder()
                        .accountId(id)
                        .realizings(offered)
                        .build())
                .own(GainsRealized.builder()
                        .accountId(id)
                        .realizings(List.of(own))
                        .build())
                .build();
    }
}
