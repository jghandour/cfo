package com.jagsits.financial.app.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.customizers.OpenApiCustomizer;

/**
 * What names the spec and nothing that varies between runs: the server is the host the spec is read from (springdoc
 * writes the address the request came to) and the version the API's own, {@code v1}, in every path, not the engine's,
 * which each release moves; its description the API's conventions, which the MCP server's instructions state too.
 */
@RequiredArgsConstructor
final class SpecHeader implements OpenApiCustomizer {

    private final String conventions;

    @Override
    public void customise(OpenAPI api) {
        api.setInfo(new Info().title("Canadian Family Office").version("v1").description(conventions));
        api.setServers(List.of(new Server().url("/")));
    }
}
