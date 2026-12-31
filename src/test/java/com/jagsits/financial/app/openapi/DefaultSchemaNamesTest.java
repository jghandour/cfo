package com.jagsits.financial.app.openapi;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;

class DefaultSchemaNamesTest implements WithAssertions {

    record Outer(Inner inner) {

        record Inner(int value) {}
    }

    record Generic<T>(T value) {}

    private final DefaultSchemaNames names = new DefaultSchemaNames();

    private String name(Class<?> type) {
        return names.nameForType(Json.mapper().constructType(type));
    }

    @Test
    void aTopLevelClassIsItsSimpleName() {
        assertThat(name(Money.class)).isEqualTo("Money");
    }

    @Test
    void aNestedClassIsItsEnclosingClassesAndItsOwnName() {
        assertThat(name(Outer.Inner.class)).isEqualTo("DefaultSchemaNamesTest.Outer.Inner");
    }

    @Test
    void aGenericTypeIsItsClassAndItsArguments() {
        var type = Json.mapper().constructType(new TypeReference<Generic<Map<AccountId, List<Money>>>>() {});
        assertThat(names.nameForType(type)).isEqualTo("DefaultSchemaNamesTest.Generic_Map_AccountId_List_Money");
    }

    @Test
    void theSameTypeKeepsItsName() {
        assertThat(name(Outer.class)).isEqualTo(name(Outer.class));
        assertThat(names.collisions()).isEmpty();
    }

    @Test
    void twoTypesWithOneNameAreAnError() {
        name(java.lang.reflect.Proxy.class);
        assertThatThrownBy(() -> name(java.net.Proxy.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Schema name Proxy is two types");
        assertThat(names.collisions()).hasSize(1);
    }
}
