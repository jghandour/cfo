package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.planning.budget.Transfer;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * How much to contribute each year to an RESP: nothing, the current year's regular annual basic CESG ceiling per
 * eligible beneficiary, or full CESG catch-up using unused grant room (CESA s. 5(2)–(3)).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class RespContribution implements DecisionVariable {

    public enum Mode {
        NONE,
        ANNUAL_CESG,
        CESG_CATCH_UP
    }

    @NotNull
    @NotBlank
    AccountId accountId;

    @NotEmpty
    @Builder.Default
    List<@NotNull Mode> modes = List.of();

    @Override
    public int size() {
        return modes.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var mode = modes.get(choice - 1);
        var plan = variant.plan();
        var budget = plan.getBudget();
        var existing = budget.getTransfers().stream()
                .filter(t -> t.getToAccountId().equals(accountId))
                .toList();
        var updated = new ArrayList<Transfer>();
        for (var transfer : budget.getTransfers()) {
            if (!transfer.getToAccountId().equals(accountId)) {
                updated.add(transfer);
            }
        }
        if (mode != Mode.NONE) {
            var template = existing.isEmpty() ? Optional.<Transfer>empty() : Optional.of(existing.getFirst());
            var starts = template.flatMap(Transfer::findStarts)
                    .orElseGet(() -> PlanDate.of(plan.findStartDate()
                            .orElseGet(() -> variant.startYear().atDay(1))));
            updated.add(Transfer.builder()
                    .id(DependantOptions.uniqueTransferId(updated, "resp-contribution-" + accountId.value()))
                    .name("RESP contribution")
                    .amount(PlanAmount.CesgMaximum.builder()
                            .catchUp(mode == Mode.CESG_CATCH_UP)
                            .build())
                    .frequency(Frequency.YEARLY)
                    .starts(starts)
                    .fromAccountId(template.flatMap(Transfer::findFromAccountId).orElse(null))
                    .toAccountId(accountId)
                    .build());
        }
        return variant.toBuilder()
                .plan(plan.withBudget(budget.withTransfers(updated)))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withModes(choice == 0 ? List.of() : List.of(modes.get(choice - 1)));
    }
}
