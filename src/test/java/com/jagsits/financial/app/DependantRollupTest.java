package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class DependantRollupTest implements WithAssertions {

    @Autowired
    private ProjectionEngine engine;

    @Test
    void rollsUpDependantBalancesAndFlowsAcrossExamplePlan() throws IOException {
        var json = Files.readString(Path.of("src/main/resources/ui/planning/example.json"));
        var request = Json.mapper().readValue(json, ProjectionRequest.class);

        var response = engine.project(request, false);

        assertThat(request.getDependants()).isNotEmpty();
        var totals = response.summary().totals().dependants();
        assertThat(totals).isNotNull();
        assertThat(totals.keySet())
                .containsExactlyInAnyOrderElementsOf(
                        request.getDependants().stream().map(d -> d.getId()).toList());

        var lastYear = response.years().getLast();
        var lastDeps = lastYear.household().dependants();
        assertThat(lastDeps).isNotNull();
        for (var dep : request.getDependants()) {
            var id = dep.getId();
            var totalNom = totals.get(id).nominal();
            var lastNom = lastDeps.get(id).nominal();
            assertThat(totalNom.closing()).isEqualTo(lastNom.closing());
            assertThat(totalNom.closing())
                    .isEqualTo(totalNom.closingCash()
                            .plus(totalNom.closingRegistered())
                            .plus(totalNom.closingNonRegistered()));

            Money summedDeposits = response.years().stream()
                    .map(y -> y.household().dependants().get(id).nominal().deposits())
                    .collect(Money.summing());
            assertThat(totalNom.deposits()).isEqualTo(summedDeposits);

            Money summedTax = response.years().stream()
                    .map(y -> y.household().dependants().get(id).nominal().tax())
                    .collect(Money.summing());
            assertThat(totalNom.tax()).isEqualTo(summedTax);
        }
    }
}
