package com.jagsits.financial.planning.account;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import java.util.Arrays;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class AccountKindsTest implements WithAssertions {

    /**
     * Each kind registered on Account has one instance, of its class and answering its type, and no other does.
     */
    @Test
    void eachRegisteredKindIsOneInstanceOfItsClassAndType() {
        var registered = Account.class.getAnnotation(JsonSubTypes.class).value();
        assertThat(AccountKinds.kinds())
                .extracting(kind ->
                        kind.getClass().getSimpleName() + " " + kind.getType().name())
                .containsExactlyInAnyOrderElementsOf(Arrays.stream(registered)
                        .map(type -> type.value().getSimpleName() + " " + type.name())
                        .toList());
    }
}
