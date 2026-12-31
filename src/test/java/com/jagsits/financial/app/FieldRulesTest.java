package com.jagsits.financial.app;

import com.jagsits.financial.corporate.association.AssociationRequest;
import com.jagsits.financial.planning.person.UnionRelationship;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.lang.reflect.Field;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class FieldRulesTest implements WithAssertions {

    @Value
    @Builder
    static class Sample {

        @Size(min = 2)
        @Builder.Default
        List<String> sizedDefaulted = List.of();

        @Size(min = 2)
        List<String> sizedNullable;

        @NotNull
        @Builder.Default
        List<String> defaultedOptional = List.of();

        @NotNull
        String plainRequired;
    }

    @Test
    void sizedContainerWithBuilderDefaultWithoutNotNullIsRequired() throws NoSuchFieldException {
        assertThat(required(Sample.class, "sizedDefaulted")).isTrue();
        assertThat(required(Sample.class, "sizedNullable")).isFalse();
        assertThat(required(Sample.class, "defaultedOptional")).isFalse();
        assertThat(required(Sample.class, "plainRequired")).isTrue();
    }

    @Test
    void defaultedPersonIdPairsAreRequired() throws NoSuchFieldException {
        assertThat(required(AssociationRequest.Spouses.class, "personIds")).isTrue();
        assertThat(required(AssociationRequest.RelatedIndividuals.class, "personIds"))
                .isTrue();
        assertThat(required(UnionRelationship.class, "personIds")).isTrue();
    }

    private static boolean required(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        return FieldRules.required(field::getAnnotation, field);
    }
}
