package com.jagsits.financial.planning.household.income;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.payroll.PayrollCalculator;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.personal.benefit.cpp.CppEstimateRequest;
import com.jagsits.financial.personal.benefit.oas.OasOneStartResponse;
import com.jagsits.financial.personal.tax.TaxpayerIncome;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

public interface IncomeProjector {

    List<LifeEvent> pensionStarts(Timeline timeline, LifeEvents known);

    List<IncomeYear> project(IncomePlan plan);

    /**
     * The plan's facts the incomes' projection reads.
     *
     * @param cppSharing CPP sharing: CPP Act s. 65.1
     * @param rrspAccounts salary paid into one of these (an employer's group RRSP contributions) is deposited whole
     * @param groupRrspAccounts salary paid into one of these can't be withdrawn before retiring, so it isn't insurable
     *     for EI (T4130: a non-cash benefit), though CPP applies
     * @param employeeBenefits year → person → the corporation giving them → taxable benefits it gives them as their
     *     employer (non-cash): pensionable for CPP, not insurable; given with its pays in a year it pays them a salary
     * @param paidCaps incomeId → payment date → the most its payer could pay of it, gross (a plan corporation short of
     *     it); a payment not listed is paid whole. A salary not paid is owed and asked again (with the next pay, then
     *     each December 31): an attempt not listed asks all that's owed
     * @param nonEligibleShares incomeId → payment date → the share of an eligible or capital dividend paid as
     *     non-eligible, of what it asked: past its payer's GRIP or CDA, as the payer elects (ITA s. 185.1(2), 184(3));
     *     capped, an eligible dividend's that share of what's paid, a capital dividend's what's paid past the rest
     * @param cppPensions personId → their CPP request as the plan has it, which this completes with what it works out
     *     (the salaries an earnings record adds, the earnings after the pension starts, the survivor's own pension)
     * @param excludedEmployment whose employment by a plan corporation EI Act s. 5(2)(b) or (i) excludes from insurable
     *     employment on a day, from the corporations' holdings and the plan's relationships
     */
    @Builder(toBuilder = true)
    record IncomePlan(
            List<Income> incomes,
            AccountId cashFlowAccountId,
            Market market,
            Timeline timeline,
            LifeEvents events,
            boolean cppSharing,
            Set<AccountId> rrspAccounts,
            Set<AccountId> groupRrspAccounts,
            Map<Year, Map<PersonId, Map<CorporationId, Money>>> employeeBenefits,
            Map<IncomeId, Map<LocalDate, Money>> paidCaps,
            Map<IncomeId, Map<LocalDate, Ratio>> nonEligibleShares,
            Map<PersonId, CppEstimateRequest> cppPensions,
            Map<PersonId, OasOneStartResponse> oasPensions,
            ExcludedEmployment excludedEmployment,
            Map<Year, Map<PersonId, Money>> selfEmploymentIncome) {

        public IncomePlan {
            incomes = List.copyOf(incomes);
            requireNonNull(cashFlowAccountId);
            requireNonNull(market);
            requireNonNull(timeline);
            requireNonNull(events);
            rrspAccounts = Set.copyOf(rrspAccounts);
            groupRrspAccounts = Set.copyOf(groupRrspAccounts);
            employeeBenefits = unmodifiableMap(new LinkedHashMap<>(employeeBenefits));
            paidCaps = unmodifiableMap(new LinkedHashMap<>(paidCaps));
            nonEligibleShares = unmodifiableMap(new LinkedHashMap<>(nonEligibleShares));
            cppPensions = unmodifiableMap(new LinkedHashMap<>(cppPensions));
            oasPensions = unmodifiableMap(new LinkedHashMap<>(oasPensions));
            requireNonNull(excludedEmployment);
            selfEmploymentIncome = selfEmploymentIncome == null
                    ? Map.of()
                    : unmodifiableMap(new LinkedHashMap<>(selfEmploymentIncome));
        }

        public static IncomePlanBuilder builder() {
            return new IncomePlanBuilder().selfEmploymentIncome(Map.of());
        }
    }

    /**
     * Whether the employment of a person by a plan corporation is excluded from insurable employment on a day (EI Act
     * s. 5(2)): by (b), the person controlling more than 40% of its voting shares, or by (i), not at arm's length, the
     * corporation related to the person as the Income Tax Act has it (s. 5(3)(a); ITA s. 251(1)(a), (2)(b)) unless
     * they're {@code deemedAtArmsLength}, the Minister satisfied (s. 5(3)(b)). The projection answers it from the plan's
     * holdings and relationships; a payer outside the plan is never asked.
     */
    @FunctionalInterface
    public interface ExcludedEmployment {

        ExcludedEmployment NONE = (_, _, _, _) -> false;

        boolean excluded(PersonId person, CorporationId corporation, LocalDate day, boolean deemedAtArmsLength);
    }

    /**
     * A year of the household's income: its payments, and what the return and the corporations read of them.
     *
     * @param paidBeforeStart the start year's payments before the projection start (its pays, pensions, the incomes
     *     from outside the plan and the plan corporations' dividends), with what was deducted and withheld from them:
     *     paid before it, so no money moves, but on the year's return as its slips have them
     * @param income incomeId → gross paid in the year (from the projection start)
     * @param checked what the year's checks read that pays nothing (an OAS residence test failed, no post-retirement
     *     benefit)
     * @param payrolls each plan corporation's year of payroll of the salaries it pays, from January, which its own side
     *     completes with how it remits and its payroll tax's facts
     * @param deathBenefits by the year's deceased, the CPP death benefit paid to their estate the month after the
     *     death (CPP Act s. 71(1)), its income (ITA s. 56(1)(a.1))
     * @param cppRequests each person's CPP request as the projection asked it (the same each year): the page's request
     *     from the plan takes its source
     * @param t4s each employee's T4 from each employer in the year
     * @param lapsedBenefits the employees' CPP and EI their employers paid and could no longer recover, as the payroll
     *     calculator gives them: a benefit each employee has with the pay it's given with (ITA s. 6(1)(a), T4 box 14)
     * @param yearBeforeAmended by employee, what the year's pays recovering the year before's EI premiums not deducted
     *     change of that year's return; none where none was recovered, or the year before is before the plan
     */
    @With
    @Builder(toBuilder = true)
    record IncomeYear(
            Year year,
            List<IncomePayment> payments,
            @JsonIgnore List<IncomePayment> paidBeforeStart,
            Map<IncomeId, Money> income,
            Money totalIncome,
            Map<PersonId, PersonIncome> byPerson,
            @JsonIgnore TablesUsed checked,
            @JsonIgnore Map<CorporationId, PayrollRequest> payrolls,
            @JsonIgnore Map<PersonId, EstateDeathBenefit> deathBenefits,
            @JsonIgnore Map<PersonId, CppEstimateRequest> cppRequests,
            @JsonIgnore List<EmployeeT4> t4s,
            @JsonIgnore List<LapsedBenefit> lapsedBenefits,
            @JsonIgnore Map<PersonId, YearBeforeAmended> yearBeforeAmended,
            @JsonIgnore Map<PersonId, TaxpayerIncome.SelfEmployedCpp> selfEmployedCpp,
            @JsonIgnore Map<PersonId, YearMonth> cppElectedToStop,
            @JsonIgnore Map<PersonId, YearMonth> cppRetirementPensionFirstPayment) {

        public IncomeYear {
            requireNonNull(year);
            payments = List.copyOf(payments);
            paidBeforeStart = List.copyOf(paidBeforeStart);
            income = unmodifiableMap(new LinkedHashMap<>(income));
            requireNonNull(totalIncome);
            byPerson = unmodifiableMap(new LinkedHashMap<>(byPerson));
            requireNonNull(checked);
            payrolls = unmodifiableMap(new LinkedHashMap<>(payrolls));
            deathBenefits = unmodifiableMap(new LinkedHashMap<>(deathBenefits));
            cppRequests = Map.copyOf(cppRequests);
            t4s = List.copyOf(t4s);
            lapsedBenefits = List.copyOf(lapsedBenefits);
            yearBeforeAmended = unmodifiableMap(new LinkedHashMap<>(yearBeforeAmended));
            selfEmployedCpp =
                    selfEmployedCpp == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(selfEmployedCpp));
            cppElectedToStop =
                    cppElectedToStop == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(cppElectedToStop));
            cppRetirementPensionFirstPayment = cppRetirementPensionFirstPayment == null
                    ? Map.of()
                    : unmodifiableMap(new LinkedHashMap<>(cppRetirementPensionFirstPayment));
        }

        public static IncomeYearBuilder builder() {
            return new IncomeYearBuilder()
                    .paidBeforeStart(List.of())
                    .lapsedBenefits(List.of())
                    .yearBeforeAmended(Map.of())
                    .selfEmployedCpp(Map.of())
                    .cppElectedToStop(Map.of())
                    .cppRetirementPensionFirstPayment(Map.of());
        }
    }

    /**
     * What a year's pays recovering an employee's EI premiums the year before's pays didn't deduct (EI Act s. 82(6))
     * change of the year before's return: its T4s' box 18 amended by them (T4001), the return's line 31200 (ITA s.
     * 118.7(a)) and its line 45000, the premiums refunded (EI Act s. 96(4), (5): of the amounts deducted on account of
     * that year's premiums), each as amended less as filed.
     *
     * @param year the year before, whose return they change
     */
    @Builder(toBuilder = true)
    record YearBeforeAmended(Year year, Money eiPremiums, Money eiOverpayment) {

        public YearBeforeAmended {
            requireNonNull(year);
            requireNonNull(eiPremiums);
            requireNonNull(eiOverpayment);
        }
    }

    /**
     * An employee's CPP and EI an employer paid for them and could no longer recover (CPP Act s. 21(4), EI Act s.
     * 82(6)): a benefit with the pay it's given with (ITA s. 6(1)(a)), the payroll calculator's.
     *
     * @param date the pay's date
     * @param payerId the plan corporation that employs them; none: an employer outside the plan
     */
    @Builder(toBuilder = true)
    record LapsedBenefit(
            LocalDate date,
            PersonId employeeId,
            @Nullable CorporationId payerId,
            @Nullable IncomeId incomeId,
            Money amount) {

        public LapsedBenefit {
            requireNonNull(date);
            requireNonNull(employeeId);
            requireNonNull(amount);
        }
    }

    /**
     * An employee's T4 from an employer for the year, as the payroll calculator fills it from the pays (RC4120), from
     * January.
     *
     * @param payerId the plan corporation that employs them; none: an employer outside the plan
     * @param incomeIds the employer's incomes of the employee: their salaries
     * @param eiPremiumsNotDeducted the EI premiums the year's pays required but couldn't deduct and none of them
     *     recovered, beside box 18 (the payroll calculator's): the employee's line 31200 all the same (ITA s. 118.7(a))
     */
    @Builder(toBuilder = true)
    record EmployeeT4(
            PersonId employeeId,
            @Nullable CorporationId payerId,
            List<IncomeId> incomeIds,
            PayrollCalculator.T4Slip slip,

            @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "82(6)", name = "Premium not deducted")
            Money eiPremiumsNotDeducted) {

        public EmployeeT4 {
            requireNonNull(employeeId);
            incomeIds = List.copyOf(incomeIds);
            requireNonNull(slip);
            requireNonNull(eiPremiumsNotDeducted);
        }
    }

    /**
     * A CPP death benefit as the estate receives it and, the plan's estate passing on what it receives as it receives it
     * (docs/model/estates.md), pays it on in its year to the household's heirs.
     *
     * @param paidTo by the heir, what the estate pays them of it (ITA s. 104(6)(b), (13)(a)); empty where no heir in
     *     the plan takes it and the estate keeps it
     */
    @Builder(toBuilder = true)
    record EstateDeathBenefit(Money amount, Map<PersonId, Money> paidTo) {

        public EstateDeathBenefit {
            requireNonNull(amount);
            paidTo = unmodifiableMap(new LinkedHashMap<>(paidTo));
        }

        /** What the estate keeps of it. */
        public Money kept() {
            return amount.minus(paidTo.values().stream().collect(Money.summing()));
        }
    }
}
