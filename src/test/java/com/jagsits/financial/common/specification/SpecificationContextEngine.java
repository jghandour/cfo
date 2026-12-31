package com.jagsits.financial.common.specification;

import com.jagsits.financial.app.CfoApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ApplicationContext;
import org.springframework.util.function.SingletonSupplier;

/**
 * The one application context the specifications' engines share in a JVM: the application's own beans, started once, so
 * each calculator an engine reaches is the one the endpoint calls, its request first through the calculator's
 * normalizer. Not wrapped by {@code ValidatingCalculatorsBeanConfig} (that is for what the projection builds); the
 * fixed clock is still in.
 */
public final class SpecificationContextEngine {

    /**
     * The property this context sets: its calculators are the application's own, reached through their normalizers as
     * the endpoints do, not wrapped in {@code ValidatingCalculatorsBeanConfig}.
     */
    public static final String SPECIFICATION = "specification";

    private static final SingletonSupplier<ApplicationContext> CONTEXT =
            SingletonSupplier.of(() -> new SpringApplicationBuilder(CfoApplication.class)
                    .web(WebApplicationType.NONE)
                    .logStartupInfo(false)
                    .properties(SPECIFICATION + "=true")
                    .run());

    private SpecificationContextEngine() {}

    public static ApplicationContext context() {
        return CONTEXT.obtain();
    }
}
