package com.jagsits.financial.personal.benefit.child;

import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest.Child;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/** The federal tables' dates of the rules for a child's death are the same in every year's: the latest's are read. */
@RequiredArgsConstructor
final class DefaultChildBenefitRules implements ChildBenefitRules {

    private final ByYear<CanadaChildBenefitTables> canada;

    @Override
    public MonthPeriod qualifiedDependantMonths(LocalDate birthDate) {
        return qualifiedDependantMonths(birthDate, null)
                .orElseThrow(() -> new IllegalStateException("A living child is a qualified dependant"));
    }

    /** Looked for to the 18th birthday's month, the last a child, alive or deemed, can be under 18 at the beginning of. */
    @Override
    public Optional<MonthPeriod> qualifiedDependantMonths(LocalDate birthDate, @Nullable LocalDate died) {
        var child = Child.builder().birthDate(birthDate).died(died).build().withDefaults();
        var federal = canada.latest();
        YearMonth last = YearMonth.from(birthDate.plusYears(federal.getEligibleChildUnderAge()));
        YearMonth from = YearMonth.from(birthDate);
        while (!from.isAfter(last) && ChildInMonth.inMonth(child, from, federal).isEmpty()) {
            from = from.plusMonths(1);
        }
        if (from.isAfter(last)) {
            return Optional.empty();
        }
        YearMonth to = from;
        while (ChildInMonth.inMonth(child, to.plusMonths(1), federal).isPresent()) {
            to = to.plusMonths(1);
        }
        return Optional.of(MonthPeriod.builder().from(from).to(to).build());
    }

    @Override
    public List<YearMonth> countedMonths(ChildBenefitRequest request, Child child) {
        var federal = canada.latest();
        Child completed = child.withDefaults();
        YearMonth last = YearMonth.from(child.getBirthDate().plusYears(federal.getEligibleChildUnderAge()));
        var months = new ArrayList<YearMonth>();
        for (YearMonth month = YearMonth.from(child.getBirthDate());
                !month.isAfter(last);
                month = month.plusMonths(1)) {
            if (ChildInMonth.forRecipient(request, completed, month, federal).isPresent()) {
                months.add(month);
            }
        }
        return months;
    }
}
