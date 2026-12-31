package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.loan.SpousalLoan;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.property.Property;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

public interface PlanInputSummarizer {

    PlanInputSummary summarize(PlanInputSummaryRequest request);

    /** Opening and start-year totals of a plan's inputs, without running a projection. */
    @With
    @Builder(toBuilder = true)
    record PlanInputSummary(
            Incomes incomes,
            Accounts accounts,
            Debts debts,
            Properties properties,
            Insurance insurance,
            List<Warning> warnings)
            implements Warned<PlanInputSummary> {

        @Override
        public PlanInputSummary withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static PlanInputSummaryBuilder builder() {
            return new PlanInputSummaryBuilder().warnings(List.of());
        }

        public PlanInputSummary {
            requireNonNull(incomes);
            requireNonNull(accounts);
            requireNonNull(debts);
            requireNonNull(properties);
            requireNonNull(insurance);
            warnings = List.copyOf(warnings);
        }

        @With
        @Builder(toBuilder = true)
        public record Incomes(
                @Planner Money annualTotal,
                @Planner Money oneTimeTotal,
                @Planner Map<PersonId, Money> annualByPerson) {

            public Incomes {
                requireNonNull(annualTotal);
                requireNonNull(oneTimeTotal);
                annualByPerson = unmodifiableMap(new LinkedHashMap<>(annualByPerson));
            }
        }

        @With
        @Builder(toBuilder = true)
        public record Accounts(
                @Planner Money total,
                @Planner Money cash,
                @Planner Money registered,
                @Planner Money nonRegistered,
                Map<AccountId, AccountBreakdown> byAccount,
                Map<AccountId, AccountBreakdown> corporateByAccount) {

            public Accounts {
                requireNonNull(total);
                requireNonNull(cash);
                requireNonNull(registered);
                requireNonNull(nonRegistered);
                byAccount = byAccount == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(byAccount));
                corporateByAccount = corporateByAccount == null
                        ? Map.of()
                        : unmodifiableMap(new LinkedHashMap<>(corporateByAccount));
            }
        }

        /** Opening balance breakdown of a single account (household or corporate), with zero UI arithmetic. */
        @With
        @Builder(toBuilder = true)
        public record AccountBreakdown(
                @Planner Money total,
                @Planner Money cash,
                @Planner Money invested,
                @Planner Rate cashShare,
                boolean hasCash) {

            public AccountBreakdown {
                requireNonNull(total);
                requireNonNull(cash);
                requireNonNull(invested);
                requireNonNull(cashShare);
            }
        }

        @With
        @Builder(toBuilder = true)
        public record Debts(
                @Planner Money total,
                @Planner Money deductible,
                @Planner Money nonDeductible,
                @Planner Money spousalLoans) {

            public Debts {
                requireNonNull(total);
                requireNonNull(deductible);
                requireNonNull(nonDeductible);
                requireNonNull(spousalLoans);
            }
        }

        @With
        @Builder(toBuilder = true)
        public record Properties(@Planner Money total) {

            public Properties {
                requireNonNull(total);
            }
        }

        @With
        @Builder(toBuilder = true)
        public record Insurance(@Planner Money deathBenefitTotal) {

            public Insurance {
                requireNonNull(deathBenefitTotal);
            }
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class PlanInputSummaryRequest {

        @Builder.Default
        List<Income> incomes = List.of();

        @Builder.Default
        List<Account> accounts = List.of();

        @Builder.Default
        List<Account> corporateAccounts = List.of();

        @Builder.Default
        List<Debt> debts = List.of();

        @Builder.Default
        List<SpousalLoan> spousalLoans = List.of();

        @Builder.Default
        List<Property> properties = List.of();

        @Builder.Default
        List<LifeInsurancePolicy> lifeInsurance = List.of();
    }
}
