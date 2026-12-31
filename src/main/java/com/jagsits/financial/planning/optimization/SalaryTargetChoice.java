package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.planning.common.AllowedAmountTypes;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * What a salary from a corporation in the plan pays each year (its amount): a fixed amount, the YMPE, the YAMPE or the
 * most RRSP room; what it doesn't pay the household draws from the corporation as dividends, its funding order
 * allowing.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class SalaryTargetChoice implements DecisionVariable {

    @NotNull
    @NotBlank
    IncomeId incomeId;

    @NotEmpty
    @Builder.Default
    List<
                    @NotNull @Valid
                    @AllowedAmountTypes({
                        PlanAmount.Fixed.class,
                        PlanAmount.Ympe.class,
                        PlanAmount.Yampe.class,
                        PlanAmount.MostRrspRoom.class
                    })
                    PlanAmount>
            targets = List.of();

    @Override
    public int size() {
        return targets.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var amount = targets.get(choice - 1);
        return variant.withIncome(incomeId, i -> i.toBuilder().amount(amount).build());
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withTargets(choice == 0 ? List.of() : List.of(targets.get(choice - 1)));
    }

    /**
     * A salary a corporation in the plan pays: each limit but its own (a fixed amount only as its own: a limit has no
     * amount to offer).
     */
    static Optional<Offer> open(Income income) {
        if (income.getType() != Income.Type.SALARY || income.findPayerId().isEmpty()) {
            return Optional.empty();
        }
        var own = income.getAmount();
        return Optional.of(Offer.builder()
                .values(SalaryTargetChoice.builder()
                        .incomeId(income.getId())
                        .targets(Stream.<PlanAmount>of(
                                        PlanAmount.Ympe.builder().build(),
                                        PlanAmount.Yampe.builder().build(),
                                        PlanAmount.MostRrspRoom.builder().build())
                                .filter(a -> !a.equals(own))
                                .toList())
                        .build())
                .own(SalaryTargetChoice.builder()
                        .incomeId(income.getId())
                        .targets(List.of(own))
                        .build())
                .build());
    }
}
