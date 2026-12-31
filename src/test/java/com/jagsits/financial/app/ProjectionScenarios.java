package com.jagsits.financial.app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/** The projection scenarios' directories: src/test/resources/scenarios/projections/&lt;topic&gt;/&lt;name&gt;. */
final class ProjectionScenarios {

    static final Path ROOT = Path.of("src/test/resources/scenarios/projections");

    private ProjectionScenarios() {}

    /** Every scenario directory, in no particular order; the caller closes the stream. */
    // Handed to the caller, which closes it (try-with-resources).
    @SuppressWarnings("StreamResourceLeak")
    static Stream<Path> directories() throws IOException {
        return Files.walk(ROOT, 2).filter(dir -> Files.exists(dir.resolve("request.json")));
    }
}
