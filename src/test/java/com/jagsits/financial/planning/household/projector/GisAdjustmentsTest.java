package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import java.lang.reflect.Proxy;
import java.time.YearMonth;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The province's recoveries outstanding, each its own deduction with its own limit (Ontario's s. 8(1)(a), (2)): the
 * month's top-up withheld goes to them oldest first, as the calculator takes it, and a later one begun in the month an
 * older one ends goes on.
 */
class GisAdjustmentsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");

    /** A province whose Act lets a recovery begun go on past its limit, as Ontario's s. 8(2)(b); nothing else asked. */
    private static final ProvincialGisSupplement GOES_ON = (ProvincialGisSupplement) Proxy.newProxyInstance(
            ProvincialGisSupplement.class.getClassLoader(),
            new Class<?>[] {ProvincialGisSupplement.class},
            (_, method, _) -> {
                if (method.getName().equals("recoveryContinuesOnceBegun")) {
                    return true;
                }
                throw new UnsupportedOperationException(method.getName());
            });

    /** An older recovery of $50 begun by June 2028 and going on; a later one of $100, to begin by June 2029. */
    private static GisAdjustments twoOutstanding() {
        var adjustments = new GisAdjustments();
        adjustments.recover(ALEX, recovery("50", YearMonth.parse("2028-06")));
        adjustments.recover(ALEX, recovery("100", YearMonth.parse("2029-06")));
        adjustments.recovering(ALEX, YearMonth.parse("2028-01"), GOES_ON);
        adjustments.withheld(ALEX, YearMonth.parse("2028-01"), GOES_ON, topUpWithheld("30"));
        return adjustments;
    }

    @Test
    void theOlderIsWithheldFirstAndTheLaterFromWhatItLeaves() {
        var adjustments = twoOutstanding();

        var june = adjustments.recovering(ALEX, YearMonth.parse("2029-06"), GOES_ON);
        assertThat(june).isNotNull();
        assertThat(june.getProvincial())
                .extracting(GisRequest.ProvincialRecovery::getAmount, GisRequest.ProvincialRecovery::isBegun)
                .containsExactly(tuple(Money.of("20"), true), tuple(Money.of("100"), false));

        adjustments.withheld(ALEX, YearMonth.parse("2029-06"), GOES_ON, topUpWithheld("30"));

        var july = adjustments.recovering(ALEX, YearMonth.parse("2029-07"), GOES_ON);
        assertThat(july).isNotNull();
        assertThat(july.getProvincial())
                .extracting(GisRequest.ProvincialRecovery::getAmount, GisRequest.ProvincialRecovery::isBegun)
                .containsExactly(tuple(Money.of("90"), true));
    }

    @Test
    void oneNotBegunByItsLimitLapses() {
        var adjustments = twoOutstanding();
        adjustments.recovering(ALEX, YearMonth.parse("2029-06"), GOES_ON);
        adjustments.withheld(ALEX, YearMonth.parse("2029-06"), GOES_ON, topUpWithheld("20"));

        assertThat(adjustments.recovering(ALEX, YearMonth.parse("2029-07"), GOES_ON))
                .isNull();
    }

    private static ProvincialGisSupplement.Adjustment recovery(String amount, YearMonth by) {
        return ProvincialGisSupplement.Adjustment.builder()
                .payment(Money.ZERO)
                .recovery(Money.of(amount))
                .firstDeductionBy(by)
                .build();
    }

    private static GisCalculator.Withheld topUpWithheld(String amount) {
        return GisCalculator.Withheld.NONE.toBuilder()
                .provincialSupplement(Money.of(amount))
                .build();
    }
}
