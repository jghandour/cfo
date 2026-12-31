package com.jagsits.financial.planning.optimization;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.planning.household.income.DividendIncome;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Splits a corporation's total fixed compensation for an owner-manager between salary and dividends: a share of 0 pays
 * all dividends (zero salary), 1 pays all salary (zero dividends), and intermediate shares shift pre-tax annual dollars
 * between the salary and paired dividend while keeping total compensation constant.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class SalaryDividendMix implements SteppedVariable {

    @NotNull
    @NotBlank
    IncomeId salaryIncomeId;

    /**
     * Optional paired corporate dividend income from the same corporation for the same person. When omitted, a yearly
     * dividend income matching the salary's payer, recipient, dates, and account is synthesized whenever the dividend
     * share is positive.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    IncomeId dividendIncomeId;

    /** Dividend type used when dividendIncomeId is omitted and a dividend stream is synthesized. */
    @NotNull
    @Builder.Default
    DividendType dividendType = DividendType.NON_ELIGIBLE;

    @NotEmpty
    @Builder.Default
    @Given
    List<@NotNull @DecimalMin("0") @DecimalMax("1") Rate> salaryShares = List.of();

    /** The shares between the listed ones a search also tries are its multiples; none: the listed ones alone. */
    @DecimalMin("0.0001")
    @DecimalMax("1")
    @Given
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Rate stepShare;

    public Optional<IncomeId> findDividendIncomeId() {
        return Optional.ofNullable(dividendIncomeId);
    }

    @Override
    public int size() {
        return salaryShares.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var plan = variant.plan();
        var salary = findIncome(plan, salaryIncomeId).orElse(null);
        if (salary == null) {
            return variant;
        }
        var dividend =
                dividendIncomeId != null ? findIncome(plan, dividendIncomeId).orElse(null) : null;
        Money salaryAnnual = annualFixedAmount(salary);
        Money dividendAnnual = dividend != null ? annualFixedAmount(dividend) : Money.ZERO;
        Money totalAnnual = salaryAnnual.plus(dividendAnnual);
        if (!totalAnnual.isPositive()) {
            return variant;
        }
        Rate salaryShare = share(choice);
        Money newSalaryAnnual = totalAnnual.times(salaryShare).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money newDividendAnnual = totalAnnual.minus(newSalaryAnnual);

        Money newSalaryPerPayment = perPayment(newSalaryAnnual, salary.getFrequency());
        Variant updated = variant.withIncome(
                salaryIncomeId,
                i -> i.toBuilder()
                        .amount(i.getAmount().withFixedValue(newSalaryPerPayment))
                        .build());

        if (dividend != null && dividendIncomeId != null) {
            Money newDividendPerPayment = perPayment(newDividendAnnual, dividend.getFrequency());
            return updated.withIncome(
                    dividendIncomeId,
                    i -> i.toBuilder()
                            .amount(i.getAmount().withFixedValue(newDividendPerPayment))
                            .build());
        }
        if (!newDividendAnnual.isPositive()) {
            return updated;
        }
        var payerId = salary.findPayerId().orElse(null);
        if (payerId == null) {
            return updated;
        }
        var synthesized = DividendIncome.builder()
                .id(uniqueDividendId(updated.plan(), salaryIncomeId))
                .name(salary.getName() != null ? salary.getName() + " (dividend)" : "Dividend")
                .personId(salary.getPersonId())
                .payerId(payerId)
                .dividendType(dividendType)
                .amount(salary.getAmount().withFixedValue(newDividendAnnual))
                .frequency(Frequency.YEARLY)
                .starts(salary.findStarts().orElse(null))
                .ends(salary.findEnds().orElse(null))
                .toAccountId(salary.findToAccountId().orElse(null))
                .build();
        var incomes = new ArrayList<>(updated.plan().getIncomes());
        incomes.add(synthesized);
        return updated.toBuilder().plan(updated.plan().withIncomes(incomes)).build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withSalaryShares(choice == 0 ? List.of() : List.of(share(choice)))
                .withStepShare(null);
    }

    @Override
    public Optional<BigDecimal> findStep() {
        return Optional.ofNullable(stepShare).map(Rate::value);
    }

    @Override
    public Optional<BigDecimal> position(ProjectionRequest plan, int choice) {
        if (choice > 0) {
            return Optional.of(share(choice).value());
        }
        var salary = findIncome(plan, salaryIncomeId).orElse(null);
        if (salary == null) {
            return Optional.empty();
        }
        var dividend =
                dividendIncomeId != null ? findIncome(plan, dividendIncomeId).orElse(null) : null;
        Money salaryAnnual = annualFixedAmount(salary);
        Money totalAnnual = salaryAnnual.plus(dividend != null ? annualFixedAmount(dividend) : Money.ZERO);
        if (!totalAnnual.isPositive()) {
            return Optional.empty();
        }
        return Optional.of(Rate.of(Ratio.of(salaryAnnual, totalAnnual)).value());
    }

    private Rate share(int choice) {
        return isStepped(choice)
                ? Rate.of(requireNonNull(stepShare).value().multiply(BigDecimal.valueOf(multiple(choice))))
                : salaryShares.get(choice - 1);
    }

    private static Optional<Income> findIncome(ProjectionRequest plan, IncomeId id) {
        return plan.getIncomes().stream().filter(i -> i.getId().equals(id)).findFirst();
    }

    private static Money annualFixedAmount(Income income) {
        return income.getAmount()
                .findValue()
                .map(v -> v.times(income.getFrequency().getPaymentsPerYear()))
                .orElse(Money.ZERO);
    }

    private static Money perPayment(Money annual, Frequency frequency) {
        int payments = frequency.getPaymentsPerYear();
        return payments == 1 ? annual : annual.times(Ratio.of(1, payments));
    }

    private static IncomeId uniqueDividendId(ProjectionRequest plan, IncomeId salaryId) {
        var existing = plan.getIncomes().stream().map(Income::getId).collect(java.util.stream.Collectors.toSet());
        var base = IncomeId.of(salaryId.value() + "-dividend");
        if (!existing.contains(base)) {
            return base;
        }
        int n = 2;
        while (true) {
            var candidate = IncomeId.of(salaryId.value() + "-dividend-" + n);
            if (!existing.contains(candidate)) {
                return candidate;
            }
            n++;
        }
    }
}
