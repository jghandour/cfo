package com.jagsits.financial.common.reference;

import java.util.List;
import lombok.Builder;

@Builder(toBuilder = true)
record ReferenceTables(List<PublishedTable> tables) {

    ReferenceTables {
        tables = List.copyOf(tables);
    }
}
