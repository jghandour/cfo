package com.jagsits.financial.planning.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import lombok.Builder;
import org.junit.jupiter.api.Test;

class RequestCacheTest {

    @Builder(toBuilder = true)
    private record Request(int year, String name) {}

    private final List<Request> asked = new ArrayList<>();
    private final RequestCache<Request, String> cache = new RequestCache<>(
            request -> {
                asked.add(request);
                return request.name() + " in " + request.year();
            },
            16);

    @Test
    void anEqualRequestIsAnsweredOnce() {
        var request = Request.builder().year(2030).name("Alex").build();

        assertThat(cache.answer(request)).isEqualTo("Alex in 2030");
        assertThat(cache.answer(request.toBuilder().build())).isEqualTo("Alex in 2030");

        assertThat(asked).hasSize(1);
    }

    @Test
    void aRequestDifferingInAnyFieldIsAskedAgain() {
        var request = Request.builder().year(2030).name("Alex").build();

        cache.answer(request);

        assertThat(cache.answer(request.toBuilder().year(2031).build())).isEqualTo("Alex in 2031");
        assertThat(cache.answer(request.toBuilder().name("Sam").build())).isEqualTo("Sam in 2030");
        assertThat(asked).hasSize(3);
    }

    @Test
    void pastItsLimitTheRequestAskedLongestAgoIsLetGo() {
        var cache = new RequestCache<Request, String>(
                request -> {
                    asked.add(request);
                    return request.name();
                },
                2);
        var alex = Request.builder().year(2030).name("Alex").build();
        var sam = alex.toBuilder().name("Sam").build();
        var jordan = alex.toBuilder().name("Jordan").build();

        cache.answer(alex);
        cache.answer(sam);
        cache.answer(alex);
        cache.answer(jordan);
        cache.answer(alex);
        cache.answer(sam);

        assertThat(asked).containsExactly(alex, sam, jordan, sam);
    }
}
