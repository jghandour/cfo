package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomePayment;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;

/**
 * Each income payment's net is deposited into its account, and what plan corporations pay through incomes is their
 * payment, a dividend's flow naming its payer. A salary owed at the death is paid to the estate, which passes it on to
 * its heirs in the plan in equal shares (none where it leaves the household): the income and the tax withheld stay the
 * deceased's. The CPP and EI an employer paid for an employee and could no longer recover is their employment income,
 * with the pay the payroll calculator gives it with.
 *
 * @param deaths each person's day of death
 */
@Builder(toBuilder = true)
record IncomeFlows(List<Income> incomes, List<IncomeYear> years, Function<PersonId, LocalDate> deaths)
        implements FlowContributor {

    IncomeFlows {
        incomes = List.copyOf(incomes);
        years = List.copyOf(years);
        requireNonNull(deaths);
    }

    @Override
    public void addTo(PlanFlows flows) {
        var dividendPayers = dividendPayers(incomes);
        years.forEach(y -> y.payments().forEach(p -> {
            if (p.type() != IncomePayment.Type.SALARY_OWED_AT_DEATH) {
                flows.add(income(p, p.personId(), p.net(), p.gross(), p.taxWithheld(), p.deductions())
                        .payerId(p.incomeId() == null ? null : dividendPayers.get(p.incomeId()))
                        .build());
                return;
            }
            var heirs = p.heirs();
            if (heirs.isEmpty() && Year.from(p.date()).equals(Year.from(deaths.apply(p.personId())))) {
                // The estate keeps the net, but the deceased's final return claims what was withheld and deducted
                // (T4011, line 43700): booked to them, no money reaching the household. A later year's is on a
                // return reworked, whose balance is the estate's.
                flows.add(income(p, p.personId(), Money.ZERO, Money.ZERO, p.taxWithheld(), p.deductions())
                        .build());
                return;
            }
            Money net = Money.ZERO;
            Money gross = Money.ZERO;
            Money withheld = Money.ZERO;
            for (int i = 0; i < heirs.size(); i++) {
                boolean last = i == heirs.size() - 1;
                Money netShare = last
                        ? p.net().minus(net)
                        : p.net().dividedBy(heirs.size()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                Money grossShare = last
                        ? p.gross().minus(gross)
                        : p.gross().dividedBy(heirs.size()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                Money withheldShare = last
                        ? p.taxWithheld().minus(withheld)
                        : p.taxWithheld().dividedBy(heirs.size()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                net = net.plus(netShare);
                gross = gross.plus(grossShare);
                withheld = withheld.plus(withheldShare);
                // The deductions are the deceased's, claimed once.
                flows.add(income(
                                p,
                                heirs.get(i),
                                netShare,
                                grossShare,
                                withheldShare,
                                i == 0 ? p.deductions() : TaxableAmounts.NONE)
                        .build());
            }
        }));
        // What an employer paid of the employee's CPP and EI and could no longer recover: employment income with the
        // pay it's given with (ITA s. 6(1)(a), T4 box 14), no money moving.
        years.forEach(y -> y.lapsedBenefits()
                .forEach(b -> flows.add(HouseholdFlow.TaxableBenefit.builder()
                        .date(b.date())
                        .amount(b.amount())
                        .personId(b.employeeId())
                        .employee(true)
                        .payerId(b.payerId())
                        .incomeId(b.incomeId())
                        .build())));
        CorporateFlowsFromIncomes.of(incomes, years).forEach(flows::add);
    }

    /**
     * The year's payments before the projection's start: each its earner's, as booked, a plan corporation's dividend
     * naming its payer as one from the start does.
     */
    static List<HouseholdFlow.Income> paidBeforeStart(List<Income> incomes, IncomeYear year) {
        if (year.paidBeforeStart().isEmpty()) {
            return List.of();
        }
        var dividendPayers = dividendPayers(incomes);
        return year.paidBeforeStart().stream()
                .map(p -> income(p, p.personId(), p.net(), p.gross(), p.taxWithheld(), p.deductions())
                        .payerId(p.incomeId() == null ? null : dividendPayers.get(p.incomeId()))
                        .build())
                .toList();
    }

    private static Map<IncomeId, CorporationId> dividendPayers(List<Income> incomes) {
        var dividendPayers = new HashMap<IncomeId, CorporationId>();
        incomes.forEach(i -> i.findPayerId()
                .filter(_ -> i.getType() == Income.Type.DIVIDEND)
                .ifPresent(payer -> dividendPayers.put(i.getId(), payer)));
        return dividendPayers;
    }

    private static HouseholdFlow.Income.IncomeBuilder income(
            IncomePayment p, PersonId receivedBy, Money net, Money gross, Money withheld, TaxableAmounts deductions) {
        return HouseholdFlow.Income.builder()
                .date(p.date())
                .amount(net)
                .toAccountId(p.toAccountId())
                .personId(receivedBy)
                .earnerId(receivedBy.equals(p.personId()) ? null : p.personId())
                .incomeId(p.incomeId())
                .deceasedId(p.deceasedId())
                .gross(gross)
                .withheld(withheld)
                .deductions(deductions)
                .origin(p.type().origin())
                .character(p.type().character())
                .tables(p.tables());
    }
}
