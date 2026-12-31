package com.jagsits.financial.personal.benefit.child;

import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** The child benefits' rules the projection reads; the benefits themselves are {@link ChildBenefitCalculator}'s. */
public interface ChildBenefitRules {

    /**
     * The months a child born on {@code birthDate} is a qualified dependant at the beginning of (ITA s. 122.6
     * "qualified dependant" (a), s. 122.61(1)): from the month after the birth's to the last before 18.
     */
    MonthPeriod qualifiedDependantMonths(LocalDate birthDate);

    /**
     * Those of a child that dies on {@code died} (none: alive): to the death's month, then the six after it that ITA s.
     * 122.62(9) deems it a qualified dependant at the beginning of, while it would have been under 18; the recipient
     * the one who was its eligible individual immediately before the death (s. 122.62(10)). None where it is in none:
     * born and dead in one month, the death before (9) applies.
     */
    Optional<MonthPeriod> qualifiedDependantMonths(LocalDate birthDate, @Nullable LocalDate died);

    /**
     * The months the calculator counts {@code child} (as a request has it: its eligible runs over any months, its
     * death, its defaults left out or given) as {@code request}'s recipient's qualified dependant at the beginning of,
     * from its birth: while alive, those it is a qualified dependant in, in its eligible runs, the recipient resident in
     * Canada; after its death, the six ITA s. 122.62(9) and (10) deem, (10)(c)'s residence included. The request is
     * read for the recipient's residence alone.
     */
    List<YearMonth> countedMonths(ChildBenefitRequest request, ChildBenefitRequest.Child child);
}
