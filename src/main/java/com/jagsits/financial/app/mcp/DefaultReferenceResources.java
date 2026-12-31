package com.jagsits.financial.app.mcp;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.personal.registered.LockedInRules;
import com.jagsits.financial.planning.projection.PlanProvinces;
import com.jagsits.financial.planning.simulation.StressEngine;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.spec.McpSchema.ReadResourceResult;
import io.modelcontextprotocol.spec.McpSchema.Resource;
import io.modelcontextprotocol.spec.McpSchema.TextResourceContents;
import java.util.List;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class DefaultReferenceResources implements ReferenceResources {

    private final PlanProvinces planProvinces;
    private final StressEngine stress;
    private final LockedInRules lockedInRules;

    @Override
    public List<SyncResourceSpecification> specifications() {
        return List.of(
                specification(
                        "plan-provinces",
                        "The provinces a plan's people and corporations can be in, and the default"
                                + " (GET /api/v1/projections/provinces)",
                        planProvinces::offered),
                specification(
                        "stress-presets",
                        "Each stress preset's case, for the stress tool or a plan's own case to start from"
                                + " (GET /api/v1/simulations/stress/presets)",
                        stress::presets),
                specification(
                        "locked-in-jurisdictions",
                        "The pension legislations a locked-in account's rules are offered for, and the default"
                                + " (GET /api/v1/personal/registered/withdrawal-limits/jurisdictions)",
                        lockedInRules::offered));
    }

    private static SyncResourceSpecification specification(String name, String description, Supplier<?> list) {
        var resource = Resource.builder(SCHEME + name, name)
                .description(description)
                .mimeType("application/json")
                .build();
        return new SyncResourceSpecification(
                resource,
                (_, _) -> ReadResourceResult.builder(List.of(TextResourceContents.builder(
                                        resource.uri(), Json.mapper().writeValueAsString(list.get()))
                                .mimeType(resource.mimeType())
                                .build()))
                        .build());
    }
}
