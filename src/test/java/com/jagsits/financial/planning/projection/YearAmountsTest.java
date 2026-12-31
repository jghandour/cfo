package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import java.lang.reflect.RecordComponent;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Real amounts come from the nominal ones through deflate(): every amount must go through it, new ones included. */
class YearAmountsTest implements WithAssertions {

    private static final Factor TWO = Factor.of(2);
    private static final Money AMOUNT = Money.of(2);

    @Test
    void deflateTurnsEveryAmount() throws Exception {
        // Guards the loops below: they check nothing if the amounts change type.
        assertThat(YearAmounts.class.getRecordComponents()).anyMatch(c -> c.getType() == Money.class);
        assertThat(FlowAmounts.class.getRecordComponents()).anyMatch(c -> c.getType() == Money.class);
        assertThat(FundingSources.class.getRecordComponents()).anyMatch(c -> c.getType() == Money.class);
        var sources = FundingSources.builder();
        for (RecordComponent c : FundingSources.class.getRecordComponents()) {
            if (c.getType() == Money.class) {
                sources = set(sources, c.getName());
            }
        }
        var flows = FlowAmounts.NONE;
        for (RecordComponent c : FlowAmounts.class.getRecordComponents()) {
            if (c.getType() == Money.class) {
                flows = set(flows.toBuilder(), c.getName()).build();
            }
        }
        var amounts = YearAmounts.builder()
                .flows(flows)
                .sources(sources.build())
                .dividends(Dividends.NONE)
                .netWorth(NetWorth.of(AMOUNT, AMOUNT, AMOUNT));
        for (RecordComponent c : YearAmounts.class.getRecordComponents()) {
            if (c.getType() == Money.class) {
                amounts = set(amounts, c.getName());
            }
        }

        var real = amounts.build().deflate(TWO);

        assertThat(real.netWorth()).isEqualTo(NetWorth.of(Money.of(1), Money.of(1), Money.of(1)));
        for (RecordComponent c : YearAmounts.class.getRecordComponents()) {
            if (c.getType() == Money.class) {
                assertThat(c.getAccessor().invoke(real)).as(c.getName()).isEqualTo(Money.of(1));
            }
        }
        for (RecordComponent c : FlowAmounts.class.getRecordComponents()) {
            if (c.getType() == Money.class) {
                assertThat(c.getAccessor().invoke(real.flows()))
                        .as("flows." + c.getName())
                        .isEqualTo(Money.of(1));
            }
        }
        for (RecordComponent c : FundingSources.class.getRecordComponents()) {
            if (c.getType() == Money.class) {
                assertThat(c.getAccessor().invoke(real.sources()))
                        .as("sources." + c.getName())
                        .isEqualTo(Money.of(1));
            }
        }
    }

    private static <T> T set(T builder, String name) throws Exception {
        var method = builder.getClass().getMethod(name, Money.class);
        @SuppressWarnings("unchecked")
        T result = (T) method.invoke(builder, AMOUNT);
        return result;
    }
}
