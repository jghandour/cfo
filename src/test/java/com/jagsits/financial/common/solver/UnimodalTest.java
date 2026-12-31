package com.jagsits.financial.common.solver;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class UnimodalTest implements WithAssertions {

    @Test
    void narrowsToTheWindowAboutThePeak() {
        var points = IntStream.rangeClosed(0, 20).boxed().toList();
        var compared = new ArrayList<List<Integer>>();

        var window = Unimodal.window(points, (a, b) -> {
            compared.add(List.of(a, b));
            return -Math.abs(a - 13) > -Math.abs(b - 13);
        });

        assertThat(window).containsExactly(12, 13, 14);
        assertThat(compared)
                .containsExactly(List.of(13, 8), List.of(16, 13), List.of(13, 11), List.of(14, 13), List.of(13, 12));
        assertThat(compared).hasSize(Unimodal.fibonacciIndex(points.size() - 1L) - 3);
    }

    @Test
    void pastTheLastPointIsBelowEveryPoint() {
        var points = List.of(0, 1, 2, 3, 4, 5, 6);

        var window = Unimodal.window(points, (a, b) -> a > b);

        assertThat(window).containsExactly(5, 6);
    }

    @Test
    void threePointsOrFewerAreTheWindow() {
        assertThat(Unimodal.window(List.of(1, 2, 3), (a, b) -> {
                    throw new AssertionError("compared");
                }))
                .containsExactly(1, 2, 3);
        assertThat(Unimodal.window(List.of(7), (a, b) -> {
                    throw new AssertionError("compared");
                }))
                .containsExactly(7);
    }
}
