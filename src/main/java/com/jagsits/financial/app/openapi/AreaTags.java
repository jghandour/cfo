package com.jagsits.financial.app.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.Map;
import java.util.TreeSet;
import org.springdoc.core.customizers.OpenApiCustomizer;

/**
 * Each operation tagged with its area (docs/architecture.md, Package rules), the package its controller is in: a
 * calculator's or the plan's, {@code common}'s by its own vertical (the reference data's), and the app's own. An area
 * without its line here fails the spec, whose tags each give their area's line.
 */
final class AreaTags implements OpenApiCustomizer {

    private static final String BASE = "com.jagsits.financial.";
    private static final String COMMON = "common";

    private static final Map<String, String> AREAS = Map.ofEntries(
            Map.entry(
                    "personal", "A person's tax and benefits, registered accounts, attribution and shareholder debts"),
            Map.entry("corporate", "A corporation's tax, its passive income and association"),
            Map.entry("payroll", "An employer's payroll: an employee's source deductions and T4"),
            Map.entry("capital", "Capital property: what its dispositions give"),
            Map.entry("realty", "Real property: land transfer tax and dispositions"),
            Map.entry("hst", "HST: a business's net tax under each method, its reporting periods and instalments"),
            Map.entry("estate", "A death: probate, the estate's income tax, shares and property at death"),
            Map.entry("planning", "The plan: its projection, stress tests, searches, budget and investments"),
            Map.entry(
                    "accounting",
                    "A corporation's books: T2 reconciliation, filings, minute book compliance and GIFI statements"),
            Map.entry("reference", "The reference data's tables"),
            Map.entry("app", "The app's own: the plans and books saved locally and the names the pages show"));

    @Override
    public void customise(OpenAPI api) {
        var used = new TreeSet<String>();
        api.getPaths()
                .values()
                .forEach(item -> item.readOperations().forEach(operation -> used.addAll(operation.getTags())));
        api.setTags(used.stream()
                .map(area -> new Tag().name(area).description(AREAS.get(area)))
                .toList());
    }

    /** The area of the controller, which tags each of its operations (OpenApiBeanConfig). */
    static String area(Class<?> controller) {
        var segments = controller.getPackageName().substring(BASE.length()).split("\\.", 0);
        var area = segments[0].equals(COMMON) ? segments[1] : segments[0];
        if (!AREAS.containsKey(area)) {
            throw new IllegalStateException("No area's line for " + controller.getName());
        }
        return area;
    }
}
