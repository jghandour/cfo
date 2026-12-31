package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.drawdown.RrifConversionRule;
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
public class RrifConversion implements DecisionVariable {

    @NotNull
    @NotBlank
    AccountId accountId;

    @NotEmpty
    List<@NotNull @Valid PlanDate> converts;

    @Override
    public int size() {
        return converts.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var date = converts.get(choice - 1);
        return variant.withConversion(
                accountId,
                r -> r.withConverts(date),
                () -> RrifConversionRule.builder()
                        .accountId(accountId)
                        .converts(date)
                        .build());
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withConverts(choice == 0 ? List.of() : List.of(converts.get(choice - 1)));
    }

    /**
     * The dates offered (Conversions.offered) but its own; the plan's own none when it converts as late as allowed.
     */
    static Offer open(AccountId accountId, List<PlanDate> offered, List<PlanDate> own) {
        return Offer.builder()
                .values(RrifConversion.builder()
                        .accountId(accountId)
                        .converts(offered)
                        .build())
                .own(RrifConversion.builder().accountId(accountId).converts(own).build())
                .build();
    }
}
