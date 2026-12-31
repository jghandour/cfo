package com.jagsits.financial.app.openapi;

import java.util.Map;

/** The live OpenAPI 3.1 spec as JSON maps, built from springdoc on demand. */
public interface OpenApiSpec {

    Map<String, Object> root();
}
