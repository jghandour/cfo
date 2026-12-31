package com.jagsits.financial.common.reference;

import java.time.LocalDate;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class Source {
    String name;
    String url;
    LocalDate retrieved;
}
