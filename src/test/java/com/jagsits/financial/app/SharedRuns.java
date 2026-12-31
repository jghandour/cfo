package com.jagsits.financial.app;

import com.jagsits.financial.planning.projection.PlanProjection;
import com.jagsits.financial.planning.projection.ProjectedPlan;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.projection.RunInputs;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * One run of a plan for every check that reads it: the projection plain and explained, a year's calculator requests,
 * every year's and the corporations' as filed each ask {@link PlanProjection#projected} for the same request, and each
 * call ran the whole plan again (a plan with shares at death, a minute a run). The run is stateless and its answer
 * immutable, so the checks of one plan, made one after another, share it: kept for the same request (the same object)
 * and inputs, the last few only. What runs on the answer (each year's results, the explanation, the requests) still
 * runs on each call.
 */
@TestConfiguration
class SharedRuns {

    /** Enough for a plan's checks and the plans they project beside it (a normalized copy): one plan's at a time. */
    private static final int KEPT = 4;

    @Bean
    static BeanPostProcessor sharingRuns() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (!(bean instanceof PlanProjection projection)) {
                    return bean;
                }
                var runsCache = new ArrayList<Run>();
                return Proxy.newProxyInstance(
                        bean.getClass().getClassLoader(), new Class<?>[] {PlanProjection.class}, (_, m, args) -> {
                            if (m.getName().equals("projected")) {
                                return projected(
                                        projection, runsCache, (ProjectionRequest) args[0], (RunInputs) args[1]);
                            }
                            try {
                                return m.invoke(bean, args);
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                        });
            }
        };
    }

    // The plan's own request object, which its checks pass on: no equals over a whole plan's request for each call.
    @SuppressWarnings("ReferenceEquality")
    private static synchronized ProjectedPlan projected(
            PlanProjection projection, List<Run> runsCache, ProjectionRequest request, RunInputs inputs) {
        for (var run : runsCache) {
            if (run.request() == request && run.inputs().equals(inputs)) {
                return run.projected();
            }
        }
        var projected = projection.projected(request, inputs);
        if (runsCache.size() == KEPT) {
            runsCache.removeFirst();
        }
        runsCache.add(Run.builder()
                .request(request)
                .inputs(inputs)
                .projected(projected)
                .build());
        return projected;
    }

    @lombok.Builder(toBuilder = true)
    private record Run(ProjectionRequest request, RunInputs inputs, ProjectedPlan projected) {}
}
