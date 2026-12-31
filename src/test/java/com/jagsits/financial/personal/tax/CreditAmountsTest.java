package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class CreditAmountsTest implements WithAssertions {

    /** A component left out of Line, or a line wired to another's accessor or setter, would be summed or copied wrong. */
    @Test
    void eachLineReadsAndSetsItsComponentInTheRecordsOrder() throws ReflectiveOperationException {
        RecordComponent[] components = CreditAmounts.class.getRecordComponents();
        Object[] amounts = new Object[components.length];
        for (int i = 0; i < components.length; i++) {
            amounts[i] = Money.of(i + 1);
        }
        var types = Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new);
        var credits = CreditAmounts.class.getDeclaredConstructor(types).newInstance(amounts);

        var lines = CreditAmounts.Line.values();
        assertThat(lines).hasSameSizeAs(components);
        for (int i = 0; i < lines.length; i++) {
            assertThat(credits.sum(List.of(lines[i]))).as(lines[i].name()).isEqualTo(amounts[i]);
        }
        assertThat(credits.map(amount -> amount)).isEqualTo(credits);
    }
}
