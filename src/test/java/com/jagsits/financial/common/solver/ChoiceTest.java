package com.jagsits.financial.common.solver;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;

/** The choice against every value of generated lists, duplicates and ties among them. */
class ChoiceTest implements WithAssertions {

    @Property(tries = Tries.NORMAL)
    void choosesTheLeastObjectiveTheTieToTheFirstInTheOrder(
            @ForAll("values") List<Integer> values, @ForAll("objectives") int modulus, @ForAll boolean reversed) {
        Function<Integer, Integer> objective = v -> Math.floorMod(v * 7, modulus);
        Comparator<Integer> tieOrder = reversed ? Comparator.reverseOrder() : Comparator.naturalOrder();
        List<Integer> evaluated = new ArrayList<>();

        var solved = Choice.best(
                values,
                v -> {
                    evaluated.add(v);
                    return objective.apply(v);
                },
                tieOrder);

        for (int value : values) {
            int compared = objective.apply(value).compareTo(objective.apply(solved.value()));
            assertThat(compared > 0 || (compared == 0 && tieOrder.compare(solved.value(), value) <= 0))
                    .as("%s against the chosen %s", value, solved.value())
                    .isTrue();
        }
        assertThat(values).contains(solved.value());
        assertThat(evaluated).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(Set.copyOf(values));
        assertThat(solved.convergence().settled()).isTrue();
        assertThat(solved.convergence().steps()).isEqualTo(evaluated.size());
    }

    @Provide
    Arbitrary<List<Integer>> values() {
        return Arbitraries.integers().between(-20, 20).list().ofMinSize(1).ofMaxSize(12);
    }

    @Provide
    Arbitrary<Integer> objectives() {
        return Arbitraries.integers().between(1, 5);
    }
}
