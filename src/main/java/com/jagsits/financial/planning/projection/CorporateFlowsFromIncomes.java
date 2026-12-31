package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomePayment;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class CorporateFlowsFromIncomes {

    private CorporateFlowsFromIncomes() {}

    static List<CorporateFlow.Scheduled> of(List<Income> incomes, List<IncomeYear> incomeYears) {
        var payers = new HashMap<IncomeId, CorporationId>();
        var designatedEligible = new HashSet<IncomeId>();
        var designatedCapital = new HashSet<IncomeId>();
        incomes.forEach(i -> i.employment(incomes).findPayerId().ifPresent(payer -> {
            payers.put(i.getId(), payer);
            i.findDividendType().ifPresent(t -> {
                if (t == DividendType.ELIGIBLE) {
                    designatedEligible.add(i.getId());
                } else if (t == DividendType.CAPITAL) {
                    designatedCapital.add(i.getId());
                }
            });
        }));
        var flows = new ArrayList<CorporateFlow.Scheduled>();
        for (var year : incomeYears) {
            // The start year's dividends before the plan's start are its payer's year's too (its return takes the
            // taxable dividends paid in the year, ITA s. 129(1), and the year's eligible and capital dividends, s.
            // 89(1), 83(2)): the payer books them to its return alone, its opening holding the cash they took.
            // Its salaries paid before the start are its wages of the year likewise (s. 9; its T2 the calendar
            // year's, s. 249(1)), with the employer CPP and EI the payroll calculator worked on them.
            for (var p : year.paidBeforeStart()) {
                var payer = p.incomeId() == null ? null : payers.get(p.incomeId());
                if (payer != null && p.type().character().findDividendType().isPresent()) {
                    flows.add(dividend(p, payer, designatedEligible, designatedCapital));
                } else if (payer != null && p.type() == IncomePayment.Type.SALARY) {
                    flows.add(payroll(
                            p, p.gross().plus(p.employerContributions()).plus(p.deductionsBorne()), payer, false));
                }
            }
            for (var p : year.payments()) {
                var payer = p.incomeId() == null ? null : payers.get(p.incomeId());
                if (payer == null) {
                    continue;
                }
                switch (p.type()) {
                    case SALARY ->
                        flows.add(payroll(
                                p, p.gross().plus(p.employerContributions()).plus(p.deductionsBorne()), payer, false));
                    // Paid after the death, to the estate's heir: in the year of death employer CPP and any borne
                    // deductions are remitted too; in a later year they are zero.
                    case SALARY_OWED_AT_DEATH ->
                        flows.add(payroll(
                                p, p.gross().plus(p.employerContributions()).plus(p.deductionsBorne()), payer, true));
                    case ELIGIBLE_DIVIDEND, CAPITAL_DIVIDEND, NON_ELIGIBLE_DIVIDEND ->
                        flows.add(dividend(p, payer, designatedEligible, designatedCapital));
                    case OTHER,
                            US_SOCIAL_SECURITY,
                            CPP,
                            CPP_SURVIVOR,
                            CPP_POST_RETIREMENT,
                            CPP_DISABILITY,
                            CPP_POST_RETIREMENT_DISABILITY,
                            CPP_CHILD,
                            CPP_DEATH_BENEFIT,
                            OAS,
                            NET_FEDERAL_SUPPLEMENTS -> {}
                }
            }
        }
        return flows;
    }

    private static CorporateFlow.Payroll payroll(
            IncomePayment p, Money amount, CorporationId payer, boolean owedAtDeath) {
        return CorporateFlow.Payroll.builder()
                .date(p.date())
                .amount(amount)
                .gross(p.gross())
                .remitted(amount.minus(p.net()))
                .corporationId(payer)
                .incomeId(p.incomeId())
                .personId(p.personId())
                .owedAtDeath(owedAtDeath)
                .tables(p.tables())
                .annualWage(p.annualWage())
                .claimGross(p.claimGross())
                .build();
    }

    /** An eligible or capital dividend's part its payer elects to pay as non-eligible is non-eligible (PaidIncomes). */
    private static CorporateFlow.Dividend dividend(
            IncomePayment p, CorporationId payer, Set<IncomeId> designatedEligible, Set<IncomeId> designatedCapital) {
        var type = p.type().character().getDividendType();
        boolean retyped = type == DividendType.NON_ELIGIBLE;
        return dividend(
                p,
                payer,
                type,
                retyped && designatedEligible.contains(p.incomeId()),
                retyped && designatedCapital.contains(p.incomeId()));
    }

    private static CorporateFlow.Dividend dividend(
            IncomePayment p, CorporationId payer, DividendType type, boolean elected, boolean separate) {
        return CorporateFlow.Dividend.builder()
                .date(p.date())
                .amount(p.gross())
                .corporationId(payer)
                .type(type)
                .holderId(p.personId())
                .incomeId(p.incomeId())
                .elected(elected)
                .separate(separate)
                .origin(FlowOrigin.SCHEDULED)
                .build();
    }
}
