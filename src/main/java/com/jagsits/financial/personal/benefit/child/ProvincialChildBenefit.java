package com.jagsits.financial.personal.benefit.child;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.Child;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import lombok.Builder;

/**
 * One province's child benefit, paid with the Canada child benefit on the same family net income. Another province is
 * another implementation, a bean of the province's own config; the calculator picks by the family's province.
 */
interface ProvincialChildBenefit {

    Province province();

    TablesUsed tablesUsed(Year benefitYear);

    WorkingMoney annual(Year benefitYear, FamilyMonth family, InflationIndex inflation);

    /**
     * Whether a benefit year whose months total {@code total} is paid, where a province's Act sets one too small to
     * pay.
     */
    default boolean paysYearOf(Year benefitYear, WorkingMoney total) {
        return true;
    }

    /**
     * Of what was paid of the benefit for a benefit year's months in excess of what is now determined ({@code excess};
     * negative where less was paid), what the recipient repays: the province's own rule.
     */
    Money repayable(Year benefitYear, Money excess);

    /**
     * The month's family: its income, the children as the request gives them (each province counts its own), and how
     * many the Canada child benefit is paid for.
     *
     * @param resident the recipient isn't a non-resident of Canada at the month's first instant
     */
    @Builder(toBuilder = true)
    record FamilyMonth(
            YearMonth month,
            Money familyNetIncome,
            List<Child> children,
            int federalChildren,
            boolean resident,
            int youngChildUnderAge,
            int eligibleChildUnderAge,
            int deemedMonthsAfterDeath) {
        public FamilyMonth {
            requireNonNull(month);
            requireNonNull(familyNetIncome);
            children = List.copyOf(children);
        }
    }
}
