package com.jagsits.financial.personal.benefit.credit;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import lombok.Builder;

@Builder(toBuilder = true)
record Recipient(Person person) {

    Recipient {
        requireNonNull(person);
    }

    /** ITA s. 122.5(1), (2)(a), (c). */
    boolean isEligible(YearMonth month) {
        LocalDate since = person.findMarriedOrParentSince().orElse(LocalDate.MAX);
        return person.findDied().filter(died -> died.isBefore(month.atDay(1))).isEmpty()
                && person.isResidentAtTheBeginningOf(month)
                && (YearMonth.from(person.getBirthDate().plusYears(19)).isBefore(month)
                        || YearMonth.from(since).isBefore(month));
    }

    /**
     * Whether they asked for the year's credit at once and neither died nor left Canada during its months.
     */
    boolean keepsSinglePaymentThrough(List<YearMonth> months) {
        LocalDate first = months.getFirst().atDay(1);
        LocalDate last = months.getLast().atEndOfMonth();
        return person.isSinglePayment()
                && person.findDied()
                        .filter(died -> !died.isBefore(first) && !died.isAfter(last))
                        .isEmpty()
                && person.findLeftCanada()
                        .filter(left -> !left.isBefore(first) && !left.isAfter(last))
                        .isEmpty();
    }

    boolean isResidentIn(Province province, YearMonth month) {
        return person.getProvince() == province && person.isResidentAtTheBeginningOf(month);
    }
}
