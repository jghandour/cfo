package com.jagsits.financial.planning.funding;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * What a day's retype pays taxable of each of its dividends with capital in them: what moved shared by their capital,
 * each one's eligible share by what it moved (the household's books and a closing payer's alike).
 */
class RetypedTest implements WithAssertions {

    @Test
    void sharedByCapitalEachEligibleByWhatItMoved() {
        var retyped = Retyped.builder()
                .date(LocalDate.parse("2026-06-30"))
                .moved(Dividends.NONE.toBuilder()
                        .eligible(Money.of(30))
                        .nonEligible(Money.of(70))
                        .build())
                .build();
        var capital = new LinkedHashMap<String, Money>();
        capital.put("Alex", Money.of(300));
        capital.put("Sam", Money.of(100));

        var shared = retyped.shared(capital);

        assertThat(shared)
                .containsEntry(
                        "Alex",
                        Dividends.NONE.toBuilder()
                                .eligible(Money.of("22.50"))
                                .nonEligible(Money.of("52.50"))
                                .build())
                .containsEntry(
                        "Sam",
                        Dividends.NONE.toBuilder()
                                .eligible(Money.of("7.50"))
                                .nonEligible(Money.of("17.50"))
                                .build());
    }
}
