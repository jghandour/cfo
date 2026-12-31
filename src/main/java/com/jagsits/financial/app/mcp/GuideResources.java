package com.jagsits.financial.app.mcp;

import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceTemplateSpecification;
import java.util.List;

/**
 * The guide as MCP resources: {@code guide://} lists its sections, {@code guide://<area>/<section>} reads one at the
 * latest year's figures, and the template {@code guide://{area}/{section}?year={year}} at a year's.
 */
public interface GuideResources {

    List<SyncResourceSpecification> specifications();

    List<SyncResourceTemplateSpecification> templates();
}
