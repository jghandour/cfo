package com.jagsits.financial.planning.household.income;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * CPP and OAS payments have no incomeId.
 *
 * @param personId whose income it is; for a salary owed at the death, the deceased's, paid to their estate (T4001, Death
 *     of an employee: the deceased employee's T4), the income and the tax withheld theirs (ITA s. 70(2), 153(1))
 * @param heirs a salary owed at the death's: the heirs in the plan its net passes to from the estate, in equal shares;
 *     none where the estate leaves the household for its heir outside the plan
 * @param deceasedId whose estate pays it on to its heir (a CPP death benefit, TaxCharacter.TRUST_OTHER_INCOME)
 * @param deductions the pay's share of the year's CPP and EI deducted, by what the return makes of them
 * @param employerContributions the employer's CPP and EI on the pay (and on the RRSP pays it carries): a cost to the
 *     employer, not income
 * @param deductionsBorne the employee's CPP and EI the employer remits on the pay without deducting them from it, less
 *     what the pay recovers of earlier pays' (CPP Act s. 21(4), EI Act s. 82(6)), as the payroll calculator gives them
 *     (its stub's employer cost): a cost to the employer, not income
 */
@With
@Builder(toBuilder = true)
public record IncomePayment(
        LocalDate date,
        @Nullable IncomeId incomeId,
        PersonId personId,
        List<PersonId> heirs,
        @Nullable PersonId deceasedId,
        Type type,
        Money gross,
        Money net,
        Money taxWithheld,
        TaxableAmounts deductions,
        Money employerContributions,
        @JsonIgnore Money deductionsBorne,
        AccountId toAccountId,
        @JsonIgnore TablesUsed tables,
        @JsonIgnore @Nullable Money annualWage,
        @JsonIgnore @Nullable Money claimGross) {

    public IncomePayment {
        requireNonNull(date);
        requireNonNull(personId);
        heirs = List.copyOf(heirs);
        requireNonNull(type);
        requireNonNull(gross);
        requireNonNull(net);
        requireNonNull(taxWithheld);
        requireNonNull(deductions);
        requireNonNull(employerContributions);
        requireNonNull(deductionsBorne);
        requireNonNull(toAccountId);
        requireNonNull(tables);
    }

    static IncomePaymentBuilder builder() {
        return new IncomePaymentBuilder()
                .heirs(List.of())
                .taxWithheld(Money.ZERO)
                .deductions(TaxableAmounts.NONE)
                .employerContributions(Money.ZERO)
                .deductionsBorne(Money.ZERO)
                .tables(TablesUsed.NONE);
    }

    public Optional<PersonId> findDeceasedId() {
        return Optional.ofNullable(deceasedId);
    }

    public Optional<IncomeId> findIncomeId() {
        return Optional.ofNullable(incomeId);
    }

    public IncomeId getIncomeId() {
        return findIncomeId().orElseThrow(() -> new IllegalStateException("A " + type + " payment has no income"));
    }

    @RequiredArgsConstructor
    public enum Type {
        SALARY(FlowOrigin.SCHEDULED, TaxCharacter.EMPLOYMENT),
        /** Taxed as a right or thing on the employee's final return (ITA s. 70(2)), so not again. */
        SALARY_OWED_AT_DEATH(FlowOrigin.SCHEDULED, TaxCharacter.NON_TAXABLE),
        ELIGIBLE_DIVIDEND(FlowOrigin.SCHEDULED, TaxCharacter.ELIGIBLE_DIVIDEND),
        NON_ELIGIBLE_DIVIDEND(FlowOrigin.SCHEDULED, TaxCharacter.NON_ELIGIBLE_DIVIDEND),
        CAPITAL_DIVIDEND(FlowOrigin.SCHEDULED, TaxCharacter.CAPITAL_DIVIDEND),
        OTHER(FlowOrigin.SCHEDULED, TaxCharacter.NON_TAXABLE),
        US_SOCIAL_SECURITY(FlowOrigin.SCHEDULED, TaxCharacter.US_SOCIAL_SECURITY),
        CPP(FlowOrigin.MANDATORY, TaxCharacter.CPP),
        CPP_SURVIVOR(FlowOrigin.MANDATORY, TaxCharacter.CPP_SURVIVOR),
        CPP_POST_RETIREMENT(FlowOrigin.MANDATORY, TaxCharacter.CPP_POST_RETIREMENT),
        /** Earned income too (ITA s. 146(1) "earned income" (b.1)). */
        CPP_DISABILITY(FlowOrigin.MANDATORY, TaxCharacter.CPP_DISABILITY),
        CPP_POST_RETIREMENT_DISABILITY(FlowOrigin.MANDATORY, TaxCharacter.CPP_DISABILITY),
        CPP_CHILD(FlowOrigin.MANDATORY, TaxCharacter.CPP_CHILD_BENEFIT),
        /** As the deceased's estate pays it on to its heir (TaxCharacter.TRUST_OTHER_INCOME). */
        CPP_DEATH_BENEFIT(FlowOrigin.MANDATORY, TaxCharacter.TRUST_OTHER_INCOME),
        OAS(FlowOrigin.MANDATORY, TaxCharacter.OAS),
        /** The GIS and the Allowance paid before the projection's start, as the plan gives them (T4A(OAS) box 21). */
        NET_FEDERAL_SUPPLEMENTS(FlowOrigin.MANDATORY, TaxCharacter.NET_FEDERAL_SUPPLEMENTS);

        private final FlowOrigin origin;
        private final TaxCharacter character;

        public FlowOrigin origin() {
            return origin;
        }

        public TaxCharacter character() {
            return character;
        }
    }
}
