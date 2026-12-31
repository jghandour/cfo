package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class IncomeAmount implements DecisionVariable {

    private static final List<BigDecimal> OFFERED =
            Stream.of("0", "0.5", "1.5", "2").map(BigDecimal::new).toList();

    @NotNull
    @NotBlank
    IncomeId incomeId;

    @NotEmpty
    @Builder.Default
    @Given
    List<@NotNull @PositiveOrZero Money> amounts = List.of();

    @Override
    public int size() {
        return amounts.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var amount = amounts.get(choice - 1);
        return variant.withIncome(
                incomeId,
                i -> i.toBuilder().amount(i.getAmount().withFixedValue(amount)).build());
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withAmounts(choice == 0 ? List.of() : List.of(amounts.get(choice - 1)));
    }

    /**
     * A dividend income from a corporation in the plan: none, half, one and a half and twice its own amount.
     */
    static Optional<Offer> open(Income income, ProjectionRequest plan) {
        var value = income.getAmount().findValue().filter(Money::isPositive);
        if (IncomeEnd.notPlanDividend(income, plan) || value.isEmpty()) {
            return Optional.empty();
        }
        Money own = value.get();
        var amounts = OFFERED.stream()
                .map(f -> own.times(f).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .toList();
        return Optional.of(Offer.builder()
                .values(IncomeAmount.builder()
                        .incomeId(income.getId())
                        .amounts(amounts)
                        .build())
                .own(IncomeAmount.builder()
                        .incomeId(income.getId())
                        .amounts(List.of(own))
                        .build())
                .ownAt(Offer.place(amounts, own))
                .build());
    }
}
