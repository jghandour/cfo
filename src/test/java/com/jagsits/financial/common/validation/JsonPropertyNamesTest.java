package com.jagsits.financial.common.validation;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.assertj.core.api.WithAssertions;
import org.hibernate.validator.spi.nodenameprovider.JavaBeanProperty;
import org.junit.jupiter.api.Test;

class JsonPropertyNamesTest implements WithAssertions {

    /**
     * The names' cache's stale-key guard: kept by the declaring class, so the same field's name in two classes, each
     * asked for after the other filled the cache, is its own class's.
     */
    @Test
    void aFieldIsNamedAsItsOwnClassNamesIt() {
        var names = new JsonPropertyNames();
        for (int round = 0; round < 2; round++) {
            assertThat(names.getName(property(Typed.class, "kind"))).isEqualTo("_type");
            assertThat(names.getName(property(Renamed.class, "kind"))).isEqualTo("sort");
            assertThat(names.getName(property(Plain.class, "kind"))).isEqualTo("kind");
            assertThat(names.getName(property(Typed.class, "amount"))).isEqualTo("amount");
        }
    }

    private static JavaBeanProperty property(Class<?> declaringClass, String name) {
        return new JavaBeanProperty() {
            @Override
            public Class<?> getDeclaringClass() {
                return declaringClass;
            }

            @Override
            public String getMemberName() {
                return name;
            }

            @Override
            public String getName() {
                return name;
            }
        };
    }

    @SuppressWarnings("unused") // read by reflection
    private static final class Typed {
        @JsonProperty("_type")
        private String kind = "";

        private int amount;
    }

    @SuppressWarnings("unused") // read by reflection
    private static final class Renamed {
        @JsonProperty("sort")
        private String kind = "";
    }

    @SuppressWarnings("unused") // read by reflection
    private static final class Plain {
        private String kind = "";
    }
}
