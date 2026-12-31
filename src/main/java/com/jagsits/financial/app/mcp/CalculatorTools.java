package com.jagsits.financial.app.mcp;

import com.jagsits.financial.common.tool.CalculatorTool;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import java.util.List;

/** An invalid request is a tool error listing what a 400 would. */
public interface CalculatorTools {

    List<SyncToolSpecification> specifications(List<CalculatorTool<?, ?>> tools);

    List<SyncResourceSpecification> results(List<CalculatorTool<?, ?>> tools);
}
