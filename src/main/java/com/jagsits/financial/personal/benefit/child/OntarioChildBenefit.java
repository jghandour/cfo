package com.jagsits.financial.personal.benefit.child;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/** Taxation Act, 2007, s. 104(5). */
@RequiredArgsConstructor
final class OntarioChildBenefit implements ProvincialChildBenefit {

    private final IndexedByYear<OntarioChildBenefitTables> tables;

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed(Year benefitYear) {
        return tables.used(benefitYear);
    }

    /**
     * s. 104(4): paid to one who is an eligible individual at the beginning of the month and entitled to the Canada
     * child benefit for it (para. 1) and resident in Ontario on its first day (para. 2: the request's province, and not
     * a non-resident of Canada then); where they are a shared-custody parent of any of the children for the month, s.
     * 104(5.1): (A + B)/2, B as though they weren't the eligible individual of those (s. 104(1) "eligible individual").
     * The month's income is the federal benefits' after a change of cohabiting status too: s. 104(2) applies ITA s.
     * 122.62(5) to (8).
     */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "104", name = "Ontario child benefit")
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "104(2)", name = "Application of Federal Act")
    public WorkingMoney annual(Year benefitYear, FamilyMonth family, InflationIndex inflation) {
        if (family.federalChildren() == 0 || !family.resident()) {
            return WorkingMoney.ZERO;
        }
        var ocb = tables.forYear(benefitYear, inflation).getOntarioChildBenefit();
        var children =
                onTheFirstDay(family, tables.published().forYear(benefitYear).getDeathsDeemedAfter());
        long others = children.stream().filter(c -> !c.shared()).count();
        WorkingMoney a = amount(ocb, children.size(), family.familyNetIncome());
        if (others == children.size()) {
            return a;
        }
        return a.plus(amount(ocb, others, family.familyNetIncome())).dividedBy(2);
    }

    /** s. 104(5): (A × B) − C, nil where negative; unrounded. */
    private static WorkingMoney amount(OntarioChildBenefitTables.Ocb ocb, long children, Money income) {
        return ocb.getMaximum()
                .times(children)
                .toWorking()
                .minus(income.minus(ocb.getThreshold())
                        .atLeastZero()
                        .toWorking()
                        .times(ocb.getReductionRate()))
                .atLeastZero();
    }

    /** s. 104(6.2). */
    @Override
    public boolean paysYearOf(Year benefitYear, WorkingMoney total) {
        return !total.isLessThan(
                tables.published().forYear(benefitYear).getSmallestYear().toWorking());
    }

    /** s. 104(9): none where the total repayable for a year from July "is not more than $2"; a shortfall is paid. */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "104(8)", name = "Repayment of Ontario child benefit")
    public Money repayable(Year benefitYear, Money excess) {
        Money threshold = tables.published().forYear(benefitYear).getRepaymentThreshold();
        return excess.isPositive() && !excess.isGreaterThan(threshold) ? Money.ZERO : excess;
    }

    /**
     * B: the qualified dependants the individual is the eligible individual of "on the first day of the month", read
     * at its first instant, as the federal Act's "at the beginning of the month" (s. 1(6): a doubt resolved
     * consistently with similar provisions of the Federal Act; a count needs one instant): not one born during the 1st,
     * nor one 18 from it (Interpretation Act s. 30); and one ITA s. 122.62(9) and (10) deem so after its death (s.
     * 104(2.1)), whom no one resides with, so no one's shared-custody parent of it (s. 104(1)). s. 104(1) takes the
     * qualified dependant and, but for its wording of shared custody, the eligible individual from the federal Act, so
     * the count is the federal benefit's.
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "104(2.1)", name = "Same")
    private static List<ChildInMonth> onTheFirstDay(FamilyMonth family, LocalDate deathsDeemedAfter) {
        return family.children().stream()
                .map(child -> ChildInMonth.inMonth(
                        child,
                        family.month(),
                        deathsDeemedAfter,
                        family.youngChildUnderAge(),
                        family.eligibleChildUnderAge(),
                        family.deemedMonthsAfterDeath()))
                .flatMap(Optional::stream)
                .toList();
    }
}
