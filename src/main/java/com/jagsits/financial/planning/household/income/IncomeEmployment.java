package com.jagsits.financial.planning.household.income;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * An income's employment, resolved once from the plan: whose payroll it's on and the pays it's paid with. A bonus's
 * payer, frequency, province of employment and EI exemption are its salary's, whose employer pays it with its pays
 * (Income Tax Regulations s. 103(1), (2)). Not the payroll calculator's {@code Employment}, an employee's year with one
 * employer.
 *
 * @param payerId the plan corporation that pays it; null where it's paid from outside the plan
 * @param frequency its pays' frequency
 * @param provinceOfEmployment where its earner reports for work; null where they're withheld on where they live
 * @param bonusToId the salary a bonus is paid with; null for any other income
 * @param daysInPayPeriod a one-time salary's days of the period it's paid for (CPP Regulations s. 5(5)(c)); null for
 *     the others
 */
@Builder(toBuilder = true)
record IncomeEmployment(
        Employer employer,
        @Nullable CorporationId payerId,
        Frequency frequency,
        @Nullable Province provinceOfEmployment,
        boolean eiExempt,
        boolean deemedAtArmsLength,
        @Nullable IncomeId bonusToId,
        @Nullable Integer daysInPayPeriod) {

    IncomeEmployment {
        requireNonNull(employer);
        requireNonNull(frequency);
    }

    /** Each income's, by the income, in the plan's order. */
    static Map<IncomeId, IncomeEmployment> of(List<Income> incomes, Set<AccountId> rrspAccounts) {
        var each = new LinkedHashMap<IncomeId, IncomeEmployment>();
        for (var income : incomes) {
            var employment = income.employment(incomes);
            each.put(
                    income.getId(),
                    IncomeEmployment.builder()
                            .employer(employer(employment, incomes, rrspAccounts))
                            .payerId(employment.findPayerId().orElse(null))
                            .frequency(employment.getFrequency())
                            .provinceOfEmployment(
                                    employment.findProvinceOfEmployment().orElse(null))
                            .eiExempt(employment.eiExempt())
                            .deemedAtArmsLength(employment.deemedAtArmsLength())
                            .bonusToId(income.findBonusToId().orElse(null))
                            .daysInPayPeriod(income.findDaysInPayPeriod().orElse(null))
                            .build());
        }
        return each;
    }

    /**
     * A salary paid into an RRSP from outside the plan is taken as paid by the employer of the person's first other
     * salary from outside it, with whose pays it's deducted.
     */
    private static Employer employer(Income salary, List<Income> incomes, Set<AccountId> rrspAccounts) {
        var payer = salary.findPayerId();
        if (payer.isPresent()) {
            return Employer.builder().corporationId(payer.get()).build();
        }
        var paidBy = salary;
        if (rrspAccounts.contains(salary.getToAccountId())) {
            paidBy = incomes.stream()
                    .filter(i -> i.getPersonId().equals(salary.getPersonId())
                            && i.findPayerId().isEmpty()
                            && i.paymentType() == IncomePayment.Type.SALARY
                            && i.findBonusToId().isEmpty()
                            && !rrspAccounts.contains(i.getToAccountId()))
                    .findFirst()
                    .orElse(salary);
        }
        return Employer.builder().incomeId(paidBy.getId()).build();
    }

    Optional<CorporationId> findPayerId() {
        return Optional.ofNullable(payerId);
    }

    Optional<Province> findProvinceOfEmployment() {
        return Optional.ofNullable(provinceOfEmployment);
    }

    Optional<IncomeId> findBonusToId() {
        return Optional.ofNullable(bonusToId);
    }

    IncomeId getBonusToId() {
        return findBonusToId().orElseThrow(() -> new IllegalStateException("Not a bonus"));
    }

    boolean isBonus() {
        return bonusToId != null;
    }

    Optional<Integer> findDaysInPayPeriod() {
        return Optional.ofNullable(daysInPayPeriod);
    }

    /** A one-time salary's, which it requires (SalaryIncome). */
    int getDaysInPayPeriod() {
        return findDaysInPayPeriod().orElseThrow(() -> new IllegalStateException("Not a one-time salary"));
    }
}
