package com.jagsits.financial.common;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public sealed interface Jurisdiction permits Federal, Province {

    Federal FEDERAL = Federal.FEDERAL;

    Comparator<Jurisdiction> ORDER = Jurisdiction::compare;

    static List<Jurisdiction> all() {
        return Stream.<Jurisdiction>concat(Arrays.stream(Federal.values()), Arrays.stream(Province.values()))
                .toList();
    }

    @JsonValue
    String name();

    String getTitle();

    Optional<Province> findProvince();

    private static int compare(Jurisdiction a, Jurisdiction b) {
        return switch (a) {
            case Federal _ ->
                switch (b) {
                    case Federal _ -> 0;
                    case Province _ -> -1;
                };
            case Province p ->
                switch (b) {
                    case Federal _ -> 1;
                    case Province q -> p.compareTo(q);
                };
        };
    }
}
