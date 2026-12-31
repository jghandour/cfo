package com.jagsits.financial;

import static java.util.stream.Collectors.*;

import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Statute;
import java.util.*;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A form's line, or an act's provision, has one name wherever the code names it. */
@Tag("rules")
class SourceNamesTest implements WithAssertions {

    @Test
    void eachFormLineHasOneName() {
        assertThat(conflicts(ImportedClasses.mainFieldsAndMethods().stream()
                        .flatMap(e -> Arrays.stream(e.getAnnotationsByType(FormLine.class)))
                        .collect(groupingBy(
                                l -> l.form() + " " + l.line(), mapping(FormLine::name, toCollection(TreeSet::new))))))
                .isEmpty();
    }

    @Test
    void eachProvisionHasOneName() {
        assertThat(conflicts(ImportedClasses.mainFieldsAndMethods().stream()
                        .flatMap(e -> Arrays.stream(e.getAnnotationsByType(Statute.class)))
                        .collect(groupingBy(
                                s -> s.act() + " " + s.section(), mapping(Statute::name, toCollection(TreeSet::new))))))
                .isEmpty();
    }

    private Map<String, Set<String>> conflicts(Map<String, Set<String>> namesBySource) {
        assertThat(namesBySource).as("sources found").isNotEmpty();
        namesBySource.values().removeIf(names -> names.size() == 1);
        return namesBySource;
    }
}
