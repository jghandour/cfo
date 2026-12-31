package com.jagsits.financial.app;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.reference.Indexable;
import com.jagsits.financial.common.reference.ReferenceData;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * GET /api/v1/reference/tables (not reachable through the POST scenarios): every year file under
 * src/main/resources/reference/ with its {@code status}. Update it when a year or table is published.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class ReferenceTablesTest implements WithAssertions {

    @Autowired
    MockMvc mvc;

    @Autowired
    ReferenceData referenceData;

    @Test
    void everyPublishedYear() throws Exception {
        var body = mvc.perform(get("/api/v1/reference/tables"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThatJson(body).isEqualTo("""
                {"tables": [
                  {"type": "PERSONAL_TAX", "jurisdiction": "FEDERAL", "year": 2025, "status": "VERIFIED"},
                  {"type": "PERSONAL_TAX", "jurisdiction": "FEDERAL", "year": 2026, "status": "VERIFIED"},
                  {"type": "PERSONAL_TAX", "jurisdiction": "FEDERAL", "year": 2027, "status": "VERIFIED"},
                  {"type": "PERSONAL_TAX", "jurisdiction": "ON", "year": 2025, "status": "VERIFIED"},
                  {"type": "PERSONAL_TAX", "jurisdiction": "ON", "year": 2026, "status": "VERIFIED"},
                  {"type": "PERSONAL_TAX", "jurisdiction": "ON", "year": 2027, "status": "VERIFIED"},
                  {"type": "CORPORATE_TAX", "jurisdiction": "FEDERAL", "year": 2026, "status": "VERIFIED"},
                  {"type": "CORPORATE_TAX", "jurisdiction": "FEDERAL", "year": 2027, "status": "VERIFIED"},
                  {"type": "CORPORATE_TAX", "jurisdiction": "ON", "year": 2026, "status": "VERIFIED"},
                  {"type": "CORPORATE_TAX", "jurisdiction": "ON", "year": 2027, "status": "VERIFIED"},
                  {"type": "CPP", "jurisdiction": "FEDERAL", "year": 2025, "status": "VERIFIED"},
                  {"type": "CPP", "jurisdiction": "FEDERAL", "year": 2026, "status": "VERIFIED"},
                  {"type": "CPP", "jurisdiction": "FEDERAL", "year": 2027, "status": "VERIFIED"},
                  {"type": "EI", "jurisdiction": "FEDERAL", "year": 2025, "status": "VERIFIED"},
                  {"type": "EI", "jurisdiction": "FEDERAL", "year": 2026, "status": "VERIFIED"},
                  {"type": "EI", "jurisdiction": "FEDERAL", "year": 2027, "status": "VERIFIED"},
                  {"type": "OAS", "jurisdiction": "FEDERAL", "year": 2026, "status": "VERIFIED"},
                  {"type": "OAS", "jurisdiction": "FEDERAL", "year": 2027, "status": "VERIFIED"},
                  {"type": "LIF_MAXIMUMS", "jurisdiction": "FEDERAL", "year": 2026, "status": "VERIFIED"},
                  {"type": "LIF_MAXIMUMS", "jurisdiction": "FEDERAL", "year": 2027, "status": "VERIFIED"},
                  {"type": "LIF_MAXIMUMS", "jurisdiction": "ON", "year": 2026, "status": "VERIFIED"},
                  {"type": "LIF_MAXIMUMS", "jurisdiction": "ON", "year": 2027, "status": "VERIFIED"},
                  {"type": "CHILD_BENEFITS", "jurisdiction": "FEDERAL", "year": 2025, "status": "VERIFIED"},
                  {"type": "CHILD_BENEFITS", "jurisdiction": "FEDERAL", "year": 2026, "status": "VERIFIED"},
                  {"type": "CHILD_BENEFITS", "jurisdiction": "FEDERAL", "year": 2027, "status": "VERIFIED"},
                  {"type": "CHILD_BENEFITS", "jurisdiction": "ON", "year": 2025, "status": "VERIFIED"},
                  {"type": "CHILD_BENEFITS", "jurisdiction": "ON", "year": 2026, "status": "VERIFIED"},
                  {"type": "CHILD_BENEFITS", "jurisdiction": "ON", "year": 2027, "status": "VERIFIED"},
                  {"type": "SALES_TAX_CREDITS", "jurisdiction": "FEDERAL", "year": 2025, "status": "VERIFIED"},
                  {"type": "SALES_TAX_CREDITS", "jurisdiction": "FEDERAL", "year": 2026, "status": "VERIFIED"},
                  {"type": "SALES_TAX_CREDITS", "jurisdiction": "FEDERAL", "year": 2027, "status": "VERIFIED"},
                  {"type": "SALES_TAX_CREDITS", "jurisdiction": "ON", "year": 2025, "status": "VERIFIED"},
                  {"type": "SALES_TAX_CREDITS", "jurisdiction": "ON", "year": 2026, "status": "VERIFIED"},
                  {"type": "SALES_TAX_CREDITS", "jurisdiction": "ON", "year": 2027, "status": "VERIFIED"},
                  {"type": "GIS_SUPPLEMENT", "jurisdiction": "ON", "year": 2025, "status": "VERIFIED"},
                  {"type": "GIS_SUPPLEMENT", "jurisdiction": "ON", "year": 2026, "status": "VERIFIED"},
                  {"type": "GIS_SUPPLEMENT", "jurisdiction": "ON", "year": 2027, "status": "VERIFIED"}
                ]}""");
    }

    @Test
    void everyPublishedAndIndexedReferenceTableHasUnmodifiableCollections() throws Exception {
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        int[] checked = {0};
        var factor = Factor.of(new BigDecimal("1.02"));
        for (var byYear : referenceData.yearTables().values()) {
            for (var year : byYear.years()) {
                var file = byYear.forYear(year);
                assertUnmodifiableGraph(file, file.getClass().getSimpleName() + "(" + year + ")", visited, checked);
                if (file instanceof Indexable<?> indexable) {
                    checkIndexed(
                            indexable, factor, file.getClass().getSimpleName() + "(" + year + ")", visited, checked);
                }
            }
        }
        assertThat(referenceData.undatedFiles()).isNotEmpty();
        for (var entry : referenceData.undatedFiles().entrySet()) {
            assertUnmodifiableGraph(entry.getValue(), entry.getKey(), visited, checked);
        }
        assertThat(checked[0]).isGreaterThan(0);
    }

    // Self-typed Indexable<T> captured as Indexable<?> from ByYear<? extends ReferenceFile>.
    @SuppressWarnings("unchecked")
    private <T extends Indexable<T>> void checkIndexed(
            Indexable<?> raw, Factor factor, String label, Set<Object> visited, int[] checked) throws Exception {
        var file = (T) raw;
        assertUnmodifiableGraph(file.indexed(factor), label + ".indexed(factor)", visited, checked);
        assertUnmodifiableGraph(file.indexed(factor, file), label + ".indexed(factor,prev)", visited, checked);
    }

    private void assertUnmodifiableGraph(Object value, String path, Set<Object> visited, int[] checked)
            throws Exception {
        if (value == null || !visited.add(value)) {
            return;
        }
        if (value instanceof Collection<?> col) {
            checked[0]++;
            assertThatThrownBy(col::clear)
                    .as("collection %s at %s", col.getClass().getName(), path)
                    .isInstanceOf(UnsupportedOperationException.class);
            int i = 0;
            for (var item : col) {
                assertUnmodifiableGraph(item, path + "[" + i++ + "]", visited, checked);
            }
            return;
        }
        if (value instanceof Map<?, ?> map) {
            checked[0]++;
            assertThatThrownBy(map::clear)
                    .as("map %s at %s", map.getClass().getName(), path)
                    .isInstanceOf(UnsupportedOperationException.class);
            for (var entry : map.entrySet()) {
                assertUnmodifiableGraph(entry.getKey(), path + ".key", visited, checked);
                assertUnmodifiableGraph(entry.getValue(), path + "[" + entry.getKey() + "]", visited, checked);
            }
            return;
        }
        Class<?> type = value.getClass();
        if (!type.getName().startsWith("com.jagsits.financial.")) {
            return;
        }
        for (Class<?> c = type; c != null && c.getName().startsWith("com.jagsits.financial."); c = c.getSuperclass()) {
            for (var field : c.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                field.setAccessible(true);
                assertUnmodifiableGraph(field.get(value), path + "." + field.getName(), visited, checked);
            }
        }
    }
}
