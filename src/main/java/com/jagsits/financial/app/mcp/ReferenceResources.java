package com.jagsits.financial.app.mcp;

import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import java.util.List;

/** The lists a request's codes are chosen from, as their endpoints give them. */
public interface ReferenceResources {

    String SCHEME = "cfo://reference/";

    List<SyncResourceSpecification> specifications();
}
