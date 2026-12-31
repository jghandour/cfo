package com.jagsits.financial.common.reference;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class ReferenceController {

    private final ReferenceData referenceData;

    @Operation(
            summary = "Reference tables",
            description = "The reference tables the calculators read, and the years each one publishes.")
    @GetMapping("/api/v1/reference/tables")
    public ReferenceTables tables() {
        return ReferenceTables.builder()
                .tables(PublishedTable.of(referenceData.yearTables(), ByYear::years))
                .build();
    }
}
