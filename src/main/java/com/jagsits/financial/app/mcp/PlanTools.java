package com.jagsits.financial.app.mcp;

import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import java.util.List;

/** The plan's tools (its projection, stress test and search): each answers less than its endpoint, to fit a model. */
public interface PlanTools {

    List<SyncToolSpecification> specifications();

    List<SyncResourceSpecification> results();
}
